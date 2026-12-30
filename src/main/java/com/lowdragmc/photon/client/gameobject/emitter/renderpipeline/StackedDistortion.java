package com.lowdragmc.photon.client.gameobject.emitter.renderpipeline;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import com.lowdragmc.photon.client.postfx.runtime.SceneBlit;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import javax.annotation.Nullable;

/**
 * Screen distortions that add up: a stacked distortion adds its push to a frame-sized offset buffer instead of
 * reading the scene, and the frame is bent by the sum once the effects are down. Alpha keeps the nearest depth.
 * A distortion with a colour fringe also adds push times fringe to a second attachment, made the first time one draws.
 */
@OnlyIn(Dist.CLIENT)
public final class StackedDistortion {
    /** what the depth channel clears to: must stay above kila_stack.fsh's 60000 cutoff and within fp16 */
    private static final float FAR = 65000f;
    /** frames the fringe attachment outlives the last fringed distortion */
    private static final int FRINGE_IDLE_FRAMES = 120;
    private static final int[] PUSH_ONLY = {GL30.GL_COLOR_ATTACHMENT0};
    private static final int[] PUSH_AND_FRINGE = {GL30.GL_COLOR_ATTACHMENT0, GL30.GL_COLOR_ATTACHMENT1};
    private static final float[] ZERO = new float[4];
    private static final Matrix4f INVERSE_PROJECTION = new Matrix4f();
    private static final Matrix4f DRAW_PROJECTION = new Matrix4f();
    @Nullable
    private static HDRTarget offsets;
    @Nullable
    private static HDRTarget frameCopy;
    /** offsets were added since the last bend */
    private static boolean pending;
    /** RG16F, attachment 1 of the offsets: the summed push times each distortion's fringe */
    private static int fringe;
    private static int fringeWidth;
    private static int fringeHeight;
    /** the framebuffer it is attached to: resizing the offsets makes a new one */
    private static int fringeFramebuffer;
    /** fringes were added since the last bend */
    private static boolean fringePending;
    private static boolean fringeDraw;
    private static int fringeIdleFrames;
    /** The offsets have bent the shader pack's picture of this level, with this depth, and are still the same. */
    private static boolean inPackPicture;
    private static int pictureDepth;
    /** the frame's colour alone: the bend samples the frame's depth, which must not be attached where it draws */
    private static int bendFramebuffer;

    private StackedDistortion() {
    }

    /** Whether a distortion drawing now can stack: in a build, off a shader pack or composited after it. */
    public static boolean available() {
        var pipeline = RenderPassPipeline.getCurrent();
        return pipeline != null && pipeline.supportsStackedDistortion();
    }

