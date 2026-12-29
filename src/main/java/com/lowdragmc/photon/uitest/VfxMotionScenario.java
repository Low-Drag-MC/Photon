package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.AddNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.vfx.compiler.OutputGlsl;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Contact;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.FollowTrailBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FunnelBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.JetBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.RepeatAroundBlock;
import com.lowdragmc.photon.client.vfx.graph.block.RollBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShadeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShowBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpiralBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StayOnBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TakeAlongBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CellNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ChanceNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ChangeSpaceNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NoiseNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OrderNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ShapeDistanceNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShape;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import static com.lowdragmc.photon.uitest.VfxSim.max;
import static com.lowdragmc.photon.uitest.VfxSim.mean;
import static com.lowdragmc.photon.uitest.VfxSim.min;

/** Turning, going round, holding on and letting go, one after the other: against what they should do, at any frame rate. */
@LDLRegisterClient(name = "vfx_motion", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxMotionScenario implements UIScenario {
    private static final double[] STEPS = {VfxSim.STEP, 1 / 120.0};

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no error so far", ctx -> VfxTest.glError())
                .step("spins", VfxMotionScenario::spins)
                .step("comes to lie", VfxMotionScenario::settles)
                .step("rolls", VfxMotionScenario::rolls)
                .step("faces anywhere", VfxMotionScenario::orients)
                .step("winds along its way", VfxMotionScenario::spirals)
                .step("goes up a funnel", VfxMotionScenario::funnels)
                .step("spreads over what a jet hits", VfxMotionScenario::jets)
                .step("is taken along", VfxMotionScenario::takesAlong)
                .step("stays on a surface", VfxMotionScenario::stays)
                .step("lets go when it is told to", VfxMotionScenario::released)
                .step("several to a texel", VfxMotionScenario::shares)
                .step("one after the other", VfxMotionScenario::orders)
                .step("some of them", VfxMotionScenario::chances)
                .step("lines on the ground", VfxMotionScenario::figures)
                .step("again all around", VfxMotionScenario::repeats)
                .step("follows a trail", VfxMotionScenario::follows)
                .frames(3)
                .step("where the camera sees it", VfxMotionScenario::seen)
                .step("cracks", VfxMotionScenario::cracks)
                .step("light and shade", VfxMotionScenario::shades)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
        for (var which : List.of(ShowBlock.CONDITION, ShowBlock.HELD, ShowBlock.RELEASED)) shown(s, which);
        s.server("build the site", sc -> {
                    var level = sc.level();
                    var origin = LightSite.claim(sc.player()).above(40);
                    ORIGIN.set(origin);
                    for (var pos : BlockPos.betweenClosed(origin.offset(-8, -2, -8), origin.offset(8, 8, 8))) {
                        level.setBlock(pos, (pos.getY() <= origin.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    var stand = EntityType.ARMOR_STAND.create(level);
                    if (stand == null) throw new IllegalStateException("No armor stand");
                    stand.moveTo(origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 0.5, 0, 0);
                    stand.setNoGravity(true);
                    level.addFreshEntity(stand);
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    sc.player().teleportTo(level, origin.getX() + 0.5, origin.getY() + 6, origin.getZ() - 6.5, 0, 25);
                })
                .serverTicks(20)
                .timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null && ctx.level().getBlockState(ORIGIN.get().offset(8, 0, 8)).is(Blocks.STONE) && stand(ctx) != null)
                .step("a jet at the ground", VfxMotionScenario::downwash)
                .step("someone walks by", VfxMotionScenario::walkedBy)
                .step("falls down and lies", VfxMotionScenario::fallen)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> VfxTest.clean())
                .server("put the player back", sc -> {
                    var origin = ORIGIN.get();
                    sc.level().getEntitiesOfClass(ArmorStand.class, new AABB(origin).inflate(24)).forEach(ArmorStand::discard);
                    for (var pos : BlockPos.betweenClosed(origin.offset(-8, -2, -8), origin.offset(8, 8, 8))) {
                        sc.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    LightSite.release(sc.player());
                });
    }

    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();

    // ---- helpers -----------------------------------------------------------------------------

    private static VfxSim sim(float count, Consumer<VFXSystemBuilder> with) {
        return VfxSim.keeping(graph -> {
            var system = graph.system().capacity(8192);
            if (count > 0) system.spawn(SpawnBurstBlock.class).input("count", count);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            with.accept(system);
            system.output(QuadOutputContext.class);
        });
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Node block, String name, String type) {
        return block.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, type);
    }

    private static void keep(VFXSystemBuilder system, VFXSystemBuilder.Node node, String port, String type) {
        system.graph().connect(node.model(), port, own(system.update(SetAttributeBlock.Any.class), port, type).model(), "value");
    }

    /** What the particle has when it is born. */
    private static void keepAtBirth(VFXSystemBuilder system, VFXSystemBuilder.Node node, String port, String type) {
        system.graph().connect(node.model(), port, own(system.start(SetAttributeBlock.Any.class), port, type).model(), "value");
    }

    private static VFXSystemBuilder.Node position(VFXGraph graph) {
        return graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "position");
    }

    private static Vector3f vector(Particle p, String attribute) {
        return new Vector3f(p.get(attribute, 0), p.get(attribute, 1), p.get(attribute, 2));
    }

    private static Quaternionf turn(Particle p) {
        return new Quaternionf(p.get("orientation", 0), p.get("orientation", 1), p.get("orientation", 2), p.get("orientation", 3));
    }

    /** Degrees between two turns. */
    private static double apart(Quaternionf a, Quaternionf b) {
        double w = Math.abs(a.x * (double) b.x + a.y * (double) b.y + a.z * (double) b.z + a.w * (double) b.w);
        return Math.toDegrees(2 * Math.acos(Math.min(1, w)));
    }

    private static void near(TestContext ctx, String what, double expected, double got, double off) {
        ctx.check(what, Math.abs(expected - got) <= off, expected, got);
    }

    private static boolean sound(List<Particle> particles) {
        return particles.stream().allMatch(p -> p.values().values().stream().allMatch(value -> {
            for (float c : value) if (!Float.isFinite(c)) return false;
            return true;
        }));
    }

    private static String at(double step) {
        return " (" + Math.round(1 / step) + " steps a second)";
    }

    private static final Matrix4f TILTED = new Matrix4f().translate(3, 1, -2).rotateXYZ(0.4f, 1.1f, -0.3f);

    // ---- turning -----------------------------------------------------------------------------

    private static void spins(TestContext ctx) {
        for (var step : STEPS) {
            for (var space : VFXSpace.values()) {
                // born at any time within a step: all have turned for as long as they are old
                try (var sim = sim(0, system -> {
                    if (space == VFXSpace.WORLD) system.world();
                    system.spawn(SpawnRateBlock.class).input("rate", 130f);
                    system.update(SpinBlock.class).option(SpinBlock.ABOUT, SpinBlock.AXIS).input("axis", new Vector3f(0, 2, 0)).input("min", 100f).input("max", 100f);
                }).step(step).at(TILTED, new Vector3d(1e6, 70, -2e6))) {
                    var particles = sim.run(1).particles();
                    var axis = space == VFXSpace.WORLD ? TILTED.transformDirection(new Vector3f(0, 1, 0)) : new Vector3f(0, 1, 0);
                    near(ctx, "turned for its age, " + space + at(step), 0, max(particles, p -> apart(turn(p),
                            new Quaternionf().rotationAxis((float) Math.toRadians(100 * p.get("age")), axis))), 0.3);
                }
            }
            try (var sim = sim(1, system -> {
                system.update(SpinBlock.class).option(SpinBlock.ABOUT, SpinBlock.AXIS).input("min", 300f).input("max", 300f).input("airDrag", 2f);
            }).step(step)) {
                near(ctx, "slows down in the air" + at(step), 150 * (1 - Math.exp(-2)), apart(turn(sim.run(1).particles().getFirst()), new Quaternionf()), 0.3);
            }
        }
        try (var sim = sim(500, system -> {
            system.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.RANDOM);
            system.update(GravityBlock.class);
            system.update(SpinBlock.class).option(SpinBlock.ABOUT, SpinBlock.FLIGHT);
        })) {
            var particles = sim.run(0.6).particles();
            near(ctx, "about the way it flies", 0, max(particles, p -> Math.toDegrees(vector(p, "spin").angle(vector(p, "velocity")))), 0.1);
            ctx.check("as fast as asked", min(particles, p -> VfxSim.length(p, "spin")) >= 180 && max(particles, p -> VfxSim.length(p, "spin")) <= 720.01
                    && max(particles, p -> VfxSim.length(p, "spin")) > 650);
        }
        try (var sim = sim(500, system -> {
            system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(3, 1, 0));
            system.update(SpinBlock.class).option(SpinBlock.ABOUT, SpinBlock.OVER);
        })) {
            near(ctx, "head over heels", 0, max(sim.run(0.3).particles(), p -> Math.toDegrees(vector(p, "spin").angle(new Vector3f(0, 0, -1)))), 0.1);
        }
        try (var sim = sim(500, system -> system.update(SpinBlock.class))) {
            var particles = sim.run(0.3).particles();
            near(ctx, "any axis", 0, new Vector3f((float) mean(particles, p -> vector(p, "spin").normalize().x), (float) mean(particles, p -> vector(p, "spin").normalize().y),
                    (float) mean(particles, p -> vector(p, "spin").normalize().z)).length(), 0.12);
            ctx.check("one that stands still spins, too", sound(particles));
        }
    }

    private static void ground(VFXSystemBuilder system, String radius) {
        system.update(GravityBlock.class);
        var ground = system.update(CollideShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.PLANE.id()).option(Contact.RADIUS, radius).input("bounce", 0.4f).input("friction", 0.2f);
        ground.option("space", VFXSpace.WORLD.id());
    }

    private static void settles(TestContext ctx) {
        for (var step : STEPS) {
            for (var settle : List.of(SpinBlock.SIDE, SpinBlock.FACE, SpinBlock.NEVER)) {
                try (var sim = sim(400, system -> {
                    system.world();
                    system.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
                    system.start(SetAttributeBlock.Scale.class).input("value", new Vector3f(1, 0.4f, 0.8f));
                    system.start(SetAttributeBlock.Size.class).input("value", 0.5f);
                    system.start(SetAttributeBlock.Position.class).input("value", new Vector3f(0, 2, 0));
                    system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-2, 0, -2), new Vector3f(2, 3, 2));
                    ground(system, Contact.THIN);
                    system.update(SpinBlock.class).option(SpinBlock.SETTLE, settle);
                }).step(step)) {
                    var particles = sim.run(5).particles();
                    boolean never = settle.equals(SpinBlock.NEVER);
                    var lean = particles.stream().mapToDouble(p -> {
                        double best = 90;
                        for (int side = settle.equals(SpinBlock.FACE) ? 2 : 0; side < 3; side++) {
                            var axis = turn(p).transform(new Vector3f(side == 0 ? 1 : 0, side == 1 ? 1 : 0, side == 2 ? 1 : 0));
                            best = Math.min(best, Math.toDegrees(Math.acos(Math.min(1, Math.abs(axis.y)))));
                        }
                        return best;
                    }).max().orElse(90);
                    ctx.check(settle + ": lies flat" + at(step), never == lean > 1, never ? "over 1" : "under 1", lean);
                    near(ctx, settle + ": rests" + at(step), 0, max(particles, p -> VfxSim.length(p, "spin")), 0.5);
                    near(ctx, settle + ": as high as it is thick" + at(step), 0.1, max(particles, p -> p.get("position", 1)), 0.01);
                    if (settle.equals(SpinBlock.SIDE)) {
                        double broad = particles.stream().filter(p -> Math.abs(turn(p).transform(new Vector3f(0, 1, 0)).y) > 0.9).count() / (double) particles.size();
                        ctx.check("sooner on its broad side" + at(step), broad > 0.45, "over 0.45", broad);
                    }
                }
            }
        }
    }

    private static void rolls(TestContext ctx) {
        for (var step : STEPS) {
            for (var space : VFXSpace.values()) {
                try (var sim = sim(20, system -> {
                    if (space == VFXSpace.WORLD) system.world();
                    system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(0.5f, 0, 0));
                    system.update(RollBlock.class).option(RollBlock.ON, RollBlock.LEVEL).option("space", space.id()).option(Contact.RADIUS, "Input").input("particleRadius", 0.25f);
                }).step(step)) {
                    // to the right means clockwise when looked at from the front
                    near(ctx, "as far round as it is along, " + space + at(step), 0, max(sim.run(1).particles(),
                            p -> apart(turn(p), new Quaternionf().rotationZ(-0.5f / 0.25f))), 0.2);
                }
            }
            try (var sim = sim(100, system -> {
                system.start(SetAttributeBlock.Size.class).input("value", 0.5f);
                system.start(SetAttributeBlock.Position.class).input("value", new Vector3f(0, 1, 0));
                system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-2, 0, -2), new Vector3f(2, 0, 2));
                ground(system, "Size");
                system.update(RollBlock.class);
            }).step(step)) {
                near(ctx, "does not slip on the ground" + at(step), 0, max(sim.run(2).particles(), p -> {
                    var rolls = new Vector3f(0, 1, 0).cross(vector(p, "velocity")).mul(1 / 0.25f);
                    return rolls.distance(vector(p, "spin").mul((float) Math.toRadians(1)));
                }), 0.02);
            }
        }
        try (var sim = sim(10, system -> system.update(RollBlock.class).option(RollBlock.ON, RollBlock.LEVEL).option(Contact.RADIUS, "Input").input("particleRadius", 0f))) {
            ctx.check("no radius is no roll", sound(sim.run(0.2).particles()));
        }
    }

    private static void orients(TestContext ctx) {
        try (var sim = sim(4000, system -> system.update(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM))) {
            var particles = sim.run(0.1).particles();
            for (var axis : List.of(new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1))) {
                near(ctx, "nowhere more than anywhere else", 0, mean(particles, p -> turn(p).transform(new Vector3f(axis)).dot(0.6f, 0.8f, 0)), 0.03);
                near(ctx, "evenly over a ball", 0.5, mean(particles, p -> Math.abs(turn(p).transform(new Vector3f(axis)).y)), 0.02);
            }
            var before = particles.stream().collect(Collectors.toMap(Particle::slot, VfxMotionScenario::turn));
            near(ctx, "and stays so", 0, max(sim.run(0.3).particles(), p -> apart(turn(p), before.get(p.slot()))), 0.3);
        }
        try (var sim = sim(300, system -> {
            system.start(PositionShapeBlock.class);
            system.update(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.DIRECTION);
        })) {
            near(ctx, "along its direction", 0, max(sim.run(0.1).particles(), p -> Math.toDegrees(turn(p).transform(new Vector3f(0, 1, 0)).angle(vector(p, "direction")))), 0.1);
        }
    }

    // ---- going round -------------------------------------------------------------------------

    private static void spirals(TestContext ctx) {
        for (var step : STEPS) {
            for (var about : List.of(SpiralBlock.FLIGHT, SpiralBlock.AXIS)) {
                try (var sim = sim(0, system -> {
                    system.spawn(SpawnRateBlock.class).input("rate", 47f);
                    system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(0, 0, 2));
                    system.update(SpiralBlock.class).option(SpiralBlock.ABOUT, about).option(SpiralBlock.ANY_START, false).input(about.equals(SpiralBlock.AXIS) ? "axis" : "start",
                            about.equals(SpiralBlock.AXIS) ? new Vector3f(0, 0, 3) : (Object) 0f).input("radius", 0.4f).input("turns", 0.6f).input("growsIn", 0f);
                    var way = system.graph().node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "direction");
                    system.graph().connect(way.model(), GetAttributeNode.VALUE, own(system.update(SetAttributeBlock.Any.class), "way", "Vec3").model(), "value");
                }).step(step)) {
                    var particles = sim.run(1.5).particles();
                    near(ctx, "off its way by the radius, " + about + at(step), 0, max(particles, p -> Math.abs(Math.hypot(p.get("position", 0), p.get("position", 1)) - 0.4)), 2e-3);
                    near(ctx, "along as far as before, " + about + at(step), 0, max(particles, p -> Math.abs(p.get("position", 2) - 2 * p.get("age"))), 2e-3);
                    // all began in the same direction
                    var first = particles.stream().map(p -> Math.toDegrees(Math.atan2(p.get("position", 1), p.get("position", 0))) - 216 * p.get("age")).toList();
                    near(ctx, "round by its age, " + about + at(step), 0, first.stream().mapToDouble(a -> Math.abs(Math.IEEEremainder(a - first.getFirst(), 360))).max().orElse(99), 1);
                    if (step < 0.01) near(ctx, "looks the way it really goes, " + about, 0, max(particles.stream().filter(p -> p.get("age") > 0.1).toList(), p -> {
                        var out = new Vector3f(p.get("position", 0), p.get("position", 1), 0);
                        return Math.toDegrees(vector(p, "custom_way").angle(new Vector3f(0, 0, 1).cross(out).mul((float) (2 * Math.PI * 0.6)).add(0, 0, 2)));
                    }), 3);
                }
            }
        }
        try (var sim = sim(500, system -> {
            system.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.RANDOM);
            system.update(SpiralBlock.class).input("growsIn", 1f);
        })) {
            near(ctx, "begins on its way", 0, max(sim.run(VfxSim.STEP).particles(), p -> vector(p, "position").distance(vector(p, "velocity").mul(p.get("age")))), 0.01);
            near(ctx, "and is off it then", 0.3, mean(sim.run(1).particles(), p -> vector(p, "position").distance(vector(p, "velocity").mul(p.get("age")))), 1e-3);
        }
        try (var sim = sim(5, system -> system.update(SpiralBlock.class).input("radius", 0f))) {
            var particles = sim.run(0.3).particles();
            ctx.check("no way and no radius", sound(particles));
            near(ctx, "it stays", 0, max(particles, p -> VfxSim.length(p, "position")), 1e-5);
        }
    }

    private static void funnels(TestContext ctx) {
        var seen = new HashMap<Double, double[]>();
        for (var step : STEPS) {
            try (var sim = sim(3000, system -> {
                system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.CIRCLE.id()).input("radius", 1f);
                system.update(FunnelBlock.class).input("sway", 0f).input("height", 6f).input("topRadius", 1.6f);
            }).step(step)) {
                var particles = sim.run(1).particles();
                var inside = particles.stream().filter(p -> p.get("position", 1) < 5).toList();
                double wide = mean(inside, p -> {
                    double h = Math.clamp(p.get("position", 1) / 6, 0, 1);
                    return Math.hypot(p.get("position", 0), p.get("position", 2)) / (0.5 + 1.1 * h * Math.sqrt(h));
                });
                double around = mean(inside, p -> new Vector3f(p.get("position", 0), 0, p.get("position", 2)).cross(vector(p, "velocity")).y / Math.hypot(p.get("position", 0), p.get("position", 2)));
                double high = mean(particles, p -> p.get("position", 1));
                ctx.log("funnel%s: width %.3f, around %.3f, height %.3f".formatted(at(step), wide, around, high));
                ctx.check("they gather at its wall" + at(step), wide > 0.7 && wide < 1.3, "0.7 to 1.3", wide);
                ctx.check("and go round" + at(step), around > 4 && around < 7.5, "4 to 7.5", around);
                ctx.check("and up" + at(step), high > 1.5, "over 1.5", high);
                seen.put(step, new double[]{wide, around, high});
            }
        }
        for (int i = 0; i < 3; i++) {
            double slow = seen.get(STEPS[0])[i], quick = seen.get(STEPS[1])[i];
            ctx.check("the same at any frame rate (" + List.of("width", "around", "height").get(i) + ")", Math.abs(slow - quick) < 0.08 * Math.abs(quick), quick, slow);
        }
        // turned over in the world, it does there what it does upright
        try (var sim = sim(2000, system -> {
            system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.CIRCLE.id()).input("radius", 1f);
            system.update(FunnelBlock.class).option("space", VFXSpace.WORLD.id()).input("axis", new Vector3f(0, -1, 0)).input("sway", 0f);
        })) {
            var particles = sim.run(1).particles();
            ctx.check("upside down", mean(particles, p -> p.get("position", 1)) < -1.2 && sound(particles), "under -1.2", mean(particles, p -> p.get("position", 1)));
        }
        try (var sim = sim(200, system -> {
            system.start(PositionShapeBlock.class);
            system.update(FunnelBlock.class).input("height", 0f).input("radius", 0f).input("topRadius", 0f).input("axis", new Vector3f());
        })) {
            ctx.check("a funnel of no size", sound(sim.run(0.5).particles()));
        }
    }

    private static void jets(TestContext ctx) {
        var seen = new HashMap<Double, double[]>();
        for (var step : STEPS) {
            try (var sim = sim(3000, system -> {
                system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.CIRCLE.id()).input("radius", 0.9f).input("center", new Vector3f(0, 4, 0));
                system.update(JetBlock.class).option(JetBlock.HITS, JetBlock.DISTANCE).input("distance", 4f).input("center", new Vector3f(0, 4, 0));
            }).step(step)) {
                var particles = sim.run(1.5).particles();
                double low = min(particles, p -> p.get("position", 1)), out = mean(particles, p -> Math.hypot(p.get("position", 0), p.get("position", 2)));
                ctx.log("jet%s: lowest %.3f, out %.3f".formatted(at(step), low, out));
                ctx.check("does not go through what it hits" + at(step), low > -0.35, "over -0.35", low);
                ctx.check("spreads over it" + at(step), out > 1.5, "over 1.5", out);
                seen.put(step, new double[]{out});
            }
        }
        ctx.check("the same at any frame rate", Math.abs(seen.get(STEPS[0])[0] / seen.get(STEPS[1])[0] - 1) < 0.1, seen.get(STEPS[1])[0], seen.get(STEPS[0])[0]);
        try (var sim = sim(300, system -> {
            system.start(SetAttributeBlock.Position.class).between(new Vector3f(-40, -40, -40), new Vector3f(40, -20, 40));
            system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(1, 0, 0));
            system.update(JetBlock.class).option(JetBlock.HITS, JetBlock.NOTHING);
        })) {
            near(ctx, "leaves alone what it does not reach", 0, max(sim.run(0.5).particles(), p -> vector(p, "velocity").distance(1, 0, 0)), 1e-5);
        }
        try (var sim = sim(100, system -> {
            system.start(PositionShapeBlock.class);
            system.update(JetBlock.class).option(JetBlock.HITS, JetBlock.DISTANCE).input("distance", 0f).input("radius", 0f).input("reach", 0f).input("direction", new Vector3f());
        })) {
            ctx.check("a jet of no size", sound(sim.run(0.5).particles()));
        }
    }

    private static void takesAlong(TestContext ctx) {
        for (var step : STEPS) {
            for (var space : VFXSpace.values()) {
                try (var sim = sim(3000, system -> {
                    if (space == VFXSpace.WORLD) system.world();
                    system.start(PositionShapeBlock.class).option("space", VFXSpace.WORLD.id()).input("radius", 4f);
                    system.update(TakeAlongBlock.class).option(TakeAlongBlock.BY, TakeAlongBlock.POINT).option("space", VFXSpace.WORLD.id()).input("velocity", new Vector3f(3, 0, 0));
                }).step(step).at(TILTED, new Vector3d())) {
                    var particles = sim.run(0.1).particles();
                    var toWorld = space == VFXSpace.WORLD ? new Matrix4f() : TILTED;
                    var near = particles.stream().filter(p -> toWorld.transformPosition(vector(p, "position")).length() < 0.6).toList();
                    var far = particles.stream().filter(p -> toWorld.transformPosition(vector(p, "position")).length() > 1.8).toList();
                    double along = mean(near, p -> toWorld.transformDirection(vector(p, "velocity")).x);
                    ctx.check("along with it, " + space + at(step), !near.isEmpty() && along > 1 && along < 3.01, "1 to 3", along);
                    near(ctx, "not what is far from it, " + space + at(step), 0, max(far, p -> VfxSim.length(p, "velocity")), 1e-5);
                    var beside = particles.stream().filter(p -> {
                        var at = toWorld.transformPosition(vector(p, "position"));
                        return at.length() < 1 && Math.hypot(at.y, at.z) > 0.3;
                    }).toList();
                    ctx.check("and out of its way, " + space + at(step), beside.stream().allMatch(p -> {
                        var at = toWorld.transformPosition(vector(p, "position"));
                        var way = toWorld.transformDirection(vector(p, "velocity"));
                        return at.y * way.y + at.z * way.z > 0;
                    }));
                }
            }
        }
        try (var sim = sim(300, system -> {
            system.start(PositionShapeBlock.class);
            system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(0, 1, 0));
            system.update(TakeAlongBlock.class).option(TakeAlongBlock.BY, TakeAlongBlock.POINT);
        })) {
            near(ctx, "one that stands still leaves them alone", 0, max(sim.run(0.5).particles(), p -> vector(p, "velocity").distance(0, 1, 0)), 1e-5);
        }
    }

    // ---- holding on --------------------------------------------------------------------------

    /** A sheet that stands in the plane z = 0. */
    private static PhotonMesh sheet() {
        var builder = new PhotonMesh.Builder();
        float[][] corners = {{-1, 0, 0}, {1, 0, 0}, {1, 2, 0}, {-1, 2, 0}};
        for (var c : corners) builder.color(builder.vertex(c[0], c[1], c[2], (c[0] + 1) / 2, 1 - c[1] / 2, 0, 0, 1, 1), c[1] / 2, 0, 1 - c[1] / 2, 1);
        return builder.triangle(0, 1, 2).triangle(0, 2, 3).endSubmesh().build();
    }

    private static VfxSim holding(float count, String until, Consumer<VFXSystemBuilder> before, BiConsumer<VFXGraph, VFXSystemBuilder.Node> with) {
        var sim = sim(count, system -> {
            before.accept(system);
            var block = system.update(StayOnBlock.class).option(StayOnBlock.UNTIL, until);
            system.graph().expose("shape", VFXTypes.MESH, MeshValue.defaultValue(), block.model(), "mesh");
            with.accept(system.graph(), block);
        });
        sim.instance.set("shape", VfxMeshesScenario.source(sheet(), new long[1], new float[1]));
        return sim;
    }

    private static void stays(TestContext ctx) {
        for (var step : STEPS) {
            try (var sim = holding(800, EnvelopeNode.FOREVER, VFXSystemBuilder::world, (graph, block) -> block.option("takeColor", true)).step(step)) {
                // the surface goes along x, two blocks a second
                for (int i = 1; i <= Math.round(1 / step); i++) sim.at(new Matrix4f().translate((float) (2 * i * step), 0, 0), new Vector3d()).run(step);
                var particles = sim.particles();
                near(ctx, "all are there" + at(step), 800, particles.size(), 0);
                near(ctx, "on the surface" + at(step), 0, max(particles, p -> Math.abs(p.get("position", 2)) + Math.max(0, Math.abs(p.get("position", 0) - 2) - 1.001)), 1e-3);
                near(ctx, "as fast as it" + at(step), 0, max(particles, p -> vector(p, "velocity").distance(2, 0, 0)), 0.02);
                near(ctx, "in its colour" + at(step), 0, max(particles, p -> Math.abs(p.get("color", 0) - p.get("position", 1) / 2)), 4e-3);
                near(ctx, "turned as it is" + at(step), 0, max(particles, p -> apart(turn(p), new Quaternionf())), 0.1);
                near(ctx, "and does not get older" + at(step), 0, max(particles, p -> p.get("age")), 0);
                ctx.check("held" + at(step), max(particles, p -> p.get("sinceRelease")) < 0, "under 0", max(particles, p -> p.get("sinceRelease")));
            }
            // three moments, the last one while it goes on moving
            try (var sim = holding(600, EnvelopeNode.MOMENT, system -> {
                system.world();
                system.update(GravityBlock.class).input("force", new Vector3f(0, -2, 0));
            }, (graph, block) -> block.input("when", 0.5f)).step(step)) {
                for (int i = 1; i <= Math.round(1 / step); i++) sim.at(new Matrix4f().translate((float) (2 * i * step), 0, 0), new Vector3d()).run(step);
                var particles = sim.particles();
                near(ctx, "free since the moment" + at(step), 0, max(particles, p -> Math.abs(p.get("sinceRelease") - 0.5)), 2e-3);
                near(ctx, "and as old as that" + at(step), 0, max(particles, p -> Math.abs(p.get("age") - p.get("sinceRelease"))), 1e-5);
                near(ctx, "keeps the speed it had" + at(step), 2, mean(particles, p -> p.get("velocity", 0)), 0.03);
                near(ctx, "falls from then on" + at(step), -1, mean(particles, p -> p.get("velocity", 1)), 0.11);
            }
        }
        try (var sim = holding(50, EnvelopeNode.FOREVER, system -> { }, (graph, block) -> { })) {
            sim.instance.set("shape", VfxMeshesScenario.source(new PhotonMesh.Builder().build(), new long[1], new float[1]));
            near(ctx, "none where there is no surface", 0, sim.run(0.3).particles().size(), 0);
        }
    }

    private static void released(TestContext ctx) {
        for (var step : STEPS) {
            try (var sim = holding(3000, EnvelopeNode.MOMENT, system -> { }, (graph, block) -> {
                var order = graph.node(OrderNode.class).input("center", new Vector3f(0, 1, 0)).input("patches", 0f).input("random", 0f).input("begins", 0.25f).input("lasts", 1f);
                graph.connect(order.model(), "when", block.model(), "when");
            }).step(step)) {
                var particles = sim.run(0.75).particles();
                near(ctx, "from below, each at its time" + at(step), 0, max(particles, p -> Math.abs(p.get("sinceRelease") >= 0 || p.get("position", 1) > 0.99
                        ? p.get("sinceRelease") - (0.5 - p.get("position", 1) / 2) : p.get("position", 1) < 0.99 ? 1 : 0)), 4e-3);
                near(ctx, "half of them so far" + at(step), 0.5, particles.stream().filter(p -> p.get("sinceRelease") >= 0).count() / (double) particles.size(), 0.03);
            }
            try (var sim = holding(500, StayOnBlock.CONDITION, system -> { }, (graph, block) -> {
                var chance = graph.node(ChanceNode.class).option(ChanceNode.HOW, ChanceNode.PER_SECOND).input("rate", 2f);
                graph.connect(chance.model(), "yes", block.model(), "release");
            }).step(step)) {
                var particles = sim.run(0.5).particles();
                near(ctx, "when the condition says so" + at(step), 1 - Math.exp(-1), particles.stream().filter(p -> p.get("sinceRelease") >= 0).count() / 500.0, 0.07);
                double held = max(particles, p -> p.get("sinceRelease"));
                ctx.check("for good" + at(step), held > 0.35 && held < 0.501, "0.35 to 0.5", held);
            }
        }
    }

    private static void shares(TestContext ctx) {
        int each = 4, texels = 6 * 16 * 16;
        for (boolean anywhere : new boolean[]{true, false}) for (var sampling : List.of(Sampling.SEQUENCE, Sampling.RANDOM)) {
            try (var sim = sim(each * texels, system -> system.start(PositionMeshBlock.class).option(PositionMeshBlock.PLACE, MeshSurfaceData.TEXEL).option(Sampling.OPTION, sampling)
                    .option(PositionMeshBlock.ANYWHERE, anywhere).input("mesh", new MeshValue(new JsonModelSource(ResourceLocation.parse("minecraft:block/stone")))))) {
                var particles = sim.run(0.05).particles();
                var middle = new Vector3f();
                particles.forEach(p -> middle.add(vector(p, "position").div(particles.size())));
                middle.set(Math.round(middle.x * 2) / 2f, Math.round(middle.y * 2) / 2f, Math.round(middle.z * 2) / 2f);
                var counts = new HashMap<String, Integer>();
                var places = new HashSet<Vector3f>();
                double off = 0, away = 0;
                for (var p : particles) {
                    var at = vector(p, "position").sub(middle);
                    places.add(new Vector3f(at));
                    int face = at.maxComponent();
                    off = Math.max(off, Math.abs(Math.abs(at.get(face)) - 0.5));
                    var key = new StringBuilder(face + (at.get(face) > 0 ? "+" : "-"));
                    for (int axis = 0; axis < 3; axis++) {
                        if (axis == face) continue;
                        double in = (at.get(axis) + 0.5) * 16;
                        key.append(' ').append((int) in);
                        away += Math.abs(in - Math.floor(in) - 0.5) / (2 * particles.size());
                    }
                    counts.merge(key.toString(), 1, Integer::sum);
                }
                var what = sampling + (anywhere ? ", anywhere: " : ", in the middle: ");
                near(ctx, what + "on the surface", 0, off, 1e-5);
                near(ctx, what + "how far from the middle", anywhere ? 0.25 : 0, away, 0.02);
                if (sampling.equals(Sampling.SEQUENCE)) {
                    ctx.check(what + "as many on each", counts.size() == texels && counts.values().stream().allMatch(n -> n == each), texels + " with " + each, counts.size());
                    near(ctx, what + "places", anywhere ? each * texels : texels, places.size(), 0);
                }
            }
        }
    }

    // ---- when and who ------------------------------------------------------------------------

    private static void orders(TestContext ctx) {
        for (var by : List.of(OrderNode.DIRECTION, OrderNode.DISTANCE, OrderNode.CUSTOM, OrderNode.NOTHING)) {
            for (boolean backwards : new boolean[]{false, true}) {
                try (var sim = sim(1500, system -> {
                    var graph = system.graph();
                    system.start(SetAttributeBlock.Position.class).between(new Vector3f(-1), new Vector3f(1));
                    var order = graph.node(OrderNode.class).option(OrderNode.BY, by).option(OrderNode.BACKWARDS, backwards).input("begins", 2f).input("lasts", 3f);
                    if (!by.equals(OrderNode.NOTHING)) order.input("patches", 0f).input("random", 0f);
                    if (by.equals(OrderNode.CUSTOM)) order.input("value", 0.3f);
                    keepAtBirth(system, order, "order", "Float");
                    keepAtBirth(system, order, "when", "Float");
                })) {
                    var particles = sim.run(0.1).particles();
                    var name = by + (backwards ? ", backwards" : "");
                    near(ctx, name + ": when that is", 0, max(particles, p -> Math.abs(p.get("custom_when") - 2 - 3 * p.get("custom_order"))), 1e-5);
                    if (by.equals(OrderNode.NOTHING)) {
                        double least = min(particles, p -> p.get("custom_order")), most = max(particles, p -> p.get("custom_order"));
                        ctx.check(name + ": spread over the time", least >= 0 && least < 0.25 && most > 0.75 && most <= 1, "0 to 1", least + " to " + most);
                    } else {
                        near(ctx, name + ": its place in it", 0, max(particles, p -> {
                            double share = switch (by) {
                                case OrderNode.DIRECTION -> p.get("position", 1) / 2 + 0.5;
                                case OrderNode.DISTANCE -> VfxSim.length(p, "position") / Math.sqrt(3);
                                default -> 0.3;
                            };
                            return Math.abs(p.get("custom_order") - (backwards ? 1 - share : share));
                        }), 1e-4);
                    }
                }
            }
        }
        try (var sim = sim(100, system -> {
            var order = system.graph().node(OrderNode.class).input("size", new Vector3f()).input("direction", new Vector3f()).input("patches", 0f).input("random", 0f).input("patchSize", 0f);
            keepAtBirth(system, order, "order", "Float");
        })) {
            ctx.check("of no size", sound(sim.run(0.1).particles()));
        }
    }

    private static void chances(TestContext ctx) {
        try (var sim = sim(4000, system -> {
            keep(system, system.graph().node(ChanceNode.class).input("chance", 0.3f), "yes", "Bool");
        })) {
            var before = sim.run(0.1).particles().stream().collect(Collectors.toMap(Particle::slot, p -> p.get("custom_yes")));
            near(ctx, "three in ten", 0.3, before.values().stream().mapToDouble(yes -> yes).average().orElse(0), 0.03);
            ctx.check("and always the same", sim.run(0.5).particles().stream().allMatch(p -> before.get(p.slot()) == p.get("custom_yes")));
        }
        for (var step : STEPS) {
            try (var sim = sim(4000, system -> {
                var graph = system.graph();
                var chance = graph.node(ChanceNode.class).option(ChanceNode.HOW, ChanceNode.PER_SECOND).input("rate", 1f);
                graph.connect(chance.model(), "yes", system.update(KillBlock.class).model(), "condition");
            }).step(step)) {
                near(ctx, "left after a second" + at(step), Math.exp(-1), sim.run(1).particles().size() / 4000.0, 0.03);
            }
        }
        try (var sim = sim(4000, system -> keep(system, system.graph().node(ChanceNode.class).option(ChanceNode.HOW, ChanceNode.EVERY_STEP).input("chance", 0.3f), "yes", "Bool"))) {
            var before = sim.run(0.1).particles().stream().collect(Collectors.toMap(Particle::slot, p -> p.get("custom_yes")));
            var after = sim.run(VfxSim.STEP).particles();
            near(ctx, "three in ten each time", 0.3, mean(after, p -> p.get("custom_yes")), 0.03);
            near(ctx, "others each time", 0.09, after.stream().filter(p -> p.get("custom_yes") != 0 && before.get(p.slot()) != 0).count() / 4000.0, 0.02);
        }
        for (var chance : new float[]{0, 1}) {
            try (var sim = sim(2000, system -> keep(system, system.graph().node(ChanceNode.class).input("chance", chance), "yes", "Bool"))) {
                near(ctx, "none or all of them", chance, mean(sim.run(0.1).particles(), p -> p.get("custom_yes")), 0);
            }
        }
    }

    // ---- figures -----------------------------------------------------------------------------

    private static final List<VFXShape> FIGURES = List.of(VFXShapes.RINGS, VFXShapes.ROWS, VFXShapes.STAR, VFXShapes.ARMS, VFXShapes.COMB, VFXShapes.SAND, VFXShapes.WEAVE);

    private static void figures(TestContext ctx) {
        for (var shape : FIGURES) {
            var points = new ArrayList<Vector3f>();
            var place = new Vector3f(0.3f, 0.2f, -0.4f);
            for (var sampling : List.of(Sampling.RANDOM, Sampling.EVEN)) {
                try (var sim = sim(6000, system -> {
                    var graph = system.graph();
                    system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, shape.id()).option(Sampling.OPTION, sampling).input("center", place).input("angles", new Vector3f(20, 0, 0));
                    var distance = graph.node(ShapeDistanceNode.class).option(ShapePorts.OPTION, shape.id()).input("center", place).input("angles", new Vector3f(20, 0, 0));
                    graph.connect(position(graph).model(), GetAttributeNode.VALUE, distance.model(), "position");
                    keep(system, distance, "distance", "Float");
                })) {
                    var particles = sim.run(0.1).particles();
                    ctx.check(shape.id() + ", " + sampling + ": sound", sound(particles));
                    // sand and waves are looked for step by step; a few end where there is no line
                    double off = particles.stream().mapToDouble(p -> p.get("custom_distance")).sorted().skip((long) (particles.size() * 0.97)).findFirst().orElse(9);
                    near(ctx, shape.id() + ", " + sampling + ": they are on it", 0, off, 4e-3);
                    near(ctx, shape.id() + ", " + sampling + ": as wide as it is", shape == VFXShapes.ROWS ? 1.41 : shape == VFXShapes.SAND ? 1.38 : 1,
                            max(particles, p -> vector(p, "position").distance(place)), 0.12);
                    var back = new Quaternionf().rotationX((float) Math.toRadians(20)).conjugate();
                    particles.forEach(p -> points.add(vector(p, "position").sub(place).rotate(back)));
                }
            }
            near(ctx, shape.id() + ": it is flat", 0, points.stream().mapToDouble(p -> Math.abs(p.y)).max().orElse(9), 1e-5);
            // and nearest to what is anywhere: as far as from the nearest of the many points on it
            try (var sim = sim(1500, system -> {
                var graph = system.graph();
                system.start(SetAttributeBlock.Position.class).between(new Vector3f(-1, -0.3f, -1), new Vector3f(1, 0.3f, 1));
                var distance = graph.node(ShapeDistanceNode.class).option(ShapePorts.OPTION, shape.id());
                graph.connect(position(graph).model(), GetAttributeNode.VALUE, distance.model(), "position");
                keep(system, distance, "distance", "Float");
                keep(system, distance, "away", "Vec3");
            })) {
                var off = sim.run(0.1).particles().stream().mapToDouble(p -> {
                    var at = vector(p, "position");
                    return Math.abs(p.get("custom_distance") - points.stream().mapToDouble(at::distance).min().orElse(9));
                }).sorted().toArray();
                ctx.log("%s: distance off by %.4f in the middle, %.4f for nine in ten, %.4f at most".formatted(shape.id(), off[off.length / 2], off[off.length * 9 / 10], off[off.length - 1]));
                boolean field = shape == VFXShapes.SAND || shape == VFXShapes.WEAVE;
                ctx.check(shape.id() + ": the distance is right", off[off.length * 9 / 10] < (field ? 0.15 : shape == VFXShapes.ARMS ? 0.08 : 0.03), "little", off[off.length * 9 / 10]);
            }
        }
        // evenly along the line: as many on each ring as it is long
        try (var sim = sim(6000, system -> system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.RINGS.id()).option(Sampling.OPTION, Sampling.EVEN))) {
            var particles = sim.run(0.1).particles();
            for (int ring = 1; ring <= 3; ring++) {
                double radius = ring / 3.0;
                near(ctx, "ring " + ring, ring / 6.0, particles.stream().filter(p -> Math.abs(Math.hypot(p.get("position", 0), p.get("position", 2)) - radius) < 0.01).count() / 6000.0, 0.01);
            }
        }
        for (var shape : FIGURES) {
            try (var sim = sim(300, system -> {
                var graph = system.graph();
                var block = system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, shape.id());
                var distance = graph.node(ShapeDistanceNode.class).option(ShapePorts.OPTION, shape.id());
                for (var node : List.of(block, distance)) for (var parameter : shape.parameters()) {
                    node.input(parameter.port(), parameter.initial() instanceof Integer ? (Object) 0 : parameter.initial() instanceof Vector2f ? new Vector2f() : (Object) 0f);
                }
                keep(system, distance, "distance", "Float");
            })) {
                ctx.check(shape.id() + ": of no size", sound(sim.run(0.1).particles()));
            }
        }
    }

    private static void repeats(TestContext ctx) {
        for (boolean mirror : new boolean[]{false, true}) {
            try (var sim = sim(60, system -> {
                system.start(SetAttributeBlock.Position.class).input("value", new Vector3f(1.2f, 0.5f, 0.3f));
                system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(1, 0, 0));
                system.start(RepeatAroundBlock.class).option(RepeatAroundBlock.MIRROR, mirror).input("copies", 5).input("center", new Vector3f(1, 0, 0));
            })) {
                var particles = sim.run(VfxSim.STEP).particles();
                var places = particles.stream().map(p -> vector(p, "position").sub(vector(p, "velocity").mul(p.get("age"))))
                        .map(p -> Math.round(1000 * p.x) + " " + Math.round(1000 * p.y) + " " + Math.round(1000 * p.z)).distinct().toList();
                near(ctx, "as many places as copies" + (mirror ? ", mirrored" : ""), mirror ? 10 : 5, places.size(), 0);
                near(ctx, "all as far from the middle", 0, max(particles, p -> {
                    var at = vector(p, "position").sub(vector(p, "velocity").mul(p.get("age"))).sub(1, 0.5f, 0);
                    return Math.abs(at.length() - Math.hypot(0.2, 0.3));
                }), 1e-4);
                near(ctx, "their ways go with them", 0, new Vector3f((float) mean(particles, p -> p.get("velocity", 0)), 0, (float) mean(particles, p -> p.get("velocity", 2))).length(), 1e-4);
            }
        }
    }

    private static void follows(TestContext ctx) {
        for (var step : STEPS) {
            try (var sim = VfxSim.keeping(graph -> {
                var grid = graph.system().named("scent").grid(80, 1, 80, new Vector3f(4, 0.1f, 4));
                var lane = grid.start(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("fraction:VEC3", "size:FLOAT", "size = exp(-20.0 * abs(fraction.z - 0.5));"));
                graph.connect(graph.node(CellNode.class).model(), "fraction", lane.model(), "fraction");
                grid.output(QuadOutputContext.class);
                var system = graph.system().capacity(4096);
                system.spawn(SpawnBurstBlock.class).input("count", 2000f);
                system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
                system.start(SetAttributeBlock.Position.class).between(new Vector3f(-1.9f, 0, -1.9f), new Vector3f(1.9f, 0, 1.9f));
                system.start(SetAttributeBlock.Velocity.class).option(SetAttributeBlock.RANDOM, SetAttributeBlock.PER_COMPONENT).input("a", new Vector3f(-1, 0, -1)).input("b", new Vector3f(1, 0, 1));
                system.update(FollowTrailBlock.class).option(SystemReference.SYSTEM, "scent").input("ahead", 0.15f);
                system.output(QuadOutputContext.class);
            }).step(step)) {
                sim.run(VfxSim.STEP);
                var speeds = sim.particles(1).stream().collect(Collectors.toMap(Particle::slot, p -> VfxSim.length(p, "velocity")));
                sim.run(8);
                var particles = sim.particles(1);
                double on = particles.stream().filter(p -> Math.abs(p.get("position", 2)) < 0.3).count() / (double) particles.size();
                ctx.check("they find the trail and stay on it" + at(step), on > 0.5, "over 0.5 (0.15 by chance)", on);
                near(ctx, "as fast as they were" + at(step), 0, max(particles, p -> Math.abs(speeds.get(p.slot()) - VfxSim.length(p, "velocity"))), 1e-3);
                near(ctx, "on the sheet" + at(step), 0, max(particles, p -> Math.abs(p.get("position", 1))), 1e-3);
                double out = max(particles, p -> Math.max(Math.abs(p.get("position", 0)), Math.abs(p.get("position", 2))));
                ctx.check("and do not leave it" + at(step), out < 2.6, "under 2.6", out);
            }
        }
    }

    // ---- looks -------------------------------------------------------------------------------

    private static void seen(TestContext ctx) {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        var eye = camera.getPosition();
        for (var space : VFXSpace.values()) {
            try (var sim = sim(300, system -> {
                var graph = system.graph();
                if (space == VFXSpace.WORLD) system.world();
                system.start(SetAttributeBlock.Position.class).between(new Vector3f(-4), new Vector3f(4));
                for (var kind : List.of(ChangeSpaceNode.POSITION, ChangeSpaceNode.DIRECTION)) {
                    var to = graph.node(ChangeSpaceNode.class).option(ChangeSpaceNode.KIND, kind).option(ChangeSpaceNode.TO, ChangeSpaceNode.CAMERA);
                    graph.connect(position(graph).model(), GetAttributeNode.VALUE, to.model(), "in");
                    var back = graph.node(ChangeSpaceNode.class).option(ChangeSpaceNode.KIND, kind).option("space", ChangeSpaceNode.CAMERA).option(ChangeSpaceNode.TO, VFXSpace.LOCAL.id());
                    graph.connect(to.model(), "out", back.model(), "in");
                    graph.connect(to.model(), "out", own(system.update(SetAttributeBlock.Any.class), "to" + kind, "Vec3").model(), "value");
                    graph.connect(back.model(), "out", own(system.update(SetAttributeBlock.Any.class), "back" + kind, "Vec3").model(), "value");
                }
            }).at(TILTED, new Vector3d(eye.x + 2, eye.y, eye.z - 1))) {
                var particles = sim.run(0.1).particles();
                for (var kind : List.of(ChangeSpaceNode.POSITION, ChangeSpaceNode.DIRECTION)) {
                    // the node takes and gives local ones, whatever the particles live in
                    var world = space == VFXSpace.WORLD ? new Matrix4f() : TILTED;
                    near(ctx, "there and back, " + kind + ", " + space, 0, max(particles, p -> {
                        var local = new Matrix4f(TILTED).invert().transformPosition(world.transformPosition(vector(p, "position")));
                        return vector(p, "custom_back" + kind).distance(local);
                    }), 2e-3);
                    near(ctx, "to the camera, " + kind + ", " + space, 0, max(particles, p -> {
                        var local = new Matrix4f(TILTED).invert().transformPosition(world.transformPosition(vector(p, "position")));
                        var there = kind.equals(ChangeSpaceNode.POSITION) ? TILTED.transformPosition(local).add(2, 0, -1) : TILTED.transformDirection(local);
                        var left = camera.getLeftVector();
                        var expected = new Vector3f(-there.dot(left), there.dot(camera.getUpVector()), there.dot(camera.getLookVector()));
                        return vector(p, "custom_to" + kind).distance(expected);
                    }), 2e-3);
                }
            }
        }
    }

    private static void cracks(TestContext ctx) {
        try (var sim = sim(6000, system -> {
            var graph = system.graph();
            system.start(SetAttributeBlock.Position.class).between(new Vector3f(-5), new Vector3f(5));
            var noise = graph.node(NoiseNode.class).option(NoiseNode.KIND, "Cracks");
            keep(system, noise, "value", "Float");
            keep(system, noise, "slope", "Vec3");
            // a little farther along what it says is the way up
            var there = graph.node(NoiseNode.class).option(NoiseNode.KIND, "Cracks");
            var moved = graph.node(MultiplyNode.class);
            graph.connect(noise.model(), "slope", moved.model(), "a");
            moved.input("b", 0.01f);
            var sum = graph.node(AddNode.class);
            graph.connect(position(graph).model(), GetAttributeNode.VALUE, sum.model(), "a");
            graph.connect(moved.model(), "out", sum.model(), "b");
            graph.connect(sum.model(), "out", there.model(), "position");
            graph.connect(there.model(), "value", own(system.update(SetAttributeBlock.Any.class), "there", "Float").model(), "value");
        })) {
            var particles = sim.run(0.1).particles();
            double least = min(particles, p -> p.get("custom_value")), most = max(particles, p -> p.get("custom_value"));
            ctx.log("cracks: %.3f to %.3f, %.3f in the middle".formatted(least, most, mean(particles, p -> p.get("custom_value"))));
            ctx.check("from the crack on up", least >= 0 && least < 0.01 && most > 0.3, "0 to over 0.3", least + " to " + most);
            near(ctx, "as steep as a distance", 1, mean(particles, p -> VfxSim.length(p, "custom_slope")), 0.02);
            // but for those at a ridge or right on a crack
            var off = particles.stream().mapToDouble(p -> Math.abs(p.get("custom_there") - p.get("custom_value") - 0.01)).sorted().toArray();
            near(ctx, "the slope is that of the value", 0, off[off.length * 9 / 10], 2e-3);
        }
    }

    private static void shades(TestContext ctx) {
        for (var like : List.of(ShadeBlock.CREATURES, ShadeBlock.BLOCKS, ShadeBlock.LIGHT)) {
            try (var sim = sim(500, system -> {
                system.start(PositionShapeBlock.class);
                keep(system, system.graph().node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "direction"), GetAttributeNode.VALUE, "Vec3");
                system.start(ShadeBlock.class).option(ShadeBlock.LIKE, like).option(ShadeBlock.FACES, ShadeBlock.DIRECTION);
            })) {
                near(ctx, like + ": as bright as it faces", 0, max(sim.run(0.1).particles(), p -> {
                    var d = vector(p, "custom_" + GetAttributeNode.VALUE).normalize();
                    double light = switch (like) {
                        case ShadeBlock.BLOCKS -> d.x * d.x * 0.6 + d.y * d.y * (d.y > 0 ? 1 : 0.5) + d.z * d.z * 0.8;
                        case ShadeBlock.LIGHT -> 0.35 + 0.65 * Math.max(0, d.dot(new Vector3f(0.4f, 1, 0.3f).normalize()));
                        default -> Math.min(1, 0.4 + 0.6 * (Math.max(0, d.dot(new Vector3f(0.2f, 1, -0.7f).normalize())) + Math.max(0, d.dot(new Vector3f(-0.2f, 1, 0.7f).normalize()))));
                    };
                    return Math.abs(p.get("color", 0) - light) + Math.abs(p.get("color", 3) - 1);
                }), 1e-3);
            }
        }
    }

    /** Three in ten, or all that still hold on. */
    private static void shown(ScenarioBuilder s, String which) {
        int count = 1000;
        s.step("shows " + which, ctx -> {
            VfxTest.graph("shown", graph -> {
                var system = graph.system().capacity(count);
                system.spawn(SpawnBurstBlock.class).input("count", (float) count);
                system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
                var release = system.graph().node(ChanceNode.class).input("chance", 0.7f);
                graph.connect(release.model(), "yes", system.update(StayOnBlock.class).option(StayOnBlock.UNTIL, StayOnBlock.CONDITION).model(), "release");
                var show = system.output(QuadOutputContext.class).block(ShowBlock.class).option(ShowBlock.WHICH, which);
                if (which.equals(ShowBlock.CONDITION)) graph.connect(graph.node(ChanceNode.class).input("chance", 0.3f).model(), "yes", show.model(), "condition");
            });
            ctx.put("effect", VfxTest.play(ctx, BlockPos.containing(ctx.requirePlayer().getEyePosition()), VfxTest.emitter(VfxTest.path("shown"))));
        }).timeoutMs(10_000).waitUntil("they are born", ctx -> VfxTest.playing(ctx.<BlockEffectExecutor>get("effect")).instance() != null
                && VfxTest.playing(ctx.<BlockEffectExecutor>get("effect")).instance().alive() == count).frames(5).step("only those", ctx -> {
            var draw = VfxTest.playing(ctx.<BlockEffectExecutor>get("effect")).draws().getFirst();
            var data = VfxSim.read(draw.instances(0));
            int seen = 0;
            for (int i = 0; i < count; i++) if (data.getFloat(i * OutputGlsl.QUAD_WORDS * 4 + 12) > 0) seen++;
            double expected = which.equals(ShowBlock.RELEASED) ? 0.7 : 0.3;
            near(ctx, which, expected, seen / (double) count, 0.05);
            VfxTest.stop();
        });
    }

    // ---- in the world ------------------------------------------------------------------------

    private static ArmorStand stand(TestContext ctx) {
        var found = ctx.level().getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(24));
        return found.isEmpty() ? null : found.getFirst();
    }

    private static Vector3d ground() {
        var origin = ORIGIN.get();
        return new Vector3d(origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 0.5);
    }

    private static void downwash(TestContext ctx) {
        try (var sim = sim(2000, system -> {
            system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.CIRCLE.id()).input("radius", 0.9f).input("center", new Vector3f(0, 5, 0));
            system.update(JetBlock.class).input("center", new Vector3f(0, 5, 0));
        }).in(ctx.level(), ground())) {
            var particles = sim.run(2).particles();
            double low = min(particles, p -> p.get("position", 1)), out = mean(particles, p -> Math.hypot(p.get("position", 0), p.get("position", 2)));
            ctx.check("does not go into the blocks", low > -0.05, "over 0", low);
            ctx.check("spreads over them", out > 2, "over 2", out);
        }
    }

    private static void walkedBy(TestContext ctx) {
        var stand = stand(ctx);
        double was = stand.xo;
        try (var sim = sim(3000, system -> {
            system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.BOX.id()).input("size", new Vector3f(6, 2, 6)).input("center", new Vector3f(0, 1, 0));
            system.update(TakeAlongBlock.class).option(EntityOptions.WHO, EntityOptions.LIVING);
        }).in(ctx.level(), ground())) {
            near(ctx, "one that stands leaves them alone", 0, max(sim.run(0.2).particles(), p -> VfxSim.length(p, "velocity")), 1e-4);
            stand.xo = stand.getX() - 0.2;
            var particles = sim.run(0.2).particles();
            var by = particles.stream().filter(p -> Math.hypot(p.get("position", 0), p.get("position", 2)) < 0.8).toList();
            var far = particles.stream().filter(p -> Math.hypot(p.get("position", 0), p.get("position", 2)) > 2).toList();
            double along = mean(by, p -> p.get("velocity", 0));
            ctx.check("one that walks takes them along", along > 0.8 && along < 4.01, "0.8 to 4", along);
            near(ctx, "but not those far away", 0, max(far, p -> VfxSim.length(p, "velocity")), 1e-4);
        } finally {
            stand.xo = was;
        }
    }

    private static void fallen(TestContext ctx) {
        try (var sim = sim(300, system -> {
            system.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
            system.start(SetAttributeBlock.Scale.class).input("value", new Vector3f(1, 0.4f, 0.8f));
            system.start(SetAttributeBlock.Size.class).input("value", 0.5f);
            system.start(SetAttributeBlock.Position.class).input("value", new Vector3f(3, 3, 3));
            system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-1, 0, -1), new Vector3f(1, 3, 1));
            system.update(GravityBlock.class);
            system.update(CollideBlocksBlock.class).option(Contact.RADIUS, Contact.THIN);
            system.update(SpinBlock.class);
        }).in(ctx.level(), ground())) {
            near(ctx, "flat on the blocks", 1, min(sim.run(5).particles(), p -> {
                double most = 0;
                for (int side = 0; side < 3; side++) most = Math.max(most, Math.abs(turn(p).transform(new Vector3f(side == 0 ? 1 : 0, side == 1 ? 1 : 0, side == 2 ? 1 : 0)).y));
                return most;
            }), 1e-3);
        }
    }
}
