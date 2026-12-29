package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuVolume;
import com.lowdragmc.photon.client.gpu.gl.GlDevice;
import com.lowdragmc.photon.client.shadergraph.PhotonShaderCompiler;
import com.lowdragmc.photon.client.vfx.smoke.SmokeGrid;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static org.lwjgl.opengl.GL32C.*;

/** Draws {@link VFXOutputSmoke}s: the far sides of each box, where a ray starts looking for what is in front of them. */
public final class SmokePass extends PhotonFXRenderPass {
    private static final int VERTICES = 36;
    private static final List<String> VOLUMES = List.of("SmokeVolume", "SmokeFlow", "SmokeLight", "SmokeBricks", "SmokeGlow", "SmokeLamps", "SmokeAround");

    /** Only for how it blends; what a user picks as the material has no say here. */
    private static final MaterialSetting STATE = new MaterialSetting(INVERSE);

    static {
        STATE.setRenderStateSource(MaterialSetting.RenderStateSource.CUSTOM);
        STATE.setBlend(BlendMode.Preset.PREMULTIPLIED.create());
        STATE.setDepthTest(false);
        STATE.setDepthMask(false);
    }

    /** Core profiles draw nothing without one, whatever is in it. */
    private static int vertexArray;

    public SmokePass(VFXOutputSetting.Runtime renderRuntime) {
        super(renderRuntime, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
    }

    @Override
    public void prepare(Collection<IParticle> particles, Camera camera) {
        for (var particle : particles) if (particle instanceof VFXOutputSmoke smoke) smoke.request();
    }

    @Override
    protected void renderQueue(VertexConsumer buffer, Collection<IParticle> particles, Camera camera, float partialTicks) {
    }

    @Override
    protected boolean useInstancing() {
        return true;
    }

    @Override
    protected List<MaterialSetting> getMaterials(RenderPassPipeline pipeline) {
        return pipeline.isMaskSubPass() || pipeline.isWireframeSubPass() ? List.of() : List.of(STATE);
    }

    @Override
    public void preload(PreloadContext context, boolean bothPaths, boolean writesMask) {
    }

    @Override
    public @Nullable VertexSorting getSorting() {
        return null;
    }

    @Override
    protected boolean drawInstanced(List<MaterialSetting> materials, RenderPassPipeline pipeline, Collection<IParticle> particles,
                                    Camera camera, float partialTicks) {
        var shader = PhotonShaders.getSmokeShader();
        if (shader == null) return false;
        record Box(VFXOutputSmoke smoke, SmokeGrid grid, Matrix4f toCamera) {
            double distance() {
                return toCamera.transformPosition(new Vector3f(grid.width, grid.height, grid.depth).div(2)).length();
            }
        }
        var boxes = new ArrayList<Box>();
        for (var particle : particles) {
            if (!(particle instanceof VFXOutputSmoke smoke)) continue;
            var grid = smoke.grid();
            if (grid != null && smoke.frame() != null) boxes.add(new Box(smoke, grid, grid.place().toCamera(smoke.frame().pose(), camera)));
        }
        if (boxes.isEmpty()) return false;
        if (boxes.size() > 1) boxes.sort(Comparator.comparingDouble(Box::distance).reversed());
        STATE.pre();
        glEnable(GL_DEPTH_CLAMP);
        if (vertexArray == 0) vertexArray = glGenVertexArrays();
        glBindVertexArray(vertexArray);
        for (var box : boxes) {
            Runnable drawing = () -> draw(shader, box.smoke, box.grid, box.toCamera, pipeline);
            var meter = box.smoke.meter();
            if (meter == null) drawing.run();
            else meter.draw(Objects.requireNonNull(GpuDevice.get()), drawing);
        }
        glBindVertexArray(0);
        BufferUploader.invalidate();
        glCullFace(GL_BACK);
        glDisable(GL_DEPTH_CLAMP);
        STATE.post();
        return true;
    }

    private static void draw(ShaderInstance shader, VFXOutputSmoke smoke, SmokeGrid grid, Matrix4f toCamera, RenderPassPipeline pipeline) {
        var frame = Objects.requireNonNull(smoke.frame());
        var look = grid.settings().look();
        int depth = pipeline.getSceneSamplers().depthTexture();
        //noinspection DataFlowIssue: null is what ShaderInstance.apply skips
        shader.setSampler(PhotonShaderCompiler.SCENE_DEPTH, depth > 0 ? depth : null);
        shader.safeGetUniform("SmokeSeesScene").set(depth > 0 ? 1 : 0);
        shader.safeGetUniform("U_InverseProjectionMatrix").set(RenderSystem.getProjectionMatrix().invert(new Matrix4f()));
        shader.safeGetUniform("SmokeToCamera").set(toCamera);
        shader.safeGetUniform("ViewToSmoke").set(new Matrix4f(RenderSystem.getModelViewMatrix()).mul(toCamera).invert());
        shader.safeGetUniform("SmokeSize").set((float) grid.width, (float) grid.height, (float) grid.depth);
        shader.safeGetUniform("SmokeLook").set(look.thickness(), look.shadow(), look.stride(), look.hotAt());
        shader.safeGetUniform("SmokeHot").set(look.hot());
        shader.safeGetUniform("SmokeCool").set(look.cool());
        shader.safeGetUniform("SmokeFire").set(look.hot().add(look.cool(), new Vector3f()).mul(0.5f * look.fireLight()));
        shader.safeGetUniform("SmokeFadeLow").set(grid.fade(frame.pose(), false));
        shader.safeGetUniform("SmokeFadeHigh").set(grid.fade(frame.pose(), true));
        shader.safeGetUniform("SmokeLightAt").set(smoke.isFullBright() ? -1 : frame.light() & 0xFFFF, frame.light() >> 16);
        boolean lit = smoke.isLit(grid);
        var around = smoke.isFullBright() ? null : grid.around();
        shader.safeGetUniform("SmokeLit").set(lit ? 1 : 0, around != null ? 1 : 0);
        RenderSystem.setShader(() -> shader);
        shader.setDefaultUniforms(VertexFormat.Mode.TRIANGLES, RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix(),
                Minecraft.getInstance().getWindow());
        shader.apply();
        var device = Objects.requireNonNull(GlDevice.existing());
        bind(device, shader, 0, grid.smoke(), true);
        bind(device, shader, 1, grid.flow(), true);
        bind(device, shader, 2, grid.light(), true);
        bind(device, shader, 3, grid.bricks(), false);
        bind(device, shader, 4, grid.glow(), true);
        // each has to be there, needed or not
        bind(device, shader, 5, lit ? Objects.requireNonNull(grid.lamps()) : grid.light(), true);
        bind(device, shader, 6, around != null ? around : grid.light(), true);
        // a mirrored box is inside out
        glCullFace(toCamera.determinant3x3() < 0 ? GL_BACK : GL_FRONT);
        glDrawArrays(GL_TRIANGLES, 0, VERTICES);
        shader.clear();
    }

    private static void bind(GlDevice device, ShaderInstance shader, int index, GpuVolume volume, boolean linear) {
        int slot = GpuDevice.FIRST_TEXTURE_SLOT + index;
        device.bindForDrawing(slot, volume.sampled(linear, false));
        glUniform1i(glGetUniformLocation(shader.getId(), VOLUMES.get(index)), slot);
    }

    @Override
    public boolean equals(@Nullable Object o) {
        return o instanceof SmokePass && super.equals(o);
    }

    @Override
    public int hashCode() {
        return super.hashCode() * 31 + 1;
    }
}
