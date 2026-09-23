package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import com.ehren.createcircuitboard.circuit.network.CircuitSyncPayload;
import com.ehren.createcircuitboard.circuit.network.RequestCircuitMonitorSyncPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Read-only, automatically fitted view of a live circuit board. */
public final class CircuitMonitorScreen extends Screen {
    private final BlockPos boardPos;
    private List<CircuitSyncPayload.NodeData> nodes = List.of();
    private List<CircuitSyncPayload.WireData> wires = List.of();
    private final Map<Integer, CircuitSyncPayload.NodeData> byId = new HashMap<>();
    private int ticks;
    private float scale = 1.0f;
    private int minX;
    private int minY;

    public CircuitMonitorScreen(BlockPos boardPos) {
        super(Component.translatable("gui.createcircuitboard.circuit_monitor.title"));
        this.boardPos = boardPos;
    }

    public BlockPos getBoardPos() {
        return boardPos;
    }

    public void applySync(CircuitSyncPayload payload) {
        nodes = payload.nodes();
        wires = payload.wires();
        byId.clear();
        nodes.forEach(node -> byId.put(node.id(), node));
        fitView();
    }

    private void fitView() {
        if (nodes.isEmpty() || width <= 0 || height <= 0) {
            scale = 1.0f;
            return;
        }
        minX = nodes.stream().mapToInt(CircuitSyncPayload.NodeData::gridX).min().orElse(0);
        minY = nodes.stream().mapToInt(CircuitSyncPayload.NodeData::gridY).min().orElse(0);
        int maxX = nodes.stream().mapToInt(CircuitSyncPayload.NodeData::gridX).max().orElse(0);
        int maxY = nodes.stream().mapToInt(CircuitSyncPayload.NodeData::gridY).max().orElse(0);
        float availableWidth = Math.max(80, width - 48);
        float availableHeight = Math.max(80, height - 72);
        scale = Math.min(availableWidth / Math.max(1, (maxX - minX + 2) * 24.0f),
                availableHeight / Math.max(1, (maxY - minY + 2) * 24.0f));
        scale = Math.min(2.0f, Math.max(0.35f, scale));
    }

    private int x(CircuitSyncPayload.NodeData node) {
        return Math.round(width / 2.0f + (node.gridX() - (minX + maxX()) / 2.0f) * 24.0f * scale);
    }

    private int y(CircuitSyncPayload.NodeData node) {
        return Math.round(height / 2.0f + (node.gridY() - (minY + maxY()) / 2.0f) * 24.0f * scale);
    }

    private int maxX() {
        return nodes.stream().mapToInt(CircuitSyncPayload.NodeData::gridX).max().orElse(minX);
    }

    private int maxY() {
        return nodes.stream().mapToInt(CircuitSyncPayload.NodeData::gridY).max().orElse(minY);
    }

    @Override
    public void tick() {
        super.tick();
        if (++ticks % 5 == 0) {
            PacketDistributor.sendToServer(new RequestCircuitMonitorSyncPayload(boardPos));
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xEE151515);
        graphics.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
        for (CircuitSyncPayload.WireData wire : wires) {
            CircuitSyncPayload.NodeData from = byId.get(wire.fromNodeId());
            CircuitSyncPayload.NodeData to = byId.get(wire.toNodeId());
            if (from != null && to != null) {
                drawLine(graphics, x(from), y(from), x(to), y(to), 0xFF777777);
            }
        }
        int radius = Math.max(3, Math.round(8 * scale));
        for (CircuitSyncPayload.NodeData node : nodes) {
            int nodeX = x(node);
            int nodeY = y(node);
            int color = node.signal() > 0 ? 0xFF55DD55 : colorForKind(node.kindEnum());
            graphics.fill(nodeX - radius, nodeY - radius, nodeX + radius, nodeY + radius, color);
            graphics.renderOutline(nodeX - radius, nodeY - radius, radius * 2, radius * 2, 0xFF000000);
            graphics.drawCenteredString(font, labelForKind(node.kindEnum()), nodeX,
                    nodeY - radius - 10, 0xFFFFFF);
            if (node.signal() > 0) {
                graphics.drawCenteredString(font, String.valueOf(node.signal()), nodeX,
                        nodeY + radius + 2, 0xFFFFFF);
            }
        }
        graphics.drawCenteredString(font, Component.literal(nodes.size() + " nodes"), width / 2, height - 20, 0xAAAAAA);
    }

    private void drawLine(GuiGraphics graphics, int x1, int y1, int x2, int y2, int color) {
        int steps = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        for (int i = 0; i <= steps; i++) {
            float t = steps == 0 ? 0 : (float) i / steps;
            graphics.fill(Math.round(x1 + (x2 - x1) * t), Math.round(y1 + (y2 - y1) * t),
                    Math.round(x1 + (x2 - x1) * t) + 2, Math.round(y1 + (y2 - y1) * t) + 2, color);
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
            default -> kind.name().replace("_GATE", "");
        };
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
