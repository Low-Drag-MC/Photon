package com.lowdragmc.photon.client.vfx.render;

import static org.lwjgl.opengl.GL40C.*;

import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.LitParticles;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialContext;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline.SceneSamplers;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.GlInstancing;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.compiler.DropGlsl;
import com.lowdragmc.photon.client.vfx.liquid.LiquidLook;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Draws {@link VFXOutputLiquid}s as surfaces: how far the nearest drop is for every pixel, that evened out, how much
 * liquid there is behind it, and a look at the result with what the scene has behind it.
 */
public final class LiquidPass extends PhotonFXRenderPass {
    /** Only for how it blends; what a user picks as the material has no say here. */
    private static final MaterialSetting STATE = new MaterialSetting(INVERSE);

    static {
        STATE.setRenderStateSource(MaterialSetting.RenderStateSource.CUSTOM);
        STATE.setBlend(BlendMode.Preset.PREMULTIPLIED.create());
        STATE.setDepthTest(true);
        STATE.setDepthMask(true);
        STATE.setCull(false);
    }

    private static int dropArray, plainArray;

    private final boolean seesThrough;

    LiquidPass(VFXOutputSetting.Runtime renderRuntime, boolean seesThrough) {
        super(renderRuntime, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
        this.seesThrough = seesThrough;
    }

    /** Between frames: gives up what no liquid needed for a while. */
    public static void sweep() {
        LiquidTargets.sweep();
    }

    @Override
    public void prepare(Collection<IParticle> particles, Camera camera) {
        for (var particle : particles) {
            if (particle instanceof VFXOutputLiquid liquid) liquid.request();
        }
    }

    @Override
    public boolean readsSceneColor() {
        return seesThrough;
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

    /** What is the same for all that are drawn now. */
    private record View(int x, int y, int width, int height, ViewRays rays, SceneSamplers scene, int worldDepth, Daylight day) {
        void bind(ShaderInstance shader, float scale) {
            shader.safeGetUniform("LiquidView").set((float) x, (float) y, (float) width, (float) height);
            shader.safeGetUniform("LiquidScale").set(scale);
            rays.bind(shader);
        }
    }

    @Override
    protected boolean drawInstanced(List<MaterialSetting> materials, RenderPassPipeline pipeline, Collection<IParticle> particles,
                                    Camera camera, float partialTicks) {
        if (PhotonShaders.getLiquidShader() == null) return false;
        var liquids = new ArrayList<VFXOutputLiquid>();
        for (var particle : particles) {
            if (particle instanceof VFXOutputLiquid liquid && liquid.isReady()) liquids.add(liquid);
        }
        if (liquids.isEmpty()) return false;
        if (liquids.size() > 1) liquids.sort((a, b) -> Double.compare(b.distance(camera), a.distance(camera)));
        int x = GlStateManager.Viewport.x(), y = GlStateManager.Viewport.y();
        int width = GlStateManager.Viewport.width(), height = GlStateManager.Viewport.height();
        var device = Objects.requireNonNull(GpuDevice.get());
        for (var liquid : liquids) {
            // each sees those behind it
            var scene = seesThrough ? pipeline.getSceneSoFar() : pipeline.getSceneSamplers();
            var view = new View(x, y, width, height, ViewRays.current(), scene, RenderPassPipeline.drawDepth(),
                    Daylight.of(liquid.level(), camera.getPosition(), partialTicks));
            Runnable drawing = () -> draw(liquid, view);
            var meter = liquid.state().meter();
            if (meter == null) drawing.run();
            else meter.draw(device, drawing);
            pipeline.markSceneSamplerDirty();
        }
        glBindVertexArray(0);
        BufferUploader.invalidate();
        return true;
    }

    private static void draw(VFXOutputLiquid liquid, View view) {
        var surface = liquid.look().surface();
        float scale = surface.half() ? 0.5f : 1;
        int width = (int) Math.ceil(view.width * scale), height = (int) Math.ceil(view.height * scale);
        var targets = LiquidTargets.get(width, height);

        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.colorMask(true, true, true, true);
        boolean grains = liquid.look().grains();
        GlStateManager._glBindFramebuffer(GL_FRAMEBUFFER, grains ? targets.grainFrame : targets.frontFrame);
        RenderSystem.viewport(0, 0, width, height);
        glClearBufferfv(GL_COLOR, 0, new float[4]);
        glClearBufferfv(GL_DEPTH, 0, new float[]{1});
        var front = Objects.requireNonNull(PhotonShaders.getLiquidFrontShader());
        front.setSampler("SamplerSceneDepth", view.worldDepth);
        front.safeGetUniform("LiquidGrain").set(liquid.look().grain().size(), grains ? 1f : 0f);
        drops(liquid, front, view, scale);

        RenderSystem.enableBlend();
        RenderSystem.blendEquation(GL_FUNC_ADD);
        RenderSystem.blendFunc(GL_ONE, GL_ONE);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        GlStateManager._glBindFramebuffer(GL_FRAMEBUFFER, targets.sumFrame);
        RenderSystem.viewport(0, 0, LiquidTargets.half(width), LiquidTargets.half(height));
        for (int i = 0; i < 3; i++) glClearBufferfv(GL_COLOR, i, new float[4]);
        var sum = Objects.requireNonNull(PhotonShaders.getLiquidSumShader());
        sum.setSampler("SamplerSceneDepth", view.worldDepth);
        sum.setSampler("LiquidFront", targets.front);
        drops(liquid, sum, view, scale * 0.5f);
        RenderSystem.disableBlend();

        int shown = targets.front;
        RenderSystem.viewport(0, 0, width, height);
        glBindVertexArray(plainArray == 0 ? plainArray = glGenVertexArrays() : plainArray);
        if (surface.smoothing() > 0) {
            float reach = liquid.reach();
            smooth(view, scale, targets.front, targets.betweenFrame, 1, 0, reach, surface.smoothing());
            smooth(view, scale, targets.between(), targets.evenFrame, 0, 1, reach, surface.smoothing());
            smooth(view, scale, targets.even, targets.betweenFrame, 0, 0, reach, surface.smoothing());
            shown = targets.between();
        }

        RenderPassPipeline.bindDrawing();
        RenderSystem.viewport(view.x, view.y, view.width, view.height);
        STATE.pre();
        // it was compared with the depth of the world already, and evening it out may have put it a little behind
        RenderSystem.depthFunc(GL_ALWAYS);
        look(liquid, view, targets, shown, scale);
        RenderSystem.depthFunc(GL_LEQUAL);
        STATE.post();
    }

    private static void drops(VFXOutputLiquid liquid, ShaderInstance shader, View view, float scale) {
        view.bind(shader, scale);
        start(shader);
        if (dropArray == 0) dropArray = glGenVertexArrays();
        glBindVertexArray(dropArray);
        GlStateManager._glBindBuffer(GL_ARRAY_BUFFER, liquid.dropBuffer());
        attribute(0, 4, GL_FLOAT, DropGlsl.PLACE);
        attribute(1, 3, GL_FLOAT, DropGlsl.AXIS);
        attribute(2, 4, GL_UNSIGNED_BYTE, DropGlsl.LIGHT);
        attribute(3, 4, GL_HALF_FLOAT, DropGlsl.COLOR);
        attribute(4, 4, GL_HALF_FLOAT, DropGlsl.REST);
        GlStateManager._glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, liquid.argumentBuffer());
        glDrawArraysIndirect(GL_TRIANGLE_STRIP, 0);
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, 0);
        shader.clear();
    }

