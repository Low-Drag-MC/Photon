package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.gl.GlDevice;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.DropGlsl;
import com.lowdragmc.photon.client.vfx.compiler.OutputGlsl;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.liquid.LiquidGrid;
import com.lowdragmc.photon.client.vfx.liquid.LiquidLook;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;
import java.util.function.Function;
import net.minecraft.client.Camera;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.*;

/** One liquid output of one playing effect: a kernel lists its drops, {@link LiquidPass} makes a surface of them. */
public final class VFXOutputLiquid implements IParticle, VFXScheduler.FrameWork, Measured, AutoCloseable {
    private static final OutputGlsl.Variant VARIANT = new OutputGlsl.Variant(0, false, false);
    /** The corners of a rectangle, once for each drop. */
    private static final int[] ARGUMENTS = {4, 0, 0, 0};

    private static final class Buffers implements AutoCloseable {
        @Nullable
        private GpuBuffer drops, arguments;

        @Override
        public void close() {
            if (drops != null) drops.close();
            if (arguments != null) arguments.close();
            drops = null;
            arguments = null;
        }
    }

    private final VFXInstance instance;
    private final int systemIndex;
    private final CompiledVFX.Output output;
    private final VFXOutputSetting.Runtime renderer;
    private final LiquidPass pass;
    private final Emitter owner;
    private final Buffers buffers = new Buffers();
    private final Matrix4f clip = new Matrix4f();
    @Nullable
    private ObjectFrame frame;
    private boolean ready;

    public VFXOutputLiquid(VFXInstance instance, int systemIndex, CompiledVFX.Output output, VFXOutputSetting.Runtime renderer, Emitter owner) {
        this.instance = instance;
        this.systemIndex = systemIndex;
        this.output = output;
        this.renderer = renderer;
        this.pass = new LiquidPass(renderer, system().liquid(output).seesThrough());
        this.owner = owner;
        system().prepareOutput(output, VARIANT);
        AutoCloseCleaner.registerRenderThread(this, buffers);
    }

    @Override
    public CompiledVFX.Output output() {
        return output;
    }

    @Override
    public VFXOutputSetting.Runtime renderer() {
        return renderer;
    }

    @Override
    public VFXProgram.SystemProgram system() {
        return instance.program().systems().get(systemIndex);
    }

    @Override
    public VFXInstance.SystemState state() {
        return instance.systems().get(systemIndex);
    }

    @Override
    public VFXInstance instance() {
        return instance;
    }

    @Override
    @Nullable
    public VFXInstance.SystemState owner() {
        return instance.systems().isEmpty() ? null : state();
    }

    LiquidLook look() {
        return system().liquid(output).of(instance);
    }

    public void preload() {
        system().requireOutput(output, VARIANT);
    }

    public void frame(ObjectFrame frame) {
        this.frame = frame;
    }

    @Nullable
    ObjectFrame frame() {
        return frame;
    }

    /** What its drops are smoothed by, in blocks. */
    float reach() {
        var liquid = system().liquid();
        float own = liquid == null ? 0.1f : LiquidGrid.spacing(system().system().space(), liquid);
        var scale = Objects.requireNonNull(frame).scale();
        return own * DropGlsl.REACH * (system().system().space() == VFXSpace.LOCAL ? Math.max(scale.x, Math.max(scale.y, scale.z)) : 1);
    }

    double distance(Camera camera) {
        var pose = Objects.requireNonNull(frame).pose();
        return VFXScheduler.toCamera(VFXSpace.LOCAL, pose, camera.getPosition()).getTranslation(new Vector3f()).length();
    }

    @Nullable
    Level level() {
        return instance.host().level();
    }

    /** Asks for its drops as the current matrices see them. */
    void request() {
        ready = false;
        clip.set(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix());
        VFXScheduler.afterSteps(this);
    }

    boolean isReady() {
        return ready;
    }

    /** What the last frame drew, one after the other as {@link DropGlsl} writes them. Null when it drew nothing. */
    @Nullable
    public GpuBuffer drops() {
        return ready ? buffers.drops : null;
    }

    int dropBuffer() {
        return GlDevice.idOf(Objects.requireNonNull(buffers.drops));
    }

    int argumentBuffer() {
        return GlDevice.idOf(Objects.requireNonNull(buffers.arguments));
    }

    @Override
    public void failed() {
        ready = false;
    }

    @Override
    public void record(CommandList commands, VFXScheduler.Recorder recorder) {
        if (frame == null || !recorder.hasParticles(instance) || state().isResting()) return;
        var kernel = system().output(output, VARIANT);
        var dispatch = kernel == null ? null : recorder.bindOutput(instance, state(), kernel, output.kernel());
        if (dispatch == null) return;
        var device = Objects.requireNonNull(GpuDevice.get());
        if (buffers.drops == null) buffers.drops = device.createBuffer("vfx liquid drops", 4L * DropGlsl.WORDS * system().system().capacity());
        if (buffers.arguments == null) {
            buffers.arguments = device.createBuffer("vfx liquid arguments", 4L * ARGUMENTS.length);
            var data = ByteBuffer.allocateDirect(4 * ARGUMENTS.length).order(ByteOrder.nativeOrder());
            for (int i = 0; i < ARGUMENTS.length; i++) data.putInt(4 * i, ARGUMENTS[i]);
            commands.upload(buffers.arguments.all(), data);
        }
        var frame = this.frame;
        var camera = Objects.requireNonNull(recorder.camera());
        var eye = new Eye(camera.getPosition(), camera.rotation());
        dispatch.uniform(VIEW_BINDING, commands.uniforms(VIEW.size(), (buffer, base) -> VFXOutputPart.writeView(buffer, base, eye, this, frame, clip)))
                .storage(ATTRIBUTES, state().attributes().all(), GpuAccess.READ)
                .storage(LISTS, state().lists().all(), GpuAccess.READ)
                .storage(STATE, state().state().all(), GpuAccess.READ)
                .storage(INSTANCES, buffers.drops.all(), GpuAccess.WRITE)
                .storage(DRAW_ARGUMENTS, buffers.arguments.all(), GpuAccess.READ_WRITE)
                .dispatchIndirect(state().groups());
        ready = true;
    }

    @Override
    public void close() {
        ready = false;
        buffers.close();
    }

    @Override
    public PhotonFXRenderPass getRenderType() {
        return pass;
    }

    @Override
    public RandomSource getRandomSource() {
        return owner.getRandomSource();
    }

    @Override
    public boolean isRemoved() {
        return false;
    }

    @Override
    public float getT() {
        return owner.getT();
    }

    @Override
    public float getT(float partialTicks) {
        return owner.getT(partialTicks);
    }

    @Override
    public float getMemRandom(Object object) {
        return owner.getMemRandom(object);
    }

    @Override
    public float getMemRandom(Object object, Function<RandomSource, Float> randomFunc) {
        return owner.getMemRandom(object, randomFunc);
    }

    @Override
    public void updateTick(float dt) {
    }
}
