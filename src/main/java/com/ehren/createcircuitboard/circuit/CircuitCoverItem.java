package com.ehren.createcircuitboard.circuit;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * The Circuit Cover: applied to a placed circuit board to hide it. It has no block form of its
 * own, so its only use is the interaction handled in {@link CircuitBoardBlock}.
 */
public class CircuitCoverItem extends Item {

    public CircuitCoverItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.createcircuitboard.circuit_cover.tooltip")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.createcircuitboard.circuit_cover.tooltip_material")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.createcircuitboard.circuit_cover.tooltip_wrench")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
