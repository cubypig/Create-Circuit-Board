package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Client -> server: move one or more nodes as a single edit. */
public record MoveNodePayload(BlockPos boardPos, List<Move> moves) implements CustomPacketPayload {
    public static final Type<MoveNodePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_move_node"));

    public record Move(int nodeId, int gridX, int gridY) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Move> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Move::nodeId,
                ByteBufCodecs.VAR_INT, Move::gridX,
                ByteBufCodecs.VAR_INT, Move::gridY,
                Move::new);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, MoveNodePayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, MoveNodePayload::boardPos,
            Move.CODEC.apply(ByteBufCodecs.list()), MoveNodePayload::moves,
            MoveNodePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
