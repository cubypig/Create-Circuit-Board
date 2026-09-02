package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: change a node's kind (send/receive/logic gate). */
public record SetNodeKindPayload(BlockPos boardPos, int nodeId, int kind) implements CustomPacketPayload {
    public static final Type<SetNodeKindPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_set_node_kind"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetNodeKindPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SetNodeKindPayload::boardPos,
            ByteBufCodecs.VAR_INT, SetNodeKindPayload::nodeId,
            ByteBufCodecs.VAR_INT, SetNodeKindPayload::kind,
            SetNodeKindPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
