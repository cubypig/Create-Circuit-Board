package com.ehren.createcircuitboard.compat;

import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/** Optional integration with Simulated's Sable sub-level API. */
public final class SimulatedCompat {
    public static final String MOD_ID = "simulated";
    private static final Bridge BRIDGE = createBridge();

    private SimulatedCompat() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded(MOD_ID);
    }

    public static int readSensor(Level level, BlockPos boardPos, CircuitNodeKind kind) {
        return readSensor(level, boardPos, kind, 0);
    }

    public static int readSensor(Level level, BlockPos boardPos, CircuitNodeKind kind, int port) {
        return readSensor(level, boardPos, kind, port, 1, 0, 15, 0);
    }

    public static int readSensor(Level level, BlockPos boardPos, CircuitNodeKind kind, int port,
                                 int config, int low, int high, int directionIndex) {
        if (!isLoaded() || level == null) {
            return 0;
        }
        return BRIDGE.readSensor(level, boardPos, kind, port, config, low, high, directionIndex);
    }

    /** Where a sound on this board should be heard. Falls back to the block itself. */
    public static Vec3 worldSoundPosition(Level level, BlockPos boardPos) {
        if (!isLoaded() || level == null || boardPos == null) {
            return Vec3.atCenterOf(boardPos == null ? BlockPos.ZERO : boardPos);
        }
        return BRIDGE.worldSoundPosition(level, boardPos);
    }

    private static Bridge createBridge() {
        if (!isLoaded()) {
            return new NoopBridge();
        }
        try {
            Class<?> implementation = Class.forName(
                    "com.ehren.createcircuitboard.compat.simulated.SimulatedIntegration");
            return implementation.asSubclass(Bridge.class).getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Failed to initialize Simulated integration", exception);
        }
    }

    public interface Bridge {
        int readSensor(Level level, BlockPos boardPos, CircuitNodeKind kind, int port,
                       int config, int low, int high, int directionIndex);

        Vec3 worldSoundPosition(Level level, BlockPos boardPos);
    }

    private static final class NoopBridge implements Bridge {
        @Override
        public int readSensor(Level level, BlockPos boardPos, CircuitNodeKind kind, int port,
                              int config, int low, int high, int directionIndex) {
            return 0;
        }

        @Override
        public Vec3 worldSoundPosition(Level level, BlockPos boardPos) {
            return Vec3.atCenterOf(boardPos);
        }
    }
}
