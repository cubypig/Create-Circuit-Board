package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import com.ehren.createcircuitboard.circuit.CircuitSoundStorage;
import com.ehren.createcircuitboard.circuit.network.PlayCircuitSoundPayload;
import com.ehren.createcircuitboard.circuit.network.RequestCircuitSoundPayload;
import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.Library;
import com.mojang.blaze3d.audio.SoundBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFormat;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Plays built-in 8-bit tones and uploaded ogg clips through Minecraft's sound engine. */
public final class CircuitSoundPlayer {
    private static final Logger LOGGER = LoggerFactory.getLogger("createcircuitboard/CircuitSoundPlayer");
    /** Higher rate = more samples per cycle on high notes (22050 Hz buzzes above ~F#6 when pitch is raised). */
    private static final int WAVE_SAMPLE_RATE = 44100;
    /** C5 — matches {@link CircuitNodeKind#SOUND_NOTE_CENTER} at unity pitch. */
    private static final double BASE_FREQUENCY = 523.251;
    /** Built-in waves are harsher than uploaded clips; keep them quieter at the same strength. */
    private static final float BUILTIN_WAVE_VOLUME = 0.62f;
    private static final int WAVE_TYPE_COUNT = 4;
    /**
     * Semitone span per wavetable. Full octaves need ~1.89× OpenAL pitch (buzzes); six semitones
     * keeps pitch near 1.33× while adjacent notes like F#5/G5 stay on the same table.
     */
    private static final int WAVE_BANK_SEMITONES = 6;
    private static final int WAVE_BANK_COUNT = CircuitNodeKind.SOUND_NOTE_MAX / WAVE_BANK_SEMITONES + 1;
    private static final SoundBuffer[][] WAVES = new SoundBuffer[WAVE_TYPE_COUNT][WAVE_BANK_COUNT];
    /** Bump when wave synthesis changes so cached buffers rebuild after a game restart. */
    private static final int WAVE_CACHE_VERSION = 11;
    private static int cachedWaveVersion = -1;
    /** Filtered C5 cycle per wave; other banks resample this so timbre matches across banks. */
    private static final double[][] CANONICAL_CYCLES = new double[WAVE_TYPE_COUNT][];
    private static final Map<Integer, byte[]> CLIP_BYTES = new HashMap<>();
    private static final Map<Integer, SoundBuffer> CLIP_BUFFERS = new HashMap<>();
    private static final Map<Long, ChannelAccess.ChannelHandle> VOICES = new ConcurrentHashMap<>();
    private static final Map<Long, Float> LIVE_VOLUME = new ConcurrentHashMap<>();
    private static final Set<Long> STARTING = ConcurrentHashMap.newKeySet();
    private static final Set<Long> CANCELLED = ConcurrentHashMap.newKeySet();
    private static final Map<Integer, Set<PlayCircuitSoundPayload>> WAITING = new HashMap<>();
    private static final Map<Long, ReleaseFade> RELEASE_FADE = new ConcurrentHashMap<>();
    private static final Map<Long, BankCrossfade> BANK_CROSSFADE = new ConcurrentHashMap<>();
    private static final Map<Long, Integer> VOICE_BANK = new ConcurrentHashMap<>();
    private static final Map<Long, Integer> VOICE_WAVE = new ConcurrentHashMap<>();
    private static final Map<Long, PlayCircuitSoundPayload> PENDING_LIVE = new ConcurrentHashMap<>();
    private static final long RELEASE_RAMP_MS = 26;
    private static final long RELEASE_SILENCE_MS = 6;
    /** Equal-power blend between octave wavetable banks so bank switches are inaudible. */
    private static final long BANK_CROSSFADE_MS = 64;
    private static ChannelAccess channels;
    private static boolean lookupFailed;

    private record ReleaseFade(long startMillis, float startVolume) {
    }

    private record BankCrossfade(long startMillis, ChannelAccess.ChannelHandle outgoing, float targetVolume) {
    }

