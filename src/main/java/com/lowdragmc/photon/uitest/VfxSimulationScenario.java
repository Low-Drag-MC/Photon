package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.GradientValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.nodes.artistic.curve.SampleCurveNode;
import com.lowdragmc.kilagraph.rendertype.nodes.artistic.gradient.SampleGradientNode;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.curve.ExplicitCubicBezierCurve2;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.compiler.KernelInterface;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.operator.AgeNode;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxSim.*;

/** What the kernels compute, read back and compared with what it should be: births, motion, spaces, death. */
@LDLRegisterClient(name = "vfx_simulation", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxSimulationScenario implements UIScenario {

    @Override
    public void define(ScenarioBuilder s) {
        s.step("a burst flies straight", VfxSimulationScenario::burst)
                .step("without an update", VfxSimulationScenario::left)
                .step("a rate spreads births over the steps", VfxSimulationScenario::rate)
                .step("gravity", VfxSimulationScenario::gravity)
                .step("random values", VfxSimulationScenario::random)
                .step("a full system", VfxSimulationScenario::full)
                .step("spawner loops, and the end", VfxSimulationScenario::loops)
                .step("world space behind a moving object", ctx -> moving(ctx, true))
                .step("without a word about where", ctx -> moving(ctx, false))
                .step("a turned and scaled object", VfxSimulationScenario::turned)
                .step("two of the same at once", VfxSimulationScenario::twins)
                .step("a value that changes from step to step", VfxSimulationScenario::changing)
                .step("gradients and curves from outside", VfxSimulationScenario::colored)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static void burst(TestContext ctx) {
        try (var sim = new VfxSim(graph -> new VfxGraphs(graph).burst(100)
                .start(SetAttributeBlock.Velocity.class, new Vector3f(1, 2, 3))
                .start(SetAttributeBlock.Lifetime.class, 5f))) {
            var particles = sim.run(1).particles();
            ctx.check("all are there", particles.size() == 100, 100, particles.size());
            near(ctx, "x", 1, mean(particles, p -> p.get("position", 0)), 1e-3);
            near(ctx, "y", 2, max(particles, p -> p.get("position", 1)), 1e-3);
            near(ctx, "z", 3, min(particles, p -> p.get("position", 2)), 1e-3);
            near(ctx, "age", 1, mean(particles, p -> p.get("age")), 1e-3);
            ctx.check("each has its own id", distinct(particles, p -> p.get("particleId")));
            ctx.check("each has its own slot", distinct(particles, Particle::slot));
            particles = sim.run(3.9).particles();
            ctx.check("they live to their lifetime", particles.size() == 100, 100, particles.size());
            particles = sim.run(0.2).particles();
            ctx.check("and no longer", particles.isEmpty(), 0, particles.size());
        }
    }

    /** Whether there is a stage or nothing at all between birth and output. */
    private static void left(TestContext ctx) {
        for (boolean stage : new boolean[]{false, true}) {
            try (var sim = new VfxSim(graph -> {
                var system = graph.system();
                system.spawn(SpawnBurstBlock.class).input("count", 10f);
                system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(1, 0, 0));
                system.start(SetAttributeBlock.Lifetime.class).input("value", 2f);
                if (stage) {
                    system.stage(4).block(SetAttributeBlock.Size.class);
                    system.output(QuadOutputContext.class);
                } else {
                    var initialize = graph.graphModel.getNodeModels().stream().filter(node -> VFXContext.of(node) instanceof InitializeContext).findFirst().orElseThrow();
                    graph.flow((ContextNodeModel) initialize, graph.addContext(QuadOutputContext.class, 0, 0));
                }
            })) {
                var particles = sim.run(1).particles();
                near(ctx, "it flies", 1, mean(particles, p -> p.get("position", 0)), 1e-3);
                ctx.check("and dies", sim.run(1.1).particles().isEmpty());
            }
        }
    }

    private static void rate(TestContext ctx) {
        try (var sim = new VfxSim(graph -> new VfxGraphs(graph).rate(100)
                .start(SetAttributeBlock.Velocity.class, new Vector3f(2, 0, 0))
                .start(SetAttributeBlock.Lifetime.class, 1f))) {
            var particles = sim.run(3).particles();
            ctx.check("rate times lifetime", Math.abs(particles.size() - 100) <= 1, 100, particles.size());
            var ages = particles.stream().mapToDouble(p -> p.get("age")).sorted().toArray();
            double most = 0;
            for (int i = 1; i < ages.length; i++) {
                most = Math.max(most, Math.abs(ages[i] - ages[i - 1] - 0.01));
            }
            near(ctx, "evenly 10 ms apart, whatever the step", 0, most, 1e-3);
            near(ctx, "each as far as its age", 0, max(particles, p -> Math.abs(p.get("position", 0) - 2 * p.get("age"))), 1e-3);
        }
    }

    private static void gravity(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(4).start(SetAttributeBlock.Lifetime.class, 10f);
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
        })) {
            var particles = sim.step(0.05).run(1).particles();
            near(ctx, "speed", -10, mean(particles, p -> p.get("velocity", 1)), 1e-3);
            // 10 * dt^2 * n(n+1)/2 with 20 steps
            near(ctx, "way", -5.25, mean(particles, p -> p.get("position", 1)), 1e-3);
        }
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(4).start(SetAttributeBlock.Lifetime.class, 10f);
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
        })) {
            // tilted by 90 degrees about z: the world's down is the object's -x
            var particles = sim.at(new Matrix4f().rotationZ((float) Math.PI / 2), new Vector3d()).run(1).particles();
            near(ctx, "down is the world's", -10, mean(particles, p -> p.get("velocity", 0)), 1e-3);
        }
    }

    private static void random(TestContext ctx) {
        try (var sim = new VfxSim(graph -> new VfxGraphs(graph).burst(4000).capacity(4000)
                .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-1, 0, 5), new Vector3f(1, 2, 7))
                .start(SetAttributeBlock.Lifetime.class, 10f))) {
            var particles = sim.run(0.05).particles();
            near(ctx, "mean x", 0, mean(particles, p -> p.get("velocity", 0)), 0.05);
            near(ctx, "mean y", 1, mean(particles, p -> p.get("velocity", 1)), 0.05);
            near(ctx, "least z", 5, min(particles, p -> p.get("velocity", 2)), 0.01);
            near(ctx, "most z", 7, max(particles, p -> p.get("velocity", 2)), 0.01);
            near(ctx, "components do not go together", 0, mean(particles, p -> p.get("velocity", 0) * (p.get("velocity", 1) - 1)), 0.03);
        }
    }

    private static void full(TestContext ctx) {
        try (var sim = new VfxSim(graph -> new VfxGraphs(graph).rate(1000).capacity(64)
                .startBetween(SetAttributeBlock.Lifetime.class, 0.1f, 0.4f))) {
            for (int i = 0; i < 20; i++) {
                var particles = sim.run(0.15).particles();
                if (particles.size() > 64 || particles.isEmpty() || !distinct(particles, Particle::slot)) {
                    ctx.check("never more than fit, never one twice", false, "1..64 distinct", particles.size());
                    return;
                }
            }
            int alive = sim.state(0, KernelInterface.ALIVE), dead = sim.state(0, KernelInterface.DEAD);
            ctx.check("no slot is lost", alive + dead == 64, 64, alive + " alive, " + dead + " dead");
        }
    }

    private static void loops(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(10).start(SetAttributeBlock.Lifetime.class, 5f);
            VFXGraph.setOption(system.spawn, SpawnContext.RUNS, SpawnContext.SEVERAL);
            VFXGraph.setInput(system.spawn, SpawnContext.DURATION, 0.5f);
            VFXGraph.setInput(system.spawn, SpawnContext.DELAY_BEFORE, 0.25f);
            VFXGraph.setInput(system.spawn, SpawnContext.DELAY_AFTER, 0.25f);
            VFXGraph.setInput(system.spawn, SpawnContext.LOOPS, 2);
        })) {
            int first = sim.run(0.2).particles().size();
            ctx.check("the delay holds", first == 0, 0, first);
            first = sim.run(0.2).particles().size();
            ctx.check("one loop, one burst", first == 10, 10, first);
            int second = sim.run(1.65).particles().size();
            ctx.check("two loops, two bursts", second == 20, 20, second);
            ctx.check("then it is finished", sim.state(0, KernelInterface.FINISHED) == 1);
            int third = sim.run(2).particles().size();
            ctx.check("for good", third == 20, 20, third);
        }
    }

    /** @param placed whether a block says where they are born, or nothing does */
    private static void moving(TestContext ctx, boolean placed) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).space(VFXSpace.WORLD.id()).rate(40).start(SetAttributeBlock.Lifetime.class, 10f);
            if (placed) system.start(SetAttributeBlock.Position.class, new Vector3f());
        })) {
            // two blocks a second along x, the origin following in jumps of 16
            double x = 100_000;
            for (int i = 0; i < 400; i++) {
                x += 0.1;
                double origin = Math.floor(x / 16) * 16;
                sim.at(new Matrix4f().translation((float) (x - origin), 0, 0), new Vector3d(origin, 0, 0)).run(0.05);
            }
            double origin = Math.floor(x / 16) * 16;
            double end = x;
            var particles = sim.particles();
            // age grows from the birth on, at the place the object was then
            near(ctx, "each stays where it was born", 0, max(particles, p -> Math.abs(p.get("position", 0) + origin
                    - (end - 2 * p.get("age")))), 0.02);
            ctx.check("ten seconds of them", Math.abs(particles.size() - 400) <= 2, 400, particles.size());
        }
    }

    private static void turned(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).space(VFXSpace.WORLD.id()).burst(1)
                    .start(SetAttributeBlock.Position.class, new Vector3f(1, 0, 0))
                    .start(SetAttributeBlock.Lifetime.class, 10f);
            var velocity = graph.addBlock(system.initialize, SetAttributeBlock.Velocity.class);
            VFXGraph.setInput(velocity, "value", new Vector3f(0, 1, 0));
            VFXGraph.setOption(velocity, "space", VFXSpace.WORLD.id());
        })) {
            var pose = new Matrix4f().translation(3, 0, 0).rotateY((float) Math.PI / 2).scale(2);
            var particle = sim.at(pose, new Vector3d(64, 0, 0)).run(0.05).particles().getFirst();
            near(ctx, "a local point goes through the object's transform: x", 3, particle.get("position", 0), 1e-3);
            near(ctx, "z", -2, particle.get("position", 2), 1e-3);
            near(ctx, "a world direction does not", 1, particle.get("velocity", 1), 1e-3);
        }
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).space(VFXSpace.WORLD.id()).burst(1)
                    .start(SetAttributeBlock.Position.class, new Vector3f(1, 0, 0))
                    .start(SetAttributeBlock.Lifetime.class, 10f);
            var offset = graph.addBlock(system.initialize, SetAttributeBlock.Position.class);
            VFXGraph.setOption(offset, Composition.OPTION, Composition.ADD);
            VFXGraph.setInput(offset, "value", new Vector3f(1, 1, 0));
            var around = graph.addBlock(system.initialize, PositionShapeBlock.class);
            VFXGraph.setOption(around, Composition.OPTION, Composition.ADD);
            VFXGraph.setOption(around, ShapePorts.OPTION, "sphere");
            VFXGraph.setInput(around, "radius", 0f);
            VFXGraph.setInput(around, "center", new Vector3f(0, 2, 0));
        })) {
            var pose = new Matrix4f().translation(3, 5, 0).rotateY((float) Math.PI / 2).scale(2);
            var particle = sim.at(pose, new Vector3d(64, 0, 0)).run(0.05).particles().getFirst();
            near(ctx, "what is added to a place turns with the object, but does not move it there again: x", 3, particle.get("position", 0), 1e-3);
            near(ctx, "y", 11, particle.get("position", 1), 1e-3);
            near(ctx, "z", -4, particle.get("position", 2), 1e-3);
        }
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).space(VFXSpace.WORLD.id()).burst(1)
                    .start(SetAttributeBlock.Position.class, new Vector3f(1, 0, 0))
                    .start(SetAttributeBlock.Velocity.class, new Vector3f(1, 1, 0))
                    .start(SetAttributeBlock.Lifetime.class, 10f);
            var more = graph.addBlock(system.initialize, AttributeOverLifeBlock.class);
            VFXGraph.setOption(more, AttributeOption.ATTRIBUTE, "velocity");
            VFXGraph.setOption(more, Composition.OPTION, Composition.ADD);
            for (var end : List.of("from", "to")) VFXGraph.setInput(more, end, new Vector3f(1, 0, 0));
            for (var stretched : List.of(SetAttributeBlock.Position.class, SetAttributeBlock.Velocity.class)) {
                var block = graph.addBlock(system.initialize, stretched);
                VFXGraph.setOption(block, Composition.OPTION, Composition.MULTIPLY);
                VFXGraph.setInput(block, "value", new Vector3f(3, 1, 7));
            }
            var others = new VfxGraphs(graph).space(VFXSpace.WORLD.id()).start(SetAttributeBlock.Position.class, new Vector3f(0, 1, 0))
                    .start(SetAttributeBlock.Lifetime.class, 10f).inherit("position");
            VFXGraph.setOption(others.initialize.getBlocks().getLast(), Composition.OPTION, Composition.ADD);
            system.trigger(TriggerBlock.BIRTH, others);
        })) {
            var pose = new Matrix4f().translation(3, 5, 0).rotateY((float) Math.PI / 2).scale(2);
            sim.at(pose, new Vector3d(64, 0, 0)).run(0.1);
            var particle = sim.particles(0).getFirst();
            double age = particle.get("age");
            near(ctx, "a factor stretches a place as seen from the object: x", 3, particle.get("position", 0), 1e-3);
            near(ctx, "y", 5 + 2 * age, particle.get("position", 1), 1e-3);
            near(ctx, "z", -6 - 12 * age, particle.get("position", 2), 1e-3);
            near(ctx, "and a velocity along its axes: y", 2, particle.get("velocity", 1), 1e-3);
            near(ctx, "z", -12, particle.get("velocity", 2), 1e-3);
            var other = sim.particles(1).getFirst();
            near(ctx, "the place of the object counts once in one added to that of the source: x", 3, other.get("position", 0), 1e-3);
            near(ctx, "y", 7 + 2 * age, other.get("position", 1), 0.25);
            near(ctx, "z", -6 - 12 * age, other.get("position", 2), 1.3);
        }
    }

    static void near(TestContext ctx, String what, double expected, double actual, double tolerance) {
        ctx.check(what, Math.abs(expected - actual) <= tolerance, expected, actual);
    }

    /** In one place, in one frame: only their seeds tell them apart. */
    private static void twins(TestContext ctx) {
        try (var sim = new VfxSim(graph -> new VfxGraphs(graph).burst(50)
                .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-1), new Vector3f(1))); var twin = new VFXInstance(sim.program)) {
            twin.reset(54321);
            var pose = new VFXPose(new Matrix4f(), new Vector3d());
            twin.advance(0.5, pose, true);
            sim.instance.advance(0.5, pose, true);
            VFXScheduler.flush();
            var one = VfxSim.mean(sim.particles(), p -> p.get("velocity", 0));
            var other = VfxSim.mean(VfxSim.particles(twin, 0), p -> p.get("velocity", 0));
            ctx.check("each has its own chances", Math.abs(one - other) > 1e-4, "not " + one, other);
        }
    }

    private static void colored(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(1);
            var color = graph.addNode(SampleGradientNode.class, 0, 0);
            graph.expose("colors", RenderTypeGraphTypes.GRADIENT, gradient(0xFFFF0000, 0xFFFF0000), color, "gradient");
            graph.connect(graph.addNode(AgeNode.class, 0, 0), "share", color, "time");
            graph.connect(color, "color", system.each(SetAttributeBlock.Color.class), "value");
            var number = graph.addNode(SampleCurveNode.class, 0, 0);
            graph.expose("shape", RenderTypeGraphTypes.CURVE, CurveValue.defaultValue(), number, "curve");
            graph.connect(graph.addNode(AgeNode.class, 0, 0), "share", number, "time");
            system.store(number, "value", "texIndex");
            graph.expose("after", TypeHandles.FLOAT, 7f, system.each(SetAttributeBlock.Size.class), "value");
        })) {
            sim.run(0.1);
            var particle = sim.particles().getFirst();
            near(ctx, "red as declared", 1, particle.get("color", 0), 1e-3);
            near(ctx, "no blue", 0, particle.get("color", 2), 1e-3);
            near(ctx, "what comes after them is right", 7, particle.get("size"), 1e-3);
            double usual = particle.get("texIndex");
            sim.instance.set("colors", gradient(0xFF0000FF, 0xFF0000FF));
            sim.instance.set("shape", new CurveValue(List.of(new ExplicitCubicBezierCurve2(new Vector2f(0, 1), new Vector2f(0.3f, 1), new Vector2f(0.7f, 1), new Vector2f(1, 1))), 0, 40));
            sim.run(0.1);
            particle = sim.particles().getFirst();
            near(ctx, "now blue", 1, particle.get("color", 2), 1e-3);
            near(ctx, "and not red", 0, particle.get("color", 0), 1e-3);
            near(ctx, "the other curve, not " + usual, 40, particle.get("texIndex"), 1e-3);
            near(ctx, "what comes after them is still right", 7, particle.get("size"), 1e-3);
        }
    }

    private static GradientValue gradient(int... colors) {
        return new GradientValue(new GradientColor(colors), RenderTypeGraphTypes.BlendMode.BLEND);
    }

    private static void changing(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(1);
            var add = system.each(SetAttributeBlock.Any.class);
            VFXGraph.setOption(add, AttributeOption.ATTRIBUTE, "texIndex");
            VFXGraph.setOption(add, Composition.OPTION, Composition.ADD);
            graph.expose("more", TypeHandles.FLOAT, 0f, add, "value");
        })) {
            var pose = new VFXPose(new Matrix4f(), new Vector3d());
            for (int i = 1; i <= 10; i++) {
                sim.instance.set("more", (float) i);
                sim.instance.advance(i * VFXInstance.LONGEST_STEP, pose, true);
            }
            VFXScheduler.flush();
            near(ctx, "the sum of all", 55, sim.particles().getFirst().get("texIndex"), 1e-3);
        }
    }
}
