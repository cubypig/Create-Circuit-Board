package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: opens the read-only circuit monitor. */
public record OpenCircuitMonitorPayload(BlockPos boardPos) implements CustomPacketPayload {
    public static final Type<OpenCircuitMonitorPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "open_circuit_monitor"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenCircuitMonitorPayload> CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, OpenCircuitMonitorPayload::boardPos,
                    OpenCircuitMonitorPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
