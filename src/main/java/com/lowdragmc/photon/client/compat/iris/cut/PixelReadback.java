package com.lowdragmc.photon.client.compat.iris.cut;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;

/** Reads small targets back once the GPU has got to them, a few frames later, instead of waiting for it. */
public final class PixelReadback implements AutoCloseable {

    private static final int LEAST_FRAMES = 2;

    private record Pending(int buffer, long fence, int values, int frame, Consumer<float[]> result) {
        void free() {
            GL32.glDeleteSync(fence);
            GL15.glDeleteBuffers(buffer);
        }
    }

    private final Deque<Pending> pending = new ArrayDeque<>();
    private int frame;

    /** {@code result} gets RGBA rows from the bottom up, during a later {@link #poll()}. */
    public void request(HDRTarget source, Consumer<float[]> result) {
        int values = source.width * source.height * 4;
        int buffer = GL15.glGenBuffers();
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
        GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, (long) values * Short.BYTES, GL15.GL_STREAM_READ);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, source.frameBufferId);
        GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, 4);
        GlStateManager._pixelStore(GL11.GL_PACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_PACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_PACK_SKIP_PIXELS, 0);
        // as the target has them: for any other type the driver waits, and converts them itself
        GL11.glReadPixels(0, 0, source.width, source.height, GL11.GL_RGBA, GL30.GL_HALF_FLOAT, 0L);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        pending.add(new Pending(buffer, GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0), values, frame, result));
    }

    /** Once per frame. */
    public void poll() {
        frame++;
        while (!pending.isEmpty()) {
            var next = pending.peek();
            // asking too early makes the driver hand over what it has gathered
            if (frame - next.frame < LEAST_FRAMES) return;
            int status = GL32.glClientWaitSync(next.fence, GL32.GL_SYNC_FLUSH_COMMANDS_BIT, 0);
            if (status == GL32.GL_TIMEOUT_EXPIRED) return;
            pending.remove();
            short[] halves = new short[next.values];
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, next.buffer);
            GL15.glGetBufferSubData(GL21.GL_PIXEL_PACK_BUFFER, 0, halves);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            next.free();
            float[] pixels = new float[next.values];
            for (int i = 0; i < pixels.length; i++) pixels[i] = Float.float16ToFloat(halves[i]);
            next.result.accept(pixels);
        }
    }

    public boolean idle() {
        return pending.isEmpty();
    }

    @Override
    public void close() {
        pending.forEach(Pending::free);
        pending.clear();
    }
}
