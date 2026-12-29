package com.lowdragmc.photon.client.vfx.render;

import static org.lwjgl.opengl.GL33C.*;

import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.mojang.blaze3d.platform.GlStateManager;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * The pictures the surface of a liquid is made from. There is one set of them, for all liquids are drawn one after the
 * other; of a set that is larger than needed only the first corner is used.
 */
final class LiquidTargets {
    /** In frames without a liquid until it is given up. */
    private static final int PATIENCE = 300;

    @Nullable
    private static LiquidTargets current;
    private static int usedAt;

    final int width, height;
    /** How far the nearest drop is for each pixel, 0 for none; the same evened out. */
    final int front, even;
    private final int between;
    /** The grain of a particle that is seen there. */
    final int grain;
    /** Sums over all drops, half as large: colour and weight; how much of it there is, foam, glow, and what is not faded; light, and bubbles in the foam. */
    final int colors, amounts, light;
    private final int depth;
    final int frontFrame, grainFrame, betweenFrame, evenFrame, sumFrame;
    private final List<Integer> textures = new ArrayList<>(), frames = new ArrayList<>();

    private LiquidTargets(int width, int height) {
        this.width = width;
        this.height = height;
        int bound = GlStateManager.getBoundFramebuffer();
        front = texture(GL_R32F, width, height, GL_NEAREST);
        between = texture(GL_R32F, width, height, GL_NEAREST);
        even = texture(GL_R32F, width, height, GL_NEAREST);
        grain = texture(GL_RGBA8, width, height, GL_NEAREST);
        colors = texture(GL_RGBA16F, half(width), half(height), GL_LINEAR);
        amounts = texture(GL_RGBA16F, half(width), half(height), GL_LINEAR);
        light = texture(GL_RGBA16F, half(width), half(height), GL_LINEAR);
        depth = glGenRenderbuffers();
        glBindRenderbuffer(GL_RENDERBUFFER, depth);
        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT32F, width, height);
        glBindRenderbuffer(GL_RENDERBUFFER, 0);
        frontFrame = frame(true, front);
        grainFrame = frame(true, front, grain);
        betweenFrame = frame(false, between);
        evenFrame = frame(false, even);
        sumFrame = frame(false, colors, amounts, light);
        GlStateManager._glBindFramebuffer(GL_FRAMEBUFFER, bound);
    }

    static int half(int size) {
        return (size + 1) / 2;
    }

    int between() {
        return between;
    }

    /** With at least so many pixels each way. */
    static LiquidTargets get(int width, int height) {
        usedAt = VFXScheduler.frames();
        if (current != null && current.width >= width && current.height >= height) return current;
        int wide = current == null ? width : Math.max(width, current.width), high = current == null ? height : Math.max(height, current.height);
        release();
        return current = new LiquidTargets(wide, high);
    }

    static void sweep() {
        if (current != null && VFXScheduler.frames() - usedAt > PATIENCE) release();
    }

    private static void release() {
        if (current == null) return;
        current.frames.forEach(GlStateManager::_glDeleteFramebuffers);
        current.textures.forEach(GlStateManager::_deleteTexture);
        glDeleteRenderbuffers(current.depth);
        current = null;
    }

    private int texture(int format, int width, int height, int filter) {
        int id = GlStateManager._genTexture();
        textures.add(id);
        GlStateManager._bindTexture(id);
        boolean bytes = format == GL_RGBA8;
        int channels = format == GL_R32F ? GL_RED : GL_RGBA;
        glTexImage2D(GL_TEXTURE_2D, 0, format, width, height, 0, channels, bytes ? GL_UNSIGNED_BYTE : GL_FLOAT, 0L);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        GlStateManager._bindTexture(0);
        return id;
    }

    private int frame(boolean deep, int... colors) {
        int id = GlStateManager.glGenFramebuffers();
        frames.add(id);
        GlStateManager._glBindFramebuffer(GL_FRAMEBUFFER, id);
        var buffers = new int[colors.length];
        for (int i = 0; i < colors.length; i++) {
            buffers[i] = GL_COLOR_ATTACHMENT0 + i;
            glFramebufferTexture2D(GL_FRAMEBUFFER, buffers[i], GL_TEXTURE_2D, colors[i], 0);
        }
        if (deep) glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth);
        glDrawBuffers(buffers);
        int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
        if (status != GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("A framebuffer for liquids is incomplete: " + status);
        return id;
    }
}
