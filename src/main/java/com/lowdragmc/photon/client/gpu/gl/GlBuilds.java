package com.lowdragmc.photon.client.gpu.gl;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Kernels being built beside the game. The driver compiles them on threads of its own, but handing one over and taking
 * the result holds the render thread up, by 20 ms for a large one: each frame does a few.
 */
final class GlBuilds {
    /** In nanoseconds a frame, once more than one is left. */
    private static final long SHARE = 6_000_000;

    private final ArrayDeque<GlComputePipeline> waiting = new ArrayDeque<>();
    private final List<GlComputePipeline> compiling = new ArrayList<>();

    void add(GlComputePipeline pipeline) {
        waiting.add(pipeline);
    }

    void poll() {
        long until = System.nanoTime() + SHARE;
        while (!waiting.isEmpty() && System.nanoTime() < until) {
            var next = waiting.remove();
            next.begin();
            compiling.add(next);
        }
        for (var each = compiling.iterator(); each.hasNext() && System.nanoTime() < until; ) {
            if (each.next().take()) each.remove();
        }
    }
}
