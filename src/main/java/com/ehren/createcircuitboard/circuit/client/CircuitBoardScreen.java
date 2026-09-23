package com.ehren.createcircuitboard.circuit.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ehren.createcircuitboard.circuit.CircuitBlueprint;
import com.ehren.createcircuitboard.circuit.CircuitBoardBlockEntity;
import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import com.ehren.createcircuitboard.circuit.network.AddNodePayload;
import com.ehren.createcircuitboard.circuit.network.CircuitSyncPayload;
import com.ehren.createcircuitboard.circuit.network.MoveNodePayload;
import com.ehren.createcircuitboard.circuit.network.RemoveNodePayload;
import com.ehren.createcircuitboard.circuit.network.LoadCircuitPayload;
import com.ehren.createcircuitboard.circuit.network.SetNodeFrequencyPayload;
import com.ehren.createcircuitboard.circuit.network.SetNodeConfigValuePayload;
import com.ehren.createcircuitboard.circuit.network.SetNodeKindPayload;
import com.ehren.createcircuitboard.circuit.network.SetNodeLabelPayload;
import com.ehren.createcircuitboard.circuit.network.SetWirePayload;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
    private static final int HOTBAR_SLOT_COUNT = 9;
    private static final int HOTBAR_Y_MARGIN = 8;
    /** Shown in the node counter when the board has the creative upgrade. */
    private static final String UNLIMITED_SYMBOL = "\u221E";
    /** Clearance kept between the node counter and the hotbar. */
    private static final int NODE_COUNTER_GAP = 12;

    private final BlockPos boardPos;
    private final CircuitNodeKind[] availableKinds = java.util.Arrays.stream(CircuitNodeKind.values())
            .filter(CircuitNodeKind::isAvailable)
            .toArray(CircuitNodeKind[]::new);
    private List<CircuitSyncPayload.NodeData> nodes = new ArrayList<>();
    private List<CircuitSyncPayload.WireData> wires = new ArrayList<>();
    private final Map<Integer, CircuitSyncPayload.NodeData> nodesById = new HashMap<>();
    /** Node capacity of the board, mirrored from the server. */
    private int nodeCapacity = CircuitBoardBlockEntity.BASE_NODE_LIMIT;

    private double panX;
    private double panY;
    private float zoom = 1.0f;

    private boolean dragging;
    private double dragStartMouseX;
    private double dragStartMouseY;
    private double dragStartPanX;
    private double dragStartPanY;
    private Integer pendingNodeDragId;
    private boolean movingNode;
    private int movingNodeGridX;
    private int movingNodeGridY;
    private final java.util.Set<Integer> selectedNodeIds = new java.util.HashSet<>();
    private boolean selectingNodes;
    private boolean movingSelectedNodes;
    private double selectionStartMouseX;
    private double selectionStartMouseY;
    private double selectionCurrentMouseX;
    private double selectionCurrentMouseY;
    private int groupDragStartGridX;
    private int groupDragStartGridY;
    private final Map<Integer, int[]> groupDragOrigins = new HashMap<>();
    private CircuitBlueprint copiedSelection;
    private final java.util.Set<String> pendingPastedCells = new java.util.HashSet<>();
    private boolean deleteArmed;
    private Component statusMessage;
    private int statusMessageTicks;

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
    private static final int FILE_BUTTON_WIDTH = 60;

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
        this.nodeCapacity = payload.nodeCapacity();
        nodesById.clear();
        for (CircuitSyncPayload.NodeData node : nodes) {
            nodesById.put(node.id(), node);
        }
        selectedNodeIds.retainAll(nodesById.keySet());
        if (!pendingPastedCells.isEmpty()) {
            selectedNodeIds.clear();
            for (CircuitSyncPayload.NodeData node : nodes) {
                if (pendingPastedCells.contains(cellKey(node.gridX(), node.gridY()))) {
                    selectedNodeIds.add(node.id());
                }
            }
            pendingPastedCells.clear();
        }
    }

    /** Whether the board has the creative upgrade, so a loaded circuit can be any size. */
    public boolean hasUnlimitedNodes() {
        return nodeCapacity == CircuitBoardBlockEntity.UNLIMITED_NODES;
    }

    public int getNodeCount() {
        return nodes.size();
    }

    public int getNodeCapacity() {
        return nodeCapacity;
    }

    /**
     * Snapshot of the board's current layout for writing to a saved-circuit file. Wires are
     * rewritten to reference node <em>indices</em> instead of ids, so the file never carries ids
     * that could clash with the board it is later loaded onto.
     */
    public CircuitBlueprint captureBlueprint() {
        List<CircuitBlueprint.Node> blueprintNodes = new ArrayList<>(nodes.size());
        Map<Integer, Integer> indexByNodeId = new HashMap<>();
        for (CircuitSyncPayload.NodeData node : nodes) {
            indexByNodeId.put(node.id(), blueprintNodes.size());
            blueprintNodes.add(new CircuitBlueprint.Node(node.gridX(), node.gridY(), node.kind(),
                    node.configValue(), node.label(),
                    new CircuitBlueprint.Frequencies(node.freqFirst(), node.freqLast())));
        }
        List<CircuitBlueprint.Wire> blueprintWires = new ArrayList<>(wires.size());
        for (CircuitSyncPayload.WireData wire : wires) {
            Integer from = indexByNodeId.get(wire.fromNodeId());
            Integer to = indexByNodeId.get(wire.toNodeId());
            if (from != null && to != null) {
                blueprintWires.add(new CircuitBlueprint.Wire(from, to));
            }
        }
        return new CircuitBlueprint(blueprintNodes, blueprintWires);
    }

    private boolean isAtNodeLimit() {
        return !hasUnlimitedNodes() && nodes.size() >= nodeCapacity;
    }

    /** "Nodes: 12 / 25" readout, turning red once the board is full. */
    private void drawNodeCounter(GuiGraphics graphics) {
        Component text = Component.translatable("gui.createcircuitboard.circuit_board.node_count",
                nodes.size(),
                hasUnlimitedNodes() ? UNLIMITED_SYMBOL : String.valueOf(nodeCapacity));
        int color = isAtNodeLimit() ? 0xFF5555 : 0xFFFFFF;

        int textX = width - font.width(text) - 10;
        int hotbarTop = height - HOTBAR_SLOT_SIZE - HOTBAR_Y_MARGIN;

        // Bottom right, on the hotbar row and centred against it. The hotbar is centred, so that
        // corner is normally free - but at a narrow window (or a large GUI scale) the hotbar can
        // reach far enough right to touch the counter, so drop back to sitting above the row
        // rather than overlapping it.
        int hotbarRight = width / 2 + (HOTBAR_SLOT_COUNT * HOTBAR_SLOT_SIZE) / 2;
        int y = textX > hotbarRight + NODE_COUNTER_GAP
                ? hotbarTop + (HOTBAR_SLOT_SIZE - font.lineHeight) / 2
                : hotbarTop - NODE_COUNTER_GAP;
        graphics.drawString(font, text, textX, y, color);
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

        // Bottom left, mirroring the node counter in the bottom right. The top row is already full,
        // and this corner stays clear of the centred hotbar at any reasonable window size.
        int fileButtonY = height - HOTBAR_SLOT_SIZE - HOTBAR_Y_MARGIN;
        addRenderableWidget(Button.builder(Component.translatable("gui.createcircuitboard.circuit_board.save"),
                        button -> openFileScreen(CircuitFileScreen.Mode.SAVE))
                .bounds(10, fileButtonY, FILE_BUTTON_WIDTH, HOTBAR_SLOT_SIZE).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.createcircuitboard.circuit_board.load"),
                        button -> openFileScreen(CircuitFileScreen.Mode.LOAD))
                .bounds(10 + FILE_BUTTON_WIDTH + 6, fileButtonY, FILE_BUTTON_WIDTH, HOTBAR_SLOT_SIZE).build());
    }

    private void openFileScreen(CircuitFileScreen.Mode mode) {
        if (minecraft != null) {
            minecraft.setScreen(new CircuitFileScreen(this, mode));
        }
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

    private CircuitNodeKind nextKind(CircuitNodeKind kind) {
        for (int i = 0; i < availableKinds.length; i++) {
            if (availableKinds[i] == kind) {
                return availableKinds[(i + 1) % availableKinds.length];
            }
        }
        return availableKinds[0];
    }

    private void drawKindDropdown(GuiGraphics graphics, int mouseX, int mouseY) {
        CircuitNodeKind[] values = availableKinds;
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
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(Component.translatable(
                    "gui.createcircuitboard.circuit_board.kind." + hoveredKind.name().toLowerCase(java.util.Locale.ROOT) + ".desc"));
            graphics.renderTooltip(font, tooltip, java.util.Optional.empty(), mouseX, mouseY);
        }
    }

    private int clampedKindScroll() {
        int maxScroll = Math.max(0, availableKinds.length - KIND_DROPDOWN_MAX_VISIBLE);
        return Math.max(0, Math.min(maxScroll, kindDropdownScroll));
    }

    /** Whether the mouse is currently over the open dropdown's panel (used to steal scroll from zoom). */
    private boolean isOverKindDropdown(double mouseX, double mouseY) {
        if (!kindDropdownOpen) {
            return false;
        }
        int visibleCount = Math.min(availableKinds.length, KIND_DROPDOWN_MAX_VISIBLE);
        int optionY = KIND_BUTTON_Y + KIND_BUTTON_HEIGHT;
        int panelHeight = visibleCount * KIND_OPTION_HEIGHT;
        return mouseX >= KIND_BUTTON_X && mouseX < KIND_BUTTON_X + KIND_BUTTON_WIDTH
                && mouseY >= optionY && mouseY < optionY + panelHeight;
    }

    /** Returns the kind option under the mouse while the dropdown is open, or null. */
    private CircuitNodeKind kindOptionAt(double mouseX, double mouseY) {
        CircuitNodeKind[] values = availableKinds;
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

    private int screenXForNode(CircuitSyncPayload.NodeData node) {
        int gridX = node.gridX();
        if (movingNode && pendingNodeDragId != null) {
            if (movingSelectedNodes && selectedNodeIds.contains(node.id())) {
                gridX += movingNodeGridX - groupDragStartGridX;
            } else if (node.id() == pendingNodeDragId) {
                gridX = movingNodeGridX;
            }
        }
        return screenXForGrid(gridX);
    }

    private int screenYForNode(CircuitSyncPayload.NodeData node) {
        int gridY = node.gridY();
        if (movingNode && pendingNodeDragId != null) {
            if (movingSelectedNodes && selectedNodeIds.contains(node.id())) {
                gridY += movingNodeGridY - groupDragStartGridY;
            } else if (node.id() == pendingNodeDragId) {
                gridY = movingNodeGridY;
            }
        }
        return screenYForGrid(gridY);
    }

    private static String cellKey(int gridX, int gridY) {
        return gridX + ":" + gridY;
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
        if (statusMessageTicks > 0) {
            statusMessageTicks--;
        }
        graphics.fill(0, 0, width, height, 0xEE151515);
        drawGridLines(graphics);
        flowPhase = computeFlowPhase();
        drawWires(graphics, mouseX, mouseY);
        drawWirePreview(graphics, mouseX, mouseY);
        drawNodes(graphics, mouseX, mouseY);
        if (selectingNodes) {
            int left = (int) Math.min(selectionStartMouseX, selectionCurrentMouseX);
            int top = (int) Math.min(selectionStartMouseY, selectionCurrentMouseY);
            int right = (int) Math.max(selectionStartMouseX, selectionCurrentMouseX);
            int bottom = (int) Math.max(selectionStartMouseY, selectionCurrentMouseY);
            graphics.fill(left, top, right, bottom, 0x302080FF);
            graphics.renderOutline(left, top, right - left, bottom - top, 0xFF80B8FF);
        }
        // Seal off the node layer so nothing in it can occlude the UI drawn on top.
        //
        // GUI draws are depth-tested (RenderType.gui uses LEQUAL and writes depth), and the node
        // layer writes depth well in front of z=0: GuiGraphics.renderItem offsets items by z+150
        // and renderItemDecorations draws stack counts at z+200. The buttons and the dropdown draw
        // at z=0, so they failed the depth test wherever the node layer had already written a
        // nearer value and got punched through - regardless of draw order, which is why simply
        // drawing the nodes first never fixed it.
        //
        // Flushing first forces the pending node geometry out (the wires go through a raw
        // bufferSource and are not auto-flushed), then clearing the depth buffer lets every later
        // draw pass the test, making submission order the only thing that decides what is on top.
        // Same approach vanilla uses in PopupScreen#renderBackground.
        graphics.flush();
        RenderSystem.clear(256, Minecraft.ON_OSX);
        super.render(graphics, mouseX, mouseY, partialTick);
        drawNodeCounter(graphics);

        // The hint shares screen space with the dropdown panel, so it is drawn first and covered by
        // the panel when that is open (see the depth clear before the dropdown below, which is what
        // makes that reliable). This used to be skipped entirely while the dropdown was open, back
        // when the overlap was misread as unreliable draw order rather than a depth-test problem.
        if (wireStartNodeId != null) {
            drawFittedString(graphics, Component.translatable("gui.createcircuitboard.circuit_board.wiring_hint"), 10, 36, 0xFFFFFF);
        } else {
            drawFittedString(graphics, Component.translatable("gui.createcircuitboard.circuit_board.place_hint"), 10, 36, 0xAAAAAA);
        }
        if (!selectedNodeIds.isEmpty()) {
            String deleteHint = deleteArmed ? "Press X again to delete " + selectedNodeIds.size() + " selected"
                    : "Press X twice to delete " + selectedNodeIds.size() + " selected";
            drawFittedString(graphics, Component.literal(deleteHint
                    + " | Ctrl+C: copy | Ctrl+V: paste"), 10, 50, 0xAAAAAA);
        }
        if (statusMessage != null && statusMessageTicks > 0) {
            drawFittedString(graphics, statusMessage, 10, 64, 0xFFFF5555);
        }

        drawHotbar(graphics, mouseX, mouseY);
        if (draggingHotbarSlot >= 0 && minecraft != null) {
            FreqHit hit = freqHitAt(mouseX, mouseY);
            if (hit != null) {
                int radius = Math.max(3, Math.round(NODE_RADIUS * zoom));
                int x = screenXForNode(hit.node());
                int slotX = (hit.firstSlot() ? x - radius - 8 : x + radius - 8);
                int slotY = screenYForNode(hit.node()) - 8;
                graphics.renderOutline(slotX - 1, slotY - 1, 18, 18, 0xFFFFFF00);
            }
            ItemStack dragged = minecraft.player.getInventory().getItem(draggingHotbarSlot);
            if (!dragged.isEmpty()) {
                graphics.renderItem(dragged, mouseX - 8, mouseY - 8);
            }
        }

        // Drawn last so it sits above everything, including the hotbar: at a small window size the
        // panel can reach down into the hotbar row, and hotbar items render at z+150, so they would
        // otherwise punch through it. Safe to draw after the drag preview because the two can never
        // be active at once - any click while the dropdown is open closes it.
        if (kindDropdownOpen) {
            // Clear depth again for the same reason it is cleared above the node layer: drawing
            // later is not enough on its own, because GUI draws are depth-tested with LEQUAL and
            // text does not sit at exactly z=0 (Font offsets shadows by z+0.03 and effects by
            // 0.01). The controls hint underneath therefore wrote a nearer depth than the panel
            // background, which then failed the test and let the hint show through. Wiping depth
            // first puts the whole dropdown, panel included, cleanly on top.
            graphics.flush();
            RenderSystem.clear(256, Minecraft.ON_OSX);
            drawKindDropdown(graphics, mouseX, mouseY);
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
        double cell = cellSize();
        if (cell < 4.0) {
            return;
        }
        int originX = gridOriginX();
        int originY = gridOriginY();
        int color = 0x30FFFFFF;
        int firstGridX = (int) Math.floor(-originX / cell);
        int lastGridX = (int) Math.ceil((width - originX) / cell);
        for (int gridX = firstGridX; gridX <= lastGridX; gridX++) {
            int x = originX + (int) Math.round(gridX * cell);
            graphics.vLine(x, 0, height, color);
        }
        int firstGridY = (int) Math.floor(-originY / cell);
        int lastGridY = (int) Math.ceil((height - originY) / cell);
        for (int gridY = firstGridY; gridY <= lastGridY; gridY++) {
            int y = originY + (int) Math.round(gridY * cell);
            graphics.hLine(0, width, y, color);
        }
    }

    /** Ticks (at 20/s) for one glow pulse to travel the full length of a wire. */
    private static final float GLOW_PERIOD_TICKS = 30f;
    private static final float GLOW_PERIOD_MILLIS = GLOW_PERIOD_TICKS * 50f;

    /**
     * How far along the wire the flow pulse currently sits, in [0, 1). Sampled once per frame so
     * every wire in a frame animates from the same instant.
     */
    private float flowPhase;

    /**
     * Drives the flow pulse from a monotonic wall clock rather than the game clock.
     *
     * The float a screen receives as "partialTick" is {@code DeltaTracker#getGameTimeDeltaTicks},
     * i.e. the length of the last frame measured in ticks - not a 0..1 progress fraction between
     * two ticks. Adding it to {@code level.getGameTime()} therefore does not interpolate anything:
     * the animation only moves when the game time integer changes (20x a second) and the added
     * frame delta just jitters it, which is what made the pulses stutter. Position is now a pure
     * function of real time, so it is smooth at any frame rate, keeps moving while the game is
     * paused, and costs one clock read per frame.
     */
    private static float computeFlowPhase() {
        return (Util.getMillis() % (long) GLOW_PERIOD_MILLIS) / GLOW_PERIOD_MILLIS;
    }

    private void drawWires(GuiGraphics graphics, int mouseX, int mouseY) {
        CircuitSyncPayload.WireData hoveredWire = wireStartNodeId == null ? wireAt(mouseX, mouseY) : null;
        boolean hasVisibleWire = false;
        for (CircuitSyncPayload.WireData wire : wires) {
            CircuitSyncPayload.NodeData from = findNode(wire.fromNodeId());
            CircuitSyncPayload.NodeData to = findNode(wire.toNodeId());
            if (from == null || to == null) {
                continue;
            }
            int x1 = screenXForNode(from);
            int y1 = screenYForNode(from);
            int x2 = screenXForNode(to);
            int y2 = screenYForNode(to);
            if (lineIntersectsScreen(x1, y1, x2, y2)) {
                hasVisibleWire = true;
                break;
            }
        }

        if (hasVisibleWire) {
            VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
            for (CircuitSyncPayload.WireData wire : wires) {
                CircuitSyncPayload.NodeData from = findNode(wire.fromNodeId());
                CircuitSyncPayload.NodeData to = findNode(wire.toNodeId());
                if (from == null || to == null) {
                    continue;
                }
                int x1 = screenXForNode(from);
                int y1 = screenYForNode(from);
                int x2 = screenXForNode(to);
                int y2 = screenYForNode(to);
                if (lineIntersectsScreen(x1, y1, x2, y2)) {
                    appendLineQuad(graphics, buffer, x1, y1, x2, y2,
                            wire == hoveredWire ? 0xFFFF3333 : from.signal() > 0 ? 0xFF993333 : 0xFF551A1A);
                }
            }

            if (showWireFlow) {
                for (CircuitSyncPayload.WireData wire : wires) {
                    CircuitSyncPayload.NodeData from = findNode(wire.fromNodeId());
                    CircuitSyncPayload.NodeData to = findNode(wire.toNodeId());
                    if (from == null || to == null) {
                        continue;
                    }
                    int x1 = screenXForNode(from);
                    int y1 = screenYForNode(from);
                    int x2 = screenXForNode(to);
                    int y2 = screenYForNode(to);
                    if (lineIntersectsScreen(x1, y1, x2, y2)) {
                        drawFlowGlow(graphics, buffer, x1, y1, x2, y2, flowPhase, 1.0f);
                    }
                }
            }
        }
    }

    private boolean lineIntersectsScreen(int x1, int y1, int x2, int y2) {
        return Math.max(x1, x2) >= -4 && Math.min(x1, x2) <= width + 4
                && Math.max(y1, y2) >= -4 && Math.min(y1, y2) <= height + 4;
    }

    private static void appendLineQuad(GuiGraphics graphics, VertexConsumer buffer,
                                       int x1, int y1, int x2, int y2, int color) {
        appendLineQuad(graphics, buffer, x1, y1, x2, y2, 1.0f, color);
    }

    private static void appendLineQuad(GuiGraphics graphics, VertexConsumer buffer,
                                       float x1, float y1, float x2, float y2, float halfWidth, int color) {
        double length = Math.hypot(x2 - x1, y2 - y1);
        var matrix = graphics.pose().last().pose();
        if (length < 1.0) {
            buffer.addVertex(matrix, x1 - halfWidth, y1 - halfWidth, 0).setColor(color);
            buffer.addVertex(matrix, x1 + halfWidth, y1 - halfWidth, 0).setColor(color);
            buffer.addVertex(matrix, x1 + halfWidth, y1 + halfWidth, 0).setColor(color);
            buffer.addVertex(matrix, x1 - halfWidth, y1 + halfWidth, 0).setColor(color);
            return;
        }
        float offsetX = (float) (-(y2 - y1) / length * halfWidth);
        float offsetY = (float) ((x2 - x1) / length * halfWidth);
        buffer.addVertex(matrix, x1 + offsetX, y1 + offsetY, 0).setColor(color);
        buffer.addVertex(matrix, x2 + offsetX, y2 + offsetY, 0).setColor(color);
        buffer.addVertex(matrix, x2 - offsetX, y2 - offsetY, 0).setColor(color);
        buffer.addVertex(matrix, x1 - offsetX, y1 - offsetY, 0).setColor(color);
    }

    /** Renders a preview of the wire that would be placed while wiring, from the start node to the cursor. */
    private void drawWirePreview(GuiGraphics graphics, int mouseX, int mouseY) {
        if (wireStartNodeId == null) {
            return;
        }
        CircuitSyncPayload.NodeData start = findNode(wireStartNodeId);
        if (start == null) {
            return;
        }
        int x1 = screenXForNode(start);
        int y1 = screenYForNode(start);
        drawLine(graphics, x1, y1, mouseX, mouseY, 0x80AA3333);
        if (showWireFlow) {
            VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
            drawFlowGlow(graphics, buffer, x1, y1, mouseX, mouseY, flowPhase, 0.6f);
        }
    }

    /** Draws a short subpixel segment along the wire, showing the direction current flows. */
    private void drawFlowGlow(GuiGraphics graphics, VertexConsumer buffer,
                              int x1, int y1, int x2, int y2, float phase, float alpha) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float length = (float) Math.hypot(dx, dy);
        if (length < 1.0f) {
            return;
        }
        float centerX = x1 + dx * phase;
        float centerY = y1 + dy * phase;
        float alongX = dx / length * 3.5f;
        float alongY = dy / length * 3.5f;
        appendLineQuad(graphics, buffer,
                centerX - alongX, centerY - alongY, centerX + alongX, centerY + alongY,
                1.0f, withAlpha(0xFFFFCC, alpha));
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
            case DRIVE_BY_SABLE -> 0xFF2C9DA8;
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

    private void drawNodes(GuiGraphics graphics, int mouseX, int mouseY) {
        int radius = Math.max(3, Math.round(NODE_RADIUS * zoom));
        for (CircuitSyncPayload.NodeData node : nodes) {
            int x = screenXForNode(node);
            int y = screenYForNode(node);
            if (x + radius + 24 < 0 || x - radius - 24 > width
                    || y + radius + 24 < 0 || y - radius - 24 > height) {
                continue;
            }
            CircuitNodeKind kind = node.kindEnum();
            int color = colorForKind(kind);
            if (selectedNodeIds.contains(node.id())) {
                graphics.renderOutline(x - radius - 2, y - radius - 2, radius * 2 + 4, radius * 2 + 4, 0xFFFFFF00);
            }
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
        return nodesById.get(id);
    }

    private CircuitSyncPayload.WireData wireAt(double mouseX, double mouseY) {
        CircuitSyncPayload.WireData closest = null;
        double closestDistanceSquared = 25.0;
        for (CircuitSyncPayload.WireData wire : wires) {
            CircuitSyncPayload.NodeData from = findNode(wire.fromNodeId());
            CircuitSyncPayload.NodeData to = findNode(wire.toNodeId());
            if (from == null || to == null) {
                continue;
            }
            int x1 = screenXForNode(from);
            int y1 = screenYForNode(from);
            int x2 = screenXForNode(to);
            int y2 = screenYForNode(to);
            if (!lineIntersectsScreen(x1, y1, x2, y2)) {
                continue;
            }
            double distanceSquared = distanceToLineSegmentSquared(mouseX, mouseY, x1, y1, x2, y2);
            if (distanceSquared <= closestDistanceSquared) {
                closest = wire;
                closestDistanceSquared = distanceSquared;
            }
        }
        return closest;
    }

    private static double distanceToLineSegmentSquared(double px, double py, double x1, double y1, double x2, double y2) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double lengthSquared = dx * dx + dy * dy;
        if (lengthSquared == 0.0) {
            return (px - x1) * (px - x1) + (py - y1) * (py - y1);
        }
        double progress = Math.max(0.0, Math.min(1.0, ((px - x1) * dx + (py - y1) * dy) / lengthSquared));
        double nearestX = x1 + progress * dx;
        double nearestY = y1 + progress * dy;
        return (px - nearestX) * (px - nearestX) + (py - nearestY) * (py - nearestY);
    }

    private CircuitSyncPayload.NodeData nodeAt(double mouseX, double mouseY) {
        int radius = Math.max(3, Math.round(NODE_RADIUS * zoom));
        for (CircuitSyncPayload.NodeData node : nodes) {
            int x = screenXForNode(node);
            int y = screenYForNode(node);
            if (Math.abs(mouseX - x) <= radius && Math.abs(mouseY - y) <= radius) {
                return node;
            }
        }
        return null;
    }

    /** Finds the node occupying a grid cell, or null if it is free. */
    private CircuitSyncPayload.NodeData nodeAtGrid(int gridX, int gridY) {
        for (CircuitSyncPayload.NodeData node : nodes) {
            if (node.gridX() == gridX && node.gridY() == gridY) {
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
            int x = screenXForNode(node);
            int y = screenYForNode(node);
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
        int totalWidth = HOTBAR_SLOT_COUNT * HOTBAR_SLOT_SIZE;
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
        int totalWidth = HOTBAR_SLOT_COUNT * HOTBAR_SLOT_SIZE;
        int startX = width / 2 - totalWidth / 2;
        int y = height - HOTBAR_SLOT_SIZE - HOTBAR_Y_MARGIN;
        Inventory inventory = minecraft.player.getInventory();
        for (int i = 0; i < HOTBAR_SLOT_COUNT; i++) {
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
        deleteArmed = false;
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

        // Widgets get first refusal, ahead of the hotbar: the Save/Load buttons sit on the hotbar's
        // row, and at a small window size the centred hotbar can reach across them.
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }

        int hotbarSlot = hotbarSlotAt(mouseX, mouseY);
        if (hotbarSlot >= 0 && button == 0) {
            draggingHotbarSlot = hotbarSlot;
            return true;
        }

        if (mouseY < 34) {
            return false;
        }

        CircuitSyncPayload.NodeData clicked = nodeAt(mouseX, mouseY);

        if (button == 0) {
            if (hasControlDown()) {
                selectingNodes = true;
                selectionStartMouseX = selectionCurrentMouseX = mouseX;
                selectionStartMouseY = selectionCurrentMouseY = mouseY;
                return true;
            }
            if (clicked == null) {
                // The server enforces this too; checking here avoids a pointless round trip and
                // lets the counter flash red as immediate feedback.
                if (isAtNodeLimit()) {
                    return true;
                }
                int gridX = gridXForScreen(mouseX);
                int gridY = gridYForScreen(mouseY);
                // nodeAt() above is a pixel-radius hit test, but placement snaps to a grid cell, so
                // a click can miss a node's icon while still landing in its cell. Without this the
                // click read as empty space and stacked a second node on top of the first.
                // The server rejects this too; checking here avoids a pointless round trip.
                if (nodeAtGrid(gridX, gridY) != null) {
                    return true;
                }
                PacketDistributor.sendToServer(new AddNodePayload(boardPos, gridX, gridY, placeKind.ordinal()));
            } else if (selectedNodeIds.contains(clicked.id())) {
                pendingNodeDragId = clicked.id();
                movingNodeGridX = clicked.gridX();
                movingNodeGridY = clicked.gridY();
                dragStartMouseX = mouseX;
                dragStartMouseY = mouseY;
                movingSelectedNodes = true;
                groupDragStartGridX = clicked.gridX();
                groupDragStartGridY = clicked.gridY();
                groupDragOrigins.clear();
                for (CircuitSyncPayload.NodeData node : nodes) {
                    if (selectedNodeIds.contains(node.id())) {
                        groupDragOrigins.put(node.id(), new int[]{node.gridX(), node.gridY()});
                    }
                }
            } else if (hasShiftDown()) {
                // Shift-click an existing node to cycle its kind.
                PacketDistributor.sendToServer(new SetNodeKindPayload(boardPos, clicked.id(), nextKind(clicked.kindEnum()).ordinal()));
            } else {
                pendingNodeDragId = clicked.id();
                movingNodeGridX = clicked.gridX();
                movingNodeGridY = clicked.gridY();
                dragStartMouseX = mouseX;
                dragStartMouseY = mouseY;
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
            } else if (wireStartNodeId == null) {
                CircuitSyncPayload.WireData clickedWire = wireAt(mouseX, mouseY);
                if (clickedWire != null) {
                    PacketDistributor.sendToServer(new SetWirePayload(
                            boardPos, clickedWire.fromNodeId(), clickedWire.toNodeId(), false));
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
        if (selectingNodes && button == 0) {
            selectionCurrentMouseX = mouseX;
            selectionCurrentMouseY = mouseY;
            return true;
        }
        if (button == 0 && pendingNodeDragId != null) {
            if (!movingNode && Math.hypot(mouseX - dragStartMouseX, mouseY - dragStartMouseY) >= 3.0) {
                movingNode = true;
            }
            if (movingNode) {
                int targetGridX = gridXForScreen(mouseX);
                int targetGridY = gridYForScreen(mouseY);
                boolean occupied = nodes.stream().anyMatch(node -> !selectedNodeIds.contains(node.id())
                        && node.gridX() == targetGridX && node.gridY() == targetGridY);
                if (!occupied) {
                    movingNodeGridX = targetGridX;
                    movingNodeGridY = targetGridY;
                }
            }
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
        if (selectingNodes && button == 0) {
            selectionCurrentMouseX = mouseX;
            selectionCurrentMouseY = mouseY;
            boolean dragged = Math.hypot(selectionCurrentMouseX - selectionStartMouseX,
                    selectionCurrentMouseY - selectionStartMouseY) >= 3.0;
            selectingNodes = false;
            if (!dragged) {
                CircuitSyncPayload.NodeData clicked = nodeAt(selectionStartMouseX, selectionStartMouseY);
                if (clicked != null) {
                    openLabelEditor(clicked);
                }
                return true;
            }
            selectedNodeIds.clear();
            double left = Math.min(selectionStartMouseX, selectionCurrentMouseX);
            double right = Math.max(selectionStartMouseX, selectionCurrentMouseX);
            double top = Math.min(selectionStartMouseY, selectionCurrentMouseY);
            double bottom = Math.max(selectionStartMouseY, selectionCurrentMouseY);
            for (CircuitSyncPayload.NodeData node : nodes) {
                double x = screenXForNode(node);
                double y = screenYForNode(node);
                if (x >= left && x <= right && y >= top && y <= bottom) {
                    selectedNodeIds.add(node.id());
                }
            }
            return true;
        }
        if (pendingNodeDragId != null && button == 0) {
            int nodeId = pendingNodeDragId;
            pendingNodeDragId = null;
            if (movingNode) {
                movingNode = false;
                if (movingSelectedNodes) {
                    int dx = movingNodeGridX - groupDragStartGridX;
                    int dy = movingNodeGridY - groupDragStartGridY;
                    for (Map.Entry<Integer, int[]> entry : groupDragOrigins.entrySet()) {
                        PacketDistributor.sendToServer(new MoveNodePayload(boardPos, entry.getKey(),
                                entry.getValue()[0] + dx, entry.getValue()[1] + dy));
                    }
                } else {
                    PacketDistributor.sendToServer(new MoveNodePayload(
                            boardPos, nodeId, movingNodeGridX, movingNodeGridY));
                }
                movingSelectedNodes = false;
                groupDragOrigins.clear();
            } else if (movingSelectedNodes) {
                movingSelectedNodes = false;
                groupDragOrigins.clear();
            } else {
                PacketDistributor.sendToServer(new RemoveNodePayload(boardPos, nodeId));
            }
            return true;
        }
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
            int maxScroll = Math.max(0, availableKinds.length - KIND_DROPDOWN_MAX_VISIBLE);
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

    private CircuitBlueprint selectedBlueprint() {
        CircuitBlueprint all = captureBlueprint();
        List<CircuitBlueprint.Node> selected = new ArrayList<>();
        Map<Integer, Integer> index = new HashMap<>();
        for (CircuitSyncPayload.NodeData node : nodes) {
            if (selectedNodeIds.contains(node.id())) {
                index.put(node.id(), selected.size());
                selected.add(new CircuitBlueprint.Node(node.gridX(), node.gridY(), node.kind(),
                        node.configValue(), node.label(),
                        new CircuitBlueprint.Frequencies(node.freqFirst(), node.freqLast())));
            }
        }
        List<CircuitBlueprint.Wire> selectedWires = new ArrayList<>();
        for (int i = 0; i < all.wires().size(); i++) {
            CircuitSyncPayload.WireData source = wires.get(i);
            CircuitBlueprint.Wire wire = all.wires().get(i);
            Integer from = index.get(source.fromNodeId());
            Integer to = index.get(source.toNodeId());
            if (from != null && to != null) {
                selectedWires.add(new CircuitBlueprint.Wire(from, to));
            }
        }
        return new CircuitBlueprint(selected, selectedWires);
    }

    private void pasteSelection() {
        if (copiedSelection == null || copiedSelection.nodes().isEmpty()) {
            return;
        }
        CircuitBlueprint current = captureBlueprint();
        List<CircuitBlueprint.Node> mergedNodes = new ArrayList<>(current.nodes());
        int minX = copiedSelection.nodes().stream().mapToInt(CircuitBlueprint.Node::gridX).min().orElse(0);
        int minY = copiedSelection.nodes().stream().mapToInt(CircuitBlueprint.Node::gridY).min().orElse(0);
        int offsetX = minX + 1;
        int offsetY = minY + 1;
        boolean occupied;
        do {
            final int candidateX = offsetX;
            final int candidateY = offsetY;
            occupied = mergedNodes.stream().anyMatch(existing -> copiedSelection.nodes().stream().anyMatch(copy ->
                    existing.gridX() == copy.gridX() + candidateX
                            && existing.gridY() == copy.gridY() + candidateY));
            offsetX++;
            offsetY++;
        } while (occupied);
        offsetX--;
        offsetY--;
        int nodeOffset = mergedNodes.size();
        for (CircuitBlueprint.Node node : copiedSelection.nodes()) {
            mergedNodes.add(new CircuitBlueprint.Node(node.gridX() + offsetX, node.gridY() + offsetY,
                    node.kind(), node.configValue(), node.label(), node.frequencies()));
            pendingPastedCells.add(cellKey(node.gridX() + offsetX, node.gridY() + offsetY));
        }
        List<CircuitBlueprint.Wire> mergedWires = new ArrayList<>(current.wires());
        for (CircuitBlueprint.Wire wire : copiedSelection.wires()) {
            mergedWires.add(new CircuitBlueprint.Wire(wire.fromIndex() + nodeOffset, wire.toIndex() + nodeOffset));
        }
        if (!hasUnlimitedNodes() && mergedNodes.size() > nodeCapacity) {
            statusMessage = Component.translatable("gui.createcircuitboard.circuit_board.load_too_large");
            statusMessageTicks = 100;
            return;
        }
        PacketDistributor.sendToServer(new LoadCircuitPayload(boardPos,
                new CircuitBlueprint(mergedNodes, mergedWires)));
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
        if (keyCode == GLFW.GLFW_KEY_X && !selectedNodeIds.isEmpty()) {
            if (deleteArmed) {
                for (Integer nodeId : new ArrayList<>(selectedNodeIds)) {
                    PacketDistributor.sendToServer(new RemoveNodePayload(boardPos, nodeId));
                }
                selectedNodeIds.clear();
                deleteArmed = false;
            } else {
                deleteArmed = true;
            }
            return true;
        }
        if (hasControlDown() && keyCode == GLFW.GLFW_KEY_C && !selectedNodeIds.isEmpty()) {
            copiedSelection = selectedBlueprint();
            return true;
        }
        if (hasControlDown() && keyCode == GLFW.GLFW_KEY_V) {
            pasteSelection();
            return true;
        }
        deleteArmed = false;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
