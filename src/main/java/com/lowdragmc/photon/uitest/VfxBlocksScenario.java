package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.*;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxSim.*;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

/** What each block does to particles, compared with what it says it does. */
@LDLRegisterClient(name = "vfx_blocks", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxBlocksScenario implements UIScenario {

    @Override
    public void define(ScenarioBuilder s) {
        s.step("shapes: on the surface", VfxBlocksScenario::surfaces)
                .step("shapes: all of the inside", VfxBlocksScenario::volumes)
                .step("shapes: placed, in a sequence", VfxBlocksScenario::placed)
                .step("speeds", VfxBlocksScenario::speeds)
                .step("forces", VfxBlocksScenario::forces)
                .step("collisions", VfxBlocksScenario::collisions)
                .step("what ends particles", VfxBlocksScenario::kills)
                .step("spawning by distance and in bursts", VfxBlocksScenario::spawning)
                .step("attributes, values and own code", VfxBlocksScenario::values)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static final Consumer<VfxGraphs> LONG_LIFE = system -> system.capacity(4096)
            .start(SetAttributeBlock.Lifetime.class, 100f);

    /** 2000 particles put on a shape at birth, as they are after one step. */
    private static List<Particle> shape(String id, float thickness, Object... inputs) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(2000);
            LONG_LIFE.accept(system);
            var block = graph.addBlock(system.initialize, PositionShapeBlock.class);
            VFXGraph.setOption(block, ShapePorts.OPTION, id);
            VFXGraph.setInput(block, "thickness", thickness);
            for (int i = 0; i < inputs.length; i += 2) {
                VFXGraph.setInput(block, (String) inputs[i], inputs[i + 1]);
            }
        })) {
            return sim.run(0.05).particles();
        }
    }

    private static double radial(Particle p) {
        return Math.hypot(p.get("position", 0), p.get("position", 2));
    }

    private static double error(List<Particle> particles, ToDoubleFunction<Particle> of) {
        return max(particles, p -> Math.abs(of.applyAsDouble(p)));
    }

    private static double box(Particle p, float x, float y, float z) {
        return Math.max(Math.abs(p.get("position", 0)) / x, Math.max(Math.abs(p.get("position", 1)) / y, Math.abs(p.get("position", 2)) / z));
    }

    private static void surfaces(TestContext ctx) {
        near(ctx, "sphere", 0, error(shape("sphere", 0, "radius", 2f), p -> length(p, "position") - 2), 1e-3);
        var box = shape("box", 0, "size", new Vector3f(2, 4, 6));
        near(ctx, "box", 0, error(box, p -> box(p, 1, 2, 3) - 1), 1e-3);
        // the sides across x are 24 of the 44 square blocks of half the box
        near(ctx, "box: evenly by area", 24.0 / 44, mean(box, p -> Math.abs(p.get("position", 0)) > 0.999 ? 1 : 0), 0.05);
        var cone = shape("cone", 0, "radius", 2f, "topRadius", 1f, "height", 3f);
        near(ctx, "cone", 0, error(cone, p -> radial(p) - (2 - p.get("position", 1) / 3)), 1e-3);
        near(ctx, "torus", 0, error(shape("torus", 0, "radius", 2f, "tubeRadius", 0.5f),
                p -> Math.hypot(radial(p) - 2, p.get("position", 1)) - 0.5), 1e-3);
        near(ctx, "circle", 0, error(shape("circle", 0, "radius", 2f), p -> Math.abs(radial(p) - 2) + Math.abs(p.get("position", 1))), 1e-3);
        near(ctx, "line", 0, error(shape("line", 0, "from", new Vector3f(1, 0, 0), "to", new Vector3f(1, 4, 0)),
                p -> Math.abs(p.get("position", 0) - 1) + Math.abs(p.get("position", 2))), 1e-3);
        near(ctx, "half a sphere's arc", 0, min(shape("sphere", 0, "arc", 180f), p -> p.get("position", 2)), 1e-2);
    }

    private static void volumes(TestContext ctx) {
        near(ctx, "sphere: mean radius of a ball", 0.75, mean(shape("sphere", 1), p -> length(p, "position")), 0.02);
        var shell = shape("sphere", 0.25f);
        ctx.check("sphere: a shell stays one", min(shell, p -> length(p, "position")) >= 0.749, ">= 0.75", min(shell, p -> length(p, "position")));
        var box = shape("box", 1, "size", new Vector3f(2, 4, 6));
        near(ctx, "box: x", 0.5, mean(box, p -> Math.abs(p.get("position", 0))), 0.03);
        near(ctx, "box: y", 1, mean(box, p -> Math.abs(p.get("position", 1))), 0.06);
        near(ctx, "box: z", 1.5, mean(box, p -> Math.abs(p.get("position", 2))), 0.09);
        near(ctx, "circle: mean radius of a disc", 2.0 / 3, mean(shape("circle", 1), VfxBlocksScenario::radial), 0.02);
        // the centre of a cone that comes to a point is a quarter up
        near(ctx, "cone: centre", 0.25, mean(shape("cone", 1, "radius", 1f, "topRadius", 0f), p -> p.get("position", 1)), 0.02);
        // farther out by r^2 / 4R than the ring: there is more of it there
        near(ctx, "torus: centre", 1 + 0.25 / 4, mean(shape("torus", 1, "radius", 1f, "tubeRadius", 0.5f), VfxBlocksScenario::radial), 0.02);
    }

    private static void placed(TestContext ctx) {
        // turned a quarter about z, up is -x
        var plane = shape("plane", 1, "size", new org.joml.Vector2f(2), "angles", new Vector3f(0, 0, 90), "center", new Vector3f(5, 0, 0));
        near(ctx, "x", 0, error(plane, p -> p.get("position", 0) - 5), 1e-3);
        near(ctx, "y", 1, max(plane, p -> p.get("position", 1)), 0.01);
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(8);
            LONG_LIFE.accept(system);
            var block = graph.addBlock(system.initialize, PositionShapeBlock.class);
            VFXGraph.setOption(block, ShapePorts.OPTION, "circle");
            VFXGraph.setOption(block, Sampling.OPTION, Sampling.SEQUENCE);
            VFXGraph.setInput(block, "count", 8);
        })) {
            near(ctx, "a sequence goes around once", 0, error(sim.run(0.05).particles(), p -> {
                double angle = p.get("particleId") * Math.PI / 4;
                return Math.hypot(p.get("position", 0) - Math.cos(angle), p.get("position", 2) - Math.sin(angle));
            }), 1e-3);
        }
    }

    private static List<Particle> initialized(Consumer<VfxGraphs> with) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(1000);
            LONG_LIFE.accept(system);
            with.accept(system);
        })) {
            return sim.run(0.05).particles();
        }
    }

    private static List<Particle> updated(double seconds, float count, Consumer<VfxGraphs> with) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(count);
            LONG_LIFE.accept(system);
            with.accept(system);
        })) {
            return sim.run(seconds).particles();
        }
    }

    private static void speeds(TestContext ctx) {
        var cone = initialized(system -> {
            var block = system.graph.addBlock(system.initialize, SpeedBlock.class);
            VFXGraph.setOption(block, SpeedBlock.MODE, SpeedBlock.VECTOR);
            VFXGraph.setInput(block, "min", 2f);
            VFXGraph.setInput(block, "max", 4f);
            VFXGraph.setInput(block, "spread", 30f);
        });
        near(ctx, "mean speed", 3, mean(cone, p -> length(p, "velocity")), 0.1);
        near(ctx, "the widest", Math.cos(Math.toRadians(30)), min(cone, p -> p.get("velocity", 1) / length(p, "velocity")), 0.01);
        var away = initialized(system -> {
            var shape = system.graph.addBlock(system.initialize, PositionShapeBlock.class);
            VFXGraph.setInput(shape, "thickness", 0f);
            system.graph.addBlock(system.initialize, SpeedBlock.class);
        });
        near(ctx, "away from the sphere", 1.05, mean(away, p -> length(p, "position")), 1e-3);
        var slowed = updated(1, 10, system -> {
            system.start(SetAttributeBlock.Velocity.class, new Vector3f(8, 0, 0));
            VFXGraph.setInput(system.each(LimitSpeedBlock.class), "limit", 2f);
        });
        near(ctx, "no faster than the limit", 2, max(slowed, p -> length(p, "velocity")), 1e-3);
    }

    private static void forces(TestContext ctx) {
        var dragged = updated(1, 10, system -> {
            system.start(SetAttributeBlock.Velocity.class, new Vector3f(1, 0, 0));
            VFXGraph.setInput(system.each(DragBlock.class), "drag", 2f);
        });
        near(ctx, "drag", Math.exp(-2), mean(dragged, p -> p.get("velocity", 0)), 1e-3);
        var blown = updated(1, 10, system -> {
            var block = system.each(ForceBlock.class);
            VFXGraph.setOption(block, AbstractForceBlock.FLOW, AbstractForceBlock.WIND);
            VFXGraph.setInput(block, "force", new Vector3f(4, 0, 0));
            VFXGraph.setInput(block, "drag", 3f);
        });
        near(ctx, "wind", 4 * (1 - Math.exp(-3)), mean(blown, p -> p.get("velocity", 0)), 1e-3);
        var pushed = updated(1, 10, system -> {
            system.start(SetAttributeBlock.Position.class, new Vector3f(3, 0, 0));
            system.each(AttractBlock.class);
        });
        near(ctx, "attracted", -1, mean(pushed, p -> p.get("velocity", 0)), 1e-2);
        var turned = updated(0.05, 10, system -> {
            system.start(SetAttributeBlock.Position.class, new Vector3f(1, 0, 0));
            VFXGraph.setInput(system.each(VortexBlock.class), "strength", 10f);
        });
        // up crossed with x: around y the way the right hand curls
        near(ctx, "around the axis", -0.5, mean(turned, p -> p.get("velocity", 2)), 1e-3);
        var swirled = updated(1, 1000, system -> {
            system.graph.addBlock(system.initialize, PositionShapeBlock.class);
            VFXGraph.setInput(system.each(TurbulenceBlock.class), "strength", 3f);
        });
        double speed = mean(swirled, p -> length(p, "velocity"));
        ctx.check("turbulence moves them", speed > 0.3 && speed < 5, "0.3 to 5", speed);
        ctx.check("each its own way", Math.abs(mean(swirled, p -> p.get("velocity", 0))) < speed / 2);
        var held = updated(6, 1000, system -> {
            var random = system.graph.addBlock(system.initialize, PositionShapeBlock.class);
            VFXGraph.setInput(random, "radius", 3f);
            var block = system.each(ConformBlock.class);
            VFXGraph.setOption(block, ShapePorts.OPTION, "box");
            VFXGraph.setInput(block, "size", new Vector3f(2));
        });
        near(ctx, "held on a box", 0, mean(held, p -> Math.abs(box(p, 1, 1, 1) - 1)), 0.1);
    }

    /** What falls down and stays there sets off one thing each, and loses its share of its life once. */
    private static void hits(TestContext ctx, float steps) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(100);
            system.startBetween(SetAttributeBlock.Position.class, new Vector3f(-1, 0.5f, -1), new Vector3f(1, 3, 1))
                    .start(SetAttributeBlock.Lifetime.class, 20f);
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
            var floor = system.each(CollideShapeBlock.class);
            VFXGraph.setOption(floor, ShapePorts.OPTION, "plane");
            VFXGraph.setInput(floor, "bounce", 0f);
            VFXGraph.setInput(floor, "lifetimeLoss", 0.25f);
            system.trigger(TriggerBlock.COLLISION, new VfxGraphs(graph).start(SetAttributeBlock.Lifetime.class, 100f));
        })) {
            sim.step(1 / steps).run(4);
            near(ctx, steps + " steps a second: one for each", 100, sim.particles(1).size(), 0);
            near(ctx, steps + " steps a second: a quarter of its life", 9, mean(sim.particles(), p -> p.get("age")), 0.2);
        }
    }

    private static void collisions(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(500);
            LONG_LIFE.accept(system);
            system.startBetween(SetAttributeBlock.Position.class, new Vector3f(-1, 0.5f, -1), new Vector3f(1, 3, 1))
                    .start(SetAttributeBlock.Size.class, 0.2f);
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
            var floor = system.each(CollideShapeBlock.class);
            VFXGraph.setOption(floor, ShapePorts.OPTION, "plane");
            VFXGraph.setInput(floor, "bounce", 0.6f);
        })) {
            double lowest = 1, highest = 0;
            for (int i = 0; i < 60; i++) {
                var particles = sim.run(0.05).particles();
                lowest = Math.min(lowest, min(particles, p -> p.get("position", 1)));
                if (i > 20) highest = Math.max(highest, max(particles, p -> p.get("velocity", 1)));
            }
            ctx.check("nothing sinks into the floor", lowest > 0.0999, "0.1, half its size", lowest);
            ctx.check("they bounce", highest > 1, "> 1", highest);
            var particles = sim.run(8).particles();
            near(ctx, "and come to rest on it", 0.1, mean(particles, p -> p.get("position", 1)), 0.02);
            double least = min(particles, p -> p.get("collisions")), most = max(particles, p -> p.get("collisions"));
            ctx.check("hits are counted", least >= 2 && most <= 8, "2 to 8", least + " to " + most);
            near(ctx, "but not that they lie there", most, max(sim.run(2).particles(), p -> p.get("collisions")), 0);
        }
        for (float steps : new float[]{20, 60, 144}) hits(ctx, steps);
        var kept = updated(4, 1000, system -> {
            system.startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-3), new Vector3f(3)).start(SetAttributeBlock.Size.class, 0f);
            var ball = system.each(CollideShapeBlock.class);
            VFXGraph.setOption(ball, "inside", true);
            VFXGraph.setInput(ball, "friction", 0f);
            VFXGraph.setInput(ball, "bounce", 1f);
        });
        ctx.check("none leaves the ball", max(kept, p -> length(p, "position")) < 1.002, "< 1", max(kept, p -> length(p, "position")));
        ctx.check("full bounce keeps the speed", mean(kept, p -> length(p, "velocity")) > 2, "> 2", mean(kept, p -> length(p, "velocity")));

        // a shape given in the space of an object twice as big, for a system in the world's
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(100).space(VFXSpace.WORLD.id());
            LONG_LIFE.accept(system);
            system.start(SetAttributeBlock.Position.class, new Vector3f(0.1f, 1.5f, 0)).start(SetAttributeBlock.Size.class, 0.5f);
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
            var floor = system.each(CollideShapeBlock.class);
            VFXGraph.setOption(floor, ShapePorts.OPTION, "plane");
            VFXGraph.setInput(floor, "bounce", 0f);
            VFXGraph.setInput(floor, "center", new Vector3f(0, 0.5f, 0));
        })) {
            near(ctx, "in a scaled object", 1 + 0.25, mean(sim.at(new Matrix4f().scale(2), new Vector3d()).run(4).particles(),
                    p -> p.get("position", 1)), 0.02);
        }
    }

    private static void kills(TestContext ctx) {
        var left = updated(0.1, 1000, system -> {
            VFXGraph.setInput(system.graph.addBlock(system.initialize, PositionShapeBlock.class), "radius", 2f);
            system.each(KillShapeBlock.class);
        });
        // the inner ball is an eighth of the outer
        near(ctx, "those inside are gone", 875, left.size(), 40);
        ctx.check("and only those", min(left, p -> length(p, "position")) >= 1, ">= 1", min(left, p -> length(p, "position")));
    }

    private static void spawning(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph);
            LONG_LIFE.accept(system);
            var block = graph.addBlock(system.spawn, SpawnPeriodicBlock.class);
            VFXGraph.setInput(block, "count", 5f);
            VFXGraph.setInput(block, "period", 0.25f);
            VFXGraph.setInput(block, "first", 0.1f);
        })) {
            int count = sim.run(1).particles().size();
            ctx.check("four bursts of five in a second", count == 20, 20, count);
        }
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).space(VFXSpace.WORLD.id());
            LONG_LIFE.accept(system);
            graph.addBlock(system.spawn, SpawnDistanceBlock.class);
        })) {
            sim.at(new Matrix4f(), new Vector3d()).run(0.05);
            for (int i = 1; i <= 40; i++) sim.at(new Matrix4f().translation(i * 0.25f, 0, 0), new Vector3d()).run(0.05);
            int count = sim.particles().size();
            ctx.check("five for each of ten blocks", Math.abs(count - 50) <= 1, 50, count);
        }
    }

    private static void values(TestContext ctx) {
        var copied = initialized(system -> {
            var graph = system.graph;
            system.startBetween(SetAttributeBlock.Position.class, new Vector3f(-1), new Vector3f(1));
            var get = graph.addNode(GetAttributeNode.class, -300, 0);
            VFXGraph.setOption(get, AttributeOption.ATTRIBUTE, "position");
            var velocity = graph.addBlock(system.initialize, SetAttributeBlock.Velocity.class);
            graph.connect(get, GetAttributeNode.VALUE, velocity, "value");
            // changed after it was read: the node above must not see this
            graph.addBlock(system.initialize, SetAttributeBlock.Position.class);
        });
        near(ctx, "a value is the one at that point", 1, max(copied, p -> Math.abs(p.get("velocity", 0))), 0.02);

        var random = initialized(system -> {
            var graph = system.graph;
            var node = graph.addNode(RandomNode.class, -300, 0);
            for (var type : List.of(SetAttributeBlock.Size.class, SetAttributeBlock.Lifetime.class)) {
                graph.connect(node, "value", graph.addBlock(system.initialize, type), "value");
            }
        });
        near(ctx, "one node, one number", 0, error(random, p -> p.get("size") - p.get("lifetime")), 1e-6);
        near(ctx, "random", 0.5, mean(random, p -> p.get("size")), 0.05);

        var own = initialized(system -> {
            var graph = system.graph;
            system.start(SetAttributeBlock.Velocity.class, new Vector3f(1, 2, 3));
            var block = graph.addBlock(system.initialize, CustomBlock.class);
            VFXGraph.setOption(block, CustomBlock.SPEC, "{\"inputs\":[{\"name\":\"by\",\"type\":\"FLOAT\"}],"
                    + "\"outputs\":[{\"name\":\"velocity\",\"type\":\"VEC3\"},{\"name\":\"heat\",\"type\":\"FLOAT\"}],"
                    + "\"body\":\"velocity *= by; heat = velocity.z;\"}");
            VFXGraph.setInput(block, "by", 2f);
            var get = graph.addNode(GetAttributeNode.class, -300, 0);
            VFXGraph.setOption(get, AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM);
            VFXGraph.setOption(get, AttributeOption.NAME, "heat");
            graph.connect(get, GetAttributeNode.VALUE, system.each(SetAttributeBlock.Size.class), "value");
        });
        near(ctx, "own code changes attributes", 4, mean(own, p -> p.get("velocity", 1)), 1e-3);
        near(ctx, "and makes its own", 6, mean(own, p -> p.get("size")), 1e-3);
        customSpaces(ctx);

        var frames = updated(1, 10, system -> {
            system.start(SetAttributeBlock.Lifetime.class, 4f);
            VFXGraph.setInput(system.each(FlipbookBlock.class), "frames", 16f);
        });
        near(ctx, "a flipbook over the life", 16 * 0.95 / 4, mean(frames, p -> p.get("texIndex")), 0.01);
    }

    /** In an object that is turned a quarter about y and twice as large, at (103, 0, 0) of the world. */
    private static void customSpaces(TestContext ctx) {
        var pose = new Matrix4f().translation(3, 0, 0).rotateY((float) Math.PI / 2).scale(2);
        for (var simulated : List.of(VFXSpace.LOCAL, VFXSpace.WORLD)) {
            // where the code puts them, and which way: one along x of the space it is written in
            var expected = Map.of(CustomBlock.SIMULATED, new float[] {1, 0, 0, 1, 0, 0},
                    VFXSpace.LOCAL.id(), simulated == VFXSpace.LOCAL ? new float[] {1, 0, 0, 1, 0, 0} : new float[] {3, 0, -2, 0, 0, -2},
                    VFXSpace.WORLD.id(), simulated == VFXSpace.LOCAL ? new float[] {0, 0, -51, 0, 0, 0.5f} : new float[] {-99, 0, 0, 1, 0, 0});
            expected.forEach((space, wanted) -> {
                try (var sim = new VfxSim(graph -> {
                    var system = new VfxGraphs(graph).burst(4).space(simulated.id()).start(SetAttributeBlock.Lifetime.class, 9f);
                    VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
                    var block = graph.addBlock(system.initialize, CustomBlock.class);
                    VFXGraph.setOption(block, CustomBlock.SPACE, space);
                    VFXGraph.setOption(block, CustomBlock.SPEC, VFXSystemBuilder.spec("unused:FLOAT", "position:VEC3 velocity:VEC3 size:FLOAT",
                            "position = vec3(1.0, 0.0, 0.0); velocity = vec3(1.0, 0.0, 0.0); size = 0.5;"));
                })) {
                    var particle = sim.at(pose, new Vector3d(100, 0, 0)).run(0.05).particles().getFirst();
                    var got = new float[6];
                    for (int i = 0; i < 6; i++) got[i] = particle.get(i < 3 ? "position" : "velocity", i % 3);
                    boolean same = particle.get("size") == 0.5f;
                    for (int i = 0; i < 6; i++) same &= Math.abs(got[i] - wanted[i]) < 1e-3;
                    ctx.check("own code in " + space + ", simulated in " + simulated.id(), same, Arrays.toString(wanted), Arrays.toString(got));
                }
            });
        }
    }
}
