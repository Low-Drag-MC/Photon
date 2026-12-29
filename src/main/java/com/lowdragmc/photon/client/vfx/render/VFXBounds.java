package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.OutputGlsl;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.*;

/** How far what an effect draws reaches. The GPU finds out, and it is known a few frames later. */
public final class VFXBounds implements VFXScheduler.FrameWork, AutoCloseable {
    private static final int REACH = 8;
    private static final int LOW = 16;
    private static final int HIGH = 28;
    private static final int BYTES = 40;

    /** Of one output; in its own space, or along the world's axes from the origin of the pose. */
    private record Extent(VFXSpace space, VFXPose pose, Vector3f low, Vector3f high) {
        boolean isEmpty() {
            return low.x > high.x;
        }

        /** How far it is likely to have got by the time the next one is known. */
        Extent grownSince(@Nullable Extent before) {
            if (before == null || before.isEmpty() || isEmpty()) return this;
            var past = space == VFXSpace.LOCAL ? new Vector3f() : VFXPose.offset(before.pose.origin(), pose.origin());
            return new Extent(space, pose, new Vector3f(low).mul(2).sub(new Vector3f(before.low).add(past)).min(low),
                    new Vector3f(high).mul(2).sub(new Vector3f(before.high).add(past)).max(high));
        }

        /** @param now where the effect is; its own space has come along since */
        AABB box(VFXPose now) {
            if (space == VFXSpace.WORLD) return box(new Matrix4f(), pose.origin());
            return box(now.localToWorld(), now.origin());
        }

        private AABB box(Matrix4f matrix, Vector3d origin) {
            var from = new Vector3f();
            var to = new Vector3f();
            matrix.transformAab(low, high, from, to);
            return new AABB(from.x, from.y, from.z, to.x, to.y, to.z).move(origin.x, origin.y, origin.z);
        }
    }

    private static final class Buffers implements AutoCloseable {
        private final List<GpuBuffer> each = new ArrayList<>();

        @Override
        public void close() {
            each.forEach(GpuBuffer::close);
            each.clear();
        }
    }

    private final VFXInstance instance;
    private final Supplier<List<? extends Measured>> draws;
    private final Supplier<List<VFXOutputSmoke>> smokes;
    private final Consumer<AABB> measured;
    private final Buffers buffers = new Buffers();
    private boolean waiting;
    private boolean closed;
    private List<Extent> latest = List.of();
    private List<Extent> expected = List.of();

    /** @param measured told of each new box, from the middle of the effect as it was then */
    public VFXBounds(VFXInstance instance, Supplier<List<? extends Measured>> draws, Supplier<List<VFXOutputSmoke>> smokes, Consumer<AABB> measured) {
        this.instance = instance;
        this.draws = draws;
        this.smokes = smokes;
        this.measured = measured;
        AutoCloseCleaner.registerRenderThread(this, buffers);
    }

    /** Asks for the coming step, unless it still waits for an answer. */
    public void request() {
        if (waiting || closed) return;
        waiting = true;
        VFXScheduler.afterSteps(this);
    }

    /** Around everything as far as known, for an effect that is at {@code now}. Null while nothing is there. */
    @Nullable
    public AABB box(VFXPose now) {
        AABB box = null;
        for (var extent : expected) {
            if (extent.isEmpty()) continue;
            box = around(box, extent.box(now));
        }
        return withSmoke(box, now);
    }

    private static AABB around(@Nullable AABB box, AABB other) {
        return box == null ? other : box.minmax(other);
    }

    @Nullable
    private AABB withSmoke(@Nullable AABB box, VFXPose now) {
        for (var smoke : smokes.get()) {
            var grid = smoke.grid();
            var own = grid == null ? null : grid.box(now);
            if (own != null) box = around(box, own);
        }
        return box;
    }

    @Override
    public VFXInstance instance() {
        return instance;
    }

    @Override
    public void failed() {
        waiting = false;
    }

