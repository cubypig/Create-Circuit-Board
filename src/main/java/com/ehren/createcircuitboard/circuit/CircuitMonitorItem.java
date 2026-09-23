package com.ehren.createcircuitboard.circuit;

import com.ehren.createcircuitboard.circuit.network.CircuitBoardNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/** Opens a read-only live view of a circuit board. */
public class CircuitMonitorItem extends Item {
    public CircuitMonitorItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel().getBlockEntity(context.getClickedPos()) instanceof CircuitBoardBlockEntity)) {
            return InteractionResult.PASS;
        }
        if (!context.getLevel().isClientSide && context.getPlayer() instanceof net.minecraft.server.level.ServerPlayer player) {
            CircuitBoardNetworking.openMonitorScreen(player, context.getClickedPos());
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
}
