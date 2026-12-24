package com.lowdragmc.photon.client.compat.iris.internal;

import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.IrisCompositeMode;
import com.lowdragmc.photon.client.compat.iris.IrisFrameTarget;
import com.lowdragmc.photon.core.mixins.iris.ExtendedShaderAccessor;
import com.lowdragmc.photon.core.mixins.iris.IrisRenderingPipelineAccessor;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.gl.blending.BlendMode;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.pipeline.programs.ExtendedShader;
import net.irisshaders.iris.pipeline.programs.ShaderKey;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.targets.RenderTargets;
import net.irisshaders.iris.targets.WorldRenderTargets;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;


/**
 * Works out where the active shader pack wants particle-stage colour written, from the program Iris would draw
 * particles with: its draw buffers, the side of the ping-pong each is on at this phase, and its blend directives. The
 * same on OpenGL and Vulkan.
 */
final class IrisTargetResolver {

    /** Everything a resolved layout is made from. */
    private record CacheKey(IrisRenderingPipeline pipeline, ShaderKey shaderKey, WorldRenderTargets.Phase phase,
                            @Nullable GpuTextureView primary, @Nullable GpuTextureView sceneColor,
                            int bufferWidth, int bufferHeight, @Nullable IrisCompositeMode modeOverride) {
    }

    /** The layout the last real particle pass resolved, and why it failed if it did. */
    private @Nullable IrisFrameTarget lastInRender;
    private @Nullable String lastFailure = "no in-render resolve yet";

    private @Nullable CacheKey cacheKey;
    private @Nullable IrisFrameTarget cached;

    void invalidate() {
        cacheKey = null;
        cached = null;
        lastInRender = null;
    }

    /** Lets go of a pipeline Iris replaced (the R key, the shader-pack screen) or turned off, and what was said of it. */
    private void forgetPipelineUnless(@Nullable IrisRenderingPipeline pipeline) {
        if (cacheKey != null && cacheKey.pipeline() != pipeline) {
            IrisCompat.invalidate();
        }
    }

    @Nullable IrisFrameTarget lastInRender() {
        return lastInRender;
    }

    @Nullable String lastFailure() {
        return lastFailure;
    }

    private @Nullable IrisFrameTarget fail(String reason) {
        lastFailure = reason;
        return null;
    }

    @Nullable IrisFrameTarget resolve(boolean translucentQueue,
                                      @Nullable IrisCompositeMode modeOverride,
                                      boolean inRender) {
        var target = resolveInternal(translucentQueue, modeOverride, inRender);
        if (inRender) {
            // remember what the actual particle pass saw, so /photon_iris reports reality rather
            // than whatever a command run outside the render loop can observe
            lastInRender = target;
        }
        return target;
    }

    private @Nullable IrisFrameTarget resolveInternal(boolean translucentQueue,
                                                      @Nullable IrisCompositeMode modeOverride,
                                                      boolean inRender) {
        if (!IrisApi.getInstance().isShaderPackInUse()) {
            forgetPipelineUnless(null);
            return fail("no shader pack in use");
        }
        // The shadow pass re-runs geometry into other targets at a different resolution with a different projection;
        // nothing we resolve here would be valid there.
        if (ShadowRenderer.ACTIVE) return fail("shadow pass is active");
        if (!(Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline pipeline)) {
            forgetPipelineUnless(null);
            return fail("no IrisRenderingPipeline (pack still loading, or vanilla pipeline)");
        }
        forgetPipelineUnless(pipeline);
        var accessor = (IrisRenderingPipelineAccessor) pipeline;
        if (inRender) {
            // not gated on Iris' own particle phase: it is not set around every particle draw
            if (!accessor.photon$isRenderingWorld()) return fail("not rendering the world");
            if (PhotonParticleManager.isEditorSceneRendering()) {
                return fail("the editor scene is rendering; using the plain path");
            }
        }
        var targets = accessor.photon$renderTargets();
        if (targets == null || pipeline.getShaderMap() == null) return fail("the pack is still loading");

        var key = translucentQueue && PhotonConfig.INSTANCE.irisUseTranslucentParticleProgram.get()
                ? ShaderKey.PARTICLES_TRANS : ShaderKey.PARTICLES;
        var shader = pipeline.getShaderMap().getShader(key);
        if (shader == null && key != ShaderKey.PARTICLES) {
            key = ShaderKey.PARTICLES;
            shader = pipeline.getShaderMap().getShader(key);
        }
        lastFailure = null;

        var phase = pipeline.getWorldTargetPhase();
        var flipped = pipeline.getWorldTargets().getFlippedBuffers(phase);
        int sceneColortex = accessor.photon$packDirectives().getFallbackTex();
        // without a program of the pack's, its scene colour is the only place that means anything
        var drawBuffers = shader == null ? new int[]{sceneColortex} : ((ExtendedShaderAccessor) shader).photon$drawBuffers();
        var primary = drawBuffers.length == 0 ? null : view(targets, drawBuffers[0], flipped, false);
        var sceneColor = view(targets, sceneColortex, flipped, true);

        var freshKey = new CacheKey(pipeline, key, phase, primary, sceneColor, targets.getCurrentWidth(),
                targets.getCurrentHeight(), modeOverride);
        if (cached == null || !freshKey.equals(cacheKey)) {
            cached = describe(freshKey, shader, targets, flipped, drawBuffers, sceneColortex);
            cacheKey = freshKey;
        }
        return cached;
    }

