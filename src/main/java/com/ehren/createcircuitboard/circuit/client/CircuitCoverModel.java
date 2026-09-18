package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.circuit.CircuitCoverModelData;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.decoration.copycat.CopycatModel;
import com.simibubi.create.foundation.model.BakedModelHelper;
import com.simibubi.create.foundation.model.BakedQuadHelper;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders a circuit board that has a Circuit Cover installed as a plate of whatever material the
 * cover is imitating, in the same way Create's copycat blocks work.
 *
 * Extends Create's own {@link CopycatModel} so material handling and render-type selection stay
 * consistent with real copycats. The material's cube quads are cropped down to the board's own
 * collision shape, so a covered board keeps its thin-plate silhouette on any of the six faces it
 * can be mounted on. When no cover is installed the untouched board model is drawn.
 *
 * The board model is also drawn just inside the cover. Create's default copycat texture is a cutout
 * with see-through gaps, so without this you would look straight through the block; drawing the
 * board inside makes it read as genuinely sitting within the cover, and does the same for
 * see-through materials like glass.
 */
public class CircuitCoverModel extends CopycatModel {

    /**
     * How far the board is pulled inside the cover. Just enough to stop the two sets of coincident
     * faces from z-fighting, far too small to notice.
     */
    private static final double BOARD_INSET = 0.001D;

    public CircuitCoverModel(BakedModel originalModel) {
        super(originalModel);
    }

    private static boolean isCovered(ModelData data) {
        return data != null && Boolean.TRUE.equals(data.get(CircuitCoverModelData.COVERED));
    }

    @Override
    protected ModelData.Builder gatherModelData(ModelData.Builder builder, BlockAndTintGetter world, BlockPos pos,
                                                BlockState state, ModelData blockEntityData) {
        builder.with(CircuitCoverModelData.COVERED, isCovered(blockEntityData));

        BlockState material = blockEntityData == null ? null : blockEntityData.get(CircuitCoverModelData.MATERIAL);
        builder.with(MATERIAL_PROPERTY, material == null ? AllBlocks.COPYCAT_BASE.getDefaultState() : material);
        return builder;
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand) {
        // No model data available here (item/fallback rendering), so never attempt to draw a cover.
        return originalModel.getQuads(state, side, rand);
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand, ModelData data,
                                    RenderType renderType) {
        if (!isCovered(data)) {
            return originalModel.getQuads(state, side, rand, data, renderType);
        }

        BlockState material = getMaterial(data);
        List<BakedQuad> coverQuads = List.of();
        if (renderType == null
                || getModelOf(material).getRenderTypes(material, rand, ModelData.EMPTY).contains(renderType)) {
            coverQuads = getCroppedQuads(state, side, rand, material, ModelData.EMPTY, renderType);
        }

        List<BakedQuad> boardQuads = List.of();
        if (renderType == null || originalModel.getRenderTypes(state, rand, data).contains(renderType)) {
            boardQuads = insetQuads(originalModel.getQuads(state, side, rand, data, renderType), state);
        }

        if (boardQuads.isEmpty()) {
            return coverQuads;
        }
        if (coverQuads.isEmpty()) {
            return boardQuads;
        }
        List<BakedQuad> combined = new ArrayList<>(boardQuads.size() + coverQuads.size());
        combined.addAll(boardQuads);
        combined.addAll(coverQuads);
        return combined;
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
        ChunkRenderTypeSet boardTypes = super.getRenderTypes(state, rand, data);
        if (!isCovered(data)) {
            return boardTypes;
        }
        // Both the board inside and the cover around it have to get a chance to draw, and the two
        // can easily sit in different layers (a solid board inside a cutout or glass cover).
        BlockState material = getMaterial(data);
        ChunkRenderTypeSet materialTypes = getModelOf(material).getRenderTypes(material, rand, ModelData.EMPTY);
        return ChunkRenderTypeSet.union(boardTypes, materialTypes);
    }

    @Override
    public TextureAtlasSprite getParticleIcon(ModelData data) {
        if (!isCovered(data)) {
            return originalModel.getParticleIcon(data);
        }
        return super.getParticleIcon(data);
    }

    @Override
    protected List<BakedQuad> getCroppedQuads(BlockState state, Direction side, RandomSource rand, BlockState material,
                                              ModelData wrappedData, RenderType renderType) {
        List<BakedQuad> templateQuads = getModelOf(material).getQuads(material, side, rand, wrappedData, renderType);
        return cropQuads(templateQuads, plateBoundsOf(state));
    }

    /** Shrinks the board very slightly so it sits inside the cover rather than exactly on it. */
    private static List<BakedQuad> insetQuads(List<BakedQuad> quads, BlockState state) {
        return cropQuads(quads, plateBoundsOf(state).deflate(BOARD_INSET));
    }

    private static List<BakedQuad> cropQuads(List<BakedQuad> quads, AABB crop) {
        if (quads.isEmpty()) {
            return quads;
        }
        List<BakedQuad> cropped = new ArrayList<>(quads.size());
        for (BakedQuad quad : quads) {
            cropped.add(BakedQuadHelper.cloneWithCustomGeometry(quad,
                    BakedModelHelper.cropAndMove(quad.getVertices(), quad.getSprite(), crop, Vec3.ZERO)));
        }
        return cropped;
    }

    /**
     * The board's own shape, so the cover always lines up with it no matter which face it is
     * mounted on. Derived from the block's collision shape rather than hardcoded, so the two can
     * never drift apart.
     */
    private static AABB plateBoundsOf(BlockState state) {
        VoxelShape shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        return shape.isEmpty() ? new AABB(BlockPos.ZERO) : shape.bounds();
    }
}
