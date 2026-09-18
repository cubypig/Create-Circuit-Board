package com.ehren.createcircuitboard.ponder;

import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import com.ehren.createcircuitboard.circuit.client.CircuitNodeStyle;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.element.AnimatedOverlayElementBase;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws a miniature circuit board diagram as an overlay inside a Ponder scene, styled to match the
 * real board GUI via {@link CircuitNodeStyle}.
 *
 * This is drawn procedurally rather than from screenshots so it stays crisp at any GUI scale, adds
 * no texture assets to the jar, animates (node signals can change as the scene plays), and keeps
 * following the GUI's styling automatically if node colors/labels are ever changed.
 */
public class CircuitDiagramElement extends AnimatedOverlayElementBase {
    private static final int CELL = 34;
    private static final int NODE_RADIUS = 9;
    private static final int PADDING = 12;

    /** A node in the diagram. {@code gridX}/{@code gridY} are diagram cells, not world coordinates. */
    public record DiagramNode(CircuitNodeKind kind, int gridX, int gridY, String label) {
        public DiagramNode(CircuitNodeKind kind, int gridX, int gridY) {
            this(kind, gridX, gridY, "");
        }
    }

    public record DiagramWire(int fromIndex, int toIndex) {
    }

    private final List<DiagramNode> nodes;
    private final List<DiagramWire> wires;
    private final int[] signals;

    public CircuitDiagramElement(List<DiagramNode> nodes, List<DiagramWire> wires) {
        this.nodes = new ArrayList<>(nodes);
        this.wires = new ArrayList<>(wires);
        this.signals = new int[this.nodes.size()];
    }

    /** Sets the displayed signal strength of one node, so a scene can animate the diagram over time. */
    public void setSignal(int nodeIndex, int signal) {
        if (nodeIndex >= 0 && nodeIndex < signals.length) {
            signals[nodeIndex] = Math.max(0, Math.min(15, signal));
        }
    }

    public int getSignal(int nodeIndex) {
        return nodeIndex >= 0 && nodeIndex < signals.length ? signals[nodeIndex] : 0;
    }

    @Override
    public void render(PonderScene scene, PonderUI screen, GuiGraphics graphics, float partialTicks, float fade) {
        if (fade < 1 / 16f || nodes.isEmpty()) {
            return;
        }

        int maxGridX = 0;
        int maxGridY = 0;
        for (DiagramNode node : nodes) {
            maxGridX = Math.max(maxGridX, node.gridX());
            maxGridY = Math.max(maxGridY, node.gridY());
        }
        int panelWidth = maxGridX * CELL + 2 * PADDING + 2 * NODE_RADIUS;
        int panelHeight = maxGridY * CELL + 2 * PADDING + 2 * NODE_RADIUS + 10;

        // Anchor to the lower-left region: Ponder puts scene text windows on the right half, so this
        // keeps the diagram clear of them regardless of window size.
        int panelX = 24;
        int panelY = screen.height - panelHeight - 48;

        var pose = graphics.pose();
        pose.pushPose();
        // Push well in front of the 3D scene so the diagram isn't occluded by scene geometry.
        pose.translate(0, 0, 400);

        int alpha = (int) (fade * 255) << 24;
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight,
                (CircuitNodeStyle.BACKGROUND & 0x00FFFFFF) | alpha);
        graphics.renderOutline(panelX, panelY, panelWidth, panelHeight, 0x00FFFFFF | alpha);

        int originX = panelX + PADDING + NODE_RADIUS;
        int originY = panelY + PADDING + NODE_RADIUS + 10;

        for (int x = 0; x <= maxGridX; x++) {
            int lineX = originX + x * CELL;
            graphics.fill(lineX, originY - PADDING, lineX + 1, originY + maxGridY * CELL + PADDING,
                    (CircuitNodeStyle.GRID_LINE & 0x00FFFFFF) | (int) (fade * 0x22) << 24);
        }
        for (int y = 0; y <= maxGridY; y++) {
            int lineY = originY + y * CELL;
            graphics.fill(originX - PADDING, lineY, originX + maxGridX * CELL + PADDING, lineY + 1,
                    (CircuitNodeStyle.GRID_LINE & 0x00FFFFFF) | (int) (fade * 0x22) << 24);
        }

        for (DiagramWire wire : wires) {
            if (wire.fromIndex() < 0 || wire.fromIndex() >= nodes.size()
                    || wire.toIndex() < 0 || wire.toIndex() >= nodes.size()) {
                continue;
            }
            DiagramNode from = nodes.get(wire.fromIndex());
            DiagramNode to = nodes.get(wire.toIndex());
            boolean powered = signals[wire.fromIndex()] > 0;
            int baseColor = powered ? CircuitNodeStyle.WIRE_POWERED : CircuitNodeStyle.WIRE_UNPOWERED;
            drawLine(graphics,
                    originX + from.gridX() * CELL, originY + from.gridY() * CELL,
                    originX + to.gridX() * CELL, originY + to.gridY() * CELL,
                    (baseColor & 0x00FFFFFF) | alpha);
        }

        Font font = screen.getFontRenderer();
        for (int i = 0; i < nodes.size(); i++) {
            DiagramNode node = nodes.get(i);
            int x = originX + node.gridX() * CELL;
            int y = originY + node.gridY() * CELL;
            int color = (CircuitNodeStyle.colorForKind(node.kind()) & 0x00FFFFFF) | alpha;

            graphics.fill(x - NODE_RADIUS, y - NODE_RADIUS, x + NODE_RADIUS, y + NODE_RADIUS, color);
            graphics.renderOutline(x - NODE_RADIUS, y - NODE_RADIUS, NODE_RADIUS * 2, NODE_RADIUS * 2,
                    0x00000000 | alpha);

            graphics.drawCenteredString(font, CircuitNodeStyle.labelForKind(node.kind()),
                    x, y - NODE_RADIUS - 10, 0x00FFFFFF | alpha);
            if (!node.label().isEmpty()) {
                graphics.drawCenteredString(font, Component.literal(node.label()),
                        x, y - NODE_RADIUS - 19, 0x00FFFF55 | alpha);
            }
            if (signals[i] > 0) {
                graphics.drawCenteredString(font, Component.literal(String.valueOf(signals[i])),
                        x, y + NODE_RADIUS + 2, 0x00FFFFFF | alpha);
            }
        }

        pose.popPose();
    }

    private static void drawLine(GuiGraphics graphics, int x1, int y1, int x2, int y2, int color) {
        int steps = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        if (steps == 0) {
            graphics.fill(x1 - 1, y1 - 1, x1 + 1, y1 + 1, color);
            return;
        }
        for (int i = 0; i <= steps; i++) {
            int x = x1 + (x2 - x1) * i / steps;
            int y = y1 + (y2 - y1) * i / steps;
            graphics.fill(x - 1, y - 1, x + 1, y + 1, color);
        }
    }
}
