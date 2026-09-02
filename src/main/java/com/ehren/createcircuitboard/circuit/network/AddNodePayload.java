package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: place a new node (redstone link or logic gate) on the circuit board grid. */
public record AddNodePayload(BlockPos boardPos, int gridX, int gridY, int kind) implements CustomPacketPayload {
    public static final Type<AddNodePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_add_node"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AddNodePayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, AddNodePayload::boardPos,
            net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AddNodePayload::gridX,
            net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AddNodePayload::gridY,
            net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AddNodePayload::kind,
            AddNodePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
