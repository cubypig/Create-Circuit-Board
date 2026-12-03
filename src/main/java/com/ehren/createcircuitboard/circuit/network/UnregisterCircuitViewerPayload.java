package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: stop pushing live circuit updates to this player. */
public record UnregisterCircuitViewerPayload() implements CustomPacketPayload {
    public static final Type<UnregisterCircuitViewerPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "unregister_circuit_viewer"));
    public static final StreamCodec<RegistryFriendlyByteBuf, UnregisterCircuitViewerPayload> CODEC =
            StreamCodec.unit(new UnregisterCircuitViewerPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
