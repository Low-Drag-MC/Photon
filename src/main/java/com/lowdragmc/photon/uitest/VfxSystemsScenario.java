package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import java.util.ArrayList;
import com.lowdragmc.photon.client.vfx.compiler.KernelInterface;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import com.lowdragmc.photon.client.vfx.graph.operator.SpawnStateNode;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import static com.lowdragmc.photon.uitest.VfxSim.max;
import java.util.Comparator;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** What goes on around a system: what its spawner is at, how long its steps are, and what others know of it. */
@LDLRegisterClient(name = "vfx_systems", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxSystemsScenario implements UIScenario {
    private static final float STEP = 0.05f;

    @Override
    public void define(ScenarioBuilder s) {
        s.step("along a curve", VfxSystemsScenario::curves)
                .step("which loop it is", VfxSystemsScenario::loops)
                .step("steps of one length", VfxSystemsScenario::fixedSteps)
                .step("another system's particles", ctx -> {
                    for (var own : VFXSpace.values()) {
                        for (var other : VFXSpace.values()) read(ctx, own, other, false);
                    }
                })
                .step("two that read each other", ctx -> {
                    for (var own : VFXSpace.values()) read(ctx, own, VFXSpace.WORLD, true);
                })
                .step("following one of them", VfxSystemsScenario::follow)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static void near(TestContext ctx, String what, double expected, double actual, double tolerance) {
        ctx.check(what, Math.abs(expected - actual) <= tolerance, expected, actual);
    }

    private static Vector3f vector(Particle p, String attribute) {
        return new Vector3f(p.get(attribute, 0), p.get(attribute, 1), p.get(attribute, 2));
    }

    // ---- curves ------------------------------------------------------------------------------

    /** The particles at each of these times. */
    private static List<List<Particle>> along(String by, double... seconds) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(1024).burst(500).start(SetAttributeBlock.Lifetime.class, 2f)
                    .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(0), new Vector3f(8, 0, 0));
            var block = system.each(AttributeOverLifeBlock.class);
            VFXGraph.setOption(block, AttributeOption.ATTRIBUTE, "customData0");
            VFXGraph.setOption(block, Composition.OPTION, Composition.OVERWRITE);
            VFXGraph.setOption(block, AttributeOverLifeBlock.BY, by);
            VFXGraph.setInput(block, "from", new org.joml.Vector4f(3));
            VFXGraph.setInput(block, "to", new org.joml.Vector4f(5));
            if (by.equals(AttributeOverLifeBlock.SPEED)) VFXGraph.setInput(block, AttributeOverLifeBlock.SPEEDS, new Vector2f(2, 6));
        })) {
            var seen = new ArrayList<List<Particle>>();
            double before = 0;
            for (double moment : seconds) {
                seen.add(sim.step(STEP).run(moment - before).particles());
                before = moment;
            }
            return seen;
        }
    }

    private static void curves(TestContext ctx) {
        // a new curve goes nearly straight; a particle grows older after its blocks
        near(ctx, "with age", 0, max(along(AttributeOverLifeBlock.AGE, 1).getFirst(), p -> Math.abs(p.get("customData0") - 3 - (p.get("age") - STEP))), 0.05);
        near(ctx, "with speed", 0, max(along(AttributeOverLifeBlock.SPEED, 0.2).getFirst(), p -> Math.abs(p.get("customData0") - 3
                - 2 * Math.clamp((VfxSim.length(p, "velocity") - 2) / 4, 0, 1))), 0.05);
        var twice = along(AttributeOverLifeBlock.RANDOM, 0.2, 0.6);
        var random = twice.getFirst();
        near(ctx, "at random: from here", 3, VfxSim.min(random, p -> p.get("customData0")), 0.05);
        near(ctx, "to there", 5, max(random, p -> p.get("customData0")), 0.05);
        near(ctx, "evenly", 4, VfxSim.mean(random, p -> p.get("customData0")), 0.1);
        var later = twice.getLast();
        double moved = 0;
        for (var p : random) {
            var same = later.stream().filter(q -> q.get("particleId") == p.get("particleId")).findFirst();
            moved = Math.max(moved, same.isEmpty() ? 99 : Math.abs(same.get().get("customData0") - p.get("customData0")));
        }
        near(ctx, "each in one place for good", 0, moved, 1e-5);
    }

    // ---- the spawner -------------------------------------------------------------------------

    private static void loops(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            // 100 a second in the first loop, 200 in the second, none in between
            var system = new VfxGraphs(graph).capacity(4096).start(SetAttributeBlock.Lifetime.class, 100f);
            VFXGraph.setInput(system.spawn, SpawnContext.DURATION, 1f);
            VFXGraph.setInput(system.spawn, SpawnContext.LOOPS, 2);
            VFXGraph.setInput(system.spawn, SpawnContext.DELAY_AFTER, 0.5f);
            var state = graph.addNode(SpawnStateNode.class, -300, -400);
            var rate = graph.addNode(ExpressionNode.class, -150, -400);
            VFXGraph.setOption(rate, "spec", "{\"inputs\":[{\"name\":\"loop\",\"type\":\"INT\"}],\"outputs\":[{\"name\":\"rate\",\"type\":\"FLOAT\"}],"
                    + "\"body\":\"rate = 100.0 * float(loop + 1);\"}");
            graph.connect(state, "loop", rate, "loop");
            graph.connect(rate, "rate", graph.addBlock(system.spawn, SpawnRateBlock.class), "rate");
        }).step(STEP)) {
            near(ctx, "the first loop", 100, sim.run(1.25).particles().size(), 1);
            near(ctx, "the second", 300, sim.run(3).particles().size(), 2);
        }
    }

    // ---- steps -------------------------------------------------------------------------------

    /** From the start, looking at these moments. */
    private static List<Particle> fixed(VfxSim sim, double rate, double... moments) {
        sim.instance.reset(12345);
        sim.instance.setStepRate(rate);
        sim.instance.advance(0, new VFXPose(new Matrix4f(), new Vector3d()), true);
        for (double moment : moments) {
            sim.instance.advance(moment, new VFXPose(new Matrix4f().translate((float) moment, 0, 0), new Vector3d()), true);
        }
        VFXScheduler.flush();
        var particles = sim.particles();
        particles.sort(Comparator.comparing(p -> p.get("particleId")));
        return particles;
    }

    private static void fixedSteps(TestContext ctx) {
        try (var sim = new VfxSim(graph -> new VfxGraphs(graph).capacity(1024).rate(200).start(SetAttributeBlock.Lifetime.class, 100f)
                .space(VFXSpace.WORLD.id()).startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-1), new Vector3f(1)))) {
            fixedSteps(ctx, sim);
        }
    }

    private static void fixedSteps(TestContext ctx, VfxSim sim) {
        var even = new double[50];
        for (int i = 0; i < even.length; i++) even[i] = (i + 1) / 50.0;
        var a = fixed(sim, 60, even);
        near(ctx, "as many as there are in a second", 60, sim.state(0, KernelInterface.STEPS), 0);
        var b = fixed(sim, 60, 0.013, 0.014, 0.2, 0.2001, 0.31, 0.7, 0.99, 1.0);
        near(ctx, "whenever somebody looks", 60, sim.state(0, KernelInterface.STEPS), 0);
        ctx.check("it comes out as many", a.size() == b.size(), a.size(), b.size());
        double apart = 0;
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) apart = Math.max(apart, vector(a.get(i), "position").distance(vector(b.get(i), "position")));
        near(ctx, "in the same places", 0, apart, 1e-5);
        fixed(sim, 8, 0.3, 0.6);
        near(ctx, "slow ones too", 4, sim.state(0, KernelInterface.STEPS), 0);
        near(ctx, "with the rest left for later", 0.5, sim.instance.clock(), 1e-9);
        fixed(sim, 200, 0.005, 60);
        near(ctx, "not all of a long pause", 201, sim.state(0, KernelInterface.STEPS), 0);
        near(ctx, "which is let go", 60, sim.instance.clock(), 1e-6);
        fixed(sim, 0, 0.01, 0.02, 0.03);
        near(ctx, "else as many as frames", 3, sim.state(0, KernelInterface.STEPS), 0);
    }

    // ---- other systems -----------------------------------------------------------------------

    private static NodeModel other(VFXGraph graph, String system, String attribute, VFXSpace space) {
        var node = graph.addNode(OtherParticleNode.class, -300, 0);
        VFXGraph.setOption(node, OtherParticleNode.SYSTEM, system);
        VFXGraph.setOption(node, AttributeOption.ATTRIBUTE, attribute);
        if (!attribute.equals("particleId")) VFXGraph.setOption(node, OtherParticleNode.SPACE, space.id());
        return node;
    }

    private static void store(VfxGraphs system, NodeModel from, String port, String attribute) {
        var block = system.each(SetAttributeBlock.Any.class);
        VFXGraph.setOption(block, AttributeOption.ATTRIBUTE, attribute);
        system.graph.connect(from, port, block, "value");
    }

    /**
     * Every particle writes down what the one with its number has in the other system.
     *
     * @param mutual the other system does so too, so that one of them has to read what has not moved on yet
     */
    private static void read(TestContext ctx, VFXSpace own, VFXSpace other, boolean mutual) {
        var what = own + " reads " + other + (mutual ? ", which reads it" : "") + ": ";
        try (var sim = new VfxSim(graph -> {
            var systems = new VfxGraphs[2];
            for (int i = 0; i < 2; i++) {
                var system = new VfxGraphs(graph).capacity(64).burst(i == 0 ? 40 : 60).start(SetAttributeBlock.Lifetime.class, 100f)
                        .space((i == 0 ? other : own).id())
                        .startBetween(SetAttributeBlock.Position.class, new Vector3f(-2), new Vector3f(2))
                        .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-1), new Vector3f(1));
                VFXGraph.setOption(system.initialize, InitializeContext.NAME, i == 0 ? "first" : "second");
                systems[i] = system;
            }
            for (int i = mutual ? 0 : 1; i < 2; i++) {
                var id = graph.addNode(GetAttributeNode.class, -500, 0);
                VFXGraph.setOption(id, AttributeOption.ATTRIBUTE, "particleId");
                var name = i == 0 ? "second" : "first";
                var position = other(graph, name, "position", VFXSpace.WORLD);
                var velocity = other(graph, name, "velocity", VFXSpace.WORLD);
                graph.connect(id, "value", position, "index");
                graph.connect(id, "value", velocity, "index");
                store(systems[i], position, "value", "customData0");
                store(systems[i], velocity, "value", "customData1");
                store(systems[i], position, "count", "customData2");
            }
        }).step(STEP)) {
            var turn = new Matrix4f().rotateY(0.7f).scale(1.5f);
            sim.at(new Matrix4f().translate(3, 0, 0).mul(turn), new Vector3d(1000, 64, -1000)).run(4 * STEP);
            var first = sim.particles(0);
            var second = sim.particles(1);
            // with another origin that positions count from
            var pose = new Matrix4f().translate(5, 1, 0).mul(turn);
            var origin = new Vector3f(1300, 64, -1500);
            // what has yet to take the step is where it was, but what moves with the object is where that is now
            var firstWorld = world(first, other, pose, other == VFXSpace.LOCAL ? origin : new Vector3f(1000, 64, -1000));
            var secondWorld = world(second, own, pose, own == VFXSpace.LOCAL ? origin : new Vector3f(1000, 64, -1000));
            sim.at(pose, new Vector3d(origin)).run(STEP);
            var firstAfter = sim.particles(0);
            var readers = sim.particles(1);
            var after = world(firstAfter, other, pose, origin);
            double fresh = differs(readers, after), stale = differs(readers, firstWorld);
            ctx.log(what + "off by " + fresh + " from this step, " + stale + " from the last");
            double worst = mutual ? Math.min(fresh, stale) : fresh;
            near(ctx, what + "where they are", 0, worst, 2e-3);
            if (mutual) {
                double back = Math.min(differs(firstAfter, world(readers, own, pose, origin)), differs(firstAfter, secondWorld));
                near(ctx, what + "and the other way round", 0, back, 2e-3);
                near(ctx, what + "how many the other one sees", 60, firstAfter.getFirst().get("customData2"), 0);
            }
            near(ctx, what + "how many there are", 40, readers.getFirst().get("customData2"), 0);
            var read = fresh <= stale ? firstAfter : first;
            near(ctx, what + "how fast", 0, max(readers, p -> {
                var v = vector(read.get((int) p.get("particleId") % 40), "velocity");
                if (other == VFXSpace.LOCAL) pose.transformDirection(v);
                return v.distance(vector(p, "customData1"));
            }), 1e-3);
        }
    }

    private static List<Vector3f> world(List<Particle> particles, VFXSpace space, Matrix4f pose, Vector3f origin) {
        return particles.stream().map(p -> {
            var at = vector(p, "position");
            return (space == VFXSpace.LOCAL ? pose.transformPosition(at) : at).add(origin);
        }).toList();
    }

    private static double differs(List<Particle> readers, List<Vector3f> read) {
        return max(readers, p -> vector(p, "customData0").distance(read.get((int) p.get("particleId") % read.size())));
    }

    /** Each picks one at birth and goes where it goes, until it is gone. */
    private static void follow(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var leaders = new VfxGraphs(graph).capacity(64).rate(30).startBetween(SetAttributeBlock.Lifetime.class, 0.5f, 1.5f)
                    .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-1), new Vector3f(1));
            VFXGraph.setOption(leaders.initialize, InitializeContext.NAME, "leaders");
            var followers = new VfxGraphs(graph).capacity(256).rate(60).start(SetAttributeBlock.Lifetime.class, 100f);
            // born: remember one by its handle
            var id = graph.addNode(GetAttributeNode.class, -500, 0);
            VFXGraph.setOption(id, AttributeOption.ATTRIBUTE, "particleId");
            var pick = other(graph, "leaders", "particleId", VFXSpace.LOCAL);
            graph.connect(id, "value", pick, "index");
            var keep = graph.addBlock(followers.initialize, SetAttributeBlock.Any.class);
            VFXGraph.setOption(keep, AttributeOption.ATTRIBUTE, "customData0");
            graph.connect(pick, "handle", keep, "value");
            var keepId = graph.addBlock(followers.initialize, SetAttributeBlock.Any.class);
            VFXGraph.setOption(keepId, AttributeOption.ATTRIBUTE, "customData1");
            graph.connect(pick, "value", keepId, "value");
            // later: look for it
            var handle = graph.addNode(GetAttributeNode.class, -500, 100);
            VFXGraph.setOption(handle, AttributeOption.ATTRIBUTE, "customData0");
            for (var attribute : List.of("position", "particleId")) {
                var found = other(graph, "leaders", attribute, VFXSpace.LOCAL);
                VFXGraph.setOption(found, OtherParticleNode.BY, OtherParticleNode.HANDLE);
                graph.connect(handle, "value", found, "handle");
                store(followers, found, "value", attribute.equals("position") ? "position" : "customData2");
                if (attribute.equals("position")) store(followers, found, "exists", "customData3");
            }
        }).step(STEP)) {
            sim.run(3);
            var leaders = sim.particles(0);
            var followers = sim.particles(1);
            ctx.log(leaders.size() + " leaders, " + followers.size() + " followers");
            int with = 0, wrong = 0, left = 0, leftWrong = 0;
            double apart = 0;
            for (var p : followers) {
                int leader = (int) p.get("customData1");
                var led = leaders.stream().filter(q -> (int) q.get("particleId") == leader).findFirst();
                if (led.isPresent()) {
                    with++;
                    if (p.get("customData3") != 1 || p.get("customData2") != leader) wrong++;
                    apart = Math.max(apart, vector(led.get(), "position").distance(vector(p, "position")));
                } else {
                    left++;
                    if (p.get("customData3") != 0) leftWrong++;
                }
            }
            ctx.check("some have theirs", with > 8, "> 8", with);
            ctx.check("all of them know it", wrong == 0, 0, wrong);
            near(ctx, "and are where it is", 0, apart, 1e-4);
            ctx.check("some have lost it", left > 50, "> 50", left);
            ctx.check("and know that", leftWrong == 0, 0, leftWrong);
        }
    }
}
