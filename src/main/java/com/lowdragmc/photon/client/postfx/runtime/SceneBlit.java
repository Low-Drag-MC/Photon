package com.lowdragmc.photon.client.postfx.runtime;

import com.lowdragmc.lowdraglib2.client.shader.LDLibShaders;
import com.lowdragmc.photon.client.PhotonShaders;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

/**
 * Writing a finished composite back into the frame.
 *
 * <p>What the pipeline hands us — {@code DRAW_TARGET}, or the post-effect chain's final target — is a
 * COMPLETE picture: a copy of the frame plus everything Photon drew onto it. So the write-back must
 * REPLACE the destination's color, never blend against it. Blending weights the result by the source's
 * alpha, and that alpha is not a coverage value: the authored particle blend modes store their own
 * alpha rather than accumulating it ({@code dstAlpha = ZERO}, so every draw overwrites what was there),
 * and a post-effect graph may output anything at all. Wherever that alpha lands near 0, an
 * alpha-blended write-back resurrects the pre-Photon frame and erases every particle already
 * composited into it — a quad-shaped hole showing the bare scene through it.
 *
 * <p>The builtin bloom hid this: its final pass ends on {@code alpha = 1}, which makes
 * {@code SRC_ALPHA/ONE_MINUS_SRC_ALPHA} degenerate into exactly the replace done here. Turn bloom off
 * (or let a custom effect run last) and the holes appear.
 *
 * <p>Alpha is masked out of the write so the destination keeps its own — Iris gbuffers carry meaning
 * in that channel, and MC's main target is already opaque. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class SceneBlit {
    /** Farther than any depth is. */
    private static final float EVERYTHING = 2;

    private SceneBlit() {}

    /** Replace {@code to}'s color with {@code from}'s. */
    public static void writeBack(RenderTarget from, RenderTarget to) {
        to.bindWrite(true);
        writeBackToBound(from.getColorTextureId());
    }

    /**
     * Same, into whatever framebuffer the caller already bound — Iris keeps its own framebuffers and
     * binds them itself, so the binding is left untouched here.
     *
     * <p><b>Applying the shader comes first, the render state second — never the other way round.</b>
     * Applying a shader changes render state behind our back: vanilla re-applies the blend mode declared
     * in the shader JSON, and under a shader pack Iris <i>locks</i> the depth and colour masks at that
     * moment so that shaders it does not manage cannot write into its gbuffers — while that lock is held
     * it silently swallows every {@code GlStateManager._colorMask} call. State set before apply() is
     * therefore discarded, and the blit writes nothing at all. (Photon no longer trips that lock on
     * the shader-pack path — it keeps its own {@code RenderTarget} bound, which makes Iris stand
     * down entirely — but the ordering rule still holds for any caller that does.)
     *
     * <p>Leaves the render state {@code ShaderUtils.fastBlit} used to leave (depth write + test on,
     * full color mask, blend enabled on the default func): every call site was written against that
     * contract.
     */
    public static void writeBackToBound(int colorTexture) {
        RenderSystem.assertOnRenderThread();
        var shader = LDLibShaders.getBlitShader();
        shader.setSampler("DiffuseSampler", colorTexture);
        shader.apply();

        GlStateManager._disableBlend();
        GlStateManager._colorMask(true, true, true, false);
        GlStateManager._disableDepthTest();
        GlStateManager._depthMask(false);
        drawFullscreenQuad();
        shader.clear();

        GlStateManager._depthMask(true);
        GlStateManager._colorMask(true, true, true, true);
        GlStateManager._enableDepthTest();
        GlStateManager._enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    /** {@link #writeBackToBound} of only so much of it: 0 leaves the bound picture as it is, 1 replaces it. */
    public static void fadeToBound(int colorTexture, float share) {
        RenderSystem.assertOnRenderThread();
        var shader = LDLibShaders.getBlitShader();
        shader.setSampler("DiffuseSampler", colorTexture);
        shader.apply();

        GlStateManager._enableBlend();
        GlStateManager._blendEquation(GL14.GL_FUNC_ADD);
        GL14.glBlendColor(0, 0, 0, share);
        GlStateManager._blendFuncSeparate(GL14.GL_CONSTANT_ALPHA, GL14.GL_ONE_MINUS_CONSTANT_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
        GlStateManager._colorMask(true, true, true, false);
        GlStateManager._disableDepthTest();
        GlStateManager._depthMask(false);
        drawFullscreenQuad();
        shader.clear();

        GL14.glBlendColor(0, 0, 0, 0);
        GlStateManager._colorMask(true, true, true, true);
        GlStateManager._depthMask(true);
        GlStateManager._enableDepthTest();
        RenderSystem.defaultBlendFunc();
    }

    /**
     * Composite Photon's premultiplied FX accumulator into whatever framebuffer the caller bound.
     *
     * <p>This is the deferred counterpart of {@link #writeBack}: there, Photon owns a complete
     * picture and must replace the destination; here it owns only the FX <i>layer</i>, and something
     * else owns the picture — a shader pack's translucent target, or (on the {@code
     * FXCompositeMode.LATE} path) MC's main target once the clouds and weather are already on it.
     * Blending {@code ONE / ONE_MINUS_SRC_ALPHA} is exactly what a pack's own translucent program
     * does, so the FX are composited the same way water is.
     *
     * <p>The caller must bind a framebuffer with a single colour attachment. Binding the pack's own
     * gbuffer framebuffer instead would leave its other draw buffers undefined across the whole
     * screen, since this shader has one output.
     *
     * <p>{@code writeAlpha} is false only when the destination IS the pack's scene colour, whose
     * alpha channel is either absent or pack-owned. When the destination is a translucent
     * accumulator, its alpha is the coverage the pack's blend pass reads back, so it must be written.
     *
     * <p>Same ordering contract as {@link #writeBackToBound}: apply the shader first, set render
     * state second.
     *
     * @param alphaTexture where coverage comes from — the un-bloomed accumulator when {@code
     *                     colorTexture} is a bloom result, since the bloom chain ends on an opaque
     *                     alpha that would destroy it. Pass the same texture when no bloom ran.
     */
    public static void compositePremultipliedToBound(int colorTexture, int alphaTexture, boolean writeAlpha) {
        RenderSystem.assertOnRenderThread();
        var shader = PhotonShaders.getIrisCompositeShader();
        if (shader == null) return;
        shader.setSampler("DiffuseSampler", colorTexture);
        shader.setSampler("AlphaSampler", alphaTexture);
        shader.apply();

        GlStateManager._enableBlend();
        GlStateManager._blendEquation(GL14.GL_FUNC_ADD);
        GlStateManager._blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager._colorMask(true, true, true, writeAlpha);
        GlStateManager._disableDepthTest();
        GlStateManager._depthMask(false);
        drawFullscreenQuad();
        shader.clear();

        GlStateManager._colorMask(true, true, true, true);
        GlStateManager._depthMask(true);
        GlStateManager._enableDepthTest();
        RenderSystem.defaultBlendFunc();
    }

    /**
     * Writes a depth texture into the bound framebuffer's depth where it passes {@code comparison}.
     *
     * @param scale the part of the texture, from its lower left corner, that covers the whole target: shader packs may
     *              draw their world into a corner and enlarge only its colours
     */
    public static void fillDepth(int depthTexture, float scale, int comparison) {
        fillDepth(depthTexture, scale, comparison, EVERYTHING, false);
    }

    /**
     * Where a depth texture is nearer than {@code nearerThan} and than the bound framebuffer, puts its depth there and
     * nothing in place of the colours, which are behind it.
     */
    public static void clearBehindNearer(int depthTexture, float scale, float nearerThan) {
        fillDepth(depthTexture, scale, GL11.GL_LESS, nearerThan, true);
    }

    private static void fillDepth(int depthTexture, float scale, int comparison, float nearerThan, boolean clears) {
        RenderSystem.assertOnRenderThread();
        var shader = PhotonShaders.getScaledDepthShader();
        if (shader == null) return;
        shader.setSampler("DepthSampler", depthTexture);
        shader.safeGetUniform("DepthScale").set(scale);
        shader.safeGetUniform("NearerThan").set(nearerThan);
        shader.apply();

        GlStateManager._colorMask(clears, clears, clears, clears);
        if (clears) GlStateManager._disableBlend();
        GlStateManager._enableDepthTest();
        GlStateManager._depthFunc(comparison);
        GlStateManager._depthMask(true);
        drawFullscreenQuad();
        shader.clear();

        GlStateManager._depthFunc(GL11.GL_LEQUAL);
        GlStateManager._colorMask(true, true, true, true);
    }

    public static void drawFullscreenQuad() {
        var tesselator = RenderSystem.renderThreadTesselator();
        var buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        buffer.addVertex(-1, 1, 0);
        buffer.addVertex(-1, -1, 0);
        buffer.addVertex(1, -1, 0);
        buffer.addVertex(1, 1, 0);
        BufferUploader.draw(buffer.buildOrThrow());
    }
}
