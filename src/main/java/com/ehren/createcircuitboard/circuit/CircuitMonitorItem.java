package com.ehren.createcircuitboard.circuit;

import com.ehren.createcircuitboard.circuit.network.CircuitBoardNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import java.util.List;
import java.util.Optional;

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
            linkTo(context.getItemInHand(), context.getClickedPos());
            CircuitBoardNetworking.openMonitorScreen(player, context.getClickedPos());
        }

        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    public static void linkTo(ItemStack stack, BlockPos pos) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putInt("CircuitBoardX", pos.getX());
            tag.putInt("CircuitBoardY", pos.getY());
            tag.putInt("CircuitBoardZ", pos.getZ());
        });
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
    }

    public static void reset(ItemStack stack) {
        stack.remove(DataComponents.CUSTOM_DATA);
        stack.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (isLinked(stack)) {
            tooltip.add(Component.translatable("item.createcircuitboard.circuit_monitor.linked")
                    .withStyle(ChatFormatting.GREEN));
        }
    }

    public static boolean isLinked(ItemStack stack) {
        return stack.getItem() instanceof CircuitMonitorItem
                && stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag()
                .contains("CircuitBoardX");
    }

    public static boolean isLinkedTo(ItemStack stack, BlockPos pos) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return isLinked(stack) && tag.getInt("CircuitBoardX") == pos.getX()
                && tag.getInt("CircuitBoardY") == pos.getY()
                && tag.getInt("CircuitBoardZ") == pos.getZ();
    }

    public static Optional<BlockPos> linkedBoard(ItemStack stack) {
        if (!isLinked(stack)) {
            return Optional.empty();
        }
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return Optional.of(new BlockPos(tag.getInt("CircuitBoardX"), tag.getInt("CircuitBoardY"),
                tag.getInt("CircuitBoardZ")));
    }
}
