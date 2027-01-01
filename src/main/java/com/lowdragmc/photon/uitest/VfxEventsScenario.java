package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.FollowSourceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.InheritBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;

import static com.lowdragmc.photon.uitest.VfxSim.*;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

/** Particles that cause others, code that causes particles and the other way round, and several rounds in one step. */
@LDLRegisterClient(name = "vfx_events", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEventsScenario implements UIScenario {

    @Override
    public void define(ScenarioBuilder s) {
        s.step("on death", VfxEventsScenario::death)
                .step("along the way", VfxEventsScenario::along)
                .step("from space to space", VfxEventsScenario::spaces)
                .step("a system that feeds itself", VfxEventsScenario::loop)
                .step("three generations", VfxEventsScenario::generations)
                .step("staying with who set them off", VfxEventsScenario::following)
                .step("turning along", VfxEventsScenario::turning)
                .step("after it is gone", VfxEventsScenario::released)
                .step("only one, or named", VfxEventsScenario::whose)
                .step("sent by code", VfxEventsScenario::sent)
                .step("with parameters a graph makes up", VfxEventsScenario::named)
                .step("several rounds in a step", VfxEventsScenario::stages);
        s.step("particles that report", ctx -> {
            var events = new ArrayList<VFXEvent>();
            ctx.put("events", events);
            var sim = new VfxSim(graph -> {
                var system = new VfxGraphs(graph).burst(5).start(SetAttributeBlock.Lifetime.class, 0.4f)
                        .start(SetAttributeBlock.Velocity.class, new Vector3f(0, 5, 0));
                var out = graph.addContext(OutputEventContext.class, 300, 0);
                graph.connect(system.each(TriggerBlock.class), TriggerBlock.EVENT, out, VFXContext.FLOW_IN);
            });
            ctx.put("sim", sim);
            sim.instance.listen("OnOutput", events::add);
            sim.at(new Matrix4f(), new Vector3d(1000, 64, -1000)).run(1);
        });
        s.waitUntil("their report is in", ctx -> {
            // readbacks are handed out when something runs
            ctx.<VfxSim>get("sim").run(0.05);
            return !ctx.<List<VFXEvent>>get("events").isEmpty();
        });
        s.step("what it says", ctx -> {
            var events = ctx.<List<VFXEvent>>get("events");
            ctx.check("one each", events.size() == 5, 5, events.size());
            near(ctx, "where", 66, events.getFirst().position().y, 0.06);
            near(ctx, "where, across", 1000, events.getFirst().position().x, 1e-3);
            near(ctx, "how fast", 5, events.getFirst().vector("velocity").y, 1e-3);
            ctx.<VfxSim>get("sim").close();
            ctx.check("no OpenGL error", VfxTest.glError() == 0);
        });
    }

    private static VfxGraphs child(VFXGraph graph) {
        return new VfxGraphs(graph).capacity(2048).start(SetAttributeBlock.Lifetime.class, 100f);
    }

    private static void death(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var parent = new VfxGraphs(graph).burst(100)
                    .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-2), new Vector3f(2))
                    .start(SetAttributeBlock.Lifetime.class, 0.5f);
            var child = child(graph).inherit("position").inherit("velocity").inherit("particleId");
            VFXGraph.setInput(parent.trigger(TriggerBlock.DEATH, child), "count", 3);
        })) {
            sim.run(0.4);
            ctx.check("none before", sim.particles(1).isEmpty(), 0, sim.particles(1).size());
            sim.run(0.15);
            ctx.check("the parents are gone", sim.particles(0).isEmpty(), 0, sim.particles(0).size());
            var born = sim.particles(1);
            ctx.check("three for each", born.size() == 300, 300, born.size());
            // born at the end of the step their parent died in, half a second into its way; one more step since
            near(ctx, "where and as fast as the parent", 0, max(born, p -> {
                double off = 0;
                for (int i = 0; i < 3; i++) off += Math.abs(p.get("position", i) - p.get("velocity", i) * (0.5 + p.get("age")));
                return off;
            }), 2e-3);
        }
    }

    private static void along(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var parent = new VfxGraphs(graph).burst(1).start(SetAttributeBlock.Velocity.class, new Vector3f(2, 0, 0))
                    .start(SetAttributeBlock.Lifetime.class, 100f);
            VFXGraph.setInput(parent.trigger(TriggerBlock.OVER_TIME, child(graph).inherit("position")), "rate", 40f);
            VFXGraph.setInput(parent.trigger(TriggerBlock.OVER_DISTANCE, child(graph).inherit("position")), "rate", 5f);
        })) {
            sim.run(1);
            var timed = sim.particles(1);
            ctx.check("forty in a second", Math.abs(timed.size() - 40) <= 1, 40, timed.size());
            // not in heaps, one for each step: each where the parent was when it was born
            near(ctx, "each at its moment", 0, max(timed, p -> Math.abs(p.get("position") / 2 + p.get("age") - 1)), 5e-3);
            var spread = sim.particles(2);
            ctx.check("five a block", Math.abs(spread.size() - 10) <= 1, 10, spread.size());
            var places = spread.stream().mapToDouble(p -> p.get("position") * 5).sorted().toArray();
            double off = 0;
            for (int i = 1; i < places.length; i++) off = Math.max(off, Math.abs(places[i] - places[i - 1] - 1));
            near(ctx, "every fifth of a block", 0, off, 0.01);
        }
        try (var sim = new VfxSim(graph -> {
            var parent = new VfxGraphs(graph).burst(1000).start(SetAttributeBlock.Lifetime.class, 0.25f);
            VFXGraph.setInput(parent.trigger(TriggerBlock.OVER_TIME, child(graph)), "rate", 1f);
        })) {
            near(ctx, "a quarter of those that last a quarter of the time to one", 250, sim.run(0.5).particles(1).size(), 60);
        }
    }

    private static void spaces(TestContext ctx) {
        for (var spaces : List.of(List.of(VFXSpace.LOCAL, VFXSpace.WORLD), List.of(VFXSpace.WORLD, VFXSpace.LOCAL))) {
            try (var sim = new VfxSim(graph -> {
                var parent = new VfxGraphs(graph).burst(1).space(spaces.getFirst().id())
                        .start(SetAttributeBlock.Position.class, new Vector3f(1, 2, 3)).start(SetAttributeBlock.Lifetime.class, 0.1f);
                parent.trigger(TriggerBlock.DEATH, child(graph).space(spaces.getLast().id()).inherit("position"));
            })) {
                var born = sim.at(new Matrix4f().translation(10, 0, 0).scale(2), new Vector3d(5000, 0, 0)).run(0.5).particles(1);
                var expected = spaces.getLast() == VFXSpace.WORLD ? new Vector3f(12, 4, 6) : new Vector3f(1, 2, 3);
                near(ctx, spaces.getFirst() + " to " + spaces.getLast(), 0, max(born, p -> expected.distance(p.get("position", 0),
                        p.get("position", 1), p.get("position", 2))), 1e-3);
            }
        }
    }

    private static void loop(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).space(VFXSpace.WORLD.id()).burst(1).start(SetAttributeBlock.Lifetime.class, 0.2f);
            VFXGraph.setInput(graph.addBlock(system.initialize, SetAttributeBlock.Position.class), "value", new Vector3f(0, 1, 0));
            var inherit = system.inherit("position").initialize.getBlocks().getLast();
            VFXGraph.setOption((com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel) inherit, Composition.OPTION, Composition.ADD);
            system.trigger(TriggerBlock.DEATH, system);
        })) {
            // the origin moves on under it, which what waits in the queue has to follow
            for (int i = 0; i < 20; i++) sim.at(new Matrix4f(), new Vector3d(0, 0, i * 3)).run(0.05);
            var particles = sim.particles();
            ctx.check("one follows the other", particles.size() == 1, 1, particles.size());
            double generations = particles.getFirst().get("particleId");
            ctx.check("several times", generations >= 3 && generations <= 5, "3 to 5", generations);
            // y counts them up; z is where the first was born, counted from the origin of the last step
            near(ctx, "each from the one before", generations + 1, particles.getFirst().get("position", 1), 1e-3);
            near(ctx, "though the origin moves", -57, particles.getFirst().get("position", 2), 1e-3);
        }
    }

    private static void generations(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            // the last first: the order in the graph is not the order they run in
            var third = child(graph).inherit("position");
            var second = child(graph).start(SetAttributeBlock.Lifetime.class, 0.1f).inherit("position");
            var first = new VfxGraphs(graph).burst(2).start(SetAttributeBlock.Lifetime.class, 0.1f)
                    .start(SetAttributeBlock.Position.class, new Vector3f(7, 0, 0));
            VFXGraph.setInput(first.trigger(TriggerBlock.DEATH, second), "count", 4);
            VFXGraph.setInput(second.trigger(TriggerBlock.DEATH, third), "count", 5);
        })) {
            var last = sim.run(0.5).particles(0);
            ctx.check("2 * 4 * 5", last.size() == 40, 40, last.size());
            near(ctx, "still where the first was", 7, mean(last, p -> p.get("position")), 1e-4);
        }
    }

    private static VfxGraphs wanderers(VFXGraph graph, VFXSpace space) {
        var parent = new VfxGraphs(graph).burst(40).space(space.id()).start(SetAttributeBlock.Lifetime.class, 1f)
                .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-9), new Vector3f(9))
                .startBetween(SetAttributeBlock.Color.class, new Vector4f(0, 0, 0, 1), new Vector4f(1));
        VFXGraph.setInput(parent.each(GravityBlock.class), "force", new Vector3f(0, -20, 0));
        return parent;
    }

    private static NodeModel follower(VfxGraphs child, String gone) {
        var follow = child.each(FollowSourceBlock.class);
        VFXGraph.setOption(follow, FollowSourceBlock.GONE, gone);
        return follow;
    }

    private static Particle parentOf(Particle child, List<Particle> parents) {
        return parents.stream().min(Comparator.comparingDouble(parent -> Math.abs(parent.get("color", 0) - child.get("color", 0)) + Math.abs(parent.get("color", 1) - child.get("color", 1))))
                .orElseThrow();
    }

    private static Vector3f place(Particle particle) {
        return new Vector3f(particle.get("position", 0), particle.get("position", 1), particle.get("position", 2));
    }

    private static void following(TestContext ctx) {
        for (var spaces : List.of(List.of(VFXSpace.LOCAL, VFXSpace.LOCAL), List.of(VFXSpace.WORLD, VFXSpace.WORLD), List.of(VFXSpace.WORLD, VFXSpace.LOCAL))) {
            try (var sim = new VfxSim(graph -> {
                var parent = wanderers(graph, spaces.getFirst());
                var child = child(graph).space(spaces.getLast().id()).inherit("position").inherit("color");
                // born all along the way, so in the middle of steps
                VFXGraph.setInput(parent.trigger(TriggerBlock.OVER_TIME, child), "rate", 30f);
                follower(child, FollowSourceBlock.LET_GO);
            })) {
                for (int i = 1; i <= 12; i++) sim.at(new Matrix4f().translation(i * 0.3f, 0, 0), new Vector3d(0, i * 2, 0)).run(0.05);
                var parents = sim.particles(0);
                var children = sim.particles(1);
                ctx.check("there are many", children.size() > 400, "> 400", children.size());
                var toLocal = spaces.getFirst() == spaces.getLast() ? new Matrix4f() : new Matrix4f().translation(3.6f, 0, 0).invert();
                near(ctx, spaces.getFirst() + " to " + spaces.getLast() + ": right on it", 0,
                        max(children, child -> toLocal.transformPosition(place(parentOf(child, parents))).distance(place(child))), 2e-3);
            }
        }
    }

    private static void turning(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var parent = new VfxGraphs(graph).burst(1).start(SetAttributeBlock.Lifetime.class, 100f).start(SetAttributeBlock.Velocity.class, new Vector3f(3, 0, 0));
            VFXGraph.setInput(parent.each(SpinBlock.class), "min", 300f);
            var child = child(graph).inherit("position");
            var aside = graph.addBlock(child.initialize, SetAttributeBlock.Position.class);
            VFXGraph.setOption(aside, Composition.OPTION, Composition.ADD);
            VFXGraph.setInput(aside, "value", new Vector3f(0, 2, 0));
            parent.trigger(TriggerBlock.BIRTH, child);
            VFXGraph.setOption(follower(child, FollowSourceBlock.LET_GO), FollowSourceBlock.TURNS, true);
        })) {
            sim.run(0.05);
            var first = turnOf(sim.particles(0).getFirst()).conjugate();
            sim.run(0.7);
            var parent = sim.particles(0).getFirst();
            var turned = turnOf(parent).mul(first);
            ctx.check("it has turned", turned.angle() > 0.5, "> 0.5", turned.angle());
            near(ctx, "as if it was a part of it", 0, turned.transform(new Vector3f(0, 2, 0)).add(place(parent)).distance(place(sim.particles(1).getFirst())), 5e-3);
        }
    }

    private static Quaternionf turnOf(Particle particle) {
        return new Quaternionf(particle.get("orientation", 0), particle.get("orientation", 1), particle.get("orientation", 2), particle.get("orientation", 3));
    }

    private static void released(TestContext ctx) {
        for (var gone : List.of(FollowSourceBlock.LET_GO, FollowSourceBlock.ENDS, FollowSourceBlock.STAYS)) {
            try (var sim = new VfxSim(graph -> {
                var parent = new VfxGraphs(graph).burst(3).start(SetAttributeBlock.Lifetime.class, 0.5f).start(SetAttributeBlock.Velocity.class, new Vector3f(4, 0, 0));
                var child = child(graph).burst(2).inherit("position");
                parent.trigger(TriggerBlock.BIRTH, child);
                follower(child, gone);
            })) {
                ctx.check("all there", sim.run(0.4).particles(1).size() == 5, 5, sim.particles(1).size());
                double furthest = max(sim.run(0.6).particles(1), p -> p.get("position"));
                int left = sim.particles(1).size();
                ctx.check(gone + ": who had none stays", left == (gone.equals(FollowSourceBlock.ENDS) ? 2 : 5), gone, left);
                near(ctx, gone + ": where they got to", gone.equals(FollowSourceBlock.LET_GO) ? 4 : gone.equals(FollowSourceBlock.ENDS) ? 0 : 2, furthest, 0.21);
            }
        }
    }

    private static void whose(TestContext ctx) {
        for (var name : List.of("", "one", "nobody")) {
            var graph = new VFXGraph(false);
            var child = child(graph).inherit("position");
            for (var called : List.of("one", "other")) {
                var parent = new VfxGraphs(graph).burst(1).start(SetAttributeBlock.Lifetime.class, 100f).start(SetAttributeBlock.Velocity.class, new Vector3f(called.equals("one") ? 2 : -2, 0, 0));
                VFXGraph.setOption(parent.initialize, InitializeContext.NAME, called);
                parent.trigger(TriggerBlock.BIRTH, child);
            }
            VFXGraph.setOption(child.each(FollowSourceBlock.class), SystemReference.SYSTEM, name);
            var errors = VFXCompiler.compile(graph).errors();
            ctx.check("said" + (name.isEmpty() ? " for want of a name" : " for " + name), errors.isEmpty() == name.equals("one"), name, errors);
            if (!errors.isEmpty()) continue;
            try (var sim = new VfxSim(graph)) {
                var places = sim.run(1).particles(0).stream().map(p -> p.get("position")).sorted().toList();
                near(ctx, "the one goes along", 2, places.getLast(), 0.01);
                near(ctx, "that of the other stays", 0, places.getFirst(), 0.11);
            }
        }
    }

    private static void sent(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = child(graph).inherit("position").inherit("velocity").inherit("size");
            var event = graph.addContext(EventContext.class, 300, -400);
            VFXGraph.setOption(event, EventContext.NAME, "hit");
            graph.flow(event, system.initialize);
        })) {
            sim.at(new Matrix4f().translation(0, 1, 0).scale(2), new Vector3d(100_000, 64, 0)).run(0.05);
            ctx.check("unknown", !sim.instance.send("miss", 1, null, Map.of()));
            ctx.check("known", sim.instance.send("hit", 7, new Vector3d(100_004, 67, 0), Map.of("velocity", new Vector3f(0, 4, 0))));
            sim.instance.send("hit", 2, null, Map.of("size", 3f));
            sim.run(0.05);
            var born = sim.particles();
            ctx.check("both sent", born.size() == 9, 9, born.size());
            var hit = born.stream().filter(p -> p.get("size") < 1).toList();
            ctx.check("seven of the first", hit.size() == 7, 7, hit.size());
            near(ctx, "where it was sent", 2, mean(hit, p -> p.get("position", 0)), 1e-3);
            near(ctx, "in the effect's space", 1, mean(hit, p -> p.get("position", 1)), 1e-3);
            near(ctx, "its velocity too", 2, mean(hit, p -> p.get("velocity", 1)), 1e-3);
            var plain = born.stream().filter(p -> p.get("size") > 1).toList();
            near(ctx, "without a place: at the effect", 0, max(plain, p -> length(p, "position")), 1e-3);
        }
    }

    private static void named(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = child(graph).inherit("alpha");
            takes(system, "power", "Float");
            takes(system, " \u5a01\u529b", "Vec3");
            takes(system, "size", "Float");
            takes(system, "times", "Int");
            takes(system, "loud", "Bool");
            var event = graph.addContext(EventContext.class, 300, -400);
            VFXGraph.setOption(event, EventContext.NAME, "hit");
            graph.flow(event, system.initialize);
        })) {
            var compiled = sim.instance.program().compiled();
            var parameters = compiled.parameters(compiled.inputEvents().getFirst()).stream().map(VFXAttribute::key).sorted().toList();
            var expected = List.of("color", "custom_size", "loud", "power", "times", "\u5a01\u529b");
            ctx.check("what it can bring", parameters.equals(expected), expected, parameters);

            sim.run(0.05);
            sim.instance.send("hit", 1, null, Map.of("power", 6f, "\u5a01\u529b", new Vector3f(1, 2, 3), "custom_size", 4f, "times", 3, "loud", true, "alpha", 0.25f));
            sim.run(0.05);
            var told = sim.particles();
            ctx.check("one", told.size() == 1, 1, told.size());
            near(ctx, "a number", 6, told.getFirst().get("custom_power"), 1e-4);
            near(ctx, "under a name GLSL cannot spell", 3, told.getFirst().get(VFXAttribute.custom("\u5a01\u529b", GlslType.VEC3).name(), 2), 1e-4);
            near(ctx, "one a built-in has the name of", 4, told.getFirst().get("custom_size"), 1e-4);
            near(ctx, "a whole number", 3, told.getFirst().get("custom_times"), 1e-4);
            near(ctx, "yes or no", 1, told.getFirst().get("custom_loud"), 1e-4);
            near(ctx, "a part of the color", 0.25, told.getFirst().get("color", 3), 1e-4);
            near(ctx, "and the rest of it as it was", 1, told.getFirst().get("color", 0), 1e-4);

            sim.instance.send("hit", 1, null, Map.of("color", new Vector4f(0.5f, 0.5f, 0.5f, 0.5f), "alpha", 0.125f));
            sim.run(0.05);
            var second = sim.particles().stream().filter(p -> p.get("custom_power") == 0).toList();
            ctx.check("what is not told is nothing", second.size() == 1, 1, second.size());
            near(ctx, "both", 0.125, second.getFirst().get("color", 3), 1e-4);
        }
    }

    /** Hands it on to the particles, which keep it because something reads it later. */
    private static void takes(VfxGraphs system, String name, String type) {
        var graph = system.graph;
        var inherit = graph.addBlock(system.initialize, InheritBlock.class);
        var get = graph.addNode(GetAttributeNode.class, -300, 0);
        var keep = system.each(SetAttributeBlock.Any.class);
        for (var node : List.of(inherit, get, keep)) {
            VFXGraph.setOption(node, AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM);
            VFXGraph.setOption(node, AttributeOption.NAME, name);
            VFXGraph.setOption(node, AttributeOption.TYPE, type);
        }
        graph.connect(get, GetAttributeNode.VALUE, keep, "value");
    }

    private static void stages(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(64).start(SetAttributeBlock.Lifetime.class, 100f)
                    .start(SetAttributeBlock.Size.class, 0f).startBetween(SetAttributeBlock.Position.class, new Vector3f(0), new Vector3f(1));
            system.stage(3);
        })) {
            sim.run(0.1);
            ctx.check("rounds without blocks lose nobody", sim.particles().size() == 64, 64, sim.particles().size());
        }
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(64).start(SetAttributeBlock.Lifetime.class, 100f).start(SetAttributeBlock.Size.class, 0f);
            for (int i = 1; i <= 2; i++) {
                var grow = graph.addBlock(system.stage(i * 2), SetAttributeBlock.Size.class);
                VFXGraph.setOption(grow, Composition.OPTION, Composition.ADD);
                VFXGraph.setInput(grow, "value", 1f);
            }
        })) {
            sim.run(0.1);
            near(ctx, "two and four rounds in each of two steps", 12, mean(sim.particles(), p -> p.get("size")), 1e-4);
            sim.run(0.1);
            ctx.check("all there", sim.particles().size() == 64, 64, sim.particles().size());
        }
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(256).burst(128).start(SetAttributeBlock.Lifetime.class, 100f);
            // gone in the first of three rounds: back among the free ones just once
            VFXGraph.setInput(system.each(KillBlock.class), "condition", true);
            system.stage(3);
        })) {
            sim.run(0.05);
            ctx.check("all gone", sim.particles().isEmpty(), 0, sim.particles().size());
            int free = sim.state(0, com.lowdragmc.photon.client.vfx.compiler.KernelInterface.DEAD);
            ctx.check("and each freed once", free == 256, 256, free);
        }
        VFXScheduler.flush();
    }
}
