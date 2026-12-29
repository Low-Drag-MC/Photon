package com.lowdragmc.photon.client.gpu.gl;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.ComputeCompileException;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuLimits;
import com.lowdragmc.photon.client.gpu.GpuRange;
import com.lowdragmc.photon.client.gpu.GpuSlice;
import com.lowdragmc.photon.client.gpu.GpuTexture;
import com.lowdragmc.photon.client.gpu.GpuVolume;
import com.lowdragmc.photon.client.gpu.HazardTracker;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.ARBParallelShaderCompile;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.KHRParallelShaderCompile;

import static org.lwjgl.opengl.GL33C.*;
import static org.lwjgl.opengl.GL42C.*;
import static org.lwjgl.opengl.GL43C.*;

public final class GlDevice implements GpuDevice {
    /** Everything a buffer written by a kernel can be used as next. */
    private static final int BARRIERS = GL_SHADER_STORAGE_BARRIER_BIT | GL_UNIFORM_BARRIER_BIT | GL_COMMAND_BARRIER_BIT
            | GL_BUFFER_UPDATE_BARRIER_BIT | GL_VERTEX_ATTRIB_ARRAY_BARRIER_BIT | GL_ELEMENT_ARRAY_BARRIER_BIT
            | GL_TEXTURE_FETCH_BARRIER_BIT | GL_SHADER_IMAGE_ACCESS_BARRIER_BIT;

    @Nullable
    private static GlDevice instance;
    private static boolean probed;
    @Nullable
    private static String unsupported;

    private static final int ALL_THREADS = 0xFFFFFFFF;
    /**
     * After so many kernels the driver gets what there is so far: the system resets a GPU that is busy with one batch for
     * two seconds, which a slow one is when it has to catch up.
     */
    private static final int MOST_AT_ONCE = 24;

    private static final String LONG_ATOMICS = """
            #version 430
            #extension GL_NV_gpu_shader5 : require
            #extension GL_NV_shader_atomic_int64 : require
            layout(local_size_x = 1) in;
            layout(std430, binding = 0) buffer B { int64_t b[]; };
            void main() { atomicAdd(b[0], int64_t(1)); }
            """;

    private final GpuLimits limits;
    private final GlReadbacks readbacks = new GlReadbacks();
    private final GlTimestamps timestamps = new GlTimestamps();
    private final GlBuilds builds = new GlBuilds();
    private final int uniformBuffer = glGenBuffers();
    private final int[] samplers = new int[4];
    private long barriers;
    private long dispatches;

    private GlDevice() {
        var caps = GL.getCapabilities();
        limits = new GpuLimits(glGetInteger(GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT), caps.GL_NV_shader_atomic_int64 && builds(LONG_ATOMICS));
        if (caps.GL_KHR_parallel_shader_compile) KHRParallelShaderCompile.glMaxShaderCompilerThreadsKHR(ALL_THREADS);
        else if (caps.GL_ARB_parallel_shader_compile) ARBParallelShaderCompile.glMaxShaderCompilerThreadsARB(ALL_THREADS);
    }

    /** For what drivers claim to have: AMD's lists extensions it does not compile. */
    private static boolean builds(String glsl) {
        var pipeline = new GlComputePipeline("probe", glsl);
        try {
            pipeline.require();
            return true;
        } catch (ComputeCompileException e) {
            return false;
        } finally {
            pipeline.close();
        }
    }

    static boolean tellsWhenBuilt() {
        var caps = GL.getCapabilities();
        return caps.GL_KHR_parallel_shader_compile || caps.GL_ARB_parallel_shader_compile;
    }

    @Nullable
    public static GlDevice get() {
        if (!probed) probe();
        return instance;
    }

    /** Null also as long as nobody has asked for it. */
    @Nullable
    public static GlDevice existing() {
        return instance;
    }

    @Nullable
    public static String unsupportedReason() {
        if (!probed) probe();
        return unsupported;
    }

    private static void probe() {
        probed = true;
        var caps = GL.getCapabilities();
        // a 3.2 context (no early loading window) still has them as extensions on the drivers that matter
        if (!(caps.OpenGL43 || caps.GL_ARB_compute_shader && caps.GL_ARB_shader_storage_buffer_object
                && caps.GL_ARB_clear_buffer_object && caps.GL_ARB_shading_language_420pack && caps.GL_ARB_shader_image_load_store
                && caps.GL_ARB_program_interface_query)) {
            unsupported = "OpenGL 4.3 (compute shaders), this is " + glGetString(GL_VERSION);
        } else {
            try {
                var device = new GlDevice();
                device.createPipeline("probe", """
                        #version 430
                        layout(local_size_x = 1) in;
                        layout(std430, binding = 0) buffer B { uint b[]; };
                        void main() { b[0] = 1u; }
                        """).close();
                instance = device;
            } catch (ComputeCompileException e) {
                unsupported = "GLSL 4.30: " + e.getMessage();
            }
        }
        if (unsupported != null) Photon.LOGGER.warn("GPU simulation is off: the driver lacks {}", unsupported);
    }

