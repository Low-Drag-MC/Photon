package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.collider.ColliderConfig;
import com.lowdragmc.photon.client.gameobject.collider.ColliderObject;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CarriedByLiquidBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidFoamBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.LiquidAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.LiquidDropNode;
import com.lowdragmc.photon.client.vfx.runtime.VFXHost;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxSim.max;
import static com.lowdragmc.photon.uitest.VfxSim.mean;
import static com.lowdragmc.photon.uitest.VfxSim.min;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;
import static org.lwjgl.opengl.GL11C.glFinish;

/** Liquids of particles, in numbers. */
@LDLRegisterClient(name = "vfx_liquid", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxLiquidScenario implements UIScenario {
    private static final float STEP = 1 / 60f;
    private static final float GRAVITY = 9.81f;
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();

    @Override
    public void configure(ScenarioOptions options) {
        // graphics built into a processor take their time
        options.requiresWorld(true).scenarioTimeoutMs(600_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("a dam breaks", VfxLiquidScenario::dam)
                .step("at any frame rate", VfxLiquidScenario::rates)
                .step("at a frame rate that jumps", VfxLiquidScenario::jumps)
                .step("what it costs", VfxLiquidScenario::costs)
                .step("other stuff", VfxLiquidScenario::stuff)
                .step("poured", VfxLiquidScenario::pours)
                .step("the same every time", VfxLiquidScenario::repeats)
                .step("a drop alone falls", VfxLiquidScenario::falls)
                .step("all in one place", VfxLiquidScenario::bursts)
                .step("honey is slower", VfxLiquidScenario::flows)
                .step("wherever it is", VfxLiquidScenario::places)
                .step("it stays while the box goes on", VfxLiquidScenario::staysBehind)
                .step("a ball goes through it", VfxLiquidScenario::bodies)
                .step("what leaves the box", VfxLiquidScenario::leaves)
                .step("it foams", VfxLiquidScenario::foams)
                .step("its colours mix", VfxLiquidScenario::mixes)
                .step("with few steps a second", VfxLiquidScenario::slowSteps)
                .step("others float on it", VfxLiquidScenario::floats)
                .step("and know about it", VfxLiquidScenario::knows)
                .server("a basin", sc -> {
                    var origin = LightSite.claim(sc.player()).above(40);
                    ORIGIN.set(origin);
                    basin(sc.level(), true);
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    sc.player().teleportTo(sc.level(), origin.getX(), origin.getY() + 3, origin.getZ() - 8.5, 0, 25);
                })
                .timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null && ctx.level().getBlockState(ORIGIN.get().offset(2, 5, 2)).is(Blocks.STONE))
                .step("blocks hold it", VfxLiquidScenario::blocks)
                .server("put the player back", sc -> {
                    basin(sc.level(), false);
                    LightSite.release(sc.player());
                })
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    /** Three by three blocks inside, and closed, with a stair and a slab in it. */
    private static void basin(ServerLevel level, boolean there) {
        var stone = there ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
        for (var pos : BlockPos.betweenClosed(ORIGIN.get().offset(-2, 0, -2), ORIGIN.get().offset(2, 5, 2))) {
            var at = pos.subtract(ORIGIN.get());
            boolean inside = at.getY() > 0 && at.getY() < 5 && Math.abs(at.getX()) < 2 && Math.abs(at.getZ()) < 2;
            level.setBlock(pos, inside ? Blocks.AIR.defaultBlockState() : stone, Block.UPDATE_CLIENTS);
        }
        if (!there) return;
        level.setBlock(ORIGIN.get().offset(1, 1, 1), Blocks.STONE_STAIRS.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(ORIGIN.get().offset(-1, 1, 1), Blocks.STONE_SLAB.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    /** A block of water in a tank of 4 by 3 by 2 blocks that stands on y = 0. */
    static VfxGraphs tank(VFXGraph graph, int count, Vector3f from, Vector3f to) {
        var system = new VfxGraphs(graph).capacity(count).burst(count).start(SetAttributeBlock.Lifetime.class, 1000f)
                .startBetween(SetAttributeBlock.Position.class, from, to);
        VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -GRAVITY, 0));
        var liquid = system.each(LiquidBlock.class);
        VFXGraph.setInput(liquid, LiquidBlock.BOX_SIZE, new Vector3f(4, 3, 2));
        VFXGraph.setInput(liquid, LiquidBlock.BOX_CENTER, new Vector3f(0, 1.5f, 0));
        VFXGraph.setOption(liquid, LiquidBlock.RESOLUTION, 32);
        VFXGraph.setOption(liquid, LiquidBlock.OUTSIDE, LiquidBlock.STAY);
        return system;
    }

    private static VfxSim dam(int count) {
        return VfxSim.keeping(graph -> tank(graph, count, new Vector3f(-2, 0, -1), new Vector3f(-1, 2, 1)));
    }

    private static double energy(List<VfxSim.Particle> particles) {
        return mean(particles, p -> GRAVITY * p.get("position", 1) + kinetic(p));
    }

    private static double kinetic(VfxSim.Particle p) {
        double v = VfxSim.length(p, "velocity");
        return v * v / 2;
    }

    private static String look(List<VfxSim.Particle> water) {
        return "middle %.3f %.3f %.3f, x %.3f..%.3f, y %.3f..%.3f, moving %.4f, fastest %.2f, energy %.3f, density %.3f..%.3f, mean %.3f".formatted(
                mean(water, p -> p.get("position", 0)), mean(water, p -> p.get("position", 1)), mean(water, p -> p.get("position", 2)),
                min(water, p -> p.get("position", 0)), max(water, p -> p.get("position", 0)), min(water, p -> p.get("position", 1)),
                max(water, p -> p.get("position", 1)), mean(water, VfxLiquidScenario::kinetic), max(water, p -> VfxSim.length(p, "velocity")), energy(water),
                min(water, p -> p.get("density")), max(water, p -> p.get("density")), mean(water, p -> p.get("density")));
    }

    /** Milliseconds the GPU takes for a second of it. */
    private static double millis(VfxSim sim, double seconds) {
        glFinish();
        long start = System.nanoTime();
        sim.run(seconds);
        glFinish();
        return (System.nanoTime() - start) / 1e6 / seconds;
    }

    private static void costs(TestContext ctx) {
        for (int count : new int[]{0, 16384, 100_000, 300_000}) {
            try (var sim = new VfxSim(graph -> {
                float wide = count / 4096f / 4 / 1.5f;
                var system = tank(graph, Math.max(count, 1), new Vector3f(-wide / 2, 0, -2), new Vector3f(wide / 2, 1.5f, 2));
                var liquid = system.update.getBlocks().getLast();
                VFXGraph.setInput(liquid, LiquidBlock.BOX_SIZE, new Vector3f(16, 4, 4));
                VFXGraph.setInput(liquid, LiquidBlock.BOX_CENTER, new Vector3f(0, 2, 0));
                VFXGraph.setOption(liquid, LiquidBlock.RESOLUTION, 128);
            }).step(STEP)) {
                sim.run(0.5);
                for (int i = 0; i < 3; i++) ctx.log("costs: %d drops, %.3f ms a frame".formatted(count, millis(sim, 0.5) / 60));
            }
        }
    }

    static NodeModel liquid(VfxGraphs system) {
        return system.update.getBlocks().getLast();
    }

    private static VfxSim dam(int count, Consumer<VfxGraphs> with) {
        return VfxSim.keeping(graph -> with.accept(tank(graph, count, new Vector3f(-2, 0, -1), new Vector3f(-1, 2, 1))));
    }

    private static void stuff(TestContext ctx) {
        for (var kind : new String[]{LiquidBlock.SAND, LiquidBlock.SNOW, LiquidBlock.JELLY}) {
            try (var sim = dam(16384, system -> {
                VFXGraph.setOption(liquid(system), LiquidBlock.MATERIAL, kind);
            }).step(STEP)) {
                double before = Double.NaN;
                for (int i = 0; i < 12; i++) {
                    var stuff = sim.run(0.25).particles();
                    ctx.log("%s %.2f s: %s".formatted(kind, (i + 1) * 0.25, look(stuff)));
                    double now = energy(stuff);
                    if (i > 0 && !kind.equals(LiquidBlock.JELLY)) ctx.check("%s: no energy out of nothing at %.2f s".formatted(kind, (i + 1) * 0.25), now <= before + 0.05, "<= " + before, now);
                    before = now;
                }
                var sb = new StringBuilder();
                var stuff = sim.particles();
                for (double x = -2; x < 2; x += 0.25) {
                    double from = x;
                    var there = stuff.stream().filter(p -> p.get("position", 0) >= from && p.get("position", 0) < from + 0.25).toList();
                    sb.append(there.isEmpty() ? " -" : " %.2f".formatted(max(there, p -> p.get("position", 1))));
                }
                ctx.log("%s lies %s high".formatted(kind, sb));
                ctx.check(kind + ": all there", stuff.size() == 16384, 16384, stuff.size());
                ctx.check(kind + ": it lies still", mean(stuff, VfxLiquidScenario::kinetic) < (kind.equals(LiquidBlock.JELLY) ? 0.05 : 0.002), "< 0.002", mean(stuff, VfxLiquidScenario::kinetic));
            }
        }
    }

    /** What was drawn out on its way down takes up as much room as ever once it lies. */
    private static void pours(TestContext ctx) {
        for (var kind : new String[]{LiquidBlock.SAND, LiquidBlock.SNOW}) for (float rate : new float[]{1200, 6000}) {
            try (var sim = VfxSim.keeping(graph -> {
                var system = tank(graph, 1, new Vector3f(-0.18f, 2.6f, -0.18f), new Vector3f(0.18f, 2.7f, 0.18f)).capacity(30_000).rate(rate)
                        .start(SetAttributeBlock.Velocity.class, new Vector3f(0, -2.5f, 0));
                VFXGraph.setOption(liquid(system), LiquidBlock.MATERIAL, kind);
            }).step(STEP)) {
                for (int i = 0; i < 4; i++) ctx.log("%s poured for %d s at %.0f: %s".formatted(kind, i + 1, rate, look(sim.run(1).particles())));
                var heap = sim.particles().stream().filter(p -> p.get("position", 1) < 0.35 && Math.hypot(p.get("position"), p.get("position", 2)) < 0.5).toList();
                var sb = new StringBuilder();
                for (double from = 0; from < 2; from += 0.125) {
                    double x = from;
                    // without the few that are still on their way
                    var column = sim.particles().stream().filter(p -> Math.abs(Math.abs(p.get("position")) - x - 0.0625) < 0.0625 && Math.abs(p.get("position", 2)) < 0.125 && VfxSim.length(p, "velocity") < 1).toList();
                    sb.append(column.isEmpty() ? " -" : " %.2f".formatted(max(column, p -> p.get("position", 1))));
                }
                ctx.log("%s poured at %.0f lies %s high".formatted(kind, rate, sb));
                // those at the surface have air on one side, and fresh snow is light
                double full = mean(heap, p -> p.get("density")), least = kind.equals(LiquidBlock.SAND) ? 0.65 : 0.5;
                ctx.check("%s: as full as it should be at %.0f".formatted(kind, rate), full > least && full < 1.15, least + "..1.15", full);
            }
        }
    }

    private static void repeats(TestContext ctx) {
        try (var sim = dam(8192).step(STEP)) {
            var first = sim.run(1).particles();
            sim.again();
            var second = sim.run(1).particles();
            var places = new HashMap<Integer, float[]>();
            for (var p : first) places.put((int) p.get("particleId"), p.values().get("position"));
            double most = 0;
            for (var p : second) {
                var before = places.get((int) p.get("particleId"));
                for (int i = 0; i < 3; i++) most = Math.max(most, Math.abs(p.get("position", i) - before[i]));
            }
            ctx.check("to the last bit", first.size() == 8192 && most == 0, 0, most);
        }
    }

    private static void falls(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> tank(graph, 1, new Vector3f(0, 2.5f, 0), new Vector3f(0, 2.5f, 0)).start(SetAttributeBlock.Velocity.class,
                new Vector3f(1, 0, 0))).step(STEP)) {
            sim.run(0.5);
            var drop = sim.particles().getFirst();
            // forces of a step count from the next one on
            near(ctx, "as far as anything falls", 2.5 - GRAVITY * 0.125, drop.get("position", 1), 0.13);
            near(ctx, "as fast", -GRAVITY * 0.5, drop.get("velocity", 1), 0.2);
            near(ctx, "and flies on", 1, drop.get("velocity", 0), 0.005);
            near(ctx, "it knows where it was", drop.get("position", 1) - drop.get("velocity", 1) * STEP, drop.get("previousPosition", 1), 0.006);
        }
    }

    private static void bursts(TestContext ctx) {
        var middle = new Vector3f(0, 1.5f, 0);
        for (int count : new int[]{1000, 50_000, 200_000}) {
            try (var sim = VfxSim.keeping(graph -> tank(graph, count, middle, middle)).step(STEP)) {
                sim.run(0.25);
                var early = sim.particles();
                ctx.log("%d in one place after 0.25 s: %s".formatted(count, look(early)));
                ctx.check("all finite", early.stream().allMatch(p -> Float.isFinite(p.get("position")) && Float.isFinite(p.get("velocity"))));
                sim.run(4);
                var late = sim.particles();
                ctx.log("later: " + look(late));
                ctx.check("all there", late.size() == count, count, late.size());
                ctx.check("they have calmed down", mean(late, VfxLiquidScenario::kinetic) < 0.3, "< 0.3", mean(late, VfxLiquidScenario::kinetic));
            }
        }
        // told nothing of where, they are a drop as large as so many need
        try (var sim = VfxSim.keeping(graph -> {
            var system = new VfxGraphs(graph).capacity(30_000).burst(30_000).start(SetAttributeBlock.Lifetime.class, 1000f);
            VFXGraph.setInput(system.each(LiquidBlock.class), LiquidBlock.BOX_CENTER, new Vector3f());
        }).step(STEP)) {
            var drop = sim.run(0.5).particles();
            ctx.log("a drop: " + look(drop));
            double ball = 6 / 48.0 * Math.cbrt(30_000 / 8.0 * 6 / Math.PI);
            // by how it is spread, or the few drops that fly off would count for all
            double at = mean(drop, p -> p.get("position")), wide = 2 * Math.sqrt(5 * mean(drop, p -> Math.pow(p.get("position") - at, 2)));
            ctx.log("%.3f wide, %.3f from end to end".formatted(wide, max(drop, p -> p.get("position")) - min(drop, p -> p.get("position"))));
            near(ctx, "about as large as it has to be", ball, wide, ball * 0.25);
            ctx.check("in peace", mean(drop, VfxLiquidScenario::kinetic) < 0.1, "< 0.1", mean(drop, VfxLiquidScenario::kinetic));
        }
    }

    private static void flows(TestContext ctx) {
        var far = new double[3];
        for (int i = 0; i < far.length; i++) {
            float viscosity = new float[]{0, 0.05f, 0.4f}[i];
            try (var sim = dam(16384, system -> VFXGraph.setInput(liquid(system), "viscosity", viscosity)).step(STEP)) {
                var honey = sim.run(0.7).particles();
                ctx.log("viscosity %.2f: %s".formatted(viscosity, look(honey)));
                far[i] = mean(honey, p -> p.get("position", 0));
            }
        }
        ctx.check("the thicker the slower", far[0] > far[1] + 0.01 && far[1] > far[2] + 0.1, "falling", Arrays.toString(far));
    }

    private static void places(TestContext ctx) {
        var pose = new Matrix4f().translate(3.3f, -2.2f, 5.1f).rotateY(0.7f);
        double[] expected = null;
        for (var at : new Vector3d[]{new Vector3d(), new Vector3d(100_000, 64, -200_000)}) for (var space : VFXSpace.values()) {
            try (var sim = dam(16384, system -> {
                system.space(space.id());
                VFXGraph.setOption(system.initialize.getBlocks().get(1), SetAttributeBlock.SPACE, VFXSpace.LOCAL.id());
            }).at(space == VFXSpace.LOCAL ? pose : new Matrix4f(), at).step(STEP)) {
                var water = sim.run(0.8).particles();
                ctx.log("%s at %.0f: %s".formatted(space, at.x, look(water)));
                var found = new double[]{mean(water, p -> p.get("position", 0)), mean(water, p -> p.get("position", 1)), mean(water, p -> p.get("position", 2))};
                ctx.check("all of it", water.size() == 16384, 16384, water.size());
                if (expected == null) expected = found;
                for (int i = 0; i < 3; i++) near(ctx, "the same there, " + "xyz".charAt(i), expected[i], found[i], 0.03);
            }
        }
        // three times as large, everything takes sqrt(3) as long
        try (var sim = dam(16384).at(new Matrix4f().scale(3), new Vector3d()).step(STEP)) {
            var water = sim.run(0.8 * Math.sqrt(3)).particles();
            near(ctx, "larger, x", expected[0], mean(water, p -> p.get("position", 0)), 0.08);
            near(ctx, "larger, y", expected[1], mean(water, p -> p.get("position", 1)), 0.05);
        }
    }

    private static void staysBehind(TestContext ctx) {
        try (var sim = VfxSim.keeping(graph -> {
            var system = tank(graph, 4096, new Vector3f(-0.5f, 1, -0.5f), new Vector3f(0.5f, 2, 0.5f)).space(VFXSpace.WORLD.id());
            system.update.getBlocks().getFirst();
            VFXGraph.setInput(system.update.getBlocks().getFirst(), "force", new Vector3f());
            VFXGraph.setOption(liquid(system), LiquidBlock.OUTSIDE, LiquidBlock.FLY);
        }).step(STEP)) {
            var before = sim.run(0.5).particles();
            var origin = new Vector3d();
            for (int i = 1; i <= 120; i++) {
                // from time to time it counts from somewhere else
                if (i % 40 == 0) origin.add(16, 0, 0);
                sim.at(new Matrix4f().translate((float) (i * 0.05 - origin.x), 0, 0), new Vector3d(origin)).run(STEP);
            }
            var after = sim.particles();
            near(ctx, "it stays where it is", mean(before, p -> p.get("position", 0)), mean(after, p -> p.get("position", 0)) + origin.x, 0.05);
            ctx.check("all of it", after.size() == 4096, 4096, after.size());
        }
    }

    private static NodeModel foam(VfxGraphs system) {
        var foam = system.each(LiquidFoamBlock.class);
        VFXGraph.setInput(foam, "patchSize", 0f);
        return foam;
    }

    private static void foams(TestContext ctx) {
        double expected = 0;
        for (double rate : new double[]{60, 20, 144}) {
            try (var sim = VfxSim.keeping(graph -> {
                var system = tank(graph, 16384, new Vector3f(-2, 0, -1), new Vector3f(-1, 2, 1));
                foam(system);
                system.store(foamOf(graph), "value", "customData0");
            }).step(1 / rate)) {
                double early = mean(sim.run(0.1).particles(), p -> p.get("foam"));
                double then = mean(sim.run(0.7).particles(), p -> p.get("foam"));
                double late = mean(sim.run(12).particles(), p -> p.get("foam"));
                ctx.log("foam at %.0f: %.4f, %.4f, %.4f".formatted(rate, early, then, late));
                ctx.check("none before it falls", early < 0.01, "< 0.01", early);
                ctx.check("some while it does", then > 0.05, "> 0.05", then);
                ctx.check("gone when it is still", late < 0.01, "< 0.01", late);
                if (expected == 0) expected = then;
                else near(ctx, "%.0f a second".formatted(rate), expected, then, 0.2 * expected);
            }
        }
        // without a liquid it goes by the speed alone
        try (var sim = VfxSim.keeping(graph -> {
            var system = new VfxGraphs(graph).capacity(1000).burst(1000).start(SetAttributeBlock.Lifetime.class, 1000f).start(SetAttributeBlock.Velocity.class, new Vector3f(5, 0, 0));
            var foam = foam(system);
            VFXGraph.setInput(foam, "amount", 0.1f);
            VFXGraph.setInput(foam, "foamLife", 1f);
            system.store(foamOf(graph), "value", "customData0");
        }).step(STEP)) {
            near(ctx, "as much as comes and goes", 0.4, mean(sim.run(8).particles(), p -> p.get("foam")), 0.02);
        }
    }

    private static NodeModel foamOf(VFXGraph graph) {
        var node = graph.addNode(GetAttributeNode.class, 0, 0);
        VFXGraph.setOption(node, AttributeOption.ATTRIBUTE, "foam");
        return node;
    }

    private static double spread(List<VfxSim.Particle> water, int component) {
        double middle = mean(water, p -> p.get("color", component));
        return Math.sqrt(mean(water, p -> Math.pow(p.get("color", component) - middle, 2)));
    }

    private static void mixes(TestContext ctx) {
        for (float mixing : new float[]{0, 4}) {
            for (double rate : new double[]{60, 20}) {
                try (var sim = VfxSim.keeping(graph -> {
                    var system = tank(graph, 16384, new Vector3f(-2, 0, -1), new Vector3f(2, 0.5f, 1))
                            .startBetween(SetAttributeBlock.Color.class, new HDRColor(0, 0, 0, 1, 1), new HDRColor(1, 0, 0.5f, 1, 1));
                    VFXGraph.setOption(liquid(system), LiquidBlock.MIXING, mixing);
                }).step(1 / rate)) {
                    var before = sim.run(0.05).particles();
                    var after = sim.run(1).particles();
                    ctx.log("mixing %.0f: red %.3f by %.3f, then %.3f by %.3f".formatted(mixing, mean(before, p -> p.get("color")), spread(before, 0),
                            mean(after, p -> p.get("color")), spread(after, 0)));
                    near(ctx, "no colour gets lost", mean(before, p -> p.get("color")), mean(after, p -> p.get("color")), 0.01);
                    if (mixing == 0) near(ctx, "each keeps its own", spread(before, 0), spread(after, 0), 1e-6);
                    else ctx.check("they have become alike", spread(after, 0) < 0.03, "< 0.03", spread(after, 0));
                }
            }
        }
    }

    /** Liquids need short steps, however few a second are asked for. */
    private static void slowSteps(TestContext ctx) {
        var middles = new ArrayList<Double>();
        for (double rate : new double[]{60, 8}) {
            try (var sim = dam(8192, system -> VFXGraph.setOption(liquid(system), LiquidBlock.MIXING, 4f))) {
                sim.instance.setStepRate(rate);
                var pose = new VFXPose(new Matrix4f(), new Vector3d());
                for (int i = 1; i <= 40; i++) {
                    sim.instance.advance(i / 40.0, pose, true);
                    VFXScheduler.flush();
                }
                middles.add(mean(sim.particles(), p -> p.get("position", 1)));
            }
        }
        ctx.log("with 60 steps a second at %.3f, with 8 at %.3f".formatted(middles.getFirst(), middles.getLast()));
        near(ctx, "as far", middles.getFirst(), middles.getLast(), 0.06);
    }

    private static void floats(TestContext ctx) {
        for (float buoyancy : new float[]{0, 30}) {
            try (var sim = VfxSim.keeping(graph -> {
                tank(graph, 16384, new Vector3f(-2, 0, -1), new Vector3f(2, 0.5f, 1));
                var corks = new VfxGraphs(graph).capacity(200).burst(200).start(SetAttributeBlock.Lifetime.class, 1000f)
                        .startBetween(SetAttributeBlock.Position.class, new Vector3f(-1.5f, 0.1f, -0.7f), new Vector3f(1.5f, 0.5f, 0.7f));
                VFXGraph.setInput(corks.each(GravityBlock.class), "force", new Vector3f(0, -GRAVITY, 0));
                VFXGraph.setInput(corks.each(CarriedByLiquidBlock.class), "buoyancy", buoyancy);
            }).step(STEP)) {
                var corks = sim.run(5).particles(1);
                ctx.log("buoyancy %.0f: %.3f .. %.3f high, mean %.3f".formatted(buoyancy, min(corks, p -> p.get("position", 1)), max(corks, p -> p.get("position", 1)),
                        mean(corks, p -> p.get("position", 1))));
                if (buoyancy == 0) ctx.check("they sink", max(corks, p -> p.get("position", 1)) < 0.1, "< 0.1", max(corks, p -> p.get("position", 1)));
                else {
                    // nothing holds them back at the sides
                    long afloat = corks.stream().filter(p -> p.get("position", 1) > 0.35 && p.get("position", 1) < 0.65).count();
                    ctx.check("they float", afloat >= 190, ">= 190", afloat);
                }
            }
        }
    }

    private static void knows(TestContext ctx) {
        float[] heights = {0.25f, 0.5f, 2f};
        for (var turn : new Matrix4f[]{new Matrix4f(), new Matrix4f().rotateZ((float) Math.PI / 2)}) {
            try (var sim = VfxSim.keeping(graph -> {
                var water = tank(graph, 16384, new Vector3f(-2, 0, -1), new Vector3f(2, 0.5f, 1));
                var drop = graph.addNode(LiquidDropNode.class, 0, 0);
                water.store(drop, "surface", "mass");
                water.store(drop, "spray", "texIndex");
                water.store(drop, "stirring", "travelled");
                for (float height : heights) {
                    var probe = new VfxGraphs(graph).capacity(1).burst(1).start(SetAttributeBlock.Lifetime.class, 1000f)
                            .start(SetAttributeBlock.Position.class, new Vector3f(0, height, 0));
                    var at = graph.addNode(LiquidAtNode.class, 0, 0);
                    probe.store(at, "density", "size");
                    probe.store(at, "outwards", "direction");
                    probe.store(at, "inside", "collided");
                }
            }).at(turn, new Vector3d(1000.25, 60, -3000.5)).step(STEP)) {
                sim.run(turn.m00() > 0.5f ? 6 : 0.05);
                var probes = new ArrayList<VfxSim.Particle>();
                for (int i = 1; i <= heights.length; i++) probes.add(sim.particles(i).getFirst());
                ctx.log("density %.3f, %.3f, %.3f; outwards at the top %.2f %.2f %.2f".formatted(probes.get(0).get("size"), probes.get(1).get("size"), probes.get(2).get("size"),
                        probes.get(1).get("direction", 0), probes.get(1).get("direction", 1), probes.get(1).get("direction", 2)));
                near(ctx, "full inside", 1, probes.get(0).get("size"), 0.15);
                ctx.check("it is told so", probes.get(0).get("collided") > 0 && probes.get(2).get("collided") == 0);
                ctx.check("less so at the top", probes.get(1).get("size") > 0.1 && probes.get(1).get("size") < 0.9, "0.1 .. 0.9", probes.get(1).get("size"));
                ctx.check("nothing above", probes.get(2).get("size") == 0, 0, probes.get(2).get("size"));
                near(ctx, "out is up", 1, probes.get(1).get("direction", 1), 0.12);
                var water = sim.particles();
                ctx.check("the lowest are not at the surface", mean(water.stream().filter(p -> p.get("position", 1) < 0.2).toList(), p -> p.get("mass")) < 0.2);
                double top = max(water, p -> p.get("position", 1)) - 0.05;
                double there = mean(water.stream().filter(p -> p.get("position", 1) > top).toList(), p -> p.get("mass"));
                ctx.check("the highest are", there > 0.3, "> 0.3", there);
                if (turn.m00() > 0.5f) ctx.check("nothing stirs in it", mean(water, p -> p.get("travelled")) < 1, "< 1", mean(water, p -> p.get("travelled")));
                ctx.check("no spray of still water", mean(water, p -> p.get("texIndex")) < 0.001, "< 0.001", mean(water, p -> p.get("texIndex")));
            }
        }
    }

    private static void leaves(TestContext ctx) {
        for (var outside : new String[]{LiquidBlock.END, LiquidBlock.FLY}) {
            try (var sim = dam(8192, system -> VFXGraph.setOption(liquid(system), LiquidBlock.OUTSIDE, outside)).step(STEP)) {
                var water = sim.run(1.5).particles();
                ctx.log(outside + ": " + water.size() + (water.isEmpty() ? "" : ", " + look(water)));
                if (outside.equals(LiquidBlock.END)) {
                    ctx.check("it is gone", water.isEmpty(), 0, water.size());
                } else {
                    ctx.check("it is all there", water.size() == 8192, 8192, water.size());
                    ctx.check("it falls on and on", max(water, p -> p.get("position", 1)) < -5, "< -5", max(water, p -> p.get("position", 1)));
                }
            }
        }
    }

    private static void bodies(TestContext ctx) {
        var ball = new ColliderObject();
        ball.config.setShape(ColliderConfig.Shape.Sphere);
        ball.config.setRadius(0.4f);
        ball.transform().position(new Vector3f(-1.2f, 0.4f, 0));
        var rig = new CollisionFeaturesScenario.Rig(ctx.level(), new Vector3f(0, 100, 0), ball, new ParticleEmitter());
        rig.tick(1);
        var moving = rig.runtime.objects.values().stream().filter(ColliderObject.class::isInstance).findFirst().orElseThrow();
        var host = new VFXHost() {
            @Override
            public Level level() {
                return ctx.level();
            }

            @Override
            public Iterable<? extends IFXObject> objects() {
                return rig.runtime.reachableObjects();
            }
        };
        try (var sim = VfxSim.keeping(graph -> {
            var system = tank(graph, 32768, new Vector3f(-2, 0, -1), new Vector3f(2, 1, 1));
            VFXGraph.setOption(liquid(system), LiquidBlock.BLOCKS, false);
        }).in(host, new Vector3d(0, 100, 0)).step(STEP)) {
            sim.run(2);
            var still = sim.particles();
            ctx.log("around a ball: " + look(still));
            ctx.check("none inside", still.stream().allMatch(p -> fromBall(p, -1.2) > 0.4 - 0.1), "> 0.3", min(still, p -> fromBall(p, -1.2)));
            for (int i = 1; i <= 20; i++) {
                moving.transform().localPosition(new Vector3f(-1.2f + i * 0.12f, 0.4f, 0));
                rig.tick(1);
                for (int n = 0; n < 3; n++) sim.run(STEP);
            }
            var stirred = sim.particles();
            double middle = -1.2 + 20 * 0.12;
            ctx.log("it went through: " + look(stirred));
            ctx.check("none inside", min(stirred, p -> fromBall(p, middle)) > 0.25, "> 0.25", min(stirred, p -> fromBall(p, middle)));
            ctx.check("all there", stirred.size() == 32768, 32768, stirred.size());
            for (double r = 0.25; r < 0.8; r += 0.05) {
                double from = r;
                var there = stirred.stream().filter(p -> fromBall(p, middle) > from && fromBall(p, middle) < from + 0.05 && (p.get("position", 0) - middle) / fromBall(p, middle) > 0.9).toList();
                ctx.log("ahead of the ball %.2f: %d, %.3f, %.3f".formatted(r, there.size(), mean(there, p -> p.get("velocity", 0)), mean(there, p -> 2.4 * Math.pow(0.4 / fromBall(p, middle), 3) * (1.5 * Math.pow((p.get("position", 0) - middle) / fromBall(p, middle), 2) - 0.5))));
            }
            var target = ((ColliderObject) moving).target();
            ctx.log("ahead of the ball, which is at %.3f and goes %.3f".formatted(target.cx, target.mx * 20));
            double ahead = mean(stirred.stream().filter(p -> fromBall(p, middle) < 0.5 && (p.get("position", 0) - middle) / fromBall(p, middle) > 0.9).toList(), p -> p.get("velocity", 0));
            ctx.check("pushed on", ahead > 0.6, "> 0.6", ahead);
        }
        rig.remove();
    }

    private static double fromBall(VfxSim.Particle p, double x) {
        return Math.sqrt(Math.pow(p.get("position", 0) - x, 2) + Math.pow(p.get("position", 1) - 0.4, 2) + Math.pow(p.get("position", 2), 2));
    }

    private static void blocks(TestContext ctx) {
        // the floor of the basin is at y = 1 of it, and the effect half a block above
        var origin = new Vector3d(ORIGIN.get().getX() + 0.5, ORIGIN.get().getY() + 1.5, ORIGIN.get().getZ() + 0.5);
        for (double step : new double[]{STEP, VfxSim.STEP}) {
            try (var sim = VfxSim.keeping(graph -> {
                var system = tank(graph, 16384, new Vector3f(-1.5f, 0.55f, -1.5f), new Vector3f(0, 1.65f, 1)).space(VFXSpace.WORLD.id());
                VFXGraph.setInput(liquid(system), LiquidBlock.BOX_SIZE, new Vector3f(6, 8, 6));
                VFXGraph.setInput(liquid(system), LiquidBlock.BOX_CENTER, new Vector3f(0, 3, 0));
                VFXGraph.setOption(liquid(system), LiquidBlock.RESOLUTION, 64);
                VFXGraph.setOption(liquid(system), LiquidBlock.OUTSIDE, LiquidBlock.END);
            }).in(ctx.level(), origin).step(step)) {
                for (int i = 0; i < 4; i++) {
                    var water = sim.run(1).particles();
                    ctx.log("in the basin after %d s: %d, %s".formatted(i + 1, water.size(), look(water)));
                    int within = 0, out = 0;
                    for (var p : water) {
                        double x = p.get("position", 0) + origin.x, y = p.get("position", 1) + origin.y, z = p.get("position", 2) + origin.z;
                        var pos = BlockPos.containing(x, y, z);
                        var shape = ctx.level().getBlockState(pos).getCollisionShape(ctx.level(), pos);
                        if (shape.toAabbs().stream().anyMatch(box -> box.deflate(0.07).contains(x - pos.getX(), y - pos.getY(), z - pos.getZ()))) within++;
                        if (Math.abs(p.get("position", 0)) > 1.51 || Math.abs(p.get("position", 2)) > 1.51 || p.get("position", 1) < -0.51) out++;
                    }
                    ctx.check("all of it is there", water.size() == 16384, 16384, water.size());
                    ctx.check("none in the blocks", within == 0 && out == 0, 0, within + " in, " + out + " out");
                }
            }
        }
    }

    private static void rates(TestContext ctx) {
        double[] expected = null;
        for (double rate : new double[]{60, 20, 30, 144, 260}) {
            try (var sim = dam(16384).step(1 / rate)) {
                var found = new double[6];
                for (int i = 0; i < 3; i++) {
                    sim.run(0.5);
                    var water = sim.particles();
                    ctx.log("rate %.0f at %.1f: %s".formatted(rate, 0.5 * (i + 1), look(water)));
                    found[i * 2] = mean(water, p -> p.get("position", 0));
                    found[i * 2 + 1] = mean(water, p -> p.get("position", 1));
                }
                if (expected == null) {
                    expected = found;
                    continue;
                }
                for (int i = 0; i < found.length; i++) {
                    near(ctx, "%.0f a second, %.1f s, %s".formatted(rate, 0.5 * (i / 2 + 1), i % 2 == 0 ? "as far" : "as high"), expected[i], found[i], rate < 30 ? 0.08 : 0.05);
                }
            }
        }
    }

    /** Every other step takes far longer than the one before. */
    private static void jumps(TestContext ctx) {
        for (double rate : new double[]{60, 23}) {
            try (var even = dam(16384).step(STEP); var uneven = dam(16384)) {
                even.run(1.5);
                double left = 1.5;
                for (int i = 0; left > 1e-6; i++) {
                    double step = Math.min(left, i % 2 == 0 ? 1 / rate : 1 / (6 * rate));
                    uneven.step(step).run(step);
                    left -= step;
                }
                List<VfxSim.Particle> expected = even.particles(), found = uneven.particles();
                ctx.log("jumping from %.0f a second: %s".formatted(rate, look(found)));
                near(ctx, "as far at %.0f".formatted(rate), mean(expected, p -> p.get("position", 0)), mean(found, p -> p.get("position", 0)), 0.08);
                near(ctx, "as high at %.0f".formatted(rate), mean(expected, p -> p.get("position", 1)), mean(found, p -> p.get("position", 1)), 0.05);
                near(ctx, "and as calm at %.0f".formatted(rate), energy(expected), energy(found), 0.4);
            }
        }
    }

    private static void dam(TestContext ctx) {
        int count = 16384;
        try (var sim = dam(count).step(STEP)) {
            double before = Double.NaN;
            for (int i = 0; i < 40; i++) {
                sim.run(i == 0 ? STEP : 0.25);
                var water = sim.particles();
                if (i < 12 || i % 4 == 3) ctx.log("%.2f s, %d: %s".formatted(i * 0.25, water.size(), look(water)));
                if (i == 0) before = energy(water);
                double now = energy(water);
                ctx.check("no energy out of nothing at %.2f s".formatted(i * 0.25), now <= before + 0.08, "<= " + before, now);
                before = now;
                if (water.size() != count) break;
            }
            var water = sim.particles();
            ctx.check("all of it is still there", water.size() == count, count, water.size());
        }
    }
}
