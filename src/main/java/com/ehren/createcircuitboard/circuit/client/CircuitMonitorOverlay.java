package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.circuit.CircuitMonitorItem;
import com.ehren.createcircuitboard.circuit.network.CircuitSyncPayload;
import com.ehren.createcircuitboard.circuit.network.RequestCircuitMonitorSyncPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Non-blocking live view of a linked circuit board while playing. */
public final class CircuitMonitorOverlay {
    private static boolean visible;
    private static BlockPos boardPos;
    private static List<CircuitSyncPayload.NodeData> nodes = List.of();
    private static List<CircuitSyncPayload.WireData> wires = List.of();
    private static final Map<Integer, CircuitSyncPayload.NodeData> byId = new HashMap<>();
    private static CircuitMonitorRenderer.Viewport viewport =
            new CircuitMonitorRenderer.Viewport(1.0f, 0, 0, 0, 0);

    private CircuitMonitorOverlay() {
    }

    public static void show(BlockPos pos) {
        boardPos = pos.immutable();
        visible = true;
        nodes = List.of();
        wires = List.of();
        byId.clear();
    }

    public static void toggle(ItemStack stack) {
        Optional<BlockPos> linked = CircuitMonitorItem.linkedBoard(stack);
        if (linked.isEmpty()) {
            return;
        }
        if (visible && boardPos != null && boardPos.equals(linked.get())) {
            visible = false;
            return;
        }
        show(linked.get());
        requestSync();
    }

    public static void hide() {
        visible = false;
    }

    public static boolean isVisible() {
        return visible && boardPos != null;
    }

    public static boolean accepts(BlockPos pos) {
        return boardPos != null && boardPos.equals(pos);
    }

    public static void applySync(CircuitSyncPayload payload) {
        if (!accepts(payload.boardPos())) {
            return;
        }
        nodes = payload.nodes();
        wires = payload.wires();
        byId.clear();
        nodes.forEach(node -> byId.put(node.id(), node));
        int graphWidth = panelWidth() - 8;
        int graphHeight = panelHeight() - 30;
        viewport = CircuitMonitorRenderer.fitViewport(nodes, graphWidth, graphHeight);
    }

    public static void tick() {
        if (!visible) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        Optional<BlockPos> linked = activeLinkedBoard(minecraft);
        if (linked.isEmpty()) {
            visible = false;
            boardPos = null;
            nodes = List.of();
            wires = List.of();
            byId.clear();
            return;
        }
        if (boardPos == null || !boardPos.equals(linked.get())) {
            boardPos = linked.get().immutable();
            nodes = List.of();
            wires = List.of();
            byId.clear();
        }
        requestSync();
    }

    private static void requestSync() {
        if (boardPos != null) {
            PacketDistributor.sendToServer(new RequestCircuitMonitorSyncPayload(boardPos));
        }
    }

    private static Optional<BlockPos> activeLinkedBoard(Minecraft minecraft) {
        ItemStack main = minecraft.player.getMainHandItem();
        if (CircuitMonitorItem.isLinked(main)) {
            return CircuitMonitorItem.linkedBoard(main);
        }
        ItemStack off = minecraft.player.getOffhandItem();
        if (CircuitMonitorItem.isLinked(off)) {
            return CircuitMonitorItem.linkedBoard(off);
        }
        for (ItemStack stack : minecraft.player.getInventory().items) {
            if (CircuitMonitorItem.isLinked(stack)) {
                return CircuitMonitorItem.linkedBoard(stack);
            }
        }
        return Optional.empty();
    }

    public static void render(GuiGraphics graphics) {
        if (!isVisible()) {
            return;
        }
        int panelWidth = panelWidth();
        int panelHeight = panelHeight();
        int left = Minecraft.getInstance().getWindow().getGuiScaledWidth() - panelWidth - 10;
        int top = 10;
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xA8101018);
        graphics.renderOutline(left, top, panelWidth, panelHeight, 0xCC6A6A78);
        graphics.fill(left + 1, top + 1, left + panelWidth - 1, top + 22, 0xB01A1A24);
        graphics.drawString(Minecraft.getInstance().font,
                Component.translatable("gui.createcircuitboard.circuit_monitor.title"),
                left + 8, top + 7, 0xFFFFFF);
        String subtitle = Component.translatable("gui.createcircuitboard.circuit_monitor.node_count",
                nodes.size()).getString();
        graphics.drawString(Minecraft.getInstance().font, subtitle,
                left + panelWidth - 8 - Minecraft.getInstance().font.width(subtitle), top + 7, 0xFFAAAAAA);
        int graphLeft = left + 4;
        int graphTop = top + 24;
        int graphWidth = panelWidth - 8;
        int graphHeight = panelHeight - 28;
        graphics.enableScissor(graphLeft, graphTop, graphLeft + graphWidth, graphTop + graphHeight);
        CircuitMonitorRenderer.renderGraph(graphics, boardPos, graphLeft, graphTop, graphWidth, graphHeight,
                nodes, wires, byId, viewport);
        graphics.disableScissor();
    }

    private static int panelWidth() {
        return Math.min(420, Math.max(200, Minecraft.getInstance().getWindow().getGuiScaledWidth() * 2 / 5));
    }

    private static int panelHeight() {
        return Math.min(320, Math.max(160, Minecraft.getInstance().getWindow().getGuiScaledHeight() * 9 / 20));
    }
}
