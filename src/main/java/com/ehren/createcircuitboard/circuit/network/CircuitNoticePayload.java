package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: a short status line for the open circuit board screen. */
public record CircuitNoticePayload(String translationKey) implements CustomPacketPayload {
    public static final Type<CircuitNoticePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_notice"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CircuitNoticePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, CircuitNoticePayload::translationKey,
            CircuitNoticePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
