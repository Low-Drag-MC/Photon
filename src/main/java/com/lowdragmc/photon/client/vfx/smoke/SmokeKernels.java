package com.lowdragmc.photon.client.vfx.smoke;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.lowdragmc.photon.client.gpu.ShaderSource;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.OutputGlsl;
import com.lowdragmc.photon.client.vfx.compiler.SmokeGlsl;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import java.util.Objects;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;

/** One step of a {@link SmokeGrid}, in the order they run. What each does is at the top of its file. */
record SmokeKernels(ComputePipeline splat, ComputePipeline plan, ComputePipeline sources, ComputePipeline solid, ComputePipeline move,
                    ComputePipeline force, ComputePipeline divergence, ComputePipeline relaxEven, ComputePipeline relaxOdd,
                    ComputePipeline project, ComputePipeline swirls, ComputePipeline light, ComputePipeline bricks) {
    private static final OutputGlsl.Variant VARIANT = new OutputGlsl.Variant(0, false, false);
    /** Over-relaxation: how far the pressure goes towards what its neighbours ask for. */
    private static final String OVERSHOOT = "PS_OVERSHOOT 1.75";

    /** Null when the driver refuses one of them; the program has the problem then. */
    @Nullable
    static SmokeKernels build(VFXProgram.SystemProgram program, CompiledVFX.Output output) {
        var obstacles = SmokeGlsl.Obstacles.of(Objects.requireNonNull(output.smoke()).box());
        var all = new SmokeKernels(program.output(output, VARIANT), kernel(program, "plan"), kernel(program, "sources"),
                kernel(program, "solid", SmokeGlsl.head() + obstacles.declare(true)), kernel(program, "move"),
                kernel(program, "force", SmokeGlsl.head("PS_FASTEST 200.0") + obstacles.declare(false)),
                kernel(program, "divergence", SmokeGlsl.head("PS_KEPT_PRESSURE 0.98")), kernel(program, "relax", SmokeGlsl.head("PS_TURN 0", OVERSHOOT)),
                kernel(program, "relax", SmokeGlsl.head("PS_TURN 1", OVERSHOOT)), kernel(program, "project"), kernel(program, "swirls"),
                kernel(program, "light"), kernel(program, "bricks"));
        return all.each().allMatch(Objects::nonNull) ? all : null;
    }

    private Stream<ComputePipeline> each() {
        return Stream.of(splat, plan, sources, solid, move, force, divergence, relaxEven, relaxOdd, project, swirls, light, bricks);
    }

    private static ComputePipeline kernel(VFXProgram.SystemProgram program, String name) {
        return kernel(program, name, SmokeGlsl.head());
    }

    private static ComputePipeline kernel(VFXProgram.SystemProgram program, String name, String head) {
        return program.kernel("smoke " + name + "\n" + head, "smoke " + name, () -> ShaderSource.kernelWith(Photon.id("smoke/" + name), head));
    }
}
