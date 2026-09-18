package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.circuit.CircuitBoardBlockEntity;
import com.ehren.createcircuitboard.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/** Client-side hooks needed to render circuit boards and their covers. */
@EventBusSubscriber(modid = CreateCircuitBoardMod.MOD_ID, value = Dist.CLIENT)
public final class CircuitBoardClientEvents {

    /** What vanilla uses to mean "leave this quad's colour alone". */
    private static final int NO_TINT = -1;
    /** Tints the creative upgrade so it reads apart from the craftable one at a glance. */
    private static final int CREATIVE_UPGRADE_TINT = 0xFF77FF;

    private CircuitBoardClientEvents() {
    }

    /**
     * Swaps the baked model of every circuit board blockstate for {@link CircuitCoverModel}, which
     * can additionally draw an installed Circuit Cover.
     */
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

    /**
     * Biome-tinted materials (grass, leaves, vines...) ask whichever block is being rendered for
     * their colour. Without this the game asks the circuit board, which has no tint of its own, so
     * every such cover came out white regardless of biome.
     */
    @SubscribeEvent
    public static void onRegisterBlockColors(RegisterColorHandlersEvent.Block event) {
        event.register(CircuitBoardClientEvents::coverTint, ModBlocks.CIRCUIT_BOARD.get());
    }

    /**
     * Both upgrades share the board texture, so the creative one is tinted to tell them apart
     * without needing a second texture.
     */
    @SubscribeEvent
    public static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> tintIndex == 0 ? CREATIVE_UPGRADE_TINT : NO_TINT,
                ModBlocks.CREATIVE_CIRCUIT_EXTENSION.get());
    }

    private static int coverTint(BlockState state, @Nullable BlockAndTintGetter level,
                                 @Nullable BlockPos pos, int tintIndex) {        if (level == null || pos == null) {
            return NO_TINT;
        }
        if (!(level.getBlockEntity(pos) instanceof CircuitBoardBlockEntity board) || !board.isCovered()) {
            return NO_TINT;
        }
        // Hand the question straight to the material, so it tints exactly as that block normally would.
        return Minecraft.getInstance()
                .getBlockColors()
                .getColor(board.getCoverMaterial(), level, pos, tintIndex);
    }
}
