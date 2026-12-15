package com.lowdragmc.photon.client.compat.iris;

import org.jetbrains.annotations.Nullable;

/**
 * What a {@link CompositeCutListener} may know and touch at one cut. Valid only for the duration of
 * the call that received it; the instance is reused.
 */
public interface CompositeCutContext {

    /** {@code composite5} and so on, or {@link CompositeCuts#FINAL}. */
    String passName();

    /**
     * Position of the pass in Iris' pass list, or -1 at {@link CompositeCuts#FINAL}. Not the composite
     * number: programs the pack disables are absent from the list.
     */
    int passIndex();

    default boolean isFinal() {
        return passIndex() < 0;
    }

    /**
     * The texture the pass about to run reads as {@code colortex k}, or null when the pack never created
     * that target or Photon cannot tell which half is current.
     */
    @Nullable CompositeCutTexture colortex(int k);

    /**
     * {@code depthtex0} (opaque, translucents and hand), {@code depthtex1} (no translucents) or
     * {@code depthtex2} (no hand); 0 when unavailable. Depth is read-only for the whole composite chain.
     */
    int depthTexture(int index);

    /**
     * Photon's framebuffer with {@code texture} as its only colour attachment and no depth. There is one
     * such framebuffer: asking for another texture re-points it.
     */
    int framebuffer(int texture);

    /** {@code RenderTargets}' current size, which is the size of the depth textures. */
    int bufferWidth();

    int bufferHeight();
}
