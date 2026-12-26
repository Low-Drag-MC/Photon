package com.lowdragmc.photon.client.compat.iris.internal;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.compat.iris.CompositeCuts;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.core.mixins.iris.FullScreenQuadRendererAccessor;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.irisshaders.iris.gl.blending.DepthColorStorage;
import net.irisshaders.iris.gl.program.Program;
import net.irisshaders.iris.helpers.VertexBufferHelper;
import net.irisshaders.iris.pathways.FullScreenQuadRenderer;
import net.minecraft.client.renderer.GameRenderer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/**
 * Draws at the {@link CompositeCuts} from the Iris hooks and keeps the pack's GL state intact around it. A
 * state leaked into the chain breaks every later pass of the pack, not just ours, so everything that
 * may plausibly be touched is put back to what the next pass expects.
 *
 * <p>What is drawn there must still
 * <ul>
 *   <li>bind textures and programs only through {@code RenderSystem}/{@code GlStateManager}: Iris skips
 *       a texture bind when the cached binding already matches, so a raw bind makes the pack sample ours;</li>
 *   <li>put back any SSBO, UBO or image binding it borrows: the pack binds its own once per pipeline;</li>
 *   <li>put back any stencil state it changes;</li>
 *   <li>draw through {@link IrisCompositeFbo}, never the pass's own framebuffer, which targets the other half.</li>
 * </ul>
 */
public final class CompositeCutDispatcher {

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

    /** Before a pass of the composite chain. */
    public static void beforeCompositePass(String name) {
        at(name, true);
    }

    /** After the composite chain, before Iris' final pass. */
    public static void beforeFinalPass() {
        at(CompositeCuts.FINAL, false);
    }

    /** Inside Iris' final pass, whose quad is bound just like the composite chain's. */
    public static void beforeFinalDraw() {
        at(CompositeCuts.FINAL_DRAW, true);
    }

    /** @param insideIrisQuad between {@code begin()} and {@code end()} of Iris' full screen quad */
    private static void at(String cut, boolean insideIrisQuad) {
        if (!CompositeCutRegistry.INSTANCE.wants(cut)) return;
        var quad = ((FullScreenQuadRendererAccessor) (Object) FullScreenQuadRenderer.INSTANCE).photon$quad();
        // isRenderingWorld is already false here, so a held lock leaked from earlier in the frame and
        // would silently swallow every mask that is set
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
            CompositeCutRegistry.INSTANCE.beforePass(cut);
        } catch (Throwable t) {
            // the pack is given up by then; nothing thrown here may reach its chain
            Photon.LOGGER.error("Could not clean up after giving up the shader pack at {}", cut, t);
        } finally {
            IrisCompositeFbo.detach();
            restore(quad, insideIrisQuad);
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
     * current. Iris' passes bind programs without touching that cache, so a shader applied here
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
}
