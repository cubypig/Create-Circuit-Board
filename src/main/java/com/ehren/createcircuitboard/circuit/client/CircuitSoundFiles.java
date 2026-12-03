package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.circuit.CircuitSoundStorage;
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
 * Lists and reads {@code .ogg} clips from {@code circuits/sounds} in the player's game directory.
 * The folder sits next to saved circuits so a sound can be dropped in and picked from the board.
 */
public final class CircuitSoundFiles {
    private static final Logger LOGGER = LoggerFactory.getLogger("createcircuitboard/CircuitSoundFiles");

    public static final String FOLDER_NAME = "sounds";
    private static final String EXTENSION = ".ogg";

    public enum Problem {
        MISSING,
        TOO_LARGE,
        INVALID,
        UNREADABLE
    }

    public record Loaded(byte[] data, Problem problem) {
        public boolean ok() {
            return data != null && problem == null;
        }
    }

    private CircuitSoundFiles() {
    }

    /** The sounds folder, created on demand. Returns null if it could not be created. */
    public static Path folder() {
        Path circuits = CircuitStorage.folder();
        if (circuits == null) {
            return null;
        }
        Path sounds = circuits.resolve(FOLDER_NAME);
        try {
            Files.createDirectories(sounds);
            return sounds;
        } catch (IOException e) {
            LOGGER.error("Could not create the circuit sounds folder at {}", sounds, e);
            return null;
        }
    }

    /** Sound names (without {@code .ogg}), sorted case-insensitively. */
    public static List<String> listNames() {
        Path folder = folder();
        if (folder == null) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        try (Stream<Path> files = Files.list(folder)) {
            files.filter(Files::isRegularFile).forEach(file -> {
                String fileName = file.getFileName().toString();
                if (!fileName.toLowerCase(Locale.ROOT).endsWith(EXTENSION)) {
                    return;
                }
                String name = fileName.substring(0, fileName.length() - EXTENSION.length());
                if (isSafeName(name)) {
                    names.add(name);
                }
            });
        } catch (IOException e) {
            LOGGER.error("Could not list circuit sounds in {}", folder, e);
            return List.of();
        }
        names.sort(Comparator.comparing(name -> name.toLowerCase(Locale.ROOT)));
        return names;
    }

    /** Reads one listed sound. A failed read explains why it cannot be used. */
    public static Loaded read(String name) {
        Path file = fileFor(name);
        if (file == null || !Files.isRegularFile(file)) {
            return new Loaded(null, Problem.MISSING);
        }
        try {
            if (Files.size(file) > CircuitSoundStorage.MAX_BYTES) {
                return new Loaded(null, Problem.TOO_LARGE);
            }
            byte[] data = Files.readAllBytes(file);
            if (!CircuitSoundStorage.isOgg(data)) {
                return new Loaded(null, Problem.INVALID);
            }
            return new Loaded(data, null);
        } catch (IOException e) {
            LOGGER.error("Could not read circuit sound from {}", file, e);
            return new Loaded(null, Problem.UNREADABLE);
        }
    }

    private static Path fileFor(String name) {
        Path folder = folder();
        if (folder == null || !isSafeName(name)) {
            return null;
        }
        Path file = folder.resolve(name + EXTENSION).normalize();
        if (!file.startsWith(folder.normalize())) {
            return null;
        }
        return file;
    }

    private static boolean isSafeName(String name) {
        if (name == null || name.isBlank() || name.equals(".") || name.equals("..") || name.endsWith(".")) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 0x20 || c == '/' || c == '\\' || c == ':') {
                return false;
            }
        }
        return true;
    }
}
