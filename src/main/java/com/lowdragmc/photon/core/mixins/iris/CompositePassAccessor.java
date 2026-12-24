package com.lowdragmc.photon.core.mixins.iris;

import com.google.common.collect.ImmutableSet;
import net.irisshaders.iris.gl.program.ComputeProgram;
import net.irisshaders.iris.gl.program.Program;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * One pass of a {@code CompositeRenderer}. Its compute-only subclass leaves {@code program} and
 * {@code stageReadsFromAlt} null.
 */
@Mixin(targets = "net.irisshaders.iris.pipeline.CompositeRenderer$Pass")
public interface CompositePassAccessor {
    /** {@code ProgramSource.getName()}, e.g. {@code composite5}. */
    @Accessor("name")
    String photon$name();

    @Accessor("program")
    Program photon$program();

    @Accessor("computes")
    ComputeProgram[] photon$computes();

    /** The buffers its framebuffer writes, in attachment order. */
    @Accessor("drawBuffers")
    int[] photon$drawBuffers();

    /**
     * The flip snapshot the pass was built with: colortexK is sampled from alt iff K is in it, and the
     * pass's framebuffer writes the other half.
     */
    @Accessor("stageReadsFromAlt")
    ImmutableSet<Integer> photon$stageReadsFromAlt();

    /** The buffers written by earlier passes of the chain: up to then a pack texture may stand in for one. */
    @Accessor("flippedAtLeastOnce")
    ImmutableSet<Integer> photon$flippedAtLeastOnce();
}
