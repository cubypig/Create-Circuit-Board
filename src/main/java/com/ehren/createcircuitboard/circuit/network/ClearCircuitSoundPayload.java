package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: drop a sound node's imported clip and return it to the built-in waveform. */
public record ClearCircuitSoundPayload(BlockPos boardPos, int nodeId) implements CustomPacketPayload {
    public static final Type<ClearCircuitSoundPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_clear_sound"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ClearCircuitSoundPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ClearCircuitSoundPayload::boardPos,
            ByteBufCodecs.VAR_INT, ClearCircuitSoundPayload::nodeId,
            ClearCircuitSoundPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
