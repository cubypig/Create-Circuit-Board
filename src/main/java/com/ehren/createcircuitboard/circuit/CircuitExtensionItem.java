package com.ehren.createcircuitboard.circuit;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Raises how many nodes a circuit board can hold. The creative variant lifts the limit entirely;
 * the normal one grants {@link CircuitBoardBlockEntity#NODES_PER_EXTENSION} more nodes per use.
 * Applied by using the item on a placed, uncovered board (see {@link CircuitBoardBlock}).
 */
public class CircuitExtensionItem extends Item {

    private final boolean creative;

    public CircuitExtensionItem(Properties properties, boolean creative) {
        super(properties);
        this.creative = creative;
    }

    public boolean isCreative() {
        return creative;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.createcircuitboard.circuit_extension.tooltip")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(creative
                ? Component.translatable("item.createcircuitboard.creative_circuit_extension.tooltip_effect")
                        .withStyle(ChatFormatting.LIGHT_PURPLE)
                : Component.translatable("item.createcircuitboard.circuit_extension.tooltip_effect",
                        CircuitBoardBlockEntity.NODES_PER_EXTENSION).withStyle(ChatFormatting.DARK_GRAY));
    }
}
