package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import com.ehren.createcircuitboard.circuit.CircuitMonitorItem;
import com.ehren.createcircuitboard.circuit.network.CircuitSyncPayload;
import com.ehren.createcircuitboard.circuit.network.RequestCircuitMonitorSyncPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Non-blocking top-right live view of a monitored circuit board. */
public final class CircuitMonitorOverlay {
    private static BlockPos boardPos;
    private static List<CircuitSyncPayload.NodeData> nodes = List.of();
    private static List<CircuitSyncPayload.WireData> wires = List.of();
    private static final Map<Integer, CircuitSyncPayload.NodeData> byId = new HashMap<>();
    private static int ticks;
    private static int linkGraceTicks;
    private static boolean resetRequested;
    private static float scale = 1.0f;
    private static int minX, minY, maxX, maxY;

    private CircuitMonitorOverlay() {
    }

    public static void open(BlockPos pos) {
        boardPos = pos;
        ticks = 0;
        linkGraceTicks = 40;
        resetRequested = false;
        nodes = List.of();
        wires = List.of();
        byId.clear();
    }

    public static boolean accepts(BlockPos pos) {
        return boardPos != null && boardPos.equals(pos);
    }

    public static boolean isOpen() {
        return boardPos != null;
    }

    public static void applySync(CircuitSyncPayload payload) {
        if (!accepts(payload.boardPos())) {
            return;
        }
        nodes = payload.nodes();
        wires = payload.wires();
        byId.clear();
        nodes.forEach(node -> byId.put(node.id(), node));
        fitView();
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (boardPos == null || minecraft.level == null || minecraft.player == null) {
            if (minecraft.level != null && minecraft.player != null) {
                Optional<BlockPos> linkedBoard = findLinkedBoard();
                if (linkedBoard.isPresent()) {
                    open(linkedBoard.get());
                    PacketDistributor.sendToServer(new RequestCircuitMonitorSyncPayload(boardPos));
                }
            }
            return;
        }
        boolean hasMonitorItem = minecraft.player.getInventory().items.stream()
                .anyMatch(stack -> stack.getItem() instanceof CircuitMonitorItem)
                || minecraft.player.getOffhandItem().getItem() instanceof CircuitMonitorItem;
        if (!hasMonitorItem) {
            close();
            return;
        }
        boolean linked = minecraft.player.getInventory().items.stream()
                .anyMatch(stack -> CircuitMonitorItem.isLinkedTo(stack, boardPos))
                || CircuitMonitorItem.isLinkedTo(minecraft.player.getOffhandItem(), boardPos);
        if (linked) {
            linkGraceTicks = 0;
        }
        if (!linked && linkGraceTicks-- <= 0) {
            close();
            return;
        }
        if (++ticks % 5 == 0) {
            PacketDistributor.sendToServer(new RequestCircuitMonitorSyncPayload(boardPos));
        }
    }

    private static Optional<BlockPos> findLinkedBoard() {
        if (resetRequested) {
            return Optional.empty();
        }
        Minecraft minecraft = Minecraft.getInstance();
        for (var stack : minecraft.player.getInventory().items) {
            Optional<BlockPos> linkedBoard = CircuitMonitorItem.linkedBoard(stack);
            if (linkedBoard.isPresent()) {
                return linkedBoard;
            }
        }
        return CircuitMonitorItem.linkedBoard(minecraft.player.getOffhandItem());
    }

    public static void close() {
        boardPos = null;
        nodes = List.of();
        wires = List.of();
        byId.clear();
    }

    public static void requestReset() {
        resetRequested = true;
        close();
    }

    private static void fitView() {
        if (nodes.isEmpty()) {
            scale = 1.0f;
            return;
        }
        minX = nodes.stream().mapToInt(CircuitSyncPayload.NodeData::gridX).min().orElse(0);
        minY = nodes.stream().mapToInt(CircuitSyncPayload.NodeData::gridY).min().orElse(0);
        maxX = nodes.stream().mapToInt(CircuitSyncPayload.NodeData::gridX).max().orElse(minX);
        maxY = nodes.stream().mapToInt(CircuitSyncPayload.NodeData::gridY).max().orElse(minY);
        int panelWidth = panelWidth();
        int panelHeight = panelHeight();
        int maxWidth = Math.max(1, panelWidth - 24);
        int maxHeight = Math.max(1, panelHeight - 52);
        scale = Math.min(1.5f, Math.max(0.1f, Math.min(
                maxWidth / Math.max(1.0f, (maxX - minX + 2) * 24.0f),
                maxHeight / Math.max(1.0f, (maxY - minY + 2) * 24.0f))));
    }