    private CircuitSoundPlayer() {
    }

    public static void play(PlayCircuitSoundPayload payload) {
        long key = voiceKey(payload.boardPos(), payload.nodeId());
        if (payload.stop()) {
            float volumeAtStop = currentVolume(key);
            LIVE_VOLUME.remove(key);
            stop(payload.boardPos(), payload.nodeId(), volumeAtStop);
            forgetWaiting(payload.boardPos(), payload.nodeId());
            return;
        }
        float volume = volumeFor(payload);
        LIVE_VOLUME.put(key, volume);
        ChannelAccess.ChannelHandle existing = VOICES.get(key);
        if (existing != null) {
            RELEASE_FADE.remove(key);
            if (payload.soundId() == 0) {
                applyBuiltInLiveUpdate(key, payload, existing, volume);
            } else {
                float pitch = CircuitNodeKind.soundPitch(payload.note());
                Vec3 at = new Vec3(payload.x(), payload.y(), payload.z());
                existing.execute(channel -> {
                    channel.setVolume(volume);
                    channel.setPitch(pitch);
                    channel.setSelfPosition(at);
                });
            }
            return;
        }
        if (payload.soundId() != 0 && !CLIP_BYTES.containsKey(payload.soundId())) {
            queueClip(payload);
            return;
        }
        if (STARTING.contains(key)) {
            PENDING_LIVE.put(key, payload);
            return;
        }
        start(payload);
    }

    public static void remember(int soundId, byte[] data) {
        if (soundId == 0 || !CircuitSoundStorage.isOgg(data)) {
            return;
        }
        CLIP_BYTES.put(soundId, data);
        CLIP_BUFFERS.remove(soundId);
        Set<PlayCircuitSoundPayload> waiting = WAITING.remove(soundId);
        if (waiting != null) {
            for (PlayCircuitSoundPayload payload : waiting) {
                start(payload);
            }
        }
    }

    public static void stopAll() {
        for (ChannelAccess.ChannelHandle handle : VOICES.values()) {
            handle.execute(Channel::stop);
        }
        VOICES.clear();
        LIVE_VOLUME.clear();
        STARTING.clear();
        CANCELLED.clear();
        WAITING.clear();
        RELEASE_FADE.clear();
        for (BankCrossfade crossfade : BANK_CROSSFADE.values()) {
            crossfade.outgoing().execute(Channel::stop);
        }
        BANK_CROSSFADE.clear();
        VOICE_BANK.clear();
        VOICE_WAVE.clear();
        PENDING_LIVE.clear();
    }

    /** Ramps volume down on stop so cutting mid-wave does not click. */
    public static void tick() {
        long now = Util.getMillis();
        if (!BANK_CROSSFADE.isEmpty()) {
            BANK_CROSSFADE.entrySet().removeIf(entry -> {
                long key = entry.getKey();
                BankCrossfade crossfade = entry.getValue();
                ChannelAccess.ChannelHandle incoming = VOICES.get(key);
                if (incoming == null) {
                    crossfade.outgoing().execute(Channel::stop);
                    return true;
                }
                float progress = Math.min(1f, (now - crossfade.startMillis()) / (float) BANK_CROSSFADE_MS);
                float t = smoothstep(progress);
                float target = crossfade.targetVolume();
                float inGain = (float) Math.sqrt(t);
                float outGain = (float) Math.sqrt(1f - t);
                incoming.execute(channel -> channel.setVolume(target * inGain));
                crossfade.outgoing().execute(channel -> channel.setVolume(target * outGain));
                if (progress >= 1f) {
                    crossfade.outgoing().execute(Channel::stop);
                    incoming.execute(channel -> channel.setVolume(target));
                    return true;
                }
                return false;
            });
        }
        if (RELEASE_FADE.isEmpty()) {
            return;
        }
        RELEASE_FADE.entrySet().removeIf(entry -> {
            long key = entry.getKey();
            ChannelAccess.ChannelHandle handle = VOICES.get(key);
            if (handle == null) {
                return true;
            }
            ReleaseFade fade = entry.getValue();
            float volume = releaseFadeVolume(fade, now);
            handle.execute(channel -> channel.setVolume(volume));
            if (releaseFadeFinished(fade, now)) {
                silenceAndFinishStop(key, handle);
                return true;
            }
            return false;
        });
    }

