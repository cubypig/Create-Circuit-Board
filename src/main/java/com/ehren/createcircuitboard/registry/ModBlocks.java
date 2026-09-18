package com.ehren.createcircuitboard.registry;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.circuit.CircuitBoardBlock;
import com.ehren.createcircuitboard.circuit.CircuitCoverItem;
import com.ehren.createcircuitboard.compat.DriveBySableCompat;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CreateCircuitBoardMod.MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CreateCircuitBoardMod.MOD_ID);

    public static final DeferredBlock<Block> CIRCUIT_BOARD = BLOCKS.register("circuit_board", () ->
            DriveBySableCompat.createCircuitBoardBlock(BlockBehaviour.Properties.of()
                    .strength(1.5F, 6.0F)
                    .sound(SoundType.METAL)
                    // A 2px plate must not cull the face of the block it is mounted on: a Circuit
                    // Cover using Create's default copycat texture is a cutout, and the culled face
                    // behind it would otherwise show up as a hole straight through the world.
                    .noOcclusion()));
    public static final DeferredItem<BlockItem> CIRCUIT_BOARD_ITEM = ITEMS.registerSimpleBlockItem("circuit_board", CIRCUIT_BOARD);

    /**
     * Installed onto a placed circuit board to hide it. Deliberately has no block form of its own:
     * it only exists as a cover applied to a board.
     */
    public static final DeferredItem<Item> CIRCUIT_COVER = ITEMS.register("circuit_cover",
            () -> new CircuitCoverItem(new Item.Properties()));

    private ModBlocks() {
    }
}
