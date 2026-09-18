package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: move an existing node to another grid position. */
public record MoveNodePayload(BlockPos boardPos, int nodeId, int gridX, int gridY) implements CustomPacketPayload {
    public static final Type<MoveNodePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_move_node"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MoveNodePayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, MoveNodePayload::boardPos,
            ByteBufCodecs.VAR_INT, MoveNodePayload::nodeId,
            ByteBufCodecs.VAR_INT, MoveNodePayload::gridX,
            ByteBufCodecs.VAR_INT, MoveNodePayload::gridY,
            MoveNodePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
