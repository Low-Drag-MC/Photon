package com.lowdragmc.photon.client.vfx.liquid;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.lowdragmc.photon.client.gpu.ShaderSource;
import com.lowdragmc.photon.client.vfx.box.Obstacles;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;

/** Those that move the particles of one system on. */
record LiquidKernels(ComputePipeline marks, ComputePipeline normals, ComputePipeline scatter, ComputePipeline nodes, ComputePipeline gather,
                     @Nullable ComputePipeline leave, @Nullable ComputePipeline take) {

    /** Null when the driver refuses one of them; the program has the problem then. */
    @Nullable
    static LiquidKernels build(VFXProgram.SystemProgram program, LiquidSettings settings) {
        prepare(program, settings);
        var all = each(program, settings, (name, head) -> program.kernel(key(name, head), "liquid " + name, source(name, head)));
        return Stream.of(all.marks, all.normals, all.scatter, all.nodes, all.gather).allMatch(Objects::nonNull)
                && (settings.mixing() <= 0 || all.leave != null && all.take != null) ? all : null;
    }

    static void prepare(VFXProgram.SystemProgram program, LiquidSettings settings) {
        each(program, settings, (name, head) -> {
            program.prepare(key(name, head), "liquid " + name, source(name, head));
            return null;
        });
    }

    private static LiquidKernels each(VFXProgram.SystemProgram program, LiquidSettings settings, BiFunction<String, String, ComputePipeline> kernel) {
        var head = LiquidGlsl.head(settings, program.system());
        var obstacles = Obstacles.of(settings.box());
        return new LiquidKernels(kernel.apply("marks", head + obstacles.declare(true)), kernel.apply("normals", head), kernel.apply("scatter", head),
                kernel.apply("nodes", head + obstacles.declare(false)), kernel.apply("gather", head + obstacles.declare(false)),
                settings.mixing() > 0 ? kernel.apply("colors", head) : null, settings.mixing() > 0 ? kernel.apply("colors", head + "#define PS_TAKES\n") : null);
    }

    private static String key(String name, String head) {
        return "liquid " + name + "\n" + head;
    }

    private static VFXProgram.Source source(String name, String head) {
        return () -> ShaderSource.kernelWith(Photon.id("liquid/" + name), head);
    }
}
