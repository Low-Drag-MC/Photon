package com.lowdragmc.photon.client.gpu.gl;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gpu.GpuSlice;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.opengl.GL32C.*;
import static org.lwjgl.opengl.GL43C.GL_BUFFER;
import static org.lwjgl.opengl.GL44C.GL_CLIENT_STORAGE_BIT;
import static org.lwjgl.opengl.GL44C.GL_MAP_COHERENT_BIT;
import static org.lwjgl.opengl.GL44C.GL_MAP_PERSISTENT_BIT;
import static org.lwjgl.opengl.GL44C.glBufferStorage;

/** Copies on their way back from the GPU, in the order they were asked for. */
final class GlReadbacks {
    private static final int LARGEST_KEPT = 1 << 20;
    private static final int MOST_KEPT = 64;
    private static final int[] PACKING = {GL_PACK_ALIGNMENT, GL_PACK_ROW_LENGTH, GL_PACK_SKIP_PIXELS, GL_PACK_SKIP_ROWS};
    /** In nanoseconds. */
    private static final long LONGEST_WAIT = 10_000_000_000L;

    /**
     * @param mapped what is in it, there to be read as soon as the copy is done. Asking the driver for it instead makes
     *               some of them, AMD's for one, finish everything that was sent to the GPU since. Null without the means
     */
    private record Staging(int id, int size, @Nullable ByteBuffer mapped) {
        private static final int ACCESS = GL_MAP_READ_BIT | GL_MAP_PERSISTENT_BIT | GL_MAP_COHERENT_BIT;

        static Staging create(int size) {
            var caps = GL.getCapabilities();
            boolean lasting = caps.OpenGL44 || caps.GL_ARB_buffer_storage;
            int id = glGenBuffers();
            glBindBuffer(GL_COPY_WRITE_BUFFER, id);
            if (lasting) glBufferStorage(GL_COPY_WRITE_BUFFER, size, ACCESS | GL_CLIENT_STORAGE_BIT);
            else glBufferData(GL_COPY_WRITE_BUFFER, size, GL_STREAM_READ);
            var mapped = lasting ? glMapBufferRange(GL_COPY_WRITE_BUFFER, 0, size, ACCESS) : null;
            glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
            GlDevice.label(GL_BUFFER, id, "readback");
            return new Staging(id, size, mapped);
        }

        void read(ByteBuffer target) {
            if (mapped != null) {
                MemoryUtil.memCopy(MemoryUtil.memAddress(mapped), MemoryUtil.memAddress(target), target.remaining());
                return;
            }
            glBindBuffer(GL_COPY_READ_BUFFER, id);
            glGetBufferSubData(GL_COPY_READ_BUFFER, 0, target);
            glBindBuffer(GL_COPY_READ_BUFFER, 0);
        }
    }

    private record Copy(Staging staging, int size, Consumer<ByteBuffer> receiver) {
    }

    /** @param last whether it is the last one behind this fence */
    private record Pending(Copy copy, long fence, boolean last) {
    }

    private final List<Copy> unfenced = new ArrayList<>();
    private final ArrayDeque<Pending> pending = new ArrayDeque<>();
    /** The fence the GPU is known to have passed while some behind it are still to be delivered, or 0. */
    private long passed;
    private final List<Staging> free = new ArrayList<>();

    void request(GpuSlice source, Consumer<ByteBuffer> receiver) {
        int size = Math.toIntExact(source.size());
        var staging = take(size);
        glBindBuffer(GL_COPY_READ_BUFFER, ((GlBuffer) source.buffer()).id);
        glBindBuffer(GL_COPY_WRITE_BUFFER, staging.id);
        glCopyBufferSubData(GL_COPY_READ_BUFFER, GL_COPY_WRITE_BUFFER, source.offset(), 0, size);
        glBindBuffer(GL_COPY_READ_BUFFER, 0);
        glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
        unfenced.add(new Copy(staging, size, receiver));
    }

    void request(int x, int y, int width, int height, Consumer<ByteBuffer> receiver) {
        int size = width * height * 4;
        var staging = take(size);
        var saved = new int[PACKING.length];
        for (int i = 0; i < saved.length; i++) {
            saved[i] = glGetInteger(PACKING[i]);
            glPixelStorei(PACKING[i], PACKING[i] == GL_PACK_ALIGNMENT ? 4 : 0);
        }
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING), buffer = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
        glBindBuffer(GL_PIXEL_PACK_BUFFER, staging.id);
        glReadPixels(x, y, width, height, GL_RGBA, GL_UNSIGNED_BYTE, 0);
        glBindBuffer(GL_PIXEL_PACK_BUFFER, buffer);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
        for (int i = 0; i < saved.length; i++) glPixelStorei(PACKING[i], saved[i]);
        unfenced.add(new Copy(staging, size, receiver));
        fence();
    }

    /** One fence for all that were asked for since the last: drivers take their time for each. */
    void fence() {
        if (unfenced.isEmpty()) return;
        long fence = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        for (int i = 0; i < unfenced.size(); i++) pending.add(new Pending(unfenced.get(i), fence, i == unfenced.size() - 1));
        unfenced.clear();
    }

    void poll() {
        deliver(0);
    }

    /** Even after glFinish a driver can take a moment to say that a fence was passed. */
    void finish() {
        deliver(LONGEST_WAIT);
    }

    private void deliver(long wait) {
        while (!pending.isEmpty()) {
            var next = pending.peek();
            if (next.fence != passed) {
                int status = glClientWaitSync(next.fence, wait > 0 ? GL_SYNC_FLUSH_COMMANDS_BIT : 0, wait);
                if (status != GL_ALREADY_SIGNALED && status != GL_CONDITION_SATISFIED) return;
                passed = next.fence;
            }
            pending.poll();
            if (next.last) {
                glDeleteSync(next.fence);
                passed = 0;
            }
            var copy = next.copy;
            var data = MemoryUtil.memAlloc(copy.size);
            try {
                copy.staging.read(data);
                giveBack(copy.staging);
                copy.receiver.accept(data);
            } catch (RuntimeException e) {
                Photon.LOGGER.error("A GPU readback failed", e);
            } finally {
                MemoryUtil.memFree(data);
            }
        }
    }

    private void giveBack(Staging staging) {
        if (staging.size > LARGEST_KEPT || free.size() >= MOST_KEPT) glDeleteBuffers(staging.id);
        else free.add(staging);
    }

    private Staging take(int size) {
        for (int i = 0; i < free.size(); i++) {
            if (free.get(i).size >= size) return free.remove(i);
        }
        return Staging.create(Math.max(256, Integer.highestOneBit(Math.max(1, size - 1)) << 1));
    }
}
