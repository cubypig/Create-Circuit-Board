package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.circuit.CircuitBoardBlockEntity;
import com.ehren.createcircuitboard.circuit.CircuitNode;
import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import com.ehren.createcircuitboard.circuit.CircuitWire;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Server -> client: full sync of a circuit board's grid (nodes + wires), sent on open and after any change. */
public record CircuitSyncPayload(BlockPos boardPos, List<NodeData> nodes, List<WireData> wires,
                                 int nodeCapacity, int sensorUnlockMask) implements CustomPacketPayload {
    public static final Type<CircuitSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_sync"));

    /** The two frequency item slots, grouped so the top-level {@link NodeData} codec stays within 6 composite fields. */
    public record Frequencies(ItemStack first, ItemStack last) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Frequencies> CODEC = StreamCodec.composite(
                ItemStack.OPTIONAL_STREAM_CODEC, Frequencies::first,
                ItemStack.OPTIONAL_STREAM_CODEC, Frequencies::last,
                Frequencies::new);
    }

    /** Grid position, grouped so the top-level {@link NodeData} codec stays within 6 composite fields. */
    public record GridPos(int gridX, int gridY) {
        public static final StreamCodec<RegistryFriendlyByteBuf, GridPos> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, GridPos::gridX,
                ByteBufCodecs.VAR_INT, GridPos::gridY,
                GridPos::new);
    }

    /** Signal + config value, grouped so the top-level {@link NodeData} codec stays within 6 composite fields. */
    public record NodeState(int signal, int configValue, int auxA, int auxB) {
        public static final StreamCodec<RegistryFriendlyByteBuf, NodeState> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, NodeState::signal,
                ByteBufCodecs.VAR_INT, NodeState::configValue,
                ByteBufCodecs.VAR_INT, NodeState::auxA,
                ByteBufCodecs.VAR_INT, NodeState::auxB,
                NodeState::new);
    }

    public record NodeData(int id, GridPos pos, int kind, Frequencies frequencies, NodeState state, String label) {
        public static final StreamCodec<RegistryFriendlyByteBuf, NodeData> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, NodeData::id,
                GridPos.CODEC, NodeData::pos,
                ByteBufCodecs.VAR_INT, NodeData::kind,
                Frequencies.CODEC, NodeData::frequencies,
                NodeState.CODEC, NodeData::state,
                ByteBufCodecs.stringUtf8(32), NodeData::label,
                NodeData::new);

        public static NodeData of(CircuitNode node) {
            return new NodeData(node.getId(), new GridPos(node.getGridX(), node.getGridY()), node.getKind().ordinal(),
                    new Frequencies(node.getFrequencyFirst(), node.getFrequencyLast()),
                    new NodeState(node.getSignal(), node.getConfigValue(), node.getAuxA(), node.getAuxB()), node.getLabel());
        }

        public int gridX() {
            return pos.gridX();
        }

        public int gridY() {
            return pos.gridY();
        }

        public CircuitNodeKind kindEnum() {
            return CircuitNodeKind.byId(kind);
        }

        public ItemStack freqFirst() {
            return frequencies.first();
        }

        public ItemStack freqLast() {
            return frequencies.last();
        }

        public int signal() {
            return state.signal();
        }

        public int configValue() {
            return state.configValue();
        }

            public int auxA() { return state.auxA(); }
            public int auxB() { return state.auxB(); }
    }

    public record WireData(int fromNodeId, int toNodeId, int fromPort) {
        public static final StreamCodec<RegistryFriendlyByteBuf, WireData> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, WireData::fromNodeId,
                ByteBufCodecs.VAR_INT, WireData::toNodeId,
                ByteBufCodecs.VAR_INT, WireData::fromPort,
                WireData::new);

        public static WireData of(CircuitWire wire) {
            return new WireData(wire.getFromNodeId(), wire.getToNodeId(), wire.getFromPort());
        }
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, CircuitSyncPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, CircuitSyncPayload::boardPos,
            NodeData.CODEC.apply(ByteBufCodecs.list()), CircuitSyncPayload::nodes,
            WireData.CODEC.apply(ByteBufCodecs.list()), CircuitSyncPayload::wires,
            ByteBufCodecs.VAR_INT, CircuitSyncPayload::nodeCapacity,
            ByteBufCodecs.VAR_INT, CircuitSyncPayload::sensorUnlockMask,
            CircuitSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static CircuitSyncPayload of(CircuitBoardBlockEntity board) {
        List<NodeData> nodes = new ArrayList<>();
        for (CircuitNode node : board.getNodes().values()) {
            nodes.add(NodeData.of(node));
        }
        List<WireData> wires = new ArrayList<>();
        for (CircuitWire wire : board.getWires()) {
            wires.add(WireData.of(wire));
        }
        return new CircuitSyncPayload(board.getBlockPos(), nodes, wires, board.getNodeCapacity(),
                board.simulatedUnlockMask());
    }
}
