package com.lowdragmc.photon.uitest;

import static com.lowdragmc.photon.uitest.VfxSim.*;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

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
                .step("sent by code", VfxEventsScenario::sent)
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