    /**
     * Before a stacked distortion draws: onto the offset buffer, tested against the pass's depth, adding up.
     * {@code fringed}: it writes a colour fringe too.
     */
    public static void beginDraw(boolean fringed) {
        var target = RenderPassPipeline.drawTarget();
        if (target == null) return;
        offsets = RenderPassPipeline.resize(offsets, target.width, target.height, false);
        int depth = target.hasOtherAttachedDepthTexture() ? target.getAttachedDepthTexture() : target.getDepthTextureId();
        // the name of a freed texture is given out again: it says nothing about the depth of an earlier frame. Without its
        // stencil, which nothing here tests: finding out whether it has one means asking the driver, every frame
        if (!pending || offsets.getAttachedDepthTexture() != depth) offsets.attachDepthBufferInternal(depth, false, false);
        offsets.bindWrite(false);
        if (!pending) {
            // colour only: the depth attached is the scene's
            GlStateManager._colorMask(true, true, true, true);
            GlStateManager._clearColor(0f, 0f, 0f, FAR);
            GlStateManager._clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
            pending = true;
            inPackPicture = false;
        }
        fringeDraw = fringed;
        if (fringed) attachFringe(offsets);
        DRAW_PROJECTION.set(RenderSystem.getProjectionMatrix());
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        // pushes add up; the alpha keeps the nearest depth
        GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_MIN);
        RenderSystem.depthMask(false);
    }

    /** The offsets are bound. */
    private static void attachFringe(HDRTarget target) {
        if (fringe == 0 || fringeWidth != target.width || fringeHeight != target.height) {
            releaseFringe();
            target.bindWrite(false);
            fringe = TextureUtil.generateTextureId();
            int previous = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
            GlStateManager._bindTexture(fringe);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL30.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL30.GL_CLAMP_TO_EDGE);
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RG16F, target.width, target.height, 0,
                    GL30.GL_RG, GL11.GL_FLOAT, null);
            GlStateManager._bindTexture(previous);
            fringeWidth = target.width;
            fringeHeight = target.height;
        }
        if (fringeFramebuffer != target.frameBufferId) {
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT1, GL11.GL_TEXTURE_2D, fringe, 0);
            fringeFramebuffer = target.frameBufferId;
        }
        GL20.glDrawBuffers(PUSH_AND_FRINGE);
        if (!fringePending) {
            GlStateManager._colorMask(true, true, true, true);
            GL30.glClearBufferfv(GL11.GL_COLOR, 1, ZERO);
            fringePending = true;
        }
        fringeIdleFrames = 0;
    }

    private static void releaseFringe() {
        if (fringe == 0) return;
        // deleting it detaches it from the bound framebuffer only
        if (offsets != null && fringeFramebuffer == offsets.frameBufferId) {
            int bound = GlStateManager.getBoundFramebuffer();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, offsets.frameBufferId);
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT1, GL11.GL_TEXTURE_2D, 0, 0);
            GL20.glDrawBuffers(PUSH_ONLY);
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        }
        TextureUtil.releaseTextureId(fringe);
        fringe = 0;
        fringeFramebuffer = 0;
        fringePending = false;
    }

    /** After it: back onto the build's own target. */
    public static void endDraw() {
        if (fringeDraw && offsets != null) {
            // later pushes, and the clear, are the first attachment's alone
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, offsets.frameBufferId);
            GL20.glDrawBuffers(PUSH_ONLY);
        }
        fringeDraw = false;
        RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        if (RenderPassPipeline.drawTarget() != null) RenderPassPipeline.bindDrawing();
    }

    /** Bends {@code frame} by the summed offsets and starts over; {@code depthTexture} 0 for none. Leaves {@code frame} bound. */
    public static void bend(RenderTarget frame, int depthTexture) {
        var shader = PhotonShaders.getKilaStackShader();
        if (!pending || offsets == null || shader == null) return;
        frameCopy = RenderPassPipeline.resize(frameCopy, frame.width, frame.height, false);
        frameCopy.copyColorFrom(frame);
        int viewportX = GlStateManager.Viewport.x();
        int viewportY = GlStateManager.Viewport.y();
        int viewportWidth = GlStateManager.Viewport.width();
        int viewportHeight = GlStateManager.Viewport.height();
        if (bendFramebuffer == 0) bendFramebuffer = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bendFramebuffer);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
                frame.getColorTextureId(), 0);
        RenderSystem.viewport(viewportX, viewportY, viewportWidth, viewportHeight);
        useOffsets(shader, frameCopy.getColorTextureId(), depthTexture);
        shader.apply();
        GlStateManager._disableBlend();
        GlStateManager._colorMask(true, true, true, false);
        GlStateManager._disableDepthTest();
        GlStateManager._depthMask(false);
        SceneBlit.drawFullscreenQuad();
        shader.clear();
        // a frame resized away must not live on in it
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, 0, 0);
        frame.bindWrite(false);
        RenderSystem.viewport(viewportX, viewportY, viewportWidth, viewportHeight);
        GlStateManager._depthMask(true);
        GlStateManager._colorMask(true, true, true, true);
        GlStateManager._enableDepthTest();
        GlStateManager._enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    /** The same inside a shader pack's own picture. */
    static void bend(PackScene.Canvas scene, int depthTexture) {
        var shader = PhotonShaders.getCutBendShader();
        if (!pending || offsets == null || shader == null) return;
        useOffsets(shader, scene.copy(), depthTexture);
        scene.draw(shader);
        inPackPicture = true;
        pictureDepth = depthTexture;
    }

    /**
     * For {@code dynamic_light_bent.glsl}, in what is drawn over a shader pack's finished frame by where things were in the
     * world: {@code follows} what this has bent of the pack's picture, if it has bent any.
     */
    public static void bindBent(ShaderInstance shader, boolean follows) {
        boolean bent = follows && inPackPicture && offsets != null;
        // null is what ShaderInstance.apply skips
        //noinspection DataFlowIssue
        shader.setSampler("OffsetSampler", bent ? offsets.getColorTextureId() : null);
        //noinspection DataFlowIssue
        shader.setSampler("DepthSampler", bent ? pictureDepth : null);
        if (bent) shader.safeGetUniform("U_InverseProjectionMatrix").set(DRAW_PROJECTION.invert(INVERSE_PROJECTION));
        shader.safeGetUniform("KilaStackParams").set(bent ? 1f : 0f, 0f, bent ? 1f : 0f, 0f);
    }

    /** The next level has a picture of its own. */
    static void endLevel() {
        inPackPicture = false;
    }

    private static void useOffsets(ShaderInstance shader, int picture, int depthTexture) {
        boolean fringed = fringePending && fringe != 0;
        pending = false;
        fringePending = false;
        shader.setSampler("DiffuseSampler", picture);
        shader.setSampler("OffsetSampler", offsets.getColorTextureId());
        if (depthTexture > 0) shader.setSampler("DepthSampler", depthTexture);
        if (fringed) {
            shader.setSampler("FringeSampler", fringe);
        } else {
            // null is what ShaderInstance.apply skips
            //noinspection DataFlowIssue
            shader.setSampler("FringeSampler", null);
        }
        shader.safeGetUniform("U_InverseProjectionMatrix").set(DRAW_PROJECTION.invert(INVERSE_PROJECTION));
        shader.safeGetUniform("KilaStackParams").set(depthTexture > 0 ? 1f : 0f, fringed ? 1f : 0f, 0f, 0f);
    }

    /** Frame boundary: offsets a frame never bent must not land on the next one. */
    public static void endFrame() {
        pending = false;
        inPackPicture = false;
        fringePending = false;
        if (fringe != 0 && ++fringeIdleFrames > FRINGE_IDLE_FRAMES) releaseFringe();
    }

    /** Frees every target; the next stacked distortion makes them again. For a resized window or a closed world. */
    public static void release() {
        releaseFringe();
        if (offsets != null) offsets.destroyBuffers();
        if (frameCopy != null) frameCopy.destroyBuffers();
        if (bendFramebuffer != 0) GlStateManager._glDeleteFramebuffers(bendFramebuffer);
        bendFramebuffer = 0;
        offsets = null;
        frameCopy = null;
        pending = false;
        inPackPicture = false;
    }

    /** The offsets' framebuffer, 0 while none is made: attachment 0 holds the summed push, 1 the fringe while attached. */
    public static int offsetsFramebuffer() {
        return offsets == null ? 0 : offsets.frameBufferId;
    }

    /** The fringe attachment's texture, 0 while no fringed distortion has stacked lately. */
    public static int fringeTexture() {
        return fringe;
    }

    /** Whether it holds any GL target at all. */
    public static boolean holdsTargets() {
        return offsets != null || frameCopy != null || fringe != 0 || bendFramebuffer != 0;
    }
}
