package com.ehren.createcircuitboard.circuit;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.circuit.network.CircuitBoardNetworking;
import com.ehren.createcircuitboard.compat.DriveBySableCompat;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.api.schematic.nbt.PartialSafeNBT;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.EnumSet;

/**
 * Holds a scrollable/variable-size grid of redstone link nodes and traced wires.
 * Each node is individually registered into Create's global redstone link network
 * so it interoperates bidirectionally with real in-world Redstone Link blocks.
 */
public final class CircuitBoardBlockEntity extends BlockEntity implements PartialSafeNBT {
    private static final int MAX_REENTRANT_PROPAGATION_PASSES = 16;

    /** Nodes a fresh board can hold before it needs a Circuit Extension Upgrade. */
    public static int baseNodeLimit() {
        return com.ehren.createcircuitboard.CircuitBoardConfigs.baseNodeLimit();
    }

    /** How many extra nodes each Circuit Extension Upgrade grants. */
    public static int nodesPerExtension() {
        return com.ehren.createcircuitboard.CircuitBoardConfigs.upgradeNodeValue();
    }
    /** Capacity value meaning "no limit", granted by the creative upgrade. */
    public static final int UNLIMITED_NODES = -1;

    private final AtomicInteger nextNodeId = new AtomicInteger(0);
    private final Map<Integer, CircuitNode> nodes = new HashMap<>();
    private final Map<Integer, CircuitLinkNode> linkNodes = new HashMap<>();
    private final Map<Integer, Integer> publishedDriveBySableSignals = new HashMap<>();
    private final Map<Integer, String> publishedDriveBySableChannelNames = new HashMap<>();
    private final List<CircuitWire> wires = new ArrayList<>();
    private static final int MAX_HISTORY = 10;
    private final Deque<CompoundTag> undoHistory = new ArrayDeque<>();
    private final Deque<CompoundTag> redoHistory = new ArrayDeque<>();
    /** Count of nodes whose kind is tick-driven (DELAY/CLOCK/TOGGLE/RAMP/SEQUENCER), kept in sync as
     *  nodes are added/removed/re-kinded so {@link #tickStatefulGates()} can skip iterating the whole
     *  node map on every server tick for boards that don't have any (the common case). */
    private int statefulGateCount;
    private boolean propagatingSignals;
    private boolean propagationRequested;

    /** Whether a Circuit Cover is installed, hiding the board and locking its GUI. */
    private boolean covered;
    /** Block state the installed cover imitates; the plain copycat texture until one is applied. */
    private BlockState coverMaterial = AllBlocks.COPYCAT_BASE.getDefaultState();
    /** The block item spent on the cover's material, handed back when the cover is removed. */
    private ItemStack consumedCoverMaterial = ItemStack.EMPTY;

    /** How many nodes this board may hold, or {@link #UNLIMITED_NODES}. Raised by upgrade items. */
    private int nodeCapacity = baseNodeLimit();
    private final EnumSet<CircuitNodeKind> simulatedUnlocks = EnumSet.noneOf(CircuitNodeKind.class);

    /** Cover state the client has already meshed, so redraws only happen on a real change. */
    private boolean renderedCovered;
    private BlockState renderedCoverMaterial = AllBlocks.COPYCAT_BASE.getDefaultState();

    public CircuitBoardBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public boolean isCovered() {
        return covered;
    }

    public void recordHistoryBeforeEdit() {
        CompoundTag snapshot = new CompoundTag();
        saveAdditional(snapshot, level.registryAccess());
        undoHistory.addLast(snapshot);
        while (undoHistory.size() > MAX_HISTORY) undoHistory.removeFirst();
        redoHistory.clear();
    }

    public boolean undo() {
        if (undoHistory.isEmpty()) return false;
        CompoundTag current = new CompoundTag();
        saveAdditional(current, level.registryAccess());
        redoHistory.addLast(current);
        restoreHistorySnapshot(undoHistory.removeLast());
        return true;
    }

    public boolean redo() {
        if (redoHistory.isEmpty()) return false;
        CompoundTag current = new CompoundTag();
        saveAdditional(current, level.registryAccess());
        undoHistory.addLast(current);
        restoreHistorySnapshot(redoHistory.removeLast());
        return true;
    }

