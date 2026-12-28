package com.lowdragmc.photon.client.vfx.render;

import static org.lwjgl.opengl.GL30C.glBindVertexArray;

import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialContext;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.Collection;
import java.util.List;
import net.minecraft.client.Camera;
import org.jetbrains.annotations.Nullable;

/**
 * Draws outputs of GPU effects. Its queue holds {@link VFXOutputDraw}s where another pass has particles, one for each
 * playing effect; effects that look the same share the pass and with it the state changes.
 */
public final class VFXOutputPass extends PhotonFXRenderPass {
    private final VFXOutputSetting.Runtime renderRuntime;
    private final CompiledVFX.Shape shape;

    public VFXOutputPass(VFXOutputSetting.Runtime renderRuntime, CompiledVFX.Shape shape) {
        super(renderRuntime, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
        this.renderRuntime = renderRuntime;
        this.shape = shape;
    }

    @Override
    public void prepare(Collection<IParticle> particles, Camera camera) {
        for (var particle : particles) {
            if (particle instanceof VFXOutputDraw draw) draw.request();
        }
    }

    @Override
    protected void renderQueue(VertexConsumer buffer, Collection<IParticle> particles, Camera camera, float partialTicks) {
        // the particles are only on the GPU
    }

    @Override
    protected boolean useInstancing() {
        return true;
    }

    @Override
    protected MaterialContext instancedContext() {
        if (shape == CompiledVFX.Shape.RIBBON) return MaterialContext.TRAIL_INSTANCE;
        if (shape != CompiledVFX.Shape.MESH) return MaterialContext.PARTICLE_INSTANCE;
        return modelContext(renderRuntime.isTangent(), renderRuntime.getModelSource().vertexAnimation() != null);
    }

    private static MaterialContext modelContext(boolean tangent, boolean animated) {
        if (animated) {
            return tangent ? MaterialContext.PARTICLE_MODEL_INSTANCE_VAT_TANGENT
                    : MaterialContext.PARTICLE_MODEL_INSTANCE_VAT;
        }
        return tangent ? MaterialContext.PARTICLE_MODEL_INSTANCE_TANGENT : MaterialContext.PARTICLE_MODEL_INSTANCE;
    }

    @Override
    protected boolean drawInstanced(List<MaterialSetting> materials, RenderPassPipeline pipeline,
                                    Collection<IParticle> particles, Camera camera, float partialTicks) {
        boolean drew = false;
        for (var materialSetting : materials) {
            for (int pass = 0, passes = materialSetting.passes(); pass < passes; pass++) {
                materialSetting.pre(pass);
                drew |= drawAll(materialSetting, particles);
                materialSetting.post();
            }
        }
        glBindVertexArray(0);
        BufferUploader.invalidate();
        return drew;
    }

    private boolean drawAll(MaterialSetting materialSetting, Collection<IParticle> particles) {
        boolean drew = false;
        for (var particle : particles) {
            if (!(particle instanceof VFXOutputDraw draw) || !draw.isReady()) continue;
            var context = shape == CompiledVFX.Shape.MESH
                    ? modelContext(renderRuntime.isTangent(), draw.usesVertexAnimation()) : instancedContext();
            var material = materialSetting.getMaterial();
            var shader = material.begin(context);
            RenderSystem.setShader(() -> shader);
            draw.draw(shader);
            material.end(context);
            drew = true;
        }
        return drew;
    }

    @Override
    public void preload(PreloadContext context, boolean bothPaths, boolean writesMask) {
        if (shape == CompiledVFX.Shape.MESH) renderRuntime.getModelSource().preload(context);
        super.preload(context, bothPaths, writesMask);
    }

    /** The kernels sort. */
    @Override
    public @Nullable VertexSorting getSorting() {
        return null;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        return o instanceof VFXOutputPass other && shape == other.shape && super.equals(o);
    }

    @Override
    public int hashCode() {
        return super.hashCode() * 31 + shape.hashCode();
    }
}
