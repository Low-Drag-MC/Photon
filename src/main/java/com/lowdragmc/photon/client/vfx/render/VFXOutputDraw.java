package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MeshPieces;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.OutputGlsl;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * One output of one playing effect. In a frame that shows it, kernels turn the living particles into instances for the
 * materials at hand, sorted and culled if need be, and leave the count for the draw where the GPU finds it.
 */
public final class VFXOutputDraw implements IParticle, Measured, AutoCloseable {
    private final VFXInstance instance;
    private final int systemIndex;
    private final CompiledVFX.Output output;
    private final VFXOutputSetting.Runtime renderer;
    private final VFXOutputPass pass;
    private final Emitter owner;
    /** One, or one for each of several meshes. */
    private final List<VFXOutputPart> parts = new ArrayList<>();
    private int asked;

    /** The light it is drawn for; null when that is the camera. */
    @Nullable
    private Eye eye;
    @Nullable
    private Supplier<ObjectFrame> frame;
    private final Matrix4f clip = new Matrix4f();

    /** @param owner answers for its age and randomness where the pipeline asks a particle */
    public VFXOutputDraw(VFXInstance instance, int systemIndex, CompiledVFX.Output output,
                         VFXOutputSetting.Runtime renderer, Emitter owner) {
        this.instance = instance;
        this.systemIndex = systemIndex;
        this.output = output;
        this.renderer = renderer;
        this.pass = new VFXOutputPass(renderer, output);
        this.owner = owner;
        settleModel();
    }

    private void settleModel() {
        renderer.give(output.mesh() == null ? null : MeshValue.of(output.mesh(), instance));
    }

    @Override
    public CompiledVFX.Output output() {
        return output;
    }

    @Override
    public VFXOutputSetting.Runtime renderer() {
        return renderer;
    }

    public VFXOutputPass pass() {
        return pass;
    }

    @Override
    public VFXInstance instance() {
        return instance;
    }

    @Override
    public VFXProgram.SystemProgram system() {
        return instance.program().systems().get(systemIndex);
    }

    @Override
    public VFXInstance.SystemState state() {
        return instance.systems().get(systemIndex);
    }

    /** What the coming frame shows; before the draw is queued. */
    public void frame(ObjectFrame frame) {
        this.frame = () -> frame;
    }

    /** The same as a light sees it: all of it there is, and what faces the camera faces the light. */
    void light(Eye eye, Supplier<ObjectFrame> frame) {
        this.eye = eye;
        this.frame = frame;
    }

    @Nullable
    Eye eye() {
        return eye;
    }

    @Nullable
    ObjectFrame frame() {
        return frame == null ? null : frame.get();
    }

    Matrix4f clip() {
        return clip;
    }

    /** Those of the last frame asked for. */
    List<VFXOutputPart> parts() {
        return parts;
    }

    /** Has as many parts as there are meshes by now. */
    private void share() {
        settleModel();
        var several = output.shape() == CompiledVFX.Shape.MESH && !output.pieces() ? renderer.getModelSource().asMultiMesh() : null;
        var shares = several == null ? List.of(MeshShare.ALL)
                : output.meshSizes() != null ? MeshShare.bySize(several.meshCount(), output.meshSizes()) : MeshShare.of(several);
        while (parts.size() > shares.size()) parts.removeLast().close();
        while (parts.size() < shares.size()) parts.add(new VFXOutputPart(this, parts.size()));
        for (int i = 0; i < shares.size(); i++) parts.get(i).take(shares.get(i));
    }

    public void preload() {
        share();
        parts.forEach(VFXOutputPart::preload);
    }

    /** The same beside the game, as far as that goes: taking a mesh with many pieces apart takes long. */
    public void preload(PreloadContext context) {
        if (!output.pieces()) {
            context.onRenderThread(this::preload);
            return;
        }
        context.onRenderThread(() -> {
            settleModel();
            var mesh = renderer.getModelSource().loading();
            var apart = new AtomicBoolean();
            context.offThread(() -> {
                try {
                    MeshPieces.of(mesh.get());
                } finally {
                    apart.set(true);
                }
            });
            context.whenReady(apart::get, this::preload);
        });
    }

    /** Asks for its instances as the current matrices see them. */
    void request() {
        clip.set(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix());
        share();
        asked = parts.size();
        parts.forEach(VFXOutputPart::request);
    }

    /** That the last frame asked for. For tests. */
    public int meshes() {
        return asked;
    }

    /** What the last frame drew, one after the other as {@link OutputGlsl} writes them. For tests. */
    @Nullable
    public GpuBuffer instances(int part) {
        return parts.get(part).instances();
    }

    /** Of ribbons, what the vertex shader has for each segment. For tests. */
    @Nullable
    public GpuBuffer segments() {
        return parts.getFirst().segments();
    }

    /** The arguments of that draw: indices, instances. For tests. */
    @Nullable
    public GpuBuffer arguments(int part) {
        return parts.get(part).arguments();
    }

    @Override
    public void close() {
        parts.forEach(VFXOutputPart::close);
        parts.clear();
        asked = 0;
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
