package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.registry.ModBlocks;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;

import java.util.Map;

/**
 * Swaps the baked model of every circuit board blockstate for {@link CircuitCoverModel}, which can
 * additionally draw an installed Circuit Cover.
 */
@EventBusSubscriber(modid = CreateCircuitBoardMod.MOD_ID, value = Dist.CLIENT)
public final class CircuitBoardModelSwapper {

    private CircuitBoardModelSwapper() {
    }

    @SubscribeEvent
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        Block block = ModBlocks.CIRCUIT_BOARD.get();
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(block);

        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            ModelResourceLocation location = BlockModelShaper.stateToModelLocation(blockId, state);
            BakedModel existing = models.get(location);
            if (existing != null) {
                models.put(location, new CircuitCoverModel(existing));
            }
        }
    }
}
