package com.lowdragmc.photon.client.gpu.gl;

import static org.lwjgl.opengl.GL43C.*;

import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Locale;

final class GlBuffer implements GpuBuffer {
    /** From which size on it is worth asking the driver whether there was room for it. */
    private static final long LARGE = 1 << 24;

    final int id;
    private final String label;
    private final long size;
    private final boolean owned;
    private boolean closed;

    GlBuffer(String label, long size) {
        RenderSystem.assertOnRenderThread();
        if (size <= 0) throw new IllegalArgumentException(String.format(Locale.ROOT, "Buffer %s of %d bytes", label, size));
        this.label = label;
        this.size = size;
        this.owned = true;
        this.id = glGenBuffers();
        glBindBuffer(GL_COPY_WRITE_BUFFER, id);
        boolean large = size >= LARGE;
        for (int i = 0; large && i < 8 && glGetError() != GL_NO_ERROR; i++) ;
        glBufferData(GL_COPY_WRITE_BUFFER, size, GL_DYNAMIC_COPY);
        boolean failed = large && glGetError() == GL_OUT_OF_MEMORY;
        glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
        if (failed) {
            glDeleteBuffers(id);
            throw new IllegalStateException(String.format(Locale.ROOT, "The GPU has no %d MB left for %s", size >> 20, label));
        }
        GlDevice.label(GL_BUFFER, id, label);
    }

    /** Someone else's buffer: closing this one leaves it alone. */
    GlBuffer(String label, int id, long size) {
        this.label = label;
        this.id = id;
        this.size = size;
        this.owned = false;
    }

    @Override
    public String label() {
        return label;
    }

    @Override
    public long size() {
        return size;
    }

    @Override
    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (!owned) return;
        if (RenderSystem.isOnRenderThread()) {
            glDeleteBuffers(id);
        } else {
            RenderSystem.recordRenderCall(() -> glDeleteBuffers(id));
        }
    }
}