    @Override
    public GpuLimits limits() {
        return limits;
    }

    @Override
    public GpuBuffer createBuffer(String label, long size) {
        return new GlBuffer(label, size);
    }

    @Override
    public GpuVolume createVolume(String label, int width, int height, int depth, int channels, FloatBuffer values) {
        return new GlVolume(label, channels == 1 ? GpuVolume.Format.R32F : channels == 2 ? GpuVolume.Format.RG16F : GpuVolume.Format.RGBA16F,
                width, height, depth, values);
    }

    @Override
    public GpuVolume createVolume(String label, GpuVolume.Format format, int width, int height, int depth) {
        return new GlVolume(label, format, width, height, depth, null);
    }

    /** A buffer a drawing backend owns, for kernels to fill. Closing the result does not delete it. */
    public GpuBuffer wrap(String label, int id, long size) {
        return new GlBuffer(label, id, size);
    }

    public static int idOf(GpuBuffer buffer) {
        if (buffer.isClosed()) throw new IllegalStateException("Buffer " + buffer.label() + " is closed");
        return ((GlBuffer) buffer).id;
    }

    @Override
    public ComputePipeline startPipeline(String label, String glsl) {
        var pipeline = new GlComputePipeline(label, glsl);
        builds.add(pipeline);
        return pipeline;
    }

    @Override
    public void timestamp(LongConsumer receiver) {
        timestamps.request(receiver);
    }

    @Override
    public void readPixels(int x, int y, int width, int height, Consumer<ByteBuffer> receiver) {
        readbacks.request(x, y, width, height, receiver);
    }

    @Override
    public void pollBuilds() {
        builds.poll();
    }

    @Override
    public void pollReadbacks() {
        readbacks.poll();
        timestamps.poll();
    }

    @Override
    public void finishReadbacks() {
        glFinish();
        readbacks.finish();
        timestamps.poll();
    }

    /** Since launch, for tests and the profiler. */
    public long barriers() {
        return barriers;
    }

    public long dispatches() {
        return dispatches;
    }

    @Override
    public void submit(CommandList list) {
        try {
            if (list.isEmpty()) return;
            var saved = new GlSavedState(list);
            try {
                run(list);
            } finally {
                saved.restore();
            }
        } finally {
            list.leftovers().forEach(GlDevice::closeQuietly);
        }
    }

    /** Has debuggers show what is ours by name. */
    public static void label(int type, int id, String label) {
        var caps = GL.getCapabilities();
        if (caps.OpenGL43 || caps.GL_KHR_debug) glObjectLabel(type, id, "photon " + label);
    }

    private static void closeQuietly(AutoCloseable resource) {
        try {
            resource.close();
        } catch (Exception e) {
            Photon.LOGGER.error("Closing a GPU resource failed", e);
        }
    }

    /** To say it once and not every frame. */
    @Nullable
    private String lastFailure;

    private void run(CommandList list) {
        var uniforms = list.uniformData();
        if (uniforms.hasRemaining()) {
            glBindBuffer(GL_UNIFORM_BUFFER, uniformBuffer);
            glBufferData(GL_UNIFORM_BUFFER, uniforms, GL_STREAM_DRAW);
        }
        var hazards = new HazardTracker();
        int program = 0, unsent = 0;
        for (var command : list.commands()) try {
            switch (command) {
                case CommandList.Dispatch dispatch -> {
                    var reads = new ArrayList<GpuRange>();
                    var writes = new ArrayList<GpuRange>();
                    for (var storage : dispatch.storages()) {
                        (storage.access().writes() ? writes : reads).add(storage.slice());
                    }
                    for (var image : dispatch.images()) {
                        (image.access().writes() ? writes : reads).add(image.volume());
                    }
                    for (var sampled : dispatch.textures()) {
                        if (sampled.volume() != null) reads.add(sampled.volume());
                    }
                    if (dispatch.indirect() != null) reads.add(dispatch.indirect());
                    if (hazards.access(reads, writes)) barrier();
                    var pipeline = (GlComputePipeline) dispatch.pipeline();
                    if (pipeline.isClosed()) throw new IllegalStateException("Kernel " + pipeline.label() + " is closed");
                    if (program != pipeline.program) {
                        program = pipeline.program;
                        glUseProgram(program);
                    }
                    if (++unsent > MOST_AT_ONCE) {
                        glFlush();
                        unsent = 1;
                    }
                    bind(dispatch);
                    dispatches++;
                    if (dispatch.indirect() != null) {
                        glBindBuffer(GL_DISPATCH_INDIRECT_BUFFER, idOf(dispatch.indirect().buffer()));
                        glDispatchComputeIndirect(dispatch.indirect().offset());
                    } else {
                        glDispatchCompute(dispatch.x(), dispatch.y(), dispatch.z());
                    }
                }
                // GL orders its own buffer commands: they only have to wait for kernels, never the other way round
                case CommandList.Upload upload -> {
                    waitForKernels(hazards, List.of(), List.of(upload.target()));
                    glBindBuffer(GL_COPY_WRITE_BUFFER, idOf(upload.target().buffer()));
                    glBufferSubData(GL_COPY_WRITE_BUFFER, upload.target().offset(), upload.data());
                    glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
                }
                case CommandList.Fill fill -> {
                    waitForKernels(hazards, List.of(), List.of(fill.target()));
                    glBindBuffer(GL_COPY_WRITE_BUFFER, idOf(fill.target().buffer()));
                    glClearBufferSubData(GL_COPY_WRITE_BUFFER, GL_R32UI, fill.target().offset(), fill.target().size(),
                            GL_RED_INTEGER, GL_UNSIGNED_INT, new int[]{fill.word()});
                    glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
                }
                case CommandList.Copy copy -> {
                    waitForKernels(hazards, List.of(copy.source()), List.of(copy.target()));
                    glBindBuffer(GL_COPY_READ_BUFFER, idOf(copy.source().buffer()));
                    glBindBuffer(GL_COPY_WRITE_BUFFER, idOf(copy.target().buffer()));
                    glCopyBufferSubData(GL_COPY_READ_BUFFER, GL_COPY_WRITE_BUFFER, copy.source().offset(),
                            copy.target().offset(), Math.min(copy.source().size(), copy.target().size()));
                    glBindBuffer(GL_COPY_READ_BUFFER, 0);
                    glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
                }
                case CommandList.Readback readback -> read(readback, hazards);
                case CommandList.Timestamp timestamp -> timestamps.request(timestamp.receiver());
            }
        } catch (RuntimeException e) {
            // the others still have to run: whoever recorded them counts on what they do
            program = 0;
            if (!String.valueOf(e.getMessage()).equals(lastFailure)) Photon.LOGGER.error("A GPU command failed", e);
            lastFailure = String.valueOf(e.getMessage());
        }
        for (var readback : list.lastReadbacks()) {
            read(readback, hazards);
        }
        if (hazards.hasUnsynchronisedWrites()) barrier();
    }

