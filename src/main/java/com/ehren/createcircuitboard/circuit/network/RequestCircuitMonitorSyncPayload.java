package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: refreshes the read-only circuit monitor. */
public record RequestCircuitMonitorSyncPayload(BlockPos boardPos) implements CustomPacketPayload {
    public static final Type<RequestCircuitMonitorSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "request_circuit_monitor_sync"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RequestCircuitMonitorSyncPayload> CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, RequestCircuitMonitorSyncPayload::boardPos,
                    RequestCircuitMonitorSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
