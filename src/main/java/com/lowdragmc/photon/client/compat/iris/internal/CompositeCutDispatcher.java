package com.lowdragmc.photon.client.compat.iris.internal;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import com.lowdragmc.photon.client.compat.iris.CompositeCutContext;
import com.lowdragmc.photon.client.compat.iris.CompositeCutTexture;
import com.lowdragmc.photon.client.compat.iris.CompositeCuts;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.core.mixins.iris.CompositePassAccessor;
import com.lowdragmc.photon.core.mixins.iris.FullScreenQuadRendererAccessor;
import com.lowdragmc.photon.core.mixins.iris.IrisRenderingPipelineAccessor;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.gl.blending.DepthColorStorage;
import net.irisshaders.iris.gl.program.Program;
import net.irisshaders.iris.helpers.VertexBufferHelper;
import net.irisshaders.iris.pathways.FullScreenQuadRenderer;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.targets.RenderTargets;
import net.minecraft.client.renderer.GameRenderer;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/**
 * Runs {@link CompositeCuts} from the Iris hooks and keeps the pack's GL state intact around it. A
 * state leaked into the chain breaks every later pass of the pack, not just ours, so everything a
 * listener may plausibly touch is put back to what the next pass expects.
 */
public final class CompositeCutDispatcher {

    private static final CutContext CONTEXT = new CutContext();

    private static int savedDrawFramebuffer;
    private static int savedReadFramebuffer;
    private static int savedViewportX;
    private static int savedViewportY;
    private static int savedViewportWidth;
    private static int savedViewportHeight;
    private static int savedActiveTexture;
    private static boolean savedDepthTest;
    private static boolean savedDepthMask;
    private static boolean savedCull;
    private static int savedCullFace;

    private CompositeCutDispatcher() {
    }

    /** Before pass {@code index} of the composite chain; {@code pass} is a {@code CompositeRenderer$Pass}. */
    public static void beforeCompositePass(RenderTargets renderTargets, ImmutableList<?> passes, Object pass, int index) {
        var accessor = (CompositePassAccessor) pass;
        var name = accessor.photon$name();
        if (!CompositeCuts.onCut(name)) return;
        var reads = accessor.photon$stageReadsFromAlt();
        if (reads == null) {
            // a compute-only slot: it reads what the next drawing pass, or past the last one the final pass, reads
            var finalReads = Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipelineAccessor pipeline
                    ? CompositeCutRegistry.finalReadsFromAlt(pipeline.photon$finalPassRenderer()) : null;
            reads = CompositeCutRegistry.readsFromAltAt(passes, index, finalReads);
        }
        CONTEXT.set(name, index, reads, renderTargets);
        run(true);
    }

    /** After the composite chain, before Iris' final pass. */
    public static void beforeFinalPass(IrisRenderingPipeline pipeline) {
        if (!CompositeCuts.onCut(CompositeCuts.FINAL)) return;
        var accessor = (IrisRenderingPipelineAccessor) pipeline;
        CONTEXT.set(CompositeCuts.FINAL, -1,
                CompositeCutRegistry.finalReadsFromAlt(accessor.photon$finalPassRenderer()),
                accessor.photon$renderTargets());
        run(false);
    }

    /** Inside Iris' final pass, whose quad is bound just like the composite chain's. */
    public static void beforeFinalDraw(RenderTargets renderTargets, @Nullable ImmutableSet<Integer> readsFromAlt) {
        if (!CompositeCuts.onCut(CompositeCuts.FINAL_DRAW)) return;
        CONTEXT.set(CompositeCuts.FINAL_DRAW, -1, readsFromAlt, renderTargets);
        run(true);
    }

    /** @param insideIrisQuad between {@code begin()} and {@code end()} of Iris' full screen quad */
    private static void run(boolean insideIrisQuad) {
        var quad = ((FullScreenQuadRendererAccessor) (Object) FullScreenQuadRenderer.INSTANCE).photon$quad();
        // isRenderingWorld is already false here, so a held lock leaked from earlier in the frame and
        // would silently swallow every mask a listener sets
        if (DepthColorStorage.isDepthColorLocked()) {
            IrisCompat.degrade("CUT_LOCK", "Iris held the depth/colour lock inside the composite chain; released it");
            DepthColorStorage.unlockDepthColor();
        }
        save(quad, insideIrisQuad);
        // the previous pass's sampler objects are still bound until Iris unbinds them after the computes
        Program.unbind();
        resetShaderInstanceCache();
        IrisCompat.settleBlendFunc();
        // the particle passes share the framebuffer and may have left another pipeline's texture in it
        IrisCompositeFbo.detach();
        try {
            CompositeCuts.dispatch(CONTEXT);
        } finally {
            IrisCompositeFbo.detach();
            restore(quad, insideIrisQuad);
            CONTEXT.clear();
        }
    }

