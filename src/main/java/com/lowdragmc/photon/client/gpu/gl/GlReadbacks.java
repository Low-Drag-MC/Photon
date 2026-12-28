package com.lowdragmc.photon.client.gpu.gl;

import static org.lwjgl.opengl.GL32C.*;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gpu.GpuSlice;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.lwjgl.system.MemoryUtil;

/** Copies on their way back from the GPU, in the order they were asked for. */
final class GlReadbacks {
    private record Staging(int id, int size) {
    }

    private record Pending(Staging staging, int size, long fence, Consumer<ByteBuffer> receiver) {
    }

    private final ArrayDeque<Pending> pending = new ArrayDeque<>();
    private final List<Staging> free = new ArrayList<>();

    void request(GpuSlice source, Consumer<ByteBuffer> receiver) {
        int size = Math.toIntExact(source.size());
        var staging = take(size);
        glBindBuffer(GL_COPY_READ_BUFFER, ((GlBuffer) source.buffer()).id);
        glBindBuffer(GL_COPY_WRITE_BUFFER, staging.id);
        glCopyBufferSubData(GL_COPY_READ_BUFFER, GL_COPY_WRITE_BUFFER, source.offset(), 0, size);
        glBindBuffer(GL_COPY_READ_BUFFER, 0);
        glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
        pending.add(new Pending(staging, size, glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0), receiver));
    }

    void poll() {
        while (!pending.isEmpty()) {
            var next = pending.peek();
            int status = glClientWaitSync(next.fence, 0, 0);
            if (status != GL_ALREADY_SIGNALED && status != GL_CONDITION_SATISFIED) return;
            pending.poll();
            glDeleteSync(next.fence);
            var data = MemoryUtil.memAlloc(next.size);
            try {
                glBindBuffer(GL_COPY_READ_BUFFER, next.staging.id);
                glGetBufferSubData(GL_COPY_READ_BUFFER, 0, data);
                glBindBuffer(GL_COPY_READ_BUFFER, 0);
                free.add(next.staging);
                next.receiver.accept(data);
            } catch (RuntimeException e) {
                Photon.LOGGER.error("A GPU readback failed", e);
            } finally {
                MemoryUtil.memFree(data);
            }
        }
    }

    private Staging take(int size) {
        for (int i = 0; i < free.size(); i++) {
            if (free.get(i).size >= size) return free.remove(i);
        }
        int capacity = Math.max(256, Integer.highestOneBit(Math.max(1, size - 1)) << 1);
        int id = glGenBuffers();
        glBindBuffer(GL_COPY_WRITE_BUFFER, id);
        glBufferData(GL_COPY_WRITE_BUFFER, capacity, GL_STREAM_READ);
        glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
        return new Staging(id, capacity);
    }
}
