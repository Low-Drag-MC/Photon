package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.nodes.input.basic.Vec3Node;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.graph.Per;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.BendBlock;
import com.lowdragmc.photon.client.vfx.graph.block.BranchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.JaggedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.RopeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sideways;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CountNode;
import com.lowdragmc.photon.client.vfx.graph.operator.DirectionNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastWorldNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShape;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** What lays strips out: ways, jags, branches, stalks in the wind and what is held; and rays, directions and groups. */
@LDLRegisterClient(name = "vfx_strip_shapes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxStripShapesScenario implements UIScenario {
    private static final int POINTS = 21;
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();

    @Override
    public void define(ScenarioBuilder s) {
        s.step("straight ways", VfxStripShapesScenario::straight)
                .step("ways that bow", VfxStripShapesScenario::bowed)
                .step("part of a way", VfxStripShapesScenario::parts)
                .step("through a list", VfxStripShapesScenario::through)
                .step("around shapes", VfxStripShapesScenario::around)
                .step("a way for single particles", VfxStripShapesScenario::single)
                .step("ways that move along, far out", VfxStripShapesScenario::moving)
                .step("jags", VfxStripShapesScenario::jags)
                .step("jags that change", VfxStripShapesScenario::restrikes)
                .step("jags do not add up", VfxStripShapesScenario::steady)
                .step("branches", VfxStripShapesScenario::branches)
                .step("branches that grow", VfxStripShapesScenario::growing)
                .step("branches without a trunk", VfxStripShapesScenario::orphans)
                .step("branches of who sets them off", VfxStripShapesScenario::offSource)
                .step("a tree in one emitter", VfxStripShapesScenario::tree)
                .step("stalks", VfxStripShapesScenario::stalks)
                .step("held", VfxStripShapesScenario::held)
                .step("directions", VfxStripShapesScenario::directions)
                .step("groups", VfxStripShapesScenario::groups)
                .step("strips alone have a place on them", VfxStripShapesScenario::mistakes)
                .server("a wall, water and someone", sc -> {
                    var origin = LightSite.claim(sc.player()).above(60);
                    ORIGIN.set(origin);
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    sc.player().teleportTo(sc.level(), origin.getX(), origin.getY() + 1, origin.getZ() - 18, 0, 0);
                    site(sc.level(), true);
                    var stand = EntityType.ARMOR_STAND.create(sc.level());
                    if (stand == null) return;
                    stand.moveTo(origin.getX() + 0.5, origin.getY(), origin.getZ() + 3.5, 0, 0);
                    stand.setNoGravity(true);
                    sc.level().addFreshEntity(stand);
                })
                .serverTicks(30).timeoutMs(20_000).waitUntil("they are there", ctx -> stands(ctx.level()).size() == 1
                        && ctx.level().getBlockState(ORIGIN.get().offset(0, 0, 6)).is(Blocks.STONE))
                .step("rays at whatever is there", VfxStripShapesScenario::rays)
                .step("stalks give way", VfxStripShapesScenario::givingWay)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("clean", ctx -> VfxTest.clean())
                .server("put the player back", sc -> {
                    stands(sc.level()).forEach(ArmorStand::discard);
                    site(sc.level(), false);
                    LightSite.release(sc.player());
                });
    }

    /** A floor, a wall behind it and water to the left. */
    private static void site(Level level, boolean there) {
        var origin = ORIGIN.get();
        for (var pos : BlockPos.betweenClosed(origin.offset(-6, -1, -2), origin.offset(6, 4, 6))) {
            int x = pos.getX() - origin.getX(), y = pos.getY() - origin.getY(), z = pos.getZ() - origin.getZ();
            var block = y == -1 || z == 6 ? Blocks.STONE : x == -5 && y == 0 && z > 0 ? Blocks.WATER : Blocks.AIR;
            level.setBlock(pos, (there ? block : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static List<ArmorStand> stands(Level level) {
        return level.getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(12));
    }

    // ---- what the graphs have in common --------------------------------------------------------

    private static VFXSystemBuilder strips(VFXGraph graph, int count) {
        var system = graph.system().strips(count, POINTS);
        system.spawn(SpawnBurstBlock.class).input("count", (float) count);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
        return system;
    }

    private static VfxSim sim(int count, Consumer<VFXSystemBuilder> more) {
        return VfxSim.keeping(graph -> {
            var system = strips(graph, count);
            more.accept(system);
            shown(system);
        });
    }

    private static VFXSystemBuilder.Node any(VFXSystemBuilder.Node block, String attribute) {
        return block.option(AttributeOption.ATTRIBUTE, attribute);
    }

    /** Has what nothing draws be there to look at. */
    private static void shown(VFXSystemBuilder system, String... more) {
        var graph = system.graph();
        for (var attribute : Stream.concat(Stream.of("direction", "stripShare", "stripGrown", "stripIndex", "stripPosition"), Stream.of(more)).toList()) {
            var type = VFXAttributes.byName(attribute).type();
            var value = any(graph.node(GetAttributeNode.class), attribute);
            var keep = system.stage(1).block(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, attribute)
                    .option(AttributeOption.TYPE, type == GlslType.VEC3 ? "Vec3" : type == GlslType.INT ? "Int" : "Float");
            graph.connect(value.model(), "value", keep.model(), "value");
        }
        system.output(QuadOutputContext.class);
    }

    private static VFXSystemBuilder.Node value(VFXSystemBuilder.Node node, VFXSystemBuilder system, String attribute) {
        var get = any(system.graph().node(GetAttributeNode.class), attribute);
        system.graph().connect(get.model(), "value", node.model(), "value");
        return node;
    }

    private static Vector3f vector(Particle p, String attribute) {
        return new Vector3f(p.get(attribute, 0), p.get(attribute, 1), p.get(attribute, 2));
    }

    private static Vector3f place(Particle p) {
        return vector(p, "position");
    }

    private static int strip(Particle p) {
        return (int) p.get("custom_stripIndex");
    }

    private static double along(Particle p) {
        return p.get("custom_stripPosition") / (POINTS - 1);
    }

    /** The points of a strip in their order. */
    private static List<Particle> strip(List<Particle> particles, int strip) {
        return particles.stream().filter(p -> strip(p) == strip).sorted(Comparator.comparingDouble(p -> p.get("custom_stripPosition"))).toList();
    }

    private static List<Integer> all(List<Particle> particles) {
        return particles.stream().map(VfxStripShapesScenario::strip).distinct().sorted().toList();
    }

    private static double length(List<Particle> strip) {
        double length = 0;
        for (int i = 1; i < strip.size(); i++) length += place(strip.get(i)).distance(place(strip.get(i - 1)));
        return length;
    }

    private static void near(TestContext ctx, String what, double expected, double got, double off) {
        ctx.check(what, Math.abs(expected - got) <= off, expected, got);
    }

    private static void near(TestContext ctx, String what, Vector3f expected, Vector3f got, double off) {
        ctx.check(what, expected.distance(got) <= off, expected, got);
    }

    /** How far the points are from where they should be at worst. */
    private static void follows(TestContext ctx, String what, List<Particle> particles, Function<Particle, Vector3f> there, double off) {
        ctx.check(what + ": it is there", !particles.isEmpty());
        near(ctx, what, 0, VfxSim.max(particles, p -> place(p).distance(there.apply(p))), off);
    }

    // ---- ways ----------------------------------------------------------------------------------

    private static void straight(TestContext ctx) {
        var a = new Vector3f(1, 0, 2);
        var b = new Vector3f(1, 5, -2);
        for (boolean each : new boolean[]{false, true}) {
            try (var sim = sim(2, system -> (each ? system.update(PathBlock.class) : system.start(PathBlock.class)).input("from", a).input("to", b))) {
                sim.run(0.2);
                var what = each ? "in every step" : "at birth";
                follows(ctx, what, sim.particles(), p -> new Vector3f(a).lerp(b, (float) along(p)), 1e-4);
                near(ctx, what + ": where it goes", new Vector3f(b).sub(a).normalize(), vector(sim.particles().getFirst(), "custom_direction"), 1e-4);
                near(ctx, what + ": how far along", 0, VfxSim.max(sim.particles(), p -> Math.abs(p.get("custom_stripShare") - along(p))), 1e-5);
            }
        }
        try (var sim = sim(1, system -> system.start(PathBlock.class).input("from", a).input("to", a))) {
            sim.run(0.1);
            follows(ctx, "to where it is", sim.particles(), p -> a, 1e-5);
            near(ctx, "a direction all the same", 1, vector(sim.particles().getFirst(), "custom_direction").length(), 1e-4);
        }
    }

    private static void bowed(TestContext ctx) {
        var b = new Vector3f(4, 0, 0);
        try (var sim = sim(1, system -> system.start(PathBlock.class).option(PathBlock.BOW, PathBlock.ARC).input("to", b).input("height", 2f))) {
            sim.run(0.1);
            var strip = strip(sim.particles(), 0);
            follows(ctx, "an arc", strip, p -> new Vector3f((float) (4 * along(p)), (float) (8 * along(p) * (1 - along(p))), 0), 1e-4);
            near(ctx, "it leaves steeply", new Vector3f(4, 8, 0).normalize(), vector(strip.getFirst(), "custom_direction"), 1e-3);
            near(ctx, "it is level in the middle", 1, vector(strip.get(POINTS / 2), "custom_direction").x, 1e-4);
        }
        try (var sim = sim(1, system -> system.start(PathBlock.class).option(PathBlock.BOW, PathBlock.CONTROL).input("to", b).input("control", new Vector3f(2, 3, 1)))) {
            sim.run(0.1);
            var strip = strip(sim.particles(), 0);
            near(ctx, "towards a point: start", new Vector3f(), place(strip.getFirst()), 1e-4);
            near(ctx, "towards a point: middle", new Vector3f(2, 1.5f, 0.5f), place(strip.get(POINTS / 2)), 1e-4);
            near(ctx, "towards a point: end", b, place(strip.getLast()), 1e-4);
        }
        try (var sim = sim(1, system -> system.start(PathBlock.class).option(PathBlock.BOW, PathBlock.TANGENTS).input("to", b).input("leaving", new Vector3f(0, 5, 0)).input("arriving", new Vector3f(0, 0, 2)))) {
            sim.run(0.1);
            var strip = strip(sim.particles(), 0);
            near(ctx, "it leaves as told", new Vector3f(0, 1, 0), vector(strip.getFirst(), "custom_direction"), 1e-3);
            near(ctx, "it arrives as told", new Vector3f(0, 0, 1), vector(strip.getLast(), "custom_direction"), 1e-3);
            near(ctx, "at its end", b, place(strip.getLast()), 1e-4);
        }
    }

    private static void parts(TestContext ctx) {
        var b = new Vector3f(10, 0, 0);
        for (var points : List.of(PathBlock.SPREAD, PathBlock.STAY)) {
            try (var sim = sim(1, system -> system.update(PathBlock.class).option(PathBlock.POINTS, points).input("to", b).input("start", 0.2f).input("end", 0.7f))) {
                sim.run(0.1);
                follows(ctx, points, sim.particles(), p -> new Vector3f((float) (10 * (points.equals(PathBlock.SPREAD) ? 0.2 + 0.5 * along(p) : Math.clamp(along(p), 0.2, 0.7))), 0, 0), 1e-4);
                near(ctx, points + ": how much there is of it", 0.7, sim.particles().getFirst().get("custom_stripGrown"), 1e-5);
            }
        }
        try (var sim = sim(1, system -> {
            var graph = system.graph();
            var grows = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.AGE).option(EnvelopeNode.UNTIL, EnvelopeNode.FOREVER).option(EnvelopeNode.EASED, false).input("rise", 1f);
            graph.connect(grows.model(), "value", system.update(PathBlock.class).input("to", b).model(), "end");
        })) {
            double before = 0;
            for (int i = 0; i < 24; i++) {
                sim.run(0.05);
                double tip = place(strip(sim.particles(), 0).getLast()).x;
                ctx.check("it only grows", tip >= before - 1e-5, before, tip);
                before = tip;
            }
            near(ctx, "until it is there", 10, before, 1e-4);
        }
        try (var sim = sim(1, system -> system.update(PathBlock.class).input("to", b).input("start", 0.9f).input("end", 1.4f))) {
            sim.run(0.1);
            near(ctx, "nothing goes past the end", 10, VfxSim.max(sim.particles(), p -> place(p).x), 1e-4);
        }
    }

    private static ListValue list(float... numbers) {
        var items = new ArrayList<Vector4f>();
        for (int i = 0; i < numbers.length; i += 3) items.add(new Vector4f(numbers[i], numbers[i + 1], numbers[i + 2], 1));
        return new ListValue(items);
    }

    private static VfxSim through(ListValue items, boolean rounded, boolean closed) {
        return sim(1, system -> {
            var path = system.start(PathBlock.class).option(PathBlock.WAY, PathBlock.LIST).option(PathBlock.ROUNDED, rounded).option(PathBlock.CLOSED, closed);
            system.graph().expose("places", VFXTypes.LIST, items, path.model(), "list");
        });
    }

    private static void through(TestContext ctx) {
        var corner = list(0, 0, 0, 1, 0, 0, 1, 3, 0);
        try (var sim = through(corner, false, false)) {
            sim.run(0.1);
            // four blocks in all, however far apart they are
            follows(ctx, "around a corner", sim.particles(), p -> along(p) < 0.25 ? new Vector3f((float) (4 * along(p)), 0, 0) : new Vector3f(1, (float) (4 * along(p) - 1), 0), 1e-4);
        }
        try (var sim = through(corner, true, false)) {
            sim.run(0.1);
            var strip = strip(sim.particles(), 0);
            near(ctx, "rounded: start", new Vector3f(), place(strip.getFirst()), 1e-4);
            near(ctx, "rounded: through the corner", new Vector3f(1, 0, 0), place(strip.get(5)), 1e-3);
            near(ctx, "rounded: end", new Vector3f(1, 3, 0), place(strip.getLast()), 1e-4);
        }
        try (var sim = through(list(0, 0, 0, 2, 0, 0, 2, 2, 0, 0, 2, 0), false, true)) {
            sim.run(0.1);
            var strip = strip(sim.particles(), 0);
            near(ctx, "closed: back at the start", place(strip.getFirst()), place(strip.getLast()), 1e-4);
            near(ctx, "closed: as long as it is", 8, length(strip), 0.01);
        }
        for (var items : List.of(ListValue.EMPTY, list(3, 1, 2))) for (boolean closed : new boolean[]{false, true}) {
            try (var sim = through(items, true, closed)) {
                sim.run(0.1);
                follows(ctx, items.items().size() + " places", sim.particles(), p -> items.items().isEmpty() ? new Vector3f() : new Vector3f(3, 1, 2), 1e-4);
            }
        }
        try (var sim = through(list(1, 0, 0, 1, 0, 0, 1, 0, 0), true, true)) {
            sim.run(0.1);
            follows(ctx, "all in one place", sim.particles(), p -> new Vector3f(1, 0, 0), 1e-4);
        }
    }

    private static VFXSystemBuilder.Node shape(VFXSystemBuilder system, VFXShape shape) {
        return system.start(PathBlock.class).option(PathBlock.WAY, PathBlock.SHAPE).option(ShapePorts.OPTION, shape.id());
    }

    private static void around(TestContext ctx) {
        try (var sim = sim(1, system -> shape(system, VFXShapes.CIRCLE).input("radius", 2f).input("center", new Vector3f(1, 1, 0)))) {
            sim.run(0.1);
            var strip = strip(sim.particles(), 0);
            near(ctx, "a circle", 0, VfxSim.max(strip, p -> Math.abs(place(p).distance(1, 1, 0) - 2)), 1e-4);
            near(ctx, "a circle: closed", place(strip.getFirst()), place(strip.getLast()), 1e-4);
            near(ctx, "a circle: along it", 0, VfxSim.max(strip, p -> Math.abs(vector(p, "custom_direction").dot(place(p).sub(1, 1, 0)))), 2e-2);
            near(ctx, "a circle: evenly", 2 * Math.PI * 2, length(strip), 0.1);
        }
        try (var sim = sim(1, system -> shape(system, VFXShapes.CONE).input("radius", 1f).input("topRadius", 1f).input("height", 4f).input("turns", 3f).input("level", 0f).input("climb", 1f))) {
            sim.run(0.1);
            var strip = strip(sim.particles(), 0);
            follows(ctx, "a coil", strip, p -> new Vector3f((float) Math.cos(along(p) * 6 * Math.PI), (float) (4 * along(p)), (float) Math.sin(along(p) * 6 * Math.PI)), 1e-3);
        }
        try (var sim = sim(1, system -> shape(system, VFXShapes.CIRCLE).input("radius", 2f).input("turns", 2f).input("narrows", 1f))) {
            sim.run(0.1);
            near(ctx, "a spiral into the middle", 0, VfxSim.max(sim.particles(), p -> Math.abs(place(p).length() - 2 * (1 - along(p)))), 1e-4);
        }
        try (var sim = sim(1, system -> shape(system, VFXShapes.BOX).input("size", new Vector3f(4, 2, 6)).input("level", 1f))) {
            sim.run(0.1);
            var strip = strip(sim.particles(), 0);
            near(ctx, "a box: on its rim", 0, VfxSim.max(strip, p -> Math.abs(Math.max(Math.abs(place(p).x) / 2, Math.abs(place(p).z) / 3) - 1)), 1e-4);
            near(ctx, "a box: at the top", 1, VfxSim.min(strip, p -> place(p).y), 1e-4);
            near(ctx, "a box: all around", 20, length(strip), 1e-3);
        }
        try (var sim = sim(1, system -> shape(system, VFXShapes.CIRCLE).input("arc", 180f))) {
            sim.run(0.1);
            var strip = strip(sim.particles(), 0);
            near(ctx, "half a circle ends", new Vector3f(-1, 0, 0), place(strip.getLast()), 1e-4);
        }
    }

    private static void single(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            var system = graph.system().capacity(4000);
            system.spawn(SpawnBurstBlock.class).input("count", 4000f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            system.start(PathBlock.class).option(PathBlock.BY, PathBlock.RANDOM).input("to", new Vector3f(8, 0, 0));
            system.output(QuadOutputContext.class);
        })) {
            sim.run(0.1);
            near(ctx, "anywhere on it: the middle", 4, VfxSim.mean(sim.particles(), p -> place(p).x), 0.2);
            ctx.check("anywhere on it: all of it", VfxSim.min(sim.particles(), p -> place(p).x) < 0.1 && VfxSim.max(sim.particles(), p -> place(p).x) > 7.9);
        }
        try (var sim = VfxSim.keeping(graph -> {
            var system = graph.system().capacity(1);
            system.spawn(SpawnBurstBlock.class);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            var path = system.update(PathBlock.class).option(PathBlock.BY, PathBlock.CUSTOM).input("to", new Vector3f(8, 0, 0));
            graph.connect(graph.node(EffectTimeNode.class).model(), "time", path.model(), "share");
            system.output(QuadOutputContext.class);
        })) {
            sim.run(0.5);
            near(ctx, "where it is told", 4, place(sim.particles().getFirst()).x, 1e-3);
        }
    }

    private static void moving(TestContext ctx) {
        for (var far : new double[]{0, 2e6}) for (boolean world : new boolean[]{false, true}) {
            try (var sim = sim(1, system -> {
                if (world) system.world();
                system.update(PathBlock.class).input("to", new Vector3f(0, 0, 4));
            })) {
                var turned = new Matrix4f().rotateY((float) Math.PI / 2);
                sim.at(turned, new Vector3d(far, 60, far)).run(0.5);
                sim.at(turned, new Vector3d(far + 3, 60, far)).run(0.1);
                // a local one is where the object says, one in the world counts from the effect's origin
                follows(ctx, (world ? "in the world" : "with the object") + " at " + far, sim.particles(),
                        p -> world ? new Vector3f((float) (4 * along(p)), 0, 0) : new Vector3f(0, 0, (float) (4 * along(p))), 1e-3);
            }
        }
    }

    // ---- jags ----------------------------------------------------------------------------------

    private static final Vector3f END = new Vector3f(0, 0, 10);

    private static VFXSystemBuilder.Node path(VFXSystemBuilder.Node path) {
        return path.input("to", END);
    }

    private static Vector3f off(Particle p) {
        return place(p).sub(new Vector3f(END).mul((float) along(p)));
    }

    private static void jags(TestContext ctx) {
        for (var hold : List.of(RopeBlock.BOTH_ENDS, RopeBlock.FIRST, RopeBlock.NOTHING)) {
            try (var sim = sim(40, system -> {
                path(system.start(PathBlock.class));
                system.start(JaggedBlock.class).option(JaggedBlock.CHANGES, JaggedBlock.NEVER).option(JaggedBlock.HOLD, hold).input("amplitude", 0.5f);
            })) {
                sim.run(0.2);
                var all = sim.particles();
                near(ctx, hold + ": never along the way", 0, VfxSim.max(all, p -> Math.abs(off(p).z)), 1e-4);
                double most = VfxSim.max(all, p -> off(p).length());
                ctx.check(hold + ": as far as it may", most > 0.3 && most < 0.5 * Math.sqrt(3), "0.3 to 0.87", most);
                double first = VfxSim.max(all, p -> along(p) == 0 ? off(p).length() : 0), last = VfxSim.max(all, p -> along(p) == 1 ? off(p).length() : 0);
                ctx.check(hold + ": its beginning", first < 1e-4 == !hold.equals(RopeBlock.NOTHING), "", first);
                ctx.check(hold + ": its end", last < 1e-4 == hold.equals(RopeBlock.BOTH_ENDS), "", last);
                ctx.check("each its own", off(strip(all, 0).get(10)).distance(off(strip(all, 1).get(10))) > 1e-3);
            }
        }
        try (var sim = sim(10, system -> {
            path(system.start(PathBlock.class));
            system.start(JaggedBlock.class).option(Sideways.OPTION, Sideways.IN_A_PLANE).input("amplitude", 0.5f);
        })) {
            sim.run(0.2);
            near(ctx, "in a plane: not out of it", 0, VfxSim.max(sim.particles(), p -> Math.abs(off(p).y)), 1e-5);
            ctx.check("in a plane: to its sides", VfxSim.max(sim.particles(), p -> Math.abs(off(p).x)) > 0.15);
        }
        try (var sim = VfxSim.keeping(graph -> {
            for (int i = 0; i < 2; i++) {
                var system = strips(graph, 3).named("s" + i);
                path(system.start(PathBlock.class));
                system.update(JaggedBlock.class).input("seed", 5);
                shown(system);
            }
        })) {
            sim.run(0.6);
            var other = sim.particles(1);
            near(ctx, "the same seed, the same jags", 0, VfxSim.max(sim.particles(0), p -> place(p).distance(place(strip(other, strip(p)).get((int) p.get("custom_stripPosition"))))), 1e-5);
        }
    }

    private static VfxSim jagged(String changes, float rate, double step) {
        return sim(1, system -> {
            path(system.update(PathBlock.class));
            system.update(JaggedBlock.class).option(JaggedBlock.CHANGES, changes).input("rate", rate).input("seed", 5);
        }).step(step);
    }

    private static void restrikes(TestContext ctx) {
        try (var sim = jagged(JaggedBlock.AT_A_RATE, 8, 0.01)) {
            var last = new Vector3f();
            int changes = 0;
            for (int i = 0; i < 200; i++) {
                sim.run(0.01);
                var now = off(strip(sim.particles(), 0).get(10));
                if (now.distance(last) > 1e-5) changes++;
                last = now;
            }
            near(ctx, "that often a second", 16, changes, 1.5);
        }
        try (var sim = jagged(JaggedBlock.SMOOTHLY, 4, 0.01)) {
            var last = new Vector3f();
            double jump = 0, way = 0;
            for (int i = 0; i < 200; i++) {
                sim.run(0.01);
                var now = off(strip(sim.particles(), 0).get(10));
                if (i > 0) jump = Math.max(jump, now.distance(last));
                if (i > 0) way += now.distance(last);
                last = now;
            }
            ctx.check("smoothly: without a jump", jump < 0.06 && way > 0.3, "small steps", jump + " of " + way);
        }
        for (var changes : List.of(JaggedBlock.AT_A_RATE, JaggedBlock.SMOOTHLY)) {
            try (var coarse = jagged(changes, 5, 0.05); var fine = jagged(changes, 5, 0.01)) {
                coarse.run(1);
                fine.run(1);
                near(ctx, changes + ": the same at any frame rate", place(strip(coarse.particles(), 0).get(9)), place(strip(fine.particles(), 0).get(9)), 1e-3);
            }
        }
    }

    private static void steady(TestContext ctx) {
        record Case(String what, Consumer<VFXSystemBuilder> build) {
        }
        for (var each : List.of(new Case("laid out once", system -> {
            path(system.start(PathBlock.class));
            system.update(JaggedBlock.class).input("rate", 30f);
        }), new Case("laid out anew", system -> {
            path(system.update(PathBlock.class));
            system.update(JaggedBlock.class).input("rate", 30f);
        }), new Case("laid out before", system -> {
            path(system.update(PathBlock.class));
            system.stage(4).block(JaggedBlock.class).input("rate", 30f);
        }), new Case("both", system -> {
            system.stage(2).block(PathBlock.class).input("to", END);
            system.stage(3).block(JaggedBlock.class).input("rate", 30f);
        }))) {
            try (var sim = sim(4, each.build)) {
                sim.run(4);
                double most = VfxSim.max(sim.particles(), p -> off(p).length());
                ctx.check(each.what + ": close to its way", most > 0.05 && most < 0.4 * Math.sqrt(3), "0.05 to 0.7", most);
            }
        }
    }

    // ---- branches ------------------------------------------------------------------------------

    private static final int TRUNKS = 4, BRANCHES = 16;

    private static VFXSystemBuilder trunk(VFXGraph graph, Consumer<VFXSystemBuilder> more) {
        var trunk = strips(graph, TRUNKS).named("trunk");
        trunk.start(SetAttributeBlock.Size.class).input("value", 0.4f);
        more.accept(trunk);
        shown(trunk);
        return trunk;
    }

    private static VFXSystemBuilder.Node branch(VFXSystemBuilder.Node block) {
        return block.option(SystemReference.SYSTEM, "trunk").input("minAngle", 30f).input("maxAngle", 40f).input("minLength", 1f).input("maxLength", 2f);
    }

    private static void branches(TestContext ctx) {
        for (var changes : List.of(JaggedBlock.NEVER, JaggedBlock.AT_A_RATE)) {
            try (var sim = VfxSim.keeping(graph -> {
                trunk(graph, trunk -> {
                    path(trunk.update(PathBlock.class));
                    trunk.update(JaggedBlock.class).option(JaggedBlock.CHANGES, JaggedBlock.SMOOTHLY).input("amplitude", 2f).input("rate", 5f);
                    trunk.update(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "size").option(Composition.OPTION, Composition.OVERWRITE)
                            .option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.EFFECT_TIME).input("from", 0.4f).input("to", 0.1f);
                });
                var branches = strips(graph, BRANCHES);
                branch(branches.update(BranchBlock.class).option(BranchBlock.CHANGES, changes)).input("thinner", 0.5f);
                shown(branches);
            })) {
                double off = 0;
                for (int i = 0; i < 6; i++) {
                    sim.run(0.15);
                    var trunk = sim.particles(0);
                    for (int strip : all(sim.particles(1))) {
                        var root = strip(sim.particles(1), strip).getFirst();
                        off = Math.max(off, VfxSim.min(trunk, p -> place(p).distance(place(root))));
                    }
                }
                near(ctx, changes + ": they stay on it as it moves", 0, off, 1e-4);
                var trunk = sim.particles(0);
                var branches = sim.particles(1);
                ctx.check(changes + ": all are there", all(branches).size() == BRANCHES, BRANCHES, all(branches).size());
                var counts = new int[TRUNKS];
                double least = 180, most = 0, shortest = 1e9, longest = 0;
                for (int strip : all(branches)) {
                    var points = strip(branches, strip);
                    var root = place(points.getFirst());
                    var on = trunk.stream().min(Comparator.comparingDouble(p -> place(p).distance(root))).orElseThrow();
                    counts[strip(on)]++;
                    ctx.check("in the middle part", along(on) > 0.099 && along(on) < 0.851, "0.1 to 0.85", along(on));
                    double angle = Math.toDegrees(vector(on, "custom_direction").angle(place(points.getLast()).sub(root)));
                    least = Math.min(least, angle);
                    most = Math.max(most, angle);
                    shortest = Math.min(shortest, length(points));
                    longest = Math.max(longest, length(points));
                    near(ctx, "thinner than it", on.get("size") * 0.5, points.getFirst().get("size"), 1e-4);
                }
                ctx.check(changes + ": the same number each", Arrays.stream(counts).allMatch(count -> count == BRANCHES / TRUNKS), BRANCHES / TRUNKS, Arrays.toString(counts));
                ctx.check(changes + ": under that angle", least > 29.9 && most < 40.1, "30 to 40", least + " to " + most);
                ctx.check(changes + ": that long", shortest >= 0.999 && longest <= 2.001 && longest - shortest > 0.2, "1 to 2", shortest + " to " + longest);
            }
        }
        try (var sim = VfxSim.keeping(graph -> {
            trunk(graph, trunk -> path(trunk.start(PathBlock.class)));
            var branches = strips(graph, BRANCHES);
            branch(branches.start(BranchBlock.class).option(Sideways.OPTION, Sideways.IN_A_PLANE));
            shown(branches);
        })) {
            sim.run(0.3);
            near(ctx, "flat ones: in the plane", 0, VfxSim.max(sim.particles(1), p -> Math.abs(place(p).y)), 1e-4);
            ctx.check("flat ones: to both sides", VfxSim.max(sim.particles(1), p -> place(p).x) > 0.3 && VfxSim.min(sim.particles(1), p -> place(p).x) < -0.3);
        }
    }

    private static void growing(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            trunk(graph, trunk -> {
                var grows = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.AGE).option(EnvelopeNode.UNTIL, EnvelopeNode.FOREVER).option(EnvelopeNode.EASED, false).input("rise", 1f);
                graph.connect(grows.model(), "value", path(trunk.update(PathBlock.class).option(PathBlock.POINTS, PathBlock.STAY)).model(), "end");
            });
            var branches = strips(graph, BRANCHES).named("branches");
            branch(branches.update(BranchBlock.class));
            shown(branches);
            var twigs = strips(graph, BRANCHES);
            branch(twigs.update(BranchBlock.class)).option(SystemReference.SYSTEM, "branches");
            shown(twigs);
        })) {
            sim.run(0.5);
            double tip = VfxSim.max(sim.particles(0), p -> place(p).z);
            near(ctx, "half of the trunk", 4.75, tip, 0.3);
            int begun = 0;
            for (int strip : all(sim.particles(1))) {
                var points = strip(sim.particles(1), strip);
                double root = place(points.getFirst()).z, length = place(points.getFirst()).distance(place(points.getLast()));
                if (length > 1e-3) begun++;
                ctx.check("none before the trunk is there", length < 1e-3 || root < tip - 1e-3, "root before " + tip, root + " with " + length);
            }
            ctx.check("some have begun", begun > 0 && begun < BRANCHES, "some", begun);
            sim.run(0.8);
            for (int generation = 1; generation <= 2; generation++) {
                var all = sim.particles(generation);
                double shortest = all(all).stream().mapToDouble(strip -> length(strip(all, strip))).min().orElse(0);
                ctx.check("in the end all are whole", shortest >= 0.99, ">= 1", shortest);
            }
        }
    }

    private static void orphans(TestContext ctx) {
        for (var gone : List.of(BranchBlock.ENDS, BranchBlock.STAYS, BranchBlock.ANOTHER)) {
            try (var sim = VfxSim.keeping(graph -> {
                var trunk = graph.system().strips(TRUNKS * 2, POINTS).named("trunk");
                trunk.spawn(SpawnBurstBlock.class).input("count", (float) TRUNKS);
                var next = trunk.spawn(SpawnBurstBlock.class).input("count", (float) TRUNKS).input("time", 0.3f);
                trunk.start(SetAttributeBlock.Lifetime.class).input("value", 0.5f);
                path(trunk.start(PathBlock.class));
                trunk.output(QuadOutputContext.class);
                if (next == null) return;
                var branches = strips(graph, BRANCHES);
                branch(branches.update(BranchBlock.class).option(BranchBlock.GONE, gone));
                shown(branches);
            })) {
                sim.run(0.65);
                int left = all(sim.particles(1)).size();
                if (gone.equals(BranchBlock.ENDS)) ctx.check("they end with it", left < BRANCHES, "fewer than " + BRANCHES, left);
                else ctx.check(gone + ": they are there", left == BRANCHES, BRANCHES, left);
                sim.run(0.5);
                left = all(sim.particles(1)).size();
                ctx.check(gone + ": without any", left == (gone.equals(BranchBlock.ENDS) ? 0 : BRANCHES), "", left);
                if (gone.equals(BranchBlock.STAYS)) ctx.check("where they were", VfxSim.min(sim.particles(1), p -> place(p).z) > 0.5);
            }
        }
    }

    private static void offSource(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            var branches = graph.system().strips(400, POINTS);
            trunk(graph, trunk -> {
                path(trunk.start(PathBlock.class));
                trunk.trigger(TriggerBlock.BIRTH, branches);
            });
            branches.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            branches.start(BranchBlock.class).option(BranchBlock.FROM, BranchBlock.SOURCE).input("minAngle", 90f).input("maxAngle", 90f).input("minLength", 1f).input("maxLength", 1f);
            shown(branches);
        })) {
            sim.run(0.3);
            var branches = sim.particles(0);
            ctx.check("one at each point", all(branches).size() == TRUNKS * POINTS, TRUNKS * POINTS, all(branches).size());
            near(ctx, "each stands out from it", 1, all(branches).stream().mapToDouble(strip -> new Vector3f(place(strip(branches, strip).getLast()).x, place(strip(branches, strip).getLast()).y, 0).length()).min().orElse(0), 1e-3);
        }
    }

    private static void tree(TestContext ctx) {
        try (var sim = sim(12, system -> {
            system.named("tree");
            path(system.start(PathBlock.class));
            system.update(BranchBlock.class).option(SystemReference.SYSTEM, "tree").input("thinner", 0.8f);
        })) {
            sim.run(1);
            var all = sim.particles();
            near(ctx, "the first is the trunk", END, place(strip(all, 0).getLast()), 1e-3);
            for (int i = 1; i < 12; i++) {
                var root = place(strip(all, i).getFirst());
                int strip = i;
                near(ctx, "each leaves an older one", 0, VfxSim.min(all.stream().filter(p -> strip(p) < strip).toList(), p -> place(p).distance(root)), 1e-3);
            }
        }
    }

    // ---- stalks and what is held ---------------------------------------------------------------

    private static VfxSim stalks(String stands, Vector3f wind, double step, Consumer<VFXSystemBuilder.Node> more) {
        return sim(6, system -> {
            system.start(PositionShapeBlock.class).option(Per.OPTION, Per.STRIP).option(ShapePorts.OPTION, "circle").input("radius", 3f);
            more.accept(system.update(BendBlock.class).option(BendBlock.STANDS, stands).input("wind", wind).input("length", 2f).input("flutter", 0f));
        }).step(step);
    }

    private static void stalks(TestContext ctx) {
        for (var stands : List.of(BendBlock.FIRST_POINT, BendBlock.BIRTHPLACE, PinBlock.PLACE)) {
            try (var sim = stalks(stands, new Vector3f(), 0.05, node -> { })) {
                sim.run(0.5);
                for (int strip : all(sim.particles())) {
                    var points = strip(sim.particles(), strip);
                    near(ctx, stands + ": straight up", new Vector3f(place(points.getFirst())).add(0, 2, 0), place(points.getLast()), 1e-4);
                    near(ctx, stands + ": on the ground", 0, place(points.getFirst()).y, 1e-5);
                }
            }
            try (var sim = stalks(stands, new Vector3f(6, 3, 0), 0.05, node -> { })) {
                sim.run(3);
                for (int strip : all(sim.particles())) {
                    var points = strip(sim.particles(), strip);
                    var tip = place(points.getLast()).sub(place(points.getFirst()));
                    ctx.check(stands + ": it leans with the wind", tip.x > 0.6 && Math.abs(tip.z) < 1e-3 && tip.y > 0.3, "over to x", tip);
                    near(ctx, stands + ": no longer than it was", 2, length(points), 0.01);
                    ctx.check(stands + ": its end points there", vector(points.getLast(), "custom_direction").x > vector(points.get(5), "custom_direction").x);
                }
            }
        }
        try (var strong = stalks(BendBlock.FIRST_POINT, new Vector3f(500, 0, 0), 0.05, node -> node.input("mostAngle", 60f))) {
            strong.run(2);
            near(ctx, "never farther than it may", Math.cos(Math.toRadians(60)), vector(strip(strong.particles(), 0).getLast(), "custom_direction").y, 1e-2);
        }
        for (var stands : List.of(BendBlock.FIRST_POINT, BendBlock.BIRTHPLACE)) {
            try (var sim = sim(1, system -> {
                var place = system.graph().node(OnStripNode.class);
                var lives = system.graph().node(MultiplyNode.class).input("a", 1000f);
                system.graph().connect(place.model(), "along", lives.model(), "b");
                system.graph().connect(lives.model(), "out", system.start(SetAttributeBlock.Lifetime.class).model(), "value");
                system.update(BendBlock.class).option(BendBlock.STANDS, stands).input("wind", new Vector3f(2, 0, 0)).input("length", 2f).input("flutter", 0f);
            }).step(0.05)) {
                var before = place(strip(sim.run(3).particles(), 0).getLast());
                var points = strip(sim.run(3).particles(), 0);
                ctx.check(stands + ": the first is gone", points.getFirst().get("particleId") == 1, 1, points.getFirst().get("particleId"));
                near(ctx, stands + ": the others stand where they did", before, place(points.getLast()), 0.1);
            }
        }
        // told where to stand as the object sees it, they come along with it
        try (var sim = sim(1, system -> {
            system.world();
            system.update(BendBlock.class).option(BendBlock.STANDS, PinBlock.PLACE).input("place", new Vector3f(1, 0, 2)).input("up", new Vector3f(0, 0, 1)).input("length", 2f);
        })) {
            var turned = new Matrix4f().rotateY((float) Math.PI / 2);
            sim.at(turned, new Vector3d(2e6, 60, 2e6)).run(0.5);
            sim.at(turned, new Vector3d(2e6 + 3, 60, 2e6)).run(0.1);
            var points = strip(sim.particles(), 0);
            near(ctx, "at a place of the object", new Vector3f(2, 0, -1), place(points.getFirst()), 1e-3);
            near(ctx, "the way the object says", new Vector3f(4, 0, -1), place(points.getLast()), 1e-3);
        }
        // a gust that sets in after they stand
        var tips = new ArrayList<Vector3f>();
        for (double step : new double[]{0.05, 0.01}) {
            try (var sim = sim(1, system -> {
                var graph = system.graph();
                var sets = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.EFFECT_TIME).option(EnvelopeNode.UNTIL, EnvelopeNode.FOREVER).input("begins", 0.2f).input("rise", 0f);
                var wind = graph.node(MultiplyNode.class).input("a", 5f);
                var along = graph.node(Vec3Node.class);
                graph.connect(sets.model(), "value", wind.model(), "b");
                graph.connect(wind.model(), "out", along.model(), "x");
                graph.connect(along.model(), "out", system.update(BendBlock.class).input("flutter", 0f).model(), "wind");
            }).step(step)) {
                sim.run(0.7);
                tips.add(place(strip(sim.particles(), 0).getLast()));
                double before = tips.getLast().x;
                sim.run(5);
                double after = place(strip(sim.particles(), 0).getLast()).x;
                ctx.check("it swings past where it comes to rest", before > after, "> " + after, before);
            }
        }
        near(ctx, "the same at any frame rate", tips.getFirst(), tips.getLast(), 0.12);
    }

    private static void held(TestContext ctx) {
        for (var which : List.of(RopeBlock.FIRST, RopeBlock.FIRST_TWO, PinBlock.LAST, RopeBlock.BOTH_ENDS, PinBlock.ALL)) {
            try (var sim = sim(2, system -> {
                system.world();
                path(system.start(PathBlock.class));
                system.update(GravityBlock.class);
                system.update(PinBlock.class).option(PinBlock.WHICH, which);
            })) {
                sim.at(new Matrix4f(), new Vector3d(0, 0, 0)).run(0.2);
                for (int i = 1; i <= 20; i++) sim.at(new Matrix4f(), new Vector3d(i * 0.2, 0, 0)).run(0.05);
                IntPredicate holds = switch (which) {
                    case RopeBlock.FIRST -> i -> i == 0;
                    case RopeBlock.FIRST_TWO -> i -> i < 2;
                    case PinBlock.LAST -> i -> i == POINTS - 1;
                    case RopeBlock.BOTH_ENDS -> i -> i == 0 || i == POINTS - 1;
                    default -> i -> true;
                };
                double off = 0;
                for (var p : sim.particles()) {
                    boolean stays = off(p).length() < 1e-3;
                    if (stays != holds.test((int) p.get("custom_stripPosition"))) off++;
                }
                near(ctx, which + ": these and no others come along", 0, off, 0);
            }
        }
        try (var sim = sim(1, system -> {
            path(system.start(PathBlock.class));
            system.update(GravityBlock.class);
            system.update(PinBlock.class).option(PinBlock.WHICH, PinBlock.LAST).option(PinBlock.TO, PinBlock.PLACE).input("place", new Vector3f(1, 2, 3));
        })) {
            sim.run(0.5);
            near(ctx, "to a place", new Vector3f(1, 2, 3), place(strip(sim.particles(), 0).getLast()), 1e-4);
        }
        // where it was when it was born, not where it is at the end of that step
        try (var sim = VfxSim.keeping(graph -> {
            var system = graph.system().capacity(500).world();
            system.spawn(SpawnRateBlock.class).input("rate", 200f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            system.update(PinBlock.class).option(PinBlock.WHICH, PinBlock.ALL);
            system.output(QuadOutputContext.class);
        })) {
            sim.at(new Matrix4f(), new Vector3d()).run(0.05);
            for (int i = 1; i <= 10; i++) sim.at(new Matrix4f().translate(i, 0, 0), new Vector3d()).run(0.05);
            near(ctx, "of an object on its way", 0, VfxSim.max(sim.particles(), p -> place(p).distance(10, 0, 0)), 5e-3);
        }
    }

    // ---- directions, groups, rays --------------------------------------------------------------

    private static VfxSim aimed(int count, Consumer<VFXSystemBuilder.Node> settings) {
        return VfxSim.keeping(graph -> {
            var system = graph.system().capacity(count);
            system.spawn(SpawnBurstBlock.class).input("count", (float) count);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            var direction = graph.node(DirectionNode.class);
            settings.accept(direction);
            graph.connect(direction.model(), "direction", system.start(SetAttributeBlock.Position.class).model(), "value");
            system.output(QuadOutputContext.class);
        });
    }

    private static double degrees(Particle p, Vector3f from) {
        return Math.toDegrees(place(p).angle(from));
    }

    private static void directions(TestContext ctx) {
        var forward = new Vector3f(1, 1, 0).normalize();
        for (var pattern : List.of(DirectionNode.RANDOM, DirectionNode.EVEN)) {
            try (var sim = aimed(2000, node -> node.option(DirectionNode.PATTERN, pattern).input("forward", new Vector3f(3, 3, 0)).input("angle", 25f))) {
                sim.run(0.1);
                near(ctx, pattern + ": within the cone", 25, VfxSim.max(sim.particles(), p -> degrees(p, forward)), 0.3);
                near(ctx, pattern + ": of length 1", 0, VfxSim.max(sim.particles(), p -> Math.abs(place(p).length() - 1)), 1e-4);
                // as dense everywhere: half of it is within what covers half of it
                double half = Math.toDegrees(Math.acos((1 + Math.cos(Math.toRadians(25))) / 2));
                near(ctx, pattern + ": evenly", 0.5, sim.particles().stream().filter(p -> degrees(p, forward) < half).count() / 2000.0, 0.04);
            }
        }
        try (var sim = aimed(40, node -> node.option(DirectionNode.PATTERN, DirectionNode.LINES).input("forward", forward).input("angle", 40f).input("lines", 4).input("perLine", 10))) {
            sim.run(0.1);
            near(ctx, "in rings", 0, VfxSim.max(sim.particles(), p -> Math.abs(degrees(p, forward) - 10 * (1 + (int) p.get("particleId") / 10))), 0.05);
        }
        try (var sim = aimed(12, node -> node.option(DirectionNode.WITHIN, DirectionNode.SECTOR).option(DirectionNode.PATTERN, DirectionNode.LINES)
                .input("width", 90f).input("height", 40f).input("lines", 3).input("perLine", 4))) {
            sim.run(0.1);
            near(ctx, "in rows", 0, VfxSim.max(sim.particles(), p -> {
                int id = (int) p.get("particleId");
                double turn = Math.toRadians(-45 + 30 * (id % 4)), lift = Math.toRadians(-20 + 20 * (id / 4));
                return place(p).distance((float) (Math.sin(turn) * Math.cos(lift)), (float) Math.sin(lift), (float) (Math.cos(turn) * Math.cos(lift)));
            }), 1e-3);
        }
        try (var sim = aimed(1, node -> node.option(DirectionNode.PATTERN, DirectionNode.CUSTOM).input("forward", new Vector3f()).input("numbers", new Vector2f(0, 0)))) {
            sim.run(0.1);
            near(ctx, "forward nowhere is up", new Vector3f(0, 1, 0), place(sim.particles().getFirst()), 1e-4);
        }
    }

    private static void groups(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            var system = graph.system().capacity(30);
            system.spawn(SpawnBurstBlock.class).input("count", 30f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            var count = graph.node(CountNode.class).input("inGroup", 7);
            var below = graph.node(CountNode.class).option(Per.OPTION, Per.NUMBER).input("number", -3).input("inGroup", 7);
            for (var port : List.of("group", "place")) {
                for (var node : List.of(count, below)) {
                    var keep = system.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM)
                            .option(AttributeOption.NAME, node == count ? port : "below" + port).option(AttributeOption.TYPE, "Int");
                    graph.connect(node.model(), port, keep.model(), "value");
                }
            }
            system.output(QuadOutputContext.class);
        })) {
            sim.run(0.1);
            for (var p : sim.particles()) {
                int id = (int) p.get("particleId");
                ctx.check("group and place of " + id, p.get("custom_group") == id / 7 && p.get("custom_place") == id % 7, id / 7 + ", " + id % 7, p.get("custom_group") + ", " + p.get("custom_place"));
            }
            var p = sim.particles().getFirst();
            ctx.check("below zero", p.get("custom_belowgroup") == -1 && p.get("custom_belowplace") == 4, "-1, 4", p.get("custom_belowgroup") + ", " + p.get("custom_belowplace"));
        }
    }

    private static void mistakes(TestContext ctx) {
        for (var block : List.of(PathBlock.class, JaggedBlock.class, BranchBlock.class)) {
            var graph = new VFXGraph(false);
            var system = graph.system();
            system.spawn(SpawnBurstBlock.class);
            system.start(block);
            system.output(QuadOutputContext.class);
            var errors = VFXCompiler.compile(graph).errors();
            ctx.check(block.getSimpleName() + " says that these are no strips", !errors.isEmpty(), "an error", errors);
        }
    }

    private static Vector3d site() {
        var origin = ORIGIN.get();
        return new Vector3d(origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5);
    }

    private static void rays(TestContext ctx) {
        // at the stand, past it at the wall, down through the water, and into the air
        record Ray(Vector3f from, Vector3f way, int kind, double away) {
        }
        var width = stands(ctx.level()).getFirst().getBbWidth() / 2;
        var rays = List.of(new Ray(new Vector3f(), new Vector3f(0, 0, 1), 3, 3 - width), new Ray(new Vector3f(2, 0, 0), new Vector3f(0, 0, 1), 1, 5.5),
                new Ray(new Vector3f(-5, 2, 2), new Vector3f(0, -1, 0), 2, 1.5), new Ray(new Vector3f(0, 2, 0), new Vector3f(0, 1, 0), 0, 10));
        for (var world : new boolean[]{false, true}) {
            try (var sim = VfxSim.keeping(graph -> {
                for (var ray : rays) {
                    var system = graph.system().capacity(1);
                    if (world) system.world();
                    system.spawn(SpawnBurstBlock.class);
                    system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
                    system.start(SetAttributeBlock.Position.class).input("value", ray.from);
                    var cast = graph.node(RaycastWorldNode.class).option(RaycastWorldNode.FLUIDS, true).option(RaycastWorldNode.COLLIDERS, true).input("direction", ray.way).input("distance", 10f);
                    for (var port : List.of("kind", "away", "normal")) {
                        var keep = system.update(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, port)
                                .option(AttributeOption.TYPE, port.equals("kind") ? "Int" : port.equals("away") ? "Float" : "Vec3");
                        graph.connect(cast.model(), port, keep.model(), "value");
                    }
                    system.output(QuadOutputContext.class);
                }
            }).in(ctx.level(), site())) {
                sim.run(0.5);
                for (int i = 0; i < rays.size(); i++) {
                    var p = sim.particles(i).getFirst();
                    var ray = rays.get(i);
                    ctx.check("what ray " + i + " hits", p.get("custom_kind") == ray.kind, ray.kind, p.get("custom_kind"));
                    near(ctx, "how far away for ray " + i, ray.away, p.get("custom_away"), ray.kind == 2 ? 0.15 : 0.01);
                    if (ray.kind != 0) near(ctx, "which way it faces", new Vector3f(ray.way).negate(), vector(p, "custom_normal"), 1e-3);
                }
            }
        }
    }

    private static void givingWay(TestContext ctx) {
        try (var sim = sim(160, system -> {
            system.start(PositionShapeBlock.class).option(Per.OPTION, Per.STRIP).option(ShapePorts.OPTION, "circle").input("radius", 1.2f).input("center", new Vector3f(0, -0.5f, 3));
            system.update(BendBlock.class).option(BendBlock.GIVES_WAY, true).input("reach", 0.3f);
        }).in(ctx.level(), site())) {
            sim.run(2);
            int pushed = 0;
            for (int strip : all(sim.particles())) {
                var points = strip(sim.particles(), strip);
                var root = place(points.getFirst()).sub(0, 0, 3);
                var tip = place(points.getLast()).sub(place(points.getFirst()));
                double gap = Math.max(Math.abs(root.x), Math.abs(root.z)) - 0.25, out = tip.dot(new Vector3f(root.x, 0, root.z).normalize());
                if (gap < 0.05) {
                    pushed++;
                    ctx.check("next to someone it leans away", out > 0.2, "> 0.2", out);
                } else if (gap > 0.35) {
                    near(ctx, "farther away it stands", 0, out, 0.01);
                }
            }
            ctx.check("some are close", pushed > 0);
        }
    }
}
