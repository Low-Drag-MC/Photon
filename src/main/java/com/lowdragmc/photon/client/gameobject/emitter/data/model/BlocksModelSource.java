package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.photon.Photon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector3i;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Blocks as they stand in the world, without the faces between them. Fluids, chests and whatever else has a renderer of its own are not among them.
 */
@OnlyIn(Dist.CLIENT)
@LDLRegisterClient(name = "blocks", registry = "photon:model_source")
public final class BlocksModelSource implements IModelSource {
    public enum From {
        Block,
        /** Those around the effect when it begins. */
        World
    }

    /** Blocks along a side. */
    private static final int MOST = 48;

    private record BlockKey(BlockState block) {
    }

    @Configurable(name = "BlocksModelSource.from", tips = "photon.model_source.blocks.from.tips")
    private From from = From.Block;
    @Configurable(name = "BlocksModelSource.block", tips = "photon.model_source.blocks.block.tips")
    private BlockState block = Blocks.STONE.defaultBlockState();
    @Configurable(name = "BlocksModelSource.size", tips = "photon.model_source.blocks.size.tips")
    private Vector3i size = new Vector3i(3, 3, 3);
    @Configurable(name = "BlocksModelSource.offset", tips = "photon.model_source.blocks.offset.tips")
    private Vector3i offset = new Vector3i();
    @Configurable(name = "BlocksModelSource.away", tips = "photon.model_source.blocks.away.tips")
    private Vector3i away = new Vector3i();

    public BlocksModelSource() {
    }

    public BlocksModelSource(BlockState block) {
        this.block = block;
    }

    /** Those of a box in the world. It stands on the block the effect is in, moved by {@code offset}. */
    public BlocksModelSource(Vector3i size, Vector3i offset) {
        this.from = From.World;
        this.size = new Vector3i(size);
        this.offset = new Vector3i(offset);
    }

    /** Takes them from another place, as if the effect were that far away: to show it here. */
    public BlocksModelSource setAway(Vector3i away) {
        this.away = new Vector3i(away);
        return this;
    }

    @Override
    public PhotonMesh getMesh() {
        return PhotonMeshCache.INSTANCE.get(new BlockKey(block), any -> Minecraft.getInstance().getOverlay() != null ? null
                : mesh(new Those(Map.of(BlockPos.ZERO, block)), List.of(BlockPos.ZERO), new Matrix4f().translation(-0.5f, -0.5f, -0.5f)));
    }

    @Override
    public IModelSource taken(Moment moment) {
        if (from != From.World || moment.level() == null) return this;
        var place = moment.place();
        var box = new Vector3i(size).min(new Vector3i(MOST));
        var foot = BlockPos.containing(place.x, place.y, place.z).offset(offset.x + away.x, offset.y + away.y, offset.z + away.z).offset(-(box.x - 1) / 2, 0, -(box.z - 1) / 2);
        var all = new ArrayList<BlockPos>();
        if (box.x > 0 && box.y > 0 && box.z > 0) {
            BlockPos.betweenClosed(foot, foot.offset(box.x - 1, box.y - 1, box.z - 1)).forEach(at -> all.add(at.immutable()));
        }
        return new TakenMeshSource(mesh(moment.level(), all, moment.toLocal(new Vector3d(-away.x, -away.y, -away.z))), true);
    }

    private record Those(Map<BlockPos, BlockState> blocks) implements BlockGetter {
        @Override
        @Nullable
        public BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public int getHeight() {
            return 384;
        }

        @Override
        public int getMinBuildHeight() {
            return -64;
        }
    }

    private static PhotonMesh mesh(BlockGetter level, List<BlockPos> all, Matrix4f place) {
        var builder = new PhotonMesh.Builder();
        var chosen = new Those(new HashMap<>());
        for (var at : all) {
            var state = level.getBlockState(at);
            if (state.getRenderShape() == RenderShape.MODEL) chosen.blocks.put(at, state);
        }
        var turn = place.normal(new Matrix3f());
        var random = RandomSource.create();
        for (var at : all) {
            var state = chosen.getBlockState(at);
            if (state.isAir()) continue;
            var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
            var moved = state.getOffset(level, at);
            var corner = new Vector3f((float) (at.getX() + moved.x), (float) (at.getY() + moved.y), (float) (at.getZ() + moved.z));
            for (int side = -1; side < 6; side++) {
                var direction = side < 0 ? null : Direction.from3DDataValue(side);
                if (direction != null && isHidden(chosen, at, direction) && isHidden(chosen, at.relative(direction), direction.getOpposite())) continue;
                random.setSeed(state.getSeed(at));
                for (var quad : model.getQuads(state, direction, random, ModelData.EMPTY, null)) add(builder, quad, corner, place, turn);
            }
        }
        return builder.build();
    }

    /** Of a slab next to a whole block only one side is, and then both stay: each is closed by itself. */
    private static boolean isHidden(BlockGetter level, BlockPos at, Direction side) {
        return !Block.shouldRenderFace(level.getBlockState(at), level, at, side, at.relative(side));
    }

    private static void add(PhotonMesh.Builder builder, BakedQuad quad, Vector3f corner, Matrix4f place, Matrix3f turn) {
        var alone = PhotonMesh.fromBakedQuads(List.of(Pair.of(quad, 1f)));
        if (alone.vertexCount() < 4) return;
        var corners = new float[4][];
        var p = new Vector3f();
        for (int v = 0; v < 4; v++) {
            int g = PhotonMesh.geometryOffset(v), a = PhotonMesh.attributeOffset(v);
            place.transformPosition(p.set(alone.geometry()[g], alone.geometry()[g + 1], alone.geometry()[g + 2]).add(0.5f, 0.5f, 0.5f).add(corner));
            var n = turn.transform(new Vector3f(alone.geometry()[g + 3], alone.geometry()[g + 4], alone.geometry()[g + 5])).normalize();
            corners[v] = new float[]{p.x, p.y, p.z, alone.attributes()[a], alone.attributes()[a + 1], n.x, n.y, n.z};
        }
        var sprite = quad.getSprite();
        builder.quad(corners[0], corners[1], corners[2], corners[3], 1).sprite(sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1());
    }

    /** What was saved, without a block that there is not. */
    static CompoundTag known(CompoundTag tag) {
        if (!tag.contains("block") || BlockState.CODEC.parse(NbtOps.INSTANCE, tag.get("block")).result().isPresent()) return tag;
        Photon.LOGGER.warn("There is no block {}", tag.get("block"));
        var known = tag.copy();
        known.remove("block");
        return known;
    }

    /** One whose mod is gone stays what it is to begin with, or the whole effect would not load. */
    @Override
    public void deserializeNBT(HolderLookup.@NotNull Provider provider, CompoundTag tag) {
        IModelSource.super.deserializeNBT(provider, known(tag));
    }

    @Override
    public boolean hasAtlasUV() {
        return true;
    }

    @Override
    public void invalidate() {
        PhotonMeshCache.INSTANCE.invalidate(new BlockKey(block));
    }

    @Override
    public IModelSource copy() {
        var copy = new BlocksModelSource(size, offset);
        copy.from = from;
        copy.block = block;
        copy.away = new Vector3i(away);
        return copy;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof BlocksModelSource other && from == other.from && block == other.block && size.equals(other.size) && offset.equals(other.offset) && away.equals(other.away);
    }

    @Override
    public int hashCode() {
        return Objects.hash(from, block, size, offset, away);
    }
}
