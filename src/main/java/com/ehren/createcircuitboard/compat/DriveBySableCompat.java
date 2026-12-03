package com.ehren.createcircuitboard.compat;

import com.ehren.createcircuitboard.circuit.CircuitBoardBlock;
import com.ehren.createcircuitboard.circuit.CircuitBoardBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.fml.ModList;

public final class DriveBySableCompat {
    public static final String MOD_ID = "drivebysable";
    private static final Bridge BRIDGE = createBridge();

    private DriveBySableCompat() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded(MOD_ID);
    }

    public static CircuitBoardBlock createCircuitBoardBlock(BlockBehaviour.Properties properties) {
        return BRIDGE.createBlock(properties);
    }

    public static void setSourceSignal(CircuitBoardBlockEntity board, int channel, int signal) {
        BRIDGE.setSourceSignal(board, channel, signal);
    }

    public static void setSourceChannel(CircuitBoardBlockEntity board, String channel, int signal) {
        BRIDGE.setSourceChannel(board, channel, signal);
    }

    public static int getSinkSignal(CircuitBoardBlockEntity board, int channel) {
        return BRIDGE.getSinkSignal(board, channel);
    }

    public static void clearSourceSignals(CircuitBoardBlockEntity board) {
        BRIDGE.clearSourceSignals(board);
    }

    private static Bridge createBridge() {
        if (!isLoaded()) {
            return new NoopBridge();
        }
        try {
            Class<?> implementation = Class.forName(
                    "com.ehren.createcircuitboard.compat.drivebysable.DriveBySableIntegration");
            return implementation.asSubclass(Bridge.class).getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Failed to initialize Drive By Sable integration", exception);
        }
    }

    public interface Bridge {
        CircuitBoardBlock createBlock(BlockBehaviour.Properties properties);

        void setSourceSignal(CircuitBoardBlockEntity board, int channel, int signal);

        void setSourceChannel(CircuitBoardBlockEntity board, String channel, int signal);

        int getSinkSignal(CircuitBoardBlockEntity board, int channel);

        void clearSourceSignals(CircuitBoardBlockEntity board);
    }

    private static final class NoopBridge implements Bridge {
        @Override
        public CircuitBoardBlock createBlock(BlockBehaviour.Properties properties) {
            return new CircuitBoardBlock(properties);
        }

        @Override
        public void setSourceSignal(CircuitBoardBlockEntity board, int channel, int signal) {
        }

        @Override
        public void setSourceChannel(CircuitBoardBlockEntity board, String channel, int signal) {
        }

        @Override
        public int getSinkSignal(CircuitBoardBlockEntity board, int channel) {
            return 0;
        }

        @Override
        public void clearSourceSignals(CircuitBoardBlockEntity board) {
        }
    }
}
