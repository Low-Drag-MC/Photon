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
import com.lowdragmc.photon.client.render.PhotonStage;
import com.lowdragmc.photon.client.render.PremultipliedBlendPlan;
import com.lowdragmc.photon.client.render.pass.PassForm;
import com.lowdragmc.photon.client.render.pass.PassForms;
import com.lowdragmc.photon.client.render.pass.PassState;
import com.lowdragmc.photon.client.render.pass.StencilReference;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.neoforged.neoforge.client.stencil.StencilOperation;
import org.lwjgl.opengl.GL14;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The pass forms ({@link PassForm}, {@link PassForms}, {@link PassState}) and the dynamic stencil reference
 * ({@link StencilReference}) on their own, without a frame: what each form makes of a pipeline, that a form is derived
 * once, that a third party's draw is handed the very pipeline Photon's own takes, and that releasing a base takes its
 * forms with it.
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
                .step("a third party's draw", PassFormsScenario::foreign)
                .step("a third party's material defers by what it draws with", PassFormsScenario::deferral)
                .step("the stencil reference", PassFormsScenario::stencilReference)
                .step("release", PassFormsScenario::release);
    }

    private static RenderPipeline base(String name, @Nullable BlendFunction blend, int equation) {
        var pipeline = RenderPipelines.TRANSLUCENT_PARTICLE.toBuilder()
                .withLocation(Photon.id("uitest/pass_forms/" + name))
                .withColorTargetState(new ColorTargetState(Optional.ofNullable(blend), ColorTargetState.WRITE_ALL))
                .build();
        return PhotonPipelines.withBlendEquation(pipeline, equation);
    }

    private static List<Base> bases() {
        return List.of(
                new Base("over", base("over", BlendFunction.TRANSLUCENT, PhotonPipelines.BLEND_EQUATION_ADD)),
                new Base("additive", base("additive", BlendFunction.ADDITIVE, PhotonPipelines.BLEND_EQUATION_ADD)),
                new Base("opaque", base("opaque", null, PhotonPipelines.BLEND_EQUATION_ADD)),
                new Base("subtract", base("subtract", BlendFunction.ADDITIVE,
                        PremultipliedBlendPlan.BLEND_EQUATION_REVERSE_SUBTRACT)),
                new Base("min", base("min", BlendFunction.TRANSLUCENT, GL14.GL_MIN)),
                new Base("max", base("max", BlendFunction.ADDITIVE, GL14.GL_MAX)));
    }

    @Nullable
    private static BlendFunction blendOf(RenderPipeline pipeline) {
        return pipeline.getColorTargetState().blendFunction().orElse(null);
    }

    private static void layer(TestContext ctx) {
        var bases = bases();
        for (var base : bases) {
            var pipeline = base.pipeline();
            var layer = PassForms.apply(PassForm.LAYER, pipeline);
            ctx.check(base.name() + ": a form is derived once", layer == PassForms.apply(PassForm.LAYER, pipeline),
                    "the same pipeline", "another");
            var expected = PremultipliedBlendPlan.premultiply(blendOf(pipeline), PhotonPipelines.blendEquation(pipeline));
            ctx.check(base.name() + ": the layer accumulates the premultiplied blend",
                    Objects.equals(blendOf(layer), expected.function())
                            && PhotonPipelines.blendEquation(layer) == expected.equation(),
                    expected, blendOf(layer) + " eq " + PhotonPipelines.blendEquation(layer));
            boolean unchanged = Objects.equals(blendOf(pipeline), expected.function())
                    && PhotonPipelines.blendEquation(pipeline) == expected.equation();
            ctx.check(base.name() + ": a blend that already accumulates is its own layer form",
                    unchanged == (layer == pipeline), unchanged ? "the base" : "a derived pipeline",
                    layer.getLocation());
        }
        var lit = base("lit", BlendFunction.ADDITIVE, PhotonPipelines.BLEND_EQUATION_ADD);
        PhotonPipelines.markLit(lit);
        ctx.check("a form draws lit what its base draws lit",
                PhotonPipelines.isLit(PassForms.apply(PassForm.LAYER, lit))
                        && PhotonPipelines.isLit(PassForms.apply(PassForm.PORTAL_INSIDE, lit)), "lit", "unlit");
        PhotonPipelines.release(lit);
        for (var base : bases) PhotonPipelines.release(base.pipeline());
    }

    private static void portal(TestContext ctx) {
        var pipeline = RenderPipelines.TRANSLUCENT_PARTICLE;
        var coverage = PassForms.apply(PassForm.PORTAL_COVERAGE, pipeline);
        ctx.check("coverage blends by the most alpha drawn",
                PhotonPipelines.blendEquation(coverage) == GL14.GL_MAX
                        && Objects.equals(blendOf(coverage), BlendFunction.ADDITIVE),
                "MAX, additive", blendOf(coverage) + " eq " + PhotonPipelines.blendEquation(coverage));
        ctx.check("and tests no stencil", coverage.getStencilTest().isEmpty(), "none", coverage.getStencilTest());
        var depth = Objects.requireNonNull(coverage.getDepthStencilState());
        var baseDepth = Objects.requireNonNull(pipeline.getDepthStencilState());
        ctx.check("and is tested a little nearer, as the base is tested",
                depth.depthBiasScaleFactor() == -1f && depth.depthBiasConstant() == -4f
                        && depth.depthTest() == baseDepth.depthTest() && depth.writeDepth() == baseDepth.writeDepth(),
                "bias (-1, -4)", depth);

        for (var form : List.of(PassForm.PORTAL_INSIDE, PassForm.PORTAL_OUTSIDE)) {
            var clipped = PassForms.apply(form, pipeline);
            var test = clipped.getStencilTest().orElse(null);
            var compare = form == PassForm.PORTAL_INSIDE ? CompareOp.EQUAL : CompareOp.NOT_EQUAL;
            boolean keeps = test != null && test.front().fail() == StencilOperation.KEEP
                    && test.front().depthFail() == StencilOperation.KEEP
                    && test.front().pass() == StencilOperation.KEEP && test.front().equals(test.back());
            ctx.check(form + ": compares the pass's reference, and keeps the stencil",
                    test != null && keeps && test.front().compare() == compare
                            && test.referenceValue() == StencilReference.DYNAMIC
                            && test.readMask() == PassForm.STENCIL_MASK && test.writeMask() == PassForm.STENCIL_MASK,
                    compare + " against DYNAMIC, KEEP", test);
            ctx.check(form + ": blends as its base", Objects.equals(blendOf(clipped), blendOf(pipeline))
                    && PhotonPipelines.blendEquation(clipped) == PhotonPipelines.blendEquation(pipeline),
                    blendOf(pipeline), blendOf(clipped));
        }
    }

    private static List<PassState> states() {
        return List.of(PassState.IN_PLACE, PassState.LAYER, PassState.COVERAGE,
                PassState.LAYER.in(PassForm.PORTAL_INSIDE), PassState.LAYER.in(PassForm.PORTAL_OUTSIDE),
                PassState.IN_PLACE.in(PassForm.PORTAL_INSIDE), PassState.IN_PLACE.in(PassForm.PORTAL_OUTSIDE));
    }

    private static void passes(TestContext ctx) {
        var pipeline = base("pass_additive", BlendFunction.ADDITIVE, PhotonPipelines.BLEND_EQUATION_ADD);
        for (var state : states()) {
            var expected = state.layer() ? PassForms.apply(PassForm.LAYER, pipeline) : pipeline;
            if (state.portal() != null) expected = PassForms.apply(state.portal(), expected);
            ctx.check(state + ": the layer's form first, the portal's over it", state.pipeline(pipeline) == expected,
                    expected.getLocation(), state.pipeline(pipeline).getLocation());
        }
        PhotonPipelines.release(pipeline);
    }

    /** NeoForge keeps what a modifier returns for good: only a pipeline never released goes through it. */
    private static void foreign(TestContext ctx) {
        var pipeline = RenderPipelines.TRANSLUCENT_PARTICLE;
        for (var state : states()) {
            var drawn = new RenderPipeline[1];
            state.withModifiers(() -> drawn[0] = RenderSystem.applyPipelineModifiers(pipeline));
            ctx.check(state + ": a render type's draw gets the pipeline Photon's own draws take",
                    drawn[0] == state.pipeline(pipeline), state.pipeline(pipeline).getLocation(),
                    drawn[0] == null ? null : drawn[0].getLocation());
        }
        ctx.check("and the modifiers are all popped", RenderSystem.applyPipelineModifiers(pipeline) == pipeline,
                "none", "some left");
        for (var form : PassForm.values()) {
            var derived = PassForms.apply(form, pipeline);
            if (derived == pipeline) continue;
            var expected = pipeline.getLocation().withSuffix("/transform/" + form.key.identifier().toString().replace(':', '/'));
            ctx.check(form + " carries the name NeoForge gives a modifier's result", derived.getLocation().equals(expected),
                    expected, derived.getLocation());
        }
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
                    RenderSetup.builder(RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
                            .withLocation(Photon.id("uitest/pass_forms/foreign_" + name))
                            .withVertexShader("core/position_color")
                            .withFragmentShader("core/position_color")
                            .withColorTargetState(new ColorTargetState(blend))
                            .withVertexFormat(PhotonPipelines.PARTICLE_FORMAT, VertexFormat.Mode.QUADS)
                            .build()).createRenderSetup());
        }

        @Override
        public IGuiTexture preview() {
            return IGuiTexture.EMPTY;
        }

        @Override
        public RenderType getRenderType(MaterialSetting setting, VertexFormat.Mode mode) {
            return type;
        }
    }

    private static void stencilReference(TestContext ctx) {
        ctx.check("outside a scope the reference is 0", StencilReference.resolve(StencilReference.DYNAMIC) == 0, 0,
                StencilReference.resolve(StencilReference.DYNAMIC));
        try (var outer = StencilReference.set(3)) {
            ctx.check("a scope sets it", StencilReference.resolve(StencilReference.DYNAMIC) == 3, 3,
                    StencilReference.resolve(StencilReference.DYNAMIC));
            try (var inner = StencilReference.set(7)) {
                ctx.check("a nested one overrides it", StencilReference.resolve(StencilReference.DYNAMIC) == 7, 7,
                        StencilReference.resolve(StencilReference.DYNAMIC));
            }
            ctx.check("and gives it back as it closes", StencilReference.resolve(StencilReference.DYNAMIC) == 3, 3,
                    StencilReference.resolve(StencilReference.DYNAMIC));
            ctx.check("a test naming its own reference keeps it", StencilReference.resolve(5) == 5, 5,
                    StencilReference.resolve(5));
        }
        ctx.check("closed, it is 0 again", StencilReference.resolve(StencilReference.DYNAMIC) == 0, 0,
                StencilReference.resolve(StencilReference.DYNAMIC));
    }

    private static void release(TestContext ctx) {
        var pipeline = base("released", BlendFunction.ADDITIVE, PremultipliedBlendPlan.BLEND_EQUATION_REVERSE_SUBTRACT);
        PhotonPipelines.markLit(pipeline);
        var layer = PassForms.apply(PassForm.LAYER, pipeline);
        var inside = PassForms.apply(PassForm.PORTAL_INSIDE, layer);
        ctx.check("the forms carry the equation and the lights",
                PhotonPipelines.blendEquation(inside) == PremultipliedBlendPlan.BLEND_EQUATION_REVERSE_SUBTRACT
                        && PhotonPipelines.isLit(inside), "reverse subtract, lit",
                PhotonPipelines.blendEquation(inside) + ", lit " + PhotonPipelines.isLit(inside));
        PhotonPipelines.release(pipeline);
        ctx.check("releasing a base forgets every form derived from it, at any depth",
                PhotonPipelines.blendEquation(layer) == PhotonPipelines.BLEND_EQUATION_ADD
                        && PhotonPipelines.blendEquation(inside) == PhotonPipelines.BLEND_EQUATION_ADD
                        && !PhotonPipelines.isLit(layer) && !PhotonPipelines.isLit(inside),
                "forgotten", "still known");
        var again = PassForms.apply(PassForm.LAYER, pipeline);
        ctx.check("and a form asked for again is derived afresh", again != layer, "a new pipeline", "the released one");
        PhotonPipelines.release(pipeline);
    }
}
