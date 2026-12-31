package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.data.world.SectionCache;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.*;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.operator.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.DoubleStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxSim.*;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

/** What particles know of the world around them, against what Minecraft itself says. */
@LDLRegisterClient(name = "vfx_world", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxWorldScenario implements UIScenario {
    private static final int SIDE = 24;
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();

    @Override
    public void define(ScenarioBuilder s) {
        s.server("build the site", sc -> {
                    var level = sc.level();
                    var origin = LightSite.claim(sc.player()).above(40);
                    ORIGIN.set(origin);
                    build(level, origin);
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    sc.player().teleportTo(level, origin.getX() + 12.5, origin.getY() + 12, origin.getZ() - 6.5, 0, 30);
                })
                .serverTicks(40)
                .ticks(10)
                .timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null
                        && ctx.level().getBlockState(ORIGIN.get().offset(SIDE - 1, 0, SIDE - 1)).is(Blocks.STONE))
                .timeoutMs(20_000).waitUntil("and its light", ctx -> ctx.level().getBrightness(LightLayer.BLOCK, ORIGIN.get().offset(13, 1, 21)) == 14)
                .step("rays hit what Minecraft's do", VfxWorldScenario::rays)
                .step("rays that go on and on", VfxWorldScenario::longRays)
                .step("particles land, slide and stop", VfxWorldScenario::collisions)
                .step("fluids", VfxWorldScenario::fluids)
                // changes are looked for every few ticks
                .ticks(10)
                .step("light", VfxWorldScenario::light)
                .step("far from the effect: asked for", ctx -> ctx.put("far", far(ctx)))
                .ticks(5)
                .step("and there a moment later", VfxWorldScenario::farArrived)
                .step("a block that goes away", VfxWorldScenario::change)
                .step("no room for what is around", VfxWorldScenario::full)
                .ticks(5)
                .step("and some again", ctx -> {
                    try (VfxSim sim = ctx.get("full")) {
                        near(ctx, "on the floor", 0.1, mean(sim.run(1).particles(), p -> p.get("position", 1)), 2e-3);
                    }
                })
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .server("put the player back", sc -> {
                    var origin = ORIGIN.get();
                    for (var pos : BlockPos.betweenClosed(origin.offset(-2, -3, -2), origin.offset(SIDE + 1, 9, SIDE + 1))) {
                        sc.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    LightSite.release(sc.player());
                });
    }

    private static void build(ServerLevel level, BlockPos origin) {
        for (var pos : BlockPos.betweenClosed(origin.offset(-2, -3, -2), origin.offset(SIDE + 1, 9, SIDE + 1))) {
            boolean floor = pos.getY() - origin.getY() <= 0 && pos.getX() >= origin.getX() && pos.getX() < origin.getX() + SIDE
                    && pos.getZ() >= origin.getZ() && pos.getZ() < origin.getZ() + SIDE;
            level.setBlock(pos, (floor ? Blocks.STONE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        // all kinds of shapes, thrown together
        var kinds = List.of(Blocks.STONE.defaultBlockState(), Blocks.OAK_FENCE.defaultBlockState(), Blocks.OAK_SLAB.defaultBlockState(),
                Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP), Blocks.OAK_STAIRS.defaultBlockState(),
                Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.HALF, Half.TOP), Blocks.COBBLESTONE_WALL.defaultBlockState(),
                Blocks.HOPPER.defaultBlockState(), Blocks.LANTERN.defaultBlockState(), Blocks.BREWING_STAND.defaultBlockState(),
                Blocks.CAULDRON.defaultBlockState(), Blocks.BAMBOO.defaultBlockState(), Blocks.CHEST.defaultBlockState(),
                Blocks.WHITE_CARPET.defaultBlockState(), Blocks.ANVIL.defaultBlockState());
        var random = new Random(7);
        for (int x = 0; x < 12; x++) for (int y = 1; y < 8; y++) for (int z = 0; z < 12; z++) {
            if (random.nextInt(5) == 0) {
                level.setBlock(origin.offset(x, y, z), kinds.get(random.nextInt(kinds.size())), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
        // two deep, level with the floor
        for (int x = 16; x < 21; x++) for (int z = 2; z < 7; z++) for (int y = -1; y <= 0; y++) {
            level.setBlock(origin.offset(x, y, z), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        level.setBlock(origin.offset(3, 1, 20), Blocks.OAK_SLAB.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(origin.offset(7, 1, 20), Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(origin.offset(13, 1, 21), Blocks.TORCH.defaultBlockState(), Block.UPDATE_ALL);
        for (int y = 1; y < 4; y++) for (int z = 14; z < 18; z++) {
            level.setBlock(origin.offset(20, y, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** Where effects are: on top of the middle of the floor. */
    private static Vector3d origin() {
        var origin = ORIGIN.get();
        return new Vector3d(origin.getX() + 12, origin.getY() + 1, origin.getZ() + 12);
    }

    /** A place of the site, counted from its corner, as an effect sees it. */
    private static Vector3f at(double x, double y, double z) {
        return new Vector3f((float) (x - 12), (float) (y - 1), (float) (z - 12));
    }

    private static Vec3 absolute(Particle p, String attribute) {
        var origin = origin();
        return new Vec3(origin.x + p.get(attribute, 0), origin.y + p.get(attribute, 1), origin.z + p.get(attribute, 2));
    }

    private static VfxSim sim(TestContext ctx, float count, Consumer<VfxGraphs> with) {
        return new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(count).capacity(8192).start(SetAttributeBlock.Lifetime.class, 1000f);
            with.accept(system);
        }).in(ctx.level(), origin());
    }

    /** Wires a value of a node to an attribute of the particle. */
    private static void rays(TestContext ctx) {
        for (var space : List.of(VFXSpace.LOCAL, VFXSpace.WORLD)) {
            try (var sim = sim(ctx, 4000, system -> {
                var graph = system.graph;
                VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
                system.space(space.id()).startBetween(SetAttributeBlock.Position.class, at(0, 1, 0), at(12, 8, 12));
                var speed = graph.addBlock(system.initialize, SpeedBlock.class);
                VFXGraph.setOption(speed, SpeedBlock.MODE, SpeedBlock.RANDOM);
                var direction = graph.addNode(GetAttributeNode.class, -600, 0);
                VFXGraph.setOption(direction, AttributeOption.ATTRIBUTE, "velocity");
                var ray = graph.addNode(RaycastBlocksNode.class, -300, 0);
                VFXGraph.setInput(ray, "distance", 6f);
                graph.connect(direction, GetAttributeNode.VALUE, ray, "direction");
                system.store(ray, "point", "scale");
                system.store(ray, "normal", "angle");
                system.store(ray, "away", "size");
            })) {
                var level = ctx.level();
                int hits = 0, wrong = 0, turned = 0, compared = 0, tall = 0, grazing = 0;
                String example = "", side = "";
                for (var p : sim.run(0.1).particles()) {
                    var from = absolute(p, "position");
                    var way = new Vec3(p.get("velocity", 0), p.get("velocity", 1), p.get("velocity", 2)).normalize();
                    if (solid(level, from)) continue;
                    var hit = clip(level, from, way);
                    compared++;
                    double expected = distance(hit, from);
                    if (expected < 6) hits++;
                    // Minecraft only asks the blocks a ray goes through, not the fence that reaches up into them
                    var under = BlockPos.containing(absolute(p, "scale").add(way.scale(1e-3))).below();
                    if (p.get("size") < expected - 0.01 && level.getBlockState(under).getCollisionShape(level, under).max(Direction.Axis.Y) > 1) {
                        tall++;
                        continue;
                    }
                    if (Math.abs(p.get("size") - expected) > 0.01) {
                        if (grazes(level, from, from.add(way.scale(expected)), from.add(way.scale(p.get("size"))))) {
                            grazing++;
                            continue;
                        }
                        wrong++;
                        if (example.isEmpty()) {
                            example = from + " along " + way + ": " + expected + " at " + hit.getBlockPos() + " "
                                    + level.getBlockState(hit.getBlockPos()) + ", GPU " + p.get("size");
                        }
                    } else if (expected < 6) {
                        // not the side Minecraft names: in a shape of several boxes it may be one of another box
                        var normal = new Vec3(p.get("angle", 0), p.get("angle", 1), p.get("angle", 2)).scale(3e-3);
                        var point = absolute(p, "scale");
                        if (!solid(level, point.subtract(normal)) || solid(level, point.add(normal))) {
                            turned++;
                            side = from + " along " + way + " at " + expected + " " + hit.getDirection() + " of " + level.getBlockState(hit.getBlockPos())
                                    + ", GPU " + p.get("size") + " " + p.get("angle", 0) + " " + p.get("angle", 1) + " " + p.get("angle", 2);
                        }
                    }
                }
                ctx.log(space + ": " + compared + " rays, " + hits + " hit, " + wrong + " differ, " + turned + " with another side, " + tall + " fences, " + grazing + " along an edge; " + example + "; " + side);
                ctx.check(space + ": many of them hit", hits > 1500, "> 1500", hits);
                ctx.check(space + ": where Minecraft's do", wrong == 0, "none", wrong + ", first " + example);
                ctx.check(space + ": hardly one along an edge", grazing <= compared / 200, "< " + compared / 200, grazing);
                ctx.check(space + ": on the same side", turned <= compared / 200, "all", turned);
            }
        }
    }

    private static BlockHitResult clip(Level level, Vec3 from, Vec3 way) {
        return level.clip(new ClipContext(from, from.add(way.scale(6)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
    }

    private static double distance(HitResult hit, Vec3 from) {
        return hit.getType() == HitResult.Type.MISS ? 6 : hit.getLocation().distanceTo(from);
    }

    /** Whether one of the places is by an edge, where a contact is left out: what lies on one block is not to catch on the next. */
    private static boolean grazes(Level level, Vec3... places) {
        double close = 2e-3;
        for (var place : places) {
            // from one lower: a wall reaches up into the block above it
            for (var pos : BlockPos.betweenClosed(BlockPos.containing(place.subtract(close, 1, close)), BlockPos.containing(place.add(close, close, close)))) {
                for (var box : level.getBlockState(pos).getCollisionShape(level, pos).move(pos.getX(), pos.getY(), pos.getZ()).toAabbs()) {
                    if (!box.inflate(close).contains(place)) continue;
                    int sides = 0;
                    for (var axis : Direction.Axis.values()) {
                        double at = place.get(axis);
                        if (Math.abs(at - box.min(axis)) < close || Math.abs(at - box.max(axis)) < close) sides++;
                    }
                    if (sides > 1) return true;
                }
            }
        }
        return false;
    }

    private static void longRays(TestContext ctx) {
        var away = new ArrayList<List<Float>>();
        for (float distance : new float[] {30, 1e5f}) {
            try (var sim = sim(ctx, 1000, system -> {
                VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
                long block = 0;
                for (var each : system.initialize.getBlocks()) each.setUid(new UUID(7, block++));
                system.startBetween(SetAttributeBlock.Position.class, at(0, 1, 0), at(12, 8, 12))
                        .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-1), new Vector3f(1));
                for (var each : system.initialize.getBlocks()) each.setUid(new UUID(7, block++));
                system.store(ray(system, distance), "away", "size");
            })) {
                away.add(sim.run(0.1).particles().stream().sorted(Comparator.comparing(Particle::slot)).map(p -> p.get("size")).toList());
            }
        }
        int hits = 0, wrong = 0;
        for (int i = 0; i < away.getFirst().size(); i++) {
            float near = away.getFirst().get(i), far = away.getLast().get(i);
            if (near < 30) hits++;
            // the longer the way, the fewer digits its share has
            if (near < 30 ? Math.abs(near - far) > 0.05 : far < 29.9) wrong++;
        }
        ctx.check("many hit", hits > 300, "> 300", hits);
        ctx.check("the same", wrong <= 2, 0, wrong);

        try (var sim = sim(ctx, 100, system -> {
            system.start(SetAttributeBlock.Position.class, new Vector3f(0, Float.NaN, 0)).start(SetAttributeBlock.Velocity.class, new Vector3f(1, 0, 0));
            system.store(ray(system, 6), "away", "size");
        })) {
            near(ctx, "one from nowhere hits nothing", 6, VfxSim.min(sim.run(0.1).particles(), p -> p.get("size")), 0);
        }
    }

    private static NodeModel ray(VfxGraphs system, float distance) {
        var direction = system.graph.addNode(GetAttributeNode.class, -600, 0);
        VFXGraph.setOption(direction, AttributeOption.ATTRIBUTE, "velocity");
        var ray = system.graph.addNode(RaycastBlocksNode.class, -300, 0);
        VFXGraph.setInput(ray, "distance", distance);
        system.graph.connect(direction, GetAttributeNode.VALUE, ray, "direction");
        return ray;
    }

    private static boolean solid(Level level, Vec3 point) {
        var pos = BlockPos.containing(point);
        for (var at : List.of(pos, pos.below())) {
            for (var box : level.getBlockState(at).getCollisionShape(level, at).toAabbs()) {
                if (box.move(at).contains(point)) return true;
            }
        }
        return false;
    }

    private static NodeModel falling(VfxGraphs system, float bounce, float friction) {
        VFXGraph.setInput(system.start(SetAttributeBlock.Size.class, 0.2f).each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
        var block = system.each(CollideBlocksBlock.class);
        VFXGraph.setInput(block, "bounce", bounce);
        VFXGraph.setInput(block, "friction", friction);
        return block;
    }

    private static void collisions(TestContext ctx) {
        try (var sim = sim(ctx, 1000, system -> {
            system.startBetween(SetAttributeBlock.Position.class, at(1, 2, 14.2), at(11, 5, 17.8));
            falling(system, 0.4f, 0.1f);
        })) {
            double lowest = 9;
            for (int i = 0; i < 40; i++) lowest = Math.min(lowest, min(sim.run(0.1).particles(), p -> p.get("position", 1)));
            ctx.check("none sinks into the floor", lowest > 0.099, "0.1", lowest);
            var rested = sim.particles();
            near(ctx, "they come to rest on it", 0.1, max(rested, p -> p.get("position", 1)), 2e-3);
            ctx.check("having touched it", min(rested, p -> p.get("collisions")) > 1);
        }
        try (var sim = sim(ctx, 1000, system -> {
            system.startBetween(SetAttributeBlock.Position.class, at(1, 5, 14.2), at(11, 9, 17.8))
                    .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(0, -900, 0), new Vector3f(0, -50, 0));
            falling(system, 0f, 0f);
        })) {
            var after = sim.run(0.5).particles();
            near(ctx, "fast ones do not get through: lowest", 0.1, min(after, p -> p.get("position", 1)), 2e-3);
        }
        try (var sim = sim(ctx, 200, system -> {
            system.startBetween(SetAttributeBlock.Position.class, at(1, 1.1, 14.2), at(3, 1.1, 17.8))
                    .start(SetAttributeBlock.Velocity.class, new Vector3f(2, 0, 0));
            falling(system, 0f, 0f);
        })) {
            var before = sim.run(0.05).particles();
            var after = sim.run(5).particles();
            near(ctx, "none catches on the next block", 10, mean(after, p -> p.get("position", 0)) - mean(before, p -> p.get("position", 0)), 0.01);
            near(ctx, "nor slows down", 2, min(after, p -> p.get("velocity", 0)), 1e-3);
            var stopped = sim.run(6).particles();
            near(ctx, "a wall stops them", 20 - 12 - 0.1, max(stopped, p -> p.get("position", 0)), 2e-3);
            near(ctx, "all of them", 20 - 12 - 0.1, min(stopped, p -> p.get("position", 0)), 2e-3);
        }
        for (var place : List.of(at(3.5, 4, 20.5), at(7.5, 4, 20.5))) {
            try (var sim = sim(ctx, 10, system -> {
                system.start(SetAttributeBlock.Position.class, place);
                falling(system, 0f, 0f);
            })) {
                boolean slab = place.x < -7;
                near(ctx, slab ? "on a slab" : "on a fence", slab ? 0.6 : 1.6, mean(sim.run(3).particles(), p -> p.get("position", 1)), 2e-3);
            }
        }
        // put into the ground: out again the short way
        try (var sim = sim(ctx, 10, system -> {
            system.start(SetAttributeBlock.Position.class, at(5.5, 0.8, 15.5));
            falling(system, 0f, 0f);
        })) {
            near(ctx, "out of the ground", 0.1, mean(sim.run(1).particles(), p -> p.get("position", 1)), 2e-3);
        }
    }

    private static void fluids(TestContext ctx) {
        try (var sim = sim(ctx, 500, system -> {
            system.startBetween(SetAttributeBlock.Position.class, at(16.2, 3, 2.2), at(20.8, 5, 6.8));
            VFXGraph.setOption(falling(system, 0f, 0f), CollideBlocksBlock.WITH, CollideBlocksBlock.BOTH);
        })) {
            // a surface is an eighth or so below the edge
            near(ctx, "on the water", 8 / 9.0 - 1 + 0.1, mean(sim.run(3).particles(), p -> p.get("position", 1)), 5e-3);
        }
        try (var sim = sim(ctx, 500, system -> {
            system.startBetween(SetAttributeBlock.Position.class, at(16.2, 3, 2.2), at(20.8, 5, 6.8));
            falling(system, 0f, 0f);
            var there = system.graph.addNode(BlockAtNode.class, -300, 0);
            system.store(there, "depth", "alpha");
        })) {
            var sunk = sim.run(3).particles();
            near(ctx, "through it to the ground", -2 + 0.1, mean(sunk, p -> p.get("position", 1)), 2e-3);
            near(ctx, "how deep that is", 8 / 9.0 + 1 - 0.1, mean(sunk, p -> p.get("color", 3)), 5e-3);
        }
        for (var when : List.of(KillInBlocksBlock.IN_FLUIDS, KillInBlocksBlock.OUT_OF_FLUIDS, KillInBlocksBlock.IN_BLOCKS)) {
            try (var sim = sim(ctx, 900, system -> {
                VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
                system.startBetween(SetAttributeBlock.Position.class, at(16, -2, 2), at(21, 1, 7));
                VFXGraph.setOption(system.each(KillInBlocksBlock.class), KillInBlocksBlock.WHEN, when);
            })) {
                var left = sim.run(0.1).particles();
                double water = 8 / 9.0 - 1;
                boolean right = switch (when) {
                    case KillInBlocksBlock.IN_FLUIDS -> left.stream().allMatch(p -> p.get("position", 1) < -2 || p.get("position", 1) > water - 1e-3);
                    case KillInBlocksBlock.OUT_OF_FLUIDS -> left.stream().allMatch(p -> p.get("position", 1) >= -2 && p.get("position", 1) < water + 1e-3);
                    default -> left.stream().allMatch(p -> p.get("position", 1) >= -2 - 1e-3);
                };
                ctx.check("killed " + when.toLowerCase(java.util.Locale.ROOT) + ", of 900 left " + left.size(), right && left.size() > 30 && left.size() < 850);
            }
        }
    }

    /** Too close to the next block to say which one rounding puts it in. */
    private static boolean onEdge(Vec3 at) {
        return DoubleStream.of(at.x, at.y, at.z).anyMatch(v -> Math.abs(v - Math.rint(v)) < 1e-3);
    }

    private static void light(TestContext ctx) {
        try (var sim = sim(ctx, 4000, system -> {
            VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
            system.startBetween(SetAttributeBlock.Position.class, at(2, 1, 12), at(23, 8, 23));
            system.store(system.graph.addNode(LightAtNode.class, -300, 0), "light", "light");
        })) {
            var level = ctx.level();
            int wrong = 0, lit = 0;
            var example = "";
            for (var p : sim.run(0.1).particles()) {
                var at = absolute(p, "position");
                var pos = BlockPos.containing(at);
                if (onEdge(at)) continue;
                int block = level.getBrightness(LightLayer.BLOCK, pos), sky = level.getBrightness(LightLayer.SKY, pos);
                if (block > 0) lit++;
                if (block == Math.round(p.get("light", 0)) && sky == Math.round(p.get("light", 1))) continue;
                wrong++;
                example = pos + ": " + block + "/" + sky + ", GPU " + p.get("light", 0) + "/" + p.get("light", 1);
            }
            ctx.check("the light of every place, " + lit + " of them lit by the torch", wrong == 0 && lit > 1000, "none wrong", wrong + " " + example);
        }
    }

    /** Particles that fall onto the site from an effect 48 blocks away from it. */
    private static VfxSim far(TestContext ctx) {
        var origin = origin().sub(48, 0, 0);
        var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(100).capacity(8192).start(SetAttributeBlock.Lifetime.class, 1000f);
            system.startBetween(SetAttributeBlock.Position.class, at(1, 2, 14.2).add(48, 0, 0), at(11, 5, 17.8).add(48, 0, 0));
            VFXGraph.setOption(system.update, UpdateContext.MOVE, true);
            var kill = system.each(KillInBlocksBlock.class);
            VFXGraph.setOption(kill, KillInBlocksBlock.WHEN, KillInBlocksBlock.OUT_OF_FLUIDS);
        }).in(ctx.level(), origin);
        ctx.check("nobody knows yet", sim.run(0.05).particles().size() == 100);
        return sim;
    }

    private static void farArrived(TestContext ctx) {
        try (VfxSim sim = ctx.get("far")) {
            ctx.check("they are not in water, and that is known by now", sim.run(0.05).particles().isEmpty(), 0, sim.particles().size());
        }
    }

    private static VfxSim above(TestContext ctx) {
        return sim(ctx, 100, system -> {
            system.start(SetAttributeBlock.Position.class, at(5.5, 2.5, 15.5));
            falling(system, 0f, 0f);
        });
    }

    /** The first block of a section must not stand for all of it. */
    private static void full(TestContext ctx) {
        var pos = ORIGIN.get().offset(SIDE - 1, 0, SIDE - 1);
        SectionCache.setMost(0);
        // after a change nothing stays that nobody uses
        ctx.level().setBlock(pos, Blocks.GLASS.defaultBlockState(), Block.UPDATE_CLIENTS);
        try (var sim = above(ctx)) {
            double low = mean(sim.run(1).particles(), p -> p.get("position", 1));
            ctx.check("nothing is there", low < -2, "< -2", low);
        } finally {
            SectionCache.setMost(-1);
            ctx.level().setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        ctx.put("full", above(ctx).run(0.05));
    }

    private static void change(TestContext ctx) {
        try (var sim = sim(ctx, 100, system -> {
            system.start(SetAttributeBlock.Position.class, at(5.5, 1.5, 15.5));
            falling(system, 0f, 0f);
        })) {
            near(ctx, "on the floor", 0.1, mean(sim.run(1).particles(), p -> p.get("position", 1)), 2e-3);
            var level = ctx.level();
            var pos = ORIGIN.get().offset(5, 0, 15);
            BlockState before = level.getBlockState(pos);
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            near(ctx, "taken away, they fall into the hole", -0.9, mean(sim.run(2).particles(), p -> p.get("position", 1)), 2e-3);
            level.setBlock(pos, before, Block.UPDATE_CLIENTS);
        }
    }
}
