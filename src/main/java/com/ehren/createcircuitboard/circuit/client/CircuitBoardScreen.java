package com.ehren.createcircuitboard.circuit.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ehren.createcircuitboard.circuit.CircuitBlueprint;
import com.ehren.createcircuitboard.circuit.CircuitBoardBlockEntity;
import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import com.ehren.createcircuitboard.circuit.network.AddNodePayload;
import com.ehren.createcircuitboard.circuit.network.ClearCircuitSoundPayload;
import com.ehren.createcircuitboard.circuit.network.CircuitSyncPayload;
import com.ehren.createcircuitboard.circuit.network.MoveNodePayload;
import com.ehren.createcircuitboard.circuit.network.RemoveNodePayload;
import com.ehren.createcircuitboard.circuit.network.LoadCircuitPayload;
import com.ehren.createcircuitboard.circuit.network.SetNodeFrequencyPayload;
import com.ehren.createcircuitboard.circuit.network.SetNodeConfigValuePayload;
import com.ehren.createcircuitboard.circuit.network.SetNodeSensorConfigPayload;
import com.ehren.createcircuitboard.circuit.network.SetNodeLabelPayload;
import com.ehren.createcircuitboard.circuit.network.SetWirePayload;
import com.ehren.createcircuitboard.circuit.network.UndoCircuitPayload;
import com.ehren.createcircuitboard.circuit.network.RedoCircuitPayload;
import com.ehren.createcircuitboard.circuit.network.UnregisterCircuitViewerPayload;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.ints.IntArrayList;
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
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
    private CircuitNodeKind[] availableKinds = new CircuitNodeKind[] {CircuitNodeKind.SEND};
    private int sensorUnlockMask;
    private List<CircuitSyncPayload.NodeData> nodes = new ArrayList<>();
    private List<CircuitSyncPayload.WireData> wires = new ArrayList<>();
    private final Map<Integer, CircuitSyncPayload.NodeData> nodesById = new HashMap<>();
    private final List<CircuitSyncPayload.NodeData> visibleNodes = new ArrayList<>();
    private final IntArrayList visibleSignals = new IntArrayList();
    private final IntArrayList visibleWireSegments = new IntArrayList();
    /** Node capacity of the board, mirrored from the server. */
    private int nodeCapacity = CircuitBoardBlockEntity.baseNodeLimit();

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
    /** Where a released drag should stay drawn until the server confirms that cell. */
    private final Map<Integer, int[]> pendingMoveGrid = new HashMap<>();
    private final Map<Integer, Integer> pendingMoveMisses = new HashMap<>();
    private CircuitBlueprint copiedSelection;
    private final java.util.Set<String> pendingPastedCells = new java.util.HashSet<>();
    private int pendingPasteSyncs;
    /** Node ids to reselect once they reappear at an expected grid cell after an undo. */
    private final Map<Integer, String> pendingReselectCells = new HashMap<>();
    /** A local placement is in flight, so a reused node id must not come back selected. */
    private boolean placingNode;
    /** Node ids before Ctrl+Z/Ctrl+Y; used to detect which nodes an undo/redo restored. */
    private Set<Integer> idsBeforeHistoryOp;
    private boolean deleteArmed;
    private static final long STATUS_MESSAGE_MS = 4000;
    private Component statusMessage;
    private long statusMessageUntil;

    public void showStatus(Component message) {
        statusMessage = message;
        statusMessageUntil = Util.getMillis() + STATUS_MESSAGE_MS;
    }
    /** First node clicked while wiring (right-click and drag to another node to connect). */
    private Integer wireStartNodeId;
    private int wireStartPort;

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
        this.sensorUnlockMask = payload.sensorUnlockMask();
        this.availableKinds = java.util.Arrays.stream(CircuitNodeKind.values())
                .filter(kind -> kind.isAvailable()
                        && (!kind.isSimulatedSensor() || (sensorUnlockMask & (1 << kind.ordinal())) != 0))
                .toArray(CircuitNodeKind[]::new);
        Set<Integer> previousIds = new HashSet<>(nodesById.keySet());
        Map<Integer, String> previousCells = new HashMap<>();
        for (CircuitSyncPayload.NodeData node : nodesById.values()) {
            previousCells.put(node.id(), cellKey(node.gridX(), node.gridY()));
        }
        nodesById.clear();
        for (CircuitSyncPayload.NodeData node : nodes) {
            nodesById.put(node.id(), node);
        }
        selectedNodeIds.removeIf(id -> {
            CircuitSyncPayload.NodeData node = nodesById.get(id);
            if (node == null) {
                return true;
            }
            String previousCell = previousCells.get(id);
            if (previousCell == null) {
                return true;
            }
            String currentCell = cellKey(node.gridX(), node.gridY());
            if (previousCell.equals(currentCell)) {
                return false;
            }
            int[] expectedMove = pendingMoveGrid.get(id);
            return expectedMove == null || expectedMove[0] != node.gridX() || expectedMove[1] != node.gridY();
        });
        reconcilePendingMoves();
        if (idsBeforeHistoryOp != null) {
            Set<Integer> currentIds = nodesById.keySet();
            if (!currentIds.equals(idsBeforeHistoryOp)) {
                Set<Integer> added = new HashSet<>(currentIds);
                added.removeAll(idsBeforeHistoryOp);
                if (!added.isEmpty() && !pendingReselectCells.isEmpty()) {
                    Set<Integer> reselected = new HashSet<>();
                    for (Integer nodeId : added) {
                        String expectedCell = pendingReselectCells.get(nodeId);
                        CircuitSyncPayload.NodeData node = nodesById.get(nodeId);
                        if (expectedCell != null && node != null
                                && cellKey(node.gridX(), node.gridY()).equals(expectedCell)) {
                            reselected.add(nodeId);
                        }
                    }
                    if (!reselected.isEmpty()) {
                        selectedNodeIds.clear();
                        selectedNodeIds.addAll(reselected);
                        reselected.forEach(pendingReselectCells::remove);
                    }
                }
                idsBeforeHistoryOp = null;
            }
        }
        if (!pendingReselectCells.isEmpty()) {
            Set<Integer> reselected = new HashSet<>();
            Iterator<Map.Entry<Integer, String>> reselectIterator = pendingReselectCells.entrySet().iterator();
            while (reselectIterator.hasNext()) {
                Map.Entry<Integer, String> entry = reselectIterator.next();
                int nodeId = entry.getKey();
                CircuitSyncPayload.NodeData node = nodesById.get(nodeId);
                if (node == null) {
                    continue;
                }
                String actualCell = cellKey(node.gridX(), node.gridY());
                if (previousIds.contains(nodeId)) {
                    if (!actualCell.equals(entry.getValue())) {
                        reselectIterator.remove();
                    }
                    continue;
                }
                reselectIterator.remove();
                if (actualCell.equals(entry.getValue())) {
                    reselected.add(nodeId);
                }
            }
            if (!reselected.isEmpty()) {
                selectedNodeIds.clear();
                selectedNodeIds.addAll(reselected);
            }
        }
        if (!pendingPastedCells.isEmpty()) {
            Set<String> matchedCells = new HashSet<>();
            Set<Integer> pastedIds = new HashSet<>();
            for (CircuitSyncPayload.NodeData node : nodes) {
                String cell = cellKey(node.gridX(), node.gridY());
                if (pendingPastedCells.contains(cell)) {
                    matchedCells.add(cell);
                    pastedIds.add(node.id());
                }
            }
            // Viewers receive a sync every server tick, so an older snapshot can arrive before the
            // load packet is applied. Keep pending cells until every pasted position shows up.
            if (matchedCells.equals(pendingPastedCells)) {
                selectedNodeIds.clear();
                selectedNodeIds.addAll(pastedIds);
                pendingPastedCells.clear();
                pendingPasteSyncs = 0;
            } else if (++pendingPasteSyncs >= 40) {
                pendingPastedCells.clear();
                pendingPasteSyncs = 0;
            }
        }
        if (placingNode) {
            boolean structureChanged = nodesById.size() != previousIds.size();
            if (!structureChanged) {
                for (CircuitSyncPayload.NodeData node : nodes) {
                    String previousCell = previousCells.get(node.id());
                    if (previousCell == null || !previousCell.equals(cellKey(node.gridX(), node.gridY()))) {
                        structureChanged = true;
                        break;
                    }
                }
            }
            if (structureChanged) {
                selectedNodeIds.removeIf(id -> !previousIds.contains(id));
                placingNode = false;
            }
        }
    }

    /** Drops a held move position once the server agrees, or after a rejected move is confirmed. */
    private void reconcilePendingMoves() {
        Iterator<Map.Entry<Integer, int[]>> moves = pendingMoveGrid.entrySet().iterator();
        while (moves.hasNext()) {
            Map.Entry<Integer, int[]> entry = moves.next();
            CircuitSyncPayload.NodeData node = nodesById.get(entry.getKey());
            if (node == null) {
                pendingMoveMisses.remove(entry.getKey());
                moves.remove();
                continue;
            }
            int[] expected = entry.getValue();
            if (node.gridX() == expected[0] && node.gridY() == expected[1]) {
                pendingMoveMisses.remove(entry.getKey());
                moves.remove();
                continue;
            }
            int misses = pendingMoveMisses.merge(entry.getKey(), 1, Integer::sum);
            if (misses >= 2) {
                pendingMoveMisses.remove(entry.getKey());
                moves.remove();
            }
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
                    new CircuitBlueprint.Frequencies(node.freqFirst(), node.freqLast()),
                    node.auxA(), node.auxB()));
        }
        List<CircuitBlueprint.Wire> blueprintWires = new ArrayList<>(wires.size());
        for (CircuitSyncPayload.WireData wire : wires) {
            Integer from = indexByNodeId.get(wire.fromNodeId());
            Integer to = indexByNodeId.get(wire.toNodeId());
            if (from != null && to != null) {
                blueprintWires.add(new CircuitBlueprint.Wire(from, to, wire.fromPort()));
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

    private boolean isPlaceableKind(CircuitNodeKind kind) {
        for (CircuitNodeKind option : availableKinds) {
            if (option == kind) {
                return true;
            }
        }
        return false;
    }

    private void pickPlaceKind(CircuitNodeKind kind) {
        if (!isPlaceableKind(kind)) {
            return;
        }
        placeKind = kind;
        kindButton.setMessage(placeKindLabel());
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
        return screenXForGrid(displayedGridX(node));
    }

    private int screenYForNode(CircuitSyncPayload.NodeData node) {
        return screenYForGrid(displayedGridY(node));
    }

    private int displayedGridX(CircuitSyncPayload.NodeData node) {
        if (movingNode && pendingNodeDragId != null) {
            if (movingSelectedNodes && selectedNodeIds.contains(node.id())) {
                return node.gridX() + movingNodeGridX - groupDragStartGridX;
            }
            if (node.id() == pendingNodeDragId) {
                return movingNodeGridX;
            }
        }
        int[] held = pendingMoveGrid.get(node.id());
        return held != null ? held[0] : node.gridX();
    }

    private int displayedGridY(CircuitSyncPayload.NodeData node) {
        if (movingNode && pendingNodeDragId != null) {
            if (movingSelectedNodes && selectedNodeIds.contains(node.id())) {
                return node.gridY() + movingNodeGridY - groupDragStartGridY;
            }
            if (node.id() == pendingNodeDragId) {
                return movingNodeGridY;
            }
        }
        int[] held = pendingMoveGrid.get(node.id());
        return held != null ? held[1] : node.gridY();
    }

    private static String cellKey(int gridX, int gridY) {
        return gridX + ":" + gridY;
    }

    /** Keeps a node drawn at the cell it was dropped on until the server catches up. */
    private void holdMove(int nodeId, int gridX, int gridY) {
        pendingMoveGrid.put(nodeId, new int[]{gridX, gridY});
        pendingMoveMisses.remove(nodeId);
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
    public void onClose() {
        PacketDistributor.sendToServer(new UnregisterCircuitViewerPayload());
        super.onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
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
        if (statusMessage != null && Util.getMillis() < statusMessageUntil) {
            drawFittedString(graphics, statusMessage, 10, 64, 0xFFFF5555);
        }

        drawHotbar(graphics, mouseX, mouseY);
        if (draggingHotbarSlot >= 0 && minecraft != null) {
            FreqHit hit = freqHitAt(mouseX, mouseY);
            if (hit != null) {
                int radius = Math.max(3, Math.round(NODE_RADIUS * zoom));
                int size = freqIconSize();
                int x = screenXForNode(hit.node());
                int slotX = (hit.firstSlot() ? x - radius - size / 2 : x + radius - size / 2);
                int slotY = screenYForNode(hit.node()) - size / 2;
                graphics.renderOutline(slotX - 1, slotY - 1, size + 2, size + 2, 0xFFFFFF00);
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
        graphics.drawManaged(() -> {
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
        });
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
        VertexConsumer buffer = null;
        visibleWireSegments.clear();
        for (CircuitSyncPayload.WireData wire : wires) {
            CircuitSyncPayload.NodeData from = findNode(wire.fromNodeId());
            CircuitSyncPayload.NodeData to = findNode(wire.toNodeId());
            if (from == null || to == null) {
                continue;
            }
            int[] sourcePoint = sourcePortPoint(from, wire.fromPort());
            int x1 = sourcePoint[0];
            int y1 = sourcePoint[1];
            int x2 = screenXForNode(to);
            int y2 = screenYForNode(to);
            if (!lineIntersectsScreen(x1, y1, x2, y2)) {
                continue;
            }
            if (buffer == null) {
                buffer = graphics.bufferSource().getBuffer(RenderType.gui());
            }
            int strength = CircuitClientSignals.sourceSignal(boardPos, from, wire.fromPort());
            appendLineQuad(graphics, buffer, x1, y1, x2, y2,
                    wire == hoveredWire ? 0xFFFF3333 : strength > 0 ? 0xFF993333 : 0xFF551A1A);
            if (showWireFlow) {
                visibleWireSegments.add(x1);
                visibleWireSegments.add(y1);
                visibleWireSegments.add(x2);
                visibleWireSegments.add(y2);
            }
        }

        // Glows go on after every wire so a later wire never covers an earlier one's pulse.
        for (int i = 0; i + 3 < visibleWireSegments.size(); i += 4) {
            drawFlowGlow(graphics, buffer, visibleWireSegments.getInt(i), visibleWireSegments.getInt(i + 1),
                    visibleWireSegments.getInt(i + 2), visibleWireSegments.getInt(i + 3), flowPhase, 1.0f);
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
        int[] sourcePoint = sourcePortPoint(start, wireStartPort);
        int x1 = sourcePoint[0];
        int y1 = sourcePoint[1];
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        appendLineQuad(graphics, buffer, x1, y1, mouseX, mouseY, 0xCCAA3333);
        if (showWireFlow) {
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

    private static int brightenNodeColor(int color) {
        int r = Math.min(255, ((color >> 16) & 0xFF) + 40);
        int g = Math.min(255, ((color >> 8) & 0xFF) + 40);
        int b = Math.min(255, (color & 0xFF) + 40);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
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
            case SIMULATED_GIMBAL_SENSOR -> 0xFFCC4444;
            case SIMULATED_VELOCITY_SENSOR -> 0xFF44AAAA;
            case SIMULATED_ANGULAR_VELOCITY_SENSOR -> 0xFFAA66CC;
            case SIMULATED_ALTITUDE_SENSOR -> 0xFFAA44CC;
            case SOUND -> 0xFF44CC88;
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
            case SIMULATED_GIMBAL_SENSOR -> "GIM";
            case SIMULATED_VELOCITY_SENSOR -> "VEL";
            case SIMULATED_ANGULAR_VELOCITY_SENSOR -> "AVEL";
            case SIMULATED_ALTITUDE_SENSOR -> "ALT";
            case SOUND -> "SND";
        };
    }

    /** 1 at normal zoom and above; shrinks text, icons and ports along with the grid when zoomed out. */
    private float detailScale() {
        return Math.min(1.0f, zoom);
    }

    private int freqIconSize() {
        return Math.max(8, Math.round(16 * detailScale()));
    }

    private void drawNodes(GuiGraphics graphics, int mouseX, int mouseY) {
        int radius = Math.max(3, Math.round(NODE_RADIUS * zoom));
        float detail = detailScale();
        int margin = radius + Math.round(24 * detail);
        visibleNodes.clear();
        visibleSignals.clear();
        for (CircuitSyncPayload.NodeData node : nodes) {
            int x = screenXForNode(node);
            int y = screenYForNode(node);
            if (x + margin < 0 || x - margin > width || y + margin < 0 || y - margin > height) {
                continue;
            }
            visibleNodes.add(node);
            visibleSignals.add(CircuitClientSignals.maxSourceSignal(boardPos, node));
        }
        if (visibleNodes.isEmpty()) {
            return;
        }

        // Batched so a large board costs a handful of draw calls instead of several per node.
        // Bodies go first and labels second, so no node body can cover a neighbour's text.
        graphics.drawManaged(() -> {
            int portHalf = Math.max(1, Math.round(3 * detail));
            for (int i = 0; i < visibleNodes.size(); i++) {
                CircuitSyncPayload.NodeData node = visibleNodes.get(i);
                int x = screenXForNode(node);
                int y = screenYForNode(node);
                CircuitNodeKind kind = node.kindEnum();
                int color = colorForKind(kind);
                if (visibleSignals.getInt(i) > 0) {
                    color = brightenNodeColor(color);
                }
                if (selectedNodeIds.contains(node.id())) {
                    graphics.renderOutline(x - radius - 2, y - radius - 2, radius * 2 + 4, radius * 2 + 4, 0xFFFFFF00);
                }
                if (wireStartNodeId != null && wireStartNodeId == node.id()) {
                    color = 0xFFFFAA00;
                }
                graphics.fill(x - radius, y - radius, x + radius, y + radius, color);
                graphics.renderOutline(x - radius, y - radius, radius * 2, radius * 2, 0xFF000000);
                if (kind.isRedstoneLink()) {
                    int size = freqIconSize();
                    fillFrequencySlot(graphics, x - radius - size / 2, y - size / 2, size);
                    fillFrequencySlot(graphics, x + radius - size / 2, y - size / 2, size);
                }
                int ports = sensorPortCount(kind);
                for (int port = 0; port < ports; port++) {
                    int[] point = sourcePortPoint(node, port);
                    int portSignal = CircuitClientSignals.sourceSignal(boardPos, node, port);
                    int dotColor = wireStartNodeId != null && wireStartNodeId == node.id() && wireStartPort == port
                            ? 0xFFFFFF00
                            : portSignal > 0 ? 0xFFFF4444 : 0xFF111111;
                    graphics.fill(point[0] - portHalf, point[1] - portHalf,
                            point[0] + portHalf + 1, point[1] + portHalf + 1, dotColor);
                }
            }

            int lineStep = Math.round(10 * detail);
            boolean showConfig = detail >= 0.7f;
            for (int i = 0; i < visibleNodes.size(); i++) {
                CircuitSyncPayload.NodeData node = visibleNodes.get(i);
                int x = screenXForNode(node);
                int y = screenYForNode(node);
                CircuitNodeKind kind = node.kindEnum();
                int kindLabelY = y - radius - lineStep;
                if (!node.label().isEmpty()) {
                    drawNodeText(graphics, node.label(), x, kindLabelY - lineStep, 0xFFFF55, detail);
                }
                drawNodeText(graphics, labelForKind(kind), x, kindLabelY, 0xFFFFFF, detail);

                int displaySignal = visibleSignals.getInt(i);
                if (displaySignal > 0 && sensorPortCount(kind) == 0) {
                    drawNodeText(graphics, String.valueOf(displaySignal), x, y + radius + Math.round(2 * detail),
                            0xFFFFFF, detail);
                }

                if (showConfig && kind.isConfigurable()) {
                    drawNodeText(graphics, configLabel(node), x, y + radius + Math.round(12 * detail),
                            0xFFFF55, detail);
                }
            }
        });

        for (CircuitSyncPayload.NodeData node : visibleNodes) {
            if (!node.kindEnum().isRedstoneLink()) {
                continue;
            }
            int x = screenXForNode(node);
            int y = screenYForNode(node);
            int size = freqIconSize();
            renderFrequencyIcon(graphics, node.freqFirst(), x - radius - size / 2, y - size / 2, size);
            renderFrequencyIcon(graphics, node.freqLast(), x + radius - size / 2, y - size / 2, size);
        }
    }

    private void drawNodeText(GuiGraphics graphics, String text, int x, int y, int color, float scale) {
        if (scale >= 1.0f) {
            graphics.drawCenteredString(font, text, x, y, color);
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.drawCenteredString(font, text, 0, 0, color);
        graphics.pose().popPose();
    }

    private String configLabel(CircuitSyncPayload.NodeData node) {
        return switch (node.kindEnum()) {
            case SIMULATED_ALTITUDE_SENSOR -> "[" + node.auxA() + "-" + node.auxB() + "]";
            case SIMULATED_VELOCITY_SENSOR -> "[" + node.configValue() + " " + velocityDirectionName(node.auxA()) + "]";
            case SIMULATED_ANGULAR_VELOCITY_SENSOR ->
                    "[" + node.configValue() + "rpm " + angularAxisName(node.auxA()) + "]";
            case SOUND -> "[" + (node.auxB() != 0 ? "Custom" : soundWaveName(node.auxA())) + " "
                    + soundNoteName(node.configValue()) + "]";
            default -> "[" + node.configValue() + "]";
        };
    }

    private static int sensorPortCount(CircuitNodeKind kind) {
        if (kind == CircuitNodeKind.SIMULATED_VELOCITY_SENSOR
                || kind == CircuitNodeKind.SIMULATED_ANGULAR_VELOCITY_SENSOR) {
            return 2;
        }
        if (kind == CircuitNodeKind.SIMULATED_GIMBAL_SENSOR) return 4;
        return 0;
    }

    private String velocityDirectionName(int index) {
        return switch (Math.max(0, Math.min(2, index))) {
            case 0 -> "W/E";
            case 1 -> "N/S";
            default -> "U/D";
        };
    }

    private String angularAxisName(int index) {
        return switch (Math.max(0, Math.min(2, index))) {
            case 0 -> "Pitch";
            case 1 -> "Roll";
            default -> "Yaw";
        };
    }

    private int[] sourcePortPoint(CircuitSyncPayload.NodeData node, int port) {
        int x = screenXForNode(node);
        int y = screenYForNode(node);
        if (sensorPortCount(node.kindEnum()) == 0) return new int[]{x, y};
        int offset = Math.max(8, Math.round(NODE_RADIUS * zoom) + 5);
        if (node.kindEnum() == CircuitNodeKind.SIMULATED_VELOCITY_SENSOR
                || node.kindEnum() == CircuitNodeKind.SIMULATED_ANGULAR_VELOCITY_SENSOR) {
            return port == 0 ? new int[]{x - offset, y} : new int[]{x + offset, y};
        }
        return switch (port) {
            // Match Simulated's setPower mapping:
            // EAST=+Z, WEST=-Z, SOUTH=+X, NORTH=-X.
            case 0 -> new int[]{x + offset, y};
            case 1 -> new int[]{x - offset, y};
            case 2 -> new int[]{x, y + offset};
            case 3 -> new int[]{x, y - offset};
            default -> new int[]{x, y};
        };
    }

    private static void fillFrequencySlot(GuiGraphics graphics, int x, int y, int size) {
        graphics.fill(x - 1, y - 1, x + size + 1, y + size + 1, 0x60000000);
    }

    private void renderFrequencyIcon(GuiGraphics graphics, ItemStack stack, int x, int y, int size) {
        if (stack.isEmpty()) {
            return;
        }
        RenderSystem.enableDepthTest();
        if (size == 16) {
            graphics.renderItem(stack, x, y);
            graphics.renderItemDecorations(font, stack, x, y);
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(size / 16.0f, size / 16.0f, 1.0f);
        graphics.renderItem(stack, 0, 0);
        graphics.renderItemDecorations(font, stack, 0, 0);
        graphics.pose().popPose();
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

    private int portAt(CircuitSyncPayload.NodeData node, double mouseX, double mouseY) {
        for (int port = 0; port < sensorPortCount(node.kindEnum()); port++) {
            int[] point = sourcePortPoint(node, port);
            if (Math.hypot(mouseX - point[0], mouseY - point[1]) <= 7) return port;
        }
        return -1;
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
        int size = freqIconSize();
        int pad = Math.max(2, Math.round(4 * detailScale()));
        for (CircuitSyncPayload.NodeData node : nodes) {
            if (!node.kindEnum().isRedstoneLink()) {
                continue;
            }
            int x = screenXForNode(node);
            int y = screenYForNode(node);
            int firstX = x - radius - size / 2;
            int lastX = x + radius - size / 2;
            int iconY = y - size / 2;
            if (mouseY >= iconY - pad && mouseY <= iconY + size + pad) {
                if (mouseX >= firstX - pad && mouseX <= firstX + size + pad) {
                    return new FreqHit(node, true);
                }
                if (mouseX >= lastX - pad && mouseX <= lastX + size + pad) {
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
                pendingReselectCells.clear();
                pendingPastedCells.clear();
                pendingPasteSyncs = 0;
                idsBeforeHistoryOp = null;
                placingNode = true;
                PacketDistributor.sendToServer(new AddNodePayload(boardPos, gridX, gridY, placeKind.ordinal()));
                CircuitUiSounds.placeNode();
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
                pickPlaceKind(clicked.kindEnum());
            } else {
                pendingNodeDragId = clicked.id();
                movingNodeGridX = clicked.gridX();
                movingNodeGridY = clicked.gridY();
                dragStartMouseX = mouseX;
                dragStartMouseY = mouseY;
                movingSelectedNodes = false;
                groupDragOrigins.clear();
            }
            return true;
        } else if (button == 1) {
            // Right click: start/finish wiring between two nodes.
            CircuitSyncPayload.NodeData portNode = null;
            int clickedPort = -1;
            for (CircuitSyncPayload.NodeData candidate : nodes) {
                int port = portAt(candidate, mouseX, mouseY);
                if (port >= 0) {
                    portNode = candidate;
                    clickedPort = port;
                    break;
                }
            }
            if (portNode != null) {
                if (wireStartNodeId == null) {
                    wireStartNodeId = portNode.id();
                    wireStartPort = clickedPort;
                    CircuitUiSounds.wireFirst();
                } else {
                    PacketDistributor.sendToServer(new SetWirePayload(
                            boardPos, wireStartNodeId, portNode.id(), wireStartPort, true));
                    wireStartNodeId = null;
                    CircuitUiSounds.wireSecond();
                }
                return true;
            }
            if (clicked != null) {
                if (clicked.kindEnum() == CircuitNodeKind.SOUND) {
                    if (wireStartNodeId != null && wireStartNodeId != clicked.id()) {
                        PacketDistributor.sendToServer(new SetWirePayload(
                                boardPos, wireStartNodeId, clicked.id(), wireStartPort, true));
                        wireStartNodeId = null;
                        CircuitUiSounds.wireSecond();
                        return true;
                    }
                    wireStartNodeId = null;
                    if (hasShiftDown()) {
                        PacketDistributor.sendToServer(new ClearCircuitSoundPayload(boardPos, clicked.id()));
                        showStatus(Component.translatable("gui.createcircuitboard.sound.cleared"));
                    } else if (com.ehren.createcircuitboard.CircuitBoardConfigs.allowCustomAudio()) {
                        openSoundScreen(clicked.id());
                    } else {
                        showStatus(Component.translatable("gui.createcircuitboard.sound.uploads_disabled"));
                    }
                    return true;
                }
                if (clicked.kindEnum().isSimulatedSensor() && sensorPortCount(clicked.kindEnum()) > 0) {
                    wireStartNodeId = null;
                    return true;
                }
                if (wireStartNodeId == null) {
                    wireStartNodeId = clicked.id();
                    wireStartPort = 0;
                    CircuitUiSounds.wireFirst();
                } else if (wireStartNodeId == clicked.id()) {
                    wireStartNodeId = null;
                } else {
                    PacketDistributor.sendToServer(new SetWirePayload(
                            boardPos, wireStartNodeId, clicked.id(), wireStartPort, true));
                    wireStartNodeId = null;
                    CircuitUiSounds.wireSecond();
                }
            } else if (wireStartNodeId == null) {
                CircuitSyncPayload.WireData clickedWire = wireAt(mouseX, mouseY);
                if (clickedWire != null) {
                    PacketDistributor.sendToServer(new SetWirePayload(
                            boardPos, clickedWire.fromNodeId(), clickedWire.toNodeId(),
                            clickedWire.fromPort(), false));
                    CircuitUiSounds.cutWire();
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
                if (movingSelectedNodes) {
                    int dx = movingNodeGridX - groupDragStartGridX;
                    int dy = movingNodeGridY - groupDragStartGridY;
                    List<MoveNodePayload.Move> moves = new ArrayList<>();
                    for (Map.Entry<Integer, int[]> entry : groupDragOrigins.entrySet()) {
                        int targetX = entry.getValue()[0] + dx;
                        int targetY = entry.getValue()[1] + dy;
                        if (targetX != entry.getValue()[0] || targetY != entry.getValue()[1]) {
                            holdMove(entry.getKey(), targetX, targetY);
                        }
                        moves.add(new MoveNodePayload.Move(entry.getKey(), targetX, targetY));
                    }
                    movingNode = false;
                    if (!moves.isEmpty()) {
                        PacketDistributor.sendToServer(new MoveNodePayload(boardPos, moves));
                    }
                } else {
                    CircuitSyncPayload.NodeData moved = nodesById.get(nodeId);
                    if (moved == null || moved.gridX() != movingNodeGridX || moved.gridY() != movingNodeGridY) {
                        holdMove(nodeId, movingNodeGridX, movingNodeGridY);
                    }
                    movingNode = false;
                    PacketDistributor.sendToServer(new MoveNodePayload(boardPos,
                            List.of(new MoveNodePayload.Move(nodeId, movingNodeGridX, movingNodeGridY))));
                }
                movingSelectedNodes = false;
                groupDragOrigins.clear();
            } else if (movingSelectedNodes) {
                movingSelectedNodes = false;
                groupDragOrigins.clear();
            } else {
                PacketDistributor.sendToServer(new RemoveNodePayload(boardPos, List.of(nodeId)));
                CircuitUiSounds.removeNode();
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

    /**
     * Shift-scroll on a configurable node. Returns true if a packet was sent (value actually changed).
     */
    private boolean scrollNodeConfig(CircuitSyncPayload.NodeData hovered, int delta) {
        CircuitNodeKind kind = hovered.kindEnum();
        if (kind == CircuitNodeKind.SIMULATED_ALTITUDE_SENSOR) {
            boolean high = hasControlDown();
            int current = high ? hovered.auxB() : hovered.auxA();
            int next = previewAltitudeSensorValue(hovered, high, delta);
            if (next == current) {
                return false;
            }
            playConfigureScrollSound(delta);
            PacketDistributor.sendToServer(new SetNodeSensorConfigPayload(
                    boardPos, hovered.id(), high ? 1 : 0, current + delta));
            return true;
        }
        if ((kind == CircuitNodeKind.SIMULATED_VELOCITY_SENSOR
                || kind == CircuitNodeKind.SIMULATED_ANGULAR_VELOCITY_SENSOR) && hasControlDown()) {
            int current = hovered.auxA();
            int next = Math.floorMod(current + delta, 3);
            if (next == current) {
                return false;
            }
            playConfigureScrollSound(delta);
            PacketDistributor.sendToServer(new SetNodeSensorConfigPayload(
                    boardPos, hovered.id(), 1, next));
            return true;
        }
        if (kind == CircuitNodeKind.SOUND && hasControlDown()) {
            int current = hovered.auxA();
            int next = Math.floorMod(current + delta, 4);
            if (next == current) {
                return false;
            }
            playConfigureScrollSound(delta);
            PacketDistributor.sendToServer(new SetNodeSensorConfigPayload(boardPos, hovered.id(), 1, next));
            return true;
        }
        if (kind == CircuitNodeKind.SOUND) {
            int current = hovered.configValue();
            int next = CircuitNodeKind.clampSoundNote(current + delta);
            if (next == current) {
                return false;
            }
            playConfigureScrollSound(delta);
            PacketDistributor.sendToServer(new SetNodeConfigValuePayload(boardPos, hovered.id(), next));
            return true;
        }
        int current = hovered.configValue();
        int next = kind.clampConfigValue(current + delta);
        if (next == current) {
            return false;
        }
        playConfigureScrollSound(delta);
        PacketDistributor.sendToServer(new SetNodeConfigValuePayload(boardPos, hovered.id(), next));
        return true;
    }

    /** Matches {@link com.ehren.createcircuitboard.circuit.CircuitBoardBlockEntity#setNodeSensorConfig} for altitude. */
    private static int previewAltitudeSensorValue(CircuitSyncPayload.NodeData hovered, boolean highSlot, int delta) {
        int current = highSlot ? hovered.auxB() : hovered.auxA();
        int clamped = Math.max(-2048, Math.min(2048, current + delta));
        if (highSlot) {
            return Math.max(clamped, hovered.auxA() + 1);
        }
        return Math.min(clamped, hovered.auxB() - 1);
    }

    private static void playConfigureScrollSound(int delta) {
        if (delta > 0) {
            CircuitUiSounds.configureValueScrollUp();
        } else {
            CircuitUiSounds.configureValueScrollDown();
        }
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
                if (delta != 0) {
                    scrollNodeConfig(hovered, delta);
                    return true;
                }
            }
        }
        float newZoom = (float) (zoom + scrollY * 0.1);
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, newZoom));
        return true;
    }

    private void openSoundScreen(int nodeId) {
        if (minecraft != null) {
            minecraft.setScreen(new CircuitSoundScreen(this, nodeId));
        }
    }

    private static String soundWaveName(int wave) {
        return switch (Math.floorMod(wave, 4)) {
            case 1 -> "Sine";
            case 2 -> "Triangle";
            case 3 -> "Noise";
            default -> "Square";
        };
    }

    private static String soundNoteName(int note) {
        int midi = CircuitNodeKind.soundMidiNote(note);
        String name = switch (midi % 12) {
            case 1 -> "C#";
            case 2 -> "D";
            case 3 -> "D#";
            case 4 -> "E";
            case 5 -> "F";
            case 6 -> "F#";
            case 7 -> "G";
            case 8 -> "G#";
            case 9 -> "A";
            case 10 -> "A#";
            case 11 -> "B";
            default -> "C";
        };
        return name + ((midi / 12) - 1);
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
                        new CircuitBlueprint.Frequencies(node.freqFirst(), node.freqLast()),
                        node.auxA(), node.auxB()));
            }
        }
        List<CircuitBlueprint.Wire> selectedWires = new ArrayList<>();
        for (int i = 0; i < all.wires().size(); i++) {
            CircuitSyncPayload.WireData source = wires.get(i);
            CircuitBlueprint.Wire wire = all.wires().get(i);
            Integer from = index.get(source.fromNodeId());
            Integer to = index.get(source.toNodeId());
            if (from != null && to != null) {
                selectedWires.add(new CircuitBlueprint.Wire(from, to, source.fromPort()));
            }
        }
        return new CircuitBlueprint(selected, selectedWires);
    }

    private void pasteSelection() {
        if (copiedSelection == null || copiedSelection.nodes().isEmpty()) {
            return;
        }
        pendingPastedCells.clear();
        pendingPasteSyncs = 0;
        pendingReselectCells.clear();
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
                    node.kind(), node.configValue(), node.label(), node.frequencies(), node.auxA(), node.auxB()));
            pendingPastedCells.add(cellKey(node.gridX() + offsetX, node.gridY() + offsetY));
        }
        List<CircuitBlueprint.Wire> mergedWires = new ArrayList<>(current.wires());
        for (CircuitBlueprint.Wire wire : copiedSelection.wires()) {
            mergedWires.add(new CircuitBlueprint.Wire(wire.fromIndex() + nodeOffset, wire.toIndex() + nodeOffset,
                    wire.fromPort()));
        }
        if (!hasUnlimitedNodes() && mergedNodes.size() > nodeCapacity) {
            pendingPastedCells.clear();
            showStatus(Component.translatable("gui.createcircuitboard.circuit_board.load_too_large"));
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
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (hasControlDown() && isLayoutLetter(keyCode, scanCode, 'z', GLFW.GLFW_KEY_Z)) {
            idsBeforeHistoryOp = new HashSet<>(nodesById.keySet());
            PacketDistributor.sendToServer(new UndoCircuitPayload(boardPos));
            return true;
        }
        if (hasControlDown() && isLayoutLetter(keyCode, scanCode, 'y', GLFW.GLFW_KEY_Y)) {
            idsBeforeHistoryOp = new HashSet<>(nodesById.keySet());
            PacketDistributor.sendToServer(new RedoCircuitPayload(boardPos));
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_X && !selectedNodeIds.isEmpty()) {
            if (deleteArmed) {
                List<Integer> nodeIds = new ArrayList<>(selectedNodeIds);
                pendingReselectCells.clear();
                for (Integer nodeId : nodeIds) {
                    CircuitSyncPayload.NodeData node = nodesById.get(nodeId);
                    if (node != null) {
                        pendingReselectCells.put(nodeId, cellKey(node.gridX(), node.gridY()));
                    }
                }
                PacketDistributor.sendToServer(new RemoveNodePayload(boardPos, nodeIds));
                if (nodeIds.size() > 1) {
                    CircuitUiSounds.groupRemove();
                } else {
                    CircuitUiSounds.removeNode();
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

    /**
     * Matches the letter the keyboard layout would type, so Ctrl+Z/Y follow the keycaps
     * (QWERTZ puts Z where Y sits on QWERTY). Falls back to the physical GLFW key if
     * the layout name is unavailable.
     */
    private static boolean isLayoutLetter(int keyCode, int scanCode, char letter, int fallbackKey) {
        String name = GLFW.glfwGetKeyName(keyCode, scanCode);
        if (name != null && !name.isEmpty()) {
            return name.length() == 1 && Character.toLowerCase(name.charAt(0)) == letter;
        }
        return keyCode == fallbackKey;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
