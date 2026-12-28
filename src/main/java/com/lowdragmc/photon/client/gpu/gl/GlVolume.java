package com.lowdragmc.photon.client.gpu.gl;

import com.lowdragmc.photon.client.gpu.GpuTexture;
import com.lowdragmc.photon.client.gpu.GpuVolume;
import java.nio.FloatBuffer;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;

import static org.lwjgl.opengl.GL30.*;

final class GlVolume implements GpuVolume {
    private static final int[] UNPACKING = {GL_UNPACK_ALIGNMENT, GL_UNPACK_ROW_LENGTH, GL_UNPACK_IMAGE_HEIGHT, GL_UNPACK_SKIP_PIXELS,
            GL_UNPACK_SKIP_ROWS, GL_UNPACK_SKIP_IMAGES};
    private int id;

    GlVolume(String label, int width, int height, int depth, int channels, FloatBuffer values) {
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
        glTexImage3D(GL_TEXTURE_3D, 0, channels == 1 ? GL_R32F : channels == 2 ? GL_RG16F : GL_RGBA16F, width, height, depth, 0,
                channels == 1 ? GL_RED : channels == 2 ? GL_RG : GL_RGBA, GL_FLOAT, values);
        GlDevice.label(GL_TEXTURE, id, label);
        glBindTexture(GL_TEXTURE_3D, bound);
        GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, buffer);
        for (int i = 0; i < saved.length; i++) {
            glPixelStorei(UNPACKING[i], saved[i]);
        }
    }

    @Override
    public GpuTexture sampled(boolean linear, boolean repeat) {
        return new GpuTexture(id, linear, repeat, true);
    }

    @Override
    public void close() {
        if (id != 0) glDeleteTextures(id);
        id = 0;
    }
}
