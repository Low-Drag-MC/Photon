package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.light.LightSink;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.LightGlsl;
import com.lowdragmc.photon.client.vfx.compiler.OutputGlsl;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.*;

/** One output of a playing effect that lights the world or takes its sight. What the GPU lists comes back a few frames later. */
public final class VFXOutputLights implements VFXScheduler.FrameWork, AutoCloseable {
    private static final OutputGlsl.Variant VARIANT = new OutputGlsl.Variant(0, false, false);
    /** Seconds a light goes on flying without news of its particle. */
    private static final double LONGEST_GUESS = 0.25;

    private final VFXInstance instance;
    private final int systemIndex;
    private final VFXProgram.SystemProgram system;
    private final CompiledVFX.Output output;
    private final LightGlsl.Settings settings;
    private final Buffers buffers = new Buffers();
    private boolean requested;
    @Nullable
    private ByteBuffer lights;
    private final Vector3d origin = new Vector3d();
    private double asOf;
    private boolean closed;

    private static final class Buffers implements AutoCloseable {
        @Nullable
        private GpuBuffer lights;

        @Override
        public void close() {
            if (lights != null) lights.close();
            lights = null;
        }
    }

    public VFXOutputLights(VFXInstance instance, int systemIndex, CompiledVFX.Output output) {
        this.instance = instance;
        this.systemIndex = systemIndex;
        this.system = instance.program().systems().get(systemIndex);
        this.output = output;
        this.settings = Objects.requireNonNull(output.light());
        AutoCloseCleaner.registerRenderThread(this, buffers);
    }

    public void preload() {
        system.prepareOutput(output, VARIANT);
    }

    public void request() {
        if (requested) return;
        requested = true;
        VFXScheduler.afterSteps(this);
    }

    @Override
    public VFXInstance instance() {
        return instance;
    }

    @Override
    @Nullable
    public VFXInstance.SystemState owner() {
        return instance.systems().isEmpty() ? null : instance.systems().get(systemIndex);
    }

    @Override
    public void failed() {
        requested = false;
        lights = null;
    }

    @Override
    public void record(CommandList commands, VFXScheduler.Recorder recorder) {
        requested = false;
        if (closed || !recorder.hasParticles(instance)) return;
        var state = instance.systems().get(systemIndex);
        if (state.isResting()) {
            lights = null;
            return;
        }
        var kernel = system.output(output, VARIANT);
        var pose = instance.latestPose();
        if (kernel == null || pose == null) return;
        if (buffers.lights == null) {
            buffers.lights = Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx lights", settings.bytes());
        }
        commands.fill(buffers.lights.slice(0, 16), 0);
        var dispatch = recorder.bindOutput(instance, state, kernel, output.kernel());
        if (dispatch == null) return;
        dispatch.storage(ATTRIBUTES, state.attributes().all(), GpuAccess.READ)
                .storage(LISTS, state.lists().all(), GpuAccess.READ)
                .storage(STATE, state.state().all(), GpuAccess.READ)
                .storage(DRAW_ARGUMENTS, buffers.lights.all(), GpuAccess.READ_WRITE)
                .dispatchIndirect(state.groups());
        double clock = instance.clock();
        var from = new Vector3d(pose.origin());
        commands.readback(buffers.lights.all(), data -> {
            // what was asked for before a restart
            if (closed || clock > instance.clock()) return;
            if (lights == null) lights = ByteBuffer.allocateDirect((int) settings.bytes()).order(ByteOrder.nativeOrder());
            lights.clear().put(data.duplicate().order(ByteOrder.nativeOrder())).clear();
            origin.set(from);
            asOf = clock;
        });
    }

    public void submit(LightSink sink) {
        if (lights == null || asOf > instance.clock()) return;
        float late = (float) Math.min(instance.clock() - asOf, LONGEST_GUESS);
        for (int i = 0, count = LightGlsl.count(lights, settings); i < count; i++) {
            LightGlsl.read(lights, i, settings, origin, late, sink.next());
        }
    }

    /** For an output that is haze. */
    public void submit(Consumer<WorldHaze.Haze> sink) {
        if (lights == null || asOf > instance.clock()) return;
        float late = (float) Math.min(instance.clock() - asOf, LONGEST_GUESS);
        for (int i = 0, count = LightGlsl.count(lights, settings); i < count; i++) sink.accept(LightGlsl.readHaze(lights, i, origin, late));
    }

    @Override
    public void close() {
        closed = true;
        lights = null;
        buffers.close();
    }
}
