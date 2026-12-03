package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: start or stop the voice for one sound node. */
public record PlayCircuitSoundPayload(BlockPos boardPos, int nodeId, double x, double y, double z,
                                      int wave, int note, int strength, int soundId, boolean stop)
        implements CustomPacketPayload {
    public static final Type<PlayCircuitSoundPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, "circuit_play_sound"));

    public record At(double x, double y, double z) {
        public static final StreamCodec<RegistryFriendlyByteBuf, At> CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, At::x,
                ByteBufCodecs.DOUBLE, At::y,
                ByteBufCodecs.DOUBLE, At::z,
                At::new);
    }

    public record Tone(int wave, int note, int strength, int soundId, boolean stop) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Tone> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Tone::wave,
                ByteBufCodecs.VAR_INT, Tone::note,
                ByteBufCodecs.VAR_INT, Tone::strength,
                ByteBufCodecs.VAR_INT, Tone::soundId,
                ByteBufCodecs.BOOL, Tone::stop,
                Tone::new);
    }

    public record Body(At at, Tone tone) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Body> CODEC = StreamCodec.composite(
                At.CODEC, Body::at,
                Tone.CODEC, Body::tone,
                Body::new);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, PlayCircuitSoundPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, PlayCircuitSoundPayload::boardPos,
            ByteBufCodecs.VAR_INT, PlayCircuitSoundPayload::nodeId,
            Body.CODEC, payload -> new Body(new At(payload.x, payload.y, payload.z),
                    new Tone(payload.wave, payload.note, payload.strength, payload.soundId, payload.stop)),
            (boardPos, nodeId, body) -> new PlayCircuitSoundPayload(boardPos, nodeId,
                    body.at.x, body.at.y, body.at.z, body.tone.wave, body.tone.note,
                    body.tone.strength, body.tone.soundId, body.tone.stop));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
