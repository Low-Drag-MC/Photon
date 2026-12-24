package com.lowdragmc.photon.uitest;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.light.DynamicLightRenderer;
import com.lowdragmc.photon.client.render.PhotonPassLayouts;
import com.lowdragmc.photon.client.render.PhotonPipelines;

/**
 * Compile every {@code #ifdef} branch of {@code photon:particle.glsl} on the real driver.
 *
 * <p>The include is a multi-way {@code #ifdef} chain (one branch per GPU-instanced geometry family, plus
 * the CPU vertex layout), and every branch declares its own attribute set and builds its own
 * {@code ParticleData} — tangent frame and object&lt;-&gt;world matrices included. Nothing else in the build
 * ever compiles them: 26.1 defers pipeline compilation to the first draw, so an invalid branch surfaces
 * in-game, on whichever emitter happens to use that family, and nowhere else.
 *
 * <p>Two vertex stages include it and both are checked against every branch: the material stage
 * ({@code core/particle}) and the CustomMask sub-pass ({@code core/mask}). They read the same
 * {@code getParticleData()} but declare their own outputs, so a branch can compile in one and not the
 * other. The wireframe row is a third LINK: the same {@code core/particle} vertex stage against the
 * overlay's {@code core/inverse} fragment stage, whose varyings must still match per branch.
 *
 * <p>Driven off {@link PhotonPipelines.InstancedVariant} rather than a hand-written list, so a new variant
 * is covered the day it is added.
 */
final class ParticleShaderVariants {

    private ParticleShaderVariants() {
    }

    /** Precompile every vertex stage against every vertex layout Photon ships, reporting each. */
    static void checkAll(TestContext ctx) {
        var key = PhotonPipelines.ParticlePipelineKey.DEFAULT;
        var quads = PrimitiveTopology.QUADS;
        check(ctx, "material / CPU vertex layout", PhotonPipelines.hdrParticle(key));
        check(ctx, "mask / CPU vertex layout", PhotonPipelines.mask(null, quads), PhotonPassLayouts.MASK);
        check(ctx, "wireframe / CPU vertex layout",
                PhotonPipelines.hdrParticle(PhotonPipelines.ParticlePipelineKey.wireframe(quads)));
        // the dynamic lights compiled into each of the three material stages, alone and with the depth fade
        var lit = key.withLitParticles(true);
        var litSoft = lit.withSoftParticles(true);
        for (var fragment : new String[]{"core/hdr_particle", "core/pixel_hdr_particle", "core/sprite_hdr_particle"}) {
            check(ctx, "lit " + fragment + " / CPU vertex layout", PhotonPipelines.hdrParticle(Photon.id(fragment), lit));
            check(ctx, "lit + soft " + fragment + " / CPU vertex layout",
                    PhotonPipelines.hdrParticle(Photon.id(fragment), litSoft));
        }
        for (var variant : PhotonPipelines.InstancedVariant.values()) {
            var defines = String.join("+", variant.defines);
            var geometry = PhotonPipelines.InstancedGeometryKey.of(variant);
            check(ctx, "material / " + defines, PhotonPipelines.instancedHdrParticle(geometry, key));
            check(ctx, "lit material / " + defines, PhotonPipelines.instancedHdrParticle(geometry, lit));
            check(ctx, "mask / " + defines, PhotonPipelines.mask(geometry, quads), PhotonPassLayouts.MASK);
            check(ctx, "wireframe / " + defines, PhotonPipelines.instancedHdrParticle(geometry,
                    PhotonPipelines.ParticlePipelineKey.wireframe(quads)));
            // the PHOTON_DATA / PHOTON_CUSTOM_DATA branches of particle.glsl
            var withData = new PhotonPipelines.InstancedGeometryKey(variant, variant.layout, true,
                    variant.usesCustomData);
            check(ctx, "material+data / " + defines, PhotonPipelines.instancedHdrParticle(withData, key));
        }
        // the dynamic-light passes: fullscreen, so not variants of the include, but just as untested by the build
        DynamicLightRenderer.passPipelines().forEach((name, pass) ->
                check(ctx, "dynamic light " + name, pass.pipeline(), pass.layout()));
    }

    private static void check(TestContext ctx, String name, RenderPipeline pipeline) {
        check(ctx, name, pipeline, PhotonPassLayouts.SCENE);
    }

    private static void check(TestContext ctx, String name, RenderPipeline pipeline, RenderPassLayout layout) {
        Throwable failure = null;
        var valid = false;
        try {
            // 26.1 logs the driver's compile/link error and hands back an invalid pipeline rather than
            // throwing, so BOTH outcomes have to be treated as a failure here.
            valid = PhotonPipelines.compile(pipeline, layout);
        } catch (Throwable e) {
            failure = e;
        }
        ctx.check("%s compiles".formatted(name), failure == null && valid, "compiled",
                failure != null ? String.valueOf(failure.getMessage())
                        : "the driver rejected it (the GLSL error is in the log)");
    }
}