    @Override
    public void record(CommandList commands, VFXScheduler.Recorder recorder) {
        var pose = instance.latestPose();
        if (closed || pose == null || !recorder.hasParticles(instance)) {
            waiting = false;
            return;
        }
        double clock = instance.clock();
        var all = List.copyOf(draws.get());
        var extents = new Extent[all.size()];
        for (var draw : all) draw.system().bounds(draw.output());
        if (!all.stream().allMatch(draw -> draw.system().isBuilt())) {
            waiting = false;
            return;
        }
        int[] missing = {0};
        for (int i = 0; i < extents.length; i++) {
            int at = i;
            var draw = all.get(i);
            var space = draw.system().system().space();
            extents[i] = new Extent(space, pose, new Vector3f(1), new Vector3f(-1));
            if (draw.state().isResting()) continue;
            var kernel = draw.system().bounds(draw.output());
            var dispatch = kernel == null ? null : recorder.bindOutput(instance, draw.state(), kernel, draw.output().kernel());
            if (dispatch == null) continue;
            if (buffers.each.size() == missing[0]) {
                buffers.each.add(Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx bounds", BYTES));
            }
            var buffer = buffers.each.get(missing[0]++);
            commands.upload(buffer.all(), nothing(reach(draw)));
            dispatch.storage(ATTRIBUTES, draw.state().attributes().all(), GpuAccess.READ)
                    .storage(LISTS, draw.state().lists().all(), GpuAccess.READ)
                    .storage(STATE, draw.state().state().all(), GpuAccess.READ)
                    .storage(DRAW_ARGUMENTS, buffer.all(), GpuAccess.READ_WRITE)
                    .dispatchIndirect(draw.state().groups());
            commands.readback(buffer.all(), data -> {
                extents[at] = new Extent(space, pose, vector(data, LOW), vector(data, HIGH));
                if (--missing[0] == 0) receive(List.of(extents), pose, clock);
            });
        }
        if (missing[0] == 0) receive(List.of(extents), pose, clock);
    }

    private void receive(List<Extent> extents, VFXPose pose, double clock) {
        waiting = false;
        // what was asked for before a restart
        if (closed || clock > instance.clock()) return;
        boolean alike = latest.size() == extents.size();
        var grown = new ArrayList<Extent>();
        for (int i = 0; i < extents.size(); i++) grown.add(extents.get(i).grownSince(alike ? latest.get(i) : null));
        latest = extents;
        expected = grown;
        AABB box = null;
        for (var extent : extents) {
            if (!extent.isEmpty()) box = around(box, extent.box(pose));
        }
        measure(withSmoke(box, pose), pose);
    }

    private void measure(@Nullable AABB box, VFXPose pose) {
        if (box == null) return;
        var at = pose.localToWorld().getTranslation(new Vector3f());
        var origin = pose.origin();
        measured.accept(box.move(-origin.x - at.x, -origin.y - at.y, -origin.z - at.z));
    }

    /** What it knew is about an effect that starts over. */
    public void clear() {
        latest = List.of();
        expected = List.of();
    }

    private static float reach(Measured draw) {
        if (draw.output().pieces()) return VFXOutputPart.HALF_DIAGONAL + draw.renderer().getModelPivot().length();
        if (draw.output().shape() != CompiledVFX.Shape.MESH) return VFXOutputPart.HALF_DIAGONAL;
        var model = draw.renderer().getModelSource();
        var several = model.asMultiMesh();
        float reach = several == null ? VFXOutputPart.meshReach(model) : 0;
        for (int i = 0; several != null && i < several.meshCount(); i++) {
            reach = Math.max(reach, VFXOutputPart.meshReach(several.meshAt(i)));
        }
        return reach + draw.renderer().getModelPivot().length();
    }

    private static ByteBuffer nothing(float reach) {
        var data = ByteBuffer.allocateDirect(BYTES).order(ByteOrder.nativeOrder());
        data.putFloat(REACH, reach);
        for (int i = 0; i < 3; i++) {
            data.putInt(LOW + i * 4, Integer.MAX_VALUE);
            data.putInt(HIGH + i * 4, Integer.MIN_VALUE);
        }
        return data;
    }

    private static Vector3f vector(ByteBuffer data, int at) {
        // no particle has touched it: the whole numbers mean no float
        if (data.getInt(LOW) == Integer.MAX_VALUE) return new Vector3f(at == LOW ? 1 : -1);
        return new Vector3f(OutputGlsl.unordered(data.getInt(at)), OutputGlsl.unordered(data.getInt(at + 4)), OutputGlsl.unordered(data.getInt(at + 8)));
    }

    @Override
    public void close() {
        closed = true;
        buffers.close();
    }
}
