package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.nodes.artistic.curve.SampleCurveNode;
import com.lowdragmc.lowdraglib2.math.curve.CurveKeys;
import com.lowdragmc.lowdraglib2.math.curve.CurvePreset;
import com.lowdragmc.lowdraglib2.math.curve.ExplicitCubicBezierCurve2;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector2f;

/** A curve is the same on the graphics card as in the editor it was drawn with. */
@LDLRegisterClient(name = "vfx_curves", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxCurvesScenario implements UIScenario {
    private static final int PARTICLES = 2000;

    @Override
    public void define(ScenarioBuilder s) {
        s.step("as in the editor", VfxCurvesScenario::compare)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static Map<String, CurveValue> curves() {
        var curves = new LinkedHashMap<String, CurveValue>();
        for (var preset : CurvePreset.values()) curves.put(preset.name().toLowerCase(), new CurveValue(preset.create(), -2, 3));
        curves.put("dragged", new CurveValue(List.of(
                bezier(0.1f, 0.2f, 0.4f, 0.9f, 0.12f, 0.1f, 0.42f, 0.8f), bezier(0.42f, 0.8f, 0.43f, 0.2f, 0.95f, 0, 0.98f, 0.6f)), 0, 1));
        var steps = CurveKeys.lines(0, 0.2f, 0.3f, 0.9f, 0.7f, 0.1f, 1, 0.5f);
        for (int key = 0; key < 3; key++) CurveKeys.setTangent(steps, key, CurveKeys.Tangent.STEP);
        curves.put("steps", new CurveValue(steps, 0, 1));
        return curves;
    }

    private static ExplicitCubicBezierCurve2 bezier(float x0, float y0, float a, float b, float c, float d, float x1, float y1) {
        return new ExplicitCubicBezierCurve2(new Vector2f(x0, y0), new Vector2f(a, b), new Vector2f(c, d), new Vector2f(x1, y1));
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Node block, String name) {
        return block.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, "Float");
    }

    private static void compare(TestContext ctx) {
        var curves = curves();
        try (var sim = VfxSim.keeping(graph -> {
            var system = graph.system().capacity(PARTICLES);
            system.spawn(SpawnBurstBlock.class).input("count", (float) PARTICLES);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
            var time = graph.node(RandomNode.class).input("min", -0.1f).input("max", 1.1f);
            graph.connect(time.model(), "value", own(system.start(SetAttributeBlock.Any.class), "time").model(), "value");
            curves.forEach((name, curve) -> {
                var sample = graph.node(SampleCurveNode.class).input("curve", curve);
                graph.connect(time.model(), "value", sample.model(), "time");
                graph.connect(sample.model(), "value", own(system.start(SetAttributeBlock.Any.class), name).model(), "value");
            });
            system.output(QuadOutputContext.class);
        })) {
            var particles = sim.run(VfxSim.STEP).particles();
            ctx.check("all are there", particles.size() == PARTICLES, PARTICLES, particles.size());
            curves.forEach((name, curve) -> {
                double most = 0, at = 0;
                for (var particle : particles) {
                    float x = particle.get("custom_time");
                    double off = Math.abs(particle.get("custom_" + name) - curve.sample(x)) / (curve.upper() - curve.lower());
                    if (off <= most) continue;
                    most = off;
                    at = x;
                }
                ctx.check(name, most < 2e-3, "off by at most 0.002", most + " at " + at);
            });
        }
    }
}
