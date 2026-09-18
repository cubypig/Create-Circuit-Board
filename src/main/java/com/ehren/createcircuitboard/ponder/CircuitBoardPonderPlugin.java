package com.ehren.createcircuitboard.ponder;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.registry.ModBlocks;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.minecraft.resources.ResourceLocation;

/** Registers this mod's Ponder (hold-W tutorial) scenes with Create's Ponder system. */
public class CircuitBoardPonderPlugin implements PonderPlugin {
    /**
     * Ponder scene key for the AND Gate node. This must resolve to an actually-registered item or
     * block (PonderUI derives its subject icon via a registry lookup on this id), so we reuse the
     * Circuit Board block's own id rather than a made-up location for a node kind that isn't itself
     * a registered item.
     */
    public static final ResourceLocation AND_GATE_SCENE = ModBlocks.CIRCUIT_BOARD.getId();

    @Override
    public String getModId() {
        return CreateCircuitBoardMod.MOD_ID;
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        helper.addStoryBoard(AND_GATE_SCENE, "and_gate", CircuitBoardPonderScenes::andGate);
    }
}

