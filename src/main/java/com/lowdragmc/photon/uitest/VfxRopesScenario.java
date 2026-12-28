package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.RopeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import com.lowdragmc.photon.client.vfx.graph.operator.StripParticleNode;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.function.Consumer;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** What the particles of one system know of each other by name and by ribbon, and the ropes that makes possible. */
@LDLRegisterClient(name = "vfx_ropes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxRopesScenario implements UIScenario {
    private static final int POINTS = 20;
    private static final float LENGTH = 0.1f;

    @Override
    public void define(ScenarioBuilder s) {
        s.step("others of the same system", ctx -> own(ctx, VFXSpace.LOCAL.id()))
                .step("the same in the world, behind a moving object", ctx -> own(ctx, VFXSpace.WORLD.id()))
                .step("who is next on the ribbon", VfxRopesScenario::strips)
                .step("one of them is gone", VfxRopesScenario::cut)
                .step("a hanging rope", VfxRopesScenario::hanging)
                .step("a rope between two places", VfxRopesScenario::bridge)
                .step("a stiff one", VfxRopesScenario::stiff)
                .step("a rope that is let go", VfxRopesScenario::loose)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static VFXSystemBuilder.Node expression(VFXGraph graph, String inputs, String outputs, String body) {
        return graph.node(ExpressionNode.class).option(ExpressionNode.OPTION, VFXSystemBuilder.spec(inputs, outputs, body));
    }

    private static VFXSystemBuilder.Node attribute(VFXGraph graph, String name) {
        return graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, name);
    }

    private static void wire(VFXGraph graph, VFXSystemBuilder.Node from, String output, VFXSystemBuilder.Node to, String input) {
        graph.connect(from.model(), output, to.model(), input);
    }

    private static VFXSystemBuilder.Node set(VFXSystemBuilder.Node block, String attribute) {
        return block.option(AttributeOption.ATTRIBUTE, attribute);
    }

    private static Vector3f vector(Particle p, String attribute) {
        return new Vector3f(p.get(attribute, 0), p.get(attribute, 1), p.get(attribute, 2));
    }

    private static void near(TestContext ctx, String what, double expected, double got, double off) {
        ctx.check(what, Math.abs(expected - got) <= off, expected, got);
    }

    /** Each looks at the one its id counts to, which moves; so do those that are still being born. */
    private static void own(TestContext ctx, String space) {
        try (var sim = new VfxSim(graph -> {
            var system = graph.system().named("all").capacity(256);
            if (space.equals(VFXSpace.WORLD.id())) system.world();
            system.spawn(SpawnBurstBlock.class).input("count", 1f);
            system.spawn(SpawnRateBlock.class).input("rate", 40f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(1, 2, 0));
            for (boolean birth : new boolean[]{true, false}) {
                var other = graph.node(OtherParticleNode.class).option(OtherParticleNode.SYSTEM, "all").option(StripParticleNode.SPACE, space);
                var target = set(birth ? system.start(SetAttributeBlock.Any.class) : system.update(SetAttributeBlock.Any.class), birth ? "customData0" : "customData1");
                var packed = expression(graph, "at:VEC3 count:INT", "all:VEC4", "all = vec4(at, float(count));");
                wire(graph, attribute(graph, "particleId"), "value", other, "index");
                wire(graph, other, "value", packed, "at");
                wire(graph, other, "count", packed, "count");
                wire(graph, packed, "all", target, "value");
            }
            system.output(QuadOutputContext.class);
        })) {
            sim.at(new Matrix4f().translate(3, 0, 0), new Vector3d(1000, 64, -1000)).run(0.5);
            sim.at(new Matrix4f().translate(5, 0, 0), new Vector3d(1300, 64, -1500)).run(VfxSim.STEP);
            var particles = sim.particles();
            boolean world = space.equals(VFXSpace.WORLD.id());
            // in full coordinates where they are asked for
            var origin = world ? new Vector3f(1300, 64, -1500) : new Vector3f();
            // where all of them were as the step began, along the way they have in common
            var was = new ArrayList<Double>();
            var before = new ArrayList<Double>();
            var seen = new ArrayList<Double>();
            var seenAtBirth = new ArrayList<Double>();
            for (var p : particles) {
                boolean born = p.get("age") < VfxSim.STEP * 0.999;
                double at = vector(p, "position").sub(vector(p, "velocity").mul(Math.min(p.get("age"), (float) VfxSim.STEP))).add(origin).y;
                was.add(at);
                if (!born) before.add(at);
                seen.add((double) p.get("customData1", 1));
                if (born) seenAtBirth.add((double) p.get("customData0", 1));
            }
            was.sort(null);
            seen.sort(null);
            double off = 0, offAtBirth = 0;
            for (int i = 0; i < was.size(); i++) off = Math.max(off, Math.abs(was.get(i) - seen.get(i)));
            for (double at : seenAtBirth) offAtBirth = Math.max(offAtBirth, before.stream().mapToDouble(old -> Math.abs(old - at)).min().orElse(1));
            ctx.check(space + ": some are new", !seenAtBirth.isEmpty() && before.size() > 10, "1 or more", seenAtBirth.size() + " of " + was.size());
            near(ctx, space + ": all are seen, each by one", 0, off, 1e-3);
            near(ctx, space + ": the new ones see those before them", 0, offAtBirth, 1e-3);
            var latest = particles.stream().max(Comparator.comparingDouble(p -> p.get("particleId"))).orElseThrow();
            near(ctx, space + ": they are counted", was.size(), latest.get("customData1", 3), 0);
            near(ctx, space + ": at birth without the new ones", before.size(), latest.get("customData0", 3), 0);
        }
    }

    /** @param links whether each keeps what it is told of those next to it */
    private static VfxSim ribbons(int count, int ribbons, boolean links, Consumer<VFXSystemBuilder> more) {
        return new VfxSim(graph -> {
            var system = graph.system().capacity(count);
            system.spawn(SpawnBurstBlock.class).input("count", (float) count);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            var where = expression(graph, "id:INT", "strip:INT place:FLOAT", "strip = id % %d; place = -float(id);".replace("%d", "" + ribbons));
            wire(graph, attribute(graph, "particleId"), "value", where, "id");
            wire(graph, where, "strip", set(system.start(SetAttributeBlock.Any.class), "stripIndex"), "value");
            wire(graph, where, "place", set(system.start(SetAttributeBlock.Any.class), "stripPosition"), "value");
            more.accept(system);
            if (links) {
                var packed = expression(graph, "previous:INT next:INT first:INT last:INT place:INT count:INT along:FLOAT there:BOOL", "ids:VEC4 where:VEC4",
                        "ids = vec4(previous, next, first, last); where = vec4(place, count, along, there ? 1.0 : 0.0);");
                for (var which : List.of(StripParticleNode.PREVIOUS, StripParticleNode.NEXT, StripParticleNode.FIRST, StripParticleNode.LAST)) {
                    var node = set(graph.node(StripParticleNode.class).option(StripParticleNode.WHICH, which), "particleId");
                    wire(graph, node, "value", packed, which.toLowerCase());
                    if (!which.equals(StripParticleNode.PREVIOUS)) continue;
                    wire(graph, node, "place", packed, "place");
                    wire(graph, node, "count", packed, "count");
                    wire(graph, node, "along", packed, "along");
                    wire(graph, node, "exists", packed, "there");
                }
                wire(graph, packed, "ids", set(system.update(SetAttributeBlock.Any.class), "customData0"), "value");
                wire(graph, packed, "where", set(system.update(SetAttributeBlock.Any.class), "customData1"), "value");
            }
            system.output(QuadOutputContext.class);
        });
    }

    private static String wrong(List<Particle> particles, int ribbons) {
        var strips = new HashMap<Integer, List<Particle>>();
        for (var p : particles) strips.computeIfAbsent((int) p.get("particleId") % ribbons, key -> new ArrayList<>()).add(p);
        for (var strip : strips.values()) {
            strip.sort(Comparator.comparingDouble(p -> -p.get("particleId")));
            for (int i = 0; i < strip.size(); i++) {
                float[] ids = strip.get(i).values().get("customData0"), where = strip.get(i).values().get("customData1");
                float self = strip.get(i).get("particleId");
                float[] expected = {i == 0 ? self : strip.get(i - 1).get("particleId"), i == strip.size() - 1 ? self : strip.get(i + 1).get("particleId"),
                        strip.getFirst().get("particleId"), strip.getLast().get("particleId"), i, strip.size(), i / (float) Math.max(strip.size() - 1, 1), i == 0 ? 0 : 1};
                for (int k = 0; k < 8; k++) {
                    float got = k < 4 ? ids[k] : where[k - 4];
                    if (Math.abs(got - expected[k]) > 1e-4) return "particle " + self + ", value " + k + ": " + got + " instead of " + expected[k];
                }
            }
        }
        return "none";
    }

    private static void strips(TestContext ctx) {
        for (int[] size : new int[][]{{7, 3}, {64, 64}, {3000, 37}, {2048, 1}}) {
            try (var sim = ribbons(size[0], size[1], true, system -> { })) {
                var particles = sim.run(0.1).particles();
                ctx.check(size[0] + " on " + size[1] + ": all are there", particles.size() == size[0], size[0], particles.size());
                var wrong = wrong(particles, size[1]);
                ctx.check(size[0] + " on " + size[1] + ": everyone knows its place", wrong.equals("none"), "none", wrong);
            }
        }
    }

    private static void cut(TestContext ctx) {
        try (var sim = ribbons(60, 3, true, system -> {
            var graph = system.graph();
            var dies = expression(graph, "id:INT age:FLOAT", "dies:BOOL", "dies = id % 7 == 3 && age > 0.12;");
            wire(graph, attribute(graph, "particleId"), "value", dies, "id");
            wire(graph, attribute(graph, "age"), "value", dies, "age");
            wire(graph, dies, "dies", system.update(KillBlock.class), "condition");
        })) {
            sim.run(0.15);
            var wrong = wrong(sim.run(0.1).particles(), 3);
            ctx.check("those left join up", sim.particles().size() == 51 && wrong.equals("none"), "51, none", sim.particles().size() + ", " + wrong);
            wrong = wrong(sim.again().run(0.1).particles(), 3);
            ctx.check("from the beginning again", wrong.equals("none"), "none", wrong);
        }
    }

    /** Ropes laid out along x, one block apart in z. */
    private static VfxSim ropes(int ropes, Consumer<VFXSystemBuilder.Node> with) {
        return new VfxSim(graph -> {
            var system = graph.system().capacity(ropes * POINTS);
            system.spawn(SpawnBurstBlock.class).input("count", (float) ropes * POINTS);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            var where = expression(graph, "id:INT", "strip:INT at:VEC3", "strip = id / %1$d; at = vec3(float(id %% %1$d) * %2$s, 0.0, float(strip));".formatted(POINTS, LENGTH));
            wire(graph, attribute(graph, "particleId"), "value", where, "id");
            wire(graph, where, "strip", set(system.start(SetAttributeBlock.Any.class), "stripIndex"), "value");
            wire(graph, where, "at", system.start(SetAttributeBlock.Position.class), "value");
            system.update(GravityBlock.class).input("force", new Vector3f(0, -10, 0));
            system.update(DragBlock.class).input("drag", 1.5f);
            with.accept(system.stage(8).block(RopeBlock.class).input("length", LENGTH));
            system.output(QuadOutputContext.class);
        });
    }

    private static List<Particle> rope(VfxSim sim, int index) {
        return sim.particles().stream().filter(p -> (int) p.get("stripIndex") == index).sorted(Comparator.comparingDouble(p -> p.get("particleId"))).toList();
    }

    /** The largest share a piece of it is off its length by. */
    private static double stretched(List<Particle> rope) {
        double most = 0;
        for (int i = 1; i < rope.size(); i++) {
            most = Math.max(most, Math.abs(vector(rope.get(i), "position").distance(vector(rope.get(i - 1), "position")) / LENGTH - 1));
        }
        return most;
    }

    private static void hanging(TestContext ctx) {
        try (var sim = ropes(3, rope -> { })) {
            double most = 0;
            sim.step(1 / 60.0);
            for (int i = 0; i < 20; i++) most = Math.max(most, stretched(rope(sim.run(0.1), 1)));
            near(ctx, "it keeps its length as it swings", 0, most, 0.1);
            sim.step(VfxSim.STEP).run(8);
            for (int i = 0; i < 3; i++) {
                var rope = rope(sim, i);
                near(ctx, "rope " + i + " is held", 0, vector(rope.getFirst(), "position").distance(0, 0, i), 1e-4);
                near(ctx, "rope " + i + " hangs down", 0, vector(rope.getLast(), "position").distance(0, -LENGTH * (POINTS - 1), i), 0.05);
                near(ctx, "rope " + i + " has come to rest", 0, vector(rope.getLast(), "velocity").length(), 0.05);
            }
        }
    }

    private static void bridge(TestContext ctx) {
        try (var sim = ropes(1, rope -> rope.option(RopeBlock.HOLD, RopeBlock.BOTH_ENDS).input("length", LENGTH * 1.25f))) {
            var rope = rope(sim.run(8), 0);
            near(ctx, "one end stays", 0, vector(rope.getFirst(), "position").length(), 1e-4);
            near(ctx, "the other as well", 0, vector(rope.getLast(), "position").distance(LENGTH * (POINTS - 1), 0, 0), 1e-4);
            double lowest = rope.stream().mapToDouble(p -> p.get("position", 1)).min().orElse(0);
            // a catenary 1.25 times as long as it is wide
            near(ctx, "it sags in between", -0.63, lowest, 0.03);
            near(ctx, "as much on both sides", rope.get(4).get("position", 1), rope.get(POINTS - 5).get("position", 1), 0.01);
        }
    }

    private static void stiff(TestContext ctx) {
        try (var limp = ropes(1, rope -> rope.option(RopeBlock.HOLD, RopeBlock.FIRST_TWO));
             var stiff = ropes(1, rope -> rope.option(RopeBlock.HOLD, RopeBlock.FIRST_TWO).input("bend", 1f))) {
            var hangs = vector(rope(limp.step(1 / 60.0).run(6), 0).getLast(), "position");
            var stands = vector(rope(stiff.step(1 / 60.0).run(6), 0).getLast(), "position");
            ctx.check("one hangs down behind the second", hangs.x < 0.3 && hangs.y < -1.6, "x < 0.3, y < -1.6", hangs);
            ctx.check("the other reaches out", stands.x > hangs.x + 0.8 && stands.y > -1.2, "farther out than " + hangs, stands);
            near(ctx, "the second one is held, too", 0, vector(rope(stiff, 0).get(1), "position").distance(LENGTH, 0, 0), 1e-4);
        }
    }

    /** Nothing held: it falls like a stone, however it is laid out. */
    private static void loose(TestContext ctx) {
        try (var sim = ropes(1, rope -> rope.option(RopeBlock.HOLD, RopeBlock.NOTHING))) {
            var rope = rope(sim.run(1), 0);
            double low = rope.stream().mapToDouble(p -> p.get("position", 1)).min().orElse(0), high = rope.stream().mapToDouble(p -> p.get("position", 1)).max().orElse(0);
            near(ctx, "all at once", 0, high - low, 1e-3);
            ctx.check("down", low < -2, "below -2", low);
            near(ctx, "in one piece", 0, stretched(rope), 1e-3);
        }
    }
}
