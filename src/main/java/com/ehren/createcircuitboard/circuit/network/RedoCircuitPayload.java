package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record RedoCircuitPayload(BlockPos boardPos) implements CustomPacketPayload {
    public static final Type<RedoCircuitPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_redo"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RedoCircuitPayload> CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, RedoCircuitPayload::boardPos, RedoCircuitPayload::new);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
