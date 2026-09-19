package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.circuit.CircuitBlueprint;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client -> server: replace a board's entire circuit with a blueprint loaded from the player's
 * local {@code circuits} folder. Saved circuit files live on the client, so the client is the only
 * side that can read them; the server still re-validates the contents before applying anything.
 */
public record LoadCircuitPayload(BlockPos boardPos, CircuitBlueprint blueprint) implements CustomPacketPayload {
    public static final Type<LoadCircuitPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "load_circuit"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LoadCircuitPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, LoadCircuitPayload::boardPos,
            CircuitBlueprint.STREAM_CODEC, LoadCircuitPayload::blueprint,
            LoadCircuitPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
