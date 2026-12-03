package com.ehren.createcircuitboard.circuit.client;



import com.ehren.createcircuitboard.circuit.CircuitNodeKind;

import com.ehren.createcircuitboard.circuit.network.CircuitSyncPayload;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4f;



import java.util.List;

import java.util.Map;



/** Shared read-only circuit graph rendering for the monitor overlay. */

final class CircuitMonitorRenderer {

    private static final int BASE_CELL = 24;



    private CircuitMonitorRenderer() {

    }



    record Viewport(float scale, int minX, int minY, int maxX, int maxY) {

        int nodeX(CircuitSyncPayload.NodeData node, int centerX) {

            return gridX(node.gridX(), centerX);

        }



        int nodeY(CircuitSyncPayload.NodeData node, int centerY) {

            return gridY(node.gridY(), centerY);

        }



        int gridX(int gridX, int centerX) {

            return Math.round(centerX + (gridX - (minX + maxX) / 2.0f) * BASE_CELL * scale);

        }



        int gridY(int gridY, int centerY) {

            return Math.round(centerY + (gridY - (minY + maxY) / 2.0f) * BASE_CELL * scale);

        }



        int[] sourcePortPoint(CircuitSyncPayload.NodeData node, int port, int centerX, int centerY) {

            int x = nodeX(node, centerX);

            int y = nodeY(node, centerY);

            int ports = CircuitClientSignals.sensorPortCount(node.kindEnum());

            if (ports == 0) {

                return new int[]{x, y};

            }

            int radius = Math.max(3, Math.round(7.0f * scale));

            int offset = Math.max(4, radius + Math.max(2, Math.round(3.0f * scale)));

            if (node.kindEnum() == CircuitNodeKind.SIMULATED_VELOCITY_SENSOR
                    || node.kindEnum() == CircuitNodeKind.SIMULATED_ANGULAR_VELOCITY_SENSOR) {

                return port == 0 ? new int[]{x - offset, y} : new int[]{x + offset, y};

            }

            return switch (port) {

                case 0 -> new int[]{x + offset, y};

                case 1 -> new int[]{x - offset, y};

                case 2 -> new int[]{x, y + offset};

                case 3 -> new int[]{x, y - offset};

                default -> new int[]{x, y};

            };

        }

    }



    static Viewport fitViewport(List<CircuitSyncPayload.NodeData> nodes, int graphWidth, int graphHeight) {

        if (nodes.isEmpty() || graphWidth <= 0 || graphHeight <= 0) {

            return new Viewport(1.0f, 0, 0, 0, 0);

        }

        int minX = nodes.stream().mapToInt(CircuitSyncPayload.NodeData::gridX).min().orElse(0);

        int minY = nodes.stream().mapToInt(CircuitSyncPayload.NodeData::gridY).min().orElse(0);

        int maxX = nodes.stream().mapToInt(CircuitSyncPayload.NodeData::gridX).max().orElse(minX);

        int maxY = nodes.stream().mapToInt(CircuitSyncPayload.NodeData::gridY).max().orElse(minY);

        float spanX = Math.max(1.0f, maxX - minX + 2);

        float spanY = Math.max(1.0f, maxY - minY + 2);

        float scale = Math.min((graphWidth - 12.0f) / (spanX * BASE_CELL),

                (graphHeight - 12.0f) / (spanY * BASE_CELL));

        scale = Math.min(2.0f, Math.max(0.12f, scale));

        return new Viewport(scale, minX, minY, maxX, maxY);

    }



