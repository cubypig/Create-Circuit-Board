package com.ehren.createcircuitboard.circuit;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A portable, position-independent snapshot of a circuit's layout: the design only, with no
 * runtime state (signals, gate timers, delay buffers all start fresh when it is applied).
 *
 * <p>This is the single representation shared by the saved-circuit file format, the
 * client -> server load packet, and {@link CircuitBoardBlockEntity#applyBlueprint}. Wires refer to
 * nodes by their <em>index</em> in {@link #nodes()} rather than by node id, so a blueprint never
 * carries ids that could collide with those already handed out by the board it is loaded onto.
 */
public record CircuitBlueprint(List<Node> nodes, List<Wire> wires) {
    /** Bumped only if the on-disk layout changes incompatibly; older files are still read. */
    public static final int CURRENT_VERSION = 1;
    /** Ceiling on a blueprint's size. Node capacity is normally far lower, but a hand-edited file
     *  or a hostile packet must not be able to make us allocate without bound before we check it. */
    public static final int MAX_NODES = 1024;
    public static final int MAX_WIRES = 4096;
    /** Matches the label limit in {@link com.ehren.createcircuitboard.circuit.network.CircuitSyncPayload}. */
    public static final int MAX_LABEL_LENGTH = 32;

    public static final CircuitBlueprint EMPTY = new CircuitBlueprint(List.of(), List.of());

    /** The two frequency item slots, grouped so the {@link Node} codec stays within 6 composite fields. */
    public record Frequencies(ItemStack first, ItemStack last) {
        public static final Frequencies EMPTY = new Frequencies(ItemStack.EMPTY, ItemStack.EMPTY);

        public static final StreamCodec<RegistryFriendlyByteBuf, Frequencies> STREAM_CODEC = StreamCodec.composite(
                ItemStack.OPTIONAL_STREAM_CODEC, Frequencies::first,
                ItemStack.OPTIONAL_STREAM_CODEC, Frequencies::last,
                Frequencies::new);
    }

    public record Node(int gridX, int gridY, int kind, int configValue, String label, Frequencies frequencies,
                       int auxA, int auxB, boolean keepAux) {
        public Node(int gridX, int gridY, int kind, int configValue, String label, Frequencies frequencies) {
            this(gridX, gridY, kind, configValue, label, frequencies, 0, 0, false);
        }

        public Node(int gridX, int gridY, int kind, int configValue, String label, Frequencies frequencies,
                    int auxA, int auxB) {
            this(gridX, gridY, kind, configValue, label, frequencies, auxA, auxB, true);
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, Node> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public Node decode(RegistryFriendlyByteBuf buf) {
                return new Node(
                        ByteBufCodecs.VAR_INT.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf),
                        ByteBufCodecs.stringUtf8(MAX_LABEL_LENGTH).decode(buf),
                        Frequencies.STREAM_CODEC.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf));
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, Node node) {
                ByteBufCodecs.VAR_INT.encode(buf, node.gridX);
                ByteBufCodecs.VAR_INT.encode(buf, node.gridY);
                ByteBufCodecs.VAR_INT.encode(buf, node.kind);
                ByteBufCodecs.VAR_INT.encode(buf, node.configValue);
                ByteBufCodecs.stringUtf8(MAX_LABEL_LENGTH).encode(buf, node.label);
                Frequencies.STREAM_CODEC.encode(buf, node.frequencies);
                ByteBufCodecs.VAR_INT.encode(buf, node.auxA);
                ByteBufCodecs.VAR_INT.encode(buf, node.auxB);
            }
        };

        public CircuitNodeKind kindEnum() {
            return CircuitNodeKind.byId(kind);
        }
    }

    /** A directional connection between two entries of {@link #nodes()}, by index. */
    public record Wire(int fromIndex, int toIndex, int fromPort) {
        public Wire(int fromIndex, int toIndex) {
            this(fromIndex, toIndex, 0);
        }
        public static final StreamCodec<RegistryFriendlyByteBuf, Wire> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Wire::fromIndex,
                ByteBufCodecs.VAR_INT, Wire::toIndex,
                ByteBufCodecs.VAR_INT, Wire::fromPort,
                Wire::new);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, CircuitBlueprint> STREAM_CODEC = StreamCodec.composite(
            Node.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_NODES)), CircuitBlueprint::nodes,
            Wire.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_WIRES)), CircuitBlueprint::wires,
            CircuitBlueprint::new);

    public int nodeCount() {
        return nodes.size();
    }

    public boolean isEmpty() {
        return nodes.isEmpty();
    }

    /**
     * Returns a copy with every invariant the rest of the mod relies on enforced: size capped,
     * unavailable node kinds dropped, config values clamped per kind, labels truncated, at most one
     * node per grid cell, and wires reduced to in-range, distinct, non-duplicate index pairs
     * (remapped around any node that was dropped).
     *
     * <p>Both file loads and incoming packets go through this, since neither source is trusted:
     * files can be hand-edited or come from a different mod version, and packets from a modified
     * client can contain anything at all.
     */
    public CircuitBlueprint sanitized() {
        List<Node> cleanNodes = new ArrayList<>();
        int[] remap = new int[nodes.size()];
        Arrays.fill(remap, -1);
        Set<Long> occupiedCells = new HashSet<>();

        for (int i = 0; i < nodes.size() && cleanNodes.size() < MAX_NODES; i++) {
            Node node = nodes.get(i);
            CircuitNodeKind kind = node.kindEnum();
            if (!kind.isAvailable()) {
                continue;
            }
            if (!occupiedCells.add(packPair(node.gridX(), node.gridY()))) {
                continue;
            }
            remap[i] = cleanNodes.size();
            int config = kind.clampConfigValue(node.configValue());
            Frequencies frequencies = node.frequencies() == null ? Frequencies.EMPTY : node.frequencies();
            if (node.keepAux()) {
                int auxA = node.auxA();
                int auxB = node.auxB();
                if (kind == CircuitNodeKind.SOUND) {
                    auxA = Math.floorMod(auxA, 4);
                    auxB = Math.max(0, auxB);
                }
                cleanNodes.add(new Node(node.gridX(), node.gridY(), kind.ordinal(), config,
                        truncateLabel(node.label()), frequencies, auxA, auxB));
            } else {
                cleanNodes.add(new Node(node.gridX(), node.gridY(), kind.ordinal(), config,
                        truncateLabel(node.label()), frequencies));
            }
        }

        List<Wire> cleanWires = new ArrayList<>();
        Set<Long> seenWires = new HashSet<>();
        for (Wire wire : wires) {
            if (cleanWires.size() >= MAX_WIRES) {
                break;
            }
            int from = mapIndex(remap, wire.fromIndex());
            int to = mapIndex(remap, wire.toIndex());
            if (from < 0 || to < 0 || from == to) {
                continue;
            }
            Node sourceNode = cleanNodes.get(from);
            Node targetNode = cleanNodes.get(to);
            if (sourceNode.kindEnum() == CircuitNodeKind.SOUND
                    || targetNode.kindEnum().isSimulatedSensor()
                    || wire.fromPort() < 0 || wire.fromPort() >= targetPortCount(sourceNode.kindEnum())) {
                continue;
            }
            if (!seenWires.add(packPair(from, to))) {
                continue;
            }
            cleanWires.add(new Wire(from, to, wire.fromPort()));
        }

        return new CircuitBlueprint(List.copyOf(cleanNodes), List.copyOf(cleanWires));
    }

    /**
     * Returns a copy shifted so the layout's bounding box is centred on grid origin, which is where
     * the screen's "reset view" lands. Without this, a circuit designed far from the origin would
     * load somewhere off-screen.
     */
    public CircuitBlueprint centered() {
        if (nodes.isEmpty()) {
            return this;
        }
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (Node node : nodes) {
            minX = Math.min(minX, node.gridX());
            maxX = Math.max(maxX, node.gridX());
            minY = Math.min(minY, node.gridY());
            maxY = Math.max(maxY, node.gridY());
        }
        int offsetX = Math.floorDiv(minX + maxX, 2);
        int offsetY = Math.floorDiv(minY + maxY, 2);
        if (offsetX == 0 && offsetY == 0) {
            return this;
        }
        List<Node> shifted = new ArrayList<>(nodes.size());
        for (Node node : nodes) {
            shifted.add(node.keepAux()
                    ? new Node(node.gridX() - offsetX, node.gridY() - offsetY, node.kind(),
                    node.configValue(), node.label(), node.frequencies(), node.auxA(), node.auxB())
                    : new Node(node.gridX() - offsetX, node.gridY() - offsetY, node.kind(),
                    node.configValue(), node.label(), node.frequencies()));
        }
        return new CircuitBlueprint(List.copyOf(shifted), wires);
    }

    private static int mapIndex(int[] remap, int index) {
        return index < 0 || index >= remap.length ? -1 : remap[index];
    }

    private static int targetPortCount(CircuitNodeKind kind) {
        if (kind == CircuitNodeKind.SIMULATED_VELOCITY_SENSOR
                || kind == CircuitNodeKind.SIMULATED_ANGULAR_VELOCITY_SENSOR) {
            return 2;
        }
        if (kind == CircuitNodeKind.SIMULATED_GIMBAL_SENSOR) return 4;
        return 1;
    }

    /** Packs two ints into one long, used as a set key for both grid cells and wire endpoint pairs. */
    private static long packPair(int a, int b) {
        return (long) a << 32 | (b & 0xFFFFFFFFL);
    }

    private static String truncateLabel(String label) {
        if (label == null) {
            return "";
        }
        return label.length() <= MAX_LABEL_LENGTH ? label : label.substring(0, MAX_LABEL_LENGTH);
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Version", CURRENT_VERSION);

        ListTag nodeList = new ListTag();
        for (Node node : nodes) {
            CompoundTag nodeTag = new CompoundTag();
            nodeTag.putInt("GridX", node.gridX());
            nodeTag.putInt("GridY", node.gridY());
            nodeTag.putInt("Kind", node.kind());
            nodeTag.putInt("ConfigValue", node.configValue());
            if (!node.label().isEmpty()) {
                nodeTag.putString("Label", node.label());
            }
            if (!node.frequencies().first().isEmpty()) {
                nodeTag.put("FreqFirst", node.frequencies().first().saveOptional(registries));
            }
            if (!node.frequencies().last().isEmpty()) {
                nodeTag.put("FreqLast", node.frequencies().last().saveOptional(registries));
            }
            if (node.keepAux()) {
                nodeTag.putInt("AuxA", node.auxA());
                nodeTag.putInt("AuxB", node.auxB());
            }
            nodeList.add(nodeTag);
        }
        tag.put("Nodes", nodeList);

        ListTag wireList = new ListTag();
        for (Wire wire : wires) {
            CompoundTag wireTag = new CompoundTag();
            wireTag.putInt("From", wire.fromIndex());
            wireTag.putInt("To", wire.toIndex());
            if (wire.fromPort() != 0) wireTag.putInt("FromPort", wire.fromPort());
            wireList.add(wireTag);
        }
        tag.put("Wires", wireList);
        return tag;
    }

    /** Reads a blueprint written by {@link #save}. The result is already {@link #sanitized()}. */
    public static CircuitBlueprint load(CompoundTag tag, HolderLookup.Provider registries) {
        List<Node> loadedNodes = new ArrayList<>();
        ListTag nodeList = tag.getList("Nodes", Tag.TAG_COMPOUND);
        for (int i = 0; i < nodeList.size() && loadedNodes.size() < MAX_NODES; i++) {
            CompoundTag nodeTag = nodeList.getCompound(i);
            ItemStack first = nodeTag.contains("FreqFirst")
                    ? ItemStack.parseOptional(registries, nodeTag.getCompound("FreqFirst")) : ItemStack.EMPTY;
            ItemStack last = nodeTag.contains("FreqLast")
                    ? ItemStack.parseOptional(registries, nodeTag.getCompound("FreqLast")) : ItemStack.EMPTY;
            loadedNodes.add(nodeTag.contains("AuxA")
                    ? new Node(nodeTag.getInt("GridX"), nodeTag.getInt("GridY"), nodeTag.getInt("Kind"),
                    nodeTag.getInt("ConfigValue"), nodeTag.getString("Label"), new Frequencies(first, last),
                    nodeTag.getInt("AuxA"), nodeTag.getInt("AuxB"))
                    : new Node(nodeTag.getInt("GridX"), nodeTag.getInt("GridY"), nodeTag.getInt("Kind"),
                    nodeTag.getInt("ConfigValue"), nodeTag.getString("Label"), new Frequencies(first, last)));
        }

        List<Wire> loadedWires = new ArrayList<>();
        ListTag wireList = tag.getList("Wires", Tag.TAG_COMPOUND);
        for (int i = 0; i < wireList.size() && loadedWires.size() < MAX_WIRES; i++) {
            CompoundTag wireTag = wireList.getCompound(i);
            loadedWires.add(new Wire(wireTag.getInt("From"), wireTag.getInt("To"),
                    wireTag.getInt("FromPort")));
        }

        return new CircuitBlueprint(loadedNodes, loadedWires).sanitized();
    }
}
