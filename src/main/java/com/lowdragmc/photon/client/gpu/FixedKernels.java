package com.lowdragmc.photon.client.gpu;

import com.lowdragmc.photon.Photon;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Kernels that are the same for every graph, built when they are first needed. */
public final class FixedKernels {
    private static final Map<String, ComputePipeline> BUILT = new HashMap<>();

    private FixedKernels() {
    }

    /** @param defines the first says which part of the file it is */
    public static ComputePipeline get(String file, String... defines) {
        var pipeline = start(file, defines);
        try {
            pipeline.require();
        } catch (ComputeCompileException e) {
            throw broken(file, defines[0], e);
        }
        return pipeline;
    }

    /** Has it built beside the game, for what will need it. */
    public static ComputePipeline start(String file, String... defines) {
        return BUILT.computeIfAbsent(file + String.join(";", defines), key -> {
            try {
                return Objects.requireNonNull(GpuDevice.get()).startPipeline(defines[0], ShaderSource.kernel(Photon.id(file), defines));
            } catch (ComputeCompileException e) {
                throw broken(file, defines[0], e);
            }
        });
    }

    private static IllegalStateException broken(String file, String part, ComputeCompileException e) {
        return new IllegalStateException("The kernel " + part + " of " + file + " does not build", e);
    }

    /** Their shader files may be others now. */
    public static void reload() {
        BUILT.values().forEach(ComputePipeline::close);
        BUILT.clear();
    }
}