    private static float releaseFadeVolume(ReleaseFade fade, long now) {
        long elapsed = now - fade.startMillis();
        if (elapsed < RELEASE_RAMP_MS) {
            float progress = elapsed / (float) RELEASE_RAMP_MS;
            return fade.startVolume() * (1f - smoothstep(progress));
        }
        return 0f;
    }

    private static boolean releaseFadeFinished(ReleaseFade fade, long now) {
        return now - fade.startMillis() >= RELEASE_RAMP_MS + RELEASE_SILENCE_MS;
    }

    private static float smoothstep(float progress) {
        return progress * progress * (3f - 2f * progress);
    }

    private static void applyBuiltInLiveUpdate(long key, PlayCircuitSoundPayload payload,
            ChannelAccess.ChannelHandle incoming, float volume) {
        int wave = Math.floorMod(payload.wave(), WAVE_TYPE_COUNT);
        int bank = waveBankForWave(payload.note(), wave);
        float pitch = playbackPitch(payload.note(), bank, wave);
        Vec3 at = new Vec3(payload.x(), payload.y(), payload.z());
        Integer currentBank = VOICE_BANK.get(key);
        Integer currentWave = VOICE_WAVE.get(key);
        if (currentBank != null && currentWave != null && currentBank == bank && currentWave == wave) {
            incoming.execute(channel -> {
                channel.setVolume(volume);
                channel.setPitch(pitch);
                channel.setSelfPosition(at);
            });
            return;
        }
        BankCrossfade inFlight = BANK_CROSSFADE.remove(key);
        if (inFlight != null) {
            inFlight.outgoing().execute(Channel::stop);
        }
        crossfadeBuiltInBank(key, payload, bank, wave, pitch, volume, incoming);
    }

    private static void crossfadeBuiltInBank(long key, PlayCircuitSoundPayload payload, int bank, int wave,
            float pitch, float volume, ChannelAccess.ChannelHandle outgoing) {
        ChannelAccess access = channels();
        if (access == null) {
            return;
        }
        SoundBuffer buffer = wave(wave, bank);
        if (buffer == null) {
            return;
        }
        Vec3 at = new Vec3(payload.x(), payload.y(), payload.z());
        if (!STARTING.add(key)) {
            PENDING_LIVE.put(key, payload);
            return;
        }
        access.createHandle(Library.Pool.STATIC).thenAccept(incoming -> {
            STARTING.remove(key);
            if (incoming == null) {
                PlayCircuitSoundPayload pending = PENDING_LIVE.remove(key);
                if (pending != null) {
                    play(pending);
                }
                return;
            }
            if (CANCELLED.remove(key)) {
                incoming.execute(Channel::stop);
                PlayCircuitSoundPayload pending = PENDING_LIVE.remove(key);
                if (pending != null) {
                    play(pending);
                }
                return;
            }
            incoming.execute(channel -> {
                channel.attachStaticBuffer(buffer);
                channel.setPitch(pitch);
                channel.setSelfPosition(at);
                channel.linearAttenuation(24f);
                channel.setLooping(true);
                channel.setVolume(0f);
                channel.play();
            });
            VOICES.put(key, incoming);
            VOICE_BANK.put(key, bank);
            VOICE_WAVE.put(key, wave);
            BANK_CROSSFADE.put(key, new BankCrossfade(Util.getMillis(), outgoing, volume));
            PlayCircuitSoundPayload pending = PENDING_LIVE.remove(key);
            if (pending != null && !CANCELLED.contains(key)) {
                play(pending);
            }
        });
    }

