package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.OwnTexture;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.RibbonSection;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;
import net.minecraft.client.Camera;
import org.jetbrains.annotations.Nullable;

import static org.lwjgl.opengl.GL30C.glBindVertexArray;

/**
 * Draws outputs of GPU effects. Its queue holds {@link VFXOutputDraw}s where another pass has particles, one for each
 * playing effect; effects that look the same share the pass and with it the state changes.
 */
public final class VFXOutputPass extends PhotonFXRenderPass {
    private final VFXOutputSetting.Runtime renderRuntime;
    private final CompiledVFX.Shape shape;
    @Nullable
    private final RibbonSection section;

    public VFXOutputPass(VFXOutputSetting.Runtime renderRuntime, CompiledVFX.Output output) {
        super(renderRuntime, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
        this.renderRuntime = renderRuntime;
        this.shape = output.shape();
        this.section = output.ribbon() == null ? null : output.ribbon().section();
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
        if (shape == CompiledVFX.Shape.RIBBON) return section == null ? MaterialContext.TRAIL_INSTANCE : MaterialContext.RIBBON_SHAPE_INSTANCE;
        if (shape == CompiledVFX.Shape.SURFACE) return MaterialContext.SURFACE_INSTANCE;
        if (shape != CompiledVFX.Shape.MESH) return MaterialContext.PARTICLE_INSTANCE;
        return modelContext(renderRuntime.isTangent(), renderRuntime.getModelSource().vertexAnimation() != null);
    }

    MaterialContext context(VFXOutputPart part) {
        return shape == CompiledVFX.Shape.MESH ? modelContext(renderRuntime.isTangent(), part.usesVertexAnimation()) : instancedContext();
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
        // a plane is there from behind, too
        boolean flat = section != null && !section.tube() || shape == CompiledVFX.Shape.SURFACE;
        // one that is not there yet is drawn now, and not in the middle of the others
        if (shape == CompiledVFX.Shape.MESH) particles.forEach(particle -> ((VFXOutputDraw) particle).parts().forEach(VFXOutputPart::ownTexture));
        for (var materialSetting : materials) {
            for (int pass = 0, passes = materialSetting.passes(); pass < passes; pass++) {
                materialSetting.pre(pass);
                if (flat && passes == 1) RenderSystem.disableCull();
                var fog = RenderSystem.getShaderFogColor().clone();
                var gone = goneInFog(materialSetting);
                if (gone >= 0) RenderSystem.setShaderFogColor(gone, gone, gone, fog[3]);
                drew |= drawAll(materialSetting, particles);
                RenderSystem.setShaderFogColor(fog[0], fog[1], fog[2], fog[3]);
                materialSetting.post();
                RenderSystem.enableCull();
            }
        }
        glBindVertexArray(0);
        BufferUploader.invalidate();
        return drew;
    }

    /** The fog behind has its color already: what is added to that or multiplied with it has to fade to what changes nothing. Else -1. */
    private static float goneInFog(MaterialSetting material) {
        var blend = BlendMode.Preset.of(material.getEffectiveBlendMode());
        return blend == BlendMode.Preset.ADDITIVE ? 0 : blend == BlendMode.Preset.MULTIPLY ? 1 : -1;
    }

    private boolean drawAll(MaterialSetting materialSetting, Collection<IParticle> particles) {
        boolean drew = false;
        for (var particle : particles) {
            if (!(particle instanceof VFXOutputDraw draw)) continue;
            for (var part : draw.parts()) {
                if (!part.isReady()) continue;
                var material = materialSetting.getMaterial();
                var context = part.context(context(part), material);
                OwnTexture.show(part.ownTexture());
                var shader = material.begin(context);
                RenderSystem.setShader(() -> shader);
                part.draw(shader);
                material.end(context);
                OwnTexture.show(0);
                drew = true;
            }
        }
        return drew;
    }

    @Override
    public void preload(PreloadContext context, boolean bothPaths, boolean writesMask) {
        super.preload(context, bothPaths, writesMask);
        if (shape != CompiledVFX.Shape.MESH) return;
        var model = renderRuntime.getModelSource();
        model.preload(context);
        var several = model.asMultiMesh();
        if (several == null || model.vertexAnimation() != null) return;
        context.onRenderThread(() -> {
            // one that moves by itself needs a program of its own next to those that do not
            if (IntStream.range(0, several.meshCount()).allMatch(i -> several.meshAt(i).vertexAnimation() == null)) return;
            for (var setting : renderRuntime.getMaterials()) setting.getMaterial().preload(modelContext(renderRuntime.isTangent(), true), context);
        });
    }

    /** The kernels sort. */
    @Override
    public @Nullable VertexSorting getSorting() {
        return null;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        return o instanceof VFXOutputPass other && shape == other.shape && Objects.equals(section, other.section) && super.equals(o);
    }

    @Override
    public int hashCode() {
        return super.hashCode() * 31 + shape.hashCode();
    }
}
