package com.ehren.createcircuitboard.circuit;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.CRC32C;

/** Ogg clips uploaded for sound nodes, stored with the world so other players can hear them. */
public final class CircuitSoundStorage extends SavedData {
    public static final int MAX_BYTES = 256 * 1024;
    private static final String NAME = "createcircuitboard_sounds";

    private final Map<Integer, byte[]> clips = new HashMap<>();

    public CircuitSoundStorage() {
    }

    public static CircuitSoundStorage get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new Factory<>(CircuitSoundStorage::new, CircuitSoundStorage::load, null), NAME);
    }

    public byte[] get(int id) {
        return clips.get(id);
    }

    /** Stores a validated clip and returns the id sound nodes should reference. Zero is never used. */
    public int store(byte[] data) {
        int id = idFor(data);
        byte[] existing = clips.get(id);
        while (existing != null && !Arrays.equals(existing, data)) {
            id = id * 31 + data.length;
            if (id == 0) {
                id = 1;
            }
            existing = clips.get(id);
        }
        if (existing == null) {
            clips.put(id, Arrays.copyOf(data, data.length));
            setDirty();
        }
        return id;
    }

    public static boolean isOgg(byte[] data) {
        return data != null && data.length >= 27 && data.length <= MAX_BYTES
                && data[0] == 'O' && data[1] == 'g' && data[2] == 'g' && data[3] == 'S';
    }

    private static int idFor(byte[] data) {
        CRC32C crc = new CRC32C();
        crc.update(data);
        int id = (int) crc.getValue();
        return id == 0 ? 1 : id;
    }

    public static CircuitSoundStorage load(CompoundTag tag, HolderLookup.Provider registries) {
        CircuitSoundStorage storage = new CircuitSoundStorage();
        ListTag list = tag.getList("Clips", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag clip = list.getCompound(i);
            int id = clip.getInt("Id");
            byte[] data = clip.getByteArray("Data");
            if (id != 0 && isOgg(data)) {
                storage.clips.put(id, data);
            }
        }
        return storage;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<Integer, byte[]> entry : clips.entrySet()) {
            CompoundTag clip = new CompoundTag();
            clip.putInt("Id", entry.getKey());
            clip.putByteArray("Data", entry.getValue());
            list.add(clip);
        }
        tag.put("Clips", list);
        return tag;
    }
}
