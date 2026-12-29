package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.KernelInterface;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.AttractBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.InheritVelocityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VortexBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CurlNoiseNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.SpawnStateNode;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;

import static com.lowdragmc.photon.uitest.VfxSim.*;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

/** Numbers and orders of things nobody means, but everybody gets to sooner or later. */
@LDLRegisterClient(name = "vfx_edges", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEdgesScenario implements UIScenario {
    private static final float QUARTER = (float) Math.sqrt(0.5);

    @Override
    public void define(ScenarioBuilder s) {
        s.step("a contact above the force", VfxEdgesScenario::contactFirst)
                .step("a velocity only a stage gives", VfxEdgesScenario::laterVelocity)
                .step("the object's velocity, once", VfxEdgesScenario::inherited)
                .step("a turn goes from space to space", VfxEdgesScenario::turns)
                .step("births without a source", VfxEdgesScenario::noSource)
                .step("a stretched object", VfxEdgesScenario::stretched)
                .step("a radius in a scaled object", VfxEdgesScenario::radius)
                .step("rates that are no numbers", VfxEdgesScenario::rates)
                .step("lifetimes that are no numbers", VfxEdgesScenario::lifetimes)
                .step("loops shorter than a step", VfxEdgesScenario::shortLoops)
                .step("the number of the loop", VfxEdgesScenario::loopNumber)
                .step("a spawner that runs for days", VfxEdgesScenario::days)
                .step("shapes with inputs out of bounds", VfxEdgesScenario::shapes)
                .step("noise with inputs out of bounds", VfxEdgesScenario::noise)
                .step("an output wired twice", VfxEdgesScenario::twice)
                .step("an output that moves what it draws", VfxEdgesScenario::placing)
                .step("those without an end leave with the effect", VfxEdgesScenario::leaving)
                .step("many at once", VfxEdgesScenario::many)
                .step("what OpenGL was set to stays", VfxEdgesScenario::state)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static NodeModel set(VfxGraphs system, ContextNodeModel in, String attribute, Object value) {
        var block = system.graph.addBlock(in, SetAttributeBlock.Any.class);
        VFXGraph.setOption(block, AttributeOption.ATTRIBUTE, attribute);
        if (value != null) VFXGraph.setInput(block, "value", value);
        return block;
    }

    private static NodeModel attribute(VFXGraph graph, String name) {
        var node = graph.addNode(GetAttributeNode.class, -300, 0);
        VFXGraph.setOption(node, AttributeOption.ATTRIBUTE, name);
        return node;
    }

    private static void contactFirst(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(1).start(SetAttributeBlock.Lifetime.class, 100f).start(SetAttributeBlock.Size.class, 0f)
                    .start(SetAttributeBlock.Position.class, new Vector3f(0, 1, 0));
            var floor = system.each(CollideShapeBlock.class);
            VFXGraph.setOption(floor, ShapePorts.OPTION, "plane");
            VFXGraph.setInput(floor, "bounce", 0f);
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
        })) {
            double lowest = 9;
            for (int i = 0; i < 40; i++) lowest = Math.min(lowest, sim.run(0.05).particles().getFirst().get("position", 1));
            var p = sim.particles().getFirst();
            // the force of a step only comes after the contact of that step
            ctx.check("it does not fall through", lowest > -0.06, "> -0.06", lowest);
            ctx.check("nor gets faster and faster", Math.abs(p.get("velocity", 1)) < 1.1, "< 1.1", p.get("velocity", 1));
        }
    }

    private static void laterVelocity(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(1).start(SetAttributeBlock.Lifetime.class, 100f);
            VFXGraph.setInput(graph.addBlock(system.stage(1), SetAttributeBlock.Velocity.class), "value", new Vector3f(2, 0, 0));
        })) {
            near(ctx, "the update moves by it", 2 * 0.95, sim.run(1).particles().getFirst().get("position"), 1e-3);
        }
    }

    private static void inherited(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).space(VFXSpace.WORLD.id()).rate(40).start(SetAttributeBlock.Lifetime.class, 100f);
            VFXGraph.setInput(graph.addBlock(system.initialize, InheritVelocityBlock.class), "amount", 0.5f);
        })) {
            for (int i = 1; i <= 20; i++) sim.at(new Matrix4f().translation(i * 0.2f, 0, 0), new Vector3d()).run(0.05);
            near(ctx, "half of it", 2, max(sim.particles(), p -> p.get("velocity")), 1e-3);
        }
    }

    private static void turns(TestContext ctx) {
        var turned = new Matrix4f().rotateY((float) Math.PI / 2).scale(3, 1, 2);
        var own = new Vector4f(QUARTER, 0, 0, QUARTER);
        var expected = new Quaternionf().rotationY((float) Math.PI / 2).mul(own.x, own.y, own.z, own.w);
        for (var space : VFXSpace.values()) {
            try (var sim = new VfxSim(graph -> {
                var child = new VfxGraphs(graph).space(VFXSpace.WORLD.id()).start(SetAttributeBlock.Lifetime.class, 100f).inherit("orientation");
                var system = new VfxGraphs(graph).space(space.id()).burst(1).start(SetAttributeBlock.Lifetime.class, 100f);
                set(system, system.initialize, "orientation", own);
                system.trigger(TriggerBlock.BIRTH, child);
            })) {
                var born = sim.at(turned, new Vector3d()).run(0.1).particles(0).getFirst().values().get("orientation");
                var q = new Quaternionf(born[0], born[1], born[2], born[3]);
                near(ctx, "in the world, from a system in " + space, 1, Math.abs(q.dot(expected)), 1e-4);
            }
        }
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(1).start(SetAttributeBlock.Lifetime.class, 100f);
            set(system, system.initialize, "orientation", null);
        })) {
            near(ctx, "none unless told", 1, sim.run(0.05).particles().getFirst().get("orientation", 3), 0);
        }
    }

    private static void noSource(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).space(VFXSpace.WORLD.id()).burst(3).start(SetAttributeBlock.Lifetime.class, 100f).inherit("position");
            var other = new VfxGraphs(graph).burst(1).start(SetAttributeBlock.Position.class, new Vector3f(0, 2, 0));
            other.trigger(TriggerBlock.BIRTH, system);
        })) {
            var particles = sim.at(new Matrix4f().translation(5, 0, 0), new Vector3d()).run(0.1).particles(0);
            ctx.check("with and without one", particles.size() == 4, 4, particles.size());
            near(ctx, "all where the object is", 5, min(particles, p -> p.get("position", 0)), 1e-4);
            near(ctx, "one where it was sent from", 2, max(particles, p -> p.get("position", 1)), 1e-4);
        }
    }

    private static void stretched(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(1).start(SetAttributeBlock.Lifetime.class, 100f).start(SetAttributeBlock.Size.class, 0f)
                    .start(SetAttributeBlock.Position.class, new Vector3f(-0.4f, 0, 0));
            var wall = system.each(CollideShapeBlock.class);
            VFXGraph.setOption(wall, ShapePorts.OPTION, "plane");
            // up becomes along x
            VFXGraph.setInput(wall, ShapePorts.ANGLES, new Vector3f(0, 0, -90));
        })) {
            var particle = sim.at(new Matrix4f().scale(1, 4, 1), new Vector3d()).run(0.05).particles().getFirst();
            near(ctx, "out of the wall, not farther and not less", 0, particle.get("position", 0), 2e-3);
        }
    }

    private static void radius(TestContext ctx) {
        for (var block : List.of(AttractBlock.class, VortexBlock.class)) {
            try (var sim = new VfxSim(graph -> {
                var system = new VfxGraphs(graph).space(VFXSpace.WORLD.id()).start(SetAttributeBlock.Lifetime.class, 100f);
                for (float x : new float[] {1.5f, 2.5f}) {
                    var burst = graph.addContext(SpawnContext.class, 0, 0);
                    VFXGraph.setInput(graph.addBlock(burst, SpawnBurstBlock.class), "count", 1f);
                    graph.flow(burst, system.initialize);
                }
                var place = system.graph.addBlock(system.initialize, PositionShapeBlock.class);
                VFXGraph.setOption(place, ShapePorts.OPTION, "line");
                VFXGraph.setOption(place, "sampling", Sampling.SEQUENCE);
                VFXGraph.setInput(place, "count", 2);
                VFXGraph.setInput(place, "from", new Vector3f(0.75f, 0, 0));
                VFXGraph.setInput(place, "to", new Vector3f(1.75f, 0, 0));
                VFXGraph.setInput(system.each(block), "radius", 1f);
            })) {
                // at 1.5 and 2.5 in the world, with a reach of 2 there
                var particles = sim.at(new Matrix4f().scale(2), new Vector3d()).run(0.05).particles();
                var name = block.getSimpleName();
                ctx.check(name + ": two", particles.size() == 2, 2, particles.size());
                ctx.check(name + ": one within reach", max(particles, p -> length(p, "velocity")) > 1e-3);
                near(ctx, name + ": the other is not", 0, min(particles, p -> length(p, "velocity")), 1e-6);
            }
        }
    }

    private static void rates(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(64).start(SetAttributeBlock.Lifetime.class, 0.2f);
            graph.expose("rate", TypeHandles.FLOAT, 20f, graph.addBlock(system.spawn, SpawnRateBlock.class), "rate");
        })) {
            for (float rate : new float[] {Float.POSITIVE_INFINITY, Float.NaN, -5, 1e30f}) {
                sim.instance.set("rate", rate);
                int alive = sim.run(0.1).particles().size();
                ctx.check("no more than fit at " + rate, alive <= 64, "<= 64", alive);
                if (rate > 0) ctx.check("and as many at " + rate, alive == 64, 64, alive);
            }
            sim.instance.set("rate", 20f);
            sim.run(0.5);
            int alive = sim.particles().size();
            ctx.check("then it goes on as if nothing had been", alive >= 3 && alive <= 5, 4, alive);
        }
    }

    private static void lifetimes(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(5);
            graph.expose("life", TypeHandles.FLOAT, 1f, graph.addBlock(system.initialize, SetAttributeBlock.Lifetime.class), "value");
        })) {
            sim.instance.set("life", Float.NaN);
            ctx.check("they are not there for ever", sim.run(0.1).particles().isEmpty(), 0, sim.particles().size());
        }
    }

    private static void shortLoops(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(4096).burst(1).start(SetAttributeBlock.Lifetime.class, 100f);
            VFXGraph.setOption(system.spawn, SpawnContext.RUNS, SpawnContext.AGAIN);
            VFXGraph.setInput(system.spawn, SpawnContext.DURATION, 0.01f);
        })) {
            int alive = sim.run(1).particles().size();
            ctx.check("a burst in each", Math.abs(alive - 100) <= 1, 100, alive);
        }
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(4096).rate(400).start(SetAttributeBlock.Lifetime.class, 100f);
            VFXGraph.setOption(system.spawn, SpawnContext.RUNS, SpawnContext.SEVERAL);
            VFXGraph.setInput(system.spawn, SpawnContext.DURATION, 0.005f);
            VFXGraph.setInput(system.spawn, SpawnContext.DELAY_AFTER, 0.015f);
            VFXGraph.setInput(system.spawn, SpawnContext.LOOPS, 40);
        })) {
            int alive = sim.run(2).particles().size();
            ctx.check("a quarter of the time, for as many loops", Math.abs(alive - 80) <= 1, 80, alive);
            ctx.check("and then no more", sim.state(0, KernelInterface.FINISHED) == 1);
        }
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(4096).start(SetAttributeBlock.Lifetime.class, 100f);
            VFXGraph.setOption(system.spawn, SpawnContext.RUNS, SpawnContext.AGAIN);
            VFXGraph.setInput(system.spawn, SpawnContext.DURATION, 0.02f);
            var periodic = graph.addBlock(system.spawn, SpawnPeriodicBlock.class);
            VFXGraph.setInput(periodic, "count", 1f);
            VFXGraph.setInput(periodic, "period", 0.005f);
        })) {
            int alive = sim.run(1).particles().size();
            ctx.check("four times in each", Math.abs(alive - 200) <= 2, 200, alive);
        }
    }

    private static void days(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(4096).rate(100).start(SetAttributeBlock.Lifetime.class, 0.01f);
            var beats = graph.addBlock(system.spawn, SpawnPeriodicBlock.class);
            VFXGraph.setInput(beats, "count", 1000f);
            VFXGraph.setInput(beats, "period", 0.7f);
        })) {
            sim.step(1000).run(200_000);
            int before = sim.state(0, KernelInterface.NEXT_ID);
            sim.step(1 / 333.0).run(7);
            int births = sim.state(0, KernelInterface.NEXT_ID) - before;
            ctx.check("as many as at first", Math.abs(births - 10_700) < 3, 10_700, births);
        }
    }

    private static void loopNumber(TestContext ctx) {
        for (int loops : new int[] {0, 4}) {
            try (var sim = new VfxSim(graph -> {
                var system = new VfxGraphs(graph).capacity(4096).start(SetAttributeBlock.Lifetime.class, 100f);
                VFXGraph.setOption(system.spawn, SpawnContext.RUNS, loops == 0 ? SpawnContext.AGAIN : SpawnContext.SEVERAL);
                VFXGraph.setInput(system.spawn, SpawnContext.DURATION, 0.2f);
                if (loops > 0) VFXGraph.setInput(system.spawn, SpawnContext.LOOPS, loops);
                var state = graph.addNode(SpawnStateNode.class, -300, 0);
                graph.connect(state, "loop", graph.addBlock(system.spawn, SpawnBurstBlock.class), "count");
            })) {
                // none in the first, one in the second, ...
                int alive = sim.run(0.79).particles().size();
                ctx.check("as many as the loop says, of " + loops, alive == 6, 6, alive);
                alive = sim.run(1.2).particles().size();
                ctx.check("on and on, unless it ends", alive == (loops == 0 ? 45 : 6), loops == 0 ? 45 : 6, alive);
            }
        }
    }

    private static void shapes(TestContext ctx) {
        for (var shape : VFXShapes.ids()) {
            if (shape.equals("volume")) continue;
            for (float thickness : new float[] {-2, 5}) {
                try (var sim = new VfxSim(graph -> {
                    var system = new VfxGraphs(graph).burst(200).start(SetAttributeBlock.Lifetime.class, 100f);
                    var place = graph.addBlock(system.initialize, PositionShapeBlock.class);
                    VFXGraph.setOption(place, ShapePorts.OPTION, shape);
                    VFXGraph.setInput(place, "thickness", thickness);
                    for (var parameter : VFXShapes.byId(shape).parameters()) {
                        if (parameter.initial() instanceof Float) VFXGraph.setInput(place, parameter.port(), -1f);
                    }
                })) {
                    var particles = sim.run(0.05).particles();
                    long lost = particles.stream().filter(p -> !Double.isFinite(length(p, "position"))).count();
                    ctx.check(shape + " at " + thickness + ": all somewhere", particles.size() == 200 && lost == 0, 0, lost);
                }
            }
        }
    }

    private static void noise(TestContext ctx) {
        for (float roughness : new float[] {-1, 0}) {
            try (var sim = new VfxSim(graph -> {
                var system = new VfxGraphs(graph).burst(50).start(SetAttributeBlock.Lifetime.class, 100f)
                        .startBetween(SetAttributeBlock.Position.class, new Vector3f(-3), new Vector3f(3));
                var noise = graph.addNode(CurlNoiseNode.class, -300, 0);
                VFXGraph.setInput(noise, "octaves", 2);
                VFXGraph.setInput(noise, "roughness", roughness);
                graph.connect(noise, "value", set(system, system.update, "angle", null), "value");
            })) {
                double most = max(sim.run(0.05).particles(), p -> length(p, "angle"));
                ctx.check("a number at " + roughness, most > 0 && most < 100, "0 .. 100", most);
            }
        }
    }

    private static CompiledVFX.Output compile(Consumer<VfxGraphs> with) {
        var graph = new VFXGraph(false);
        with.accept(new VfxGraphs(graph).burst(1));
        var outputs = VFXCompiler.compile(graph).systems().getFirst().outputs();
        if (outputs.size() != 1) throw new IllegalStateException(outputs.size() + " outputs");
        return outputs.getFirst();
    }

    private static void twice(TestContext ctx) {
        ctx.check("is one", compile(system -> system.graph.flow(system.initialize, system.output)).name().isEmpty());
    }

    private static void placing(TestContext ctx) {
        ctx.check("one that changes the colour does not", !compile(system -> system.graph.addBlock(system.output, SetAttributeBlock.Color.class)).places());
        for (var attribute : List.of("position", "size", "scale", "pivot")) {
            ctx.check("one that changes the " + attribute + " does", compile(system -> set(system, system.output, attribute, null)).places());
        }
    }

    private static void leaving(TestContext ctx) {
        for (var lifetime : new float[]{0, 1e6f, 5}) {
            try (var sim = new VfxSim(graph -> {
                var children = graph.system().capacity(500);
                children.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
                children.output(QuadOutputContext.class);
                var system = graph.system().capacity(200).leaves(1);
                system.spawn(SpawnBurstBlock.class).input("count", 200f);
                if (lifetime > 0) system.start(SetAttributeBlock.Lifetime.class).input("value", lifetime);
                system.trigger(TriggerBlock.DEATH, children);
                system.output(QuadOutputContext.class);
            })) {
                int parents = sim.program.compiled().systems().getFirst().capacity() == 200 ? 0 : 1;
                sim.run(3);
                ctx.check(lifetime + ": there while it plays", sim.particles(parents).size() == 200);
                sim.run(0.35, false);
                ctx.check(lifetime + ": and at first after it", sim.particles(parents).size() == 200);
                sim.run(0.35, false);
                int left = sim.particles(parents).size();
                if (lifetime == 5) {
                    ctx.check("who has a lifetime stays", left == 200, 200, left);
                    sim.run(1.2, false);
                    ctx.check("up to the last of it", sim.particles(parents).size() == 200);
                    sim.run(0.2, false);
                    ctx.check("and dies as always", sim.particles(parents).isEmpty() && sim.particles(1 - parents).size() == 200, 200, sim.particles(1 - parents).size());
                } else {
                    ctx.check(lifetime + ": half of them are gone", left > 70 && left < 130, 100, left);
                    sim.run(0.35, false);
                    ctx.check(lifetime + ": all are", sim.particles(parents).isEmpty(), 0, sim.particles(parents).size());
                    ctx.check(lifetime + ": without having died of anything", sim.particles(1 - parents).isEmpty());
                }
            }
        }
        try (var sim = new VfxSim(graph -> {
            var system = graph.system().strips(20, 8).leaves(1);
            system.spawn(SpawnBurstBlock.class).input("count", 20f);
            system.output(QuadOutputContext.class);
        })) {
            int whole = sim.run(1).run(0.7, false).particles().size();
            ctx.check("a strip goes as one", whole > 0 && whole < 160 && whole % 8 == 0, "eights", whole);
        }
    }

    private static void many(TestContext ctx) {
        try (var sim = new VfxSim(graph -> new VfxGraphs(graph).burst(20).rate(100).start(SetAttributeBlock.Lifetime.class, 1f))) {
            var all = new ArrayList<VFXInstance>();
            var pose = new VFXPose(new Matrix4f(), new Vector3d());
            for (int i = 0; i < 150; i++) {
                var instance = new VFXInstance(sim.program);
                instance.reset(i);
                all.add(instance);
            }
            long start = System.nanoTime();
            for (int step = 1; step <= 5; step++) {
                for (var instance : all) instance.advance(step * 0.05, pose, true);
                VFXScheduler.flush();
            }
            ctx.log("150 effects, 5 frames: %.1f ms each".formatted((System.nanoTime() - start) / 5e6));
            int wrong = 0;
            for (var instance : all) {
                if (Math.abs(particles(instance, 0).size() - 45) > 1) wrong++;
            }
            ctx.check("each has its own", wrong == 0, 0, wrong);
            all.forEach(VFXInstance::close);
        }
    }

    private static void state(TestContext ctx) {
        var asked = Map.of("program", GL20C.GL_CURRENT_PROGRAM, "texture unit", GL13C.GL_ACTIVE_TEXTURE, "texture", GL11C.GL_TEXTURE_BINDING_2D,
                "array buffer", GL15C.GL_ARRAY_BUFFER_BINDING, "vertex array", GL30C.GL_VERTEX_ARRAY_BINDING,
                "framebuffer", GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        var before = new HashMap<String, Integer>();
        try (var sim = new VfxSim(graph -> new VfxGraphs(graph).burst(20))) {
            asked.forEach((name, key) -> before.put(name, GL11C.glGetInteger(key)));
            sim.instance.advance(0.05, new VFXPose(new Matrix4f(), new Vector3d()), true);
            VFXScheduler.flush();
            asked.forEach((name, key) -> {
                int now = GL11C.glGetInteger(key);
                ctx.check(name, now == before.get(name), before.get(name), now);
            });
        }
    }
}
