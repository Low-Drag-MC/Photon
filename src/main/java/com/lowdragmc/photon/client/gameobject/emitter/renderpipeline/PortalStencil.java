package com.lowdragmc.photon.client.gameobject.emitter.renderpipeline;

import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.postfx.runtime.SceneBlit;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * The stencil portal's buffers. The portal passes draw onto the build's colour through a framebuffer of
 * their own, whose depth-stencil texture starts as a copy of the depth the build tests against, so the
 * scene depth itself is never written. Masks draw into a coverage target sharing that depth, and a
 * fullscreen step turns the coverage into stencil. Nothing is allocated until a frame has a portal.
 */
@OnlyIn(Dist.CLIENT)
final class PortalStencil {
    private static final float COPY_DEPTH = 0, SINK = 1, OPEN = 2;

    private static int width, height;
    private static int depthStencil, interior, coverage;
    private static int portalFramebuffer, coverageFramebuffer, interiorFramebuffer;
    /** The framebuffer the portal passes draw into right now, 0 outside them. */
    private static int bound;
    private static boolean interiorDirty = true;
    private static int idleFrames;

    private PortalStencil() {
    }

    static boolean isActive() {
        return bound != 0;
    }

    /** Rebinds the framebuffer of the step drawing, after a material bound another to copy the scene. */
    static void rebind() {
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    }

