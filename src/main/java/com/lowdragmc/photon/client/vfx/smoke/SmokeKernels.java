package com.lowdragmc.photon.client.vfx.smoke;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.lowdragmc.photon.client.gpu.ShaderSource;
import com.lowdragmc.photon.client.vfx.box.Obstacles;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.KernelInterface;
import com.lowdragmc.photon.client.vfx.compiler.OutputGlsl;
import com.lowdragmc.photon.client.vfx.compiler.SmokeGlsl;
import com.lowdragmc.photon.client.vfx.data.BodyData;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.world.LightData;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;

/** One step of a {@link SmokeGrid}, in the order they run. What each does is at the top of its file. */
record SmokeKernels(ComputePipeline plan, ComputePipeline sources, ComputePipeline solid, ComputePipeline move,
                    ComputePipeline force, ComputePipeline divergence, ComputePipeline relaxEven, ComputePipeline relaxOdd,
                    ComputePipeline project, ComputePipeline swirls, ComputePipeline light, ComputePipeline bricks,
                    ComputePipeline glowEven, ComputePipeline glowOdd, ComputePipeline resize, ComputePipeline lamps, ComputePipeline around,
                    @Nullable Spaces spaces) {
    /** Those of {@link SmokeSpaces}, for a gas that has any. */
    record Spaces(ComputePipeline plan, ComputePipeline begin, ComputePipeline spread, ComputePipeline fill) {
    }

    private static final OutputGlsl.Variant VARIANT = new OutputGlsl.Variant(0, false, false);
    /** Over-relaxation: how far the pressure goes towards what its neighbours ask for. */
    private static final String OVERSHOOT = "PS_OVERSHOOT 1.75";

    /** What {@code around} needs of the world. */
    static final CompiledVFX.Binding AROUND = new CompiledVFX.Binding(LightData.INSTANCE,
            new VFXData.Slots(KernelInterface.FIRST_DATA_STORAGE, KernelInterface.FIRST_DATA_UNIFORM, 0));

    /** Has the particles of an output say what they give. Null when it does not build. */
    @Nullable
    static ComputePipeline splat(VFXProgram.SystemProgram program, CompiledVFX.Output output) {
        return program.requireOutput(output, VARIANT);
    }

    static void prepareSplat(VFXProgram.SystemProgram program, CompiledVFX.Output output) {
        program.prepareOutput(output, VARIANT);
    }

    static void prepare(VFXProgram.SystemProgram program, CompiledVFX.Output output) {
        prepareSplat(program, output);
        each(obstacles(output), program.isFilled(output), (name, head) -> {
            program.prepare(key(name, head), "smoke " + name, source(name, head));
            return null;
        });
    }

    private static Obstacles obstacles(CompiledVFX.Output output) {
        return Obstacles.of(Objects.requireNonNull(output.smoke()).box());
    }

    /** Null when the driver refuses one of them; the program has the problem then. */
    @Nullable
    static SmokeKernels build(VFXProgram.SystemProgram program, CompiledVFX.Output output) {
        prepare(program, output);
        var all = each(obstacles(output), program.isFilled(output), (name, head) -> program.kernel(key(name, head), "smoke " + name, source(name, head)));
        return all.each().allMatch(Objects::nonNull) ? all : null;
    }

    /** @param kernel gives one for its name and what goes before the code in its file */
    private static SmokeKernels each(Obstacles obstacles, boolean fills, BiFunction<String, String, ComputePipeline> kernel) {
        var head = SmokeGlsl.head();
        return new SmokeKernels(kernel.apply("plan", head), kernel.apply("sources", head),
                kernel.apply("solid", head + obstacles.declare(true)), kernel.apply("move", head),
                kernel.apply("force", (fills ? SmokeGlsl.head("PS_FASTEST 200.0", "PS_FILLS") : SmokeGlsl.head("PS_FASTEST 200.0")) + obstacles.declare(false)),
                kernel.apply("divergence", SmokeGlsl.head()), kernel.apply("relax", SmokeGlsl.head("PS_TURN 0", OVERSHOOT)),
                kernel.apply("relax", SmokeGlsl.head("PS_TURN 1", OVERSHOOT)), kernel.apply("project", head), kernel.apply("swirls", head),
                kernel.apply("light", head), kernel.apply("bricks", head),
                kernel.apply("glow", SmokeGlsl.head("PS_TURN 0")), kernel.apply("glow", SmokeGlsl.head("PS_TURN 1")), kernel.apply("resize", head),
                kernel.apply("lamps", head + SmokeLamps.declare()), kernel.apply("around", head + AROUND.data().declare(AROUND.slots())),
                !fills ? null : new Spaces(kernel.apply("space_plan", head), kernel.apply("space_spread", SmokeGlsl.head("PS_FIRST", "PS_FIRST_CREATURE " + (2 + BodyData.MOST))),
                        kernel.apply("space_spread", head), kernel.apply("space_fill", head)));
    }

    private Stream<ComputePipeline> each() {
        var more = spaces == null ? Stream.<ComputePipeline>of() : Stream.of(spaces.plan, spaces.begin, spaces.spread, spaces.fill);
        return Stream.concat(more, Stream.of(plan, sources, solid, move, force, divergence, relaxEven, relaxOdd, project, swirls, light, bricks, glowEven, glowOdd, resize, lamps, around));
    }

    private static String key(String name, String head) {
        return "smoke " + name + "\n" + head;
    }

    private static VFXProgram.Source source(String name, String head) {
        return () -> ShaderSource.kernelWith(Photon.id("smoke/" + name), head);
    }
}
