package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record UndoCircuitPayload(BlockPos boardPos) implements CustomPacketPayload {
    public static final Type<UndoCircuitPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_undo"));
    public static final StreamCodec<RegistryFriendlyByteBuf, UndoCircuitPayload> CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, UndoCircuitPayload::boardPos, UndoCircuitPayload::new);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
