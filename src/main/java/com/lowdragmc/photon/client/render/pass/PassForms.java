package com.lowdragmc.photon.client.render.pass;

import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;

import java.util.HashMap;
import java.util.Map;

/**
 * The pipelines {@link PassForm}s derive, by the pipeline they derive from: one per form (and portal id), made the
 * first time a pass asks, carrying what the drain reads off a pipeline ({@link PhotonPipelines#inheritTraits}), and
 * released with it ({@link PhotonPipelines#release}). Render thread.
 * <p>
 * No stacked distortion is ever stencilled: a portal draws with {@code IMaterial.getPortalRenderType}, which is
 * unstacked (1.21 turned stacking off while portals drew).
 */
public final class PassForms {
    private record Form(PassForm form, int reference) {
    }

    private static final Map<RenderPipeline, Map<Form, RenderPipeline>> DERIVED = new HashMap<>();

    private PassForms() {
    }

    /** {@code base} as {@code form} draws it; {@code reference} the portal id of a stencilled form, else ignored. */
    public static RenderPipeline apply(PassForm form, int reference, RenderPipeline base) {
        RenderSystem.assertOnRenderThread();
        var key = new Form(form, form.stencilled() ? reference : 0);
        var forms = DERIVED.computeIfAbsent(base, ignored -> new HashMap<>());
        var derived = forms.get(key);
        if (derived == null) {
            forms.put(key, derived = derive(form, key.reference(), base));
        }
        return derived;
    }

    public static RenderPipeline apply(PassForm form, RenderPipeline base) {
        return apply(form, 0, base);
    }

    private static RenderPipeline derive(PassForm form, int reference, RenderPipeline base) {
        var derived = form.derive(base, reference);
        if (derived == base) {
            return base;
        }
        PhotonPipelines.inheritTraits(base, derived);
        return derived;
    }

    /** See {@link PhotonPipelines#release}: what was derived from {@code base} goes with it. */
    public static void release(RenderPipeline base) {
        RenderSystem.assertOnRenderThread();
        var forms = DERIVED.remove(base);
        if (forms == null) return;
        for (var derived : forms.values()) {
            if (derived != base) PhotonPipelines.release(derived);
        }
    }

    /** Pipelines derived so far, for the uitests. */
    public static int derivedCount() {
        var count = 0;
        for (var forms : DERIVED.values()) count += forms.size();
        return count;
    }
}