    private static void abortBankCrossfade(long key) {
        BankCrossfade crossfade = BANK_CROSSFADE.remove(key);
        if (crossfade != null) {
            crossfade.outgoing().execute(channel -> {
                channel.setVolume(0f);
                channel.stop();
            });
        }
    }

    private static float currentVolume(long key) {
        ReleaseFade release = RELEASE_FADE.get(key);
        if (release != null) {
            return releaseFadeVolume(release, Util.getMillis());
        }
        return LIVE_VOLUME.getOrDefault(key, 0f);
    }

    private static void start(PlayCircuitSoundPayload payload) {
        ChannelAccess access = channels();
        if (access == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options == null) {
            return;
        }
        boolean loop = payload.soundId() == 0;
        int builtInWave = Math.floorMod(payload.wave(), WAVE_TYPE_COUNT);
        int waveBank = loop ? waveBankForWave(payload.note(), builtInWave) : 0;
        SoundBuffer buffer = payload.soundId() == 0 ? wave(builtInWave, waveBank) : clip(payload.soundId());
        if (buffer == null) {
            return;
        }
        long key = voiceKey(payload.boardPos(), payload.nodeId());
        if (!STARTING.add(key)) {
            return;
        }
        CANCELLED.remove(key);
        float pitch = loop ? playbackPitch(payload.note(), waveBank, builtInWave) : CircuitNodeKind.soundPitch(payload.note());
        Vec3 at = new Vec3(payload.x(), payload.y(), payload.z());
        access.createHandle(Library.Pool.STATIC).thenAccept(handle -> {
            if (handle == null) {
                STARTING.remove(key);
                return;
            }
            if (CANCELLED.remove(key)) {
                STARTING.remove(key);
                handle.execute(Channel::stop);
                return;
            }
            handle.execute(channel -> {
                channel.attachStaticBuffer(buffer);
                channel.setPitch(pitch);
                float target = LIVE_VOLUME.getOrDefault(key, 0f);
                channel.setSelfPosition(at);
                channel.linearAttenuation(24f);
                channel.setLooping(loop);
                channel.setVolume(target);
                channel.play();
            });
            ChannelAccess.ChannelHandle replaced = VOICES.put(key, handle);
            STARTING.remove(key);
            if (payload.soundId() == 0) {
                VOICE_BANK.put(key, waveBank);
                VOICE_WAVE.put(key, builtInWave);
            } else {
                VOICE_BANK.remove(key);
                VOICE_WAVE.remove(key);
            }
            if (replaced != null) {
                abortBankCrossfade(key);
                replaced.execute(Channel::stop);
            }
            if (CANCELLED.remove(key)) {
                abortBankCrossfade(key);
                VOICE_BANK.remove(key);
                VOICE_WAVE.remove(key);
                ChannelAccess.ChannelHandle current = VOICES.remove(key);
                if (current != null) {
                    current.execute(Channel::stop);
                }
            } else {
                PlayCircuitSoundPayload pending = PENDING_LIVE.remove(key);
                if (pending != null) {
                    play(pending);
                }
            }
        });
    }

    private static float volumeFor(PlayCircuitSoundPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        float master = 1f;
        float blocks = 1f;
        if (minecraft != null && minecraft.options != null) {
            master = minecraft.options.getSoundSourceVolume(SoundSource.MASTER);
            blocks = minecraft.options.getSoundSourceVolume(SoundSource.BLOCKS);
        }
        float strength = Math.max(0.15f, Math.min(1f, payload.strength() / 15f));
        float level = master * blocks * strength;
        return payload.soundId() == 0 ? level * BUILTIN_WAVE_VOLUME : level;
    }

    /** Keeps only the latest play request while the ogg is still downloading. */
    private static void queueClip(PlayCircuitSoundPayload payload) {
        Set<PlayCircuitSoundPayload> waiting = WAITING.computeIfAbsent(payload.soundId(), ignored -> new HashSet<>());
        boolean alreadyWaiting = waiting.removeIf(existing ->
                existing.boardPos().equals(payload.boardPos()) && existing.nodeId() == payload.nodeId());
        waiting.add(payload);
        if (!alreadyWaiting) {
            PacketDistributor.sendToServer(new RequestCircuitSoundPayload(payload.soundId()));
        }
    }