    static void renderGraph(GuiGraphics graphics, BlockPos boardPos, int left, int top, int width, int height,

                            List<CircuitSyncPayload.NodeData> nodes, List<CircuitSyncPayload.WireData> wires,

                            Map<Integer, CircuitSyncPayload.NodeData> byId, Viewport viewport) {

        int centerX = left + width / 2;
        int centerY = top + height / 2;
        int radius = Math.max(3, Math.round(7.0f * viewport.scale));
        int portDotSize = Math.max(2, Math.round(2.5f * viewport.scale));
        float textScale = Math.min(1.0f, Math.max(0.35f, viewport.scale * 0.9f));
        int[] signals = new int[nodes.size()];
        for (int i = 0; i < signals.length; i++) {
            signals[i] = CircuitClientSignals.maxSourceSignal(boardPos, nodes.get(i));
        }

        // One batch for the whole graph: the HUD draws this every frame, so per-element flushes add up fast.
        graphics.drawManaged(() -> {
            drawGrid(graphics, left, top, width, height, viewport, centerX, centerY);
            drawWires(graphics, boardPos, wires, byId, viewport, centerX, centerY);

            for (int i = 0; i < signals.length; i++) {
                CircuitSyncPayload.NodeData node = nodes.get(i);
                int nodeX = viewport.nodeX(node, centerX);
                int nodeY = viewport.nodeY(node, centerY);
                CircuitNodeKind kind = node.kindEnum();
                int baseColor = colorForKind(kind);
                int fillColor = signals[i] > 0 ? brighten(baseColor) : baseColor;
                graphics.fill(nodeX - radius, nodeY - radius, nodeX + radius, nodeY + radius, fillColor);
                graphics.renderOutline(nodeX - radius, nodeY - radius, radius * 2, radius * 2, 0xFF111111);
                if (signals[i] > 0) {
                    graphics.renderOutline(nodeX - radius - 1, nodeY - radius - 1, radius * 2 + 2, radius * 2 + 2,
                            0x88FFAA00);
                }
                int ports = CircuitClientSignals.sensorPortCount(kind);
                for (int port = 0; port < ports; port++) {
                    int[] point = viewport.sourcePortPoint(node, port, centerX, centerY);
                    int portSignal = CircuitClientSignals.sourceSignal(boardPos, node, port);
                    int dotColor = portSignal > 0 ? 0xFFFF4444 : 0xFF111111;
                    graphics.fill(point[0] - portDotSize, point[1] - portDotSize,
                            point[0] + portDotSize + 1, point[1] + portDotSize + 1, dotColor);
                }
            }

            // Text below roughly 4px tall is unreadable noise; node colors carry the kind at that size.
            if (textScale < 0.4f) {
                return;
            }
            boolean showKind = textScale >= 0.5f;
            int lineHeight = Math.round(10 * textScale);
            for (int i = 0; i < signals.length; i++) {
                CircuitSyncPayload.NodeData node = nodes.get(i);
                int nodeX = viewport.nodeX(node, centerX);
                int nodeY = viewport.nodeY(node, centerY);
                CircuitNodeKind kind = node.kindEnum();
                int ports = CircuitClientSignals.sensorPortCount(kind);
                int topExtent = radius;
                if (ports > 0) {
                    int[] upper = viewport.sourcePortPoint(node, ports == 4 ? 3 : 0, centerX, centerY);
                    topExtent = Math.max(radius, nodeY - upper[1] + portDotSize);
                }
                int labelY = nodeY - topExtent - 1 - lineHeight;
                if (showKind) {
                    drawScaledCentered(graphics, labelForKind(kind, viewport.scale), nodeX, labelY, 0xFFE8E8E8,
                            textScale);
                    labelY -= lineHeight;
                }
                if (!node.label().isBlank()) {
                    drawScaledCentered(graphics, node.label(), nodeX, labelY, 0xFFFFCC55, textScale);
                }
                int displaySignal = signals[i];
                if (displaySignal > 0 && ports == 0) {
                    if (radius >= 5) {
                        float signalScale = Math.min(1.0f, textScale * 1.1f);
                        drawScaledCentered(graphics, String.valueOf(displaySignal), nodeX,
                                nodeY - Math.round(4 * signalScale), 0xFFFFFFFF, signalScale);
                    } else {
                        int signalY = nodeY + radius + Math.max(1, Math.round(2 * textScale));
                        drawScaledCentered(graphics, String.valueOf(displaySignal), nodeX, signalY, 0xFFFFFFFF,
                                textScale);
                    }
                }
            }
        });
    }

