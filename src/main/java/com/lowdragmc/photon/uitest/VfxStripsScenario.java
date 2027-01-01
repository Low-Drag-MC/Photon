package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gpu.GpuSort;
import com.lowdragmc.photon.client.gpu.gl.GlDevice;
import com.lowdragmc.photon.client.vfx.compiler.KernelInterface;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.Per;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import org.joml.Vector3f;
import org.joml.Vector4f;

import static org.lwjgl.opengl.GL45C.glNamedBufferSubData;

/** Particles that are born as strips, what random numbers belong to, and values that come, go and follow. */
@LDLRegisterClient(name = "vfx_strips", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxStripsScenario implements UIScenario {
    private static final int POINTS = 7;

    @Override
    public void define(ScenarioBuilder s) {
        s.step("a burst of strips", VfxStripsScenario::burst)
                .step("strips one after the other", VfxStripsScenario::rate)
                .step("strips of who sets them off", VfxStripsScenario::triggered)
                .step("room for so many", VfxStripsScenario::limited)
                .step("one for each strip", VfxStripsScenario::shared)
                .step("random numbers that change", VfxStripsScenario::changing)
                .step("random numbers of a spawner", VfxStripsScenario::drawnBySpawner)
                .step("random numbers by number", VfxStripsScenario::numbered)
                .step("along the strip", VfxStripsScenario::along)
                .step("along it after a reload", VfxStripsScenario::reloaded)
                .step("comes and goes", VfxStripsScenario::envelopes)
                .step("goes when it is stopped", VfxStripsScenario::stopped)
                .step("follows a value", VfxStripsScenario::approaches)
                .step("over the effect's time", VfxStripsScenario::overTime)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static VfxSim strips(int most, Consumer<VFXSystemBuilder> more) {
        return VfxSim.keeping(graph -> {
            var system = graph.system().strips(most, POINTS);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            more.accept(system);
            keep(graph, graph.node(OnStripNode.class), "strip", system, "index");
            system.output(QuadOutputContext.class);
        });
    }

    private static VFXSystemBuilder.Node any(VFXSystemBuilder.Node block, String attribute) {
        return block.option(AttributeOption.ATTRIBUTE, attribute);
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Node block, String name, String type) {
        return any(block, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, type);
    }

    /** Keeps outputs of a node in attributes of the same name in every step. */
    private static void keep(VFXGraph graph, VFXSystemBuilder.Node node, String first, VFXSystemBuilder system, String... more) {
        var ports = new ArrayList<>(List.of(more));
        ports.addFirst(first);
        for (var port : ports) graph.connect(node.model(), port, own(system.update(SetAttributeBlock.Any.class), port, "Int").model(), "value");
    }

    private static Map<Integer, List<Particle>> byStrip(List<Particle> particles) {
        return particles.stream().collect(Collectors.groupingBy(p -> (int) p.get("custom_strip")));
    }

    private static double spread(List<Particle> particles, ToDoubleFunction<Particle> of) {
        return VfxSim.max(particles, of) - VfxSim.min(particles, of);
    }

    private static void near(TestContext ctx, String what, double expected, double got, double off) {
        ctx.check(what, Math.abs(expected - got) <= off, expected, got);
    }

    private static void whole(TestContext ctx, String what, List<Particle> particles, int strips) {
        var by = byStrip(particles);
        ctx.check(what + ": strips", by.size() == strips, strips, by.size());
        boolean whole = by.values().stream().allMatch(strip -> strip.size() == POINTS
                && strip.stream().map(p -> (int) p.get("custom_index")).collect(Collectors.toSet()).size() == POINTS);
        ctx.check(what + ": each has all its points", whole);
    }

    private static void burst(TestContext ctx) {
        try (var sim = strips(5, system -> system.spawn(SpawnBurstBlock.class).input("count", 3f))) {
            sim.run(0.2);
            whole(ctx, "three", sim.particles(), 3);
        }
        try (var sim = strips(5, system -> system.spawn(SpawnBurstBlock.class).input("count", 50f))) {
            sim.run(0.2);
            whole(ctx, "no more than there is room for", sim.particles(), 5);
        }
    }

    private static void rate(TestContext ctx) {
        try (var sim = strips(200, system -> system.spawn(SpawnRateBlock.class).input("rate", 90f))) {
            sim.run(1);
            var particles = sim.particles();
            whole(ctx, "a second of them", particles, 90);
            var by = byStrip(particles);
            near(ctx, "all points of a strip are as old", 0, by.values().stream().mapToDouble(strip -> spread(strip, p -> p.get("age"))).max().orElse(1), 1e-6);
            var ages = new ArrayList<Double>();
            by.values().forEach(strip -> ages.add((double) strip.getFirst().get("age")));
            ages.sort(null);
            double off = 0;
            for (int i = 1; i < ages.size(); i++) off = Math.max(off, Math.abs(ages.get(i) - ages.get(i - 1) - 1 / 90.0));
            near(ctx, "the strips are evenly apart", 0, off, 1e-3);
        }
        // some of them end, new ones take their places
        try (var sim = strips(20, system -> {
            system.spawn(SpawnRateBlock.class).input("rate", 40f);
            system.start(SetAttributeBlock.Lifetime.class).option(SetAttributeBlock.RANDOM, SetAttributeBlock.UNIFORM)
                    .option(Per.OPTION, Per.STRIP).input("a", 0.1f).input("b", 0.6f);
        })) {
            sim.run(3);
            var particles = sim.particles();
            whole(ctx, "after many have come and gone", particles, particles.size() / POINTS);
            ctx.check("there are some", particles.size() > 5 * POINTS && particles.size() <= 20 * POINTS, "6 to 20 strips", particles.size() / (double) POINTS);
        }
    }

    private static void triggered(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            var source = graph.system().capacity(16);
            source.spawn(SpawnBurstBlock.class).input("count", 6f);
            source.start(SetAttributeBlock.Position.class).between(new Vector3f(-5), new Vector3f(5));
            source.start(SetAttributeBlock.Lifetime.class).input("value", 0.3f);
            source.output(QuadOutputContext.class);
            var strips = graph.system().strips(40, POINTS);
            strips.inherit("position").start(SetAttributeBlock.Lifetime.class).input("value", 100f);
            keep(graph, graph.node(OnStripNode.class), "strip", strips, "index");
            strips.output(QuadOutputContext.class);
            source.trigger(TriggerBlock.DEATH, strips).input("count", 2);
        })) {
            sim.run(1);
            var particles = sim.particles(1);
            whole(ctx, "two for each", particles, 12);
            var by = byStrip(particles);
            near(ctx, "a strip is where the one was that ended", 0, by.values().stream().mapToDouble(strip -> spread(strip, p -> p.get("position", 0))).max().orElse(1), 1e-6);
            var places = new HashSet<Float>();
            by.values().forEach(strip -> places.add(strip.getFirst().get("position", 0)));
            ctx.check("in as many places as there were", places.size() == 6, 6, places.size());
        }
    }

    private static void limited(TestContext ctx) {
        try (var sim = strips(50, system -> system.spawn(SpawnRateBlock.class).input("rate", 40f))) {
            sim.run(VfxSim.STEP);
            glNamedBufferSubData(GlDevice.idOf(sim.instance.systems().getFirst().state()), KernelInterface.LIMIT, new int[]{POINTS * 9 + 4 + 1});
            sim.run(2);
            whole(ctx, "none is cut short", sim.particles(), 9);
        }
    }

    private static void shared(TestContext ctx) {
        try (var sim = strips(30, system -> {
            system.spawn(SpawnBurstBlock.class).input("count", 30f);
            system.start(PositionShapeBlock.class).option(Per.OPTION, Per.STRIP);
            system.start(SetAttributeBlock.Size.class).option(SetAttributeBlock.RANDOM, SetAttributeBlock.UNIFORM).option(Per.OPTION, Per.STRIP).input("a", 0f).input("b", 1f);
            any(system.start(SetAttributeBlock.Any.class), "mass").option(SetAttributeBlock.RANDOM, SetAttributeBlock.UNIFORM).input("a", 0f).input("b", 1f);
            system.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.RANDOM).option(Per.OPTION, Per.STRIP);
        })) {
            sim.run(VfxSim.STEP);
            var by = byStrip(sim.particles());
            for (var what : List.of("position", "size", "velocity")) {
                near(ctx, what + " is the same along a strip", 0, by.values().stream().mapToDouble(strip -> spread(strip, p -> p.get(what))).max().orElse(1), 1e-6);
                double between = spread(by.values().stream().map(List::getFirst).toList(), p -> p.get(what));
                ctx.check(what + " is another one from strip to strip", between > 0.4, "over 0.4", between);
            }
            ctx.check("not so where nobody asked for it", by.values().stream().allMatch(strip -> spread(strip, p -> p.get("mass")) > 0.1));
        }
    }

    private static void changing(TestContext ctx) {
        try (var sim = strips(4, system -> {
            var graph = system.graph();
            system.spawn(SpawnBurstBlock.class).input("count", 4f);
            for (var per : List.of(Per.PARTICLE, Per.STRIP)) {
                var random = graph.node(RandomNode.class).option(Per.OPTION, per).option(RandomNode.CHANGES, RandomNode.AT_A_RATE).input("rate", 5f);
                graph.connect(random.model(), "value", own(system.update(SetAttributeBlock.Any.class), per, "Float").model(), "value");
            }
        })) {
            var seen = new HashMap<Integer, List<Float>>();
            var together = new HashSet<Float>();
            boolean same = true;
            int steps = 80;
            for (int i = 0; i < steps; i++) {
                sim.run(VfxSim.STEP);
                var by = byStrip(sim.particles());
                same &= by.values().stream().allMatch(strip -> spread(strip, p -> p.get("custom_Strip")) == 0 && spread(strip, p -> p.get("custom_Particle")) > 0);
                by.forEach((strip, all) -> {
                    var values = seen.computeIfAbsent(strip, key -> new ArrayList<>());
                    float now = all.getFirst().get("custom_Strip");
                    if (values.isEmpty() || values.getLast() != now) values.add(now);
                });
                if (by.values().stream().map(all -> all.getFirst().get("custom_Strip")).distinct().count() == 1) together.add((float) i);
            }
            double seconds = steps * VfxSim.STEP;
            for (var values : seen.values()) near(ctx, "changes five times a second", seconds * 5, values.size() - 1, 1.01);
            ctx.check("a strip has one, a particle its own", same);
            ctx.check("strips do not agree", together.isEmpty(), 0, together.size());
        }
    }

    /** A spawner has no particle; what it draws belongs to the emitter. */
    private static void drawnBySpawner(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            var system = graph.system().capacity(4000);
            var random = graph.node(RandomNode.class).option(RandomNode.CHANGES, RandomNode.AT_A_RATE).input("rate", 2f).input("max", 2000f);
            graph.connect(random.model(), "value", system.spawn(SpawnRateBlock.class).model(), "rate");
            system.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
            system.output(QuadOutputContext.class);
        })) {
            var born = new ArrayList<Integer>();
            int before = 0;
            for (int i = 0; i < 40; i++) {
                int now = sim.run(VfxSim.STEP).particles().size();
                born.add(now - before);
                before = now;
            }
            int changes = 0;
            for (int i = 1; i < born.size(); i++) if (Math.abs(born.get(i) - born.get(i - 1)) > 1) changes++;
            ctx.check("a rate that jumps twice a second", changes >= 2 && changes <= 5, "2 to 5", changes);
        }
    }

    private static void numbered(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            for (int i = 0; i < 2; i++) {
                var system = graph.system().capacity(8);
                system.spawn(SpawnBurstBlock.class).input("count", 8f);
                system.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
                for (var name : List.of("shared", "other", "alone")) {
                    var random = graph.node(RandomNode.class).option(Per.OPTION, Per.NUMBER).input("number", 3).input("seed", name.equals("shared") ? 7 : name.equals("other") ? 8 : 0);
                    graph.connect(random.model(), "value", own(system.update(SetAttributeBlock.Any.class), name, "Float").model(), "value");
                }
                system.output(QuadOutputContext.class);
            }
        })) {
            sim.run(0.1);
            var first = sim.particles(0);
            var second = sim.particles(1);
            for (var name : List.of("custom_shared", "custom_other", "custom_alone")) near(ctx, name + " is one for all", 0, spread(first, p -> p.get(name)), 0);
            var a = first.getFirst();
            var b = second.getFirst();
            near(ctx, "emitters agree by a seed", a.get("custom_shared"), b.get("custom_shared"), 0);
            ctx.check("another seed gives another", a.get("custom_shared") != a.get("custom_other"));
            ctx.check("without one they do not", a.get("custom_alone") != b.get("custom_alone"));
        }
    }

    private static void reloaded(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            var system = graph.system();
            system.spawn(SpawnBurstBlock.class).input("count", 40f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            any(system.start(SetAttributeBlock.Any.class), "stripPosition").option(SetAttributeBlock.RANDOM, SetAttributeBlock.UNIFORM).input("a", 0f).input("b", 1f);
            keep(graph, graph.node(OnStripNode.class), "index", system);
            system.output(QuadOutputContext.class);
        })) {
            for (var when : new String[]{"before", "after"}) {
                sim.run(0.2);
                var along = new ArrayList<>(sim.particles());
                along.sort(Comparator.comparingDouble(p -> p.get("stripPosition")));
                double off = 0;
                for (int i = 0; i < along.size(); i++) off = Math.max(off, Math.abs(along.get(i).get("custom_index") - i));
                ctx.check("all are there, " + when, along.size() == 40, 40, along.size());
                near(ctx, "in order " + when, 0, off, 0);
                GpuSort.reload();
                sim.again();
            }
        }
    }

    private static void along(TestContext ctx) {
        try (var sim = strips(3, system -> {
            var graph = system.graph();
            system.spawn(SpawnBurstBlock.class).input("count", 3f);
            var at = graph.node(OnStripNode.class);
            graph.connect(at.model(), "along", system.start(SetAttributeBlock.Size.class).model(), "value");
            graph.connect(at.model(), "count", own(system.start(SetAttributeBlock.Any.class), "count", "Int").model(), "value");
            any(system.start(SetAttributeBlock.Any.class), "mass").input("value", 1f);
            any(system.update(AttributeOverLifeBlock.class), "mass").option(Composition.OPTION, Composition.OVERWRITE)
                    .option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.ALONG_STRIP).input("from", 2f).input("to", 4f);
        })) {
            sim.run(0.2);
            double off = 0;
            for (var p : sim.particles()) {
                double share = p.get("custom_index") / (POINTS - 1);
                off = Math.max(off, Math.abs(p.get("size") - share));
                if (share == 0) near(ctx, "over the strip: at its beginning", 2, p.get("mass"), 1e-3);
                if (share == 1) near(ctx, "over the strip: at its end", 4, p.get("mass"), 1e-3);
            }
            near(ctx, "how far along, at birth", 0, off, 1e-6);
        }
        // the others only know once they are there
        var graph = new VFXGraph(false);
        var loose = graph.system();
        loose.spawn(SpawnBurstBlock.class);
        graph.connect(graph.node(OnStripNode.class).model(), "along", loose.start(SetAttributeBlock.Size.class).model(), "value");
        loose.output(QuadOutputContext.class);
        ctx.check("an error where it is not known", VFXCompiler.compile(graph).errors().size() == 1, 1, VFXCompiler.compile(graph).errors().size());
        try (var sim = VfxSim.keeping(other -> {
            var system = other.system().capacity(9);
            system.spawn(SpawnBurstBlock.class).input("count", 9f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
            other.connect(other.node(OnStripNode.class).model(), "along", system.update(SetAttributeBlock.Size.class).model(), "value");
            system.output(QuadOutputContext.class);
        })) {
            sim.run(0.2);
            near(ctx, "among those alive", 0, VfxSim.max(sim.particles(), p -> Math.abs(p.get("size") - p.get("particleId") / 8)), 1e-6);
        }
    }

    private static void envelopes(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            var system = graph.system().capacity(1);
            system.spawn(SpawnBurstBlock.class).input("count", 1f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 2f);
            for (var by : List.of(EnvelopeNode.LIFE, EnvelopeNode.AGE, EnvelopeNode.EFFECT_TIME)) {
                var envelope = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, by).option(EnvelopeNode.EASED, false);
                graph.connect(envelope.model(), "value", own(system.update(SetAttributeBlock.Any.class), by.replace(" ", ""), "Float").model(), "value");
                graph.connect(envelope.model(), "over", own(system.update(SetAttributeBlock.Any.class), by.replace(" ", "") + "Over", "Bool").model(), "value");
            }
            var sudden = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.AGE).option(EnvelopeNode.UNTIL, EnvelopeNode.FOREVER).input("begins", 0.5f).input("rise", 0f);
            graph.connect(sudden.model(), "value", own(system.update(SetAttributeBlock.Any.class), "sudden", "Float").model(), "value");
            system.output(QuadOutputContext.class);
        })) {
            double life = 0, age = 0, time = 0, sudden = 0;
            boolean over = true;
            for (int i = 0; i < 38; i++) {
                sim.run(VfxSim.STEP);
                var p = sim.particles().getFirst();
                // what blocks see is the age the step began with
                double before = p.get("age") - VfxSim.STEP;
                life = Math.max(life, Math.abs(p.get("custom_Life") - shape(before / 2)));
                age = Math.max(age, Math.abs(p.get("custom_Age") - shape(before)));
                time = Math.max(time, Math.abs(p.get("custom_EffectTime") - shape((i + 1) * VfxSim.STEP)));
                over &= before > 1 + 1e-4 == p.get("custom_AgeOver") > 0 || Math.abs(before - 1) < 1e-3;
                if (Math.abs(before - 0.5) > 1e-3) sudden = Math.max(sudden, Math.abs(p.get("custom_sudden") - (before > 0.5 ? 1 : 0)));
            }
            near(ctx, "by the share of its life", 0, life, 1e-3);
            near(ctx, "by its age", 0, age, 1e-3);
            near(ctx, "by the effect's time", 0, time, 1e-3);
            near(ctx, "without a rise it is there at once", 0, sudden, 0);
            ctx.check("over once it is back to nothing", over);
        }
    }

    private static double shape(double t) {
        return Math.clamp(Math.min(t / 0.2, (1 - t) / 0.3), 0, 1);
    }

    private static void stopped(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            var system = graph.system().capacity(1);
            system.spawn(SpawnBurstBlock.class).input("count", 1f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
            var envelope = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.EFFECT_TIME).option(EnvelopeNode.UNTIL, EnvelopeNode.STOPPED)
                    .option(EnvelopeNode.EASED, false).input("fall", 0.5f);
            graph.connect(envelope.model(), "value", system.update(SetAttributeBlock.Size.class).model(), "value");
            graph.connect(graph.node(EffectTimeNode.class).model(), "stopped", any(system.update(SetAttributeBlock.Any.class), "mass").model(), "value");
            system.output(QuadOutputContext.class);
        })) {
            sim.run(3);
            near(ctx, "there while it plays", 1, sim.particles().getFirst().get("size"), 0);
            near(ctx, "not stopped yet", 0, sim.particles().getFirst().get("mass"), 0);
            sim.run(0.2, false);
            near(ctx, "for so long", 0.2, sim.particles().getFirst().get("mass"), 1e-3);
            near(ctx, "on its way out", 0.6, sim.particles().getFirst().get("size"), 1e-2);
            sim.run(0.5, false);
            near(ctx, "gone", 0, sim.particles().getFirst().get("size"), 0);
            sim.run(0.1);
            near(ctx, "and back when it goes on", 1, sim.particles().getFirst().get("size"), 0);
            near(ctx, "from the beginning once more", 0, sim.again().run(0.2).particles().getFirst().get("mass"), 0);
        }
    }

    private static void approaches(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            var system = graph.system().capacity(1);
            system.spawn(SpawnBurstBlock.class).input("count", 1f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
            system.start(SetAttributeBlock.Size.class).input("value", 1f);
            system.start(SetAttributeBlock.Position.class).input("value", new Vector3f(3, 0, 4));
            any(system.start(SetAttributeBlock.Any.class), "orientation").input("value", new Vector4f(0, 0, 0, 1));
            any(system.update(ApproachBlock.class), "size").input("to", 0f).input("speed", 2f);
            any(system.update(ApproachBlock.class), "mass").option(ApproachBlock.HOW, ApproachBlock.STEADILY).input("to", 3f).input("speed", 1f);
            any(system.update(ApproachBlock.class), "position").option(ApproachBlock.HOW, ApproachBlock.STEADILY).option(ApproachBlock.OWN_WAY_DOWN, true)
                    .input("to", new Vector3f()).input("speed", 100f).input("speedDown", 2f);
            any(system.update(ApproachBlock.class), "orientation").option(ApproachBlock.HOW, ApproachBlock.STEADILY).input("to", new Vector4f(0, (float) Math.sin(Math.PI / 4), 0, (float) Math.cos(Math.PI / 4)))
                    .input("speed", 45f);
            system.output(QuadOutputContext.class);
        })) {
            sim.run(1);
            var p = sim.particles().getFirst();
            double age = p.get("age");
            near(ctx, "smoothly", Math.exp(-2 * age), p.get("size"), 2e-3);
            near(ctx, "steadily", 1 + age, p.get("mass"), 2e-3);
            near(ctx, "a place, the same way all along", (5 - 2 * age) * 0.6, p.get("position", 0), 5e-3);
            near(ctx, "in all its numbers", (5 - 2 * age) * 0.8, p.get("position", 2), 5e-3);
            near(ctx, "a turn", 45 * age, Math.toDegrees(2 * Math.asin(p.get("orientation", 1))), 0.5);
            p = sim.run(4).particles().getFirst();
            near(ctx, "no farther than there", 3, p.get("mass"), 1e-5);
            near(ctx, "nor a place", 0, VfxSim.length(p, "position"), 1e-5);
            near(ctx, "nor a turn", 90, Math.toDegrees(2 * Math.asin(p.get("orientation", 1))), 1e-2);
        }
    }

    private static void overTime(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            var system = graph.system().capacity(1);
            system.spawn(SpawnBurstBlock.class).input("count", 1f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
            for (boolean loops : new boolean[]{true, false}) {
                any(system.update(AttributeOverLifeBlock.class), loops ? "size" : "mass").option(Composition.OPTION, Composition.OVERWRITE)
                        .option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.EFFECT_TIME).option(AttributeOverLifeBlock.REPEAT, loops).input("duration", 0.8f).input("from", 0f).input("to", 1f);
            }
            system.output(QuadOutputContext.class);
        })) {
            var p = sim.run(1).particles().getFirst();
            near(ctx, "stays at the end", 1, p.get("mass"), 1e-3);
            // the curve it comes with is a little eased
            near(ctx, "or begins again", 0.25, p.get("size"), 0.03);
        }
    }
}
