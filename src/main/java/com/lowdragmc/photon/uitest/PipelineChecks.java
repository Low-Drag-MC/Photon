package com.lowdragmc.photon.uitest;

import com.mojang.blaze3d.opengl.GlRenderPipeline;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.system.MemoryStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Declared samplers or texel buffers a linked program does not use, and blocks it uses undeclared: both still render,
 * so only the linked program shows them (1.21 read the same off a {@code ShaderInstance}).
 */
final class PipelineChecks {
    private PipelineChecks() {
    }

    /** Empty when {@code pipeline} links and declares exactly what it uses. */
    static List<String> problems(RenderPipeline pipeline) {
        var problems = new ArrayList<String>();
        var compiled = RenderSystem.getDevice().precompilePipeline(pipeline);
        if (!compiled.isValid()) {
            problems.add("did not compile (the GLSL error is in the log)");
            return problems;
        }
        if (!(compiled instanceof GlRenderPipeline gl)) return problems;
        var live = gl.program().getUniforms().keySet();
        for (var sampler : pipeline.getSamplers()) {
            if (!live.contains(sampler)) problems.add("sampler " + sampler + " unused");
        }
        for (var uniform : pipeline.getUniforms()) {
            if (uniform.type() == UniformType.TEXEL_BUFFER && !live.contains(uniform.name())) {
                problems.add("texel buffer " + uniform.name() + " unused");
            }
        }
        int program = gl.program().getProgramId();
        int blocks = GL31.glGetProgrami(program, GL31.GL_ACTIVE_UNIFORM_BLOCKS);
        for (int i = 0; i < blocks; i++) {
            var name = GL31.glGetActiveUniformBlockName(program, i);
            if (!live.contains(name)) problems.add("block " + name + " used but not declared");
        }
        return problems;
    }

    private static final Set<Integer> SAMPLER_TYPES = Set.of(GL20.GL_SAMPLER_1D, GL20.GL_SAMPLER_2D, GL20.GL_SAMPLER_3D,
            GL20.GL_SAMPLER_CUBE, GL20.GL_SAMPLER_2D_SHADOW, GL30.GL_SAMPLER_2D_ARRAY, GL31.GL_SAMPLER_BUFFER,
            GL31.GL_INT_SAMPLER_BUFFER, GL31.GL_UNSIGNED_INT_SAMPLER_BUFFER, GL30.GL_INT_SAMPLER_2D,
            GL30.GL_UNSIGNED_INT_SAMPLER_2D);

    /**
     * Samplers (texel buffers included) the linked program reads that {@code pipeline} never declared. Blaze3D gives a
     * texture unit only to declared ones, so an undeclared sampler stays on unit 0 beside {@code Sampler0}: two sampler
     * types on one unit, which a strict driver refuses at draw — 1.21 found the same off a ShaderInstance's units.
     * Empty when the pipeline does not link (see {@link #problems}).
     */
    static List<String> undeclaredSamplers(RenderPipeline pipeline) {
        var undeclared = new ArrayList<String>();
        var compiled = RenderSystem.getDevice().precompilePipeline(pipeline);
        if (!compiled.isValid() || !(compiled instanceof GlRenderPipeline gl)) return undeclared;
        var declared = new HashSet<>(pipeline.getSamplers());
        for (var uniform : pipeline.getUniforms()) {
            if (uniform.type() == UniformType.TEXEL_BUFFER) declared.add(uniform.name());
        }
        int program = gl.program().getProgramId();
        int count = GL20.glGetProgrami(program, GL20.GL_ACTIVE_UNIFORMS);
        try (var stack = MemoryStack.stackPush()) {
            var size = stack.mallocInt(1);
            var type = stack.mallocInt(1);
            for (int i = 0; i < count; i++) {
                var name = GL20.glGetActiveUniform(program, i, size, type);
                if (!SAMPLER_TYPES.contains(type.get(0))) continue;
                var bare = name.endsWith("[0]") ? name.substring(0, name.length() - 3) : name;
                if (!declared.contains(bare)) undeclared.add(bare);
            }
        }
        return undeclared;
    }
}
