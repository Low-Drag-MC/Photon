package com.lowdragmc.photon.client.vfx.data.world;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.photon.client.collision.CollisionWorld;
import com.lowdragmc.photon.client.collision.SectionSnapshot;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import java.util.Arrays;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;

/** Collision shapes and fluids of the blocks around. What kernels can do with them is in {@code vfx/blocks.glsl}. */
public final class BlockData extends SectionData {
    public static final BlockData INSTANCE = new BlockData();

    // a word of the field, as blocks.glsl takes it apart
    private static final int SHAPE_MASK = 0xFFFFF;
    private static final int HEIGHT_SHIFT = 20;
    private static final int KIND_SHIFT = 24;
    /** Fluid levels are ninths of a block. */
    private static final int FULL_HEIGHT = 9;
    private static final int WATER = 1, LAVA = 2, OTHER = 3;

    private BlockData() {
    }

    public static ShaderExpr toWindow(ShaderExpr world) {
        return new ShaderExpr("(" + world + " + pd_blocksOffset)", GlslType.VEC3);
    }

    @Override
    protected String name() {
        return "blocks";
    }

    @Override
    protected SectionField field() {
        return Field.INSTANCE;
    }

    @Override
    public int storages() {
        return super.storages() + 1;
    }

    @Override
    protected String functions(Slots slots) {
        return "layout(std430, binding = " + (slots.storage() + super.storages()) + ") readonly buffer PD_Shapes { uint pd_shapes[]; };\n"
                + "#moj_import <photon:vfx/blocks.glsl>\n";
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        super.prepare(round, context, commands);
        BlockShapeTable.get().upload(commands);
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        super.bind(context, commands, kernel, slots);
        kernel.storage(slots.storage() + super.storages(), BlockShapeTable.get().buffer(), GpuAccess.READ);
    }

    private enum Field implements SectionField {
        INSTANCE;

        /** Its own blocks, those a tall one may reach up from, and those that may continue a fluid. */
        private record Stamp(@Nullable SectionSnapshot own, @Nullable SectionSnapshot below, @Nullable SectionSnapshot above) {
        }

        @Override
        public int words() {
            return 4096;
        }

        @Override
        public long version(Level level) {
            // now and then it is asked for all of them anyway, which keeps the collision world from dropping them
            return ((long) CollisionWorld.of(level).version() << 32) + (level.getGameTime() / 200 & 0xFFFFFFFFL);
        }

        @Override
        public Object stamp(Level level, int x, int y, int z) {
            var world = CollisionWorld.of(level);
            var own = world.section(x, y, z);
            var below = world.section(x, y - 1, z);
            return new Stamp(own, below != null && below.anyLarge ? below : null,
                    own != null && own.anyFluid ? world.section(x, y + 1, z) : null);
        }

        @Override
        public void fill(Level level, int x, int y, int z, int[] target) {
            var stamp = (Stamp) stamp(level, x, y, z);
            Arrays.fill(target, 0);
            if (stamp.own != null && stamp.own.palette.length > 0) fillOwn(stamp.own, stamp.above, target);
            var shapes = BlockShapeTable.get();
            for (int cell = 0; cell < 4096; cell++) {
                // a fence stands into the block above it
                var from = cell >= 256 ? stamp.own : stamp.below;
                if (from == null || !from.anyLarge) continue;
                int under = cell >= 256 ? cell - 256 : cell + 4096 - 256;
                int index = from.paletteIndex(under);
                var shape = from.shapes[index];
                if (!shape.large) continue;
                var reaching = BlockShapeTable.clip(shape.dynamic ? from.dynamicBoxes(under) : shape.boxes, 1);
                if (reaching.length == 0) continue;
                target[cell] = target[cell] & ~SHAPE_MASK | shapes.join(target[cell] & SHAPE_MASK, reaching);
            }
        }

        private static void fillOwn(SectionSnapshot own, @Nullable SectionSnapshot above, int[] target) {
            var shapes = BlockShapeTable.get();
            var words = new int[own.palette.length];
            for (int i = 0; i < words.length; i++) {
                var shape = own.shapes[i];
                words[i] = shape.dynamic ? 0 : shapes.of(shape);
            }
            for (int cell = 0; cell < 4096; cell++) {
                int index = own.paletteIndex(cell);
                int word = own.shapes[index].dynamic ? shapes.of(BlockShapeTable.clip(own.dynamicBoxes(cell), 0)) : words[index];
                var fluid = own.palette[index].getFluidState();
                if (!fluid.isEmpty()) word |= fluid(fluid, fluidAbove(own, above, cell));
                target[cell] = word;
            }
        }

        private static int fluid(FluidState fluid, @Nullable FluidState above) {
            boolean covered = above != null && above.getType().isSame(fluid.getType());
            int height = covered ? FULL_HEIGHT : Mth.clamp(Math.round(fluid.getOwnHeight() * FULL_HEIGHT), 1, FULL_HEIGHT);
            int kind = fluid.is(FluidTags.WATER) ? WATER : fluid.is(FluidTags.LAVA) ? LAVA : OTHER;
            return height << HEIGHT_SHIFT | kind << KIND_SHIFT;
        }

        @Nullable
        private static FluidState fluidAbove(SectionSnapshot own, @Nullable SectionSnapshot above, int cell) {
            var from = cell < 4096 - 256 ? own : above;
            if (from == null || from.palette.length == 0) return null;
            return from.palette[from.paletteIndex(cell + 256 & 4095)].getFluidState();
        }
    }
}