    private static void drawWires(GuiGraphics graphics, BlockPos boardPos, List<CircuitSyncPayload.WireData> wires,
                                  Map<Integer, CircuitSyncPayload.NodeData> byId, Viewport viewport,
                                  int centerX, int centerY) {
        if (wires.isEmpty()) {
            return;
        }
        float halfWidth = Math.max(0.5f, 0.75f * viewport.scale);
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        Matrix4f matrix = graphics.pose().last().pose();
        for (CircuitSyncPayload.WireData wire : wires) {
            CircuitSyncPayload.NodeData from = byId.get(wire.fromNodeId());
            CircuitSyncPayload.NodeData to = byId.get(wire.toNodeId());
            if (from == null || to == null) {
                continue;
            }
            int[] sourcePoint = viewport.sourcePortPoint(from, wire.fromPort(), centerX, centerY);
            int strength = CircuitClientSignals.sourceSignal(boardPos, from, wire.fromPort());
            int wireColor = strength > 0 ? 0xFFFF4444 : 0xFF555555;
            appendLineQuad(buffer, matrix, sourcePoint[0], sourcePoint[1],
                    viewport.nodeX(to, centerX), viewport.nodeY(to, centerY), halfWidth, wireColor);
        }
    }

    private static void appendLineQuad(VertexConsumer buffer, Matrix4f matrix,
                                       float x1, float y1, float x2, float y2, float halfWidth, int color) {
        double length = Math.hypot(x2 - x1, y2 - y1);
        if (length < 1.0) {
            return;
        }
        float offsetX = (float) (-(y2 - y1) / length * halfWidth);
        float offsetY = (float) ((x2 - x1) / length * halfWidth);
        buffer.addVertex(matrix, x1 + offsetX, y1 + offsetY, 0).setColor(color);
        buffer.addVertex(matrix, x2 + offsetX, y2 + offsetY, 0).setColor(color);
        buffer.addVertex(matrix, x2 - offsetX, y2 - offsetY, 0).setColor(color);
        buffer.addVertex(matrix, x1 - offsetX, y1 - offsetY, 0).setColor(color);
    }



    private static void drawGrid(GuiGraphics graphics, int left, int top, int width, int height,

                                 Viewport viewport, int centerX, int centerY) {

        graphics.fill(left, top, left + width, top + height, 0x88101010);

        float cell = BASE_CELL * viewport.scale;

        if (cell < 4.0f) {

            return;

        }

        int gridLeft = viewport.minX - 1;

        int gridRight = viewport.maxX + 2;

        int gridTop = viewport.minY - 1;

        int gridBottom = viewport.maxY + 2;

        for (int gx = gridLeft; gx <= gridRight; gx++) {

            int x = viewport.gridX(gx, centerX);

            if (x >= left && x <= left + width) {

                graphics.fill(x, top, x + 1, top + height, 0x33000000);

            }

        }

        for (int gy = gridTop; gy <= gridBottom; gy++) {

            int y = viewport.gridY(gy, centerY);

            if (y >= top && y <= top + height) {

                graphics.fill(left, y, left + width, y + 1, 0x33000000);

            }

        }

    }



    private static void drawScaledCentered(GuiGraphics graphics, String text, int centerX, int y, int color,

                                         float scale) {

        graphics.pose().pushPose();

        graphics.pose().translate(centerX, y, 0);

        graphics.pose().scale(scale, scale, 1.0f);

        graphics.drawCenteredString(Minecraft.getInstance().font, text, 0, 0, color);

        graphics.pose().popPose();

    }



    private static int brighten(int color) {

        int a = (color >> 24) & 0xFF;

        int r = Math.min(255, ((color >> 16) & 0xFF) + 40);

        int g = Math.min(255, ((color >> 8) & 0xFF) + 40);

        int b = Math.min(255, (color & 0xFF) + 40);

        return (a << 24) | (r << 16) | (g << 8) | b;

    }



