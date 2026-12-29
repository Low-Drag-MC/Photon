package com.lowdragmc.photon.client.gpu.gl;

import com.lowdragmc.photon.client.gpu.GpuTexture;
import com.lowdragmc.photon.client.gpu.GpuVolume;
import java.nio.FloatBuffer;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;

import static org.lwjgl.opengl.GL30.*;

final class GlVolume implements GpuVolume {
    private static final int[] UNPACKING = {GL_UNPACK_ALIGNMENT, GL_UNPACK_ROW_LENGTH, GL_UNPACK_IMAGE_HEIGHT, GL_UNPACK_SKIP_PIXELS,
            GL_UNPACK_SKIP_ROWS, GL_UNPACK_SKIP_IMAGES};
    private final String label;
    private final Format format;
    private final int width, height, depth;
    private int id;

    GlVolume(String label, Format format, int width, int height, int depth, @Nullable FloatBuffer values) {
        this.label = label;
        this.format = format;
        this.width = width;
        this.height = height;
        this.depth = depth;
        var saved = new int[UNPACKING.length];
        for (int i = 0; i < saved.length; i++) {
            saved[i] = glGetInteger(UNPACKING[i]);
            glPixelStorei(UNPACKING[i], UNPACKING[i] == GL_UNPACK_ALIGNMENT ? 4 : 0);
        }
        int buffer = glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        int bound = glGetInteger(GL_TEXTURE_BINDING_3D);
        id = glGenTextures();
        glBindTexture(GL_TEXTURE_3D, id);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAX_LEVEL, 0);
        for (int i = 0; i < 8 && glGetError() != GL_NO_ERROR; i++) ;
        glTexImage3D(GL_TEXTURE_3D, 0, format(format), width, height, depth, 0, switch (format) {
            case R8, R16F, R32F -> GL_RED;
            case RG16F -> GL_RG;
            case RGBA16F -> GL_RGBA;
        }, GL_FLOAT, values);
        int error = glGetError();
        GlDevice.label(GL_TEXTURE, id, label);
        glBindTexture(GL_TEXTURE_3D, bound);
        GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, buffer);
        for (int i = 0; i < saved.length; i++) {
            glPixelStorei(UNPACKING[i], saved[i]);
        }
        if (error != GL_NO_ERROR) {
            close();
            throw new IllegalStateException(String.format(Locale.ROOT, "No %s of %d x %d x %d: %s", label, width, height, depth,
                    error == GL_OUT_OF_MEMORY ? "the GPU has no memory left" : "OpenGL error " + error));
        }
    }

    static int format(Format format) {
        return switch (format) {
            case R8 -> GL_R8;
            case R16F -> GL_R16F;
            case RG16F -> GL_RG16F;
            case R32F -> GL_R32F;
            case RGBA16F -> GL_RGBA16F;
        };
    }

    int id() {
        if (id == 0) throw new IllegalStateException("Volume " + label + " is closed");
        return id;
    }

    @Override
    public Format format() {
        return format;
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public int depth() {
        return depth;
    }

    @Override
    public GpuTexture sampled(boolean linear, boolean repeat) {
        return new GpuTexture(id(), linear, repeat, true);
    }

    @Override
    public boolean isClosed() {
        return id == 0;
    }

    @Override
    public void close() {
        if (id != 0) glDeleteTextures(id);
        id = 0;
    }
}
