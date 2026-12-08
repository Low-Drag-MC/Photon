package com.lowdragmc.photon.client.render.pass;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;

import javax.annotation.Nullable;

/**
 * What a pass draws its draws as: onto the frame or into the deferred layer ({@link PassForm#LAYER}), and which part of
 * a portal it is drawing, if any ({@link PassForm#PORTAL_COVERAGE}, {@link PassForm#PORTAL_INSIDE},
 * {@link PassForm#PORTAL_OUTSIDE}, {@link PassForm#PORTAL_UNCLIPPED}) with the portal's id. The layer form applies
 * first, the portal one over it. Render thread.
 */
public record PassState(boolean layer, @Nullable PassForm portal, int reference) {
    public static final PassState IN_PLACE = new PassState(false, null, 0);
    public static final PassState LAYER = new PassState(true, null, 0);
    /** A portal mask drawing its coverage: that target is neither the frame nor the layer. */
    public static final PassState COVERAGE = new PassState(false, PassForm.PORTAL_COVERAGE, 0);

    /** The pass this one is drawing a portal's {@code part} in, for the portal {@code id}. */
    public PassState in(PassForm part, int id) {
        return new PassState(layer, part, id);
    }

    /** {@code base} as this pass draws it. */
    public RenderPipeline pipeline(RenderPipeline base) {
        var pipeline = layer ? PassForms.apply(PassForm.LAYER, base) : base;
        return portal == null ? pipeline : PassForms.apply(portal, reference, pipeline);
    }
}
