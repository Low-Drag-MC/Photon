package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.NormalizeNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuSort;
import com.lowdragmc.photon.client.gpu.ShaderSource;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.CollideShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.operator.NeighborsNode;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import com.lowdragmc.photon.client.vfx.runtime.VFXHost;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import net.minecraft.world.level.Level;

import static com.lowdragmc.photon.uitest.VfxSim.*;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

/** What only goes wrong where two things meet: several steps in a frame, a stage and an update, a reload and a pause. */
@LDLRegisterClient(name = "vfx_corners", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxCornersScenario implements UIScenario {
    @Override
    public void define(ScenarioBuilder s) {
        s.step("an end between two looks", VfxCornersScenario::over)
                .step("a moving origin under a stage of several rounds", VfxCornersScenario::shifted)
                .step("a death in another round than its trigger", VfxCornersScenario::deaths)
                .step("a trigger that is gone over several times", VfxCornersScenario::rounds)
                .step("a contact in a stage", VfxCornersScenario::contact)
                .step("away, in a turned object", VfxCornersScenario::away)
                .step("two events for the same births", VfxCornersScenario::events)
                .step("a long prewarm", VfxCornersScenario::prewarm)
                .step("scaled down to nothing", VfxCornersScenario::nothing)
                .step("one effect that fails", VfxCornersScenario::failing)
                .step("one whose smoke fails", VfxCornersScenario::failingSmoke)
                .step("a command that fails", VfxCornersScenario::command)
                .step("a sort over a reload", VfxCornersScenario::reload)
                .step("the direction of nothing", VfxCornersScenario::unit)
                .step("values of other types", VfxCornersScenario::types);
        origins(s);
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static void over(TestContext ctx) {
        try (var sim = new VfxSim(graph -> new VfxGraphs(graph).burst(3).start(SetAttributeBlock.Lifetime.class, 0.2f))) {
            sim.run(0.1);
            ctx.check("not yet", !sim.instance.isOver());
            // two steps in each, so that none ends with a step whose number is a multiple of four
            for (int i = 0; i < 20; i++) sim.run(0.1, false);
            org.lwjgl.opengl.GL11C.glFinish();
            sim.run(0.1, false);
            ctx.check("it is known to be over", sim.instance.isOver());
        }
    }

    /** One that cannot be saved would only be missed after it was. */
    private static void types(TestContext ctx) {
        var graph = new VFXGraph(false);
        var system = new VfxGraphs(graph);
        var size = graph.addBlock(system.initialize, SetAttributeBlock.Size.class);
        var color = graph.addBlock(system.initialize, SetAttributeBlock.Color.class);
        refused(ctx, "a number", () -> VFXGraph.setInput(size, "value", true));
        refused(ctx, "a setting", () -> VFXGraph.setOption(system.initialize, InitializeContext.CAPACITY, "many"));
        refused(ctx, "a variable", () -> graph.expose("tint", TypeHandles.COLOR, new HDRColor(1, 0, 0, 1, 1), color, "value"));
        refused(ctx, "a wire", () -> graph.expose("size", TypeHandles.FLOAT, 1f, size, "size"));
        graph.expose("size", TypeHandles.FLOAT, 2, size, "value");
        ctx.check("a whole number is one", graph.graphModel.getGraphVariableModels().getLast().getInitializationModel().getValue() instanceof Float);
    }

    private static void refused(TestContext ctx, String what, Runnable set) {
        try {
            set.run();
            ctx.check(what, false, "refused", "taken");
        } catch (IllegalArgumentException e) {
            ctx.check(what, true, "refused", e.getMessage());
        }
    }

    private static void unit(TestContext ctx) {
        for (float x : new float[]{0, 3}) {
            try (var sim = new VfxSim(graph -> {
                var system = new VfxGraphs(graph).burst(1).start(SetAttributeBlock.Lifetime.class, 100f);
                var normalize = graph.addNode(NormalizeNode.class, 0, 0);
                VFXGraph.setInput(normalize, "v", new Vector3f(x, 0, 0));
                graph.connect(normalize, "out", graph.addBlock(system.initialize, SetAttributeBlock.Position.class), "value");
            })) {
                sim.run(0.1);
                near(ctx, "that of " + x, Math.signum(x), sim.particles().getFirst().get("position"), 1e-5);
            }
        }
    }

    private static void shifted(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var spawn = graph.addContext(SpawnContext.class, 0, 0);
            VFXGraph.setInput(graph.addBlock(spawn, SpawnBurstBlock.class), "count", 4f);
            var initialize = graph.addContext(InitializeContext.class, 0, 0);
            VFXGraph.setOption(initialize, InitializeContext.SPACE, VFXSpace.WORLD.id());
            VFXGraph.setInput(graph.addBlock(initialize, SetAttributeBlock.Position.class), "value", new Vector3f(1, 0, 0));
            var stage = graph.addContext(SimulationStageContext.class, 0, 0);
            VFXGraph.setOption(stage, SimulationStageContext.ITERATIONS, 8);
            ContextNodeModel output = graph.addContext(QuadOutputContext.class, 0, 0);
            graph.flow(spawn, initialize);
            graph.flow(initialize, stage);
            graph.flow(stage, output);
        })) {
            sim.at(new Matrix4f(), new Vector3d(1000, 0, 0)).run(0.05);
            sim.at(new Matrix4f(), new Vector3d(1064, 0, 0)).run(0.1);
            near(ctx, "moved along once", 1 - 64, sim.particles().getFirst().get("position"), 1e-3);
        }
    }

    private static void deaths(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(8).start(SetAttributeBlock.Lifetime.class, 100f)
                    .start(SetAttributeBlock.Position.class, new Vector3f(5, 0, 0));
            VFXGraph.setInput(system.trigger(TriggerBlock.DEATH, child(graph).inherit("position")), "count", 2);
            var stage = system.stage(3);
            VFXGraph.setInput(graph.addBlock(stage, SetAttributeBlock.Position.class), "value", new Vector3f(6, 0, 0));
            VFXGraph.setInput(graph.addBlock(stage, KillBlock.class), "condition", true);
        })) {
            sim.run(0.2);
            ctx.check("all gone", sim.particles(0).isEmpty(), 0, sim.particles(0).size());
            var born = sim.particles(1);
            ctx.check("each set off its two, once", born.size() == 16, 16, born.size());
            near(ctx, "where it ended", 6, mean(born, p -> p.get("position")), 1e-3);
        }
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(8).start(SetAttributeBlock.Lifetime.class, 0.1f);
            var block = graph.addBlock(system.stage(2), TriggerBlock.class);
            graph.connect(block, TriggerBlock.EVENT, child(graph).initialize, VFXContext.FLOW_IN);
        })) {
            sim.run(0.3);
            ctx.check("the other way round", sim.particles(1).size() == 8, 8, sim.particles(1).size());
        }
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(8).start(SetAttributeBlock.Lifetime.class, 100f);
            VFXGraph.setInput(graph.addBlock(system.initialize, KillBlock.class), "condition", true);
            system.trigger(TriggerBlock.DEATH, child(graph));
            system.stage(2);
        })) {
            sim.run(0.2);
            ctx.check("one that never was does not die", sim.particles(1).isEmpty(), 0, sim.particles(1).size());
        }
    }

    private static void rounds(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(4).start(SetAttributeBlock.Lifetime.class, 100f);
            var block = graph.addBlock(system.stage(5), TriggerBlock.class);
            VFXGraph.setOption(block, TriggerBlock.WHEN, TriggerBlock.ALWAYS);
            graph.connect(block, TriggerBlock.EVENT, child(graph).initialize, VFXContext.FLOW_IN);
            // not the last: another way through the compiler
            system.stage(2);
        })) {
            sim.run(0.15);
            ctx.check("once a step", sim.particles(1).size() == 12, 12, sim.particles(1).size());
        }
    }

    private static void contact(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(1).start(SetAttributeBlock.Lifetime.class, 100f).start(SetAttributeBlock.Size.class, 0f)
                    .start(SetAttributeBlock.Position.class, new Vector3f(0, 1.3f, 0)).start(SetAttributeBlock.Velocity.class, new Vector3f(0, -10, 0));
            var floor = graph.addBlock(system.stage(2), CollideShapeBlock.class);
            VFXGraph.setOption(floor, ShapePorts.OPTION, "plane");
            VFXGraph.setInput(floor, "bounce", 0.5f);
        })) {
            var particle = sim.run(0.1).particles().getFirst();
            near(ctx, "not before it is there", 0.3, particle.get("position", 1), 1e-3);
            near(ctx, "at full speed", -10, particle.get("velocity", 1), 1e-3);
            particle = sim.run(0.05).particles().getFirst();
            near(ctx, "then on the floor", 0, particle.get("position", 1), 2e-3);
            near(ctx, "and on its way back", 5, particle.get("velocity", 1), 1e-2);
        }
    }

    private static void away(TestContext ctx) {
        for (var space : VFXSpace.values()) {
            try (var sim = new VfxSim(graph -> {
                var system = new VfxGraphs(graph).space(VFXSpace.WORLD.id()).burst(2).start(SetAttributeBlock.Lifetime.class, 100f);
                var place = graph.addBlock(system.initialize, SetAttributeBlock.Position.class);
                VFXGraph.setOption(place, SetAttributeBlock.RANDOM, SetAttributeBlock.PER_COMPONENT);
                VFXGraph.setInput(place, "a", new Vector3f(-0.2f, 0, 0));
                VFXGraph.setInput(place, "b", new Vector3f(0.2f, 0, 0));
                var node = graph.addNode(NeighborsNode.class, 0, 0);
                VFXGraph.setOption(node, NeighborsNode.SPACE, space.id());
                VFXGraph.setInput(node, NeighborsNode.RADIUS, 5f);
                var push = system.each(SetAttributeBlock.Velocity.class);
                VFXGraph.setOption(push, "space", space.id());
                graph.connect(node, "away", push, "value");
            })) {
                var two = sim.at(new Matrix4f().rotateY((float) Math.PI / 2), new Vector3d()).run(0.1).particles();
                var a = two.getFirst();
                var b = two.getLast();
                var way = new Vector3f(a.get("position", 0) - b.get("position", 0), 0, a.get("position", 2) - b.get("position", 2)).normalize();
                var push = new Vector3f(a.get("velocity", 0), a.get("velocity", 1), a.get("velocity", 2)).normalize();
                near(ctx, "apart, in " + space, 1, way.dot(push), 1e-2);
            }
        }
    }

    private static void events(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = child(graph);
            for (var name : List.of("a", "b")) {
                var event = graph.addContext(EventContext.class, 0, 0);
                VFXGraph.setOption(event, EventContext.NAME, name);
                graph.flow(event, system.initialize);
            }
        })) {
            sim.run(0.05);
            sim.instance.send("a", 3, null, Map.of());
            for (int i = 0; i < 40; i++) sim.instance.send("b", 1, null, Map.of());
            sim.run(0.05);
            ctx.check("those of both", sim.particles().size() == 43, 43, sim.particles().size());
        }
    }

    private static void prewarm(TestContext ctx) {
        try (var sim = new VfxSim(graph -> new VfxGraphs(graph).capacity(256).rate(10).start(SetAttributeBlock.Lifetime.class, 100f))) {
            sim.instance.setStepRate(240);
            var pose = new VFXPose(new Matrix4f(), new Vector3d());
            for (int i = 0; i < 15; i++) {
                sim.instance.advance(10, pose, true);
                VFXScheduler.flush();
            }
            near(ctx, "all of it", 10, sim.instance.clock(), 0.01);
            ctx.check("with everything it brings", Math.abs(sim.particles().size() - 100) <= 1, 100, sim.particles().size());
        }
    }

    private static void failing(TestContext ctx) {
        try (var bad = new VfxSim(graph -> new VfxGraphs(graph).burst(5)); var good = new VfxSim(graph -> new VfxGraphs(graph).burst(5))) {
            var pose = new VFXPose(new Matrix4f(), new Vector3d());
            bad.instance.advance(0.05, pose, true);
            good.instance.advance(0.05, pose, true);
            var failed = new ArrayList<String>();
            VFXScheduler.afterSteps(new VFXScheduler.FrameWork() {
                @Override
                public VFXInstance instance() {
                    return bad.instance;
                }

                @Override
                public void record(CommandList commands, VFXScheduler.Recorder recorder) {
                    throw new IllegalStateException("this is a test");
                }

                @Override
                public void failed() {
                    failed.add("told");
                }
            });
            VFXScheduler.flush();
            ctx.check("the work hears of it", failed.size() == 1, 1, failed.size());
            ctx.check("the effect is over", bad.instance.isOver());
            ctx.check("the other is not", !good.instance.isOver() && good.particles().size() == 5, 5, good.particles().size());
            bad.instance.reset(1);
            bad.instance.advance(0.05, pose, true);
            VFXScheduler.flush();
            ctx.check("it may try again", bad.particles().size() == 5, 5, bad.particles().size());
        }
    }

    /** Somewhere between the first and the last thing its gas needs in a step. */
    private static void failingSmoke(TestContext ctx) {
        var fails = new boolean[1];
        var host = new VFXHost() {
            @Override
            public Level level() {
                return ctx.level();
            }

            @Override
            public Iterable<? extends IFXObject> objects() {
                if (fails[0]) throw new IllegalStateException("this is a test");
                return List.of();
            }
        };
        try (var bad = new VfxSim(graph -> VfxSmokeScenario.set(VfxSmokeScenario.calm(graph), SmokeOutputContext.BODIES, true)).in(host, new Vector3d(0, 100, 0));
             var good = new VfxSim(VfxSmokeScenario::calm)) {
            bad.run(0.1);
            ctx.check("it goes", !bad.instance.isOver());
            fails[0] = true;
            bad.instance.advance(0.2, new VFXPose(new Matrix4f(), new Vector3d(0, 100, 0)), true);
            good.instance.advance(0.2, new VFXPose(new Matrix4f(), new Vector3d()), true);
            VFXScheduler.flush();
            ctx.check("the effect is over", bad.instance.isOver());
            ctx.check("the other is not", !good.instance.isOver() && new VfxSmokeScenario.Cells(VfxSmokeScenario.grid(good).smoke()).sum(3) > 0);
        }
    }

    private static void nothing(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(8).start(SetAttributeBlock.Lifetime.class, 100f);
            system.each(GravityBlock.class);
        })) {
            for (var scale : new Vector3f[]{new Vector3f(), new Vector3f(1, 0, 1), new Vector3f(1e-12f)}) {
                sim.instance.reset(1);
                sim.at(new Matrix4f().scale(scale), new Vector3d()).run(0.2);
                sim.at(new Matrix4f(), new Vector3d()).run(0.3);
                var all = sim.particles();
                ctx.check("still there after a scale of " + scale, all.size() == 8 && all.stream().allMatch(p -> Float.isFinite(p.get("position", 1)) && Float.isFinite(p.get("velocity", 1))
                        && Math.abs(p.get("position", 1)) < 20), 8, all.stream().map(p -> p.get("position", 1)).toList());
            }
        }
    }

    private static void command(TestContext ctx) {
        var device = GpuDevice.get();
        try (var buffer = device.createBuffer("test", 16)) {
            var closed = device.createPipeline("test", ShaderSource.kernel(Photon.id("vfx_reset"), "PV_CAPACITY 1u", "PV_WORDS 1u"));
            closed.close();
            var commands = new CommandList(device);
            commands.kernel(closed).storage(0, buffer.all(), GpuAccess.WRITE).dispatch(1);
            commands.fill(buffer.all(), 7);
            device.submit(commands);
            ctx.check("those after it run", read(buffer).getInt(8) == 7, 7, read(buffer).getInt(8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Two words for each: what to sort by, and which one it is. */
    private static void reload(TestContext ctx) {
        var device = GpuDevice.get();
        try (var buffer = device.createBuffer("test", 16 + 64 * 8)) {
            var items = GpuSort.Items.PAIRS;
            var job = GpuSort.get(device).job(buffer.all(), 64, items);
            GpuSort.reload();
            var commands = new CommandList(device);
            var data = java.nio.ByteBuffer.allocateDirect((int) buffer.size()).order(java.nio.ByteOrder.nativeOrder());
            data.putInt(0, 64);
            for (int i = 0; i < 64; i++) data.putFloat(16 + i * 8, 64 - i).putInt(20 + i * 8, i);
            commands.upload(buffer.all(), data);
            GpuSort.get(device).record(commands, List.of(job));
            device.submit(commands);
            var sorted = read(buffer);
            var keys = new ArrayList<Integer>();
            for (int i = 0; i < 64; i++) keys.add(sorted.getInt(20 + i * 8));
            boolean falls = true, rises = true;
            for (int i = 1; i < 64; i++) {
                falls &= keys.get(i) < keys.get(i - 1);
                rises &= keys.get(i) > keys.get(i - 1);
            }
            ctx.check("in order, one way or the other", falls || rises, "sorted", keys);
            ctx.check("and not as they came", falls, "turned round", keys);
            job.close();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Steps from two origins in one frame, each with something to tell. */
    private static void origins(ScenarioBuilder s) {
        s.step("events from before the origin moved", ctx -> {
            var events = new ArrayList<VFXEvent>();
            ctx.put("events", events);
            var sim = new VfxSim(graph -> {
                var system = new VfxGraphs(graph).burst(1).start(SetAttributeBlock.Lifetime.class, 100f);
                var out = graph.addContext(OutputEventContext.class, 0, 0);
                var block = system.each(TriggerBlock.class);
                VFXGraph.setOption(block, TriggerBlock.WHEN, TriggerBlock.ALWAYS);
                graph.connect(block, TriggerBlock.EVENT, out, VFXContext.FLOW_IN);
            });
            ctx.put("sim", sim);
            sim.instance.listen("OnOutput", events::add);
            sim.instance.advance(0.05, new VFXPose(new Matrix4f(), new Vector3d(1000, 0, 0)), true);
            sim.instance.advance(0.1, new VFXPose(new Matrix4f(), new Vector3d(1064, 0, 0)), true);
            VFXScheduler.flush();
        });
        s.waitUntil("their report is in", ctx -> {
            ctx.<VfxSim>get("sim").instance.advance(ctx.<VfxSim>get("sim").instance.clock() + 0.05, new VFXPose(new Matrix4f(), new Vector3d(1064, 0, 0)), true);
            VFXScheduler.flush();
            return ctx.<List<VFXEvent>>get("events").size() >= 2;
        });
        s.step("each where it happened", ctx -> {
            var events = ctx.<List<VFXEvent>>get("events");
            near(ctx, "the first", 1000, events.getFirst().position().x, 1e-3);
            near(ctx, "the second", 1064, events.get(1).position().x, 1e-3);
            ctx.<VfxSim>get("sim").close();
        });
    }

    private static VfxGraphs child(VFXGraph graph) {
        return new VfxGraphs(graph).capacity(2048).start(SetAttributeBlock.Lifetime.class, 100f);
    }
}