    private static void attribute(int location, int size, int type, int word) {
        glEnableVertexAttribArray(location);
        glVertexAttribPointer(location, size, type, false, DropGlsl.WORDS * 4, word * 4L);
        GlInstancing.vertexAttribDivisor(location, 1);
    }

    private static void smooth(View view, float scale, int from, int to, int x, int y, float reach, float smoothing) {
        var shader = Objects.requireNonNull(PhotonShaders.getLiquidSmoothShader());
        GlStateManager._glBindFramebuffer(GL_FRAMEBUFFER, to);
        view.bind(shader, scale);
        shader.setSampler("LiquidFront", from);
        shader.safeGetUniform("LiquidAlong").set(x, y);
        shader.safeGetUniform("LiquidReach").set(reach, smoothing);
        plain(shader);
    }

    private static void look(VFXOutputLiquid liquid, View view, LiquidTargets targets, int front, float scale) {
        var shader = Objects.requireNonNull(PhotonShaders.getLiquidShader());
        var look = liquid.look();
        var clear = look.clear();
        view.bind(shader, scale);
        shader.setSampler("LiquidFront", front);
        shader.setSampler("LiquidGrain", targets.grain);
        shader.setSampler("LiquidColors", targets.colors);
        shader.setSampler("LiquidAmounts", targets.amounts);
        shader.setSampler("LiquidLight", targets.light);
        int color = view.scene.colorTexture(), depth = view.scene.depthTexture();
        boolean sees = color > 0 && depth > 0;
        //noinspection DataFlowIssue: null is what ShaderInstance.apply skips
        shader.setSampler("SamplerSceneColor", sees ? color : null);
        //noinspection DataFlowIssue
        shader.setSampler("SamplerSceneDepth", sees ? depth : null);
        shader.safeGetUniform("LiquidKind").set(look.grains() ? 1 : 0, sees ? 1 : 0, clear.mirrors() ? 1 : 0, look.surface().half() ? 1 : 0);
        set(shader, "LiquidTint", clear.tint(), clear.absorption());
        shader.safeGetUniform("LiquidClear").set(clear.murk(), clear.refraction(), clear.mirroring(), clear.shine());
        set(shader, "LiquidFoam", look.foam().tint(), look.foam().edge());
        shader.safeGetUniform("LiquidGrains").set(look.grain().size(), look.grain().relief(), look.grain().sparkle(), clear.roughness());
        shader.safeGetUniform("LiquidSmooth").set(liquid.reach());
        shader.safeGetUniform("LiquidFroth").set(look.foam().froth());
        set(shader, "SunTowards", view.day.towards(), 0);
        set(shader, "SunLight", view.day.light(), 0);
        set(shader, "SkyZenith", view.day.zenith(), 0);
        set(shader, "SkyHorizon", view.day.horizon(), 0);
        LitParticles.bind(shader, MaterialContext.NORMAL, 1);
        plain(shader);
    }

    private static void set(ShaderInstance shader, String name, Vector3f value, float last) {
        shader.safeGetUniform(name).set(value.x, value.y, value.z, last);
    }

    private static void plain(ShaderInstance shader) {
        start(shader);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        shader.clear();
    }

    private static void start(ShaderInstance shader) {
        RenderSystem.setShader(() -> shader);
        shader.setDefaultUniforms(VertexFormat.Mode.TRIANGLES, RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix(),
                Minecraft.getInstance().getWindow());
        shader.apply();
    }

    @Override
    public boolean equals(@Nullable Object o) {
        return o instanceof LiquidPass other && seesThrough == other.seesThrough && super.equals(o);
    }

    @Override
    public int hashCode() {
        return super.hashCode() * 31 + (seesThrough ? 3 : 2);
    }
}
