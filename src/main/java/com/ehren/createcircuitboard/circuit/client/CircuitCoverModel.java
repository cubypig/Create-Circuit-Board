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
 * Extends Create's own {@link CopycatModel} so material handling, emissive lighting and render-type
 * selection stay consistent with real copycats. The material's cube quads are cropped down to the
 * board's own collision shape, so a covered board keeps its thin-plate silhouette on any of the six
 * faces it can be mounted on. When no cover is installed the untouched board model is drawn.
 */
public class CircuitCoverModel extends CopycatModel {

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
        return super.getQuads(state, side, rand, data, renderType);
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
        if (!isCovered(data)) {
            return super.getRenderTypes(state, rand, data);
        }
        // Draw in the material's render layers instead of the board's, so covers made of glass,
        // leaves and similar cutout blocks still show up.
        BlockState material = getMaterial(data);
        return getModelOf(material).getRenderTypes(material, rand, ModelData.EMPTY);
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
        AABB crop = plateBoundsOf(state);

        List<BakedQuad> quads = new ArrayList<>(templateQuads.size());
        for (BakedQuad quad : templateQuads) {
            quads.add(BakedQuadHelper.cloneWithCustomGeometry(quad,
                    BakedModelHelper.cropAndMove(quad.getVertices(), quad.getSprite(), crop, Vec3.ZERO)));
        }
        return quads;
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