    private static void stop(BlockPos boardPos, int nodeId, float volumeAtStop) {
        long key = voiceKey(boardPos, nodeId);
        STARTING.remove(key);
        PENDING_LIVE.remove(key);
        abortBankCrossfade(key);
        VOICE_BANK.remove(key);
        VOICE_WAVE.remove(key);
        CANCELLED.add(key);
        ChannelAccess.ChannelHandle handle = VOICES.get(key);
        if (handle == null) {
            CANCELLED.remove(key);
            RELEASE_FADE.remove(key);
            return;
        }
        CANCELLED.remove(key);
        float fadeFrom = RELEASE_FADE.containsKey(key) ? currentVolume(key) : volumeAtStop;
        RELEASE_FADE.remove(key);
        if (fadeFrom <= 0.00005f) {
            silenceAndFinishStop(key, handle);
            return;
        }
        long startMillis = Util.getMillis();
        RELEASE_FADE.put(key, new ReleaseFade(startMillis, fadeFrom));
        float initial = releaseFadeVolume(new ReleaseFade(startMillis, fadeFrom), startMillis);
        handle.execute(channel -> channel.setVolume(initial));
    }

    private static void silenceAndFinishStop(long key, ChannelAccess.ChannelHandle handle) {
        handle.execute(channel -> channel.setVolume(0f));
        finishStop(key, handle);
    }

    private static void finishStop(long key, ChannelAccess.ChannelHandle handle) {
        RELEASE_FADE.remove(key);
        abortBankCrossfade(key);
        VOICE_BANK.remove(key);
        VOICE_WAVE.remove(key);
        PENDING_LIVE.remove(key);
        VOICES.remove(key);
        handle.execute(channel -> {
            channel.setVolume(0f);
            channel.stop();
        });
    }

    private static void forgetWaiting(BlockPos boardPos, int nodeId) {
        Iterator<Set<PlayCircuitSoundPayload>> sets = WAITING.values().iterator();
        while (sets.hasNext()) {
            Set<PlayCircuitSoundPayload> waiting = sets.next();
            waiting.removeIf(payload -> payload.boardPos().equals(boardPos) && payload.nodeId() == nodeId);
            if (waiting.isEmpty()) {
                sets.remove();
            }
        }
    }

    private static long voiceKey(BlockPos pos, int nodeId) {
        return pos.asLong() ^ ((long) nodeId << 32);
    }

    private static int waveBankForWave(int note, int wave) {
        if (wave == 3) {
            return 0;
        }
        return waveBankForNote(note);
    }

    /** Noise uses one long clip and the full note pitch. Tonal waves stay on short octave banks. */
    private static float playbackPitch(int note, int waveBank, int wave) {
        if (wave == 3) {
            return CircuitNodeKind.soundPitch(note);
        }
        return channelPitchForNote(note, waveBank);
    }

    private static SoundBuffer wave(int index, int waveBank) {
        int wave = Math.floorMod(index, WAVE_TYPE_COUNT);
        int bank = wave == 3 ? 0 : Math.max(0, Math.min(WAVE_BANK_COUNT - 1, waveBank));
        if (cachedWaveVersion != WAVE_CACHE_VERSION) {
            for (int w = 0; w < WAVE_TYPE_COUNT; w++) {
                java.util.Arrays.fill(WAVES[w], null);
                CANONICAL_CYCLES[w] = null;
            }
            cachedWaveVersion = WAVE_CACHE_VERSION;
        }
        if (WAVES[wave][bank] == null) {
            WAVES[wave][bank] = new SoundBuffer(renderWave(wave, bank),
                    new AudioFormat(WAVE_SAMPLE_RATE, 16, 1, true, false));
        }
        return WAVES[wave][bank];
    }