    public static void render(GuiGraphics graphics) {
        if (boardPos == null) {
            return;
        }
        int panelWidth = panelWidth();
        int panelHeight = panelHeight();
        int left = Minecraft.getInstance().getWindow().getGuiScaledWidth() - panelWidth - 8;
        int top = 8;
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xCC151515);
        graphics.renderOutline(left, top, panelWidth, panelHeight, 0xFF777777);
        // Keep the title in a dedicated header band; the graph is clipped below it.
        graphics.drawString(Minecraft.getInstance().font, Component.translatable(
                "gui.createcircuitboard.circuit_monitor.title"), left + 8, top + 7, 0xFFFFFF);
        graphics.fill(left + 1, top + 20, left + panelWidth - 1, top + 22, 0xAA000000);
        int centerX = left + panelWidth / 2;
        int graphTop = top + 24;
        int graphBottom = top + panelHeight - 8;
        int centerY = graphTop + (graphBottom - graphTop) / 2;
        graphics.enableScissor(left + 4, graphTop, left + panelWidth - 4, graphBottom);
        for (CircuitSyncPayload.WireData wire : wires) {
            CircuitSyncPayload.NodeData from = byId.get(wire.fromNodeId());
            CircuitSyncPayload.NodeData to = byId.get(wire.toNodeId());
            if (from != null && to != null) {
                int wireColor = from.signal() > 0 ? 0xFFFF3333 : 0xFF777777;
                drawLine(graphics, x(from, centerX), y(from, centerY), x(to, centerX), y(to, centerY), wireColor);
            }
        }
        int radius = Math.max(3, Math.round(8 * scale));
        float textScale = Math.min(1.0f, Math.max(0.3f, scale));
        for (CircuitSyncPayload.NodeData node : nodes) {
            int nodeX = x(node, centerX);
            int nodeY = y(node, centerY);
            graphics.fill(nodeX - radius, nodeY - radius, nodeX + radius, nodeY + radius,
                    node.signal() > 0 ? 0xFF55DD55 : colorForKind(node.kindEnum()));
            graphics.renderOutline(nodeX - radius, nodeY - radius, radius * 2, radius * 2, 0xFF000000);
            drawScaledCentered(graphics, labelForKind(node.kindEnum()), nodeX, nodeY - radius - 10, 0xFFFFFF, textScale);
            if (node.signal() > 0) {
                drawScaledCentered(graphics, String.valueOf(node.signal()), nodeX, nodeY + radius + 2,
                        0xFFFFFF, textScale);
            }
        }
        graphics.disableScissor();
    }

    private static int panelWidth() {
        return Math.min(260, Minecraft.getInstance().getWindow().getGuiScaledWidth() / 3);
    }

    private static int panelHeight() {
        return Math.min(220, Minecraft.getInstance().getWindow().getGuiScaledHeight() / 2);
    }

    private static void drawScaledCentered(GuiGraphics graphics, String text, int centerX, int y, int color,
                                           float scale) {
        graphics.pose().pushPose();
        graphics.pose().translate(centerX, y, 0);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.drawCenteredString(Minecraft.getInstance().font, text, 0, 0, color);
        graphics.pose().popPose();
    }

    private static int x(CircuitSyncPayload.NodeData node, int center) {
        return Math.round(center + (node.gridX() - (minX + maxX) / 2.0f) * 24.0f * scale);
    }

    private static int y(CircuitSyncPayload.NodeData node, int center) {
        return Math.round(center + (node.gridY() - (minY + maxY) / 2.0f) * 24.0f * scale);
    }

    private static void drawLine(GuiGraphics graphics, int x1, int y1, int x2, int y2, int color) {
        int steps = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        for (int i = 0; i <= steps; i++) {
            float t = steps == 0 ? 0 : (float) i / steps;
            int x = Math.round(x1 + (x2 - x1) * t);
            int y = Math.round(y1 + (y2 - y1) * t);
            graphics.fill(x, y, x + 2, y + 2, color);
        }
    }

    private static int colorForKind(CircuitNodeKind kind) {
        return switch (kind) {
            case SEND -> 0xFFCC5555;
            case RECEIVE -> 0xFF5555CC;
            default -> 0xFFAA8844;
        };
    }

    private static String labelForKind(CircuitNodeKind kind) {
        return switch (kind) {
            case SEND -> "S";
            case RECEIVE -> "R";
            case AND_GATE -> "AND";
            case OR_GATE -> "OR";
            case NOT_GATE -> "NOT";
            case XOR_GATE -> "XOR";
            case ADD_GATE -> "ADD";
            case SUB_GATE -> "SUB";
            case CONSTANT_GATE -> "CONST";
            case DELAY_GATE -> "DELAY";
            case CLOCK_GATE -> "CLOCK";
            case TOGGLE_GATE -> "TOGGLE";
            case THRESHOLD_GATE -> "THRESH";
            case MIN_GATE -> "MIN";
            case MAX_GATE -> "MAX";
            case AVERAGE_GATE -> "AVG";
            case RAMP_GATE -> "RAMP";
            case INVERT_GATE -> "INV";
            case MEMORY_GATE -> "MEM";
            case SEQUENCER_GATE -> "SEQ";
            case DRIVE_BY_SABLE -> "DBS";
        };
    }
}
