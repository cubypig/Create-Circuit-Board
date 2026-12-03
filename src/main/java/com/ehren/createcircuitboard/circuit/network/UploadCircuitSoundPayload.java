package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.circuit.CircuitSoundStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: store an ogg clip and attach it to a sound node. */
public record UploadCircuitSoundPayload(BlockPos boardPos, int nodeId, byte[] data) implements CustomPacketPayload {
    public static final Type<UploadCircuitSoundPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_upload_sound"));
    public static final StreamCodec<RegistryFriendlyByteBuf, UploadCircuitSoundPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, UploadCircuitSoundPayload::boardPos,
            ByteBufCodecs.VAR_INT, UploadCircuitSoundPayload::nodeId,
            ByteBufCodecs.byteArray(CircuitSoundStorage.MAX_BYTES), UploadCircuitSoundPayload::data,
            UploadCircuitSoundPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
