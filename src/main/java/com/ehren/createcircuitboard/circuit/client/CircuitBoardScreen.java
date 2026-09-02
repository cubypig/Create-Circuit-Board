package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import com.ehren.createcircuitboard.circuit.network.AddNodePayload;
import com.ehren.createcircuitboard.circuit.network.CircuitSyncPayload;
import com.ehren.createcircuitboard.circuit.network.RemoveNodePayload;
import com.ehren.createcircuitboard.circuit.network.SetNodeFrequencyPayload;
import com.ehren.createcircuitboard.circuit.network.SetNodeConfigValuePayload;
import com.ehren.createcircuitboard.circuit.network.SetNodeKindPayload;
import com.ehren.createcircuitboard.circuit.network.SetNodeLabelPayload;
import com.ehren.createcircuitboard.circuit.network.SetWirePayload;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Scrollable/zoomable grid screen for placing and wiring circuit board nodes (redstone links + logic gates).
 * All grid state is authoritative on the server; this screen only renders the last
 * {@link CircuitSyncPayload} received and sends action packets for edits.
 *
 * Frequency assignment uses drag-and-drop: the player's hotbar is rendered along the bottom of the
 * screen, and dragging an item from a hotbar slot onto a redstone-link node's frequency icon assigns
 * that item as the frequency key (the item itself is never consumed, matching Create's redstone link).
 */
public class CircuitBoardScreen extends Screen {
    private static final int BASE_CELL_SIZE = 24;
    private static final int NODE_RADIUS = 8;
    private static final float MIN_ZOOM = 0.5f;
    private static final float MAX_ZOOM = 2.5f;
    private static final int HOTBAR_SLOT_SIZE = 20;
    private static final int HOTBAR_Y_MARGIN = 8;

    private final BlockPos boardPos;
    private List<CircuitSyncPayload.NodeData> nodes = new ArrayList<>();
    private List<CircuitSyncPayload.WireData> wires = new ArrayList<>();

    private double panX;
    private double panY;
    private float zoom = 1.0f;

    private boolean dragging;
    private double dragStartMouseX;
    private double dragStartMouseY;
    private double dragStartPanX;
    private double dragStartPanY;

    /** First node clicked while wiring (right-click and drag to another node to connect). */
    private Integer wireStartNodeId;

    private Button kindButton;
    private CircuitNodeKind placeKind = CircuitNodeKind.SEND;
    private boolean kindDropdownOpen;
    private int kindDropdownScroll;
    private boolean showWireFlow = true;
    private static final int KIND_BUTTON_X = 10;
    private static final int KIND_BUTTON_Y = 10;
    private static final int KIND_BUTTON_WIDTH = 160;
    private static final int KIND_BUTTON_HEIGHT = 20;
    private static final int KIND_OPTION_HEIGHT = 18;
    private static final int KIND_DROPDOWN_MAX_VISIBLE = 10;

    /** Index of hotbar slot currently being dragged, or -1 if none. */
    private int draggingHotbarSlot = -1;

    private EditBox labelEditBox;
    private Integer labelEditingNodeId;

    public CircuitBoardScreen(BlockPos boardPos) {
        super(Component.translatable("gui.createcircuitboard.circuit_board.title"));
        this.boardPos = boardPos;
    }

    public BlockPos getBoardPos() {
        return boardPos;
    }

    public void applySync(CircuitSyncPayload payload) {
        this.nodes = payload.nodes();
        this.wires = payload.wires();
    }

    @Override
    protected void init() {
        kindButton = Button.builder(placeKindLabel(), button -> kindDropdownOpen = !kindDropdownOpen)
                .bounds(KIND_BUTTON_X, KIND_BUTTON_Y, KIND_BUTTON_WIDTH, KIND_BUTTON_HEIGHT).build();
        addRenderableWidget(kindButton);

        addRenderableWidget(Button.builder(Component.translatable("gui.createcircuitboard.circuit_board.reset_view"), button -> {
            panX = 0;
            panY = 0;
            zoom = 1.0f;
        }).bounds(180, 10, 100, 20).build());

        Button flowButton = Button.builder(flowToggleLabel(), button -> {
            showWireFlow = !showWireFlow;
            button.setMessage(flowToggleLabel());
        }).bounds(290, 10, 140, 20).build();
        addRenderableWidget(flowButton);
    }

    private Component flowToggleLabel() {
        return Component.translatable("gui.createcircuitboard.circuit_board.toggle_flow",
                Component.translatable(showWireFlow
                        ? "gui.createcircuitboard.circuit_board.toggle_on"
                        : "gui.createcircuitboard.circuit_board.toggle_off"));
    }

    private Component placeKindLabel() {
        return Component.translatable("gui.createcircuitboard.circuit_board.place_kind",
                Component.translatable("gui.createcircuitboard.circuit_board.kind." + placeKind.name().toLowerCase(java.util.Locale.ROOT)));
    }

    private static CircuitNodeKind nextKind(CircuitNodeKind kind) {
        CircuitNodeKind[] values = CircuitNodeKind.values();
        return values[(kind.ordinal() + 1) % values.length];
    }

    private void drawKindDropdown(GuiGraphics graphics, int mouseX, int mouseY) {
        CircuitNodeKind[] values = CircuitNodeKind.values();
        int visibleCount = Math.min(values.length, KIND_DROPDOWN_MAX_VISIBLE);
        int optionY = KIND_BUTTON_Y + KIND_BUTTON_HEIGHT;
        int panelHeight = visibleCount * KIND_OPTION_HEIGHT;
        graphics.fill(KIND_BUTTON_X, optionY, KIND_BUTTON_X + KIND_BUTTON_WIDTH, optionY + panelHeight, 0xFF000000);
        graphics.renderOutline(KIND_BUTTON_X, optionY, KIND_BUTTON_WIDTH, panelHeight, 0xFFFFFFFF);
        // Force the panel background to actually draw now so later content (scrollable rows,
        // scrollbar, tooltip) reliably paints on top of it instead of racing with earlier text batches.
        graphics.flush();

        int scroll = clampedKindScroll();
        CircuitNodeKind hoveredKind = null;
        graphics.enableScissor(KIND_BUTTON_X, optionY, KIND_BUTTON_X + KIND_BUTTON_WIDTH, optionY + panelHeight);
        for (int i = 0; i < visibleCount; i++) {
            int index = scroll + i;
            if (index >= values.length) {
                break;
            }
            int y = optionY + i * KIND_OPTION_HEIGHT;
            boolean hovered = mouseX >= KIND_BUTTON_X && mouseX < KIND_BUTTON_X + KIND_BUTTON_WIDTH
                    && mouseY >= y && mouseY < y + KIND_OPTION_HEIGHT;
            if (hovered) {
                graphics.fill(KIND_BUTTON_X, y, KIND_BUTTON_X + KIND_BUTTON_WIDTH, y + KIND_OPTION_HEIGHT, 0xFF555555);
                hoveredKind = values[index];
            }
            Component label = Component.translatable("gui.createcircuitboard.circuit_board.kind." + values[index].name().toLowerCase(java.util.Locale.ROOT));
            graphics.drawString(font, label, KIND_BUTTON_X + 6, y + (KIND_OPTION_HEIGHT - 8) / 2, 0xFFFFFF);
        }
        // Flush while the scissor rect is still active: GuiGraphics only actually submits buffered
        // draws (like the text above) at flush time, so disabling the scissor first would let those
        // rows draw unclipped against whatever scissor happens to be active later.
        graphics.flush();
        graphics.disableScissor();

        // Small scrollbar thumb on the right edge, only shown when there's more to scroll than fits.
        int maxScroll = values.length - visibleCount;
        if (maxScroll > 0) {
            int trackX = KIND_BUTTON_X + KIND_BUTTON_WIDTH - 3;
            int thumbHeight = Math.max(10, panelHeight * visibleCount / values.length);
            int thumbY = optionY + (panelHeight - thumbHeight) * scroll / maxScroll;
            graphics.fill(trackX, optionY, trackX + 3, optionY + panelHeight, 0x40FFFFFF);
            graphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbHeight, 0xFFCCCCCC);
        }

        // Draw the hovered option's explanation as a tooltip, after (on top of) the dropdown panel itself.
        if (hoveredKind != null) {
            Component description = Component.translatable(
                    "gui.createcircuitboard.circuit_board.kind." + hoveredKind.name().toLowerCase(java.util.Locale.ROOT) + ".desc");
            graphics.renderTooltip(font, java.util.List.of(description), java.util.Optional.empty(), mouseX, mouseY);
        }
    }

    private int clampedKindScroll() {
        int maxScroll = Math.max(0, CircuitNodeKind.values().length - KIND_DROPDOWN_MAX_VISIBLE);
        return Math.max(0, Math.min(maxScroll, kindDropdownScroll));
    }

    /** Whether the mouse is currently over the open dropdown's panel (used to steal scroll from zoom). */
    private boolean isOverKindDropdown(double mouseX, double mouseY) {
        if (!kindDropdownOpen) {
            return false;
        }
        int visibleCount = Math.min(CircuitNodeKind.values().length, KIND_DROPDOWN_MAX_VISIBLE);
        int optionY = KIND_BUTTON_Y + KIND_BUTTON_HEIGHT;
        int panelHeight = visibleCount * KIND_OPTION_HEIGHT;
        return mouseX >= KIND_BUTTON_X && mouseX < KIND_BUTTON_X + KIND_BUTTON_WIDTH
                && mouseY >= optionY && mouseY < optionY + panelHeight;
    }

    /** Returns the kind option under the mouse while the dropdown is open, or null. */
    private CircuitNodeKind kindOptionAt(double mouseX, double mouseY) {
        CircuitNodeKind[] values = CircuitNodeKind.values();
        int visibleCount = Math.min(values.length, KIND_DROPDOWN_MAX_VISIBLE);
        int optionY = KIND_BUTTON_Y + KIND_BUTTON_HEIGHT;
        if (mouseX < KIND_BUTTON_X || mouseX >= KIND_BUTTON_X + KIND_BUTTON_WIDTH) {
            return null;
        }
        int row = (int) ((mouseY - optionY) / KIND_OPTION_HEIGHT);
        if (mouseY < optionY || row < 0 || row >= visibleCount) {
            return null;
        }
        int index = clampedKindScroll() + row;
        if (index < 0 || index >= values.length) {
            return null;
        }
        return values[index];
    }

    private float cellSize() {
        return BASE_CELL_SIZE * zoom;
    }

    private int gridOriginX() {
        return width / 2 + (int) panX;
    }

    private int gridOriginY() {
        return height / 2 + (int) panY;
    }

    private int screenXForGrid(int gridX) {
        return gridOriginX() + Math.round(gridX * cellSize());
    }

    private int screenYForGrid(int gridY) {
        return gridOriginY() + Math.round(gridY * cellSize());
    }

    private int gridXForScreen(double screenX) {
        return Math.round((float) ((screenX - gridOriginX()) / cellSize()));
    }

    private int gridYForScreen(double screenY) {
        return Math.round((float) ((screenY - gridOriginY()) / cellSize()));
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
        // Intentionally skip the vanilla blur post-process; it made the grid look blurry.
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xEE151515);
        drawGridLines(graphics);
        drawWires(graphics, partialTick);
        drawWirePreview(graphics, mouseX, mouseY, partialTick);
        drawNodes(graphics, mouseX, mouseY);
        super.render(graphics, mouseX, mouseY, partialTick);

        // Skip the basic-controls hint entirely while the dropdown is open: it sits in the exact
        // same screen region as the dropdown panel, and relying on draw order to hide it behind
        // the panel has proven fragile (GuiGraphics batches fills/text independently and can
        // resolve them out of submission order). Simplest reliable fix: don't draw both at once.
        if (!kindDropdownOpen) {
            if (wireStartNodeId != null) {
                drawFittedString(graphics, Component.translatable("gui.createcircuitboard.circuit_board.wiring_hint"), 10, 36, 0xFFFFFF);
            } else {
                drawFittedString(graphics, Component.translatable("gui.createcircuitboard.circuit_board.place_hint"), 10, 36, 0xAAAAAA);
            }
            // Force already-queued text to actually draw now, so it renders behind (not on top of)
            // anything filled afterward (GuiGraphics batches text separately and flushes it out of call order).
            graphics.flush();
        }

        if (kindDropdownOpen) {
            drawKindDropdown(graphics, mouseX, mouseY);
            graphics.flush();
        }

        drawHotbar(graphics, mouseX, mouseY);
        if (draggingHotbarSlot >= 0 && minecraft != null) {
            FreqHit hit = freqHitAt(mouseX, mouseY);
            if (hit != null) {
                int radius = Math.max(3, Math.round(NODE_RADIUS * zoom));
                int x = screenXForGrid(hit.node().gridX());
                int slotX = (hit.firstSlot() ? x - radius - 8 : x + radius - 8);
                int slotY = screenYForGrid(hit.node().gridY()) - 8;
                graphics.renderOutline(slotX - 1, slotY - 1, 18, 18, 0xFFFFFF00);
            }
            ItemStack dragged = minecraft.player.getInventory().getItem(draggingHotbarSlot);
            if (!dragged.isEmpty()) {
                graphics.renderItem(dragged, mouseX - 8, mouseY - 8);
            }
        }
    }

    /**
     * Draws text scaled down (never up) so it always fits within the screen width, regardless of
     * the player's GUI scale setting (at higher GUI scales, {@link #width} shrinks in GUI units
     * while the hint strings' pixel width stays fixed, causing them to run off-screen otherwise).
     */
    private void drawFittedString(GuiGraphics graphics, Component text, int x, int y, int color) {
        int maxWidth = width - x - 10;
        int textWidth = font.width(text);
        float scale = textWidth > maxWidth && textWidth > 0 ? (float) maxWidth / textWidth : 1.0f;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.drawString(font, text, 0, 0, color);
        graphics.pose().popPose();
    }

    private void drawGridLines(GuiGraphics graphics) {
        int cell = Math.round(cellSize());
        if (cell < 4) {
            return;
        }
        int originX = gridOriginX() % cell;
        int originY = gridOriginY() % cell;
        int color = 0x30FFFFFF;
        for (int x = originX; x < width; x += cell) {
            graphics.vLine(x, 0, height, color);
        }
        for (int y = originY; y < height; y += cell) {
            graphics.hLine(0, width, y, color);
        }
    }

    /** Ticks (at 20/s) for one glow pulse to travel the full length of a wire. */
    private static final float GLOW_PERIOD_TICKS = 30f;

    private void drawWires(GuiGraphics graphics, float partialTick) {
        float animTime = currentAnimTime(partialTick);
        for (CircuitSyncPayload.WireData wire : wires) {
            CircuitSyncPayload.NodeData from = findNode(wire.fromNodeId());
            CircuitSyncPayload.NodeData to = findNode(wire.toNodeId());
            if (from == null || to == null) {
                continue;
            }
            int x1 = screenXForGrid(from.gridX());
            int y1 = screenYForGrid(from.gridY());
            int x2 = screenXForGrid(to.gridX());
            int y2 = screenYForGrid(to.gridY());
            boolean powered = from.signal() > 0;
            drawLine(graphics, x1, y1, x2, y2, powered ? 0xFF993333 : 0xFF551A1A);
            if (showWireFlow) {
                drawFlowGlow(graphics, x1, y1, x2, y2, animTime, 1.0f);
            }
        }
    }

    /** Renders a preview of the wire that would be placed while wiring, from the start node to the cursor. */
    private void drawWirePreview(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (wireStartNodeId == null) {
            return;
        }
        CircuitSyncPayload.NodeData start = findNode(wireStartNodeId);
        if (start == null) {
            return;
        }
        int x1 = screenXForGrid(start.gridX());
        int y1 = screenYForGrid(start.gridY());
        drawLine(graphics, x1, y1, mouseX, mouseY, 0x80AA3333);
        if (showWireFlow) {
            drawFlowGlow(graphics, x1, y1, mouseX, mouseY, currentAnimTime(partialTick), 0.6f);
        }
    }

    private float currentAnimTime(float partialTick) {
        long gameTime = (minecraft != null && minecraft.level != null) ? minecraft.level.getGameTime() : 0L;
        return gameTime + partialTick;
    }

    /** Draws a soft yellow glow blob sliding from (x1,y1) to (x2,y2), showing the direction current flows. */
    private void drawFlowGlow(GuiGraphics graphics, int x1, int y1, int x2, int y2, float animTime, float alpha) {
        double length = Math.hypot(x2 - x1, y2 - y1);
        if (length < 1) {
            return;
        }
        float phase = (animTime % GLOW_PERIOD_TICKS) / GLOW_PERIOD_TICKS;
        int px = x1 + Math.round((x2 - x1) * phase);
        int py = y1 + Math.round((y2 - y1) * phase);
        graphics.fill(px - 3, py - 3, px + 4, py + 4, withAlpha(0xFFEE66, alpha * 0.25f));
        graphics.fill(px - 1, py - 1, px + 2, py + 2, withAlpha(0xFFFFCC, alpha * 0.85f));
    }

    private static int withAlpha(int rgb, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255)));
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    private void drawLine(GuiGraphics graphics, int x1, int y1, int x2, int y2, int color) {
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

    private static int colorForKind(CircuitNodeKind kind) {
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
        };
    }

    private void drawNodes(GuiGraphics graphics, int mouseX, int mouseY) {
        int radius = Math.max(3, Math.round(NODE_RADIUS * zoom));
        for (CircuitSyncPayload.NodeData node : nodes) {
            int x = screenXForGrid(node.gridX());
            int y = screenYForGrid(node.gridY());
            CircuitNodeKind kind = node.kindEnum();
            int color = colorForKind(kind);
            if (wireStartNodeId != null && wireStartNodeId == node.id()) {
                color = 0xFFFFAA00;
            }
            graphics.fill(x - radius, y - radius, x + radius, y + radius, color);
            graphics.renderOutline(x - radius, y - radius, radius * 2, radius * 2, 0xFF000000);
            int kindLabelY = y - radius - 10;
            if (!node.label().isEmpty()) {
                graphics.drawCenteredString(font, Component.literal(node.label()), x, kindLabelY - 10, 0xFFFF55);
            }
            graphics.drawCenteredString(font, labelForKind(kind), x, kindLabelY, 0xFFFFFF);

            if (kind.isRedstoneLink()) {
                renderFrequencyIcon(graphics, node.freqFirst(), x - radius - 8, y - 8);
                renderFrequencyIcon(graphics, node.freqLast(), x + radius - 8, y - 8);
            }

            if (node.signal() > 0) {
                graphics.drawCenteredString(font, Component.literal(String.valueOf(node.signal())), x, y + radius + 2, 0xFFFFFF);
            }

            if (kind.isConfigurable()) {
                graphics.drawCenteredString(font, Component.literal("[" + node.configValue() + "]"), x, y + radius + 12, 0xFFFF55);
            }
        }
    }

    private void renderFrequencyIcon(GuiGraphics graphics, ItemStack stack, int x, int y) {
        graphics.fill(x - 1, y - 1, x + 17, y + 17, 0x60000000);
        if (stack.isEmpty()) {
            return;
        }
        RenderSystem.enableDepthTest();
        graphics.renderItem(stack, x, y);
        graphics.renderItemDecorations(font, stack, x, y);
    }

    private CircuitSyncPayload.NodeData findNode(int id) {
        for (CircuitSyncPayload.NodeData node : nodes) {
            if (node.id() == id) {
                return node;
            }
        }
        return null;
    }

    private CircuitSyncPayload.NodeData nodeAt(double mouseX, double mouseY) {
        int radius = Math.max(3, Math.round(NODE_RADIUS * zoom));
        for (CircuitSyncPayload.NodeData node : nodes) {
            int x = screenXForGrid(node.gridX());
            int y = screenYForGrid(node.gridY());
            if (Math.abs(mouseX - x) <= radius && Math.abs(mouseY - y) <= radius) {
                return node;
            }
        }
        return null;
    }

    /** Finds a node+slot pair whose frequency icon is under the given point, scanning all nodes (not just the one under the cursor). */
    private FreqHit freqHitAt(double mouseX, double mouseY) {
        int radius = Math.max(3, Math.round(NODE_RADIUS * zoom));
        int pad = 4;
        for (CircuitSyncPayload.NodeData node : nodes) {
            if (!node.kindEnum().isRedstoneLink()) {
                continue;
            }
            int x = screenXForGrid(node.gridX());
            int y = screenYForGrid(node.gridY());
            int firstX = x - radius - 8;
            int lastX = x + radius - 8;
            int iconY = y - 8;
            if (mouseY >= iconY - pad && mouseY <= iconY + 16 + pad) {
                if (mouseX >= firstX - pad && mouseX <= firstX + 16 + pad) {
                    return new FreqHit(node, true);
                }
                if (mouseX >= lastX - pad && mouseX <= lastX + 16 + pad) {
                    return new FreqHit(node, false);
                }
            }
        }
        return null;
    }

    private record FreqHit(CircuitSyncPayload.NodeData node, boolean firstSlot) {
    }

    private int hotbarSlotAt(double mouseX, double mouseY) {
        if (minecraft == null) {
            return -1;
        }
        int slots = 9;
        int totalWidth = slots * HOTBAR_SLOT_SIZE;
        int startX = width / 2 - totalWidth / 2;
        int y = height - HOTBAR_SLOT_SIZE - HOTBAR_Y_MARGIN;
        if (mouseY < y || mouseY > y + HOTBAR_SLOT_SIZE) {
            return -1;
        }
        int relativeX = (int) (mouseX - startX);
        if (relativeX < 0 || relativeX >= totalWidth) {
            return -1;
        }
        return relativeX / HOTBAR_SLOT_SIZE;
    }

    private void drawHotbar(GuiGraphics graphics, int mouseX, int mouseY) {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        int slots = 9;
        int totalWidth = slots * HOTBAR_SLOT_SIZE;
        int startX = width / 2 - totalWidth / 2;
        int y = height - HOTBAR_SLOT_SIZE - HOTBAR_Y_MARGIN;
        Inventory inventory = minecraft.player.getInventory();
        for (int i = 0; i < slots; i++) {
            int x = startX + i * HOTBAR_SLOT_SIZE;
            graphics.fill(x, y, x + HOTBAR_SLOT_SIZE, y + HOTBAR_SLOT_SIZE, 0x80000000);
            graphics.renderOutline(x, y, HOTBAR_SLOT_SIZE, HOTBAR_SLOT_SIZE, 0xFF888888);
            if (i == draggingHotbarSlot) {
                continue;
            }
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) {
                graphics.renderItem(stack, x + 2, y + 2);
                graphics.renderItemDecorations(font, stack, x + 2, y + 2);
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (labelEditBox != null && !labelEditBox.isMouseOver(mouseX, mouseY)) {
            // Clicking anywhere outside the rename box confirms and closes it.
            closeLabelEditor(true);
            return true;
        }

        if (kindDropdownOpen) {
            CircuitNodeKind option = kindOptionAt(mouseX, mouseY);
            if (option != null) {
                placeKind = option;
                kindButton.setMessage(placeKindLabel());
            }
            kindDropdownOpen = false;
            return true;
        }

        int hotbarSlot = hotbarSlotAt(mouseX, mouseY);
        if (hotbarSlot >= 0 && button == 0) {
            draggingHotbarSlot = hotbarSlot;
            return true;
        }

        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (mouseY < 34) {
            return false;
        }

        CircuitSyncPayload.NodeData clicked = nodeAt(mouseX, mouseY);

        if (button == 0) {
            if (clicked == null) {
                int gridX = gridXForScreen(mouseX);
                int gridY = gridYForScreen(mouseY);
                PacketDistributor.sendToServer(new AddNodePayload(boardPos, gridX, gridY, placeKind.ordinal()));
            } else if (hasControlDown()) {
                // Ctrl+click an existing node to rename it (cosmetic label shown above it).
                openLabelEditor(clicked);
            } else if (hasShiftDown()) {
                // Shift-click an existing node to cycle its kind.
                PacketDistributor.sendToServer(new SetNodeKindPayload(boardPos, clicked.id(), nextKind(clicked.kindEnum()).ordinal()));
            } else {
                // Plain left-click on an existing node removes it.
                PacketDistributor.sendToServer(new RemoveNodePayload(boardPos, clicked.id()));
            }
            return true;
        } else if (button == 1) {
            // Right click: start/finish wiring between two nodes.
            if (clicked != null) {
                if (wireStartNodeId == null) {
                    wireStartNodeId = clicked.id();
                } else if (wireStartNodeId == clicked.id()) {
                    wireStartNodeId = null;
                } else {
                    PacketDistributor.sendToServer(new SetWirePayload(boardPos, wireStartNodeId, clicked.id(), true));
                    wireStartNodeId = null;
                }
            } else {
                wireStartNodeId = null;
            }
            return true;
        } else if (button == 2) {
            // Middle click: start panning the camera (handled in mouseDragged).
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingHotbarSlot >= 0) {
            return true;
        }
        if (button == 2 && mouseY >= 34) {
            if (!dragging) {
                dragging = true;
                dragStartMouseX = mouseX;
                dragStartMouseY = mouseY;
                dragStartPanX = panX;
                dragStartPanY = panY;
            }
            panX = dragStartPanX + (mouseX - dragStartMouseX);
            panY = dragStartPanY + (mouseY - dragStartMouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = false;
        if (draggingHotbarSlot >= 0 && button == 0) {
            int slot = draggingHotbarSlot;
            draggingHotbarSlot = -1;
            if (minecraft != null && minecraft.player != null) {
                ItemStack stack = minecraft.player.getInventory().getItem(slot);
                if (!stack.isEmpty()) {
                    FreqHit hit = freqHitAt(mouseX, mouseY);
                    if (hit != null) {
                        assignFrequency(hit.node().id(), hit.firstSlot(), stack.copyWithCount(1));
                    }
                }
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (isOverKindDropdown(mouseX, mouseY)) {
            // Scroll the dropdown list instead of zooming the grid while the cursor is over it.
            int maxScroll = Math.max(0, CircuitNodeKind.values().length - KIND_DROPDOWN_MAX_VISIBLE);
            kindDropdownScroll = Math.max(0, Math.min(maxScroll, kindDropdownScroll - (int) Math.signum(scrollY)));
            return true;
        }

        if (hasShiftDown()) {
            CircuitSyncPayload.NodeData hovered = nodeAt(mouseX, mouseY);
            if (hovered != null && hovered.kindEnum().isConfigurable()) {
                int delta = (int) Math.signum(scrollY);
                // The server re-clamps per-kind (e.g. 0-15 for Constant/Threshold, 2-8 steps for
                // Sequencer); we only need to avoid sending obviously-negative values here.
                int newValue = Math.max(0, hovered.configValue() + delta);
                PacketDistributor.sendToServer(new SetNodeConfigValuePayload(boardPos, hovered.id(), newValue));
                return true;
            }
        }
        float newZoom = (float) (zoom + scrollY * 0.1);
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, newZoom));
        return true;
    }

    /** Assigns the dragged item to a node's frequency slot. */
    public void assignFrequency(int nodeId, boolean firstSlot, ItemStack stack) {
        PacketDistributor.sendToServer(new SetNodeFrequencyPayload(boardPos, nodeId, firstSlot, stack));
    }

    /** Opens a small text box (pre-filled with the node's current label) for renaming it, e.g. "Left Aileron". */
    private void openLabelEditor(CircuitSyncPayload.NodeData node) {
        closeLabelEditor(true);
        labelEditingNodeId = node.id();
        labelEditBox = new EditBox(font, width / 2 - 100, height / 2 - 10, 200, 20,
                Component.translatable("gui.createcircuitboard.circuit_board.label_prompt"));
        labelEditBox.setMaxLength(24);
        labelEditBox.setValue(node.label());
        addRenderableWidget(labelEditBox);
        setFocused(labelEditBox);
    }

    private void closeLabelEditor(boolean save) {
        if (labelEditBox != null) {
            if (save && labelEditingNodeId != null) {
                PacketDistributor.sendToServer(new SetNodeLabelPayload(boardPos, labelEditingNodeId, labelEditBox.getValue()));
            }
            removeWidget(labelEditBox);
            labelEditBox = null;
        }
        labelEditingNodeId = null;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (labelEditBox != null) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                closeLabelEditor(true);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                closeLabelEditor(false);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
