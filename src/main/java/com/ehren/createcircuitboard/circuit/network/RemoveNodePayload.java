package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Client -> server: remove one or more nodes from the circuit board grid as a single edit. */
public record RemoveNodePayload(BlockPos boardPos, List<Integer> nodeIds) implements CustomPacketPayload {
    public static final Type<RemoveNodePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_remove_node"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RemoveNodePayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RemoveNodePayload::boardPos,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), RemoveNodePayload::nodeIds,
            RemoveNodePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
