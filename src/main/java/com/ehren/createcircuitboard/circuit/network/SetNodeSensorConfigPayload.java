package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record SetNodeSensorConfigPayload(BlockPos boardPos, int nodeId, int slot, int value)
        implements CustomPacketPayload {
    public static final Type<SetNodeSensorConfigPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_set_sensor_config"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SetNodeSensorConfigPayload> CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, SetNodeSensorConfigPayload::boardPos,
                    ByteBufCodecs.VAR_INT, SetNodeSensorConfigPayload::nodeId,
                    ByteBufCodecs.VAR_INT, SetNodeSensorConfigPayload::slot,
                    ByteBufCodecs.VAR_INT, SetNodeSensorConfigPayload::value,
                    SetNodeSensorConfigPayload::new);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