    static int colorForKind(CircuitNodeKind kind) {

        return switch (kind) {

            case SEND -> 0xFF33AA33;

            case RECEIVE -> 0xFF3355DD;

            case AND_GATE -> 0xFFAA8800;

            case OR_GATE -> 0xFFAA5500;

            case NOT_GATE -> 0xFFAA2200;

            case XOR_GATE -> 0xFFAA00AA;

            case ADD_GATE -> 0xFF008888;

            case SUB_GATE -> 0xFF880088;

            case CONSTANT_GATE -> 0xFF888800;

            case DELAY_GATE -> 0xFF555555;

            case CLOCK_GATE -> 0xFF3388AA;

            case TOGGLE_GATE -> 0xFFAA6600;

            case THRESHOLD_GATE -> 0xFF669900;

            case MIN_GATE -> 0xFF4444BB;

            case MAX_GATE -> 0xFFBB4444;

            case AVERAGE_GATE -> 0xFF7744BB;

            case RAMP_GATE -> 0xFF00AA88;

            case INVERT_GATE -> 0xFF993355;

            case MEMORY_GATE -> 0xFF775533;

            case SEQUENCER_GATE -> 0xFFCC8800;

            case DRIVE_BY_SABLE -> 0xFF2C9DA8;

            case SIMULATED_GIMBAL_SENSOR -> 0xFFCC4444;

            case SIMULATED_VELOCITY_SENSOR -> 0xFF44AAAA;

            case SIMULATED_ANGULAR_VELOCITY_SENSOR -> 0xFFAA66CC;

            case SIMULATED_ALTITUDE_SENSOR -> 0xFFAA44CC;

            case SOUND -> 0xFF44CC88;

        };

    }



    private static String labelForKind(CircuitNodeKind kind, float scale) {

        if (scale >= 0.55f) {

            return switch (kind) {

                case SEND -> "S";

                case RECEIVE -> "R";

                case AND_GATE -> "AND";

                case OR_GATE -> "OR";

                case NOT_GATE -> "NOT";

                case XOR_GATE -> "XOR";

                case ADD_GATE -> "ADD";

                case SUB_GATE -> "SUB";

                case CONSTANT_GATE -> "C";

                case DELAY_GATE -> "DLY";

                case CLOCK_GATE -> "CLK";

                case TOGGLE_GATE -> "TGL";

                case THRESHOLD_GATE -> "THR";

                case MIN_GATE -> "MIN";

                case MAX_GATE -> "MAX";

                case AVERAGE_GATE -> "AVG";

                case RAMP_GATE -> "RMP";

                case INVERT_GATE -> "INV";

                case MEMORY_GATE -> "MEM";

                case SEQUENCER_GATE -> "SEQ";

                case DRIVE_BY_SABLE -> "DBS";

                case SIMULATED_GIMBAL_SENSOR -> "GIM";

                case SIMULATED_VELOCITY_SENSOR -> "VEL";

                case SIMULATED_ANGULAR_VELOCITY_SENSOR -> "AVEL";

                case SIMULATED_ALTITUDE_SENSOR -> "ALT";

                case SOUND -> "SND";

            };

        }

        return switch (kind) {

            case SEND -> "S";

            case RECEIVE -> "R";

            case AND_GATE -> "&";

            case OR_GATE -> "|";

            case NOT_GATE -> "!";

            case XOR_GATE -> "^";

            case ADD_GATE -> "+";

            case SUB_GATE -> "-";

            case CONSTANT_GATE -> "#";

            case DELAY_GATE -> "D";

            case CLOCK_GATE -> "~";

            case TOGGLE_GATE -> "T";

            case THRESHOLD_GATE -> ">";

            case MIN_GATE -> "m";

            case MAX_GATE -> "M";

            case AVERAGE_GATE -> "a";

            case RAMP_GATE -> "/";

            case INVERT_GATE -> "i";

            case MEMORY_GATE -> "*";

            case SEQUENCER_GATE -> "q";

            case DRIVE_BY_SABLE -> "B";

            case SIMULATED_GIMBAL_SENSOR -> "G";

            case SIMULATED_VELOCITY_SENSOR -> "V";

            case SIMULATED_ANGULAR_VELOCITY_SENSOR -> "R";

            case SIMULATED_ALTITUDE_SENSOR -> "A";

            case SOUND -> "~";

        };

    }

}


