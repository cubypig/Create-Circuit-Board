package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.circuit.CircuitBlueprint;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Reads and writes saved circuits in the {@code circuits} folder of the player's game directory,
 * mirroring how Create keeps shareable schematics in {@code schematics}. Files are gzipped NBT so a
 * circuit is a single self-contained file the player can copy or send to someone else.
 *
 * <p>Client-side only: the game directory belongs to the player, so on a multiplayer server it is
 * the client that reads a file and ships the resulting blueprint to the server.
 */
public final class CircuitStorage {
    private static final Logger LOGGER = LoggerFactory.getLogger("createcircuitboard/CircuitStorage");

    public static final String FOLDER_NAME = "circuits";
    public static final String EXTENSION = ".nbt";
    public static final int MAX_NAME_LENGTH = 48;
    /** Ceiling on a circuit file we are willing to parse, well above any legitimate circuit. */
    private static final long MAX_NBT_HEAP_BYTES = 8L * 1024L * 1024L;

    private CircuitStorage() {
    }

    /** The circuits folder, created on demand. Returns null if it could not be created. */
    public static Path folder() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.gameDirectory == null) {
            return null;
        }
        Path folder = minecraft.gameDirectory.toPath().resolve(FOLDER_NAME);
        try {
            Files.createDirectories(folder);
            return folder;
        } catch (IOException e) {
            LOGGER.error("Could not create the circuits folder at {}", folder, e);
            return null;
        }
    }

    /**
     * Whether a player-entered save name is usable as a file name. Rejects anything that could
     * escape the circuits folder or collide with a reserved Windows device name.
     */
    public static boolean isValidName(String name) {
        if (name == null) {
            return false;
        }
        String trimmed = name.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
            return false;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < 0x20 || "\\/:*?\"<>|".indexOf(c) >= 0) {
                return false;
            }
        }
        // "." and ".." would resolve to the folder itself or its parent.
        if (trimmed.equals(".") || trimmed.equals("..") || trimmed.endsWith(".")) {
            return false;
        }
        String upper = trimmed.toUpperCase(Locale.ROOT);
        return !upper.matches("(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])");
    }

    /** Saved circuit names (without the file extension), sorted case-insensitively. */
    public static List<String> listNames() {
        Path folder = folder();
        if (folder == null) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        try (Stream<Path> files = Files.list(folder)) {
            files.filter(Files::isRegularFile).forEach(file -> {
                String fileName = file.getFileName().toString();
                if (fileName.toLowerCase(Locale.ROOT).endsWith(EXTENSION)) {
                    names.add(fileName.substring(0, fileName.length() - EXTENSION.length()));
                }
            });
        } catch (IOException e) {
            LOGGER.error("Could not list saved circuits in {}", folder, e);
            return List.of();
        }
        names.sort(Comparator.comparing(name -> name.toLowerCase(Locale.ROOT)));
        return names;
    }

    public static boolean exists(String name) {
        Path file = fileFor(name);
        return file != null && Files.isRegularFile(file);
    }

    /** Writes a circuit, overwriting any file of the same name. Returns false if it could not be written. */
    public static boolean save(String name, CircuitBlueprint blueprint) {
        Path file = fileFor(name);
        if (file == null) {
            return false;
        }
        HolderLookup.Provider registries = registries();
        if (registries == null) {
            return false;
        }
        // Stored centred on the grid origin so a circuit designed far from origin still lands in
        // view of whichever board it is later loaded onto.
        CompoundTag tag = blueprint.sanitized().centered().save(registries);
        try {
            NbtIo.writeCompressed(tag, file);
            return true;
        } catch (IOException e) {
            LOGGER.error("Could not save circuit to {}", file, e);
            return false;
        }
    }

    /** Reads a circuit, or returns null if it is missing or unreadable. */
    public static CircuitBlueprint load(String name) {
        Path file = fileFor(name);
        if (file == null || !Files.isRegularFile(file)) {
            return null;
        }
        HolderLookup.Provider registries = registries();
        if (registries == null) {
            return null;
        }
        try {
            CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.create(MAX_NBT_HEAP_BYTES));
            return CircuitBlueprint.load(tag, registries).centered();
        } catch (IOException | RuntimeException e) {
            // RuntimeException too: a truncated or hand-edited file can fail deep inside tag parsing.
            LOGGER.error("Could not read circuit from {}", file, e);
            return null;
        }
    }

    private static Path fileFor(String name) {
        Path folder = folder();
        if (folder == null || !isValidName(name)) {
            return null;
        }
        return folder.resolve(name.trim() + EXTENSION);
    }

    /** Registry access is needed to (de)serialize the frequency item stacks; null before joining a world. */
    private static HolderLookup.Provider registries() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft == null || minecraft.level == null ? null : minecraft.level.registryAccess();
    }
}
