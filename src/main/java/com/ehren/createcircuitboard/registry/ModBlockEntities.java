package com.ehren.createcircuitboard.registry;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.circuit.CircuitBoardBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CreateCircuitBoardMod.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CircuitBoardBlockEntity>> CIRCUIT_BOARD =
            BLOCK_ENTITY_TYPES.register("circuit_board", ModBlockEntities::createCircuitBoardType);

    private static BlockEntityType<CircuitBoardBlockEntity> createCircuitBoardType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new CircuitBoardBlockEntity(CIRCUIT_BOARD.get(), pos, state),
                ModBlocks.CIRCUIT_BOARD.get()).build(null);
    }

    private ModBlockEntities() {
    }
}