    /** Onto {@code target}'s colour, over a copy of {@code sceneDepth} and an empty stencil. False when unavailable. */
    static boolean begin(RenderTarget target, int sceneDepth) {
        var shader = PhotonShaders.getPortalShader();
        if (shader == null) return false;
        allocate(target.width, target.height);
        idleFrames = 0;
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, portalFramebuffer);
        // every time: a rebuilt target can give its new colour texture the old one's name
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
                target.getColorTextureId(), 0);
        if (GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            target.bindWrite(false);
            return false;
        }
        bound = portalFramebuffer;
        GL11.glDisable(GL11.GL_STENCIL_TEST);
        RenderSystem.stencilMask(0xFF);
        RenderSystem.clearStencil(0);
        GlStateManager._clear(GL11.GL_STENCIL_BUFFER_BIT, Minecraft.ON_OSX);

        apply(shader, COPY_DEPTH, 0, sceneDepth);
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        RenderSystem.depthMask(true);
        SceneBlit.drawFullscreenQuad();
        shader.clear();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.colorMask(true, true, true, true);
        interiorDirty = true;
        return true;
    }

    /** Masks draw next, onto a cleared coverage target, depth-tested against the portal depth. */
    static void beginCoverage() {
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, coverageFramebuffer);
        bound = coverageFramebuffer;
        GL11.glDisable(GL11.GL_STENCIL_TEST);
        RenderSystem.colorMask(true, true, true, true);
        GlStateManager._clearColor(0f, 0f, 0f, 0f);
        GlStateManager._clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
        // a mask lying on the ground it opens still passes the depth test
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1f, -4f);
    }

    /** Opens portal {@code id} where the masks just drawn cover more than {@code cutoff}. */
    static void endCoverage(int id, float cutoff, boolean drew) {
        RenderSystem.polygonOffset(0f, 0f);
        RenderSystem.disablePolygonOffset();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, portalFramebuffer);
        bound = portalFramebuffer;
        // a mask may write depth
        interiorDirty = true;
        if (!drew) return;
        var shader = PhotonShaders.getPortalShader();
        apply(shader, OPEN, cutoff, coverage);
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.disableDepthTest();
        GL11.glEnable(GL11.GL_STENCIL_TEST);
        RenderSystem.stencilFunc(GL11.GL_ALWAYS, id, 0xFF);
        RenderSystem.stencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_REPLACE);
        RenderSystem.stencilMask(0xFF);
        SceneBlit.drawFullscreenQuad();
        shader.clear();
        GL11.glDisable(GL11.GL_STENCIL_TEST);
        RenderSystem.stencilMask(0);
        RenderSystem.enableDepthTest();
        RenderSystem.colorMask(true, true, true, true);
    }

    /** What draws next draws only where the stencil compares {@code func} to {@code ref}, and leaves it as it is. */
    static void restrict(int func, int ref) {
        GL11.glEnable(GL11.GL_STENCIL_TEST);
        RenderSystem.stencilFunc(func, ref, 0xFF);
        RenderSystem.stencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP);
        RenderSystem.stencilMask(0);
    }

    /** Inside every open portal the depth goes to the far plane, so what lies behind its mask can show. */
    static void sinkInteriors() {
        var shader = PhotonShaders.getPortalShader();
        apply(shader, SINK, 0, coverage);
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        RenderSystem.depthMask(true);
        restrict(GL11.GL_NOTEQUAL, 0);
        SceneBlit.drawFullscreenQuad();
        shader.clear();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.colorMask(true, true, true, true);
        interiorDirty = true;
    }

    /** A content pass drew, and may have written depth. */
    static void markInteriorDirty() {
        interiorDirty = true;
    }

    /** The portal depth as it stands, for the materials that sample the scene depth. */
    static int interiorDepth() {
        if (interiorDirty) {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, portalFramebuffer);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, interiorFramebuffer);
            GlStateManager._glBlitFrameBuffer(0, 0, width, height, 0, 0, width, height,
                    GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
            rebind();
            interiorDirty = false;
        }
        return interior;
    }

    /** Back to the plain state, bound to {@code target}. */
    static void end(RenderTarget target) {
        GL11.glDisable(GL11.GL_STENCIL_TEST);
        RenderSystem.stencilMask(0xFF);
        RenderSystem.stencilFunc(GL11.GL_ALWAYS, 0, 0xFF);
        RenderSystem.stencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP);
        RenderSystem.polygonOffset(0f, 0f);
        RenderSystem.disablePolygonOffset();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        bound = 0;
        target.bindWrite(false);
    }

    /** Frame boundary: a while without a portal gives the screen-sized buffers back. */
    static void endFrame() {
        if (depthStencil != 0 && ++idleFrames > 600) release();
    }

    private static void apply(ShaderInstance shader, float mode, float cutoff, int texture) {
        shader.setSampler("DiffuseSampler", texture);
        shader.safeGetUniform("PortalMode").set(mode);
        shader.safeGetUniform("Cutoff").set(cutoff);
        shader.apply();
    }

    private static void allocate(int w, int h) {
        if (portalFramebuffer == 0) {
            portalFramebuffer = GlStateManager.glGenFramebuffers();
            coverageFramebuffer = GlStateManager.glGenFramebuffers();
            interiorFramebuffer = GlStateManager.glGenFramebuffers();
        }
        if (depthStencil != 0 && w == width && h == height) return;
        release();
        width = w;
        height = h;
        int previous = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
        depthStencil = texture(GL30.GL_DEPTH32F_STENCIL8, GL30.GL_DEPTH_STENCIL, GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV);
        interior = texture(GL30.GL_DEPTH32F_STENCIL8, GL30.GL_DEPTH_STENCIL, GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV);
        coverage = texture(GL11.GL_RGBA8, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE);
        GlStateManager._bindTexture(previous);

        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, portalFramebuffer);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL11.GL_TEXTURE_2D, depthStencil, 0);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, coverageFramebuffer);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, coverage, 0);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL11.GL_TEXTURE_2D, depthStencil, 0);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, interiorFramebuffer);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL11.GL_TEXTURE_2D, interior, 0);
        GL11.glDrawBuffer(GL11.GL_NONE);
        GL11.glReadBuffer(GL11.GL_NONE);
    }

    private static int texture(int internalFormat, int format, int type) {
        int id = TextureUtil.generateTextureId();
        GlStateManager._bindTexture(id);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL30.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL30.GL_CLAMP_TO_EDGE);
        GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, internalFormat, width, height, 0, format, type, null);
        return id;
    }

    private static void release() {
        if (depthStencil == 0) return;
        TextureUtil.releaseTextureId(depthStencil);
        TextureUtil.releaseTextureId(interior);
        TextureUtil.releaseTextureId(coverage);
        depthStencil = interior = coverage = 0;
    }
}
