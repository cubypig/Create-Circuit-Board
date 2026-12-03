package com.ehren.createcircuitboard.registry;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(BuiltInRegistries.CREATIVE_MODE_TAB, CreateCircuitBoardMod.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN_TAB = CREATIVE_MODE_TABS.register("createcircuitboard", () ->
            CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.createcircuitboard"))
                    .icon(() -> new ItemStack(ModBlocks.CIRCUIT_BOARD_ITEM.get()))
                    .displayItems((parameters, output) -> {
                        output.accept(ModBlocks.CIRCUIT_BOARD_ITEM.get());
                        output.accept(ModBlocks.CIRCUIT_COVER.get());
                        output.accept(ModBlocks.CIRCUIT_EXTENSION.get());
                        output.accept(ModBlocks.CREATIVE_CIRCUIT_EXTENSION.get());
                        output.accept(ModBlocks.CIRCUIT_MONITOR.get());
                        if (com.ehren.createcircuitboard.compat.SimulatedCompat.isLoaded()) {
                            output.accept(ModBlocks.SIMULATED_GIMBAL_UNLOCK.get());
                            output.accept(ModBlocks.SIMULATED_VELOCITY_UNLOCK.get());
                            output.accept(ModBlocks.SIMULATED_ANGULAR_VELOCITY_UNLOCK.get());
                            output.accept(ModBlocks.SIMULATED_ALTITUDE_UNLOCK.get());
                        }
                    }).build());

    private ModCreativeTabs() {
    }
}