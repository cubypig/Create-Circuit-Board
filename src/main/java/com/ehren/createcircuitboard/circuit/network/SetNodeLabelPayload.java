package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: set a node's cosmetic label (e.g. "Left Aileron"), shown above it on the grid. */
public record SetNodeLabelPayload(BlockPos boardPos, int nodeId, String label) implements CustomPacketPayload {
    public static final Type<SetNodeLabelPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_set_node_label"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetNodeLabelPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SetNodeLabelPayload::boardPos,
            ByteBufCodecs.VAR_INT, SetNodeLabelPayload::nodeId,
            ByteBufCodecs.stringUtf8(32), SetNodeLabelPayload::label,
            SetNodeLabelPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
