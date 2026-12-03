package com.ehren.createcircuitboard.registry;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.circuit.CircuitBoardBlock;
import com.ehren.createcircuitboard.circuit.CircuitCoverItem;
import com.ehren.createcircuitboard.circuit.CircuitExtensionItem;
import com.ehren.createcircuitboard.circuit.CircuitMonitorItem;
import com.ehren.createcircuitboard.circuit.SimulatedSensorUnlockItem;
import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import com.ehren.createcircuitboard.compat.DriveBySableCompat;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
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

    /** Raises a board's node limit by a fixed amount each time it is applied. */
    public static final DeferredItem<Item> CIRCUIT_EXTENSION = ITEMS.register("circuit_extension",
            () -> new CircuitExtensionItem(new Item.Properties(), false));

    /** Creative-only: removes a board's node limit entirely. Has no recipe. */
    public static final DeferredItem<Item> CREATIVE_CIRCUIT_EXTENSION = ITEMS.register("creative_circuit_extension",
            () -> new CircuitExtensionItem(new Item.Properties().rarity(Rarity.EPIC), true));

    public static final DeferredItem<Item> CIRCUIT_MONITOR = ITEMS.register("circuit_monitor",
            () -> new CircuitMonitorItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<Item> SIMULATED_GIMBAL_UNLOCK = ITEMS.register("simulated_gimbal_unlock",
            () -> new SimulatedSensorUnlockItem(new Item.Properties(), CircuitNodeKind.SIMULATED_GIMBAL_SENSOR));
    public static final DeferredItem<Item> SIMULATED_VELOCITY_UNLOCK = ITEMS.register("simulated_velocity_unlock",
            () -> new SimulatedSensorUnlockItem(new Item.Properties(), CircuitNodeKind.SIMULATED_VELOCITY_SENSOR));
    public static final DeferredItem<Item> SIMULATED_ANGULAR_VELOCITY_UNLOCK = ITEMS.register(
            "simulated_angular_velocity_unlock",
            () -> new SimulatedSensorUnlockItem(new Item.Properties(),
                    CircuitNodeKind.SIMULATED_ANGULAR_VELOCITY_SENSOR));
    public static final DeferredItem<Item> SIMULATED_ALTITUDE_UNLOCK = ITEMS.register("simulated_altitude_unlock",
            () -> new SimulatedSensorUnlockItem(new Item.Properties(), CircuitNodeKind.SIMULATED_ALTITUDE_SENSOR));

    private ModBlocks() {
    }
}
