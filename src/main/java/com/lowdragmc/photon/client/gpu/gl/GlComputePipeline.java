package com.lowdragmc.photon.client.gpu.gl;

import com.lowdragmc.photon.client.ShaderBuild;
import com.lowdragmc.photon.client.gpu.ComputeCompileException;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import java.util.concurrent.CountDownLatch;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.KHRParallelShaderCompile;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.opengl.GL20C.*;
import static org.lwjgl.opengl.GL41C.*;
import static org.lwjgl.opengl.GL43C.GL_COMPUTE_SHADER;
import static org.lwjgl.opengl.GL43C.GL_PROGRAM;

final class GlComputePipeline implements ComputePipeline {
    private final String label;
    /** 0 until the driver has begun with it. */
    int program;
    /** Until it is known to have built. */
    @Nullable
    private String glsl;
    private int shader;
    /** Whoever builds it: the first to ask, the render thread or that of {@link GlBuilds}. */
    private boolean claimed;
    /** What the thread of {@link GlBuilds} makes of it. Null as long as it has nothing to do with it. */
    @Nullable
    private volatile Apart apart;
    /** Whether the driver has said how it went. */
    private boolean taken;
    private boolean closed;

    GlComputePipeline(String label, String glsl) {
        this.label = label;
        this.glsl = glsl;
    }

    /** The same built in a context of its own, of which only the binary gets out. */
    static final class Apart {
        private final String glsl;
        private final CountDownLatch done = new CountDownLatch(1);
        private int shader, program;
        private int format;
        /** Null when it did not build: the game's own context is to say why. */
        @Nullable
        private ByteBuffer binary;

        private Apart(String glsl) {
            this.glsl = glsl;
        }

        /**
         * One step further, if the driver is ready for it. True when there is none left. To wait in a call of the driver
         * would hold up those of all other contexts, too.
         */
        boolean advance(boolean tells) {
            if (shader == 0) {
                shader = glCreateShader(GL_COMPUTE_SHADER);
                glShaderSource(shader, glsl);
                glCompileShader(shader);
            } else if (program == 0) {
                if (tells && glGetShaderi(shader, KHRParallelShaderCompile.GL_COMPLETION_STATUS_KHR) == GL_FALSE) return false;
                program = glCreateProgram();
                glProgramParameteri(program, GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GL_TRUE);
                glAttachShader(program, shader);
                glLinkProgram(program);
            } else {
                if (tells && glGetProgrami(program, KHRParallelShaderCompile.GL_COMPLETION_STATUS_KHR) == GL_FALSE) return false;
                finish();
                return true;
            }
            return false;
        }

        /** Nothing comes of it: whoever needs it has to build it. */
        void abandon() {
            done.countDown();
        }

        private void finish() {
            try (var stack = MemoryStack.stackPush()) {
                int length = glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE ? 0 : glGetProgrami(program, GL_PROGRAM_BINARY_LENGTH);
                if (length > 0) {
                    var kind = stack.mallocInt(1);
                    var bytes = MemoryUtil.memAlloc(length);
                    glGetProgramBinary(program, null, kind, bytes);
                    format = kind.get(0);
                    binary = bytes;
                }
                glDeleteProgram(program);
                glDeleteShader(shader);
            } finally {
                done.countDown();
            }
        }

        private boolean isDone() {
            return done.getCount() == 0;
        }

        /** The program made of it in the context of the game; 0 when there is none. */
        private int load() {
            if (binary == null) return 0;
            int loaded = glCreateProgram();
            glProgramBinary(loaded, format, binary);
            free();
            if (glGetProgrami(loaded, GL_LINK_STATUS) != GL_FALSE) return loaded;
            glDeleteProgram(loaded);
            return 0;
        }

        private void free() {
            MemoryUtil.memFree(binary);
            binary = null;
        }
    }

    /** For the thread of {@link GlBuilds}. False when it is someone else's, or nobody's any more. */
    synchronized boolean claim() {
        if (claimed || closed) return false;
        claimed = true;
        apart = new Apart(glsl);
        return true;
    }

    Apart apart() {
        return apart;
    }

    @Override
    public void begin() {
        synchronized (this) {
            if (claimed || closed) return;
            claimed = true;
        }
        compile();
    }

    private void compile() {
        shader = glCreateShader(GL_COMPUTE_SHADER);
        glShaderSource(shader, glsl);
        glCompileShader(shader);
        program = glCreateProgram();
        glAttachShader(program, shader);
        glLinkProgram(program);
    }

    /** False while the driver is still at it. */
    boolean take() {
        if (taken) return true;
        var apart = this.apart;
        if (apart != null) {
            if (!apart.isDone()) return false;
            collect(apart);
            return true;
        }
        if (closed) return true;
        if (program == 0 || ShaderBuild.tellsWhenBuilt() && glGetProgrami(program, KHRParallelShaderCompile.GL_COMPLETION_STATUS_KHR) == GL_FALSE) return false;
        glGetProgrami(program, GL_LINK_STATUS);
        taken = true;
        return true;
    }

    private void collect(Apart apart) {
        taken = true;
        if (closed) {
            apart.free();
            return;
        }
        program = apart.load();
        // for what it says about it, or as another driver than that of the other context
        if (program == 0) compile();
    }

    @Override
    public void require() throws ComputeCompileException {
        if (glsl == null) return;
        if (closed) throw new IllegalStateException("Kernel " + label + " is closed");
        begin();
        var apart = this.apart;
        if (apart != null && !taken) {
            try {
                apart.done.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for the kernel " + label, e);
            }
            collect(apart);
        }
        taken = true;
        if (shader != 0) {
            if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) throw new ComputeCompileException(label, glGetShaderInfoLog(shader), glsl);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) throw new ComputeCompileException(label, glGetProgramInfoLog(program), glsl);
            glDetachShader(program, shader);
            glDeleteShader(shader);
            shader = 0;
        }
        glsl = null;
        GlDevice.label(GL_PROGRAM, program, label);
    }

    @Override
    public boolean isReady() {
        return taken;
    }

    @Override
    public String label() {
        return label;
    }

    boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        synchronized (this) {
            if (closed) return;
            closed = true;
        }
        if (RenderSystem.isOnRenderThread()) {
            delete();
        } else {
            RenderSystem.recordRenderCall(this::delete);
        }
    }

    private void delete() {
        glDeleteProgram(program);
        glDeleteShader(shader);
    }
}
