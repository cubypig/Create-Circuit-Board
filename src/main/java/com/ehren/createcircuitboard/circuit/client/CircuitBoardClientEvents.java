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
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.minecraft.world.phys.BlockHitResult;
import org.lwjgl.glfw.GLFW;
import com.ehren.createcircuitboard.circuit.network.ResetCircuitMonitorPayload;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/** Client-side hooks needed to render circuit boards and their covers. */
@EventBusSubscriber(modid = CreateCircuitBoardMod.MOD_ID, value = Dist.CLIENT)
public final class CircuitBoardClientEvents {

    /** What vanilla uses to mean "leave this quad's colour alone". */
    private static final int NO_TINT = -1;

    private CircuitBoardClientEvents() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        CircuitMonitorOverlay.tick();
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (event.getAction() != GLFW.GLFW_PRESS || !Minecraft.getInstance().options.keyShift.isDown()
                || event.getButton() != GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            return;
        }
        if (CircuitMonitorOverlay.isOpen()) {
            if (!(Minecraft.getInstance().hitResult instanceof BlockHitResult hit)
                    || !(Minecraft.getInstance().level.getBlockEntity(hit.getBlockPos())
                    instanceof CircuitBoardBlockEntity)) {
                CircuitMonitorOverlay.requestReset();
                PacketDistributor.sendToServer(new ResetCircuitMonitorPayload());
            }
        }
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        CircuitMonitorOverlay.render(event.getGuiGraphics());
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
