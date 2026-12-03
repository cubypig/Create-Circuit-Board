package com.ehren.createcircuitboard;

import com.ehren.createcircuitboard.registry.ModBlockEntities;
import com.ehren.createcircuitboard.registry.ModConditions;
import com.ehren.createcircuitboard.registry.ModBlocks;
import com.ehren.createcircuitboard.registry.ModCreativeTabs;
import com.ehren.createcircuitboard.registry.ModSounds;
import com.ehren.createcircuitboard.circuit.network.CircuitBoardNetworking;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@Mod(CreateCircuitBoardMod.MOD_ID)
public final class CreateCircuitBoardMod {
    public static final String MOD_ID = "createcircuitboard";

    public CreateCircuitBoardMod(IEventBus modEventBus, ModContainer container) {
        ModBlocks.BLOCKS.register(modEventBus);
        ModBlocks.ITEMS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITY_TYPES.register(modEventBus);
        ModCreativeTabs.CREATIVE_MODE_TABS.register(modEventBus);
        ModSounds.SOUND_EVENTS.register(modEventBus);
        ModConditions.CONDITION_CODECS.register(modEventBus);
        CircuitBoardConfigs.register(container);
        modEventBus.addListener(this::registerPayloadHandlers);
    }

    private void registerPayloadHandlers(RegisterPayloadHandlersEvent event) {
        CircuitBoardNetworking.register(event);
    }
}
