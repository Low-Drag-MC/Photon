package com.lowdragmc.photon.client.gameobject.particle.renderer;

import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL40C;

/**
 * The triangles a draw consists of, as its vertex shader leaves them. What goes where is up to the shader, which has
 * {@code xfb_offset} on its outputs. Past the end of the buffer triangles are left out.
 */
public final class VertexCapture implements AutoCloseable {
    private int buffer;
    private int feedback;
    private long size;

    /** What it had is gone when that is more than ever before. */
    public void reserve(long bytes) {
        if (buffer == 0) {
            buffer = GL15C.glGenBuffers();
            feedback = GL40C.glGenTransformFeedbacks();
        }
        if (bytes <= size) return;
        size = bytes;
        GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, buffer);
        GL15C.glBufferData(GL15C.GL_ARRAY_BUFFER, size, GL15C.GL_DYNAMIC_COPY);
        GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, 0);
    }

    /** With the shader in use already: it cannot be changed from here on. */
    void begin() {
        GL11C.glEnable(GL30C.GL_RASTERIZER_DISCARD);
        GL40C.glBindTransformFeedback(GL40C.GL_TRANSFORM_FEEDBACK, feedback);
        GL30C.glBindBufferBase(GL30C.GL_TRANSFORM_FEEDBACK_BUFFER, 0, buffer);
        GL30C.glBeginTransformFeedback(GL11C.GL_TRIANGLES);
    }

    void end() {
        GL30C.glEndTransformFeedback();
        GL40C.glBindTransformFeedback(GL40C.GL_TRANSFORM_FEEDBACK, 0);
        GL11C.glDisable(GL30C.GL_RASTERIZER_DISCARD);
    }

    public int buffer() {
        return buffer;
    }

    /** All that was taken last, with whatever shader and vertex array are in use. */
    public void draw(int mode) {
        GL40C.glDrawTransformFeedback(mode, feedback);
    }

    @Override
    public void close() {
        if (buffer != 0) {
            GL15C.glDeleteBuffers(buffer);
            GL40C.glDeleteTransformFeedbacks(feedback);
        }
        buffer = 0;
        size = 0;
    }
}
