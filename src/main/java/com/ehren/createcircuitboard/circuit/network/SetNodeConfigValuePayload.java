package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: change a CONSTANT_GATE's emitted strength or a DELAY_GATE's delay (in ticks). */
public record SetNodeConfigValuePayload(BlockPos boardPos, int nodeId, int value) implements CustomPacketPayload {
    public static final Type<SetNodeConfigValuePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_set_node_config_value"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetNodeConfigValuePayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SetNodeConfigValuePayload::boardPos,
            ByteBufCodecs.VAR_INT, SetNodeConfigValuePayload::nodeId,
            ByteBufCodecs.VAR_INT, SetNodeConfigValuePayload::value,
            SetNodeConfigValuePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
