package com.ehren.createcircuitboard.circuit;

import com.ehren.createcircuitboard.registry.ModBlockEntities;
import com.ehren.createcircuitboard.registry.ModBlocks;
import com.simibubi.create.AllTags.AllBlockTags;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A programmable circuit board block: opens a GUI where players place/remove
 * redstone-link nodes (send/receive) on a scrollable grid and trace wires
 * between them. Nodes hook directly into Create's Redstone Link network.
 *
 * Like a button or lever, it can be attached to the floor, ceiling, or any wall face,
 * tracked via the same FACE + FACING property combo vanilla uses for those blocks.
 * Unlike buttons/levers it never requires a solid neighbor to stay attached (no falling
 * off / item loss if the block it's mounted against is removed).
 */
public class CircuitBoardBlock extends Block implements EntityBlock, IWrenchable {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<AttachFace> FACE = BlockStateProperties.ATTACH_FACE;

    private static final VoxelShape FLOOR_SHAPE = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 2.0D, 16.0D);
    private static final VoxelShape CEILING_SHAPE = Block.box(0.0D, 14.0D, 0.0D, 16.0D, 16.0D, 16.0D);
    private static final VoxelShape WALL_NORTH_SHAPE = Block.box(0.0D, 0.0D, 14.0D, 16.0D, 16.0D, 16.0D);
    private static final VoxelShape WALL_SOUTH_SHAPE = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 16.0D, 2.0D);
    private static final VoxelShape WALL_WEST_SHAPE = Block.box(14.0D, 0.0D, 0.0D, 16.0D, 16.0D, 16.0D);
    private static final VoxelShape WALL_EAST_SHAPE = Block.box(0.0D, 0.0D, 0.0D, 2.0D, 16.0D, 16.0D);

    public CircuitBoardBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(FACE, AttachFace.FLOOR));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos,
                            BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof CircuitBoardBlockEntity board) {
            board.stopPlayingSounds();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FACE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction clickedFace = context.getClickedFace();
        if (clickedFace == Direction.UP) {
            return this.defaultBlockState().setValue(FACE, AttachFace.FLOOR)
                    .setValue(FACING, context.getHorizontalDirection().getOpposite());
        } else if (clickedFace == Direction.DOWN) {
            return this.defaultBlockState().setValue(FACE, AttachFace.CEILING)
                    .setValue(FACING, context.getHorizontalDirection().getOpposite());
        } else {
            return this.defaultBlockState().setValue(FACE, AttachFace.WALL).setValue(FACING, clickedFace);
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACE)) {
            case FLOOR -> FLOOR_SHAPE;
            case CEILING -> CEILING_SHAPE;
            case WALL -> switch (state.getValue(FACING)) {
                case NORTH -> WALL_NORTH_SHAPE;
                case SOUTH -> WALL_SOUTH_SHAPE;
                case WEST -> WALL_WEST_SHAPE;
                case EAST -> WALL_EAST_SHAPE;
                default -> FLOOR_SHAPE;
            };
        };
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CircuitBoardBlockEntity(ModBlockEntities.CIRCUIT_BOARD.get(), pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return (lvl, pos, st, blockEntity) -> {
            if (blockEntity instanceof CircuitBoardBlockEntity board && board.tickStatefulGates()) {
                com.ehren.createcircuitboard.circuit.network.CircuitBoardNetworking.broadcastSync(board);
            }
        };
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        BlockEntity blockEntity = params.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        if (blockEntity instanceof CircuitBoardBlockEntity board) {
            for (ItemStack drop : drops) {
                if (drop.is(this.asItem())) {
                    board.saveToItem(drop, params.getLevel().registryAccess());
                }
            }
            if (board.isCovered()) {
                drops = new ArrayList<>(drops);
                drops.addAll(coverDrops(board));
            }
        }
        return drops;
    }

    /** The Circuit Cover itself plus whatever block was spent giving it its texture. */
    private static List<ItemStack> coverDrops(CircuitBoardBlockEntity board) {
        List<ItemStack> drops = new ArrayList<>(2);
        drops.add(new ItemStack(ModBlocks.CIRCUIT_COVER.get()));
        ItemStack material = board.getConsumedCoverMaterial();
        if (!material.isEmpty()) {
            drops.add(material.copy());
        }
        return drops;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.getBlockEntity(pos) instanceof CircuitBoardBlockEntity board) {
            if (board.isCovered()) {
                // Hidden behind a cover: the circuit keeps running, but is no longer editable.
                return InteractionResult.CONSUME;
            }
            if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
                com.ehren.createcircuitboard.circuit.network.CircuitBoardNetworking.openScreen(serverPlayer, board);
                return InteractionResult.SUCCESS;
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof CircuitBoardBlockEntity board)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        if (stack.is(ModBlocks.CIRCUIT_MONITOR.get())) {
            if (!level.isClientSide && player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
                CircuitMonitorItem.linkTo(stack, pos);
                com.ehren.createcircuitboard.circuit.network.CircuitBoardNetworking.openMonitorScreen(
                        serverPlayer, pos);
            }

            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // A covered board is opened up again with the wrench, which is handled by the wrench item
        // itself (see onWrenched), so this click must be allowed to fall through to it.
        if (board.isCovered() && stack.getItem() instanceof WrenchItem) {
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }

        if (!board.isCovered()) {
            if (stack.getItem() instanceof SimulatedSensorUnlockItem unlock) {
                if (level.isClientSide) {
                    return ItemInteractionResult.sidedSuccess(true);
                }
                if (board.unlockSimulatedSensor(unlock.kind())) {
                    if (player != null && !player.isCreative()) stack.shrink(1);
                    player.displayClientMessage(Component.translatable(
                            "item.createcircuitboard.sensor_unlock.applied"), true);
                    return ItemInteractionResult.SUCCESS;
                }
                return ItemInteractionResult.CONSUME;
            }
            if (stack.getItem() instanceof CircuitExtensionItem extension) {
                return applyExtension(board, extension, stack, level, pos, player);
            }
            if (!stack.is(ModBlocks.CIRCUIT_COVER.get())) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (!level.isClientSide) {
                board.installCover();
                level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 1.0F, 0.75F);
            }
            if (player != null && !player.isCreative()) {
                stack.shrink(1);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // Covered: behaves like one of Create's copycats, taking on the look of the block used on it.
        BlockState material = getAcceptedCoverMaterial(level, pos, stack);
        if (material == null || board.getCoverMaterial().is(material.getBlock())) {
            return ItemInteractionResult.CONSUME;
        }
        if (!level.isClientSide) {
            ItemStack previous = board.getConsumedCoverMaterial();
            if (!previous.isEmpty() && player != null && !player.isCreative()) {
                player.getInventory().placeItemBackInInventory(previous.copy());
            }
            board.setCoverMaterial(material, stack);
            level.playSound(null, pos, material.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 0.75F);
        }
        if (player != null && !player.isCreative()) {
            stack.shrink(1);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * Raises the board's node limit. Does nothing (and consumes nothing) if the board is already
     * unlimited, so a creative upgrade can't be wasted by a later regular one.
     */
    private static ItemInteractionResult applyExtension(CircuitBoardBlockEntity board, CircuitExtensionItem extension,
                                                        ItemStack stack, Level level, BlockPos pos, Player player) {
        if (level.isClientSide) {
            return ItemInteractionResult.sidedSuccess(true);
        }

        boolean applied = extension.isCreative() ? board.unlockUnlimitedNodes() : board.extendNodeCapacity();
        if (!applied) {
            if (player != null) {
                player.displayClientMessage(
                        Component.translatable("gui.createcircuitboard.circuit_board.already_unlimited"), true);
            }
            return ItemInteractionResult.CONSUME;
        }

        if (player != null) {
            player.displayClientMessage(Component.translatable("gui.createcircuitboard.circuit_board.limit_raised",
                    board.hasUnlimitedNodes() ? "\u221E" : String.valueOf(board.getNodeCapacity())), true);
            if (!player.isCreative()) {
                stack.shrink(1);
            }
        }
        level.playSound(null, pos, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.6F, 1.5F);
        return ItemInteractionResult.SUCCESS;
    }

    /**
     * Mirrors the rules Create's copycats use for deciding which blocks may be imitated: full cubes
     * only, no block entities or stairs, with its allow/deny tags honoured so covers accept exactly
     * the same palette players are already used to.
     */
    @Nullable
    private static BlockState getAcceptedCoverMaterial(Level level, BlockPos pos, ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem blockItem)) {
            return null;
        }
        Block block = blockItem.getBlock();
        if (block instanceof CircuitBoardBlock) {
            return null;
        }

        BlockState applied = block.defaultBlockState();
        if (AllBlockTags.COPYCAT_ALLOW.matches(block)) {
            return applied;
        }
        if (AllBlockTags.COPYCAT_DENY.matches(block) || block instanceof EntityBlock || block instanceof StairBlock) {
            return null;
        }

        VoxelShape shape = applied.getShape(level, pos);
        if (shape.isEmpty() || !shape.bounds().equals(Shapes.block().bounds())) {
            return null;
        }
        if (applied.getCollisionShape(level, pos).isEmpty()) {
            return null;
        }
        return applied;
    }

    /**
     * Wrenching works in two stages, mirroring how Create's copycats give their material back:
     * the first wrench strips an applied texture, and only a bare cover is taken off the board.
     * That way you can re-texture a cover without having to re-install it.
     */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (!(level.getBlockEntity(pos) instanceof CircuitBoardBlockEntity board) || !board.isCovered()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }

        Player player = context.getPlayer();
        boolean returnItems = player != null && !player.isCreative();

        if (board.hasCustomCoverMaterial()) {
            ItemStack material = board.getConsumedCoverMaterial();
            if (returnItems && !material.isEmpty()) {
                player.getInventory().placeItemBackInInventory(material.copy());
            }
            level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(board.getCoverMaterial()));
            board.clearCoverMaterial();
        } else {
            if (returnItems) {
                player.getInventory().placeItemBackInInventory(new ItemStack(ModBlocks.CIRCUIT_COVER.get()));
            }
            level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
            board.removeCover();
        }

        IWrenchable.playRemoveSound(level, pos);
        return InteractionResult.SUCCESS;
    }
}
