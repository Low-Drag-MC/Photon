package com.lowdragmc.photon.client.gpu.gl;

import static org.lwjgl.opengl.GL31C.*;

import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Locale;

final class GlBuffer implements GpuBuffer {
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
        glBufferData(GL_COPY_WRITE_BUFFER, size, GL_DYNAMIC_COPY);
        glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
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
