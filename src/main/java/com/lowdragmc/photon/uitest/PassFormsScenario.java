package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.render.FXCompositeMode;
import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.lowdragmc.photon.client.render.PhotonRenderTypes;
import com.lowdragmc.photon.client.render.PhotonStage;
import com.lowdragmc.photon.client.render.PremultipliedBlendPlan;
import com.lowdragmc.photon.client.render.pass.PassForm;
import com.lowdragmc.photon.client.render.pass.PassForms;
import com.lowdragmc.photon.client.render.pass.PassState;
import com.lowdragmc.photon.client.render.portal.PortalStencil;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendOp;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.neoforged.neoforge.client.stencil.StencilOperation;
import net.neoforged.neoforge.client.stencil.StencilTest;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The pass forms ({@link PassForm}, {@link PassForms}, {@link PassState}) on their own, without a frame: what each
 * form makes of a pipeline, that a form is derived once (per portal id for the stencilled ones), that a third party's
 * pipeline is taken into Photon's targets as authored, and that releasing a base, or a reload, takes its forms with it.
 */
@LDLRegisterClient(name = "pass_forms", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class PassFormsScenario implements UIScenario {

    private record Base(String name, RenderPipeline pipeline) {
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("the layer form", PassFormsScenario::layer)
                .step("the portal forms", PassFormsScenario::portal)
                .step("the passes", PassFormsScenario::passes)
                .step("a third party's pipeline", PassFormsScenario::foreign)
                .step("a third party's material defers by what it draws with", PassFormsScenario::deferral)
                .step("release", PassFormsScenario::release)
                .step("a resource reload", PassFormsScenario::reload);
    }

    private static RenderPipeline base(String name, @Nullable BlendFunction blend) {
        return RenderPipelines.TRANSLUCENT_PARTICLE.toBuilder()
                .withLocation(Photon.id("uitest/pass_forms/" + name))
                .withColorTargetState(0, new ColorTargetState(Optional.ofNullable(blend), PhotonPipelines.HDR_FORMAT,
                        ColorTargetState.WRITE_ALL))
                .build();
    }

    private static List<Base> bases() {
        return List.of(
                new Base("over", base("over", BlendFunction.TRANSLUCENT)),
                new Base("additive", base("additive", BlendFunction.ADDITIVE)),
                new Base("opaque", base("opaque", null)),
                new Base("subtract", base("subtract",
                        new BlendFunction(BlendFactor.ONE, BlendFactor.ONE, BlendOp.REVERSE_SUBTRACT))),
                new Base("min", base("min", new BlendFunction(BlendFactor.ONE, BlendFactor.ONE, BlendOp.MIN))),
                new Base("max", base("max", new BlendFunction(BlendFactor.ONE, BlendFactor.ONE, BlendOp.MAX))));
    }

    @Nullable
    private static BlendFunction blendOf(RenderPipeline pipeline) {
        return PremultipliedBlendPlan.blendOf(pipeline);
    }

    private static void layer(TestContext ctx) {
        var bases = bases();
        for (var base : bases) {
            var pipeline = base.pipeline();
            var layer = PassForms.apply(PassForm.LAYER, pipeline);
            ctx.check(base.name() + ": a form is derived once", layer == PassForms.apply(PassForm.LAYER, pipeline),
                    "the same pipeline", "another");
            var expected = PremultipliedBlendPlan.premultiply(blendOf(pipeline));
            ctx.check(base.name() + ": the layer accumulates the premultiplied blend",
                    Objects.equals(blendOf(layer), expected), expected, blendOf(layer));
            var unchanged = Objects.equals(blendOf(pipeline), expected);
            ctx.check(base.name() + ": a blend that already accumulates is its own layer form",
                    unchanged == (layer == pipeline), unchanged ? "the base" : "a derived pipeline",
                    layer.getLocation());
            var target = Objects.requireNonNull(layer.getColorTargetStates().getFirst());
            ctx.check(base.name() + ": into the same target format", target.format() == PhotonPipelines.HDR_FORMAT,
                    PhotonPipelines.HDR_FORMAT, target.format());
        }
        var lit = base("lit", BlendFunction.ADDITIVE);
        PhotonPipelines.markLit(lit);
        ctx.check("a form draws lit what its base draws lit",
                PhotonPipelines.isLit(PassForms.apply(PassForm.LAYER, lit))
                        && PhotonPipelines.isLit(PassForms.apply(PassForm.PORTAL_INSIDE, 1, lit)), "lit", "unlit");
        PhotonPipelines.release(lit);
        for (var base : bases) PhotonPipelines.release(base.pipeline());
    }

    /** The stencil test {@code pipeline} draws with: part of its depth state on 26.3. */
    private static Optional<StencilTest> stencilOf(RenderPipeline pipeline) {
        var state = pipeline.getDepthStencilState();
        return Optional.ofNullable(state == null ? null : state.stencilTest());
    }

    private static void portal(TestContext ctx) {
        var pipeline = base("portal", BlendFunction.TRANSLUCENT);
        var coverage = PassForms.apply(PassForm.PORTAL_COVERAGE, pipeline);
        var target = Objects.requireNonNull(coverage.getColorTargetStates().getFirst());
        ctx.check("coverage blends by the most alpha drawn, into the coverage target",
                Objects.equals(blendOf(coverage), new BlendFunction(BlendFactor.ONE, BlendFactor.ONE, BlendOp.MAX))
                        && target.format() == PortalStencil.COVERAGE_FORMAT,
                "MAX into " + PortalStencil.COVERAGE_FORMAT, blendOf(coverage) + " into " + target.format());
        ctx.check("and its stencil test passes everywhere and keeps the stencil",
                stencilOf(coverage).equals(Optional.of(PassForm.UNTESTED)), PassForm.UNTESTED, stencilOf(coverage));
        var depth = Objects.requireNonNull(coverage.getDepthStencilState());
        var baseDepth = Objects.requireNonNull(pipeline.getDepthStencilState());
        // reverse-Z: nearer is larger, so a positive bias pulls nearer
        ctx.check("and is tested a little nearer, as the base is tested",
                depth.depthBiasScaleFactor() == 1f && depth.depthBiasConstant() == 4f
                        && depth.depthTest() == baseDepth.depthTest() && depth.writeDepth() == baseDepth.writeDepth(),
                "bias (1, 4)", depth);
        ctx.check("coverage names no portal", PassForms.apply(PassForm.PORTAL_COVERAGE, 5, pipeline) == coverage,
                "one coverage form", "one per id");

        var unclipped = PassForms.apply(PassForm.PORTAL_UNCLIPPED, pipeline);
        ctx.check("unclipped: its stencil test passes everywhere and keeps the stencil",
                stencilOf(unclipped).equals(Optional.of(PassForm.UNTESTED)), PassForm.UNTESTED, stencilOf(unclipped));
        ctx.check("unclipped: depth-tested and blended as its base",
                Objects.equals(blendOf(unclipped), blendOf(pipeline)) && unclipped.getDepthStencilState() != null
                        && unclipped.getDepthStencilState().depthTest() == baseDepth.depthTest()
                        && unclipped.getDepthStencilState().writeDepth() == baseDepth.writeDepth(),
                pipeline.getDepthStencilState(), unclipped.getDepthStencilState());
        ctx.check("unclipped names no portal", PassForms.apply(PassForm.PORTAL_UNCLIPPED, 5, pipeline) == unclipped,
                "one unclipped form", "one per id");

        for (var form : List.of(PassForm.PORTAL_INSIDE, PassForm.PORTAL_OUTSIDE)) {
            var compare = form == PassForm.PORTAL_INSIDE ? CompareOp.EQUAL : CompareOp.NOT_EQUAL;
            for (var id : List.of(1, 2, 255)) {
                var clipped = PassForms.apply(form, id, pipeline);
                var test = stencilOf(clipped).orElse(null);
                var keeps = test != null && test.front().fail() == StencilOperation.KEEP
                        && test.front().depthFail() == StencilOperation.KEEP
                        && test.front().pass() == StencilOperation.KEEP && test.front().equals(test.back());
                ctx.check(form + " " + id + ": compares the portal's id, and keeps the stencil",
                        test != null && keeps && test.front().compare() == compare && test.referenceValue() == id
                                && test.readMask() == PassForm.STENCIL_MASK
                                && test.writeMask() == PassForm.STENCIL_MASK,
                        compare + " against " + id + ", KEEP", test);
                ctx.check(form + " " + id + ": derived once", clipped == PassForms.apply(form, id, pipeline),
                        "the same pipeline", "another");
                ctx.check(form + " " + id + ": blends as its base",
                        Objects.equals(blendOf(clipped), blendOf(pipeline)), blendOf(pipeline), blendOf(clipped));
            }
            ctx.check(form + ": one form per id",
                    PassForms.apply(form, 1, pipeline) != PassForms.apply(form, 2, pipeline), "two", "one");
        }
        PhotonPipelines.release(pipeline);

        // a base that never tests depth: its portal forms still carry a stencil test, and still don't test depth
        var depthless = RenderPipelines.TRANSLUCENT_PARTICLE.toBuilder()
                .withLocation(Photon.id("uitest/pass_forms/depthless"))
                .withColorTargetState(0, new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT),
                        PhotonPipelines.HDR_FORMAT, ColorTargetState.WRITE_ALL))
                .withDepthStencilState(Optional.empty())
                .build();
        for (var form : List.of(PassForm.PORTAL_COVERAGE, PassForm.PORTAL_UNCLIPPED, PassForm.PORTAL_INSIDE,
                PassForm.PORTAL_OUTSIDE)) {
            var state = PassForms.apply(form, 1, depthless).getDepthStencilState();
            ctx.check("depthless " + form + ": a stencil test, depth neither tested nor written",
                    state != null && state.stencilTest() != null && state.depthTest() == CompareOp.ALWAYS_PASS
                            && !state.writeDepth(), "ALWAYS_PASS, no write, a stencil test", state);
        }
        PhotonPipelines.release(depthless);
    }

    private static List<PassState> states() {
        var states = new ArrayList<PassState>(List.of(PassState.IN_PLACE, PassState.LAYER, PassState.COVERAGE,
                PassState.IN_PLACE.in(PassForm.PORTAL_UNCLIPPED, 0), PassState.LAYER.in(PassForm.PORTAL_UNCLIPPED, 0)));
        for (var form : List.of(PassForm.PORTAL_INSIDE, PassForm.PORTAL_OUTSIDE)) {
            for (var id : List.of(1, 3)) {
                states.add(PassState.LAYER.in(form, id));
                states.add(PassState.IN_PLACE.in(form, id));
            }
        }
        return states;
    }

    private static void passes(TestContext ctx) {
        var pipeline = base("pass_additive", BlendFunction.ADDITIVE);
        checkPasses(ctx, "photon's", pipeline);
        PhotonPipelines.release(pipeline);
    }

    private static void checkPasses(TestContext ctx, String name, RenderPipeline pipeline) {
        for (var state : states()) {
            var formed = state.pipeline(pipeline);
            var expected = state.layer() ? PassForms.apply(PassForm.LAYER, pipeline) : pipeline;
            if (state.portal() != null) expected = PassForms.apply(state.portal(), state.reference(), expected);
            ctx.check(name + " " + state + ": the layer's form first, the portal's over it", formed == expected,
                    expected.getLocation(), formed.getLocation());
            var format = state.portal() == PassForm.PORTAL_COVERAGE ? PortalStencil.COVERAGE_FORMAT
                    : PhotonPipelines.HDR_FORMAT;
            // a portal form always carries a stencil test: its id, or 0 when it only passes
            var reference = state.portal() == null ? null : state.portal().stencilled() ? state.reference() : 0;
            var target = Objects.requireNonNull(formed.getColorTargetStates().getFirst());
            var stencil = stencilOf(formed).map(StencilTest::referenceValue).orElse(null);
            ctx.check(name + " " + state + ": into its target, clipped by its portal",
                    target.format() == format && Objects.equals(stencil, reference),
                    format + ", stencil " + reference, target.format() + ", stencil " + stencil);
        }
    }

    private static RenderPipeline foreignPipeline(String name, BlendFunction blend) {
        return RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
                .withLocation(Photon.id("uitest/pass_forms/foreign_" + name))
                .withColorTargetState(new ColorTargetState(blend))
                .withVertexBinding(0, PhotonPipelines.PARTICLE_FORMAT)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .build();
    }

    /** A render type's pipeline targets the main target; Photon's draw it into its own. */
    private static void foreign(TestContext ctx) {
        var pipeline = foreignPipeline("adopted", BlendFunction.TRANSLUCENT);
        var adopted = PhotonPipelines.adopt(pipeline);
        var target = Objects.requireNonNull(adopted.getColorTargetStates().getFirst());
        ctx.check("adopted into Photon's target format", target.format() == PhotonPipelines.HDR_FORMAT,
                PhotonPipelines.HDR_FORMAT, target.format());
        ctx.check("blended, depth-tested and laid out as authored",
                Objects.equals(blendOf(adopted), blendOf(pipeline))
                        && Objects.equals(adopted.getDepthStencilState(), pipeline.getDepthStencilState())
                        && adopted.getVertexFormatBinding(0) == pipeline.getVertexFormatBinding(0)
                        && adopted.getShaders().get(ShaderType.VERTEX).equals(pipeline.getShaders().get(ShaderType.VERTEX)),
                "as authored", adopted);
        ctx.check("adopted once", adopted == PhotonPipelines.adopt(pipeline), "the same pipeline", "another");
        ctx.check("a pipeline already in the format is its own", PhotonPipelines.adopt(adopted) == adopted,
                "itself", "a copy");
        checkPasses(ctx, "adopted", adopted);

        var unused = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
                .withLocation(Photon.id("uitest/pass_forms/foreign_unused_target"))
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withUnusedColorTargetState(1)
                .withVertexBinding(0, PhotonPipelines.PARTICLE_FORMAT)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .build();
        var adoptedUnused = PhotonPipelines.adopt(unused);
        for (var copy : List.of(adoptedUnused, PassForms.apply(PassForm.PORTAL_INSIDE, 1, adoptedUnused))) {
            var targets = copy.getColorTargetStates();
            ctx.check(copy.getLocation() + ": keeps the unused target after its own",
                    targets.size() == 2 && targets.get(0) != null
                            && targets.get(0).format() == PhotonPipelines.HDR_FORMAT && targets.get(1) == null,
                    "[" + PhotonPipelines.HDR_FORMAT + ", unused]", targets.toString());
        }
        PassForms.release(adopted);
        PassForms.release(adoptedUnused);
    }

    private static void deferral(TestContext ctx) {
        for (var preset : BlendMode.Preset.values()) {
            // reading the destination or replacing it has no equivalent in a transparent layer
            checkDeferral(ctx, preset + " texture", new TextureMaterial(), preset,
                    preset != BlendMode.Preset.OPAQUE && preset != BlendMode.Preset.MULTIPLY);
        }
        // the setting's own blend says the opposite each time: a foreign type does not follow it
        checkDeferral(ctx, "invert foreign", new ForeignMaterial("invert", BlendFunction.INVERT),
                BlendMode.Preset.ALPHA, false);
        checkDeferral(ctx, "additive foreign", new ForeignMaterial("additive", BlendFunction.ADDITIVE),
                BlendMode.Preset.MULTIPLY, true);
    }

    private static void checkDeferral(TestContext ctx, String name, IMaterial drawn, BlendMode.Preset authored,
                                      boolean deferred) {
        var material = new MaterialSetting(drawn);
        material.setBlend(authored.create());
        var emitter = new ParticleEmitter();
        var renderer = emitter.config.renderer;
        renderer.setLayer(RendererSetting.Layer.Translucent);
        renderer.setCompositeMode(FXCompositeMode.LATE);
        renderer.getMaterials().clear();
        renderer.getMaterials().add(material);
        var stage = emitter.config.defaultRenderRuntime.effectiveStage();
        var expected = deferred ? PhotonStage.DEFERRED : RendererSetting.Layer.Translucent.stage;
        ctx.check("a late " + name + " material goes to " + expected, stage == expected, expected, stage);
    }

    /** A third party's material: its own render type, blended by {@code blend} whatever its setting says. */
    private static final class ForeignMaterial implements IMaterial {
        private final RenderType type;

        ForeignMaterial(String name, BlendFunction blend) {
            type = RenderType.create("photon_uitest_pass_forms_" + name,
                    RenderSetup.builder(foreignPipeline(name, blend)).createRenderSetup());
        }

        @Override
        public IGuiTexture preview() {
            return IGuiTexture.EMPTY;
        }

        @Override
        public RenderType getRenderType(MaterialSetting setting, PrimitiveTopology mode) {
            return type;
        }
    }

    private static void release(TestContext ctx) {
        var pipeline = base("released", new BlendFunction(BlendFactor.ONE, BlendFactor.ONE, BlendOp.REVERSE_SUBTRACT));
        PhotonPipelines.markLit(pipeline);
        var layer = PassForms.apply(PassForm.LAYER, pipeline);
        var inside = PassForms.apply(PassForm.PORTAL_INSIDE, 1, layer);
        var blend = blendOf(inside);
        ctx.check("the forms carry the blend op and the lights",
                blend != null && blend.color().op() == BlendOp.REVERSE_SUBTRACT && PhotonPipelines.isLit(inside),
                "reverse subtract, lit", blend + ", lit " + PhotonPipelines.isLit(inside));
        var before = PassForms.derivedCount();
        PhotonPipelines.release(pipeline);
        var forgotten = before - PassForms.derivedCount();
        ctx.check("releasing a base forgets every form derived from it, at any depth",
                !PhotonPipelines.isLit(layer) && !PhotonPipelines.isLit(inside) && forgotten == 2,
                "2 forms forgotten, unlit", forgotten + " forgotten, lit " + PhotonPipelines.isLit(inside));
        var again = PassForms.apply(PassForm.LAYER, pipeline);
        ctx.check("and a form asked for again is derived afresh", again != layer, "a new pipeline", "the released one");
        PhotonPipelines.release(pipeline);
    }

    /** A reload rebuilds the custom shaders' pipelines, so the forms of the old ones go too. */
    private static void reload(TestContext ctx) {
        var key = new PhotonPipelines.CustomShaderKey(Photon.id("core/particle"),
                Photon.id("core/devtest/depth_probe_native"), Map.of(), List.of(), List.of("SamplerSceneDepth"),
                PhotonPipelines.ParticlePipelineKey.DEFAULT);
        var custom = PhotonPipelines.customShader(key);
        var inside = PassState.LAYER.in(PassForm.PORTAL_INSIDE, 1).pipeline(custom);
        var before = PassForms.derivedCount();
        PhotonRenderTypes.onResourceReload();
        var forgotten = before - PassForms.derivedCount();
        ctx.check("the old pipeline's forms are forgotten", forgotten >= 2, ">= 2", forgotten);
        var rebuilt = PhotonPipelines.customShader(key);
        var rebuiltInside = PassState.LAYER.in(PassForm.PORTAL_INSIDE, 1).pipeline(rebuilt);
        ctx.check("the rebuilt pipeline's forms are derived from it", rebuilt != custom && rebuiltInside != inside,
                "new pipelines", rebuilt == custom ? "the old base" : "the old form");
        PassForms.release(rebuilt);
    }
}
