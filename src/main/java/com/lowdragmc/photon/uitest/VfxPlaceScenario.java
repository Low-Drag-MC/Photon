package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.input.basic.Vec3Node;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AttractBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ObjectNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RepeatNode;
import java.util.List;
import java.util.function.Consumer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** Emitters that stand elsewhere than their object, turned another way. */
@LDLRegisterClient(name = "vfx_place", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxPlaceScenario implements UIScenario {
    private static final Vector3f PLACE = new Vector3f(1, 2, 3), TURNED = new Vector3f(20, 90, -35);
    /** Where the object is, for those in the world. */
    private static final Matrix4f OBJECT = new Matrix4f().translation(4, 0, -2).rotateY(0.7f).scale(2);
    private static final Vector3d FAR = new Vector3d(100_000, 80, -200_000);

    @Override
    public void define(ScenarioBuilder s) {
        s.step("born there", VfxPlaceScenario::born)
                .step("what modules are given", VfxPlaceScenario::given)
                .step("what is asked", VfxPlaceScenario::asked)
                .step("others", VfxPlaceScenario::others)
                .step("one that moves", VfxPlaceScenario::moves)
                .step("set off by another", VfxPlaceScenario::triggered)
                .step("meshes", VfxPlaceScenario::meshes)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static VFXSystemBuilder one(VFXGraph graph) {
        var system = graph.system().capacity(8).at(PLACE, TURNED);
        system.spawn(SpawnBurstBlock.class).input("count", 1f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
        return system;
    }

    private static Vector3f there(Vector3f own) {
        return own.rotate(turn(), new Vector3f()).add(PLACE);
    }

    private static Quaternionf turn() {
        return new Quaternionf().rotationYXZ((float) Math.toRadians(TURNED.y), (float) Math.toRadians(TURNED.x), (float) Math.toRadians(TURNED.z));
    }

    /** In both spaces, and from where the first particle is expected to be, as the object sees it. */
    private static void each(TestContext ctx, String what, String attribute, boolean isPlace, Vector3f expected, Consumer<VFXSystemBuilder> more) {
        for (var world : List.of(false, true)) {
            try (var sim = VfxSim.keeping(graph -> {
                var system = one(graph);
                if (world) system.world();
                more.accept(system);
                system.output(QuadOutputContext.class);
            })) {
                sim.at(OBJECT, FAR).run(VfxSim.STEP);
                var value = value(sim, 0, attribute);
                var wanted = !world ? expected : isPlace ? OBJECT.transformPosition(expected, new Vector3f()) : OBJECT.transformDirection(expected, new Vector3f());
                near(ctx, what + (world ? " in the world" : ""), wanted, value);
            }
        }
    }

    private static Vector3f value(VfxSim sim, int system, String attribute) {
        var p = sim.particles(system).getFirst();
        return new Vector3f(p.get(attribute, 0), p.get(attribute, 1), p.get(attribute, 2));
    }

    private static void near(TestContext ctx, String what, Vector3f expected, Vector3f actual) {
        ctx.check(what, expected.distance(actual) < 2e-3f, expected, actual);
    }

    // ------------------------------------------------------------------------------------------

    private static void born(TestContext ctx) {
        each(ctx, "without a module", "position", true, PLACE, system -> system.start(SetAttributeBlock.Size.class).input("value", 1f));
    }

    private static void given(TestContext ctx) {
        var own = new Vector3f(0.5f, -1, 2);
        each(ctx, "a position", "position", true, there(own), system -> system.start(SetAttributeBlock.Position.class).input("value", own));
        each(ctx, "a velocity", "velocity", false, own.rotate(turn(), new Vector3f()), system -> system.start(SetAttributeBlock.Velocity.class).input("value", own));
        each(ctx, "a position in an output's way", "position", true, there(own), system -> {
            system.update(SetAttributeBlock.Position.class).input("value", own);
        });
        // it is pulled to where the emitter is, not to where the object is
        for (var world : List.of(false, true)) {
            try (var sim = new VfxSim(graph -> {
                var system = one(graph);
                if (world) system.world();
                system.start(SetAttributeBlock.Position.class).input("value", own);
                system.update(AttractBlock.class).input("strength", 5f);
                system.output(QuadOutputContext.class);
            })) {
                sim.run(0.2);
                var way = value(sim, 0, "velocity").normalize();
                near(ctx, "pulled home" + (world ? " in the world" : ""), own.rotate(turn(), new Vector3f()).negate().normalize(), way);
            }
        }
    }

    private static void store(VFXSystemBuilder system, VFXSystemBuilder.Node node, String port, String attribute) {
        // in the world, so that nothing is turned again
        system.graph().connect(node.model(), port, system.update(SetAttributeBlock.Any.class).option("attribute", attribute).model(), "value");
    }

    private static void asked(TestContext ctx) {
        var own = new Vector3f(0.5f, -1, 2);
        for (var world : List.of(false, true)) {
            try (var sim = VfxSim.keeping(graph -> {
                var system = one(graph);
                if (world) system.world();
                system.start(SetAttributeBlock.Position.class).input("value", own);
                store(system, graph.node(GetAttributeNode.class).option("attribute", "position").option(VFXBlock.SPACE, VFXSpace.LOCAL.id()), "value", "scale");
                store(system, graph.node(ObjectNode.class).option(VFXBlock.SPACE, VFXSpace.LOCAL.id()), "position", "angle");
                system.output(QuadOutputContext.class);
            })) {
                sim.at(OBJECT, FAR).run(VfxSim.STEP);
                near(ctx, "its own place" + (world ? " in the world" : ""), own, value(sim, 0, "scale"));
                near(ctx, "the object's" + (world ? " in the world" : ""), PLACE.negate(new Vector3f()).rotate(turn().conjugate()), value(sim, 0, "angle"));
            }
        }
    }

    /** What another one keeps is counted from the object by both. */
    private static void others(TestContext ctx) {
        for (var world : List.of(false, true)) {
            try (var sim = VfxSim.keeping(graph -> {
                var there = graph.system().capacity(8).named("there").at(new Vector3f(-5, 1, 0), new Vector3f());
                there.spawn(SpawnBurstBlock.class).input("count", 1f);
                there.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
                there.output(QuadOutputContext.class);
                var system = one(graph);
                if (world) system.world();
                var other = graph.node(OtherParticleNode.class).option("system", "there").option("attribute", "position").option(VFXBlock.SPACE, VFXSpace.LOCAL.id());
                graph.connect(other.model(), "value", system.update(SetAttributeBlock.Position.class).model(), "value");
                system.output(QuadOutputContext.class);
            })) {
                sim.at(OBJECT, FAR).run(VfxSim.STEP * 3);
                near(ctx, "at the other's place" + (world ? " in the world" : ""), world ? OBJECT.transformPosition(new Vector3f(-5, 1, 0)) : new Vector3f(-5, 1, 0), value(sim, 1, "position"));
            }
        }
    }

    private static void moves(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            var system = one(graph);
            var time = graph.node(RepeatNode.class).option(RepeatNode.MODE, RepeatNode.ONCE).input("length", 1f);
            var place = graph.node(Vec3Node.class);
            graph.connect(time.model(), "share", place.model(), "x");
            graph.connect(place.model(), "out", graph.graphModel.getNodeModels().stream().filter(node -> VFXGraph.nodeOf(node) instanceof InitializeContext)
                    .map(NodeModel.class::cast).findFirst().orElseThrow(), InitializeContext.PLACE);
            system.update(SetAttributeBlock.Position.class).input("value", new Vector3f());
            system.output(QuadOutputContext.class);
        })) {
            near(ctx, "half way", new Vector3f(0.5f, 0, 0), value(sim.run(0.5), 0, "position"));
            near(ctx, "there", new Vector3f(1, 0, 0), value(sim.run(0.7), 0, "position"));
        }
    }

    private static void triggered(TestContext ctx) {
        for (var world : List.of(false, true)) {
            try (var sim = VfxSim.keeping(graph -> {
                var first = one(graph);
                if (world) first.world();
                first.output(QuadOutputContext.class);
                var second = graph.system().capacity(8).at(new Vector3f(0, -3, 0), new Vector3f());
                if (world) second.world();
                second.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
                second.start(SetAttributeBlock.Size.class).input("value", 1f);
                second.output(QuadOutputContext.class);
                var third = graph.system().capacity(8).at(new Vector3f(0, -3, 0), new Vector3f());
                third.inherit("position");
                third.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
                third.output(QuadOutputContext.class);
                first.trigger(TriggerBlock.BIRTH, second).input("count", 1f);
                first.trigger(TriggerBlock.BIRTH, third).input("count", 1f);
            })) {
                sim.run(VfxSim.STEP * 3);
                near(ctx, "where it stands itself" + (world ? " in the world" : ""), new Vector3f(0, -3, 0), value(sim, 1, "position"));
                near(ctx, "where the other one is" + (world ? " in the world" : ""), PLACE, value(sim, 2, "position"));
            }
        }
    }

    private static void meshes(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> one(graph).output(MeshOutputContext.class))) {
            sim.run(VfxSim.STEP);
            var p = sim.particles().getFirst();
            var turn = new Quaternionf(p.get("orientation", 0), p.get("orientation", 1), p.get("orientation", 2), p.get("orientation", 3));
            near(ctx, "stand as the emitter does", new Vector3f(1, 2, 3).rotate(turn()), new Vector3f(1, 2, 3).rotate(turn));
        }
        try (var sim = VfxSim.keeping(graph -> one(graph).output(QuadOutputContext.class))) {
            ctx.check("what faces the camera goes on doing so", !sim.run(VfxSim.STEP).particles().getFirst().values().containsKey("orientation"));
        }
    }
}
