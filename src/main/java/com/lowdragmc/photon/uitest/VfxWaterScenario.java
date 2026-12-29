package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.FloatBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FoamBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OnGroundBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShallowWaterBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StirBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SwellBlock;
import com.lowdragmc.photon.client.vfx.graph.block.WaterLookBlock;
import com.lowdragmc.photon.client.vfx.graph.block.WavesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.WetGroundBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CellNode;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** What the modules for water do, by numbers, and the least graphs of water there are, in pictures. */
@LDLRegisterClient(name = "vfx_water", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxWaterScenario implements UIScenario {
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    private static final float STEP = 0.05f;
    /** Cells along a side, and how large one is. */
    private static final int N = 32;
    private static final float CELL = 0.5f, SIDE = N * CELL;
    /** Where the water in the basin ends, under the floor. */
    private static final double SURFACE = 8 / 9.0 - 1;

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(240_000).defaultTimeoutMs(30_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.server("build the site", sc -> {
                    var level = sc.level();
                    var origin = LightSite.claim(sc.player()).above(40);
                    ORIGIN.set(origin);
                    clear(sc.level(), origin);
                    level.setDayTime(3500);
                    for (int x = -8; x < 8; x++) for (int z = -8; z < 8; z++) {
                        var at = origin.offset(x, 0, z);
                        if (hole(x, z)) continue;
                        set(level, at.below(2), Blocks.STONE);
                        set(level, at.below(), basin(x, z) ? Blocks.WATER : Blocks.SMOOTH_SANDSTONE);
                        if (x >= -4 && x < -2) set(level, at, Blocks.STONE_SLAB);
                        if (x >= -2 && x < 0) set(level, at, Blocks.STONE);
                        if (z < -6) set(level, at.above(2), Blocks.GLASS);
                    }
                    var stand = EntityType.ARMOR_STAND.create(level);
                    if (stand != null) {
                        stand.moveTo(origin.getX() + 2, origin.getY(), origin.getZ() + 2, 0, 0);
                        stand.setNoGravity(true);
                        level.addFreshEntity(stand);
                    }
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    sc.player().teleportTo(level, origin.getX() + 7, origin.getY() + 4, origin.getZ() + 11, 140, 30);
                })
                .serverTicks(20)
                .ticks(10)
                .timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null
                        && ctx.level().getBlockState(ORIGIN.get().offset(-1, 0, 7)).is(Blocks.STONE)
                        && !ctx.level().getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(8)).isEmpty())
                .step("particles on the ground", VfxWaterScenario::onGround)
                .step("cells know the ground", VfxWaterScenario::cellsOnGround)
                .step("water stands level over blocks", VfxWaterScenario::still)
                .step("little water seeps away", VfxWaterScenario::seeping)
                .step("a point stirs", VfxWaterScenario::stirred)
                .step("and makes waves", VfxWaterScenario::makesWaves)
                .step("an entity stirs", VfxWaterScenario::stirredByEntities)
                .step("it pushes shallow water", VfxWaterScenario::pushes)
                .step("swell in shallow water", VfxWaterScenario::swell)
                .step("swell in waves", VfxWaterScenario::swellInWaves)
                .step("foam", VfxWaterScenario::foam)
                .step("foam goes along", VfxWaterScenario::foamGoes)
                .step("where it breaks", VfxWaterScenario::breaks)
                .step("things float", VfxWaterScenario::floating)
                .step("looks", VfxWaterScenario::looks)
                .step("mistakes", VfxWaterScenario::mistakes);
        for (var space : VFXSpace.values()) {
            s.step("three modules in " + space, ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VfxTest.graph("water_least_" + space, graph -> least(graph, space)))))
                    .ticks(60)
                    .screenshot("least_" + space.id().toLowerCase(java.util.Locale.ROOT))
                    .step("stop", ctx -> VfxTest.stop());
        }
        s.step("waves", ctx -> VfxTest.play(ctx, ORIGIN.get().above(2), VfxTest.emitter(VfxTest.graph("water_waves", graph -> {
                    var grid = graph.system().grid(96, 1, 96, new Vector3f(12, 1, 12));
                    grid.update(SwellBlock.class).input("direction", new Vector3f(1, 0, 1)).input("length", 3f).input("period", 1.5f).input("height", 0.4f);
                    grid.update(FoamBlock.class);
                    grid.update(WavesBlock.class).option(WavesBlock.BORDERS, WavesBlock.FADE);
                    grid.output(SurfaceOutputContext.class).block(WaterLookBlock.class);
                }))))
                .ticks(80)
                .screenshot("waves")
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> VfxTest.clean())
                .server("put the player back", sc -> {
                    clear(sc.level(), ORIGIN.get());
                    LightSite.release(sc.player());
                });
    }

    // ---- the site ----------------------------------------------------------------------------

    private static void clear(net.minecraft.server.level.ServerLevel level, BlockPos origin) {
        level.getEntitiesOfClass(ArmorStand.class, new AABB(origin).inflate(24)).forEach(ArmorStand::discard);
        for (var pos : BlockPos.betweenClosed(origin.offset(-10, -9, -10), origin.offset(10, 6, 10))) {
            if (!level.getBlockState(pos).isAir()) set(level, pos, Blocks.AIR);
        }
    }

    private static void set(net.minecraft.server.level.ServerLevel level, BlockPos pos, Block block) {
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static boolean hole(double x, double z) {
        return x >= 4;
    }

    private static boolean basin(double x, double z) {
        return x < -4 && z >= 4 && z < 7 && x >= -7;
    }

    /** What is on top there, from the top of the floor. */
    private static double top(double x, double z) {
        return hole(x, z) ? Double.NaN : basin(x, z) ? -1 : x >= -4 && x < -2 ? 0.5 : x >= -2 && x < 0 ? 1 : 0;
    }

    private static Vector3d origin() {
        var origin = ORIGIN.get();
        return new Vector3d(origin.getX(), origin.getY(), origin.getZ());
    }

    private static boolean atEdge(double x) {
        return Math.abs(x - Math.round(x)) < 0.01;
    }

    // ---- what they are put together from -----------------------------------------------------

    private static VFXSystemBuilder grid(VFXGraph graph) {
        return graph.system().named("grid").grid(N, 1, N, new Vector3f(SIDE, 1, SIDE));
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Node node, String name, String type) {
        return node.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, type);
    }

    /** What the cells begin with, which also has {@link VfxSim#keeping} keep it. */
    private static void begins(VFXSystemBuilder grid, String name, String type, Object value) {
        own(grid.start(SetAttributeBlock.Any.class), name, type).input("value", value);
    }

    private static void seed(VFXSystemBuilder grid, String attributes, String code) {
        var graph = grid.graph();
        var block = grid.start(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("number:INT", attributes, code));
        graph.connect(graph.node(CellNode.class).model(), "number", block.model(), "number");
    }

    private static VFXSystemBuilder.Node shallow(VFXSystemBuilder grid, String ground) {
        return grid.stage(8).block(ShallowWaterBlock.class).option(ShallowWaterBlock.GROUND_FROM, ground);
    }

    private static double x(int cell) {
        return (cell % N + 0.5) * CELL - SIDE / 2;
    }

    private static double z(int cell) {
        return (cell / N + 0.5) * CELL - SIDE / 2;
    }

    private static void near(TestContext ctx, String what, double expected, double got, double within) {
        ctx.check(what, Math.abs(expected - got) <= within, expected, got);
    }

    private static double sum(List<Particle> cells, String attribute) {
        return cells.stream().mapToDouble(p -> p.get(attribute)).sum();
    }

    /** The largest difference between two runs. */
    private static double apart(List<Particle> a, List<Particle> b, String attribute, int component) {
        double most = 0;
        for (int i = 0; i < a.size(); i++) most = Math.max(most, Math.abs(a.get(i).get(attribute, component) - b.get(i).get(attribute, component)));
        return most;
    }

    // ---- on the ground -----------------------------------------------------------------------

    private static void onGround(TestContext ctx) {
        for (var space : VFXSpace.values()) for (var what : List.of(CollideBlocksBlock.BLOCKS, CollideBlocksBlock.FLUIDS, CollideBlocksBlock.BOTH))
            for (var without : List.of(OnGroundBlock.LEAVE, OnGroundBlock.KILL, OnGroundBlock.AT_HEIGHT)) {
                try (var sim = new VfxSim(graph -> {
                    var system = graph.system().capacity(1500);
                    if (space == VFXSpace.WORLD) system.world();
                    system.spawn(SpawnBurstBlock.class).input("count", 1500f);
                    system.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
                    system.start(SetAttributeBlock.Position.class).between(new Vector3f(-7.9f, 0.2f, -7.9f), new Vector3f(7.9f, 0.9f, 7.9f));
                    var put = system.start(OnGroundBlock.class).option(OnGroundBlock.WHAT, what).option(OnGroundBlock.WITHOUT, without).input("lift", 0.25f).input("below", 4f);
                    if (without.equals(OnGroundBlock.AT_HEIGHT)) put.input("height", -3f);
                    system.output(QuadOutputContext.class);
                }).in(ctx.level(), origin())) {
                    var particles = sim.run(STEP).particles();
                    double off = 0;
                    int looked = 0, over = 0;
                    for (var p : particles) {
                        double x = p.get("position", 0), y = p.get("position", 1), z = p.get("position", 2);
                        if (atEdge(x) || atEdge(z)) continue;
                        double top = what.equals(CollideBlocksBlock.FLUIDS) ? basin(x, z) ? SURFACE : Double.NaN
                                : what.equals(CollideBlocksBlock.BOTH) && basin(x, z) ? SURFACE : top(x, z);
                        if (Double.isNaN(top)) {
                            over++;
                            if (without.equals(OnGroundBlock.AT_HEIGHT)) off = Math.max(off, Math.abs(y + 2.75));
                            else if (y < 0.2 || y > 0.9) off = 1;
                        } else {
                            looked++;
                            off = Math.max(off, Math.abs(y - top - 0.25));
                        }
                    }
                    var which = space + ", " + what + ", " + without + ": ";
                    ctx.check(which + "enough to look at", looked > (what.equals(CollideBlocksBlock.FLUIDS) ? 20 : 700), "> 20", looked);
                    near(ctx, which + "they are where the ground is", 0, off, 2e-3);
                    ctx.check(which + "and those over nothing", without.equals(OnGroundBlock.KILL) ? over == 0 : over > 200, without.equals(OnGroundBlock.KILL) ? "none" : "> 200", over);
                }
            }
        // twice as large, and turned: heights are its own
        try (var sim = new VfxSim(graph -> {
            var system = graph.system().capacity(300);
            system.spawn(SpawnBurstBlock.class).input("count", 300f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
            system.start(SetAttributeBlock.Position.class).between(new Vector3f(-1.9f, 0.2f, -1.9f), new Vector3f(1.9f, 0.4f, 1.9f));
            system.update(OnGroundBlock.class).input("lift", 0.25f);
            system.output(QuadOutputContext.class);
        }).in(ctx.level(), origin()).at(new Matrix4f().rotateY((float) Math.PI / 2).scale(2), origin())) {
            double off = 0;
            for (var p : sim.run(3 * STEP).particles()) {
                double x = 2 * p.get("position", 2), z = -2 * p.get("position", 0);
                if (!atEdge(x) && !atEdge(z)) off = Math.max(off, Math.abs(2 * p.get("position", 1) - top(x, z) - 0.5));
            }
            near(ctx, "of an object twice as large", 0, off, 4e-3);
        }
    }

    private static void cellsOnGround(TestContext ctx) {
        for (var space : VFXSpace.values()) for (boolean water : new boolean[]{false, true}) {
            try (var sim = VfxSim.keeping(graph -> {
                var grid = grid(graph);
                if (space == VFXSpace.WORLD) grid.world();
                begins(grid, "ground", "Float", 0f);
                if (water) shallow(grid, ShallowWaterBlock.BLOCKS).input("above", 1.5f).input("below", 4f).input("level", -10f);
                else grid.update(OnGroundBlock.class).option(OnGroundBlock.SETS, OnGroundBlock.HEIGHT).option(OnGroundBlock.WITHOUT, OnGroundBlock.AT_HEIGHT)
                        .input("height", -4f).input("above", 1.5f);
                grid.output(QuadOutputContext.class);
            }).in(ctx.level(), origin())) {
                for (int moved = 0; moved < 2; moved++) {
                    var at = origin().add(moved, 0, 0);
                    var cells = sim.in(ctx.level(), at).run(4 * STEP).particles();
                    double off = 0;
                    for (var p : cells) {
                        double top = top(p.get("position", 0) + moved, p.get("position", 2));
                        if (Math.abs(p.get("position", 0) + moved) > 8) top = Double.NaN;
                        off = Math.max(off, Math.abs(p.get("custom_ground") - (Double.isNaN(top) ? -4 : top)));
                    }
                    near(ctx, space + (water ? ", shallow water" : ", its own module") + (moved > 0 ? ", moved on" : "") + ": the top of blocks, slabs and nothing", 0, off, 2e-3);
                }
            }
        }
    }

    // ---- shallow water -----------------------------------------------------------------------

    private static void still(TestContext ctx) {
        for (var space : VFXSpace.values()) {
            try (var sim = VfxSim.keeping(graph -> {
                var grid = grid(graph);
                if (space == VFXSpace.WORLD) grid.world();
                begins(grid, "ground", "Float", 0f);
                begins(grid, "level", "Float", 0f);
                shallow(grid, ShallowWaterBlock.BLOCKS).input("above", 1.5f).input("below", 4f).input("level", 0.3f);
                grid.output(QuadOutputContext.class);
            }).in(ctx.level(), origin())) {
                for (int steps : new int[]{1, 60}) {
                    double depth = 0, level = 0, speed = 0;
                    var cells = sim.run(steps * STEP).particles();
                    for (int i = 0; i < cells.size(); i++) {
                        double top = top(x(i), z(i)), ground = Double.isNaN(top) ? -4 : top;
                        depth = Math.max(depth, Math.abs(cells.get(i).get("custom_depth") - Math.max(0.3 - ground, 0)));
                        level = Math.max(level, Math.abs(cells.get(i).get("custom_level") - Math.max(0.3, ground)));
                        speed = Math.max(speed, VfxSim.length(cells.get(i), "velocity"));
                    }
                    var what = space + " after " + steps + ": ";
                    near(ctx, what + "up to its level", 0, depth, 3e-3);
                    near(ctx, what + "which it tells", 0, level, 3e-3);
                    near(ctx, what + "and calm", 0, speed, 0.01);
                }
            }
        }
        // no more of it when the effect lies lower: the level is a height in the world then
        try (var sim = VfxSim.keeping(graph -> {
            var grid = grid(graph);
            begins(grid, "ground", "Float", 0f);
            shallow(grid, ShallowWaterBlock.BLOCKS).option(ShallowWaterBlock.SPACE, VFXSpace.WORLD.id()).input("level", (float) origin().y + 0.3f);
            grid.output(QuadOutputContext.class);
        }).in(ctx.level(), origin().sub(0, 0.25, 0))) {
            var cells = sim.run(STEP).particles();
            near(ctx, "by a height in the world", 0.3, cells.get(20 + 16 * N).get("custom_depth"), 5e-3);
        }
    }

    private static void seeping(TestContext ctx) {
        for (float step : new float[]{STEP, 0.01f}) {
            try (var sim = new VfxSim(graph -> {
                var grid = grid(graph);
                seed(grid, "ground:FLOAT depth:FLOAT", "ground = number / 32 < 16 ? 0.0 : 5.0; depth = number / 32 < 16 ? 0.5 : 0.04;");
                shallow(grid, ShallowWaterBlock.ATTRIBUTE).option(ShallowWaterBlock.BORDERS, ShallowWaterBlock.CLOSED).input("seepage", 0.02f).input("level", -1f).input("gravity", 0f);
                grid.output(QuadOutputContext.class);
            }).step(step)) {
                var cells = sim.run(1).particles();
                near(ctx, "what is thin, with steps of " + step, 0.02, cells.get(16 + 24 * N).get("custom_depth"), 5e-4);
                near(ctx, "not what is deep", 0.5, cells.get(16 + 8 * N).get("custom_depth"), 1e-5);
                near(ctx, "and no more than all of it", 0, sim.run(2).particles().get(16 + 24 * N).get("custom_depth"), 1e-6);
            }
        }
    }

    // ---- stirring ----------------------------------------------------------------------------

    private static VFXSystemBuilder.Node point(VFXSystemBuilder grid, float radius, Vector3f velocity) {
        return grid.update(StirBlock.class).option(StirBlock.BY, StirBlock.POINT).input("position", new Vector3f(1, 0, -2)).input("radius", radius).input("velocity", velocity);
    }

    private static void stirred(TestContext ctx) {
        // all the ways a grid can go, on its side and as a box too
        for (int kind = 0; kind < 3; kind++) {
            int x = kind == 1 ? 1 : N, y = kind == 0 ? 1 : N, z = kind == 2 ? 8 : N;
            var what = List.of("level: ", "upright: ", "a box: ").get(kind);
            var size = new Vector3f(x == 1 ? 1 : x * CELL, y == 1 ? 1 : y * CELL, z * CELL);
            var way = new Vector3f(2, 1, -1);
            var runs = new java.util.ArrayList<List<Particle>>();
            for (float step : new float[]{STEP, 0.01f}) {
                try (var sim = new VfxSim(graph -> {
                    var grid = graph.system().grid(x, y, z, size);
                    point(grid, 1.5f, way).input("position", new Vector3f(0, 0, 0)).input("strength", 5f).input("carries", 0.5f);
                    grid.output(QuadOutputContext.class);
                }).step(step)) {
                    runs.add(sim.run(0.2).particles());
                }
            }
            double inside = 0, outside = 0, across = 0;
            double share = 1 - Math.exp(-1);
            for (var p : runs.getFirst()) {
                double far = Math.sqrt(p.get("position", 0) * p.get("position", 0) + p.get("position", 1) * p.get("position", 1) + p.get("position", 2) * p.get("position", 2));
                for (int c = 0; c < 3; c++) {
                    double got = p.get("velocity", c);
                    boolean spans = new int[]{x, y, z}[c] > 1;
                    if (!spans) across = Math.max(across, Math.abs(got));
                    else if (far < 1.5 - CELL / 2 - 1e-3) inside = Math.max(inside, Math.abs(got - way.get(c) * 0.5 * share));
                    else if (far > 1.5 + CELL / 2 + 1e-3) outside = Math.max(outside, Math.abs(got));
                }
            }
            near(ctx, what + "inside it all goes along", 0, inside, 2e-3);
            near(ctx, what + "outside nothing does", 0, outside, 0);
            near(ctx, what + "nor across its cells", 0, across, 0);
            for (int c = 0; c < 3; c++) near(ctx, what + "whatever the steps", 0, apart(runs.getFirst(), runs.getLast(), "velocity", c), 2e-3);
        }
        // the point given in the world, for an object that is elsewhere, turned and larger, and has a grid of either kind
        for (var space : VFXSpace.values()) {
            var pose = new Matrix4f().translate(3, 0, 1).rotateY((float) Math.PI / 2).scale(space == VFXSpace.LOCAL ? 2 : 1);
            var at = new Vector3d(1000, 64, -1000);
            try (var sim = new VfxSim(graph -> {
                var grid = grid(graph);
                if (space == VFXSpace.WORLD) grid.world();
                point(grid, 1.5f, new Vector3f(2, 0, 0)).option(StirBlock.SPACE, VFXSpace.WORLD.id()).input("position", new Vector3f(1004, 64, -998)).input("strength", 100f).input("softness", 0f);
                grid.output(QuadOutputContext.class);
            }).at(pose, at)) {
                int in = 0;
                double off = 0;
                for (var p : sim.run(0.5).particles()) {
                    var place = new Vector3f(p.get("position", 0), p.get("position", 1), p.get("position", 2));
                    var way = new Vector3f(p.get("velocity", 0), p.get("velocity", 1), p.get("velocity", 2));
                    if (space == VFXSpace.LOCAL) {
                        pose.transformPosition(place);
                        pose.transformDirection(way);
                    }
                    double far = Math.hypot(place.x - 4, place.z - 2), cell = space == VFXSpace.LOCAL ? CELL : CELL / 2;
                    if (far < 1.5 - cell) in++;
                    if (far < 1.5 - cell) off = Math.max(off, way.distance(2, 0, 0));
                    if (far > 1.5 + cell) off = Math.max(off, way.length());
                }
                ctx.check(space + ": some are in it", in > 3, "> 3", in);
                near(ctx, space + ": where it is in the world", 0, off, 1e-3);
            }
        }
        // nothing to divide by
        try (var sim = new VfxSim(graph -> {
            var grid = grid(graph);
            point(grid, 0, new Vector3f());
            grid.update(WavesBlock.class);
            grid.output(QuadOutputContext.class);
        })) {
            ctx.check("a point of no size at rest", sim.run(1).particles().stream().allMatch(p -> p.get("velocity", 0) == 0 && Float.isFinite(p.get("custom_height"))));
        }
    }

    private static void makesWaves(TestContext ctx) {
        var runs = new java.util.ArrayList<List<Particle>>();
        for (float step : new float[]{STEP, 0.01f}) {
            try (var sim = new VfxSim(graph -> {
                var grid = grid(graph);
                point(grid, 1.5f, new Vector3f(3, 0, 0)).input("position", new Vector3f());
                grid.update(WavesBlock.class).input("damping", 0f);
                grid.output(QuadOutputContext.class);
            }).step(step)) {
                runs.add(sim.run(0.2).particles());
            }
        }
        var cells = runs.getFirst();
        double front = cells.get(N / 2 + 1 + N / 2 * N).get("custom_height"), back = cells.get(N / 2 - 2 + N / 2 * N).get("custom_height");
        ctx.check("piled up in front", front > 0.05, "> 0.05", front);
        near(ctx, "as much as is missing behind", -front, back, 1e-3);
        near(ctx, "nothing comes from nowhere", 0, sum(cells, "custom_height"), 0.01);
        ctx.check("whatever the steps", apart(cells, runs.getLast(), "custom_height", 0) < front * 0.25, "< " + front * 0.25, apart(cells, runs.getLast(), "custom_height", 0));
    }

    private static void stirredByEntities(TestContext ctx) {
        for (int kind = 0; kind < 3; kind++) {
            boolean still = kind != 1, wanted = kind != 2;
            try (var sim = new VfxSim(graph -> {
                var grid = grid(graph);
                grid.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(1, 0, 0));
                grid.update(StirBlock.class).option(EntityOptions.WHO, wanted ? EntityOptions.LIVING : EntityOptions.PLAYERS).option(StirBlock.WHEN_STILL, still).input("strength", 100f);
                grid.output(QuadOutputContext.class);
            }).in(ctx.level(), origin().add(0, 1, 0))) {
                var cells = sim.run(1).particles();
                double held = Double.MAX_VALUE, others = Double.MAX_VALUE;
                for (int i = 0; i < cells.size(); i++) {
                    boolean near = Math.abs(x(i) - 2) < 0.7 && Math.abs(z(i) - 2) < 0.7;
                    if (near) held = Math.min(held, cells.get(i).get("velocity", 0));
                    else others = Math.min(others, cells.get(i).get("velocity", 0));
                }
                var what = List.of("one that stands: ", "it is not to count when it stands: ", "nobody of that kind: ").get(kind);
                near(ctx, what + "what is around it", 1, others, 0);
                if (kind == 0) ctx.check(what + "it holds what comes to it", held < 0.7, "< 0.7", held);
                else near(ctx, what + "nothing is held", 1, held, 0);
            }
        }
    }

    private static void pushes(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var grid = grid(graph);
            seed(grid, "ground:FLOAT depth:FLOAT", "ground = -1.0; depth = 0.0;");
            point(grid, 1.5f, new Vector3f(1.5f, 0, 0)).input("position", new Vector3f(0, -0.5f, 0));
            shallow(grid, ShallowWaterBlock.ATTRIBUTE);
            grid.output(QuadOutputContext.class);
        })) {
            var cells = sim.run(1).particles();
            near(ctx, "none comes or goes", N * N, sum(cells, "custom_depth"), N * N * 1e-4);
            double within = cells.get(N / 2 + N / 2 * N).get("velocity", 0), front = 0, back = 0;
            for (int i = 0; i < cells.size(); i++) {
                if (Math.abs(z(i)) > 1.5) continue;
                if (x(i) > 1.5 && x(i) < 4) front += cells.get(i).get("custom_depth") - 1;
                if (x(i) < -1.5 && x(i) > -4) back += cells.get(i).get("custom_depth") - 1;
            }
            ctx.check("the water in it goes along", within > 0.6 && within < 1.8, "about 1.5", within);
            ctx.check("and is higher in front than behind", front > 0.3 && back < -0.3, "> 0.3, < -0.3", front + ", " + back);
        }
        // over its head: only what reaches into the water counts
        try (var sim = new VfxSim(graph -> {
            var grid = grid(graph);
            seed(grid, "ground:FLOAT depth:FLOAT", "ground = -1.0; depth = 0.0;");
            point(grid, 0.5f, new Vector3f(3, 0, 0)).input("position", new Vector3f(0, 1.5f, 0));
            shallow(grid, ShallowWaterBlock.ATTRIBUTE);
            grid.output(QuadOutputContext.class);
        })) {
            near(ctx, "what is over the water leaves it alone", 0, VfxSim.max(sim.run(0.5).particles(), p -> VfxSim.length(p, "velocity")), 1e-5);
        }
    }

    // ---- swell -------------------------------------------------------------------------------

    private static void swell(TestContext ctx) {
        for (boolean along : new boolean[]{true, false}) for (float period : new float[]{2, 4}) {
            var highs = new double[2];
            var what = (along ? "along x" : "against z") + " every " + period + " s: ";
            for (int run = 0; run < 2; run++) {
                try (var sim = new VfxSim(graph -> {
                    // long enough for nothing to come back
                    var grid = graph.system().grid(along ? 160 : 4, 1, along ? 4 : 160, new Vector3f(along ? 80 : 2, 1, along ? 2 : 80));
                    seed(grid, "ground:FLOAT depth:FLOAT", "ground = -3.0; depth = 0.0;");
                    grid.update(SwellBlock.class).input("direction", new Vector3f(along ? 1 : 0, 0, along ? 0 : -2)).input("height", 0.4f).input("irregularity", 0f)
                            .input("period", period).input("level", 0.2f).input("length", period * 5.5f);
                    shallow(grid, ShallowWaterBlock.ATTRIBUTE).input("level", 0.2f).input("damping", 0f);
                    grid.output(QuadOutputContext.class);
                }).step(run == 0 ? STEP : STEP / 4)) {
                    double low = 9, high = -9, mean = 0;
                    sim.run(4);
                    int looks = Math.round(2 * period / STEP / 2);
                    for (int i = 0; i < looks; i++) {
                        double level = sim.run(2 * STEP).particles().get(along ? 12 + 2 * 160 : 2 + (159 - 12) * 4).get("custom_depth") - 3;
                        low = Math.min(low, level);
                        high = Math.max(high, level);
                        mean += level / looks;
                    }
                    ctx.log(what + "from " + low + " to " + high + ", about " + mean);
                    ctx.check(what + "from trough to crest", high - low > 0.3 && high - low < 0.5, "about 0.4", high - low);
                    near(ctx, what + "about its level", 0.2, mean, 0.06);
                    highs[run] = high - low;
                }
            }
            near(ctx, what + "as high whatever the steps", highs[0], highs[1], 0.05);
        }
        try (var sim = new VfxSim(graph -> {
            var grid = grid(graph);
            seed(grid, "ground:FLOAT depth:FLOAT", "ground = -3.0; depth = 0.0;");
            grid.update(SwellBlock.class).input("direction", new Vector3f(1, 0, 1)).input("irregularity", 0f);
            shallow(grid, ShallowWaterBlock.ATTRIBUTE);
            grid.output(QuadOutputContext.class);
        })) {
            var cells = sim.run(3).particles();
            double sides = 0, uneven = 0;
            for (int i = 0; i < cells.size(); i++) {
                sides = Math.max(sides, Math.abs(cells.get(i).get("custom_depth") - cells.get(i % N * N + i / N).get("custom_depth")));
                uneven = Math.max(uneven, Math.abs(cells.get(i).get("custom_depth") - 3));
            }
            near(ctx, "slantwise it comes over both sides alike", 0, sides, 1e-3);
            ctx.check("and it does come", uneven > 0.05, "> 0.05", uneven);
        }
        // the far side only hears of it when the waves get there
        try (var sim = new VfxSim(graph -> {
            var grid = grid(graph);
            seed(grid, "ground:FLOAT depth:FLOAT", "ground = -3.0; depth = 0.0;");
            grid.update(SwellBlock.class);
            shallow(grid, ShallowWaterBlock.ATTRIBUTE);
            grid.output(QuadOutputContext.class);
        })) {
            near(ctx, "it begins at one side", 3, sim.run(0.5).particles().get(N - 2 + N / 2 * N).get("custom_depth"), 1e-3);
            var later = sim.run(6).particles();
            double uneven = VfxSim.max(later, p -> Math.abs(p.get("custom_depth") - 3));
            ctx.check("and gets to the other", Math.abs(later.get(N - 2 + N / 2 * N).get("custom_depth") - 3) > 0.02 && uneven < 1.5, "> 0.02", uneven);
        }
    }

    private static void swellInWaves(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var grid = grid(graph);
            grid.update(SwellBlock.class).input("height", 0.8f).input("length", 4f).input("period", 2f).input("zone", 2f);
            grid.update(WavesBlock.class).option(WavesBlock.BORDERS, WavesBlock.FADE).input("damping", 0f);
            grid.output(QuadOutputContext.class);
        })) {
            double low = 9, high = -9, inside = 0;
            for (int i = 0; i < 100; i++) {
                var cells = sim.run(STEP).particles();
                double height = cells.get(N / 2 * N).get("custom_height");
                low = Math.min(low, height);
                high = Math.max(high, height);
                inside = Math.max(inside, Math.abs(cells.get(N / 2 + N / 2 * N).get("custom_height")));
            }
            ctx.check("from trough to crest", high - low > 0.5 && high - low < 0.95, "about 0.8", high - low);
            ctx.check("they go in", inside > 0.1 && inside < 0.8, "> 0.1", inside);
        }
    }

    // ---- foam --------------------------------------------------------------------------------

    private static void foam(TestContext ctx) {
        for (float step : new float[]{STEP, 0.01f}) {
            try (var sim = VfxSim.keeping(graph -> {
                var grid = grid(graph);
                grid.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "foam").input("value", 0.8f);
                begins(grid, "breaks", "Float", 0f);
                begins(grid, "soaked", "Float", 0f);
                begins(grid, "drift", "Vec3", new Vector3f(1, 0, 0));
                seed(grid, "ground:FLOAT depth:FLOAT", "ground = number % 32 < 16 ? -0.1 : 5.0; depth = 0.0;");
                grid.update(FoamBlock.class).input("lasts", 2f).input("dries", 4f);
                shallow(grid, ShallowWaterBlock.ATTRIBUTE);
                grid.output(QuadOutputContext.class);
            }).step(step)) {
                var what = "steps of " + step + ": ";
                var cells = sim.run(1).particles();
                var wet = cells.get(4 + 8 * N);
                var dry = cells.get(28 + 8 * N);
                near(ctx, what + "it fades", 0.8 * Math.exp(-0.5), wet.get("foam"), 0.01);
                near(ctx, what + "sooner where it is dry", 0.8 * Math.exp(-0.5 - 1.2), dry.get("foam"), 0.01);
                near(ctx, what + "nothing breaks", 0, wet.get("custom_breaks"), 0);
                near(ctx, what + "under water it is wet", 1, wet.get("custom_soaked"), 0);
                near(ctx, what + "and only there", 0, dry.get("custom_soaked"), 0);
                near(ctx, what + "patterns come back", Math.exp(-0.25), wet.get("custom_drift", 0), 0.01);
            }
        }
        try (var sim = VfxSim.keeping(graph -> {
            var grid = grid(graph);
            begins(grid, "soaked", "Float", 0f);
            seed(grid, "ground:FLOAT depth:FLOAT", "ground = 0.0; depth = 0.02;");
            grid.update(FoamBlock.class).input("dries", 4f);
            shallow(grid, ShallowWaterBlock.ATTRIBUTE).input("seepage", 0.1f);
            grid.output(QuadOutputContext.class);
        })) {
            near(ctx, "where water was the ground dries", Math.exp(-1), sim.run(4.2).particles().getFirst().get("custom_soaked"), 0.03);
        }
    }

    /** Without any water: a flow carries it all the same. */
    private static void foamGoes(TestContext ctx) {
        var middle = new double[2];
        for (int run = 0; run < 2; run++) {
            try (var sim = VfxSim.keeping(graph -> {
                var grid = grid(graph);
                begins(grid, "drift", "Vec3", new Vector3f());
                grid.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(2, 0, 0));
                seed(grid, "foam:FLOAT", "vec2 at = vec2(number % 32 - 10, number / 32 - 16); foam = 0.8 * exp(-dot(at, at) / 9.0);");
                grid.update(FoamBlock.class).input("lasts", 100f);
                grid.output(QuadOutputContext.class);
            }).step(run == 0 ? STEP : STEP / 4)) {
                var cells = sim.run(1.5).particles();
                double sum = 0, at = 0;
                for (int i = 0; i < cells.size(); i++) {
                    sum += cells.get(i).get("foam");
                    at += cells.get(i).get("foam") * x(i);
                }
                middle[run] = at / sum;
                near(ctx, "as far as the flow goes", (10.5 * CELL - SIDE / 2) + 3, middle[run], 0.05);
                near(ctx, "and patterns with it", 2 * (1 - Math.exp(-0.25 * 1.5)) / 0.25, cells.get(16 + 16 * N).get("custom_drift", 0), 0.05);
            }
        }
        near(ctx, "whatever the steps", middle[0], middle[1], 0.02);
    }

    private static void breaks(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            var grid = grid(graph);
            begins(grid, "breaks", "Float", 0f);
            begins(grid, "foam", "Float", 0f);
            // a dam that bursts, on ground without a slope
            seed(grid, "ground:FLOAT depth:FLOAT", "ground = 0.0; depth = number % 32 < 8 ? 1.5 : 0.1;");
            grid.update(FoamBlock.class);
            shallow(grid, ShallowWaterBlock.ATTRIBUTE);
            grid.output(QuadOutputContext.class);
        })) {
            var cells = sim.run(1).particles();
            double breaks = VfxSim.max(cells, p -> p.get("custom_breaks")), foam = VfxSim.max(cells, p -> p.get("foam"));
            ctx.check("the front breaks", breaks > 0.5, "> 0.5", breaks);
            ctx.check("and foams, never more than all over", foam > 0.3 && foam <= 1, "0.3 to 1", foam);
            near(ctx, "what is ahead of it is calm", 0, cells.get(30 + 16 * N).get("custom_breaks"), 1e-3);
            near(ctx, "no water is lost", 32 * (8 * 1.5 + 24 * 0.1), sum(cells, "custom_depth"), 0.05);
        }
        try (var sim = VfxSim.keeping(graph -> {
            var grid = grid(graph);
            begins(grid, "breaks", "Float", 0f);
            seed(grid, "height:FLOAT", "height = number % 32 < 16 ? 1.0 : 0.0;");
            grid.update(FoamBlock.class);
            grid.update(WavesBlock.class);
            grid.output(QuadOutputContext.class);
        })) {
            var cells = sim.run(STEP).particles();
            ctx.check("a steep wave breaks", cells.get(16 + 16 * N).get("custom_breaks") > 0.5, "> 0.5", cells.get(16 + 16 * N).get("custom_breaks"));
            near(ctx, "a flat one does not", 0, cells.get(4 + 16 * N).get("custom_breaks"), 0);
        }
    }

    // ---- floating ----------------------------------------------------------------------------

    private static void floating(TestContext ctx) {
        for (int kind = 0; kind < 4; kind++) {
            boolean gridInWorld = (kind & 1) != 0, inWorld = (kind & 2) != 0;
            var what = (gridInWorld ? "world" : "local") + " grid, " + (inWorld ? "world" : "local") + " particles: ";
            try (var sim = new VfxSim(graph -> {
                var grid = grid(graph);
                if (gridInWorld) grid.world();
                // it turns once in 2 pi seconds, over a slope
                seed(grid, "height:FLOAT velocity:VEC3", "vec2 at = vec2(number % 32, number / 32) - 15.5; height = at.x * 0.05; velocity = vec3(at.y, 0.0, -at.x) * 0.5;");
                grid.update(WavesBlock.class).input("speed", 0f).input("damping", 0f);
                grid.output(QuadOutputContext.class);
                var things = graph.system().capacity(200);
                if (inWorld) things.world();
                things.spawn(SpawnBurstBlock.class).input("count", 200f);
                things.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
                things.start(SetAttributeBlock.Position.class).between(new Vector3f(-9, 3, -4), new Vector3f(4, 3, 4));
                things.start(FloatBlock.class).option(SystemReference.SYSTEM, "grid").input("lift", 0.2f);
                things.update(FloatBlock.class).option(SystemReference.SYSTEM, "grid").input("lift", 0.2f);
                things.update(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("", "orientation:VEC4 customData0:VEC4", "customData0 = orientation;"));
                things.output(QuadOutputContext.class);
            }).at(new Matrix4f().translate(3, 1, 0), new Vector3d(1000, 64, -1000))) {
                for (int steps : new int[]{1, 10}) {
                    double height = 0, flow = 0, turned = 0, left = 0;
                    int over = 0;
                    for (var p : sim.run(steps * STEP).particles(1)) {
                        double x = p.get("position", 0) - (inWorld ? 3 : 0), y = p.get("position", 1) - (inWorld ? 1 : 0), z = p.get("position", 2);
                        if (x < -8.3 && steps == 1) left = Math.max(left, Math.abs(y - 3));
                        // further out they are not held on their way around
                        if (Math.hypot(x, z) > 4) continue;
                        over++;
                        height = Math.max(height, Math.abs(y - x / CELL * 0.05 - 0.2));
                        flow = Math.max(flow, Math.hypot(p.get("velocity", 0) - z, p.get("velocity", 2) + x));
                        turned = Math.max(turned, Math.abs(2 * Math.asin(Math.min(1, p.get("customData0", 1))) - (steps == 1 ? 1 : 11) * STEP));
                    }
                    ctx.check(what + "enough to look at", over > 30, "> 30", over);
                    near(ctx, what + "on the water", 0, height, steps == 1 ? 0.02 : 0.12);
                    near(ctx, what + "as fast as it", 0, flow, steps == 1 ? 0.3 : 1.2);
                    near(ctx, what + "they turn with it", 0, turned, steps == 1 ? STEP + 1e-3 : 0.06);
                    near(ctx, what + "what is not over it stays", 0, left, 1e-4);
                }
            }
        }
    }

    // ---- looks -------------------------------------------------------------------------------

    /** All that a sea needs: the water, waves for it and how it looks. */
    private static void least(VFXGraph graph, VFXSpace space) {
        var grid = graph.system().grid(96, 1, 96, new Vector3f(12, 1, 12));
        if (space == VFXSpace.WORLD) grid.world();
        grid.update(SwellBlock.class).input("level", 0.7f);
        grid.update(FoamBlock.class);
        grid.stage(8).block(ShallowWaterBlock.class).input("level", 0.7f).input("above", 1.6f);
        grid.output(SurfaceOutputContext.class).block(WetGroundBlock.class);
        grid.output(SurfaceOutputContext.class).block(WaterLookBlock.class);
    }

    private static void looks(TestContext ctx) {
        ctx.check("the water shader is known to read custom data", new CustomShaderMaterial(Photon.id("water")).usesCustomData());
        ctx.check("others are known not to", !new CustomShaderMaterial(Photon.id("circle")).usesCustomData());
        var graph = new VFXGraph(false);
        var output = graph.system().grid(8, 1, 8, new Vector3f(8)).output(SurfaceOutputContext.class);
        output.block(WaterLookBlock.class);
        var look = ((OutputContext) com.lowdragmc.photon.client.vfx.graph.context.VFXContext.of(output.model())).look();
        ctx.check("an output without a look gets that of water", look.source().getMaterials().getFirst().getMaterial() instanceof CustomShaderMaterial material
                && material.getShaderLocation().equals(Photon.id("water")));
        fine(ctx, "of a sheet without water", any -> any.system().grid(8, 1, 8, new Vector3f(8)).output(SurfaceOutputContext.class).block(WaterLookBlock.class));
        fine(ctx, "of waves over ground", any -> {
            var grid = any.system().grid(8, 1, 8, new Vector3f(8));
            grid.update(OnGroundBlock.class).option(OnGroundBlock.SETS, OnGroundBlock.HEIGHT);
            grid.update(WavesBlock.class);
            grid.output(SurfaceOutputContext.class).block(WaterLookBlock.class);
        });
        for (var space : VFXSpace.values()) fine(ctx, "of the least there can be in " + space, any -> least(any, space));
    }

    private static void fine(TestContext ctx, String what, Consumer<VFXGraph> build) {
        var graph = new VFXGraph(false);
        build.accept(graph);
        var errors = VFXCompiler.compile(graph).errors();
        ctx.check(what, errors.isEmpty(), "no error", errors);
    }

    private static void mistakes(TestContext ctx) {
        expect(ctx, "swell without water", "vfx.error.no_water", graph -> grid(graph).update(SwellBlock.class));
        expect(ctx, "wet ground without water", "vfx.error.no_foam", graph -> grid(graph).output(SurfaceOutputContext.class).block(WetGroundBlock.class));
        expect(ctx, "stirring what is no grid", "vfx.error.no_grid", graph -> graph.system().update(StirBlock.class));
        expect(ctx, "floating on nothing", "vfx.error.no_system", graph -> graph.system().update(FloatBlock.class).option(SystemReference.SYSTEM, "nobody"));
        expect(ctx, "floating on particles", "vfx.error.no_grid", graph -> {
            graph.system().named("dust");
            graph.system().update(FloatBlock.class).option(SystemReference.SYSTEM, "dust");
        });
        expect(ctx, "cells that die without ground", "vfx.error.grid_dies", graph -> grid(graph).update(OnGroundBlock.class).option(OnGroundBlock.WITHOUT, OnGroundBlock.KILL));
        expect(ctx, "upright water", "vfx.error.not_level", graph -> graph.system().grid(8, 8, 1, new Vector3f(8)).output(SurfaceOutputContext.class).block(WaterLookBlock.class));
    }

    private static void expect(TestContext ctx, String what, String key, Consumer<VFXGraph> build) {
        var graph = new VFXGraph(false);
        build.accept(graph);
        var errors = VFXCompiler.compile(graph).errors();
        ctx.check(what, errors.stream().anyMatch(error -> error.reason() != null && error.reason().getContents() instanceof TranslatableContents text
                && text.getKey().equals(key)), key, errors);
    }
}
