package com.lowdragmc.photon.client.compat.iris.internal;

import com.mojang.blaze3d.platform.GlStateManager;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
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

    /**
     * Returns {@link #texture()}, whose lower left pixel is now the one at {@code x}, {@code y}.
     *
     * @throws UnsupportedOperationException if the driver does not copy this texture
     */
    int take(int source, int x, int y, int width, int height) {
        int format = formats.computeIfAbsent(source, texture -> sized(parameter(texture, GL11.GL_TEXTURE_INTERNAL_FORMAT)));
        boolean first = copy == 0 || this.format != format || this.width != width || this.height != height;
        if (first) {
            // errors of others; a lost context has no end of them
            for (int i = 0; i < 16 && GL11.glGetError() != GL11.GL_NO_ERROR; i++) ;
            create(format, width, height);
        }
        GL43.glCopyImageSubData(source, GL11.GL_TEXTURE_2D, 0, x, y, 0, copy, GL11.GL_TEXTURE_2D, 0, 0, 0, 0, width, height, 1);
        if (first && GL11.glGetError() != GL11.GL_NO_ERROR) {
            delete();
            throw new UnsupportedOperationException("a texture of format 0x%x cannot be copied".formatted(format));
        }
        this.source = source;
        this.x = x;
        this.y = y;
        return copy;
    }

    private void create(int format, int width, int height) {
        delete();
        copy = GlStateManager._genTexture();
        int bound = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager._bindTexture(copy);
        GL42.glTexStorage2D(GL11.GL_TEXTURE_2D, 1, format, width, height);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._bindTexture(bound);
        this.format = format;
        this.width = width;
        this.height = height;
    }

    /** Iris makes a buffer of no declared format an unsized one, and drivers name it as it was asked for. */
    private static int sized(int format) {
        return switch (format) {
            case GL11.GL_RGBA -> GL11.GL_RGBA8;
            case GL11.GL_RGB -> GL11.GL_RGB8;
            default -> format;
        };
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
