package com.lowdragmc.photon.client.gpu;

import com.lowdragmc.photon.client.gpu.gl.GlDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import org.jetbrains.annotations.Nullable;

/**
 * The compute side of the GPU, and the only thing the simulation knows about it. Everything runs on the render thread.
 *
 * <p>The rule that keeps this portable: callers describe what a dispatch reads and writes, the backend decides on
 * barriers, descriptor writes and state. Nothing above this package names a GL object, except where a drawing backend
 * hands its own vertex buffers in ({@link GlDevice#wrap}).</p>
 */
public interface GpuDevice {

    /**
     * The {@code binding} a kernel's first texture has. Buffers count from 0, each kind for itself; textures start
     * above the units Minecraft, Iris and Photon's materials leave their own bound to.
     */
    int FIRST_TEXTURE_SLOT = 48;

    /** Null where the driver has no compute shaders. */
    @Nullable
    static GpuDevice get() {
        RenderSystem.assertOnRenderThread();
        return GlDevice.get();
    }

    /** To be called once a frame. Does not make a device for it. */
    static void frameBegins() {
        var device = GlDevice.existing();
        if (device == null) return;
        device.pollBuilds();
        device.pollReadbacks();
    }

    static boolean isSupported() {
        return get() != null;
    }

    @Nullable
    static String unsupportedReason() {
        RenderSystem.assertOnRenderThread();
        return GlDevice.unsupportedReason();
    }

    GpuLimits limits();

    /** A buffer with undefined contents. */
    GpuBuffer createBuffer(String label, long size);

    /**
     * A texture of {@code width * height * depth} texels, x running fastest, with 1, 2 or 4 floats each. One float is kept as
     * it is, more of them at half precision.
     */
    GpuVolume createVolume(String label, int width, int height, int depth, int channels, FloatBuffer values);

    /** One with undefined contents, for kernels to fill. */
    GpuVolume createVolume(String label, GpuVolume.Format format, int width, int height, int depth);

    /** Has it built beside the game, a bit every frame: see {@link ComputePipeline#isReady}. */
    ComputePipeline startPipeline(String label, String glsl);

    default ComputePipeline createPipeline(String label, String glsl) throws ComputeCompileException {
        var pipeline = startPipeline(label, glsl);
        try {
            pipeline.require();
        } catch (ComputeCompileException e) {
            pipeline.close();
            throw e;
        }
        return pipeline;
    }

    /**
     * Runs the recorded commands in order and leaves the GPU state as it found it. Results are visible to whatever is
     * drawn next. The list must not be used again.
     */
    void submit(CommandList commands);

    /** {@link CommandList#timestamp} for what is drawn outside of any list. */
    void timestamp(LongConsumer receiver);

    /** What is drawn there of the current framebuffer, for later: RGBA bytes, rows from the bottom up. */
    void readPixels(int x, int y, int width, int height, Consumer<ByteBuffer> receiver);

    /** Goes on with what {@link #startPipeline} was asked for, for a few milliseconds. */
    void pollBuilds();

    /** Delivers the {@link CommandList#readback} results that have arrived since. Never waits. */
    void pollReadbacks();

    /** Delivers all of them, for work that may wait. */
    void finishReadbacks();
}