    /** The side of {@code colortex} that holds its contents at this phase, or null when the pack has none. */
    private static @Nullable GpuTextureView view(RenderTargets targets, int colortex, Set<Integer> flipped, boolean mips) {
        var target = colortex < 0 || colortex >= targets.getRenderTargetCount() ? null : targets.getOrCreate(colortex);
        return target == null ? null : target.getTextureView(flipped.contains(colortex), mips);
    }

    private static IrisFrameTarget describe(CacheKey key, @Nullable ExtendedShader shader, RenderTargets targets,
                                            Set<Integer> flipped, int[] drawBuffers, int sceneColortex) {
        List<IrisFrameTarget.DrawBuffer> buffers = new ArrayList<>();
        for (int colortex : drawBuffers) {
            var view = view(targets, colortex, flipped, false);
            if (view != null) {
                buffers.add(new IrisFrameTarget.DrawBuffer(colortex, flipped.contains(colortex), view.texture().getFormat()));
            }
        }
        var primary = key.primary();
        int primaryColortex = primary == null ? -1 : drawBuffers[0];
        boolean accumulates = shader == null || accumulatesInto((ExtendedShaderAccessor) shader, primaryColortex);
        var mode = resolveMode(key.modeOverride(), primary == null ? null : primary.texture().getFormat(),
                key.sceneColor() != null, primaryColortex == sceneColortex, accumulates, drawBuffers.length);
        if (mode == IrisCompositeMode.SCENE_REPLACE) {
            primary = view(targets, sceneColortex, flipped, false);
            primaryColortex = sceneColortex;
        }
        int width = primary == null ? key.bufferWidth() : primary.getWidth(0);
        int height = primary == null ? key.bufferHeight() : primary.getHeight(0);
        if (mode != IrisCompositeMode.DISABLED && (width != key.bufferWidth() || height != key.bufferHeight())) {
            IrisCompat.degrade("SIZE", "the pack's particle target is %dx%d while the frame is %dx%d "
                    .formatted(width, height, key.bufferWidth(), key.bufferHeight())
                    + "(size.buffer.colortexN); FX may not line up");
        }
        return new IrisFrameTarget(List.copyOf(buffers), primary, primaryColortex, primaryColortex == sceneColortex,
                key.sceneColor(), sceneColortex, width, height, key.bufferWidth(), key.bufferHeight(),
                key.phase().name(), key.shaderKey().name(), shader == null ? "?" : shader.getName(), accumulates, mode);
    }

