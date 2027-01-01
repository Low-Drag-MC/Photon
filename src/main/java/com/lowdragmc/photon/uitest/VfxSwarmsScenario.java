package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.data.points.PointClouds;
import com.lowdragmc.photon.client.vfx.data.points.PointFile;
import com.lowdragmc.photon.client.vfx.data.points.PointsValue;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CrawlBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.FollowPathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LimitSpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SteerClearBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.LightAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ListItemNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastWorldNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;

import static com.lowdragmc.photon.uitest.VfxSim.max;
import static com.lowdragmc.photon.uitest.VfxSim.mean;
import static com.lowdragmc.photon.uitest.VfxSim.min;

/** What the modules for swarms do, in numbers. */
@LDLRegisterClient(name = "vfx_swarms", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxSwarmsScenario implements UIScenario {
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    private static final double[] STEPS = {VfxSim.STEP, 1 / 120.0};

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no error so far", ctx -> VfxTest.glError())
                .step("keeps moving", VfxSwarmsScenario::keepsMoving)
                .step("follows a path", VfxSwarmsScenario::followsPath)
                .step("asks for point clouds", ctx -> List.of(VfxPointClouds.FITTED, VfxPointClouds.AS_IT_IS, VfxPointClouds.MISSING).forEach(PointFile::get))
                .waitUntil("they are read", ctx -> VfxPointClouds.FITTED.get().cloud().count() > 0 && VfxPointClouds.AS_IT_IS.get().cloud().count() > 0 && VfxPointClouds.MISSING.get().refused() != null)
                .step("reads .ply files", VfxPointClouds::reads)
                .step("shows a point cloud", VfxPointClouds::shows)
                .server("build the site", sc -> {
                    var level = sc.level();
                    var origin = LightSite.claim(sc.player()).above(40);
                    ORIGIN.set(origin);
                    // a floor, a wall across at x = 7, a pillar and a step before it, and a lamp
                    for (var pos : BlockPos.betweenClosed(origin.offset(-12, 0, -12), origin.offset(12, 12, 12))) {
                        int x = pos.getX() - origin.getX(), y = pos.getY() - origin.getY(), z = pos.getZ() - origin.getZ();
                        boolean solid = y == 0 || x == 7 || x == 0 && z == 8 || y == 1 && z == 4 && x >= -1 && x <= 1;
                        boolean lamp = x == -8 && y == 3 && z == -8;
                        level.setBlock(pos, (lamp ? Blocks.LIGHT : solid ? Blocks.STONE : Blocks.AIR).defaultBlockState(), lamp ? Block.UPDATE_ALL : Block.UPDATE_CLIENTS);
                    }
                    var stand = EntityType.ARMOR_STAND.create(level);
                    if (stand == null) throw new IllegalStateException("No armor stand");
                    stand.moveTo(origin.getX() + 0.5, origin.getY() + 1, origin.getZ() - 5.5, 0, 0);
                    stand.setNoGravity(true);
                    level.addFreshEntity(stand);
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    sc.player().teleportTo(level, origin.getX() + 0.5, origin.getY() + 6, origin.getZ() - 9.5, 0, 25);
                })
                .serverTicks(20)
                .timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null && ctx.level().getBlockState(ORIGIN.get().offset(12, 0, 12)).is(Blocks.STONE)
                        && !ctx.level().getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(16)).isEmpty())
                .step("a cloud nobody has asked for yet", ctx -> {
                    PointClouds.INSTANCE.forget(VfxPointClouds.FITTED.getFile());
                    VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VfxTest.graph("first_cloud", graph -> VfxPointClouds.show(graph, new PointsValue(VfxPointClouds.FITTED), ListItemNode.REPEAT, 0, 1000, new Vector3f(1)))));
                })
                .waitUntil("it begins", ctx -> VfxTest.playing() != null && VfxTest.playing().instance() != null && VfxTest.playing().instance().alive() > 0)
                .step("is waited for", ctx -> {
                    var particles = VfxSim.particles(VfxTest.playing().instance(), 0);
                    ctx.check("all are in it", particles.size() == 2000 && particles.stream().allMatch(p -> p.get("color", 3) > 0), 2000, particles.stream().filter(p -> p.get("color", 3) > 0).count());
                    VfxTest.stop();
                })
                .step("turns before the wall", VfxSwarmsScenario::steersClear)
                .step("goes round things", VfxSwarmsScenario::goesRound)
                .step("walks on blocks", VfxSwarmsScenario::crawls)
                .step("knows where it is brighter", VfxSwarmsScenario::brighter);
        for (var name : List.of("fish_school", "silverfish_horde", "haunted_shelf", "swimming_cells", "scan_morph", "fire_ribbons")) ends(s, name);
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> VfxTest.clean())
                .server("put the player back", sc -> {
                    var origin = ORIGIN.get();
                    sc.level().getEntitiesOfClass(ArmorStand.class, new AABB(origin).inflate(24)).forEach(ArmorStand::discard);
                    for (var pos : BlockPos.betweenClosed(origin.offset(-12, 0, -12), origin.offset(12, 12, 12))) {
                        sc.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    LightSite.release(sc.player());
                });
    }

    // ---- helpers -----------------------------------------------------------------------------

    private static VfxSim sim(float count, boolean world, Consumer<VFXSystemBuilder> with) {
        return VfxSim.keeping(graph -> {
            var system = graph.system().capacity(8192);
            if (world) system.world();
            if (count > 0) system.spawn(SpawnBurstBlock.class).input("count", count);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            with.accept(system);
            system.output(QuadOutputContext.class);
        });
    }

    /** On top of the floor, in the middle of the block there. */
    private static Vector3d ground() {
        var origin = ORIGIN.get();
        return new Vector3d(origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 0.5);
    }

    private static double speed(Particle p) {
        return VfxSim.length(p, "velocity");
    }

    /** What has no end of its own must not be left behind by an effect that is over. */
    private static void ends(ScenarioBuilder s, String name) {
        s.step("play " + name, ctx -> VfxTest.play(ctx, ORIGIN.get().above(4), VfxTest.emitter(VFXPresets.path(name))))
                .timeoutMs(20_000).waitUntil(name + " is there", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() > 1 && VfxTest.playing().instance().alive() > 0)
                .step("tell it to end", ctx -> VfxTest.playing().remove(false))
                .ticks(4)
                .step("not at once", ctx -> ctx.check(name + " fades", VfxTest.playing().instance() != null && VfxTest.playing().instance().alive() > 0))
                .timeoutMs(12_000).waitUntil(name + " is gone", ctx -> VfxTest.playing().instance() == null)
                .step("stop", ctx -> VfxTest.stop());
    }

    private static void near(TestContext ctx, String what, double expected, double actual, double tolerance) {
        ctx.check(what, Math.abs(expected - actual) <= tolerance, expected, actual);
    }

    // ---- checks ------------------------------------------------------------------------------

    private static void keepsMoving(TestContext ctx) {
        for (var step : STEPS) {
            try (var sim = sim(300, false, system -> {
                system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(0.1f, 0, 0), new Vector3f(6, 0, 0));
                system.update(LimitSpeedBlock.class).option(LimitSpeedBlock.KEEPS_MOVING, true).input("limit", 3f).input("least", 2f).input("damping", 0.99f);
            }).step(step)) {
                var particles = sim.run(2).particles();
                near(ctx, "no slower than that", 2, min(particles, VfxSwarmsScenario::speed), 0.01);
                near(ctx, "no faster than the limit", 3, max(particles, VfxSwarmsScenario::speed), 0.01);
            }
        }
        try (var sim = sim(10, false, system -> system.update(LimitSpeedBlock.class).option(LimitSpeedBlock.KEEPS_MOVING, true).input("limit", 3f).input("least", 2f))) {
            near(ctx, "what stands still stays", 0, max(sim.run(0.5).particles(), VfxSwarmsScenario::speed), 1e-6);
        }
    }

    private static VfxSim carried(boolean world, double step, ListValue way, boolean round, float around) {
        return sim(400, world, system -> {
            system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.BOX.id()).input("size", new Vector3f(0, 2, 2)).input("center", way.items().isEmpty() ? new Vector3f() : at(way.items().getFirst()));
            system.update(FollowPathBlock.class).option(PathBlock.ROUNDED, round).option(PathBlock.CLOSED, round).input("list", way).input("speed", 4f)
                    .input("radius", 0.5f).input("pull", 3f).input("drag", 5f).input("around", around);
        }).step(step);
    }

    private static Vector3f at(Vector4f place) {
        return new Vector3f(place.x, place.y, place.z);
    }

    private static void followsPath(TestContext ctx) {
        var corner = new ListValue(List.of(new Vector4f(0, 0, 0, 1), new Vector4f(10, 0, 0, 1), new Vector4f(10, 0, 10, 2), new Vector4f(10, 0, 30, 0)));
        for (var step : STEPS) {
            try (var sim = carried(true, step, corner, false, 0)) {
                var particles = sim.run(1.6).particles();
                near(ctx, "as fast along it as it is told", 4, mean(particles, p -> p.get("velocity", 0)), 0.02);
                ctx.check("back in from the sides", max(particles, p -> Math.hypot(z(p, 1), z(p, 2))) < 0.54, "less than 0.54", max(particles, p -> Math.hypot(z(p, 1), z(p, 2))));
                ctx.check("those inside are left alone", min(particles, p -> Math.hypot(z(p, 1), z(p, 2))) < 0.2, "less than 0.2", min(particles, p -> Math.hypot(z(p, 1), z(p, 2))));
                particles = sim.run(2.4).particles();
                near(ctx, "round the corner", 4, mean(particles, p -> p.get("velocity", 2)), 0.02);
                near(ctx, "on the other leg", 10, mean(particles, p -> z(p, 0)), 0.8);
            }
            var ring = new ListValue(IntStream.range(0, 8).mapToObj(i -> new Vector4f((float) Math.cos(i * Math.PI / 4) * 5, 0, (float) Math.sin(i * Math.PI / 4) * 5, 1)).toList());
            try (var sim = carried(false, step, ring, true, 0)) {
                for (int i = 0; i < 4; i++) {
                    var particles = sim.run(4.1).particles();
                    ctx.check("round and round", max(particles, p -> Math.hypot(Math.hypot(z(p, 0), z(p, 2)) - 5, z(p, 1))) < 1, "less than 1", max(particles, p -> Math.hypot(Math.hypot(z(p, 0), z(p, 2)) - 5, z(p, 1))));
                    near(ctx, "never slower", 4, mean(particles, VfxSwarmsScenario::speed), 0.15);
                }
            }
            try (var sim = carried(true, step, corner, false, 2)) {
                var particles = sim.run(1.6).particles();
                var far = particles.stream().filter(p -> Math.hypot(z(p, 1), z(p, 2)) > 0.45).toList();
                near(ctx, "turning about it", 2, mean(far, p -> (z(p, 1) * p.get("velocity", 2) - z(p, 2) * p.get("velocity", 1)) / Math.hypot(z(p, 1), z(p, 2))), 0.15);
            }
        }
        try (var sim = carried(true, VfxSim.STEP, corner, false, 0).at(new Matrix4f().rotateY((float) Math.PI / 2), new Vector3d())) {
            near(ctx, "where the object has it", -4, mean(sim.run(1.6).particles(), p -> p.get("velocity", 2)), 0.02);
        }
        var doubled = new ListValue(List.of(new Vector4f(0, 0, 0, 1), new Vector4f(0, 0, 0, 1), new Vector4f(5, 0, 0, 1), new Vector4f(5, 0, 0, 1), new Vector4f(20, 0, 0, 1), new Vector4f(20, 0, 0, 1)));
        for (var round : new boolean[]{false, true}) {
            try (var sim = sim(400, true, system -> {
                system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.BOX.id()).input("size", new Vector3f(1));
                system.update(FollowPathBlock.class).option(PathBlock.ROUNDED, round).input("list", doubled).input("speed", 4f);
            })) {
                var particles = sim.run(3).particles();
                near(ctx, "on past places that are there twice", 4, min(particles, p -> p.get("velocity", 0)), 1);
            }
        }
        try (var sim = carried(true, VfxSim.STEP, ListValue.EMPTY, false, 0)) {
            near(ctx, "no way, no current", 0, max(sim.run(0.5).particles(), VfxSwarmsScenario::speed), 1e-6);
        }
    }

    private static VfxSim flyers(TestContext ctx, boolean world, double step, float strength, float brake, String turns, Matrix4f pose) {
        return sim(2000, world, system -> {
            system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.BOX.id()).input("size", new Vector3f(1, 4, 4)).input("center", new Vector3f(-4, 4, 0));
            system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(5, 0, 0));
            system.start(SetAttributeBlock.Size.class).input("value", 0.2f);
            if (strength > 0) {
                system.update(SteerClearBlock.class).option(SteerClearBlock.WAYS, turns).input("ahead", 3f).input("strength", strength).input("brake", brake);
            }
            system.update(CollideBlocksBlock.class);
        }).step(step).in(ctx.level(), ground()).at(pose, ground());
    }

    private static double touched(List<Particle> particles) {
        return mean(particles, p -> p.get("collisions") > 0 ? 1 : 0);
    }

    private static void steersClear(TestContext ctx) {
        try (var sim = flyers(ctx, true, VfxSim.STEP, 0, 0, SteerClearBlock.ANY_WAY, new Matrix4f())) {
            near(ctx, "without it all of them hit the wall", 1, touched(sim.run(3).particles()), 0);
        }
        var turned = new Matrix4f().translate(0, 9, 0).rotateX((float) Math.PI).scale(1.2f);
        double[] far = new double[STEPS.length];
        for (int i = 0; i < STEPS.length; i++) {
            for (var turns : List.of(SteerClearBlock.ANY_WAY, SteerClearBlock.ON_THE_LEVEL)) {
                try (var sim = flyers(ctx, true, STEPS[i], 2.5f, 0, turns, new Matrix4f())) {
                    var particles = sim.run(3).particles();
                    near(ctx, turns + ": no one touches anything", 0, touched(particles), 0.002);
                    near(ctx, "as fast as before", 5, min(particles, VfxSwarmsScenario::speed), 0.05);
                    near(ctx, "no faster either", 5, max(particles, VfxSwarmsScenario::speed), 0.05);
                    if (turns.equals(SteerClearBlock.ON_THE_LEVEL)) near(ctx, "neither up nor down", 0, max(particles, p -> Math.abs(p.get("velocity", 1))), 1e-3);
                    else far[i] = mean(particles, p -> p.get("position", 0));
                }
            }
        }
        near(ctx, "the same at any frame rate", far[0], far[1], 0.6);
        try (var sim = flyers(ctx, false, VfxSim.STEP, 2.5f, 0, SteerClearBlock.ANY_WAY, turned)) {
            near(ctx, "in the space of a turned and larger object", 0, touched(sim.run(3).particles()), 0.002);
        }
        try (var fast = flyers(ctx, true, VfxSim.STEP, 2.5f, 0, SteerClearBlock.ANY_WAY, new Matrix4f());
             var slow = flyers(ctx, true, VfxSim.STEP, 2.5f, 3, SteerClearBlock.ANY_WAY, new Matrix4f())) {
            double before = mean(fast.run(1.6).particles(), VfxSwarmsScenario::speed), after = mean(slow.run(1.6).particles(), VfxSwarmsScenario::speed);
            ctx.check("brakes", after < before * 0.95, "less than " + before * 0.95, after);
        }
    }

    private static VfxSim passing(TestContext ctx, float z, boolean entities) {
        return sim(500, true, system -> {
            system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.BOX.id()).input("size", new Vector3f(0.1f, 0.4f, 0.4f)).input("center", new Vector3f(-5, 1, z));
            system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(4, 0, 0));
            system.start(SetAttributeBlock.Size.class).input("value", 0.1f);
            var steer = system.update(SteerClearBlock.class).option(RaycastWorldNode.ENTITIES, entities);
            if (entities) steer.option(EntityOptions.RANGE, 24f);
            steer.input("ahead", 2.5f).input("radius", 0.2f);
        }).step(1 / 60.0).in(ctx.level(), ground());
    }

    private static void goesRound(TestContext ctx) {
        try (var sim = passing(ctx, 8, false)) {
            double nearest = 1e9;
            for (int i = 0; i < 120; i++) nearest = Math.min(nearest, min(sim.run(1 / 60.0).particles(), p -> Math.max(Math.abs(p.get("position", 0)), Math.abs(p.get("position", 2) - 8))));
            ctx.check("round a pillar", nearest > 0.52, "over 0.52", nearest);
            ctx.check("and on", mean(sim.particles(), p -> p.get("position", 0)) > 1, "over 1", mean(sim.particles(), p -> p.get("position", 0)));
        }
        for (var seen : new boolean[]{false, true}) {
            try (var sim = passing(ctx, -6, seen)) {
                double nearest = 1e9;
                for (int i = 0; i < 120; i++) nearest = Math.min(nearest, min(sim.run(1 / 60.0).particles(), p -> p.get("position", 1) > 1.9 ? 9 : Math.max(Math.abs(p.get("position", 0)), Math.abs(p.get("position", 2) + 6))));
                if (seen) ctx.check("round somebody", nearest > 0.27, "over 0.27", nearest);
                else ctx.check("through somebody it is not told of", nearest < 0.1, "less than 0.1", nearest);
            }
        }
    }

    private static VfxSim walkers(TestContext ctx, boolean world, double step, float z, float climb, Matrix4f pose) {
        return sim(200, world, system -> {
            system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.BOX.id()).input("size", new Vector3f(0.5f, 0.5f, 0.5f)).input("center", new Vector3f(-4, 1, z));
            system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(4, 0, 0));
            system.update(CrawlBlock.class).input("climbs", climb);
        }).step(step).in(ctx.level(), ground()).at(pose, ground());
    }

    private static double z(Particle p, int axis) {
        return p.get("position", axis);
    }

    private static void crawls(TestContext ctx) {
        for (var step : STEPS) {
            try (var sim = walkers(ctx, true, step, 0, 20, new Matrix4f())) {
                var particles = sim.run(1).particles();
                near(ctx, "comes down on the floor", 0.05, max(particles, p -> z(p, 1)), 2e-3);
                near(ctx, "and stays on it", 0.05, min(particles, p -> z(p, 1)), 2e-3);
                near(ctx, "as fast as it was", 4, min(particles, VfxSwarmsScenario::speed), 0.01);
                particles = sim.run(3).particles();
                near(ctx, "then up the wall", 6.45, min(particles, p -> z(p, 0)), 2e-3);
                near(ctx, "as far as the way is long", 16, mean(particles, p -> z(p, 0) + 4 + z(p, 1)), 0.4);
                near(ctx, "no slower for that", 4, min(particles, p -> p.get("velocity", 1)), 0.01);
                near(ctx, "with its feet on it", -1, max(particles, p -> p.get("direction", 0)), 1e-3);
            }
            try (var sim = walkers(ctx, true, step, 0, 3, new Matrix4f())) {
                var particles = sim.run(4).particles();
                near(ctx, "but not up one that is too high", 0.05, max(particles, p -> z(p, 1)), 2e-3);
                near(ctx, "it turns back there", -4, max(particles, p -> p.get("velocity", 0)), 0.01);
            }
            try (var sim = walkers(ctx, true, step, 4, 3, new Matrix4f())) {
                double highest = 0, lowest = 9;
                for (int i = 0; i < 40; i++) {
                    var particles = sim.run(0.05).particles();
                    highest = Math.max(highest, max(particles, p -> z(p, 1)));
                    if (i > 20) lowest = Math.min(lowest, min(particles, p -> z(p, 1)));
                }
                near(ctx, "over a step", 1.05, sim.particles().stream().noneMatch(p -> z(p, 0) > 1.6) ? 0 : highest, 0.55);
                near(ctx, "and down behind it", 0.05, lowest, 2e-3);
                var particles = sim.run(1).particles();
                near(ctx, "all of them", 0.05, max(particles, p -> z(p, 0) > 6.4 ? 0.05 : z(p, 1)), 2e-3);
                ctx.check("on the far side", min(particles, p -> z(p, 0)) > 1.5, "over 1.5", min(particles, p -> z(p, 0)));
            }
        }
        try (var sim = walkers(ctx, false, VfxSim.STEP, 0, 20, new Matrix4f().rotateY((float) Math.PI).scale(1.5f))) {
            near(ctx, "under a turned and larger object", 0.05, max(sim.run(1).particles(), p -> z(p, 1)), 2e-3);
        }
    }

    private static void brighter(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            var system = graph.system().capacity(8192).world();
            system.spawn(SpawnBurstBlock.class).input("count", 400f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.BOX.id()).input("size", new Vector3f(8, 4, 8)).input("center", new Vector3f(-7.5f, 3, -7.5f));
            var light = graph.node(LightAtNode.class).option(LightAtNode.SLOPE, true);
            graph.connect(light.model(), "towardLamps", system.update(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "direction").model(), "value");
            system.output(QuadOutputContext.class);
        }).in(ctx.level(), ground())) {
            var particles = sim.run(1).particles();
            var lamp = new Vector3d(-8, 2.5, -8);
            double wrong = mean(particles, p -> {
                var to = new Vector3d(lamp).sub(z(p, 0), z(p, 1), z(p, 2));
                return to.length() < 1.5 || to.dot(p.get("direction", 0), p.get("direction", 1), p.get("direction", 2)) > 0 ? 0 : 1;
            });
            near(ctx, "towards the lamp", 0, wrong, 0.01);
            ctx.check("by a level each block", mean(particles, p -> VfxSim.length(p, "direction")) > 0.8, "over 0.8", mean(particles, p -> VfxSim.length(p, "direction")));
        }
    }
}
