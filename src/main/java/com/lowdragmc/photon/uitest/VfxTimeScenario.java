package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.RepeatNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RhythmNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Function;

/** Values that go by the time of the effect rather than by a life. */
@LDLRegisterClient(name = "vfx_time", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxTimeScenario implements UIScenario {
    @Override
    public void define(ScenarioBuilder s) {
        s.step("repeats", VfxTimeScenario::repeats)
                .step("rhythms", VfxTimeScenario::rhythms)
                .step("flickers", VfxTimeScenario::flickers)
                .step("each on its own", VfxTimeScenario::apart)
                .step("in a spawner", VfxTimeScenario::spawns)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Node block, String name) {
        return block.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, "Float");
    }

    /** One particle that keeps what nodes give in every step, by the names they have here. */
    private static VfxSim watching(int particles, Map<String, Function<VFXGraph, VFXSystemBuilder.Node>> nodes, String port) {
        return VfxSim.keeping(graph -> {
            var system = graph.system().capacity(particles);
            system.spawn(SpawnBurstBlock.class).input("count", (float) particles);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
            nodes.forEach((name, node) -> graph.connect(node.apply(graph).model(), port, own(system.update(SetAttributeBlock.Any.class), name).model(), "value"));
            system.output(QuadOutputContext.class);
        });
    }

    private static void compare(TestContext ctx, VfxSim sim, Map<String, DoubleUnaryOperator> expected, double off) {
        var worst = new LinkedHashMap<String, Double>();
        for (int i = 1; i <= 50; i++) {
            var p = sim.run(VfxSim.STEP).particles().getFirst();
            double time = i * VfxSim.STEP;
            expected.forEach((name, value) -> worst.merge(name, Math.abs(p.get("custom_" + name) - value.applyAsDouble(time)), Math::max));
        }
        worst.forEach((name, most) -> ctx.check(name, most <= off, "off by at most " + off, most));
    }

    private static double fract(double x) {
        return x - Math.floor(x);
    }

    private static void repeats(TestContext ctx) {
        try (var sim = watching(1, Map.of(
                "again", graph -> graph.node(RepeatNode.class).input("length", 0.73f),
                "bounces", graph -> graph.node(RepeatNode.class).option(RepeatNode.MODE, RepeatNode.BACK_AND_FORTH).input("length", 0.73f),
                "once", graph -> graph.node(RepeatNode.class).option(RepeatNode.MODE, RepeatNode.ONCE).input("length", 0.73f).input("begins", 0.4f),
                "never", graph -> graph.node(RepeatNode.class).option(RepeatNode.MODE, RepeatNode.ONCE).input("length", 0f)), "share")) {
            compare(ctx, sim, Map.of("again", t -> fract(t / 0.73), "bounces", t -> 1 - Math.abs(2 * fract(t / 1.46) - 1),
                    "once", t -> Math.clamp((t - 0.4) / 0.73, 0, 1), "never", t -> 1), 1e-3);
        }
    }

    private static VFXSystemBuilder.Node rhythm(VFXGraph graph, String shape) {
        return graph.node(RhythmNode.class).option(RhythmNode.SHAPE, shape).input(RhythmNode.LOWEST, 1f).input(RhythmNode.HIGHEST, 3f)
                .input("rate", 1.37f).input("phase", 0.11f);
    }

    private static void rhythms(TestContext ctx) {
        try (var sim = watching(1, Map.of(
                "wave", graph -> rhythm(graph, RhythmNode.WAVE), "triangle", graph -> rhythm(graph, RhythmNode.TRIANGLE),
                "saw", graph -> rhythm(graph, RhythmNode.SAW), "pulse", graph -> rhythm(graph, RhythmNode.PULSE).input("width", 0.3f),
                "beat", graph -> rhythm(graph, RhythmNode.BEAT).input("sharpness", 2f)), "value")) {
            DoubleUnaryOperator at = t -> fract(t * 1.37 + 0.11);
            compare(ctx, sim, Map.of("wave", t -> 2 - Math.cos(2 * Math.PI * at.applyAsDouble(t)), "triangle", t -> 3 - 2 * Math.abs(2 * at.applyAsDouble(t) - 1),
                    "saw", t -> 1 + 2 * at.applyAsDouble(t), "pulse", t -> at.applyAsDouble(t) < 0.3 ? 3 : 1,
                    "beat", t -> 1 + 2 * Math.pow(1 - at.applyAsDouble(t), 2)), 2e-3);
        }
    }

    private static void flickers(TestContext ctx) {
        try (var sim = watching(3, Map.of("one", graph -> graph.node(RhythmNode.class).input("rate", 5f), "other", graph -> graph.node(RhythmNode.class).input("rate", 5f)), "value")) {
            double least = 1, most = 0, jump = 0, before = Double.NaN, between = 0, among = 0;
            for (int i = 0; i < 200; i++) {
                var all = sim.run(VfxSim.STEP / 2).particles();
                double now = all.getFirst().get("custom_one");
                least = Math.min(least, now);
                most = Math.max(most, now);
                if (!Double.isNaN(before)) jump = Math.max(jump, Math.abs(now - before));
                between = Math.max(between, Math.abs(now - all.getFirst().get("custom_other")));
                among = Math.max(among, VfxSim.max(all, p -> p.get("custom_one")) - VfxSim.min(all, p -> p.get("custom_one")));
                before = now;
            }
            ctx.check("uses the room there is", least < 0.2 && most > 0.8, "nearly 0 to 1", least + " to " + most);
            ctx.check("without a jump", jump <= 1.5 * 5 * VfxSim.STEP + 1e-3, "at most " + 1.5 * 5 * VfxSim.STEP, jump);
            ctx.check("no two of them are the same", between > 0.3, "far apart", between);
            ctx.check("the same for all particles", among == 0, 0, among);
        }
    }

    private static void apart(TestContext ctx) {
        for (var shape : List.of(RhythmNode.FLICKER, RhythmNode.WAVE)) {
            try (var sim = watching(64, Map.of("own", graph -> graph.node(RhythmNode.class).option(RhythmNode.SHAPE, shape).option(RhythmNode.APART, true)), "value")) {
                var all = sim.run(0.5).particles();
                double spread = VfxSim.max(all, p -> p.get("custom_own")) - VfxSim.min(all, p -> p.get("custom_own"));
                ctx.check(shape + " goes its own way for each", spread > 0.7, "far apart", spread);
            }
        }
    }

    private static void spawns(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = graph.system().capacity(1000);
            var pulse = graph.node(RhythmNode.class).option(RhythmNode.SHAPE, RhythmNode.PULSE).option(RhythmNode.APART, true).input(RhythmNode.HIGHEST, 200f).input("rate", 1f);
            graph.connect(pulse.model(), "value", system.spawn(SpawnRateBlock.class).model(), "rate");
            system.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
            system.output(QuadOutputContext.class);
        })) {
            double half = sim.run(0.5).particles().size(), whole = sim.run(0.45).particles().size();
            ctx.check("born while it is on", Math.abs(half - 100) <= 11, 100, half);
            ctx.check("and not while it is off", whole == half, half, whole);
        }
    }
}
