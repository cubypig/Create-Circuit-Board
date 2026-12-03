package com.ehren.createcircuitboard.circuit;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** A one-use upgrade item which permanently unlocks one optional sensor family on a board. */
public final class SimulatedSensorUnlockItem extends Item {
    private final CircuitNodeKind kind;

    public SimulatedSensorUnlockItem(Properties properties, CircuitNodeKind kind) {
        super(properties);
        this.kind = kind;
    }

    public CircuitNodeKind kind() {
        return kind;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.createcircuitboard.sensor_unlock.tooltip")
                .withStyle(ChatFormatting.GRAY));
    }
}
