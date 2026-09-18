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
    private static final List<String> CHANNELS = IntStream.rangeClosed(1, 100)
            .mapToObj(Integer::toString)
            .toList();

    public DriveBySableCircuitBoardBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    public List<String> cable$getChannels(Level level, BlockPos pos) {
        return CHANNELS;
    }

    @Override
    public String cable$nextChannel(Level level, BlockPos pos, String current, boolean forward) {
        int index = CHANNELS.indexOf(current);
        if (index < 0) {
            return CHANNELS.getFirst();
        }
        return CHANNELS.get(Math.floorMod(index + (forward ? 1 : -1), CHANNELS.size()));
    }

    @Override
    public List<String> cable$getSinkChannels(Level level, BlockPos pos) {
        return CHANNELS;
    }

    @Override
    public boolean cable$applySinkSignal(Level level, BlockPos pos, String channel, int signal) {
        int channelNumber;
        try {
            channelNumber = Integer.parseInt(channel);
        } catch (NumberFormatException exception) {
            return false;
        }
        if (channelNumber < 1 || channelNumber > 100) {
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
}