    /**
     * Which of the three shader-pack architectures we are looking at. The signal is the pack's own
     * {@code blend.<program>} declaration, which Iris has already parsed — no pack is special-cased.
     *
     * <ul>
     *   <li>draw buffer 0 <b>is</b> the scene colour (BSL, Complementary, Solas) → composite now.</li>
     *   <li>not the scene colour, but the pack declares a blend function for it (Photon/SixthSurge's
     *       {@code blend.gbuffers_textured.colortex13 = ONE ONE_MINUS_SRC_ALPHA}) → it is a
     *       premultiplied translucent accumulator → composite now, the pack merges it later.</li>
     *   <li>not the scene colour, and the pack <b>replaces</b> rather than accumulates (Kappa's
     *       {@code blend.gbuffers_textured_lit = off}, Sundial's {@code blend.gbuffers_textured =
     *       ONE ZERO ONE ZERO}) or writes several targets at once (Sundial's
     *       {@code DRAWBUFFERS:012}) → the pack overwrites packed material data there and decodes
     *       it later. Nothing we write is interpretable → hold the layer back to after the pack's
     *       composites.</li>
     * </ul>
     */
    private static IrisCompositeMode resolveMode(@Nullable IrisCompositeMode override, @Nullable GpuFormat format,
                                                 boolean hasSceneColor, boolean primaryIsSceneColor,
                                                 boolean accumulates, int drawBufferCount) {
        if (override == IrisCompositeMode.DISABLED) return IrisCompositeMode.DISABLED;
        if (override == IrisCompositeMode.AFTER_PACK) return IrisCompositeMode.AFTER_PACK;
        if (override == IrisCompositeMode.SCENE_REPLACE) {
            return hasSceneColor ? IrisCompositeMode.SCENE_REPLACE : IrisCompositeMode.DISABLED;
        }
        if (format == null) {
            // A program with no draw buffer at all: writing anywhere would be a guess.
            IrisCompat.degrade("TARGET", "the pack's particle program has no colour draw buffer; "
                    + "FX are composited after the pack instead");
            return IrisCompositeMode.AFTER_PACK;
        }
        if (override == IrisCompositeMode.PREMULTIPLIED_ACCUM) return IrisCompositeMode.PREMULTIPLIED_ACCUM;

        var notColour = whyNotAColourTarget(format, primaryIsSceneColor, accumulates, drawBufferCount);
        if (notColour != null) {
            IrisCompat.degrade("ENCODED_TARGET", "this pack's particle program writes packed gbuffer "
                    + "data rather than colour (" + notColour + "), so FX are composited after the "
                    + "pack's own passes — they will not receive its bloom, DOF or fog");
            return IrisCompositeMode.AFTER_PACK;
        }
        return IrisCompositeMode.PREMULTIPLIED_ACCUM;
    }

    /**
     * Why draw buffer 0 cannot be treated as a colour buffer, or null if it can.
     *
     * <p>Three independent signals, each of which alone means "packed data, not colour":
     *
     * <ul>
     *   <li><b>Not a floating-point format.</b> A pack cannot store HDR scene radiance in RGBA8, and
     *       it would not store albedo in a float buffer. BSL and Complementary declare
     *       {@code colortex0Format = R11F_G11F_B10F}; iterationT declares nothing, so colortex0 is
     *       RGBA8 — it is the albedo the pack's lighting pass reads, not the picture. Compositing
     *       there is invisible wherever the lighting pass does not run, which is exactly why FX
     *       against the sky vanished under it ({@code depth == 1.0} skips shading).</li>
     *   <li><b>The program replaces instead of blending</b> ({@code blend.<program> = off}, or a
     *       declared function whose destination factor is {@code ZERO}).</li>
     *   <li><b>It writes several targets</b> while draw buffer 0 is not the pack's scene-colour
     *       target — a gbuffer split across attachments.</li>
     * </ul>
     */
    private static @Nullable String whyNotAColourTarget(GpuFormat format, boolean primaryIsSceneColor,
                                                        boolean accumulates, int drawBufferCount) {
        if (!IrisFrameTarget.isFloat(format)) {
            return "the target is a fixed-point format, so it cannot hold HDR scene colour";
        }
        if (!accumulates) {
            return "the program replaces its target instead of blending into it";
        }
        if (drawBufferCount > 1 && !primaryIsSceneColor) {
            return drawBufferCount + " draw buffers, none of them the pack's scene colour";
        }
        return null;
    }

    /**
     * Whether the pack <b>accumulates</b> into {@code colortex} rather than overwriting it.
     *
     * <p>The test is the destination factor, not merely "is a blend function declared". Sundial
     * declares {@code blend.gbuffers_textured = ONE ZERO ONE ZERO}, which is a blend function that
     * replaces — semantically identical to {@code off}, and equally a sign that the target holds
     * data the pack overwrites rather than colour it composites into. Only a non-{@code ZERO}
     * destination factor means "the existing contents survive and mine are added to them".
     *
     * <p>A per-buffer {@code blend.<program>.colortexN} override wins over the program-wide directive:
     * {@code off} globally plus an accumulating override on one buffer is exactly how a separate
     * translucent layer is declared.
     */
    private static boolean accumulatesInto(ExtendedShaderAccessor shader, int colortex) {
        var directives = shader.photon$directives();
        if (directives != null) {
            for (var override : directives.getBufferBlendOverrides()) {
                if (override.index() == colortex) return accumulates(override.blendMode());
            }
        }
        var override = shader.photon$blendOverride();
        // no directive at all means the pack left vanilla alpha blending in place
        return override == null || accumulates(override.blendMode());
    }

    /** A null blend mode is blending turned off; a destination factor of {@code GL_ZERO} (0) replaces. */
    private static boolean accumulates(@Nullable BlendMode blendMode) {
        return blendMode != null && blendMode.dstRgb() != 0;
    }
}
