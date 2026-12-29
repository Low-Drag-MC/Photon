package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.collider.ColliderConfig;
import com.lowdragmc.photon.client.gameobject.collider.ColliderObject;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuVolume;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CarriedBySmokeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.context.FeedSmokeContext;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.SmokeAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.VFXOperator;
import com.lowdragmc.photon.client.vfx.runtime.VFXHost;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.client.vfx.smoke.SmokeGrid;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxSim.max;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;
import static org.lwjgl.opengl.GL30C.*;

/** The gas of a smoke output, in numbers. */
@LDLRegisterClient(name = "vfx_smoke", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxSmokeScenario implements UIScenario {
    private static final float STEP = 0.025f;
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();

    @Override
    public void define(ScenarioBuilder s) {
        s.step("nothing is lost in a closed box", VfxSmokeScenario::conserves)
                .step("one smaller than a cell", VfxSmokeScenario::tiny)
                .step("very many in one place", VfxSmokeScenario::crowds)
                .step("hot gas rises", VfxSmokeScenario::rises)
                .step("as much comes in as goes out", VfxSmokeScenario::isFreeOfDivergence)
                .step("it stays where it is in the world", VfxSmokeScenario::staysBehind)
                .step("it comes to an end", VfxSmokeScenario::ends)
                .step("nothing goes on without any", VfxSmokeScenario::rests)
                .step("skipping ahead", VfxSmokeScenario::catchesUp)
                .step("at any frame rate", VfxSmokeScenario::steps)
                .step("all ways to feed it", VfxSmokeScenario::feeds)
                .step("others feed it, too", VfxSmokeScenario::fedByOthers)
                .step("fire lights the smoke around it", VfxSmokeScenario::lights)
                .step("bodies push it about", VfxSmokeScenario::bodies)
                .step("other particles know it", VfxSmokeScenario::known)
                .step("and go along", VfxSmokeScenario::carries)
                .server("a plate of stone", sc -> {
                    var origin = LightSite.claim(sc.player()).above(40);
                    ORIGIN.set(origin);
                    plate(sc.level(), Blocks.STONE.defaultBlockState());
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    sc.player().teleportTo(sc.level(), origin.getX(), origin.getY() + 3, origin.getZ() - 8.5, 0, 25);
                })
                .timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null && ctx.level().getBlockState(ORIGIN.get().offset(4, 0, 4)).is(Blocks.STONE))
                .step("blocks are in the way", VfxSmokeScenario::blocks)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .server("put the player back", sc -> {
                    plate(sc.level(), Blocks.AIR.defaultBlockState());
                    LightSite.release(sc.player());
                });
    }

    /** One particle that stays where it is born and feeds a calm gas that keeps all it gets. */
    static VfxGraphs calm(VFXGraph graph) {
        var system = new VfxGraphs(graph, SmokeOutputContext.class).capacity(64).burst(1).start(SetAttributeBlock.Lifetime.class, 1000f);
        set(system, SmokeOutputContext.BOX_SIZE, new Vector3f(4));
        set(system, SmokeOutputContext.BOX_CENTER, new Vector3f());
        set(system, SmokeOutputContext.RESOLUTION, 48);
        for (var id : new String[]{SmokeOutputContext.DISSIPATION, SmokeOutputContext.COOLING, SmokeOutputContext.BUOYANCY, SmokeOutputContext.WEIGHT,
                SmokeOutputContext.DRAG, SmokeOutputContext.VORTICITY, SmokeOutputContext.TURBULENCE}) set(system, id, 0f);
        VFXGraph.setInput(system.output, "radius", 0.6f);
        return system;
    }

    static void set(VfxGraphs system, String setting, Object value) {
        if (system.output.getInputsById().containsKey(setting)) VFXGraph.setInput(system.output, setting, value);
        else VFXGraph.setOption(system.output, setting, value);
    }

    private static VfxSim sim(Consumer<VfxGraphs> with) {
        return new VfxSim(graph -> with.accept(calm(graph))).step(STEP);
    }

    static SmokeGrid grid(VfxSim sim) {
        return grid(sim, 0);
    }

    static SmokeGrid grid(VfxSim sim, int system) {
        var state = sim.instance.systems().get(system);
        var grid = state.smoke(state.program().system().outputs().getFirst());
        if (grid == null) throw new IllegalStateException("No smoke: " + sim.program.problems());
        return grid;
    }

    /** What a volume holds, by cell and channel. */
    static final class Cells {
        final int width, height, depth, channels;
        private final float[] values;

        Cells(GpuVolume volume) {
            width = volume.width();
            height = volume.height();
            depth = volume.depth();
            channels = switch (volume.format()) {
                case R8, R16F, R32F -> 1;
                case RG16F -> 2;
                case RGBA16F -> 4;
            };
            var data = ByteBuffer.allocateDirect(width * height * depth * channels * 4).order(ByteOrder.nativeOrder());
            glBindTexture(GL_TEXTURE_3D, volume.sampled(false, false).id());
            glGetTexImage(GL_TEXTURE_3D, 0, channels == 1 ? GL_RED : channels == 2 ? GL_RG : GL_RGBA, GL_FLOAT, data);
            glBindTexture(GL_TEXTURE_3D, 0);
            values = new float[data.capacity() / 4];
            data.asFloatBuffer().get(values);
        }

        float get(int x, int y, int z, int channel) {
            return values[((z * height + y) * width + x) * channels + channel];
        }

        /** In between, as the GPU mixes them. */
        double at(double x, double y, double z, int channel) {
            int x0 = (int) Math.floor(x - 0.5), y0 = (int) Math.floor(y - 0.5), z0 = (int) Math.floor(z - 0.5);
            double fx = x - 0.5 - x0, fy = y - 0.5 - y0, fz = z - 0.5 - z0, sum = 0;
            for (int n = 0; n < 8; n++) {
                int dx = n & 1, dy = n >> 1 & 1, dz = n >> 2;
                sum += (dx == 0 ? 1 - fx : fx) * (dy == 0 ? 1 - fy : fy) * (dz == 0 ? 1 - fz : fz)
                        * get(Math.clamp(x0 + dx, 0, width - 1), Math.clamp(y0 + dy, 0, height - 1), Math.clamp(z0 + dz, 0, depth - 1), channel);
            }
            return sum;
        }

        double sum(int channel) {
            double sum = 0;
            for (int i = channel; i < values.length; i += channels) sum += values[i];
            return sum;
        }

        double max(int channel) {
            double max = Double.NEGATIVE_INFINITY;
            for (int i = channel; i < values.length; i += channels) max = Math.max(max, values[i]);
            return max;
        }

        boolean allFinite() {
            for (float value : values) if (!Float.isFinite(value)) return false;
            return true;
        }

        /** Where the middle of what a channel holds is, in cells from the first corner. */
        Vector3d center(int channel) {
            double sum = 0;
            var center = new Vector3d();
            for (int z = 0; z < depth; z++) for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                double value = Math.abs(get(x, y, z, channel));
                sum += value;
                center.add(value * (x + 0.5), value * (y + 0.5), value * (z + 0.5));
            }
            return center.div(sum);
        }
    }

    private static double volume(SmokeGrid grid) {
        return Math.pow(grid.place().cell, 3);
    }

    private static void conserves(TestContext ctx) {
        try (var sim = sim(system -> {
            set(system, SmokeOutputContext.WALLS, true);
            VFXGraph.setInput(system.output, "smokeRate", 2f);
            VFXGraph.setInput(system.output, "heatRate", 0f);
        })) {
            sim.run(1);
            var grid = grid(sim);
            ctx.log("%d x %d x %d cells of %.3f".formatted(grid.width, grid.height, grid.depth, grid.place().cell));
            ctx.check("cells along the longest edge", grid.width == 48, 48, grid.width);
            var smoke = new Cells(grid.smoke());
            ctx.check("numbers all over", smoke.allFinite() && new Cells(grid.flow()).allFinite());
            // (1 - r^2)^2 over a ball
            double expected = 2 * Math.pow(0.6, 3) * 32 * Math.PI / 105;
            near(ctx, "as much as it was given", expected, smoke.sum(3) * volume(grid), expected * 0.03);
            near(ctx, "white", smoke.sum(3), smoke.sum(0), smoke.sum(3) * 1e-3);
            near(ctx, "around the particle", 0, smoke.center(3).sub(24, 24, 24).length(), 0.02);
        }
        try (var sim = sim(system -> {
            system.start(SetAttributeBlock.Velocity.class, new Vector3f(1, 0, 0));
            set(system, SmokeOutputContext.WALLS, true);
            VFXGraph.setInput(system.output, "heatRate", 0f);
            VFXGraph.setInput(system.output, "smokeRate", 2f);
            VFXGraph.setInput(system.output, "carry", 10f);
        })) {
            var grid = grid(sim.run(1));
            double before = new Cells(grid.smoke()).sum(3);
            ctx.log("fastest " + new Cells(grid.flow()).max(0));
            double expected = 2 * Math.pow(0.6, 3) * 32 * Math.PI / 105 / volume(grid);
            ctx.check("about as much while it is pulled along", Math.abs(before / expected - 1) < 0.1, expected, before);
            ctx.check("it goes with the particle", new Cells(grid.smoke()).center(3).x > 27, "> 27", new Cells(grid.smoke()).center(3).x);
        }
    }

    private static void tiny(TestContext ctx) {
        for (float at : new float[]{0, 0.25f, 0.5f}) {
            float radius = 0.05f;
            // the box is around the middle of the effect, and so is a corner of the cells that take it in, of twice the size
            try (var sim = sim(system -> {
                set(system, SmokeOutputContext.WALLS, true);
                VFXGraph.setInput(system.output, "smokeRate", 200f);
                VFXGraph.setInput(system.output, "heatRate", 0f);
                VFXGraph.setInput(system.output, "radius", radius);
                system.start(SetAttributeBlock.Position.class, new Vector3f(at * 2 * 4 / 48f));
            })) {
                var grid = grid(sim.run(1));
                double expected = 200 * Math.pow(radius, 3) * 32 * Math.PI / 105, given = new Cells(grid.smoke()).sum(3) * volume(grid);
                ctx.log("cells of %.4f, %.2f of one from a corner: %.4f of %.4f".formatted(grid.place().cell, at, given, expected));
                ctx.check("as much wherever it is", given > expected * 0.75 && given < expected * 1.25, expected, given);
            }
        }
    }

    private static void crowds(TestContext ctx) {
        try (var sim = sim(system -> {
            VFXGraph.setInput(system.capacity(100_000).burst(99_999).output, "smokeRate", 200f);
            VFXGraph.setInput(system.output, "heatRate", 0f);
        })) {
            var smoke = new Cells(grid(sim.run(0.1)).smoke());
            ctx.check("far too much of it is still a lot", smoke.allFinite() && smoke.max(3) > 100, "> 100", smoke.max(3));
        }
    }

    private static void rises(TestContext ctx) {
        try (var sim = sim(system -> {
            set(system, SmokeOutputContext.BUOYANCY, 5f);
            VFXGraph.setInput(system.output, "heatRate", 4f);
        })) {
            sim.run(0.8);
            var grid = grid(sim);
            var smoke = new Cells(grid.smoke());
            var center = smoke.center(3).sub(24, 24, 24);
            ctx.log("its middle after 0.8 s: " + center + ", fastest " + new Cells(grid.flow()).max(1));
            ctx.check("numbers all over", smoke.allFinite() && new Cells(grid.flow()).allFinite());
            ctx.check("up", center.y > 2, "> 2", center.y);
            near(ctx, "straight, x", 0, center.x, 0.05);
            near(ctx, "straight, z", 0, center.z, 0.05);
        }
        try (var sim = sim(system -> {
            set(system, SmokeOutputContext.BUOYANCY, 5f);
            VFXGraph.setInput(system.output, "heatRate", 4f);
        })) {
            sim.at(new Matrix4f().rotateZ((float) Math.PI / 2), new Vector3d()).run(0.8);
            var center = new Cells(grid(sim).smoke()).center(3).sub(24, 24, 24);
            ctx.log("on its side: " + center);
            ctx.check("up is up in the world for one that lies on its side", center.x > 2 && Math.abs(center.y) < 0.05, "x > 2", center);
        }
    }

    /** How much more goes out of each cell than comes in, as speeds, at most and on average. */
    static double[] divergence(Cells flow) {
        double most = 0, sum = 0;
        int count = 0;
        for (int z = 1; z < flow.depth - 1; z++) for (int y = 1; y < flow.height - 1; y++) for (int x = 1; x < flow.width - 1; x++) {
            double out = flow.get(x + 1, y, z, 0) - flow.get(x, y, z, 0) + flow.get(x, y + 1, z, 1) - flow.get(x, y, z, 1)
                    + flow.get(x, y, z + 1, 2) - flow.get(x, y, z, 2);
            most = Math.max(most, Math.abs(out));
            sum += Math.abs(out);
            count++;
        }
        return new double[]{most, sum / count};
    }

    private static void isFreeOfDivergence(TestContext ctx) {
        for (int rounds : new int[]{10, 20, 60}) {
            try (var sim = sim(system -> {
                set(system, SmokeOutputContext.BUOYANCY, 5f);
                set(system, SmokeOutputContext.VORTICITY, 3f);
                set(system, SmokeOutputContext.TURBULENCE, 2f);
                set(system, SmokeOutputContext.ROUNDS, rounds);
                VFXGraph.setInput(system.output, "heatRate", 4f);
            })) {
                var flow = new Cells(grid(sim.run(0.8)).flow());
                var divergence = divergence(flow);
                ctx.log("%d rounds: at most %.4f, on average %.5f, fastest %.2f".formatted(rounds, divergence[0], divergence[1], flow.max(1)));
                ctx.check(rounds + " rounds", divergence[1] < 0.01 * flow.max(1), "< 1 % of the speed", divergence[1]);
            }
        }
    }

    private static void staysBehind(TestContext ctx) {
        for (var space : new VFXSpace[]{VFXSpace.WORLD, VFXSpace.LOCAL}) {
            try (var sim = sim(system -> {
                system.space(space.id());
                VFXGraph.setInput(system.output, "heatRate", 0f);
            })) {
                var origin = new Vector3d(100000, 64, -200000);
                sim.at(new Matrix4f().translate(0.3f, 0, 0), origin).run(0.5);
                var before = middle(sim);
                double amount = new Cells(grid(sim).smoke()).sum(3);
                sim.at(new Matrix4f().translate(1.1f, 0.4f, 0), new Vector3d(origin).add(16, 0, 0)).run(STEP);
                sim.at(new Matrix4f().translate(1.1f, 0.4f, 0), origin).run(STEP);
                var after = middle(sim);
                ctx.log(space + ": from " + before + " to " + after);
                double moved = new Vector3d(after).sub(before).length();
                if (space == VFXSpace.WORLD) {
                    // it did leave the box and come back, which empties it
                    ctx.check("one that jumps far away starts anew", new Cells(grid(sim).smoke()).sum(3) < amount * 0.3);
                } else {
                    near(ctx, "in its own space it comes along", Math.hypot(0.8, 0.4), moved, 0.02);
                }
            }
        }
        try (var sim = sim(system -> {
            system.space(VFXSpace.WORLD.id());
            VFXGraph.setInput(system.output, "heatRate", 0f);
        })) {
            var origin = new Vector3d(100000, 64, -200000);
            sim.at(new Matrix4f().translate(0.3f, 0, 0), origin).run(0.5);
            var before = middle(sim);
            double amount = new Cells(grid(sim).smoke()).sum(3);
            for (int i = 1; i <= 8; i++) sim.at(new Matrix4f().translate(0.3f + i * 0.1f, i * 0.05f, 0), origin).run(STEP);
            var after = middle(sim);
            ctx.log("world, slowly: from " + before + " to " + after);
            near(ctx, "in the world it stays", 0, new Vector3d(after).sub(before).length(), 0.03);
            double now = new Cells(grid(sim).smoke()).sum(3);
            ctx.check("all of it", now > amount * 1.3 && now < amount * 1.5, amount * 1.4, now);
        }
    }

    private static Vector3d middle(VfxSim sim) {
        var grid = grid(sim);
        var center = new Cells(grid.smoke()).center(3);
        var box = grid.place().whole(sim.instance.latestPose());
        return new Vector3d(box.minX + center.x * grid.place().cell, box.minY + center.y * grid.place().cell, box.minZ + center.z * grid.place().cell);
    }

    private static void ends(TestContext ctx) {
        var device = java.util.Objects.requireNonNull(GpuDevice.get());
        try (var sim = new VfxSim(graph -> {
            var system = calm(graph).start(SetAttributeBlock.Lifetime.class, 0.3f);
            set(system, SmokeOutputContext.DISSIPATION, 6f);
            set(system, SmokeOutputContext.COOLING, 6f);
        }).step(STEP)) {
            sim.run(0.25);
            device.finishReadbacks();
            ctx.check("there is something to see", grid(sim).isVisible());
            ctx.check("and it is not over", !sim.instance.isOver());
            sim.run(0.2, false);
            device.finishReadbacks();
            ctx.check("the particle is gone", sim.instance.alive() == 0, 0, sim.instance.alive());
            ctx.check("the smoke is not", grid(sim).isVisible() && !sim.instance.isOver());
            sim.run(1.6, false);
            device.finishReadbacks();
            ctx.check("then it is", !grid(sim).isVisible());
            ctx.check("and all is over", sim.instance.isOver());
            sim.instance.reset(1);
            VFXScheduler.flush();
            ctx.check("one that starts over is not over", !sim.instance.isOver());
        }
    }

    private static void plate(ServerLevel level, BlockState state) {
        for (var pos : BlockPos.betweenClosed(ORIGIN.get().offset(-4, 0, -4), ORIGIN.get().offset(4, 0, 4))) level.setBlock(pos, state, Block.UPDATE_CLIENTS);
    }

    private static boolean same(Cells a, Cells b) {
        return Arrays.equals(a.values, b.values);
    }

    private static void rests(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = calm(graph).start(SetAttributeBlock.Lifetime.class, 0.2f).start(SetAttributeBlock.Velocity.class, new Vector3f(2, 0, 0));
            VFXGraph.setInput(system.spawn.getBlocks().getFirst(), "count", 0f);
            var again = graph.addBlock(system.spawn, SpawnPeriodicBlock.class);
            VFXGraph.setInput(again, "count", 1f);
            VFXGraph.setInput(again, "period", 2f);
            set(system, SmokeOutputContext.DISSIPATION, 9f);
            set(system, SmokeOutputContext.COOLING, 9f);
            VFXGraph.setInput(system.output, "carry", 20f);
        }).step(STEP)) {
            var first = new Cells(grid(sim.run(0.2)).flow());
            var quiet = new Cells(grid(sim.run(1.6)).flow());
            ctx.check("the air still moved when it stopped", quiet.max(0) > 0.1, "> 0.1", quiet.max(0));
            ctx.check("and has not since", same(quiet, new Cells(grid(sim.run(2 * STEP)).flow())));
            var second = new Cells(grid(sim.run(0.35)).flow());
            ctx.log("fastest at first %.3f, then %.3f".formatted(first.max(0), second.max(0)));
            near(ctx, "the next one begins in still air", first.max(0), second.max(0), first.max(0) * 0.05);
        }
    }

    /** As for a prewarm, or for a playhead that is dragged. */
    private static void catchesUp(TestContext ctx) {
        try (var slowly = new VfxSim(VfxSmokeScenario::hot).step(0.05); var atOnce = new VfxSim(VfxSmokeScenario::hot).step(1)) {
            var expected = new Cells(grid(slowly.run(1)).smoke());
            var found = new Cells(grid(atOnce.run(1)).smoke());
            double most = 0;
            for (int i = 0; i < expected.values.length; i++) most = Math.max(most, Math.abs(expected.values[i] - found.values[i]));
            near(ctx, "the same as step by step, of " + expected.max(3), 0, most, expected.max(3) * 0.01);
            atOnce.instance.reset(1);
            atOnce.instance.advance(1, new VFXPose(new Matrix4f(), new Vector3d()), true);
            VFXScheduler.flush();
            near(ctx, "as much after starting over", found.sum(3), new Cells(grid(atOnce).smoke()).sum(3), found.sum(3) * 1e-3);
        }
    }

    private static void feeds(TestContext ctx) {
        try (var sim = sim(system -> {
            system.start(SetAttributeBlock.Color.class, new HDRColor(1, 0.5f, 0, 1, 1));
            VFXGraph.setInput(system.output, "smokeRate", 2f);
            VFXGraph.setInput(system.output, "heatRate", 0.5f);
        })) {
            var smoke = new Cells(grid(sim.run(0.5)).smoke());
            near(ctx, "green", smoke.sum(3) / 2, smoke.sum(1), smoke.sum(3) * 2e-3);
            near(ctx, "blue", 0, smoke.sum(2), 1e-3);
            near(ctx, "heat", smoke.sum(3) / 4, new Cells(grid(sim).flow()).sum(3), smoke.sum(3) * 5e-3);
        }
        for (var bad : new float[]{Float.NaN, Float.POSITIVE_INFINITY, 1e30f, -5}) {
            for (var port : new String[]{"radius", "smokeRate", "heatRate", "carry"}) {
                try (var sim = sim(system -> VFXGraph.setInput(system.output, port, bad))) {
                    sim.run(0.3);
                    ctx.check(port + " of " + bad + " leaves numbers", new Cells(grid(sim).smoke()).allFinite() && new Cells(grid(sim).flow()).allFinite());
                }
            }
        }
        // more than can reach far
        try (var sim = sim(system -> {
            system.capacity(20000).burst(20000).startBetween(SetAttributeBlock.Position.class, new Vector3f(-3), new Vector3f(3));
            VFXGraph.setInput(system.output, "smokeRate", 0.1f);
        })) {
            var smoke = new Cells(grid(sim.run(0.2)).smoke());
            ctx.check("20000 of them", smoke.allFinite() && smoke.max(3) > 0.1, "> 0.1", smoke.max(3));
        }
        // large ones, some of them more than there is room for in the list of those
        try (var sim = sim(system -> {
            system.capacity(200).burst(199);
            VFXGraph.setInput(system.output, "radius", 1.5f);
            VFXGraph.setInput(system.output, "smokeRate", 0.02f);
            VFXGraph.setInput(system.output, "heatRate", 0f);
        })) {
            var grid = grid(sim.run(0.5));
            double expected = 200 * 0.02 * 0.5 * Math.pow(1.5, 3) * 32 * Math.PI / 105;
            near(ctx, "200 large ones", expected, new Cells(grid.smoke()).sum(3) * volume(grid), expected * 0.04);
        }
        for (var size : new Vector3f[]{new Vector3f(0.001f, 8, 0.001f), new Vector3f(500), new Vector3f(3, 1, 9)}) {
            try (var sim = sim(system -> {
                set(system, SmokeOutputContext.BOX_SIZE, size);
                set(system, SmokeOutputContext.RESOLUTION, SmokeOutputContext.MOST_CELLS);
            })) {
                var grid = grid(sim.run(2 * STEP));
                ctx.log("%s: %d x %d x %d cells of %.3f".formatted(size, grid.width, grid.height, grid.depth, grid.place().cell));
                ctx.check("not more cells than there may be", grid.place().cellCount() <= 2_300_000, 2_300_000, grid.place().cellCount());
                ctx.check("numbers", new Cells(grid.smoke()).allFinite());
            }
        }
    }

    private static VfxGraphs feeder(VFXGraph graph, String name, VFXSpace space) {
        var system = new VfxGraphs(graph, FeedSmokeContext.class).capacity(8).space(space.id()).burst(1).start(SetAttributeBlock.Lifetime.class, 1000f)
                .start(SetAttributeBlock.Position.class, new Vector3f(0.5f, 0.25f, 0));
        VFXGraph.setOption(system.output, SystemReference.SYSTEM, name);
        VFXGraph.setInput(system.output, "radius", 0.6f);
        VFXGraph.setInput(system.output, "smokeRate", 2f);
        VFXGraph.setInput(system.output, "heatRate", 0f);
        VFXGraph.setInput(system.output, "carry", 0f);
        return system;
    }

    /** Whichever spaces the two are in, it gets as much and in the same place as if the particle were its own. */
    private static void fedByOthers(TestContext ctx) {
        double ball = 2 * 0.5 * Math.pow(0.6, 3) * 32 * Math.PI / 105;
        var pose = new Matrix4f().translate(0.3f, -0.2f, 0.1f).rotateY((float) Math.PI / 2).scale(1.5f);
        for (var gas : VFXSpace.values()) for (var source : VFXSpace.values()) {
            var name = source + " feeds " + gas;
            try (var sim = new VfxSim(graph -> {
                var smoke = calm(graph).space(gas.id()).burst(0);
                smoke.spawn.getBlocks().getFirst().setState(ModelState.DISABLED);
                feeder(graph, "", source);
            }).step(STEP).at(pose, new Vector3d(100000, 64, -200000))) {
                sim.run(0.5);
                var problems = sim.program.problems();
                ctx.require(name + ": it builds " + problems, problems.isEmpty());
                var grid = grid(sim);
                double size = gas == VFXSpace.LOCAL ? 1.5 : 1;
                // how far it reaches is a length in its own space
                near(ctx, name + ": as much", ball * (source == VFXSpace.LOCAL ? Math.pow(1.5, 3) : 1), new Cells(grid.smoke()).sum(3) * volume(grid) * Math.pow(size, 3), ball * 0.15);
                var box = grid.place().whole(sim.instance.latestPose());
                var center = new Cells(grid.smoke()).center(3);
                var at = gas == VFXSpace.WORLD ? new Vector3d(box.minX + center.x * grid.place().cell, box.minY + center.y * grid.place().cell, box.minZ + center.z * grid.place().cell)
                        : new Vector3d(grid.place().toWorld(pose, new Vector3d()).transformPosition(new Vector3f((float) center.x, (float) center.y, (float) center.z)))
                                .add(100000, 64, -200000);
                var expected = new Vector3d(pose.transformPosition(new Vector3f(0.5f, 0.25f, 0))).add(100000, 64, -200000);
                near(ctx, name + ": where the particle is", 0, at.distance(expected), 0.04);
            }
        }

        try (var sim = new VfxSim(graph -> {
            VFXGraph.setOption(calm(graph).initialize, InitializeContext.NAME, "one");
            var other = calm(graph);
            VFXGraph.setOption(other.initialize, InitializeContext.NAME, "other");
            VFXGraph.setInput(other.output, "smokeRate", 1f);
            VFXGraph.setInput(other.output, "heatRate", 0f);
            feeder(graph, "other", VFXSpace.LOCAL);
            feeder(graph, "other", VFXSpace.WORLD);
        }).step(STEP)) {
            sim.run(0.5);
            var grid = grid(sim, 1);
            near(ctx, "its own and those of two more add up", ball * 2.5, new Cells(grid.smoke()).sum(3) * volume(grid), ball * 0.1);
            near(ctx, "the one not named gets nothing of it", ball * 1.5, new Cells(grid(sim, 0).smoke()).sum(3) * volume(grid), ball * 0.05);
        }

        var lonely = new VFXGraph(false);
        calm(lonely);
        feeder(lonely, "nobody", VFXSpace.LOCAL);
        ctx.check("feeding none is a mistake", !VFXCompiler.compile(lonely).errors().isEmpty());

        var graph = new VFXGraph(false);
        VFXGraph.setOption(calm(graph).initialize, InitializeContext.NAME, "gas");
        var ember = new VfxGraphs(graph).burst(1);
        ember.each(CarriedBySmokeBlock.class);
        var source = feeder(graph, "gas", VFXSpace.LOCAL);
        VFXEdits.playOnly(graph, source.initialize.getUid());
        var compiled = VFXCompiler.compile(graph);
        ctx.check("played alone it has its gas", compiled.errors().isEmpty() && compiled.systems().size() == 2
                && compiled.systems().stream().anyMatch(system -> system.outputs().stream().anyMatch(output -> output.smoke() != null)), "2 systems", compiled.systems().size());
    }

    /** How far hot gas gets must not hang on how many steps it takes. */
    private static void steps(TestContext ctx) {
        double[] expected = null;
        for (int rate : new int[]{60, 100, 40, 25}) {
            try (var sim = new VfxSim(graph -> {
                var system = hot(graph);
                set(system, SmokeOutputContext.RESOLUTION, 96);
                set(system, SmokeOutputContext.BOX_SIZE, new Vector3f(6, 8, 6));
                set(system, SmokeOutputContext.BOX_CENTER, new Vector3f(0, 3, 0));
                VFXGraph.setInput(system.output, "heatRate", 8f);
            }).step(1.0 / rate)) {
                var grid = grid(sim.run(2));
                var smoke = new Cells(grid.smoke());
                var flow = new Cells(grid.flow());
                double[] found = {smoke.sum(3) * volume(grid), smoke.center(3).y * grid.place().cell, flow.max(1), divergence(flow)[1]};
                ctx.log(rate + " steps a second: " + Arrays.toString(found));
                if (expected == null) {
                    expected = found;
                    continue;
                }
                near(ctx, rate + " steps a second: as much smoke", expected[0], found[0], expected[0] * 0.08);
                near(ctx, "as high", expected[1], found[1], expected[1] * 0.05);
                near(ctx, "as fast", expected[2], found[2], expected[2] * 0.05);
            }
        }
    }

    private static VfxGraphs hot(VFXGraph graph) {
        var system = calm(graph);
        set(system, SmokeOutputContext.BUOYANCY, 5f);
        VFXGraph.setInput(system.output, "heatRate", 4f);
        return system;
    }

    private static VfxSim fire(float opacity, HDRColor color) {
        return sim(system -> {
            VFXGraph.setInput(system.output, "heatRate", 4f);
            VFXGraph.setInput(system.output, "smokeRate", 4f);
            set(system, SmokeOutputContext.THICKNESS, opacity);
            set(system, SmokeOutputContext.HOT, color);
        });
    }

    private static void lights(TestContext ctx) {
        var red = new HDRColor(1, 0.2f, 0.1f, 1, 3);
        try (var clear = fire(0, red); var thick = fire(20, red); var dark = fire(0, new HDRColor(0, 0, 0, 1, 1))) {
            var first = new Cells(grid(clear.run(STEP * 4)).glow());
            var glow = new Cells(grid(clear.run(1)).glow());
            int middle = glow.width / 2, last = glow.width - 1;
            ctx.check("all of it is a number", glow.allFinite());
            ctx.check("there is light", glow.get(middle, middle, middle, 0) > 0.05, "> 0.05", glow.get(middle, middle, middle, 0));
            for (int x = middle; x < last; x++) {
                float near = glow.get(x, middle, middle, 0), far = glow.get(x + 1, middle, middle, 0);
                ctx.check("less farther away: " + (x + 1), far < near && far > 0, "< " + near, far);
                near(ctx, "the same on the other side", near, glow.get(last - x, middle, middle, 0), near * 0.03);
            }
            float ahead = glow.get(last, middle, middle, 0);
            float behind = new Cells(grid(thick.run(1 + STEP * 4)).glow()).get(last, middle, middle, 0);
            ctx.check("smoke is in its way", behind < ahead * 0.5 && behind > 0, "< " + ahead * 0.5, behind);
            near(ctx, "none without a colour", 0, new Cells(grid(dark.run(1)).glow()).max(0), 0);

            var again = new Cells(grid(clear.again().run(STEP * 4)).glow());
            near(ctx, "it begins without the light of the last time", first.max(0), again.max(0), first.max(0) * 0.01);
        }
    }

    /** What the node says at 500 places that stay where they are, compared with what is in the volumes. */
    private static void known(TestContext ctx) {
        for (var space : VFXSpace.values()) {
            var other = space == VFXSpace.LOCAL ? VFXSpace.WORLD : VFXSpace.LOCAL;
            try (var sim = new VfxSim(graph -> {
                hot(graph).space(space.id());
                var probes = new VfxGraphs(graph).capacity(512).burst(500).space(other.id()).start(SetAttributeBlock.Lifetime.class, 1000f)
                        .startBetween(SetAttributeBlock.Position.class, new Vector3f(-1), new Vector3f(1));
                var node = graph.addNode(SmokeAtNode.class, -300, 0);
                VFXGraph.setOption(node, VFXOperator.SPACE, VFXSpace.WORLD.id());
                for (var each : Map.of("velocity", "scale", "heat", "texIndex", "density", "angle").entrySet()) {
                    var store = probes.each(SetAttributeBlock.Any.class);
                    VFXGraph.setOption(store, AttributeOption.ATTRIBUTE, each.getValue());
                    graph.connect(node, each.getKey(), store, "value");
                }
            }).step(STEP)) {
                var pose = new Matrix4f().translate(1, 2, 3).rotateXYZ(0.5f, 0.3f, 1.2f).scale(1.5f);
                var origin = new Vector3d(5000, 64, -300);
                var grid = grid(sim.at(pose, origin).run(0.5));
                var flow = new Cells(grid.flow());
                var smoke = new Cells(grid.smoke());
                var toCells = grid.place().toWorld(pose, origin).invert(new Matrix4f());
                double off = 0, most = 0;
                for (var p : sim.run(STEP).particles(1)) {
                    var at = new Vector3f(p.get("position", 0), p.get("position", 1), p.get("position", 2));
                    if (other == VFXSpace.LOCAL) pose.transformPosition(at);
                    toCells.transformPosition(at);
                    if (Math.min(at.x, Math.min(at.y, at.z)) < 1 || at.x > grid.width - 1 || at.y > grid.height - 1 || at.z > grid.depth - 1) continue;
                    var speed = grid.place().velocityToWorld(pose).transformDirection(new Vector3f((float) flow.at(at.x + 0.5, at.y, at.z, 0),
                            (float) flow.at(at.x, at.y + 0.5, at.z, 1), (float) flow.at(at.x, at.y, at.z + 0.5, 2)));
                    for (int i = 0; i < 3; i++) off = Math.max(off, Math.abs(speed.get(i) - p.get("scale", i)));
                    off = Math.max(off, Math.abs(flow.at(at.x, at.y, at.z, 3) - p.get("texIndex")));
                    off = Math.max(off, Math.abs(smoke.at(at.x, at.y, at.z, 3) - p.get("angle", 0)));
                    most = Math.max(most, speed.length());
                }
                ctx.check("gas in " + space + ": there is something to know", most > 0.3, "> 0.3", most);
                near(ctx, "gas in " + space + ": as it is", 0, off, 0.02);
            }
        }
    }

    private static void carries(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            hot(graph);
            var dust = new VfxGraphs(graph).capacity(512).burst(500).start(SetAttributeBlock.Lifetime.class, 1000f)
                    .startBetween(SetAttributeBlock.Position.class, new Vector3f(-0.3f), new Vector3f(0.3f));
            VFXGraph.setInput(dust.each(CarriedBySmokeBlock.class), "drag", 30f);
        }).step(STEP)) {
            double up = VfxSim.mean(sim.run(0.8).particles(1), p -> p.get("position", 1));
            double gas = new Cells(grid(sim).smoke()).center(3).y - 24;
            ctx.log("the dust is %.3f up, the smoke %.3f".formatted(up, gas * grid(sim).place().cell));
            ctx.check("up with the gas", up > 0.2 && up < 1, "0.2 to 1", up);
        }
        var alone = new VFXGraph(false);
        new VfxGraphs(alone).each(CarriedBySmokeBlock.class);
        ctx.check("nothing to be carried by is a mistake", !VFXCompiler.compile(alone).errors().isEmpty());
    }

    private static void bodies(TestContext ctx) {
        var ball = new ColliderObject();
        ball.config.setShape(ColliderConfig.Shape.Sphere);
        ball.config.setRadius(0.5f);
        ball.transform().position(new Vector3f(-1, 0, 0));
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
        for (boolean there : new boolean[]{true, false}) {
            try (var sim = sim(system -> {
                set(system, SmokeOutputContext.BODIES, there);
                VFXGraph.setInput(system.output, "radius", 2f);
                VFXGraph.setInput(system.output, "heatRate", 0f);
                VFXGraph.setInput(system.output, "carry", 0f);
            }).in(host, new Vector3d(0, 100, 0))) {
                moving.transform().localPosition(new Vector3f(-1, 0, 0));
                rig.tick(2);
                for (int i = 1; i <= 10; i++) {
                    moving.transform().localPosition(new Vector3f(-1 + i * 0.1f, 0, 0));
                    rig.tick(1);
                    sim.run(0.05);
                }
                var grid = grid(sim);
                var smoke = new Cells(grid.smoke());
                var flow = new Cells(grid.flow());
                double inside = 0, ahead = 0;
                int count = 0;
                for (int z = 0; z < grid.depth; z++) for (int y = 0; y < grid.height; y++) for (int x = 0; x < grid.width; x++) {
                    double dx = (x + 0.5) * grid.place().cell - 2, dy = (y + 0.5) * grid.place().cell - 2, dz = (z + 0.5) * grid.place().cell - 2;
                    if (Math.sqrt(dx * dx + dy * dy + dz * dz) < 0.45) inside = Math.max(inside, smoke.get(x, y, z, 3));
                    if (dx > 0.6 && dx < 0.8 && Math.abs(dy) < 0.2 && Math.abs(dz) < 0.2) {
                        ahead += flow.get(x, y, z, 0);
                        count++;
                    }
                }
                ahead /= count;
                ctx.log("a ball: densest inside %.4f, speed ahead of it %.3f".formatted(inside, ahead));
                if (there) {
                    ctx.check("none inside", inside == 0, 0, inside);
                    ctx.check("pushed on", ahead > 0.4 && ahead < 2, "0.4 to 2", ahead);
                } else {
                    ctx.check("it does not notice", inside > 0.1 && Math.abs(ahead) < 1e-3, "> 0.1 and 0", inside + " and " + ahead);
                }
            }
        }
        rig.remove();
    }

    private static void blocks(TestContext ctx) {
        // the plate begins a block above the middle of the box
        var origin = new Vector3d(ORIGIN.get().getX() + 0.5, ORIGIN.get().getY() - 1, ORIGIN.get().getZ() + 0.5);
        for (boolean there : new boolean[]{true, false}) {
            try (var sim = sim(system -> {
                set(system, SmokeOutputContext.BLOCKS, there);
                set(system, SmokeOutputContext.BUOYANCY, 6f);
            }).in(ctx.level(), origin)) {
                sim.run(2);
                var grid = grid(sim);
                var smoke = new Cells(grid.smoke());
                double below = 0, within = 0, above = 0, wide = 0;
                for (int z = 0; z < grid.depth; z++) for (int y = 0; y < grid.height; y++) for (int x = 0; x < grid.width; x++) {
                    double height = (y + 0.5) * grid.place().cell - 2, density = smoke.get(x, y, z, 3);
                    if (height < 1) below += density;
                    else within += density;
                    if (height > 0.7 && height < 1) wide = Math.max(wide, density > 0.05 ? Math.abs((x + 0.5) * grid.place().cell - 2) : 0);
                    if (height > 1.9) above += density;
                }
                ctx.log("below %.1f, in the plate %.4f, at the top %.4f, reaching %.2f to the sides".formatted(below, within, above, wide));
                if (there) {
                    ctx.check("it does not go into the plate", within == 0 && below > 100, 0, within);
                    ctx.check("but along it", wide > 1.5, "> 1.5", wide);
                } else {
                    ctx.check("it goes through what it does not care for", within > below * 0.2, "> 20 %", within / below);
                }
            }
        }
    }
}
