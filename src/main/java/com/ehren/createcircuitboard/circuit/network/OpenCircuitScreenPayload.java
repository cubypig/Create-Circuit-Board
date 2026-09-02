package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: tells the client to open the circuit board screen for the given block position. */
public record OpenCircuitScreenPayload(BlockPos boardPos) implements CustomPacketPayload {
    public static final Type<OpenCircuitScreenPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_open_screen"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenCircuitScreenPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenCircuitScreenPayload::boardPos,
            OpenCircuitScreenPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