    private void restoreHistorySnapshot(CompoundTag snapshot) {
        List<CircuitNode> playing = playingSoundNodes();
        for (Integer nodeId : new ArrayList<>(linkNodes.keySet())) unregisterLink(nodeId);
        loadAdditional(snapshot, level.registryAccess());
        for (CircuitNode old : playing) {
            CircuitNode now = nodes.get(old.getId());
            if (now == null || now.getKind() != CircuitNodeKind.SOUND || now.getSignal() <= 0) {
                stopSoundIfPlaying(old);
            }
        }
        for (CircuitNode node : nodes.values()) registerLinkIfNeeded(node);
        setChanged();
        propagateSignals();
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    public BlockState getCoverMaterial() {
        return coverMaterial;
    }

    public boolean hasCustomCoverMaterial() {
        return !AllBlocks.COPYCAT_BASE.has(coverMaterial);
    }

    public ItemStack getConsumedCoverMaterial() {
        return consumedCoverMaterial;
    }

    public void installCover() {
        covered = true;
        coverMaterial = AllBlocks.COPYCAT_BASE.getDefaultState();
        consumedCoverMaterial = ItemStack.EMPTY;
        syncCover();
    }

    public void removeCover() {
        covered = false;
        coverMaterial = AllBlocks.COPYCAT_BASE.getDefaultState();
        consumedCoverMaterial = ItemStack.EMPTY;
        syncCover();
    }

    public void setCoverMaterial(BlockState material, ItemStack consumed) {
        coverMaterial = material;
        consumedCoverMaterial = consumed.copyWithCount(1);
        syncCover();
    }

    /** Strips the applied texture but leaves the cover itself installed. */
    public void clearCoverMaterial() {
        coverMaterial = AllBlocks.COPYCAT_BASE.getDefaultState();
        consumedCoverMaterial = ItemStack.EMPTY;
        syncCover();
    }

    /** Persists the cover and pushes it to clients, which need it to pick the right model. */
    private void syncCover() {
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_ALL);
        }
    }

    private static boolean isStatefulGate(CircuitNodeKind kind) {
        return kind == CircuitNodeKind.DELAY_GATE || kind == CircuitNodeKind.CLOCK_GATE
                || kind == CircuitNodeKind.TOGGLE_GATE || kind == CircuitNodeKind.RAMP_GATE
                || kind == CircuitNodeKind.SEQUENCER_GATE || kind.isSimulatedSensor()
                || kind == CircuitNodeKind.SOUND;
    }

    public CircuitNode getNode(int nodeId) {
        return nodes.get(nodeId);
    }

    public Map<Integer, CircuitNode> getNodes() {
        return nodes;
    }

    public List<CircuitWire> getWires() {
        return wires;
    }

    /** How many nodes this board may hold, or {@link #UNLIMITED_NODES} if it has the creative upgrade. */
    public int getNodeCapacity() {
        return nodeCapacity;
    }

    public boolean hasUnlimitedNodes() {
        return nodeCapacity == UNLIMITED_NODES;
    }

    public boolean isSimulatedSensorUnlocked(CircuitNodeKind kind) {
        return simulatedUnlocks.contains(kind);
    }

    public boolean unlockSimulatedSensor(CircuitNodeKind kind) {
        if (!kind.isSimulatedSensor() || !com.ehren.createcircuitboard.compat.SimulatedCompat.isLoaded()) {
            return false;
        }

        boolean changed = simulatedUnlocks.add(kind);
        if (changed) setChanged();
        return changed;
    }

    public int simulatedUnlockMask() {
        int mask = 0;
        for (CircuitNodeKind kind : simulatedUnlocks) {
            mask |= 1 << kind.ordinal();
        }

        return mask;
    }

    /** Labels used by Drive By Sable for a channel, in node order and without duplicates. */
    public List<String> getDriveBySableChannelLabels(int channel) {
        Set<String> labels = new LinkedHashSet<>();
        for (CircuitNode node : nodes.values()) {
            if (node.getKind() == CircuitNodeKind.DRIVE_BY_SABLE
                    && node.getConfigValue() == channel && !node.getLabel().isBlank()) {
                labels.add(node.getLabel());
            }
        }
        return List.copyOf(labels);
    }

    /**
     * Cable-network id for a channel: {@code "5"} when unnamed, or {@code "5 (Flaps, Gear)"}
     * when Drive By Sable nodes on that channel have labels. The leading number stays 1-100
     * so existing numeric connections keep working.
     */
    public String formatDriveBySableChannel(int channel) {
        List<String> labels = getDriveBySableChannelLabels(channel);
        if (labels.isEmpty()) {
            return Integer.toString(channel);
        }
        return channel + " (" + String.join(", ", labels) + ")";
    }

    public List<String> getDriveBySableChannelIds() {
        List<String> ids = new ArrayList<>(100);
        for (int channel = 1; channel <= 100; channel++) {
            ids.add(formatDriveBySableChannel(channel));
        }
        return ids;
    }

    public static int parseDriveBySableChannel(String channel) {
        if (channel == null || channel.isEmpty()) {
            return -1;
        }
        int digits = 0;
        while (digits < channel.length() && Character.isDigit(channel.charAt(digits))) {
            digits++;
        }
        if (digits == 0) {
            return -1;
        }
        try {
            int value = Integer.parseInt(channel.substring(0, digits));
            return value >= 1 && value <= 100 ? value : -1;
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    public boolean isAtNodeLimit() {
        return !hasUnlimitedNodes() && nodes.size() >= nodeCapacity;
    }

    /** Applies a Circuit Extension Upgrade. Returns false if the board is already unlimited. */
    public boolean extendNodeCapacity() {
        if (hasUnlimitedNodes()) {
            return false;
        }
        nodeCapacity += nodesPerExtension();
        setChanged();
        return true;
    }

    /** Applies the creative upgrade. Returns false if the board is already unlimited. */
    public boolean unlockUnlimitedNodes() {
        if (hasUnlimitedNodes()) {
            return false;
        }
        nodeCapacity = UNLIMITED_NODES;
        setChanged();
        return true;
    }

    /**
     * Places a new node at the given grid position; returns its assigned id, or -1 if the board is
     * full or that cell is already taken.
     */
    public int addNode(int gridX, int gridY, CircuitNodeKind kind) {
        if (isAtNodeLimit() || isOccupied(gridX, gridY, -1)) {
            return -1;
        }
        int id = nextNodeId.getAndIncrement();
        CircuitNode node = new CircuitNode(id, gridX, gridY, kind);
        nodes.put(id, node);
        if (isStatefulGate(kind)) {
            statefulGateCount++;
        }
        if (kind == CircuitNodeKind.DRIVE_BY_SABLE) {
            node.setAuxA(DriveBySableCompat.getSinkSignal(this, node.getConfigValue()));
        }
        registerLinkIfNeeded(node);
        setChanged();
        propagateSignals();
        return id;
    }

    public void removeNode(int nodeId) {
        CircuitNode removed = nodes.remove(nodeId);
        stopSoundIfPlaying(removed);
        if (removed != null && isStatefulGate(removed.getKind())) {
            statefulGateCount--;
        }
        wires.removeIf(wire -> wire.getFromNodeId() == nodeId || wire.getToNodeId() == nodeId);
        unregisterLink(nodeId);
        compactIfEmpty();
        setChanged();
        propagateSignals();
    }

    /** Resets id assignment once a board has no design on it, so new placements start from id 0. */
    private void compactIfEmpty() {
        if (!nodes.isEmpty()) {
            return;
        }
        wires.clear();
        nextNodeId.set(0);
    }

    /**
     * Whether a node already sits on this grid cell, ignoring {@code exceptNodeId} (pass -1 to
     * check against every node). Grid cells hold a single node, so both placing and moving are
     * rejected when the target is taken.
     */
    private boolean isOccupied(int gridX, int gridY, int exceptNodeId) {
        for (CircuitNode other : nodes.values()) {
            if (other.getId() != exceptNodeId && other.getGridX() == gridX && other.getGridY() == gridY) {
                return true;
            }
        }
        return false;
    }

    public void moveNode(int nodeId, int gridX, int gridY) {
        CircuitNode node = nodes.get(nodeId);
        if (node == null || node.getGridX() == gridX && node.getGridY() == gridY
                || isOccupied(gridX, gridY, nodeId)) {
            return;
        }
        node.setGridPos(gridX, gridY);
        setChanged();
    }

    /**
     * Wipes this board and rebuilds it from a saved blueprint, returning false and leaving the board
     * untouched if the circuit needs more nodes than the board can hold. Only the design is restored;
     * signals, gate timers and delay buffers all start fresh.
     *
     * <p>The blueprint is re-sanitized here rather than trusted, because it reaches the server from a
     * client-side file that may have been hand-edited or produced by a different version of the mod.
     */
    public boolean applyBlueprint(CircuitBlueprint blueprint) {
        CircuitBlueprint clean = blueprint.sanitized();
        if (!hasUnlimitedNodes() && clean.nodeCount() > nodeCapacity) {
            return false;
        }

        // Leave every Create redstone-link network before dropping the nodes that joined them,
        // or the network handler keeps stale entries pointing at nodes that no longer exist.
        for (Integer linkedNodeId : new ArrayList<>(linkNodes.keySet())) {
            unregisterLink(linkedNodeId);
        }
        stopPlayingSounds();
        nodes.clear();
        wires.clear();
        statefulGateCount = 0;
        // Deliberately not resetting nextNodeId: a packet already in flight from a client that still
        // has the old grid would otherwise land on a reused id and edit an unrelated new node.

        int[] assignedIds = new int[clean.nodeCount()];
        for (int i = 0; i < clean.nodeCount(); i++) {
            CircuitBlueprint.Node definition = clean.nodes().get(i);
            CircuitNodeKind kind = definition.kindEnum();
            int id = nextNodeId.getAndIncrement();
            CircuitNode node = new CircuitNode(id, definition.gridX(), definition.gridY(), kind);
            node.setConfigValue(definition.configValue());
            node.setLabel(definition.label());
            node.setFrequencySlot(true, definition.frequencies().first());
            node.setFrequencySlot(false, definition.frequencies().last());
            if (definition.keepAux() && kind != CircuitNodeKind.DRIVE_BY_SABLE) {
                node.setAuxA(definition.auxA());
                node.setAuxB(definition.auxB());
            }
            if (kind == CircuitNodeKind.DRIVE_BY_SABLE) {
                node.setAuxA(DriveBySableCompat.getSinkSignal(this, definition.configValue()));
            }
            nodes.put(id, node);
            if (isStatefulGate(kind)) {
                statefulGateCount++;
            }
            assignedIds[i] = id;
        }

        for (CircuitBlueprint.Wire wire : clean.wires()) {
            wires.add(new CircuitWire(assignedIds[wire.fromIndex()], assignedIds[wire.toIndex()], wire.fromPort()));
        }

        // Joining a Create redstone-link network can synchronously deliver power back through
        // onNodeReceivedStrength, which propagates. Registering only once the nodes and wires are
        // all in place means those callbacks see a complete board instead of a half-built one, and
        // collapses what would otherwise be one propagation per link node into the single pass below.
        for (int id : assignedIds) {
            registerLinkIfNeeded(nodes.get(id));
        }

        if (clean.nodeCount() == 0) {
            compactIfEmpty();
        }
        setChanged();
        propagateSignals();
        return true;
    }

    public void setNodeKind(int nodeId, CircuitNodeKind kind) {
        CircuitNode node = nodes.get(nodeId);
        if (node == null) {
            return;
        }
        if (node.getKind() == CircuitNodeKind.SOUND && kind != CircuitNodeKind.SOUND) {
            stopSoundIfPlaying(node);
        }
        boolean wasLink = node.getKind().isRedstoneLink();
        boolean willBeLink = kind.isRedstoneLink();
        boolean wasDriveBySable = node.getKind() == CircuitNodeKind.DRIVE_BY_SABLE;
        if (isStatefulGate(node.getKind())) {
            statefulGateCount--;
        }
        if (isStatefulGate(kind)) {
            statefulGateCount++;
        }
        if (wasLink && !willBeLink) {
            unregisterLink(nodeId);
        }
        node.setKind(kind);
        if (kind == CircuitNodeKind.SOUND) {
            node.setConfigValue(kind.defaultConfigValue());
            node.setAuxA(0);
            node.setAuxB(0);
            node.setSignal(0);
        }
        if (kind == CircuitNodeKind.DRIVE_BY_SABLE) {
            if (node.getConfigValue() < 1 || node.getConfigValue() > 100) {
                node.setConfigValue(kind.defaultConfigValue());
            }
            node.setAuxA(DriveBySableCompat.getSinkSignal(this, node.getConfigValue()));
        }
        if (!wasLink && willBeLink) {
            registerLinkIfNeeded(node);
        } else if (wasLink && willBeLink) {
            updateNetwork(nodeId);
        }
        setChanged();
        propagateSignals();
        if ((wasDriveBySable || kind == CircuitNodeKind.DRIVE_BY_SABLE)
                && level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    public void setNodeFrequency(int nodeId, boolean first, ItemStack stack) {
        CircuitNode node = nodes.get(nodeId);
        if (node == null) {
            return;
        }
        CircuitLinkNode linkNode = linkNodes.get(nodeId);
        // Frequency changed: leave the old network before updating the key, then rejoin.
        if (linkNode != null && level != null && !level.isClientSide) {
            Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(level, linkNode);
        }
        node.setFrequencySlot(first, stack);
        if (linkNode != null && level != null && !level.isClientSide) {
            Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level, linkNode);
        }
        setChanged();
    }

    /** Called by a SEND node's transmission value changing (e.g. player set it, or an upstream gate driving it). */
    public void setNodeTransmittedSignal(int nodeId, int signal) {
        CircuitNode node = nodes.get(nodeId);
        if (node == null || node.getKind() != CircuitNodeKind.SEND) {
            return;
        }
        node.setSignal(Math.max(0, Math.min(15, signal)));
        updateNetwork(nodeId);
        setChanged();
    }

    /** Callback from CircuitLinkNode when the Create network delivers power to a RECEIVE node. */
    void onNodeReceivedStrength(int nodeId, int networkPower) {
        CircuitNode node = nodes.get(nodeId);
        if (node == null) {
            return;
        }
        int clampedPower = clampSignal(networkPower);
        if (node.getSignal() == clampedPower) {
            return;
        }
        node.setSignal(clampedPower);
        setChanged();
        propagateSignals();
    }

    private void registerLinkIfNeeded(CircuitNode node) {
        if (!node.getKind().isRedstoneLink()) {
            return;
        }
        if (level == null || level.isClientSide) {
            return;
        }
        CircuitLinkNode linkNode = new CircuitLinkNode(this, node.getId());
        linkNodes.put(node.getId(), linkNode);
        Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level, linkNode);
    }

    private void unregisterLink(int nodeId) {
        CircuitLinkNode linkNode = linkNodes.remove(nodeId);
        if (linkNode != null && level != null && !level.isClientSide) {
            Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(level, linkNode);
        }
    }

    private void updateNetwork(int nodeId) {
        CircuitLinkNode linkNode = linkNodes.get(nodeId);
        if (linkNode != null && level != null && !level.isClientSide) {
            Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, linkNode);
        }
    }

    /**
     * Recomputes every logic gate's output from its wired inputs and pushes the result
     * onward (into further gates and into any SEND nodes fed by a gate), iterating until
     * the network is stable. Wires are directional: signal flows from -> to.
     */
    public void propagateSignals() {
        if (propagatingSignals) {
            propagationRequested = true;
            return;
        }

        propagatingSignals = true;
        try {
            for (int pass = 0; pass < MAX_REENTRANT_PROPAGATION_PASSES; pass++) {
                propagationRequested = false;
                propagateSignalsUntilStable();
                publishDriveBySableSignals();
                if (!propagationRequested) {
                    break;
                }
            }
            setChanged();
        } finally {
            propagatingSignals = false;
            propagationRequested = false;
        }
    }

    private void propagateSignalsUntilStable() {
        int maxIterations = nodes.size() + wires.size() + 4;
        boolean changedAny = true;
        for (int iteration = 0; iteration < maxIterations && changedAny; iteration++) {
            changedAny = false;
            for (CircuitNode node : nodes.values()) {
                if (!node.getKind().isGate()) {
                    continue;
                }
                List<Integer> inputs = new ArrayList<>();
                for (CircuitWire wire : wires) {
                    if (wire.getToNodeId() == node.getId()) {
                        CircuitNode source = nodes.get(wire.getFromNodeId());
                        if (source != null) {
                            inputs.add(sourceSignal(source, wire.getFromPort()));
                        }
                    }
                }
                int result = evaluateGate(node, inputs);
                if (result != node.getSignal()) {
                    node.setSignal(result);
                    changedAny = true;
                }
            }
            // SEND nodes mirror their wired inputs; recompute every pass so cutting the last feed turns them off.
            for (CircuitNode node : nodes.values()) {
                if (node.getKind() != CircuitNodeKind.SEND) {
                    continue;
                }
                int desired = strongestInput(node);
                if (node.getSignal() != desired) {
                    node.setSignal(desired);
                    updateNetwork(node.getId());
                    changedAny = true;
                }
            }
        }
    }

    private static int evaluateGate(CircuitNode node, List<Integer> inputs) {
        CircuitNodeKind kind = node.getKind();
        return switch (kind) {
            case NOT_GATE -> (inputs.isEmpty() || inputs.get(0) <= 0) ? 15 : 0;
            case AND_GATE -> (!inputs.isEmpty() && inputs.stream().allMatch(v -> v > 0)) ? 15 : 0;
            case OR_GATE -> inputs.stream().anyMatch(v -> v > 0) ? 15 : 0;
            case XOR_GATE -> (inputs.stream().filter(v -> v > 0).count() % 2 == 1) ? 15 : 0;
            case ADD_GATE -> clampSignal(inputs.stream().mapToInt(Integer::intValue).sum());
            case SUB_GATE -> {
                if (inputs.isEmpty()) {
                    yield 0;
                }
                int result = inputs.get(0);
                for (int i = 1; i < inputs.size(); i++) {
                    result -= inputs.get(i);
                }
                yield clampSignal(result);
            }
            case CONSTANT_GATE -> clampSignal(node.getConfigValue());
            // DELAY_GATE, CLOCK_GATE, TOGGLE_GATE, RAMP_GATE, SEQUENCER_GATE are only ever updated by
            // tickStatefulGates(); leave them untouched here so structural propagation (wire/node edits)
            // doesn't bypass their tick-based / stateful behaviour.
            case DELAY_GATE, CLOCK_GATE, TOGGLE_GATE, RAMP_GATE, SEQUENCER_GATE,
                    SIMULATED_GIMBAL_SENSOR, SIMULATED_VELOCITY_SENSOR, SIMULATED_ANGULAR_VELOCITY_SENSOR,
                    SIMULATED_ALTITUDE_SENSOR -> node.getSignal();
            case THRESHOLD_GATE -> (!inputs.isEmpty() && inputs.get(0) >= node.getConfigValue()) ? 15 : 0;
            case MIN_GATE -> inputs.isEmpty() ? 0 : clampSignal(inputs.stream().mapToInt(Integer::intValue).min().orElse(0));
            case MAX_GATE -> inputs.isEmpty() ? 0 : clampSignal(inputs.stream().mapToInt(Integer::intValue).max().orElse(0));
            case AVERAGE_GATE -> inputs.isEmpty() ? 0 :
                    clampSignal((int) Math.round(inputs.stream().mapToInt(Integer::intValue).average().orElse(0)));
            case INVERT_GATE -> inputs.isEmpty() ? 15 : clampSignal(15 - inputs.get(0));
            // MEMORY_GATE: first wire is data, second is a write-enable trigger. While enable is high,
            // output tracks data; when enable drops, output holds its last value (a simple level-latch).
            case MEMORY_GATE -> (inputs.size() >= 2 && inputs.get(1) > 0) ? clampSignal(inputs.get(0)) : node.getSignal();
            case DRIVE_BY_SABLE -> Math.max(node.getAuxA(),
                    inputs.stream().mapToInt(Integer::intValue).max().orElse(0));
            case SOUND -> node.getSignal();
            default -> 0;
        };
    }

    private static int clampSignal(int value) {
        return Math.max(0, Math.min(15, value));
    }

    /** Strongest signal feeding this node, or 0 when nothing is wired in. */
    private int strongestInput(CircuitNode node) {
        int strongest = 0;
        for (CircuitWire wire : wires) {
            if (wire.getToNodeId() != node.getId()) {
                continue;
            }
            CircuitNode source = nodes.get(wire.getFromNodeId());
            if (source != null) {
                strongest = Math.max(strongest, sourceSignal(source, wire.getFromPort()));
            }
        }
        return strongest;
    }

    /** Finds the signal of the first (only expected) wire feeding into this node, or 0 if unwired. */
    private int firstInputSignal(CircuitNode node) {
        for (CircuitWire wire : wires) {
            if (wire.getToNodeId() == node.getId()) {
                CircuitNode source = nodes.get(wire.getFromNodeId());
                if (source != null) {
                    return source.getSignal();
                }
            }
        }
        return 0;
    }

    /**
     * Called every server tick: advances every stateful gate (DELAY/CLOCK/TOGGLE/RAMP/SEQUENCER)
     * by one tick. Returns whether any output changed (callers use this to decide whether to
     * broadcast a fresh sync to viewing players).
     */
    public boolean tickStatefulGates() {
        if (statefulGateCount == 0) {
            return false;
        }
        boolean changed = false;
        long gameTime = level != null ? level.getGameTime() : 0L;
        for (CircuitNode node : nodes.values()) {
            switch (node.getKind()) {
                case DELAY_GATE -> {
                    int delay = Math.max(0, node.getConfigValue());
                    Deque<Integer> buffer = node.getDelayBuffer();
                    buffer.addLast(firstInputSignal(node));
                    while (buffer.size() > delay + 1) {
                        buffer.removeFirst();
                    }
                    int newSignal = buffer.size() > delay ? buffer.peekFirst() : 0;
                    if (newSignal != node.getSignal()) {
                        node.setSignal(newSignal);
                        changed = true;
                    }
                }
                case CLOCK_GATE -> {
                    int half = Math.max(1, node.getConfigValue());
                    boolean high = (gameTime / half) % 2 == 0;
                    int newSignal = high ? 15 : 0;
                    if (newSignal != node.getSignal()) {
                        node.setSignal(newSignal);
                        changed = true;
                    }
                }
                case TOGGLE_GATE -> {
                    int input = firstInputSignal(node);
                    boolean risingEdge = input > 0 && node.getAuxA() <= 0;
                    node.setAuxA(input);
                    if (risingEdge) {
                        node.setSignal(node.getSignal() > 0 ? 0 : 15);
                        changed = true;
                    }
                }
                case RAMP_GATE -> {
                    int target = firstInputSignal(node);
                    int current = node.getSignal();
                    if (current != target) {
                        int ticksPerStep = Math.max(1, node.getConfigValue());
                        int ticksWaited = node.getAuxA() + 1;
                        if (ticksWaited >= ticksPerStep) {
                            int step = target > current ? 1 : -1;
                            node.setSignal(clampSignal(current + step));
                            node.setAuxA(0);
                            changed = true;
                        } else {
                            node.setAuxA(ticksWaited);
                        }
                    } else if (node.getAuxA() != 0) {
                        // Already caught up to the target: reset the counter so the next step
                        // (once the input changes again) waits the full interval, not a partial one.
                        node.setAuxA(0);
                    }
                }
                case SEQUENCER_GATE -> {
                    int input = firstInputSignal(node);
                    boolean risingEdge = input > 0 && node.getAuxA() <= 0;
                    node.setAuxA(input);
                    if (risingEdge) {
                        int steps = Math.max(2, Math.min(8, node.getConfigValue()));
                        int idx = (node.getAuxB() + 1) % steps;
                        node.setAuxB(idx);
                        int newSignal = clampSignal(Math.round(15f * idx / (steps - 1)));
                        node.setSignal(newSignal);
                        changed = true;
                    }
                }
                case SIMULATED_GIMBAL_SENSOR, SIMULATED_VELOCITY_SENSOR, SIMULATED_ANGULAR_VELOCITY_SENSOR,
                        SIMULATED_ALTITUDE_SENSOR -> {
                    int value = com.ehren.createcircuitboard.compat.SimulatedCompat.readSensor(
                            level, worldPosition,                             node.getKind(), 0, node.getConfigValue(), node.getAuxA(), node.getAuxB(), node.getAuxA());
                    if (value != node.getSignal()) {
                        node.setSignal(value);
                    }
                    // Sensor output ports are evaluated directly from the live pose during
                    // propagation. The hidden main value only represents port 0, so port 1
                    // can change while this value remains zero.
                    changed = true;
                }
                case SOUND -> {
                    int input = strongestInput(node);
                    int previous = node.getSignal();
                    boolean wasHigh = previous > 0;
                    boolean high = input > 0;
                    if (high == wasHigh && (!high || input == previous)) {
                        break;
                    }
                    node.setSignal(high ? input : 0);
                    changed = true;
                    if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                        com.ehren.createcircuitboard.circuit.network.CircuitBoardNetworking.playSound(
                                serverLevel, worldPosition, node, !high);
                    }
                }
                default -> {
                    // Not a tick-driven gate kind.
                }
            }
        }
        if (changed) {
            propagateSignals();
        }
        return changed;
    }

    public void setNodeConfigValue(int nodeId, int value) {
        CircuitNode node = nodes.get(nodeId);
        if (node == null || !node.getKind().isConfigurable()) {
            return;
        }

        int clamped = node.getKind().clampConfigValue(value);
        node.setConfigValue(clamped);
        if (node.getKind() == CircuitNodeKind.DRIVE_BY_SABLE) {
            node.setAuxA(DriveBySableCompat.getSinkSignal(this, clamped));
            if (level != null && !level.isClientSide) {
                BlockState state = getBlockState();
                level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
            }
        }
        setChanged();
        propagateSignals();
        playSoundIfActive(node);
    }

    public boolean setNodeSensorConfig(int nodeId, int slot, int value) {
        CircuitNode node = nodes.get(nodeId);
        if (node == null || slot < 0 || slot > 1) return false;
        if (node.getKind() == CircuitNodeKind.SOUND && slot == 1) {
            node.setAuxA(Math.floorMod(value, 4));
            setChanged();
            playSoundIfActive(node);
            return true;
        }
        if (!node.getKind().isSimulatedSensor()) return false;
        if (node.getKind() == CircuitNodeKind.SIMULATED_VELOCITY_SENSOR && slot == 0) {
            node.setConfigValue(Math.max(1, Math.min(50, value)));
        } else if (node.getKind() == CircuitNodeKind.SIMULATED_ANGULAR_VELOCITY_SENSOR && slot == 0) {
            node.setConfigValue(Math.max(1, Math.min(256, value)));
        } else if ((node.getKind() == CircuitNodeKind.SIMULATED_VELOCITY_SENSOR
                || node.getKind() == CircuitNodeKind.SIMULATED_ANGULAR_VELOCITY_SENSOR) && slot == 1) {
            node.setAuxA(Math.max(0, Math.min(2, value)));
        } else if (node.getKind() == CircuitNodeKind.SIMULATED_GIMBAL_SENSOR && slot == 0) {
            node.setConfigValue(Math.max(1, Math.min(90, value)));
        } else if (node.getKind() == CircuitNodeKind.SIMULATED_ALTITUDE_SENSOR) {
            int clamped = Math.max(-2048, Math.min(2048, value));
            if (slot == 0) node.setAuxA(Math.min(clamped, node.getAuxB() - 1));
            else node.setAuxB(Math.max(clamped, node.getAuxA() + 1));
        } else {
            return false;
        }
        setChanged();
        propagateSignals();
        return true;
    }

    public void setDriveBySableInput(int channel, int signal) {
        int clampedSignal = clampSignal(signal);
        boolean changed = false;
        for (CircuitNode node : nodes.values()) {
            if (node.getKind() == CircuitNodeKind.DRIVE_BY_SABLE
                    && node.getConfigValue() == channel && node.getAuxA() != clampedSignal) {
                node.setAuxA(clampedSignal);
                changed = true;
            }
        }
        if (changed) {
            propagateSignals();
            com.ehren.createcircuitboard.circuit.network.CircuitBoardNetworking.broadcastSync(this);
        }
    }

    private void publishDriveBySableSignals() {
        if (level == null || level.isClientSide) {
            return;
        }
        Map<Integer, Integer> currentSignals = new HashMap<>();
        for (CircuitNode node : nodes.values()) {
            if (node.getKind() == CircuitNodeKind.DRIVE_BY_SABLE) {
                currentSignals.merge(node.getConfigValue(), clampSignal(node.getSignal()), Math::max);
            }
        }

        Map<Integer, Integer> previousSignals = new HashMap<>(publishedDriveBySableSignals);
        Map<Integer, String> previousNames = new HashMap<>(publishedDriveBySableChannelNames);
        publishedDriveBySableSignals.clear();
        publishedDriveBySableSignals.putAll(currentSignals);
        publishedDriveBySableChannelNames.clear();
        for (int channel : currentSignals.keySet()) {
            publishedDriveBySableChannelNames.put(channel, formatDriveBySableChannel(channel));
        }

        for (int channel : previousSignals.keySet()) {
            if (!currentSignals.containsKey(channel)) {
                DriveBySableCompat.setSourceSignal(this, channel, 0);
                String previousName = previousNames.get(channel);
                if (previousName != null && !previousName.equals(Integer.toString(channel))) {
                    DriveBySableCompat.setSourceChannel(this, previousName, 0);
                }
            }
        }
        for (Map.Entry<Integer, Integer> entry : currentSignals.entrySet()) {
            int channel = entry.getKey();
            String channelName = publishedDriveBySableChannelNames.get(channel);
            String previousName = previousNames.get(channel);
            boolean signalChanged = !entry.getValue().equals(previousSignals.get(channel));
            boolean nameChanged = previousName == null || !previousName.equals(channelName);
            if (nameChanged && previousName != null && !previousName.equals(Integer.toString(channel))) {
                DriveBySableCompat.setSourceChannel(this, previousName, 0);
            }
            if (signalChanged || nameChanged) {
                DriveBySableCompat.setSourceSignal(this, channel, entry.getValue());
            }
        }
    }

    public void setNodeLabel(int nodeId, String label) {
        CircuitNode node = nodes.get(nodeId);
        if (node == null) {
            return;
        }
        String trimmed = label == null ? "" : label.strip();
        if (trimmed.length() > 24) {
            trimmed = trimmed.substring(0, 24);
        }
        node.setLabel(trimmed);
        setChanged();
        if (node.getKind() == CircuitNodeKind.DRIVE_BY_SABLE && level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
            publishDriveBySableSignals();
        }
    }

    public int addWire(int fromNodeId, int toNodeId) {
        return addWire(fromNodeId, toNodeId, 0);
    }

    public int addWire(int fromNodeId, int toNodeId, int fromPort) {
        if (fromNodeId == toNodeId || !nodes.containsKey(fromNodeId) || !nodes.containsKey(toNodeId)) {
            return -1;
        }
        CircuitNode source = nodes.get(fromNodeId);
        CircuitNode target = nodes.get(toNodeId);
        int portCount = sensorPortCount(source.getKind());
        if (source.getKind() == CircuitNodeKind.SOUND || target.getKind().isSimulatedSensor() || fromPort < 0
                || (portCount == 0 ? fromPort != 0 : fromPort >= portCount)) {
            return -1;
        }
        CircuitWire wire = new CircuitWire(fromNodeId, toNodeId, fromPort);
        if (wires.contains(wire)) {
            return -1;
        }
        wires.add(wire);
        setChanged();
        propagateSignals();
        return wires.size() - 1;
    }

    public void removeWire(int fromNodeId, int toNodeId, int fromPort) {
        wires.removeIf(wire -> wire.connects(fromNodeId, toNodeId) && wire.getFromPort() == fromPort);
        setChanged();
        propagateSignals();
    }

    public void removeWire(int fromNodeId, int toNodeId) {
        removeWire(fromNodeId, toNodeId, 0);
    }

    private static int sensorPortCount(CircuitNodeKind kind) {
        if (kind == CircuitNodeKind.SIMULATED_VELOCITY_SENSOR
                || kind == CircuitNodeKind.SIMULATED_ANGULAR_VELOCITY_SENSOR) {
            return 2;
        }
        if (kind == CircuitNodeKind.SIMULATED_GIMBAL_SENSOR) return 4;
        return 0;
    }

    private int sourceSignal(CircuitNode source, int port) {
        if (!source.getKind().isSimulatedSensor()) return clampSignal(source.getSignal());
        return com.ehren.createcircuitboard.compat.SimulatedCompat.readSensor(
                level, worldPosition, source.getKind(), port, source.getConfigValue(),
                source.getAuxA(), source.getAuxB(),
                source.getKind() == CircuitNodeKind.SIMULATED_VELOCITY_SENSOR
                        || source.getKind() == CircuitNodeKind.SIMULATED_ANGULAR_VELOCITY_SENSOR
                        ? source.getAuxA() : 0);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            for (CircuitNode node : nodes.values()) {
                registerLinkIfNeeded(node);
                if (node.getKind() == CircuitNodeKind.DRIVE_BY_SABLE) {
                    node.setAuxA(DriveBySableCompat.getSinkSignal(this, node.getConfigValue()));
                }
            }
            propagateSignals();
        }
    }

    /** Stops every sound this board has told clients to play. Used when the block itself is removed. */
    public void stopPlayingSounds() {
        for (CircuitNode node : playingSoundNodes()) {
            stopSoundIfPlaying(node);
        }
    }

    private List<CircuitNode> playingSoundNodes() {
        List<CircuitNode> playing = new ArrayList<>();
        for (CircuitNode node : nodes.values()) {
            if (node.getKind() == CircuitNodeKind.SOUND && node.getSignal() > 0) {
                playing.add(node);
            }
        }
        return playing;
    }

    private void stopSoundIfPlaying(CircuitNode node) {
        if (node == null || node.getKind() != CircuitNodeKind.SOUND || node.getSignal() <= 0) {
            return;
        }
        if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            CircuitBoardNetworking.playSound(serverLevel, worldPosition, node, true);
        }
    }

    private void playSoundIfActive(CircuitNode node) {
        if (node == null || node.getKind() != CircuitNodeKind.SOUND || node.getSignal() <= 0) {
            return;
        }
        if (level != null && !level.isClientSide && level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            CircuitBoardNetworking.playSound(serverLevel, worldPosition, node, false);
        }
    }

    @Override
    public void setRemoved() {
        if (level != null && !level.isClientSide) {
            for (CircuitLinkNode linkNode : linkNodes.values()) {
                Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(level, linkNode);
            }
            DriveBySableCompat.clearSourceSignals(this);
        }
        linkNodes.clear();
        publishedDriveBySableSignals.clear();
        publishedDriveBySableChannelNames.clear();
        super.setRemoved();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("NextNodeId", nextNodeId.get());

        ListTag nodeList = new ListTag();
        for (CircuitNode node : nodes.values()) {
            CompoundTag nodeTag = new CompoundTag();
            nodeTag.putInt("Id", node.getId());
            nodeTag.putInt("GridX", node.getGridX());
            nodeTag.putInt("GridY", node.getGridY());
            nodeTag.putInt("Kind", node.getKind().ordinal());
            nodeTag.putInt("Signal", node.getSignal());
            nodeTag.putInt("ConfigValue", node.getConfigValue());
            nodeTag.putInt("AuxA", node.getAuxA());
            nodeTag.putInt("AuxB", node.getAuxB());
            if (!node.getLabel().isEmpty()) {
                nodeTag.putString("Label", node.getLabel());
            }
            if (!node.getFrequencyFirst().isEmpty()) {
                nodeTag.put("FreqFirst", node.getFrequencyFirst().saveOptional(registries));
            }
            if (!node.getFrequencyLast().isEmpty()) {
                nodeTag.put("FreqLast", node.getFrequencyLast().saveOptional(registries));
            }
            nodeList.add(nodeTag);
        }
        tag.put("Nodes", nodeList);

        ListTag wireList = new ListTag();
        for (CircuitWire wire : wires) {
            CompoundTag wireTag = new CompoundTag();
            wireTag.putInt("From", wire.getFromNodeId());
            wireTag.putInt("To", wire.getToNodeId());
            if (wire.getFromPort() != 0) wireTag.putInt("FromPort", wire.getFromPort());
            wireList.add(wireTag);
        }
        tag.put("Wires", wireList);
        tag.putInt("NodeCapacity", nodeCapacity);
        for (CircuitNodeKind kind : simulatedUnlocks) {
            tag.putBoolean("SimulatedUnlock_" + kind.name(), true);
        }

        if (covered) {
            tag.putBoolean("Covered", true);
            tag.put("CoverMaterial", NbtUtils.writeBlockState(coverMaterial));
            if (!consumedCoverMaterial.isEmpty()) {
                tag.put("CoverMaterialItem", consumedCoverMaterial.saveOptional(registries));
            }
        }
    }

    @Override
    public void writeSafe(CompoundTag tag, HolderLookup.Provider registries) {
        saveAdditional(tag, registries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        nextNodeId.set(tag.getInt("NextNodeId"));

        nodes.clear();
        statefulGateCount = 0;
        ListTag nodeList = tag.getList("Nodes", Tag.TAG_COMPOUND);
        for (int i = 0; i < nodeList.size(); i++) {
            CompoundTag nodeTag = nodeList.getCompound(i);
            int id = nodeTag.getInt("Id");
            CircuitNodeKind kind = CircuitNodeKind.byId(nodeTag.getInt("Kind"));
            CircuitNode node = new CircuitNode(id, nodeTag.getInt("GridX"), nodeTag.getInt("GridY"), kind);
            node.setSignal(nodeTag.getInt("Signal"));
            node.setConfigValue(nodeTag.getInt("ConfigValue"));
            node.setAuxA(nodeTag.getInt("AuxA"));
            node.setAuxB(nodeTag.getInt("AuxB"));
            if (nodeTag.contains("Label")) {
                node.setLabel(nodeTag.getString("Label"));
            }
            if (nodeTag.contains("FreqFirst")) {
                node.setFrequencySlot(true, ItemStack.parseOptional(registries, nodeTag.getCompound("FreqFirst")));
            }
            if (nodeTag.contains("FreqLast")) {
                node.setFrequencySlot(false, ItemStack.parseOptional(registries, nodeTag.getCompound("FreqLast")));
            }
            nodes.put(id, node);
            if (isStatefulGate(kind)) {
                statefulGateCount++;
            }
        }

        wires.clear();
        ListTag wireList = tag.getList("Wires", Tag.TAG_COMPOUND);
        for (int i = 0; i < wireList.size(); i++) {
            CompoundTag wireTag = wireList.getCompound(i);
            wires.add(new CircuitWire(wireTag.getInt("From"), wireTag.getInt("To"),
                    wireTag.getInt("FromPort")));
        }

        covered = tag.getBoolean("Covered");
        coverMaterial = AllBlocks.COPYCAT_BASE.getDefaultState();
        if (tag.contains("CoverMaterial")) {
            BlockState stored = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound("CoverMaterial"));
            if (stored != null && !stored.isAir()) {
                coverMaterial = stored;
            }
        }
        consumedCoverMaterial = tag.contains("CoverMaterialItem")
                ? ItemStack.parseOptional(registries, tag.getCompound("CoverMaterialItem"))
                : ItemStack.EMPTY;

        nodeCapacity = tag.contains("NodeCapacity") ? tag.getInt("NodeCapacity") : baseNodeLimit();
        simulatedUnlocks.clear();
        for (CircuitNodeKind kind : new CircuitNodeKind[] {
                CircuitNodeKind.SIMULATED_GIMBAL_SENSOR,
                CircuitNodeKind.SIMULATED_VELOCITY_SENSOR,
                CircuitNodeKind.SIMULATED_ANGULAR_VELOCITY_SENSOR,
                CircuitNodeKind.SIMULATED_ALTITUDE_SENSOR}) {
            if (tag.getBoolean("SimulatedUnlock_" + kind.name())) simulatedUnlocks.add(kind);
        }
        grandfatherNodeCapacity();
    }

    /**
     * Boards built before node limits existed (or edited externally) can hold more nodes than the
     * limit allows. Rather than silently deleting their work, their capacity is raised to fit what
     * is already there, rounded up to a whole number of upgrades.
     */
    private void grandfatherNodeCapacity() {
        if (hasUnlimitedNodes() || nodes.size() <= nodeCapacity) {
            return;
        }
        int perUpgrade = nodesPerExtension();
        int upgradesNeeded = (nodes.size() - baseNodeLimit() + perUpgrade - 1) / perUpgrade;
        nodeCapacity = baseNodeLimit() + Math.max(0, upgradesNeeded) * perUpgrade;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider registries) {
        super.onDataPacket(net, packet, registries);
        redrawCover();
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        super.handleUpdateTag(tag, registries);
        // On chunk load the block entity is registered (and its model data first requested) before
        // this tag arrives, so without refreshing here the board would be meshed as uncovered and
        // stay that way until something else happened to trigger a block update.
        redrawCover();
    }

    /**
     * Rebuilds cached model data and re-meshes the block so a cover change shows up.
     *
     * Only does so when the cover actually changed: this runs from {@code handleUpdateTag} for
     * every board on every chunk load, and a client-side block update dirties a 3x3x3 region of
     * sections, so firing it unconditionally re-meshed up to eight chunk sections per board for no
     * reason.
     */
    private void redrawCover() {
        if (level == null || !level.isClientSide) {
            return;
        }
        if (covered == renderedCovered && coverMaterial == renderedCoverMaterial) {
            return;
        }
        renderedCovered = covered;
        renderedCoverMaterial = coverMaterial;

        requestModelDataUpdate();
        BlockState state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_KNOWN_SHAPE);
    }

    @Override
    public ModelData getModelData() {
        return ModelData.builder()
                .with(CircuitCoverModelData.COVERED, covered)
                .with(CircuitCoverModelData.MATERIAL, coverMaterial)
                .build();
    }

    @Override
    public void saveToItem(ItemStack stack, HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (!nodes.isEmpty() || !wires.isEmpty()) {
            saveAdditional(tag, registries);
            removeComponentsFromTag(tag);
        } else {
            if (nodeCapacity != baseNodeLimit()) {
                tag.putInt("NodeCapacity", nodeCapacity);
            }
            for (CircuitNodeKind kind : simulatedUnlocks) {
                tag.putBoolean("SimulatedUnlock_" + kind.name(), true);
            }
        }
        if (tag.isEmpty()) {
            return;
        }
        BlockItem.setBlockEntityData(stack, getType(), tag);
    }

    @Override
    public void removeComponentsFromTag(CompoundTag tag) {
        super.removeComponentsFromTag(tag);
        // A cover is dropped as its own item when the board breaks, so it must not also be carried
        // inside the board item - otherwise breaking a covered board would duplicate it.
        tag.remove("Covered");
        tag.remove("CoverMaterial");
        tag.remove("CoverMaterialItem");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        return tag;
    }

}
