package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: ask for an ogg clip this client has not cached yet. */
public record RequestCircuitSoundPayload(int soundId) implements CustomPacketPayload {
    public static final Type<RequestCircuitSoundPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_request_sound"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RequestCircuitSoundPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RequestCircuitSoundPayload::soundId,
            RequestCircuitSoundPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