    private static void save(VertexBuffer quad, boolean insideIrisQuad) {
        savedDrawFramebuffer = GlStateManager._getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        savedReadFramebuffer = GlStateManager._getInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        savedViewportX = GlStateManager.Viewport.x();
        savedViewportY = GlStateManager.Viewport.y();
        savedViewportWidth = GlStateManager.Viewport.width();
        savedViewportHeight = GlStateManager.Viewport.height();
        savedActiveTexture = GlStateManager._getActiveTexture();
        savedDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        savedDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        savedCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        savedCullFace = GlStateManager._getInteger(GL11.GL_CULL_FACE_MODE);
        if (!insideIrisQuad) {
            // between the chains nobody needs Iris' saved binding until the final pass's begin() rewrites it
            ((VertexBufferHelper) quad).saveBinding();
        }
    }

    /**
     * {@code ShaderInstance.apply()} skips {@code glUseProgram} when its static cache names the program as
     * current. Iris' passes bind programs without touching that cache, so a shader a listener applied
     * without {@code clear()} would look current at a later cut, or to vanilla drawing after the chain,
     * while another program is bound. {@code clear()} resets the cache; at a cut the position shader is
     * vanilla (Iris only overrides shaders while rendering the world) and has no samplers to unbind.
     */
    private static void resetShaderInstanceCache() {
        var shader = GameRenderer.getPositionShader();
        if (shader != null) shader.clear();
    }

    private static void restore(VertexBuffer quad, boolean insideIrisQuad) {
        Program.unbind();
        resetShaderInstanceCache();
        if (insideIrisQuad) {
            // never begin()/end(): those overwrite the binding Iris restores after the chain
            BufferUploader.reset();
            quad.bind();
        } else {
            ((VertexBufferHelper) quad).restoreBinding();
        }
        if (savedDepthTest) {
            RenderSystem.enableDepthTest();
        } else {
            RenderSystem.disableDepthTest();
        }
        RenderSystem.depthMask(savedDepthMask);
        // the next pass's blend override snapshots the current blend as the state to restore to
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
        RenderSystem.colorMask(true, true, true, true);
        if (savedCull) {
            RenderSystem.enableCull();
        } else {
            RenderSystem.disableCull();
        }
        // GlStateManager does not track the cull face; a leaked GL_FRONT culls Iris' quad in every later pass
        GL11.glCullFace(savedCullFace);
        RenderSystem.disableScissor();
        RenderSystem.disablePolygonOffset();
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFramebuffer);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedReadFramebuffer);
        RenderSystem.viewport(savedViewportX, savedViewportY, savedViewportWidth, savedViewportHeight);
        RenderSystem.activeTexture(savedActiveTexture);
    }

    private static final class CutContext implements CompositeCutContext {
        private String passName = CompositeCuts.FINAL;
        private int passIndex = -1;
        private @Nullable ImmutableSet<Integer> readsFromAlt;
        private @Nullable RenderTargets renderTargets;

        void set(String passName, int passIndex, @Nullable ImmutableSet<Integer> readsFromAlt,
                 RenderTargets renderTargets) {
            this.passName = passName;
            this.passIndex = passIndex;
            this.readsFromAlt = readsFromAlt;
            this.renderTargets = renderTargets;
        }

        void clear() {
            readsFromAlt = null;
            renderTargets = null;
        }

        @Override
        public String passName() {
            return passName;
        }

        @Override
        public int passIndex() {
            return passIndex;
        }

        @Override
        public @Nullable CompositeCutTexture colortex(int k) {
            if (renderTargets == null || readsFromAlt == null || k < 0 || k >= renderTargets.getRenderTargetCount()) {
                return null;
            }
            var target = renderTargets.get(k);
            if (target == null) return null;
            boolean alt = readsFromAlt.contains(k);
            var format = target.getInternalFormat();
            return new CompositeCutTexture(k, alt ? target.getAltTexture() : target.getMainTexture(), alt,
                    format.getGlFormat(), target.getWidth(), target.getHeight(), format.getPixelFormat().isInteger());
        }

        @Override
        public int depthTexture(int index) {
            return CompositeCutRegistry.depthTexture(renderTargets, index);
        }

        @Override
        public int framebuffer(int texture) {
            return IrisCompositeFbo.get(texture);
        }

        @Override
        public int bufferWidth() {
            return renderTargets == null ? 0 : renderTargets.getCurrentWidth();
        }

        @Override
        public int bufferHeight() {
            return renderTargets == null ? 0 : renderTargets.getCurrentHeight();
        }
    }
}
