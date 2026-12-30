package com.lowdragmc.photon.client.gpu.gl;

import com.lowdragmc.photon.client.ShaderBuild;
import com.lowdragmc.photon.client.gpu.ComputeCompileException;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.KHRParallelShaderCompile;

import static org.lwjgl.opengl.GL20C.*;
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
    /** Whether the driver has said how it went. */
    private boolean taken;
    private boolean closed;

    GlComputePipeline(String label, String glsl) {
        this.label = label;
        this.glsl = glsl;
    }

    @Override
    public void begin() {
        if (program != 0 || closed) return;
        shader = glCreateShader(GL_COMPUTE_SHADER);
        glShaderSource(shader, glsl);
        glCompileShader(shader);
        program = glCreateProgram();
        glAttachShader(program, shader);
        glLinkProgram(program);
    }

    /** False while the driver is still at it. */
    boolean take() {
        if (taken || closed) return true;
        if (ShaderBuild.tellsWhenBuilt() && glGetProgrami(program, KHRParallelShaderCompile.GL_COMPLETION_STATUS_KHR) == GL_FALSE) return false;
        glGetProgrami(program, GL_LINK_STATUS);
        taken = true;
        return true;
    }

    @Override
    public void require() throws ComputeCompileException {
        if (glsl == null) return;
        if (closed) throw new IllegalStateException("Kernel " + label + " is closed");
        begin();
        taken = true;
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) throw new ComputeCompileException(label, glGetShaderInfoLog(shader), glsl);
        if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) throw new ComputeCompileException(label, glGetProgramInfoLog(program), glsl);
        glDetachShader(program, shader);
        glDeleteShader(shader);
        shader = 0;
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
        if (closed) return;
        closed = true;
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