    private static int waveBankForNote(int note) {
        int clamped = CircuitNodeKind.clampSoundNote(note);
        return Math.min(WAVE_BANK_COUNT - 1, clamped / WAVE_BANK_SEMITONES);
    }

    private static int rootNoteForBank(int waveBank) {
        return waveBank * WAVE_BANK_SEMITONES;
    }

    private static double tableHzForRootNote(int rootNote) {
        return BASE_FREQUENCY * Math.pow(2.0, (rootNote - CircuitNodeKind.SOUND_NOTE_CENTER) / 12.0);
    }

    private static float channelPitchForNote(int note, int waveBank) {
        int root = rootNoteForBank(waveBank);
        int clamped = CircuitNodeKind.clampSoundNote(note);
        return (float) Math.pow(2.0, (clamped - root) / 12.0);
    }

    private static double maxPitchRatioForBank(int waveBank) {
        int root = rootNoteForBank(waveBank);
        int top = Math.min(CircuitNodeKind.SOUND_NOTE_MAX, root + WAVE_BANK_SEMITONES - 1);
        if (top <= root) {
            return 1.0;
        }
        return Math.pow(2.0, (top - root) / 12.0);
    }

    private static SoundBuffer clip(int soundId) {
        SoundBuffer cached = CLIP_BUFFERS.get(soundId);
        if (cached != null) {
            return cached;
        }
        byte[] data = CLIP_BYTES.get(soundId);
        if (data == null) {
            return null;
        }
        try (JOrbisAudioStream stream = new JOrbisAudioStream(new ByteArrayInputStream(data))) {
            ByteBuffer pcm = stream.readAll();
            SoundBuffer buffer = new SoundBuffer(pcm, stream.getFormat());
            CLIP_BUFFERS.put(soundId, buffer);
            return buffer;
        } catch (IOException exception) {
            LOGGER.warn("Could not decode circuit sound {}", soundId, exception);
            return null;
        }
    }

