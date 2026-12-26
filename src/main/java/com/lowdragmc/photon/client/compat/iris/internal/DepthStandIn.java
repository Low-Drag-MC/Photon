package com.lowdragmc.photon.client.compat.iris.internal;

import com.lowdragmc.photon.client.compat.iris.cut.DistanceFade;
import com.lowdragmc.photon.client.compat.iris.cut.TonePatches;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL42;

/**
 * What a pass of the pack is given for the scene's depth while it draws patches: as large as the screen and the same
 * everywhere, or the patches would show as what lies behind them does.
 */
final class DepthStandIn implements AutoCloseable {
    private int texture;
    private int framebuffer;
    private int width;
    private int height;

    /** All of it near. */
    int near() {
        var screen = PackStep.screen();
        if (texture == 0 || width != screen.width || height != screen.height) {
            create(screen.width, screen.height);
            clear();
        }
        return texture;
    }

    /** The same, but for a square with the distances of {@link DistanceFade}, until it is {@link #clearSquare cleared}. */
    int distances(int x, int y) {
        near();
        DistanceFade.drawDepths(framebuffer, x, y, width, height, CapturedRenderingState.INSTANCE.getGbufferProjection());
        return texture;
    }

    void clearSquare(int x, int y) {
        RenderSystem.enableScissor(x, y, TonePatches.SIZE, TonePatches.SIZE);
        clear();
        RenderSystem.disableScissor();
    }

    private void clear() {
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        RenderSystem.colorMask(true, true, true, true);
        GL30.glClearBufferfv(GL11.GL_COLOR, 0, new float[]{DistanceFade.NEAREST_DEPTH, 0, 0, 0});
    }

    private void create(int width, int height) {
        close();
        texture = GlStateManager._genTexture();
        int bound = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager._bindTexture(texture);
        GL42.glTexStorage2D(GL11.GL_TEXTURE_2D, 1, GL30.GL_R32F, width, height);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._bindTexture(bound);
        framebuffer = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
        this.width = width;
        this.height = height;
    }

    @Override
    public void close() {
        if (framebuffer != 0) GlStateManager._glDeleteFramebuffers(framebuffer);
        if (texture != 0) GlStateManager._deleteTexture(texture);
        framebuffer = texture = 0;
    }
}
