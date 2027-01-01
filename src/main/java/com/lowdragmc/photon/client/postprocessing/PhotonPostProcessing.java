package com.lowdragmc.photon.client.postprocessing;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.postfx.graph.TargetFormat;
import com.lowdragmc.photon.client.postfx.runtime.PostFXTargetPool;
import com.lowdragmc.photon.client.postfx.runtime.SceneBlit;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL46;

/**
 * The last step of what Photon draws: its glow, and light brighter than white fitted into what a screen can show. Colours
 * up to white stay as they are. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class PhotonPostProcessing {
    /** The height the configured number of levels is meant for. */
    private static final double LEVELS_HEIGHT = 1080;
    /** Of the glow of one level, what the next wider one adds. */
    private static final float WIDER = 0.8f;
    /** Of what is above the threshold, how much it glows at the default intensity. */
    private static final double GLOW = 2;

    private PhotonPostProcessing() {
    }

    /** Lays premultiplied effects over a finished picture of the same size, in the current viewport. Leaves that bound. */
    public static void layOver(RenderTarget effects, RenderTarget frame, boolean bloom) {
        draw(effects, frame, true, bloom, false);
    }

    /** Puts a picture with effects in it in place of another of the same size, in the current viewport. Leaves that bound. */
    public static void show(RenderTarget picture, RenderTarget to, boolean bloom) {
        draw(picture, to, false, bloom, false);
    }

    /** The same into a target from {@link PostFXTargetPool}, which the caller releases. */
    public static HDRTarget finish(RenderTarget picture, boolean bloom) {
        var finished = PostFXTargetPool.acquire(picture.width, picture.height);
        RenderSystem.viewport(0, 0, finished.width, finished.height);
        draw(picture, finished, false, bloom, true);
        return finished;
    }

    private static void draw(RenderTarget light, RenderTarget to, boolean over, boolean bloom, boolean writeAlpha) {
        var shader = PhotonShaders.getFinishShader();
        if (shader == null) return;
        int x = GlStateManager.Viewport.x(), y = GlStateManager.Viewport.y();
        int width = GlStateManager.Viewport.width(), height = GlStateManager.Viewport.height();
        var glow = bloom ? glow(light) : null;
        HDRTarget behind = null;
        if (over) {
            behind = PostFXTargetPool.acquire(to.width, to.height, TargetFormat.RGBA8);
            behind.copyColorFrom(to);
        }
        to.bindWrite(false);
        RenderSystem.viewport(x, y, width, height);

        shader.setSampler("LightSampler", light.getColorTextureId());
        shader.setSampler("GlowSampler", (glow == null ? light : glow).getColorTextureId());
        shader.setSampler("BehindSampler", (behind == null ? light : behind).getColorTextureId());
        shader.safeGetUniform("GlowStrength").set(glow == null ? 0 : glowStrength(light));
        shader.safeGetUniform("WhiteHeat").set(PhotonConfig.INSTANCE.whiteHeat.get().floatValue());
        shader.safeGetUniform("Over").set(over ? 1f : 0f);
        shader.apply();
        // after apply, see SceneBlit.writeBackToBound
        GlStateManager._disableBlend();
        GlStateManager._colorMask(true, true, true, writeAlpha);
        GlStateManager._disableDepthTest();
        GlStateManager._depthMask(false);
        SceneBlit.drawFullscreenQuad();
        shader.clear();

        GlStateManager._depthMask(true);
        GlStateManager._colorMask(true, true, true, true);
        GlStateManager._enableDepthTest();
        GlStateManager._enableBlend();
        RenderSystem.defaultBlendFunc();
        if (glow != null) PostFXTargetPool.release(glow);
        if (behind != null) PostFXTargetPool.release(behind);
    }

    /**
     * What of a picture is brighter than the threshold, blurred; {@link #glowStrength} times that is what it glows. In a
     * target from {@link PostFXTargetPool}, which the caller releases. Leaves another framebuffer and viewport behind.
     */
    public static HDRTarget glow(RenderTarget light) {
        boolean labelled = Platform.isDevEnv() && GL.getCapabilities().GL_KHR_debug;
        if (labelled) GL46.glPushDebugGroup(GL46.GL_DEBUG_SOURCE_APPLICATION, 0, "photon_bloom");
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableBlend();

        var bright = half(light);
        var brightPass = PhotonShaders.getBrightPassShader();
        brightPass.setSampler("inputSampler", light);
        brightPass.safeGetUniform("Threshold").set(PhotonConfig.INSTANCE.bloomThreshold.get().floatValue());
        blitShader(brightPass, bright, false);

        var levels = new ArrayList<HDRTarget>();
        var downSampling = PhotonShaders.getDownSamplingShader();
        int more = moreLevels(light);
        for (int i = PhotonConfig.INSTANCE.bloomMipLevel.get() + more; i > 0; i--) {
            var from = levels.isEmpty() ? bright : levels.getLast();
            var level = half(from);
            downSampling.setSampler("inputSampler", from);
            downSampling.safeGetUniform("inputResolution").set((float) from.width, (float) from.height);
            blitShader(downSampling, level, false);
            levels.add(level);
        }
        PostFXTargetPool.release(bright);

        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
        var upSampling = PhotonShaders.getUpSamplingShader();
        while (levels.size() > 1) {
            var wider = levels.removeLast();
            // the additional ones are finer than what glows on a smaller screen
            boolean glows = levels.size() > more;
            if (glows) RenderSystem.enableBlend();
            else RenderSystem.disableBlend();
            upSampling.safeGetUniform("Share").set(glows ? WIDER : 1);
            upSampling.setSampler("inputSampler", wider);
            blitShader(upSampling, levels.getLast(), false);
            PostFXTargetPool.release(wider);
        }

        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        if (labelled) GL46.glPopDebugGroup();
        return levels.getFirst();
    }

    /** As much in all, however many levels it is spread over. */
    public static float glowStrength(RenderTarget light) {
        var intensity = PhotonConfig.INSTANCE.bloomIntensity;
        double shares = (1 - Math.pow(WIDER, PhotonConfig.INSTANCE.bloomMipLevel.get())) / (1 - WIDER);
        double finest = Math.pow(WIDER, Math.max(-moreLevels(light), 0));
        return (float) (GLOW * intensity.get() / intensity.getDefault() * finest / shares);
    }

    /** How many levels more than configured, or fewer, it takes for the glow to reach as far on this screen as on any other. */
    private static int moreLevels(RenderTarget light) {
        return Math.max((int) Math.round(Math.log(light.height / LEVELS_HEIGHT) / Math.log(2)), 1 - PhotonConfig.INSTANCE.bloomMipLevel.get());
    }

    private static HDRTarget half(RenderTarget target) {
        return PostFXTargetPool.acquire(target.width / 2, target.height / 2);
    }

    public static void blitShader(ShaderInstance shaderInstance, RenderTarget dist, boolean doClear) {
        if (doClear) {
            dist.clear(Minecraft.ON_OSX);
            dist.bindWrite(false);
        } else {
            dist.bindWrite(true);
        }
        shaderInstance.apply();
        SceneBlit.drawFullscreenQuad();
        shaderInstance.clear();
    }
}