    private void read(CommandList.Readback readback, HazardTracker hazards) {
        waitForKernels(hazards, List.of(readback.source()), List.of());
        readbacks.request(readback.source(), readback.receiver());
    }

    private void waitForKernels(HazardTracker hazards, List<GpuSlice> reads, List<GpuSlice> writes) {
        if (!hazards.conflicts(reads, writes)) return;
        barrier();
        hazards.reset();
    }

    private void barrier() {
        barriers++;
        glMemoryBarrier(BARRIERS);
    }

    private void bind(CommandList.Dispatch dispatch) {
        for (var storage : dispatch.storages()) {
            var slice = storage.slice();
            glBindBufferRange(GL_SHADER_STORAGE_BUFFER, storage.binding(), idOf(slice.buffer()), slice.offset(), slice.size());
        }
        for (var uniform : dispatch.uniforms()) {
            glBindBufferRange(GL_UNIFORM_BUFFER, uniform.binding(), uniformBuffer, uniform.offset(), uniform.size());
        }
        for (var sampled : dispatch.textures()) {
            glActiveTexture(GL_TEXTURE0 + sampled.slot());
            glBindTexture(sampled.texture().volume() ? GL_TEXTURE_3D : GL_TEXTURE_2D, sampled.texture().id());
            glBindSampler(sampled.slot(), sampler(sampled.texture()));
        }
        for (var image : dispatch.images()) {
            var volume = (GlVolume) image.volume();
            glBindImageTexture(image.unit(), volume.id(), 0, true, 0, switch (image.access()) {
                case READ -> GL_READ_ONLY;
                case WRITE -> GL_WRITE_ONLY;
                case READ_WRITE -> GL_READ_WRITE;
            }, GlVolume.format(volume.format()));
        }
    }

    /** Has the next draw find {@code texture} in {@code slot}, one of {@link #FIRST_TEXTURE_SLOT} and up. */
    public void bindForDrawing(int slot, GpuTexture texture) {
        int active = glGetInteger(GL_ACTIVE_TEXTURE);
        glActiveTexture(GL_TEXTURE0 + slot);
        glBindTexture(texture.volume() ? GL_TEXTURE_3D : GL_TEXTURE_2D, texture.id());
        glBindSampler(slot, sampler(texture));
        glActiveTexture(active);
    }

    private int sampler(GpuTexture texture) {
        int index = (texture.linear() ? 1 : 0) | (texture.repeat() ? 2 : 0);
        if (samplers[index] == 0) {
            int id = glGenSamplers();
            int filter = texture.linear() ? GL_LINEAR : GL_NEAREST;
            int wrap = texture.repeat() ? GL_REPEAT : GL_CLAMP_TO_EDGE;
            glSamplerParameteri(id, GL_TEXTURE_MIN_FILTER, filter);
            glSamplerParameteri(id, GL_TEXTURE_MAG_FILTER, filter);
            glSamplerParameteri(id, GL_TEXTURE_WRAP_S, wrap);
            glSamplerParameteri(id, GL_TEXTURE_WRAP_T, wrap);
            glSamplerParameteri(id, GL_TEXTURE_WRAP_R, wrap);
            samplers[index] = id;
        }
        return samplers[index];
    }
}
