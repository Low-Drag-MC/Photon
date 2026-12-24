package com.lowdragmc.photon.client.compat.iris.internal;

import com.mojang.blaze3d.platform.GlStateManager;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GL43;

/** A copy of a piece of one of the pack's textures, bit for bit and in the texture's own format. */
final class TextureCopy implements AutoCloseable {
    // the pack's textures keep their formats, and asking makes the driver wait for everything it still has to do
    private final Int2IntMap formats = new Int2IntOpenHashMap();
    private int copy;
    private int format;
    private int width;
    private int height;
    // where the last copy came from; 0 once it was put back
    private int source;
    private int x;
    private int y;

    static boolean supported() {
        var capabilities = GL.getCapabilities();
        return capabilities.OpenGL43 || capabilities.GL_ARB_copy_image && capabilities.GL_ARB_texture_storage;
    }

    /** Returns {@link #texture()}, whose lower left pixel is now the one at {@code x}, {@code y}. */
    int take(int source, int x, int y, int width, int height) {
        // the real one: what the pack asked for may be unsized, and cannot be copied to
        int format = formats.computeIfAbsent(source, texture -> parameter(texture, GL11.GL_TEXTURE_INTERNAL_FORMAT));
        if (copy == 0 || this.format != format || this.width != width || this.height != height) {
            delete();
            copy = GlStateManager._genTexture();
            int bound = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
            GlStateManager._bindTexture(copy);
            GL42.glTexStorage2D(GL11.GL_TEXTURE_2D, 1, format, width, height);
            GlStateManager._bindTexture(bound);
            this.format = format;
            this.width = width;
            this.height = height;
        }
        GL43.glCopyImageSubData(source, GL11.GL_TEXTURE_2D, 0, x, y, 0, copy, GL11.GL_TEXTURE_2D, 0, 0, 0, 0, width, height, 1);
        this.source = source;
        this.x = x;
        this.y = y;
        return copy;
    }

    int texture() {
        return copy;
    }

    void putBack() {
        if (source == 0) return;
        GL43.glCopyImageSubData(copy, GL11.GL_TEXTURE_2D, 0, 0, 0, 0, source, GL11.GL_TEXTURE_2D, 0, x, y, 0, width, height, 1);
        source = 0;
    }

    static int parameter(int texture, int parameter) {
        int bound = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager._bindTexture(texture);
        int value = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, parameter);
        GlStateManager._bindTexture(bound);
        return value;
    }

    private void delete() {
        if (copy != 0) GlStateManager._deleteTexture(copy);
        copy = 0;
        source = 0;
    }

    @Override
    public void close() {
        delete();
        formats.clear();
    }
}
