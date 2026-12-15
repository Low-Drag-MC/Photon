package com.lowdragmc.photon.client.compat.iris.internal;

import com.google.common.collect.ImmutableSet;
import org.jetbrains.annotations.Nullable;

/**
 * Added to Iris' {@code FinalPassRenderer}: the flip snapshot it was built with. Iris keeps that set
 * only inside its private {@code Pass} class, and not at all when the pack has no {@code final.fsh}.
 */
public interface FinalPassReadSet {
    /** The colortex numbers the final pass reads from their alt half; null if the capture did not run. */
    @Nullable ImmutableSet<Integer> photon$readsFromAlt();
}
