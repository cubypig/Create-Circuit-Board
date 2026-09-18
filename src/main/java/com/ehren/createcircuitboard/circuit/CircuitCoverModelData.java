package com.ehren.createcircuitboard.circuit;

import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelProperty;

/**
 * Model properties describing a circuit board's cover, handed from the block entity to the baked
 * model so it knows whether to draw the board itself or a plate of the covering material.
 */
public final class CircuitCoverModelData {
    /** Whether a Circuit Cover is currently installed on the board. */
    public static final ModelProperty<Boolean> COVERED = new ModelProperty<>();
    /** The block state whose texture the cover is imitating. */
    public static final ModelProperty<BlockState> MATERIAL = new ModelProperty<>();

    private CircuitCoverModelData() {
    }
}
