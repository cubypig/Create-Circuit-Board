package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.circuit.CircuitSoundStorage;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: one uploaded ogg clip, keyed by the id stored on sound nodes. */
public record CircuitSoundDataPayload(int soundId, byte[] data) implements CustomPacketPayload {
    public static final Type<CircuitSoundDataPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_sound_data"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CircuitSoundDataPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CircuitSoundDataPayload::soundId,
            ByteBufCodecs.byteArray(CircuitSoundStorage.MAX_BYTES), CircuitSoundDataPayload::data,
            CircuitSoundDataPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
