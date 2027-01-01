package com.lowdragmc.photon.client;

import com.lowdragmc.lowdraglib2.client.shader.LDShaderInstance;
import com.lowdragmc.photon.core.mixins.accessor.ProgramAccessor;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Program;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.ARBParallelShaderCompile;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.KHRParallelShaderCompile;

import static org.lwjgl.opengl.GL20C.*;

/**
 * The program of a {@link ShaderInstance} that the driver compiles and links on threads of its own, while the game goes
 * on. Whoever creates the same shader afterwards takes it, and only waits for what is not done by then. Render thread
 * only.
 */
public final class ShaderBuild {
    /** Ends the constructor of a shader once the driver has begun with it. Must not be taken for a failure. */
    public static final class Begun extends Error {
        private final ShaderBuild build;

        private Begun(ShaderBuild build) {
            super("The driver has begun with the shader", null, false, false);
            this.build = build;
        }
    }

    /** What a program is linked from. A stage is compiled anew, and another object, once its source may have changed. */
    private record Stages(Program vertex, Program fragment, @Nullable Program geometry, VertexFormat format) {
        static Stages of(ShaderInstance shader) {
            return new Stages(shader.getVertexProgram(), shader.getFragmentProgram(), shader instanceof LDShaderInstance own ? own.getGeometry() : null,
                    shader.getVertexFormat());
        }

        Stream<Program> all() {
            return geometry == null ? Stream.of(vertex, fragment) : Stream.of(vertex, fragment, geometry);
        }
    }

    private static final Map<Stages, ShaderBuild> UNDER_WAY = new HashMap<>();
    @Nullable
    private static Boolean parallel;
    private static boolean beginning;
    /** The program the shader being created has taken. */
    private static int taken;

    private int program;

    private ShaderBuild(int program) {
        this.program = program;
    }

    /**
     * Runs {@code creating}, which creates a shader unless it has done so before, up to where it would wait for the
     * driver. Null when it is done already; otherwise it is to be run again once {@link #isReady}.
     */
    @Nullable
    public static ShaderBuild begin(Runnable creating) {
        RenderSystem.assertOnRenderThread();
        beginning = tellsWhenBuilt();
        try {
            creating.run();
            return null;
        } catch (Begun begun) {
            return begun.build;
        } finally {
            beginning = false;
        }
    }

    /** Whether the driver compiles on threads of its own, which are all allowed to it then, and tells when it is done. */
    public static boolean tellsWhenBuilt() {
        if (parallel == null) parallel = tellsWhenBuilt(GL.getCapabilities());
        return parallel;
    }

    /** The same for the context of another thread. */
    public static boolean tellsWhenBuilt(GLCapabilities caps) {
        if (caps.GL_KHR_parallel_shader_compile) KHRParallelShaderCompile.glMaxShaderCompilerThreadsKHR(-1);
        else if (caps.GL_ARB_parallel_shader_compile) ARBParallelShaderCompile.glMaxShaderCompilerThreadsARB(-1);
        else return false;
        return true;
    }

    public boolean isReady() {
        return program == 0 || glGetProgrami(program, KHRParallelShaderCompile.GL_COMPLETION_STATUS_KHR) != GL_FALSE;
    }

    /** For a resource reload: nobody comes for them any more. */
    public static void clear() {
        UNDER_WAY.values().forEach(ShaderBuild::delete);
        UNDER_WAY.clear();
    }

    private void delete() {
        GlStateManager.glDeleteProgram(program);
        program = 0;
    }

    // ---- in the constructor of a shader ------------------------------------------------------

    public static boolean isBeginning() {
        return beginning;
    }

    /** The program that is there for {@code shader}, or 0. */
    public static int take(ShaderInstance shader) {
        taken = 0;
        if (beginning || UNDER_WAY.isEmpty()) return 0;
        var stages = Stages.of(shader);
        var build = UNDER_WAY.remove(stages);
        if (build == null) return 0;
        if (glGetProgrami(build.program, GL_LINK_STATUS) != GL_FALSE) {
            taken = build.program;
            build.program = 0;
            return taken;
        }
        build.delete();
        // nobody has asked yet whether they compile
        var broken = stages.all().filter(stage -> glGetShaderi(((ProgramAccessor) stage).photon$id(), GL_COMPILE_STATUS) == GL_FALSE).findFirst().orElse(null);
        if (broken == null) return 0;
        var problem = "Couldn't compile " + broken.getName() + ": " + glGetShaderInfoLog(((ProgramAccessor) broken).photon$id()).strip();
        stages.all().forEach(Program::close);
        throw new IllegalStateException(problem);
    }

    public static boolean isTaken(int program) {
        return program != 0 && program == taken;
    }

    /** Has the driver begin with {@code shader}, which ends here. */
    public static void link(ShaderInstance shader) {
        var stages = Stages.of(shader);
        var build = UNDER_WAY.get(stages);
        if (build != null) {
            GlStateManager.glDeleteProgram(shader.getId());
            throw new Begun(build);
        }
        shader.attachToProgram();
        GlStateManager.glLinkProgram(shader.getId());
        build = new ShaderBuild(shader.getId());
        UNDER_WAY.put(stages, build);
        throw new Begun(build);
    }
}
