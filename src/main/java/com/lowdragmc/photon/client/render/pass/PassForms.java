package com.lowdragmc.photon.client.render.pass;

import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import net.neoforged.neoforge.client.pipeline.RegisterPipelineModifiersEvent;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * The pipelines {@link PassForm}s derive, by the pipeline they derive from: one per form, made the first time a pass
 * asks, carrying what the drain reads off a pipeline ({@link PhotonPipelines#inheritTraits}, the blend equation), and
 * released with it ({@link PhotonPipelines#release}). The NeoForge modifiers answer from here too, so a draw Photon
 * records and one it hands to a render type get the same pipeline object, compiled once — NeoForge keeps what they
 * return for good, which only a third party's pipeline, never released, is ever handed to. Render thread.
 */
public final class PassForms {
    private static final Map<RenderPipeline, EnumMap<PassForm, RenderPipeline>> DERIVED = new HashMap<>();

    private PassForms() {
    }

    /** {@code base} as {@code form} draws it. */
    public static RenderPipeline apply(PassForm form, RenderPipeline base) {
        RenderSystem.assertOnRenderThread();
        var forms = DERIVED.computeIfAbsent(base, ignored -> new EnumMap<>(PassForm.class));
        var derived = forms.get(form);
        if (derived == null) {
            forms.put(form, derived = derive(form, base));
        }
        return derived;
    }

    private static RenderPipeline derive(PassForm form, RenderPipeline base) {
        var derived = form.derive(base);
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

    /** Mod bus: every form as a NeoForge pipeline modifier, for the draws {@link PassState#drawForeign} hands over. */
    public static void register(RegisterPipelineModifiersEvent event) {
        for (var form : PassForm.values()) {
            event.register(form.key, (pipeline, name) -> apply(form, pipeline));
        }
    }
}
