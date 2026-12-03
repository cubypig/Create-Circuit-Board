package com.ehren.createcircuitboard.compat.drivebysable;

import com.ehren.createcircuitboard.circuit.CircuitBoardBlock;
import com.ehren.createcircuitboard.circuit.CircuitBoardBlockEntity;
import edn.lakeopossmc.drivebysable.cable.CableNetworkManager;
import edn.lakeopossmc.drivebysable.cable.ModuleSinkTarget;
import edn.lakeopossmc.drivebysable.cable.MultiChannelCableSource;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.stream.IntStream;

public final class DriveBySableCircuitBoardBlock extends CircuitBoardBlock
        implements MultiChannelCableSource, ModuleSinkTarget {
    private static final List<String> NUMERIC_CHANNELS = IntStream.rangeClosed(1, 100)
            .mapToObj(Integer::toString)
            .toList();

    public DriveBySableCircuitBoardBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    public List<String> cable$getChannels(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof CircuitBoardBlockEntity board) {
            return board.getDriveBySableChannelIds();
        }
        return NUMERIC_CHANNELS;
    }

    @Override
    public String cable$nextChannel(Level level, BlockPos pos, String current, boolean forward) {
        List<String> channels = cable$getChannels(level, pos);
        int index = indexOfChannel(channels, current);
        if (index < 0) {
            return channels.getFirst();
        }
        return channels.get(Math.floorMod(index + (forward ? 1 : -1), channels.size()));
    }

    @Override
    public List<String> cable$getSinkChannels(Level level, BlockPos pos) {
        return cable$getChannels(level, pos);
    }

    @Override
    public boolean cable$applySinkSignal(Level level, BlockPos pos, String channel, int signal) {
        int channelNumber = CircuitBoardBlockEntity.parseDriveBySableChannel(channel);
        if (channelNumber < 0) {
            return false;
        }
        if (level.getBlockEntity(pos) instanceof CircuitBoardBlockEntity board) {
            board.setDriveBySableInput(channelNumber, signal);
            return true;
        }
        return false;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos,
                            BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel
                && !CableNetworkManager.isPendingAssembly(serverLevel, pos)) {
            CableNetworkManager.get(serverLevel).removeAllFromSourceInternal(null, serverLevel, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    private static int indexOfChannel(List<String> channels, String current) {
        int exact = channels.indexOf(current);
        if (exact >= 0) {
            return exact;
        }
        int currentNumber = CircuitBoardBlockEntity.parseDriveBySableChannel(current);
        if (currentNumber < 0) {
            return -1;
        }
        for (int i = 0; i < channels.size(); i++) {
            if (CircuitBoardBlockEntity.parseDriveBySableChannel(channels.get(i)) == currentNumber) {
                return i;
            }
        }
        return -1;
    }
}
