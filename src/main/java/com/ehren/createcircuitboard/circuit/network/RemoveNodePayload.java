package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: remove a redstone link node from the circuit board grid. */
public record RemoveNodePayload(BlockPos boardPos, int nodeId) implements CustomPacketPayload {
    public static final Type<RemoveNodePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_remove_node"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RemoveNodePayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RemoveNodePayload::boardPos,
            ByteBufCodecs.VAR_INT, RemoveNodePayload::nodeId,
            RemoveNodePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
