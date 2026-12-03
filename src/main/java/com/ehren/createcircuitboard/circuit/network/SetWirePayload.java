package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: trace (add=true) or remove (add=false) a wire between two nodes. */
public record SetWirePayload(BlockPos boardPos, int fromNodeId, int toNodeId, int fromPort, boolean add) implements CustomPacketPayload {
    public static final Type<SetWirePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_set_wire"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetWirePayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SetWirePayload::boardPos,
            ByteBufCodecs.VAR_INT, SetWirePayload::fromNodeId,
            ByteBufCodecs.VAR_INT, SetWirePayload::toNodeId,
            ByteBufCodecs.VAR_INT, SetWirePayload::fromPort,
            ByteBufCodecs.BOOL, SetWirePayload::add,
            SetWirePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
