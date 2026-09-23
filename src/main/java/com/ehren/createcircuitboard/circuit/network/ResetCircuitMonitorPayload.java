package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: clears the linked monitor item held by the player. */
public record ResetCircuitMonitorPayload() implements CustomPacketPayload {
    public static final Type<ResetCircuitMonitorPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "reset_circuit_monitor"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ResetCircuitMonitorPayload> CODEC =
            StreamCodec.unit(new ResetCircuitMonitorPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
