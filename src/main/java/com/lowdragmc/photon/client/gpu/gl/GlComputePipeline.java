package com.lowdragmc.photon.client.gpu.gl;

import static org.lwjgl.opengl.GL20C.*;
import static org.lwjgl.opengl.GL43C.GL_COMPUTE_SHADER;
import static org.lwjgl.opengl.GL43C.GL_PROGRAM;

import com.lowdragmc.photon.client.gpu.ComputeCompileException;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.mojang.blaze3d.systems.RenderSystem;

final class GlComputePipeline implements ComputePipeline {
    private final String label;
    final int program;
    private boolean closed;

    GlComputePipeline(String label, String glsl) throws ComputeCompileException {
        this.label = label;
        int shader = glCreateShader(GL_COMPUTE_SHADER);
        glShaderSource(shader, glsl);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
            var log = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new ComputeCompileException(label, log, glsl);
        }
        int program = glCreateProgram();
        glAttachShader(program, shader);
        glLinkProgram(program);
        glDetachShader(program, shader);
        glDeleteShader(shader);
        if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) {
            var log = glGetProgramInfoLog(program);
            glDeleteProgram(program);
            throw new ComputeCompileException(label, log, glsl);
        }
        this.program = program;
        GlDevice.label(GL_PROGRAM, program, label);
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
            glDeleteProgram(program);
        } else {
            RenderSystem.recordRenderCall(() -> glDeleteProgram(program));
        }
    }
}
