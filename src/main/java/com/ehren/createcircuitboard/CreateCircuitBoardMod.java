package com.ehren.createcircuitboard;

import com.ehren.createcircuitboard.registry.ModBlockEntities;
import com.ehren.createcircuitboard.registry.ModBlocks;
import com.ehren.createcircuitboard.registry.ModCreativeTabs;
import com.ehren.createcircuitboard.circuit.network.CircuitBoardNetworking;
import com.ehren.createcircuitboard.ponder.CircuitBoardPonderPlugin;
import net.createmod.ponder.foundation.PonderIndex;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@Mod(CreateCircuitBoardMod.MOD_ID)
public final class CreateCircuitBoardMod {
    public static final String MOD_ID = "createcircuitboard";

    public CreateCircuitBoardMod(IEventBus modEventBus) {
        ModBlocks.BLOCKS.register(modEventBus);
        ModBlocks.ITEMS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITY_TYPES.register(modEventBus);
        ModCreativeTabs.CREATIVE_MODE_TABS.register(modEventBus);
        modEventBus.addListener(this::registerPayloadHandlers);
        modEventBus.addListener(this::clientSetup);
    }

    private void registerPayloadHandlers(RegisterPayloadHandlersEvent event) {
        CircuitBoardNetworking.register(event);
    }

    private void clientSetup(FMLClientSetupEvent event) {
        // Only ever fired client-side; registers the "hold W" Ponder tutorial scenes for our nodes.
        PonderIndex.addPlugin(new CircuitBoardPonderPlugin());
    }
}
