package com.ehren.createcircuitboard.compat.drivebysable;

import com.ehren.createcircuitboard.circuit.CircuitBoardBlock;
import com.ehren.createcircuitboard.circuit.CircuitBoardBlockEntity;
import com.ehren.createcircuitboard.compat.DriveBySableCompat;
import edn.lakeopossmc.drivebysable.cable.CableNetworkManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class DriveBySableIntegration implements DriveBySableCompat.Bridge {
    @Override
    public CircuitBoardBlock createBlock(BlockBehaviour.Properties properties) {
        return new DriveBySableCircuitBoardBlock(properties);
    }

    @Override
    public void setSourceSignal(CircuitBoardBlockEntity board, int channel, int signal) {
        Level level = board.getLevel();
        if (level != null && !level.isClientSide) {
            CableNetworkManager.get(level).setSource(
                    level, board.getBlockPos(), Integer.toString(channel), signal);
        }
    }

    @Override
    public int getSinkSignal(CircuitBoardBlockEntity board, int channel) {
        Level level = board.getLevel();
        if (level == null || level.isClientSide) {
            return 0;
        }
        return CableNetworkManager.get(level).getModuleSinkSignal(
                board.getBlockPos(), Integer.toString(channel));
    }

    @Override
    public void clearSourceSignals(CircuitBoardBlockEntity board) {
        Level level = board.getLevel();
        if (level != null && !level.isClientSide) {
            CableNetworkManager.get(level).clearSourceSignals(level, board.getBlockPos());
        }
    }
}
