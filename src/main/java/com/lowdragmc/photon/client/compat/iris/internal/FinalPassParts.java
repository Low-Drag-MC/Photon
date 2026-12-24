package com.lowdragmc.photon.client.compat.iris.internal;

import com.google.common.collect.ImmutableSet;
import net.irisshaders.iris.gl.program.ComputeProgram;
import net.irisshaders.iris.gl.program.Program;
import org.jetbrains.annotations.Nullable;

/**
 * Added to Iris' {@code FinalPassRenderer}: what it was built from. Iris keeps these only inside its private
 * {@code Pass} class, and none at all when the pack has no {@code final.fsh}.
 */
public interface FinalPassParts {
    /** The colortex numbers the final pass reads from their alt half; null if the capture did not run. */
    @Nullable ImmutableSet<Integer> photon$readsFromAlt();

    /** Null without a {@code final.fsh}. */
    @Nullable Program photon$program();

    /** Null without a {@code final.fsh}; has holes like Iris' own array. */
    ComputeProgram @Nullable [] photon$computes();
}
