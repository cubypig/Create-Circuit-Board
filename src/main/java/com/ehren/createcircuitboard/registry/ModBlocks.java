package com.ehren.createcircuitboard.registry;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.circuit.CircuitBoardBlock;
import com.ehren.createcircuitboard.compat.DriveBySableCompat;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.item.BlockItem;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CreateCircuitBoardMod.MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CreateCircuitBoardMod.MOD_ID);

    public static final DeferredBlock<Block> CIRCUIT_BOARD = BLOCKS.register("circuit_board", () ->
            DriveBySableCompat.createCircuitBoardBlock(BlockBehaviour.Properties.of()
                    .strength(1.5F, 6.0F)
                    .sound(SoundType.METAL)));
    public static final DeferredItem<BlockItem> CIRCUIT_BOARD_ITEM = ITEMS.registerSimpleBlockItem("circuit_board", CIRCUIT_BOARD);

    private ModBlocks() {
    }
}