    private static ByteBuffer renderWave(int wave, int waveBank) {
        double[] cycle;
        if (wave == 3) {
            cycle = chipNoiseLoop();
        } else {
            int rootNote = rootNoteForBank(waveBank);
            double frequency = tableHzForRootNote(rootNote);
            int period = Math.max(1, (int) Math.round(WAVE_SAMPLE_RATE / frequency));
            double[] canonical = canonicalFilteredCycle(wave);
            cycle = period == canonical.length ? canonical.clone() : resampleCycle(canonical, period);
        }
        ByteBuffer buffer = ByteBuffer.allocateDirect(cycle.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (double sample : cycle) {
            buffer.putShort((short) (sample * 12000));
        }
        buffer.flip();
        if (wave == 3) {
            return buffer;
        }
        return alignLoopToZeroCrossing(buffer);
    }

    private static double[] canonicalFilteredCycle(int wave) {
        double[] cached = CANONICAL_CYCLES[wave];
        if (cached != null) {
            return cached;
        }
        double frequency = BASE_FREQUENCY;
        int period = Math.max(1, (int) Math.round(WAVE_SAMPLE_RATE / frequency));
        double canonicalMaxHz = frequency * Math.pow(2.0, (WAVE_BANK_SEMITONES - 1) / 12.0);
        double[] loop = synthesizeFilteredLoop(wave, period, canonicalMaxHz);
        CANONICAL_CYCLES[wave] = loop;
        return loop;
    }

    private static double[] synthesizeFilteredLoop(int wave, int period, double maxPlaybackHz) {
        if (wave == 1) {
            double[] loop = new double[period];
            for (int i = 0; i < period; i++) {
                double theta = (i / (double) period) * (Math.PI * 2.0);
                loop[i] = Math.sin(theta) * 0.94;
            }
            return loop;
        }
        double[] loop = new double[period];
        for (int i = 0; i < period; i++) {
            loop[i] = rawWaveSample(wave, i, period, maxPlaybackHz);
        }
        return matchPeakAbs(loop, 0.94);
    }

    /**
     * Long 4-bit sample-and-hold noise, band-limited so OpenAL can still pitch it up to C7.
     * A one-cycle noise loop sounds like a tone, which is why the old noise matched the others.
     */
    private static double[] chipNoiseLoop() {
        int length = WAVE_SAMPLE_RATE / 2;
        double[] loop = new double[length];
        long state = 0xC0FFEE5EEDL;
        double hold = 0;
        int holdSamples = 8;
        for (int i = 0; i < length; i++) {
            if (i % holdSamples == 0) {
                state = state * 6364136223846793005L + 1L;
                int level = (int) ((state >>> 33) & 0xF);
                hold = level / 7.5 - 1.0;
            }
            loop[i] = hold;
        }
        loop = removeDc(loop);
        loop = lowpassCycle(loop, 4500);
        loop = seamBlend(loop, 64);
        return matchPeakAbs(loop, 0.72);
    }

    private static double[] seamBlend(double[] samples, int fade) {
        if (samples.length < fade * 2 || fade < 2) {
            return samples;
        }
        double[] out = samples.clone();
        for (int i = 0; i < fade; i++) {
            double t = i / (double) (fade - 1);
            int tail = samples.length - fade + i;
            out[i] = samples[i] * t + samples[tail] * (1.0 - t);
        }
        out[out.length - 1] = out[0];
        return out;
    }

    private static double peakAbs(double[] samples) {
        double peak = 0;
        for (double sample : samples) {
            peak = Math.max(peak, Math.abs(sample));
        }
        return peak;
    }

    private static double[] removeDc(double[] samples) {
        double mean = 0;
        for (double sample : samples) {
            mean += sample;
        }
        mean /= samples.length;
        double[] centered = new double[samples.length];
        for (int i = 0; i < samples.length; i++) {
            centered[i] = samples[i] - mean;
        }
        return centered;
    }

    private static double[] matchPeakAbs(double[] samples, double targetPeak) {
        double peak = peakAbs(samples);
        if (peak < 1e-9) {
            return samples;
        }
        double gain = targetPeak / peak;
        double[] scaled = new double[samples.length];
        for (int i = 0; i < samples.length; i++) {
            scaled[i] = samples[i] * gain;
        }
        return scaled;
    }

    private static double[] resampleCycle(double[] source, int targetLength) {
        if (targetLength <= 0 || source.length == 0 || targetLength == source.length) {
            return source;
        }
        double[] out = new double[targetLength];
        for (int i = 0; i < targetLength; i++) {
            double srcPos = i * source.length / (double) targetLength;
            int i0 = (int) Math.floor(srcPos) % source.length;
            if (i0 < 0) {
                i0 += source.length;
            }
            int i1 = (i0 + 1) % source.length;
            double frac = srcPos - Math.floor(srcPos);
            out[i] = source[i0] * (1.0 - frac) + source[i1] * frac;
        }
        return out;
    }

    private static double[] lowpassCycle(double[] samples, double cutoffHz) {
        if (samples.length <= 1 || cutoffHz <= 0) {
            return samples;
        }
        double alpha = onePoleAlpha(cutoffHz, WAVE_SAMPLE_RATE);
        double[] out = new double[samples.length];
        double state = samples[0];
        for (int i = 0; i < samples.length; i++) {
            state += alpha * (samples[i] - state);
            out[i] = state;
        }
        state = out[out.length - 1];
        for (int i = out.length - 1; i >= 0; i--) {
            state += alpha * (out[i] - state);
            out[i] = state;
        }
        return out;
    }

    /**
     * Rotates the loop so sample 0 sits on a zero crossing with a matching seam, so looping and
     * starting from silence stay click-free without a volume fade-in.
     */
    private static ByteBuffer alignLoopToZeroCrossing(ByteBuffer buffer) {
        int count = buffer.remaining() / 2;
        if (count <= 1) {
            buffer.rewind();
            return buffer;
        }
        short[] samples = new short[count];
        for (int i = 0; i < count; i++) {
            samples[i] = buffer.getShort();
        }
        int best = 0;
        double bestScore = Double.MAX_VALUE;
        for (int r = 0; r < count; r++) {
            short start = samples[r];
            short before = samples[(r + count - 1) % count];
            boolean crossing = (before <= 0 && start >= 0) || (before > 0 && start < 0);
            double score = Math.abs(start);
            if (!crossing) {
                score += 6000;
            }
            score += Math.abs(start - before) * 0.15;
            if (score < bestScore) {
                bestScore = score;
                best = r;
            }
        }
        short[] aligned = new short[count];
        for (int i = 0; i < count; i++) {
            aligned[i] = samples[(i + best) % count];
        }
        aligned[0] = 0;
        if (Math.abs(aligned[count - 1]) < 800) {
            aligned[count - 1] = 0;
        }
        ByteBuffer out = ByteBuffer.allocateDirect(count * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (short sample : aligned) {
            out.putShort(sample);
        }
        out.flip();
        return out;
    }

    /**
     * Band-limited square and triangle. Harmonics stop before Nyquist at the top of the wavetable bank.
     */
    private static double rawWaveSample(int wave, int phaseIndex, int period, double maxPlaybackHz) {
        double phase = phaseIndex / (double) period;
        double theta = phase * (Math.PI * 2.0);
        int maxOddHarmonic = maxOddHarmonicForTable(maxPlaybackHz, period);
        return switch (wave) {
            case 2 -> bandLimitedTriangle(theta, maxOddHarmonic);
            default -> bandLimitedSquare(theta, maxOddHarmonic);
        };
    }

    private static int maxOddHarmonicForTable(double maxPlaybackHz, int period) {
        int highest = (int) Math.floor((WAVE_SAMPLE_RATE * 0.5) / maxPlaybackHz);
        if (highest < 1) {
            highest = 1;
        }
        if (highest % 2 == 0) {
            highest--;
        }
        int fromPeriod = period / 2;
        if (fromPeriod % 2 == 0) {
            fromPeriod--;
        }
        fromPeriod = Math.max(1, fromPeriod);
        return Math.min(highest, fromPeriod);
    }

    private static double bandLimitedSquare(double theta, int maxOddHarmonic) {
        double sum = 0;
        for (int n = 1; n <= maxOddHarmonic; n += 2) {
            sum += Math.sin(n * theta) / n;
        }
        return (4.0 / Math.PI) * sum;
    }

    private static double bandLimitedTriangle(double theta, int maxOddHarmonic) {
        double sum = 0;
        for (int n = 1; n <= maxOddHarmonic; n += 2) {
            int k = (n - 1) / 2;
            double sign = (k % 2 == 0) ? 1.0 : -1.0;
            sum += sign * Math.sin(n * theta) / (n * n);
        }
        return (8.0 / (Math.PI * Math.PI)) * sum;
    }

    private static double onePoleAlpha(double cutoffHz, int sampleRate) {
        return 1.0 - Math.exp(-2.0 * Math.PI * cutoffHz / sampleRate);
    }

    private static ChannelAccess channels() {
        if (channels != null || lookupFailed) {
            return channels;
        }
        try {
            SoundManager manager = Minecraft.getInstance().getSoundManager();
            Field engineField = SoundManager.class.getDeclaredField("soundEngine");
            engineField.setAccessible(true);
            SoundEngine engine = (SoundEngine) engineField.get(manager);
            Field accessField = SoundEngine.class.getDeclaredField("channelAccess");
            accessField.setAccessible(true);
            channels = (ChannelAccess) accessField.get(engine);
        } catch (ReflectiveOperationException exception) {
            lookupFailed = true;
            LOGGER.error("Could not reach Minecraft's sound channels", exception);
        }
        return channels;
    }
}
