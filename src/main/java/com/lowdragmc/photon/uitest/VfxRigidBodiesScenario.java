package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.GraphLogger;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Box;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.physics.RigidBodies;
import com.lowdragmc.photon.client.physics.RigidShape;
import com.lowdragmc.photon.client.vfx.data.BodyData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBodiesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidBlock;
import com.lowdragmc.photon.client.vfx.graph.block.RigidBodyOptions;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StirBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TakeAlongBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBodiesNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastWorldNode;
import com.lowdragmc.photon.uitest.VfxRigidSite.Kind;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11C;

import static com.lowdragmc.photon.uitest.VfxSim.*;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

/** Particles, gases and liquids among the rigid bodies of MineBox3D, and what is left of all that without it. */
@LDLRegisterClient(name = "vfx_rigid_bodies", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxRigidBodiesScenario implements UIScenario {
    private static final float RADIUS = 0.1f;
    private static final double APART = 6;
    private static final Kind[] KINDS = Kind.values();

    private static final AtomicReference<BlockPos> MIDDLE = new AtomicReference<>();

    /** Far enough above everything, or far away from everything. */
    private Vector3d origin;
    private VfxRigidSite site;

    @Override
    public void define(ScenarioBuilder s) {
        s.step("where", ctx -> {
            var player = Objects.requireNonNull(Minecraft.getInstance().player);
            origin = new Vector3d(Math.floor(player.getX()), 250, Math.floor(player.getZ()));
            ctx.log(RigidBodies.isSupported() ? "MineBox3D is there" : "MineBox3D is not there");
        });
        if (!RigidBodies.isSupported()) {
            s.step("without it nothing fails", this::without);
            return;
        }
        s.step("nobody makes a world for them", ctx -> ctx.check("asking alone", RigidBodies.within(ctx.level(), around(20), 1).isEmpty()));
        each(s, "near");
        s.step("sensors and those far away", this::others)
                .step("what is inside of them", this::smoke)
                .step("water around them", this::liquid)
                .step("one that moves", this::start)
                .ticks(3)
                .step("how fast it is where", this::moving)
                .step("it takes the air along", this::takeAlong)
                .step("and stirs a grid", this::stir)
                .step("more of them than there is room for", this::many)
                .step("as many meshes", ctx -> {
                    clear();
                    site = new VfxRigidSite(ctx.level(), origin);
                    site.meshes(RigidBodies.MOST);
                })
                .timeoutMs(20_000).waitUntil("they are ready", ctx -> shapes(ctx).size() == RigidBodies.MOST)
                .step("what they cost", this::cost)
                .step("far from the middle of the world", ctx -> {
                    clear();
                    origin = new Vector3d(4_000_000, 250, -7_000_000);
                });
        each(s, "far");
        s.step("the old particles", this::old)
                .server("a floor", sc -> {
                    var middle = LightSite.claim(sc.player()).above(40);
                    MIDDLE.set(middle);
                    build(sc.level(), middle, Blocks.STONE);
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    sc.player().teleportTo(sc.level(), middle.getX() + 0.5, middle.getY() + 4, middle.getZ() - 6.5, 0, 28);
                })
                .serverTicks(20)
                .timeoutMs(20_000).waitUntil("it is there", ctx -> ctx.level().getBlockState(MIDDLE.get().offset(8, -1, 8)).is(Blocks.STONE))
                .step("a heap falls into the rain", this::rain)
                .ticks(25)
                .screenshot("falling")
                .ticks(90)
                .screenshot("lying")
                .step("nobody is in one of them", this::rained)
                .step("smoke through the heap", this::fog)
                .ticks(60)
                .screenshot("smoke")
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> {
                    VfxTest.clean();
                    VfxRigidSite.outline(false);
                    clear();
                })
                .server("put the player back", sc -> {
                    if (MIDDLE.get() == null) return;
                    build(sc.level(), MIDDLE.get(), Blocks.AIR);
                    LightSite.release(sc.player());
                });
    }

    private void each(ScenarioBuilder s, String where) {
        s.step("one of each " + where, ctx -> {
                    site = new VfxRigidSite(ctx.level(), origin);
                    for (int i = 0; i < KINDS.length; i++) site.add(KINDS[i], place(i), 0, 0);
                })
                .timeoutMs(20_000).waitUntil("their meshes are ready", ctx -> shapes(ctx).size() == KINDS.length)
                .step("rays at them " + where, this::rays)
                .step("they are in the way " + where, this::fall);
    }

    private void clear() {
        if (site != null) site.clear();
        site = null;
    }

    private static double place(int kind) {
        return (kind - KINDS.length / 2) * APART;
    }

    private static int kindAt(double x) {
        return Math.clamp(Math.round(x / APART) + KINDS.length / 2, 0, KINDS.length - 1);
    }

    private AABB around(double range) {
        return new AABB(origin.x, origin.y, origin.z, origin.x, origin.y, origin.z).inflate(range);
    }

    /** From the left to the right. */
    private List<RigidShape> shapes(TestContext ctx) {
        var shapes = new ArrayList<>(RigidBodies.within(ctx.level(), around(64), 1));
        shapes.sort(Comparator.comparingDouble(shape -> shape.center().x));
        return shapes;
    }

    /** How far a place is from a shape, below zero inside. */
    private double away(RigidShape shape, Vector3f place) {
        var p = shape.turn().transformInverse(new Vector3f().set(new Vector3d(place).add(origin).sub(shape.center())));
        if (shape.surface() != null) return shape.surface().distance(p.x, p.y, p.z);
        if (shape.radius() > 0) return p.sub(0, Math.clamp(p.y, -shape.extent().y, shape.extent().y), 0).length() - shape.radius();
        var q = p.absolute().sub(shape.extent());
        return q.max(new Vector3f(), new Vector3f()).length() + Math.min(0, Math.max(q.x, Math.max(q.y, q.z)));
    }

    private static Vector3f vector(Particle p, String attribute) {
        return new Vector3f(p.get(attribute, 0), p.get(attribute, 1), p.get(attribute, 2));
    }

    private static VfxGraphs system(VFXGraph graph, int count) {
        return new VfxGraphs(graph).burst(count).capacity(count).start(SetAttributeBlock.Lifetime.class, 100f).start(SetAttributeBlock.Size.class, RADIUS * 2);
    }

    // ---- one of each -------------------------------------------------------------------------

    private void rays(TestContext ctx) {
        float reach = (float) (KINDS.length * APART / 2);
        for (boolean world : new boolean[]{false, true}) {
            try (var sim = new VfxSim(graph -> {
                var system = system(graph, 250_000).startBetween(SetAttributeBlock.Position.class, new Vector3f(-reach, -3, -3), new Vector3f(reach, 4, 3));
                VFXGraph.setOption(graph.addBlock(system.initialize, SpeedBlock.class), SpeedBlock.MODE, SpeedBlock.RANDOM);
                VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
                var direction = graph.addNode(GetAttributeNode.class, -600, 0);
                VFXGraph.setOption(direction, AttributeOption.ATTRIBUTE, "velocity");
                var ray = graph.addNode(world ? RaycastWorldNode.class : RaycastBodiesNode.Rigid.class, -300, 0);
                if (world) {
                    VFXGraph.setOption(ray, RaycastWorldNode.BLOCKS, false);
                    VFXGraph.setOption(ray, RaycastWorldNode.ENTITIES, false);
                    VFXGraph.setOption(ray, RaycastWorldNode.RIGID_BODIES, true);
                    system.store(ray, "kind", "alpha");
                }
                VFXGraph.setOption(ray, "range", 64f);
                VFXGraph.setInput(ray, "distance", 5f);
                graph.connect(direction, GetAttributeNode.VALUE, ray, "direction");
                system.store(ray, "normal", "angle");
                system.store(ray, "away", "size");
            }).in(ctx.level(), origin)) {
                var shapes = shapes(ctx);
                int[] hits = new int[KINDS.length], wrong = new int[KINDS.length], turned = new int[KINDS.length];
                double[] off = new double[KINDS.length];
                int kinds = 0;
                for (var p : sim.run(0.1).particles()) {
                    var from = vector(p, "position");
                    int kind = kindAt(from.x);
                    // Box3D lets one out that begins inside
                    if (away(shapes.get(kind), from) < 0.01) continue;
                    var way = vector(p, "velocity").normalize(5);
                    var real = site.ray(from, way);
                    double found = p.get("size");
                    if (world && Math.round(p.get("color", 3)) != (found < 4.999 ? 5 : 0) && Math.abs(found - 4.999) > 0.005) kinds++;
                    if (real == null && found > 4.999) continue;
                    // a sheet of ours is not as thin as its, and reaches a little farther to the sides
                    var there = new Vector3f(way).mul((float) Math.min(found, real == null ? 5 : real.away()) / 5).add(from);
                    kind = kindAt(there.x);
                    if (KINDS[kind] == Kind.GROUND && (way.y > 0 || from.y < 0.5 || !isOnGround(there, 0.2f))) continue;
                    if (KINDS[kind] == Kind.GROUND && real == null && isGroundAbove(there)) continue;
                    hits[kind]++;
                    if (real != null) off[kind] += Math.min(0.1, Math.abs(real.away() - found));
                    boolean measured = kind >= Kind.MESH.ordinal();
                    if (!fits(from, way, found, null, measured ? 0.06f : 0.005f)) wrong[kind]++;
                    else if (!fits(from, way, found, vector(p, "angle"), measured ? 0.06f : 0.005f)) turned[kind]++;
                }
                for (int i = 0; i < KINDS.length; i++) {
                    ctx.log("%s: %d rays hit it, %d elsewhere, on average %.5f off, %d with another normal".formatted(KINDS[i], hits[i], wrong[i], off[i] / hits[i], turned[i]));
                    ctx.check(KINDS[i] + ": hit where Box3D says", hits[i] > 700 && wrong[i] <= hits[i] * 0.004, "hardly any elsewhere", wrong[i] + " of " + hits[i]);
                    ctx.check(KINDS[i] + ": on average", off[i] / hits[i] < (i >= Kind.MESH.ordinal() ? 0.01 : 0.0005), "hardly off", off[i] / hits[i]);
                    ctx.check(KINDS[i] + ": on the right side", turned[i] <= hits[i] * 0.01, "hardly any turned", turned[i] + " of " + hits[i]);
                }
                if (world) near(ctx, "what it hit is told", 0, kinds, 3);
            }
        }
    }

    private static boolean isOnGround(Vector3f place, float margin) {
        float x = place.x - (float) place(KINDS.length - 1);
        return x > margin && x < 4 - margin && place.z > margin && place.z < 4 - margin;
    }

    /** What comes in below the edge of the ground meets the back of ours, which is a little thick. */
    private boolean isGroundAbove(Vector3f place) {
        var hit = site.ray(new Vector3f(place).add(0, 1, 0), new Vector3f(0, -1, 0));
        return hit != null && hit.away() < 0.94;
    }

    /** Whether Box3D says the same about the ray or one right beside it: at an edge a hair decides between two sides, or a hit and none. */
    private boolean fits(Vector3f from, Vector3f way, double found, @Nullable Vector3f normal, float beside) {
        double least = 9, most = 0;
        boolean faces = false;
        for (int i = 0; i < 7; i++) {
            var start = new Vector3f(from);
            if (i < 6) start.setComponent(i / 2, start.get(i / 2) + (i % 2 == 0 ? beside : -beside));
            var hit = site.ray(start, way);
            least = Math.min(least, hit == null ? 5 : hit.away());
            most = Math.max(most, hit == null ? 5 : hit.away());
            faces |= normal == null || hit == null || hit.normal().dot(normal) > 0.7f;
        }
        return faces && found > least - beside && found < most + beside;
    }

    private void fall(TestContext ctx) {
        float reach = (float) (KINDS.length * APART / 2);
        for (float speed : new float[]{0, 150}) {
            try (var sim = new VfxSim(graph -> {
                var system = system(graph, 8000).start(SetAttributeBlock.Velocity.class, new Vector3f(0, -speed, 0))
                        .startBetween(SetAttributeBlock.Position.class, new Vector3f(-reach, 4, -2), new Vector3f(reach, 6, 2));
                VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
                var block = system.each(CollideBodiesBlock.Rigid.class);
                VFXGraph.setOption(block, "range", 64f);
                VFXGraph.setInput(block, "bounce", 0.3f);
                VFXGraph.setInput(block, "friction", 0f);
            }).in(ctx.level(), origin)) {
                var shapes = shapes(ctx);
                var closest = new double[KINDS.length];
                Arrays.fill(closest, 9);
                for (int i = 0; i < 60; i++) {
                    for (var p : sim.run(0.05).particles()) {
                        var place = vector(p, "position");
                        int kind = kindAt(place.x);
                        double away = away(shapes.get(kind), place);
                        if (KINDS[kind] == Kind.GROUND && !isOnGround(place, 0.2f)) continue;
                        closest[kind] = Math.min(closest[kind], away);
                    }
                }
                for (int i = 0; i < KINDS.length; i++) {
                    // at the sharp corner of a hull the planes are farther out than a ball is
                    ctx.check("%s at %.0f: none inside".formatted(KINDS[i], speed), closest[i] > RADIUS - 0.012 && (speed > 0 || closest[i] < RADIUS + 0.05), RADIUS, closest[i]);
                }
            }
        }
    }

    private void others(TestContext ctx) {
        int before = shapes(ctx).size();
        site.sensor(0, 4, 0);
        near(ctx, "a sensor is none", before, shapes(ctx).size(), 0);
        ctx.check("only those around", RigidBodies.within(ctx.level(), around(1), 1).stream().allMatch(shape -> Math.abs(shape.center().x - origin.x) < 4));
        var first = RigidBodies.within(ctx.level(), around(64), 1).getFirst();
        near(ctx, "the nearest is the first", 0, kindAt(first.center().x - origin.x) - KINDS.length / 2, 0);
        ctx.check("the same surface every time", shapes(ctx).get(Kind.HULL.ordinal()).surface() == shapes(ctx).get(Kind.HULL.ordinal()).surface());
    }

    // ---- gases and liquids -------------------------------------------------------------------

    private void smoke(TestContext ctx) {
        for (var kind : new Kind[]{Kind.HULL, Kind.MESH}) {
            int i = kind.ordinal();
            var shape = shapes(ctx).get(i);
            var middle = new Vector3d(shape.center());
            try (var sim = new VfxSim(graph -> {
                var system = VfxSmokeScenario.calm(graph);
                VfxSmokeScenario.set(system, SmokeOutputContext.RIGID, true);
                VfxSmokeScenario.set(system, SmokeOutputContext.RESOLUTION, 96);
                VFXGraph.setInput(system.output, "radius", 1.9f);
                VFXGraph.setInput(system.output, "heatRate", 0f);
            }).in(ctx.level(), middle).step(0.025)) {
                var grid = VfxSmokeScenario.grid(sim.run(0.1));
                var solid = new VfxSmokeScenario.Cells(grid.solid());
                var smoke = new VfxSmokeScenario.Cells(grid.smoke());
                double cell = grid.place().cell, taken = 0, wanted = 0, within = 0;
                for (int z = 1; z < grid.depth - 1; z++) for (int y = 1; y < grid.height - 1; y++) for (int x = 1; x < grid.width - 1; x++) {
                    var place = new Vector3f((float) ((x + 0.5) * cell), (float) ((y + 0.5) * cell), (float) ((z + 0.5) * cell)).sub((float) (grid.width * cell / 2), (float) (grid.height * cell / 2), (float) (grid.depth * cell / 2));
                    double away = away(shape, place.add(new Vector3f().set(new Vector3d(middle).sub(origin))));
                    if (away < 0) wanted++;
                    if (Math.round(solid.get(x, y, z, 0) * 255) >= 2 + 2 * BodyData.MOST) taken++;
                    if (away < -cell) within = Math.max(within, smoke.get(x, y, z, 3));
                }
                near(ctx, kind + ": as many cells as are in it", wanted, taken, wanted * 0.01);
                near(ctx, kind + ": no smoke in it", 0, within, 0);
            }
        }
    }

    private void liquid(TestContext ctx) {
        var shape = shapes(ctx).get(Kind.MESH.ordinal());
        // it stands in the middle of the tank
        var bottom = new Vector3d(shape.center()).sub(0, 1, 0);
        for (boolean rigid : new boolean[]{false, true}) {
            try (var sim = VfxSim.keeping(graph -> {
                var liquid = VfxLiquidScenario.liquid(VfxLiquidScenario.tank(graph, 65536, new Vector3f(-2, 0, -1), new Vector3f(-1.4f, 3, 1)));
                VFXGraph.setOption(liquid, LiquidBlock.BLOCKS, false);
                VFXGraph.setOption(liquid, LiquidBlock.RIGID, rigid);
                VFXGraph.setOption(liquid, LiquidBlock.RESOLUTION, 64);
            }).in(ctx.level(), bottom).step(1 / 60.0)) {
                int in = 0;
                for (var p : sim.run(2).particles()) if (away(shape, vector(p, "position").add(new Vector3f().set(new Vector3d(bottom).sub(origin)))) < -0.08) in++;
                ctx.log((rigid ? "with" : "without") + " rigid bodies " + in + " drops are where the mesh is");
                ctx.check(rigid ? "none in the mesh" : "it flows through unless told otherwise", rigid ? in < 20 : in > 500, rigid ? "< 20" : "> 500", in);
            }
        }
    }

    // ---- those that move ---------------------------------------------------------------------

    private void start(TestContext ctx) {
        clear();
        site = new VfxRigidSite(ctx.level(), origin);
        site.spinning(0, 0, 0);
    }

    private void moving(TestContext ctx) {
        var shape = shapes(ctx).getFirst();
        ctx.log("it goes at %s and turns by %s".formatted(shape.velocity(), shape.spin()));
        near(ctx, "how fast it goes", 0, shape.velocity().distance(new Vector3f(2, 1, 0)), 0.02);
        near(ctx, "and turns", 0, shape.spin().distance(new Vector3f(0, 3, 0)), 0.02);
        var at = new Vector3f().set(new Vector3d(shape.center()).sub(origin)).add(0.6f, 3, 0);
        try (var sim = new VfxSim(graph -> {
            var system = system(graph, 1).start(SetAttributeBlock.Position.class, at);
            VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
            var ray = graph.addNode(RaycastBodiesNode.Rigid.class, -300, 0);
            system.store(ray, "velocity", "scale");
            system.store(ray, "away", "size");
        }).in(ctx.level(), origin)) {
            var p = sim.run(0.05).particles().getFirst();
            near(ctx, "down to it", 2.5, p.get("size"), 1e-3);
            near(ctx, "how fast it is there", 0, vector(p, "scale").distance(new Vector3f(2, 1, -1.8f)), 0.03);
        }
        near(ctx, "for the old particles in a tick", 0.1, shape.target().mx, 0.001);
    }

    private void takeAlong(TestContext ctx) {
        var shape = shapes(ctx).getFirst();
        var center = new Vector3f().set(new Vector3d(shape.center()).sub(origin));
        for (var by : new String[]{RigidBodyOptions.RIGID_BODIES, TakeAlongBlock.ENTITIES}) {
            try (var sim = new VfxSim(graph -> {
                var system = system(graph, 500).startBetween(SetAttributeBlock.Position.class, new Vector3f(center).add(0.6f, -0.3f, -0.3f), new Vector3f(center).add(0.8f, 0.3f, 0.3f));
                VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
                var block = system.each(TakeAlongBlock.class);
                VFXGraph.setOption(block, TakeAlongBlock.BY, by);
                VFXGraph.setInput(block, "aside", 0f);
            }).in(ctx.level(), origin)) {
                double along = mean(sim.run(1).particles(), p -> p.get("velocity", 0));
                near(ctx, "how fast the air is around it, by " + by, by.equals(TakeAlongBlock.ENTITIES) ? 0 : 2, along, 0.15);
            }
        }
    }

    private void stir(TestContext ctx) {
        var shape = shapes(ctx).getFirst();
        for (boolean rigid : new boolean[]{true, false}) {
            try (var sim = new VfxSim(graph -> {
                var grid = graph.system().grid(32, 1, 32, new Vector3f(8, 1, 8));
                grid.update(StirBlock.class).option(StirBlock.BY, rigid ? RigidBodyOptions.RIGID_BODIES : StirBlock.ENTITIES).input("strength", 100f);
                grid.output(QuadOutputContext.class);
            }).in(ctx.level(), new Vector3d(shape.center()))) {
                double in = 0, out = 0;
                int count = 0;
                for (var p : sim.run(0.5).particles()) {
                    double far = Math.hypot(p.get("position", 0), p.get("position", 2));
                    if (far < 0.8) {
                        in += p.get("velocity", 0);
                        count++;
                    } else if (far > 2.5) out = Math.max(out, vector(p, "velocity").length());
                }
                near(ctx, "how fast what is in it goes", rigid ? 2 : 0, in / count, 0.05);
                near(ctx, "and what is not", 0, out, 1e-3);
            }
        }
    }

    private void many(TestContext ctx) {
        clear();
        site = new VfxRigidSite(ctx.level(), origin);
        var random = new Random(1);
        for (int i = 0; i < 400; i++) {
            double x = random.nextDouble(-15, 15), y = random.nextDouble(-15, 15), z = random.nextDouble(-15, 15);
            site.still(x, y, z, i % 2 == 0);
        }
        var shapes = RigidBodies.within(ctx.level(), around(16), 1);
        near(ctx, "as many as there is room for", RigidBodies.MOST, shapes.size(), 0);
        double farthest = shapes.stream().mapToDouble(shape -> new Vector3d(shape.center()).distance(origin)).max().orElse(99);
        ctx.check("the nearest", farthest < 12, "< 12", farthest);
        long before = System.nanoTime();
        for (int i = 0; i < 100; i++) RigidBodies.within(ctx.level(), around(16), 1);
        double each = (System.nanoTime() - before) / 1e8;
        ctx.log("%.3f ms to find them among 400".formatted(each));
        ctx.check("in no time", each < 1, "< 1 ms", each);
        cost(ctx);
    }

    private void cost(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = system(graph, 1_000_000).startBetween(SetAttributeBlock.Position.class, new Vector3f(-8), new Vector3f(8));
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
            system.each(CollideBodiesBlock.Rigid.class);
        }).in(ctx.level(), origin)) {
            sim.run(0.1);
            GL11C.glFinish();
            long before = System.nanoTime();
            sim.run(20 * STEP);
            GL11C.glFinish();
            ctx.log("%.3f ms a step for a million particles and %d bodies".formatted((System.nanoTime() - before) / 2e7, shapes(ctx).size()));
        }
    }

    // ---- the old particles -------------------------------------------------------------------

    private void old(TestContext ctx) {
        for (boolean on : new boolean[]{false, true}) {
            var emitter = new ParticleEmitter();
            var config = emitter.config;
            config.setLooping(false);
            config.setDuration(100_000);
            config.setStartLifetime(NumberFunction.constant(100_000));
            config.setStartSize(new NumberFunction3(RADIUS * 2, RADIUS * 2, RADIUS * 2));
            config.setStartSpeed(NumberFunction.constant(0));
            config.setMaxParticles(4000);
            config.setSimulationSpace(ParticleConfig.Space.World);
            config.emission.setEmissionRate(NumberFunction.constant(0));
            var burst = new EmissionSetting.Burst();
            burst.time = 0;
            burst.cycles = 1;
            burst.setCount(NumberFunction.constant(4000));
            config.emission.getBursts().add(burst);
            config.shape.setShape(new Box());
            config.shape.setScale(new NumberFunction3(KINDS.length * APART, 0, 3));
            config.setGravityModifier(NumberFunction.constant(1));
            config.physics.setEnable(true);
            config.physics.setBounceChance(NumberFunction.constant(0));
            config.physics.collision.setRigidBodies(on);
            var rig = new CollisionFeaturesScenario.Rig(ctx.level(), new Vector3f((float) origin.x, (float) origin.y + 4, (float) origin.z), emitter);
            try {
                var shapes = shapes(ctx);
                var playing = rig.runtime.objects.values().stream().filter(ParticleEmitter.class::isInstance).map(ParticleEmitter.class::cast).findFirst().orElseThrow();
                var closest = new double[KINDS.length];
                Arrays.fill(closest, 9);
                for (int tick = 0; tick < 40; tick++) {
                    rig.tick(1);
                    for (var queue : playing.getParticles().values()) {
                        for (var particle : queue) {
                            if (!(particle instanceof TileParticle tile)) continue;
                            var place = new Vector3f().set(playing.fxToWorld(tile.getFxPos(1), new Vector3d()).sub(origin));
                            int kind = kindAt(place.x);
                            if (KINDS[kind] == Kind.GROUND && !isOnGround(place, 0.2f)) continue;
                            closest[kind] = Math.min(closest[kind], away(shapes.get(kind), place));
                        }
                    }
                }
                for (int i = 0; i < KINDS.length; i++) {
                    if (on) ctx.check(KINDS[i] + " keeps the old ones out, too", closest[i] > RADIUS - 0.03 && closest[i] < RADIUS + 0.2, RADIUS, closest[i]);
                    else ctx.check(KINDS[i] + " is nothing to them unless told so", closest[i] < 0, "< 0", closest[i]);
                }
            } finally {
                rig.remove();
            }
        }
    }

    // ---- as it is played ---------------------------------------------------------------------

    private static void build(ServerLevel level, BlockPos middle, Block block) {
        for (var pos : BlockPos.betweenClosed(middle.offset(-8, -1, -8), middle.offset(8, -1, 8))) level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private void rain(TestContext ctx) {
        clear();
        var middle = MIDDLE.get();
        origin = new Vector3d(middle.getX() + 0.5, middle.getY(), middle.getZ() + 0.5);
        site = new VfxRigidSite(ctx.level(), origin);
        site.heap(12);
        VfxRigidSite.outline(true);
        ctx.put("rain", VfxTest.playing(VfxTest.play(ctx, middle, VfxTest.emitter(VfxTest.graph("rigid_rain", graph -> {
            var system = system(graph, 60_000).space(VFXSpace.WORLD.id()).start(SetAttributeBlock.Size.class, 0.06f)
                    .start(SetAttributeBlock.Color.class, new HDRColor(new Vector4f(0.25f, 0.65f, 1, 1), 1))
                    .startBetween(SetAttributeBlock.Position.class, new Vector3f(-3, 6, -3), new Vector3f(5, 40, 3));
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
            var block = system.each(CollideBodiesBlock.Rigid.class);
            VFXGraph.setInput(block, "bounce", 0.2f);
            VFXGraph.setInput(block, "friction", 0.05f);
        })))));
    }

    private void rained(TestContext ctx) {
        var instance = ctx.<VFXEmitter>get("rain").instance();
        var shapes = shapes(ctx);
        var from = new Vector3f().set(new Vector3d(instance.latestPose().origin()).sub(origin));
        int inside = 0, low = 0, count = 0;
        for (var p : VfxSim.particles(instance, 0)) {
            var place = vector(p, "position").add(from);
            count++;
            if (place.y < 6) low++;
            // what lies under one that fell on it has no way out
            if (shapes.stream().anyMatch(shape -> away(shape, place) < -0.04)) inside++;
        }
        ctx.log("%d shapes, %d of %d came down, %d are inside of one".formatted(shapes.size(), low, count, inside));
        ctx.check("the heap, the floor and the mesh", shapes.size() == 14, 14, shapes.size());
        ctx.check("they came down", low > count * 0.9, "most", low);
        ctx.check("none is inside", inside < 10, "< 10", inside);
    }

    private void fog(TestContext ctx) {
        VfxTest.stop();
        VfxTest.play(ctx, MIDDLE.get(), VfxTest.emitter(VfxTest.graph("rigid_smoke", graph -> {
            var system = new VfxGraphs(graph, SmokeOutputContext.class).burst(300).capacity(300).space(VFXSpace.WORLD.id())
                    .start(SetAttributeBlock.Lifetime.class, 100f)
                    .startBetween(SetAttributeBlock.Position.class, new Vector3f(-2, 3.2f, -1.5f), new Vector3f(2, 3.4f, 1.5f));
            VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
            VfxSmokeScenario.set(system, SmokeOutputContext.RIGID, true);
            VfxSmokeScenario.set(system, SmokeOutputContext.BOX_SIZE, new Vector3f(10, 4, 8));
            VfxSmokeScenario.set(system, SmokeOutputContext.BOX_CENTER, new Vector3f(0, 2, 0));
            VfxSmokeScenario.set(system, SmokeOutputContext.RESOLUTION, 128);
            VfxSmokeScenario.set(system, SmokeOutputContext.WEIGHT, 4f);
            VFXGraph.setInput(system.output, "heatRate", 0f);
            VFXGraph.setInput(system.output, "radius", 0.3f);
        })));
    }

    // ---- without -----------------------------------------------------------------------------

    private static List<String> said(Consumer<VFXGraph> build) {
        var graph = new VFXGraph(false);
        build.accept(graph);
        var log = new GraphLogger();
        graph.onGraphChanged(log);
        return log.getEntries().stream().map(entry -> entry.message().getContents() instanceof TranslatableContents text ? text.getKey() : "").filter("vfx.warn.no_rigid_bodies"::equals).toList();
    }

    private void without(TestContext ctx) {
        ctx.check("there are none", RigidBodies.within(ctx.level(), around(64), 1).isEmpty());
        Consumer<VFXGraph> build = graph -> {
            var system = system(graph, 100);
            system.each(CollideBodiesBlock.Rigid.class);
            VFXGraph.setOption(system.each(TakeAlongBlock.class), TakeAlongBlock.BY, RigidBodyOptions.RIGID_BODIES);
            var ray = graph.addNode(RaycastBodiesNode.Rigid.class, -300, 0);
            system.store(ray, "away", "size");
        };
        try (var sim = new VfxSim(build).in(ctx.level(), origin)) {
            var particles = sim.run(1).particles();
            near(ctx, "they live", 100, particles.size(), 0);
            near(ctx, "and hit nothing", 16, mean(particles, p -> p.get("size")), 0);
        }
        near(ctx, "the editor says so at each of the three", 3, said(build).size(), 0);
        near(ctx, "also once something else is deleted", 3, said(build.andThen(graph -> graph.graphModel.deleteNode(graph.addNode(RaycastBodiesNode.Rigid.class, 0, 0), true, true))).size(), 0);
        near(ctx, "but not to others", 0, said(graph -> system(graph, 100).each(CollideBodiesBlock.Colliders.class)).size(), 0);
    }
}
