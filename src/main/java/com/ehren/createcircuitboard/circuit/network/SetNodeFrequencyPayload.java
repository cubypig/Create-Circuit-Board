package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Client -> server: set a node's frequency slot (first or second) to the given item (empty to clear). */
public record SetNodeFrequencyPayload(BlockPos boardPos, int nodeId, boolean firstSlot, ItemStack stack) implements CustomPacketPayload {
    public static final Type<SetNodeFrequencyPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_set_node_frequency"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetNodeFrequencyPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SetNodeFrequencyPayload::boardPos,
            ByteBufCodecs.VAR_INT, SetNodeFrequencyPayload::nodeId,
            ByteBufCodecs.BOOL, SetNodeFrequencyPayload::firstSlot,
            ItemStack.OPTIONAL_STREAM_CODEC, SetNodeFrequencyPayload::stack,
            SetNodeFrequencyPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
