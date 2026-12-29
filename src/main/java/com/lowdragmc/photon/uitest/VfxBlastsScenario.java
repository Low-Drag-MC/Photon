package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.light.DynamicLight;
import com.lowdragmc.photon.client.light.DynamicLightRenderer;
import com.lowdragmc.photon.client.light.PhotonLights;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.context.FeedSmokeContext;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.smoke.SmokeGrid;
import com.lowdragmc.photon.uitest.VfxSmokeScenario.Cells;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

/** What came with the presets of explosions and smoke, in numbers. */
@LDLRegisterClient(name = "vfx_blasts", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxBlastsScenario implements UIScenario {
    static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    private static final int WIDE = 12, HIGH = 12;
    private static final List<DynamicLight> LIGHTS = new ArrayList<>();

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(240_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no error so far", ctx -> VfxTest.glError());
        s.step("smoke along a line", VfxBlastsScenario::alongLine).step("smoke along the way of a fast one", VfxBlastsScenario::alongWay)
                .step("smoke that is taken away", VfxBlastsScenario::clears).step("smoke that fills the open", VfxBlastsScenario::fillsOpen)
                .step("several of them", VfxBlastsScenario::fillsMore);
        site(s, "an empty place", (level, pos, x, y, z) -> y == 0 ? Blocks.STONE : Blocks.AIR);
        site(s, "two rooms", VfxBlastsScenario::rooms);
        s.step("smoke that fills rooms", ctx -> fillsRooms(ctx, true));
        site(s, "with the door shut", (level, pos, x, y, z) -> x == 0 && z == 2 && y > 0 && y < 3 ? Blocks.STONE : rooms(level, pos, x, y, z));
        s.step("smoke that stays in a room", ctx -> fillsRooms(ctx, false));
        site(s, "an empty place again", (level, pos, x, y, z) -> y == 0 ? Blocks.STONE : Blocks.AIR);
        s.step("creatures are boxes", VfxLimbs::areBoxes).step("that move", VfxLimbs::move).step("in the way of smoke", VfxLimbs::inSmoke)
                .step("and push it", VfxLimbs::swing).step("in the way of water", VfxLimbs::inWater).step("one by one", VfxLimbs::byNumber);
        VfxHaze.script(s);
        s.step("a blast and a shot where the events say", VfxBlastsScenario::told);
        lamps(s);
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> {
                    LIGHTS.forEach(PhotonLights::remove);
                    LIGHTS.clear();
                    VfxTest.clean();
                })
                .server("put the player back", sc -> {
                    fill(sc.level(), (level, pos, x, y, z) -> Blocks.AIR);
                    LightSite.release(sc.player());
                });
    }

    // ---- where and what a particle gives -----------------------------------------------------

    private static VfxGraphs still(VFXGraph graph, float radius, float rate) {
        var system = VfxSmokeScenario.calm(graph);
        VfxSmokeScenario.set(system, SmokeOutputContext.WALLS, true);
        VFXGraph.setInput(system.output, "radius", radius);
        VFXGraph.setInput(system.output, "smokeRate", rate);
        VFXGraph.setInput(system.output, "heatRate", 0f);
        VFXGraph.setInput(system.output, "carry", 0f);
        return system;
    }

    private static void told(TestContext ctx) {
        try (var sim = new VfxSim(VFXPresets.all().get("tactical_smoke").get()).at(new Matrix4f(), new Vector3d(1000, 64, 1000)).run(0.1)) {
            sim.instance.send("blast", 1, new Vector3d(997, 64, 1002), Map.of());
            sim.instance.send("shot", 1, new Vector3d(1004, 66, 1005), Map.of("velocity", new Vector3f(0, 0, -3)));
            sim.run(0.05);
            var blast = ofCapacity(sim, 8);
            ctx.check("one blast", blast.size() == 1, 1, blast.size());
            near(ctx, "its x", -3, blast.getFirst().get("position", 0), 1e-3);
            near(ctx, "its z", 2, blast.getFirst().get("position", 2), 1e-3);
            var shot = ofCapacity(sim, 128);
            ctx.check("one shot", shot.size() == 1, 1, shot.size());
            near(ctx, "its x", 4, shot.getFirst().get("position", 0), 1e-3);
            near(ctx, "its way", -110, shot.getFirst().get("velocity", 2), 1e-2);
        }
    }

    private static List<VfxSim.Particle> ofCapacity(VfxSim sim, int capacity) {
        var systems = sim.instance.systems();
        for (int i = 0; i < systems.size(); i++) if (systems.get(i).program().system().capacity() == capacity) return sim.particles(i);
        throw new IllegalStateException("No system of " + capacity);
    }

    private static double cells(SmokeGrid grid) {
        return Math.pow(grid.place().cell, 3);
    }

    /** What (1 - r^2)^2 comes to within {@code radius} of a line. */
    private static double reach(double radius, double length) {
        return Math.pow(radius, 3) * 32 * Math.PI / 105 + radius * radius * length * Math.PI / 3;
    }

    private static void alongLine(TestContext ctx) {
        // one that is written to its cells, one that is left to the list, one thinner than a cell
        for (var each : new float[][]{{0.4f, 1.2f}, {0.4f, 2.6f}, {0.05f, 1.2f}}) {
            try (var sim = new VfxSim(graph -> {
                var system = still(graph, each[0], 2).start(SetAttributeBlock.Position.class, new Vector3f(-each[1] / 2, 0, 0));
                VfxSmokeScenario.set(system, SmokeOutputContext.ALONG, SmokeOutputContext.ON_LINE);
                VFXGraph.setInput(system.output, "end", new Vector3f(each[1] / 2, 0, 0));
            }).step(0.025)) {
                var grid = VfxSmokeScenario.grid(sim.run(0.5));
                var smoke = new Cells(grid.smoke());
                double expected = reach(each[0], each[1]);
                near(ctx, "as much as %.2f around %.1f blocks take".formatted(each[0], each[1]), expected, smoke.sum(3) * cells(grid), expected * (each[0] < 0.1f ? 0.2 : 0.04));
                near(ctx, "in the middle of it", 0, smoke.center(3).sub(24, 24, 24).length(), 0.05);
                float end = smoke.get(24 - (int) (each[1] / 2 * 12), 24, 24, 3), middle = smoke.get(24, 24, 24, 3);
                ctx.check("the same all along", each[0] < 0.1f || Math.abs(end / middle - 1) < 0.1, middle, end);
            }
        }
    }

    private static void alongWay(TestContext ctx) {
        for (var along : new String[]{SmokeOutputContext.AT_PLACE, SmokeOutputContext.ON_WAY}) {
            try (var sim = new VfxSim(graph -> {
                var system = still(graph, 0.2f, 20).start(SetAttributeBlock.Position.class, new Vector3f(-1.6f, 0, 0))
                        .start(SetAttributeBlock.Velocity.class, new Vector3f(30, 0, 0));
                VfxSmokeScenario.set(system, SmokeOutputContext.ALONG, along);
            }).step(0.025)) {
                var grid = VfxSmokeScenario.grid(sim.run(0.1));
                var smoke = new Cells(grid.smoke());
                float least = Float.MAX_VALUE, most = 0;
                for (int x = 10; x < 34; x++) {
                    least = Math.min(least, smoke.get(x, 24, 24, 3));
                    most = Math.max(most, smoke.get(x, 24, 24, 3));
                }
                ctx.log("%s: from %.3f to %.3f on the way".formatted(along, least, most));
                near(ctx, along + ": all of it", 20 * 0.1 * reach(0.2, 0), smoke.sum(3) * cells(grid), 20 * 0.1 * reach(0.2, 0) * 0.15);
                boolean gaps = along.equals(SmokeOutputContext.AT_PLACE);
                ctx.check(along + (gaps ? ": gaps" : ": none"), gaps == least < most * 0.5, gaps ? "< " + most * 0.5 : "> " + most * 0.5, least);
            }
        }
    }

    private static void clears(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            VFXGraph.setInput(still(graph, 0.8f, 4).output, "clearRate", 8f);
        }).step(0.025)) {
            var smoke = new Cells(VfxSmokeScenario.grid(sim.run(3)).smoke());
            // in two turns a step
            double kept = Math.exp(-8 * 0.0125);
            near(ctx, "as much comes as goes in the end", 4 * 0.0125 * kept / (1 - kept), smoke.get(24, 24, 24, 3), 0.01);
            near(ctx, "the same away from the middle", smoke.get(24, 24, 24, 3), smoke.get(29, 24, 24, 3), 0.02);
        }
        for (float rate : new float[]{0, 40}) {
            try (var sim = new VfxSim(graph -> {
                var system = still(graph, 1.6f, 2);
                VFXGraph.setOption(system.initialize, InitializeContext.NAME, "Gas");
                var shot = new VfxGraphs(graph, FeedSmokeContext.class).capacity(4).burst(1).start(SetAttributeBlock.Lifetime.class, 1000f)
                        .start(SetAttributeBlock.Position.class, new Vector3f(0, 0, -1.9f));
                VFXGraph.setOption(shot.output, SystemReference.SYSTEM, "Gas");
                VFXGraph.setOption(shot.output, SmokeOutputContext.ALONG, SmokeOutputContext.ON_LINE);
                VFXGraph.setInput(shot.output, "end", new Vector3f(0, 0, 1.9f));
                VFXGraph.setInput(shot.output, "radius", 0.35f);
                for (var none : new String[]{"smokeRate", "heatRate", "carry"}) VFXGraph.setInput(shot.output, none, 0f);
                VFXGraph.setInput(shot.output, "clearRate", rate);
            }).step(0.025)) {
                var smoke = new Cells(VfxSmokeScenario.grid(sim.run(1.4)).smoke());
                float through = 0;
                for (int z = 0; z < 48; z++) through = Math.max(through, smoke.get(24, 24, z, 3));
                ctx.log("cleared by %.0f: at most %.3f on the line, %.3f next to it".formatted(rate, through, smoke.get(31, 24, 24, 3)));
                if (rate == 0) ctx.check("smoke all along", through > 2, "> 2", through);
                else ctx.check("a hole through all of it", through < 0.1 && smoke.get(31, 24, 24, 3) > 1.5, "< 0.1", through);
            }
        }
        for (var bad : new float[]{Float.NaN, Float.POSITIVE_INFINITY, 1e30f, -5}) {
            try (var sim = new VfxSim(graph -> {
                var system = still(graph, 0.5f, 2);
                VfxSmokeScenario.set(system, SmokeOutputContext.ALONG, SmokeOutputContext.ON_LINE);
                VFXGraph.setInput(system.output, "end", new Vector3f(bad, 0, 0));
                VFXGraph.setInput(system.output, "clearRate", bad);
            }).step(0.025)) {
                var smoke = new Cells(VfxSmokeScenario.grid(sim.run(0.2)).smoke());
                ctx.check(bad + " leaves numbers", smoke.allFinite() && smoke.max(3) >= 0);
            }
        }
    }

    // ---- filling a space ---------------------------------------------------------------------

    private static VfxGraphs filling(VFXGraph graph, float volume, float flatness, Vector3f size, Vector3f center, int resolution) {
        var system = VfxSmokeScenario.calm(graph);
        VfxSmokeScenario.set(system, SmokeOutputContext.ALONG, SmokeOutputContext.IN_SPACE);
        VfxSmokeScenario.set(system, SmokeOutputContext.BOX_SIZE, size);
        VfxSmokeScenario.set(system, SmokeOutputContext.BOX_CENTER, center);
        VfxSmokeScenario.set(system, SmokeOutputContext.RESOLUTION, resolution);
        VFXGraph.setInput(system.output, "volume", volume);
        VFXGraph.setInput(system.output, "density", 2f);
        VFXGraph.setInput(system.output, "fillSpeed", 6f);
        VFXGraph.setInput(system.output, "fillRate", 4f);
        VFXGraph.setInput(system.output, "holesLast", 2f);
        VFXGraph.setInput(system.output, "flatness", flatness);
        VFXGraph.setInput(system.output, "roughness", 0f);
        return system;
    }

    private static Cells filled(SmokeGrid grid) {
        return new Cells(Objects.requireNonNull(grid.filled()));
    }

    private interface Where {
        boolean is(double x, double y, double z);
    }

    /** Cubic blocks of it where the middle of a cell, in blocks from the middle of the box, is as asked for. */
    private static double volume(SmokeGrid grid, Cells filled, Where where) {
        double edge = 2 * grid.place().cell;
        int count = 0;
        for (int z = 0; z < filled.depth; z++) for (int y = 0; y < filled.height; y++) for (int x = 0; x < filled.width; x++) {
            if (filled.get(x, y, z, 0) > 0 && where.is((x + 0.5 - filled.width / 2.0) * edge, (y + 0.5 - filled.height / 2.0) * edge, (z + 0.5 - filled.depth / 2.0) * edge)) count++;
        }
        return count * edge * edge * edge;
    }

    private static void fillsOpen(TestContext ctx) {
        for (float flatness : new float[]{1, 2}) {
            try (var sim = new VfxSim(graph -> filling(graph, 60, flatness, new Vector3f(8), new Vector3f(), 64)).step(0.025)) {
                var grid = VfxSmokeScenario.grid(sim.run(0.2));
                double early = volume(grid, filled(grid), (x, y, z) -> true);
                grid = VfxSmokeScenario.grid(sim.run(1.8));
                var filled = filled(grid);
                double whole = volume(grid, filled, (x, y, z) -> true);
                double wide = reaches(filled, 1, 0, 0), high = reaches(filled, 0, 1, 0), across = reaches(filled, 0.7071, 0, 0.7071), oblique = reaches(filled, 0.57735, 0.57735, 0.57735);
                ctx.log("flat %.0f: %.1f blocks after 0.2 s, %.1f in the end; reaching %.2f to a side, %.2f across, %.2f up, %.2f in between, in cells".formatted(flatness, early, whole, wide, across, high, oblique));
                ctx.check("it takes its time", early > 1 && early < 30, "< 30", early);
                near(ctx, "as much as asked for", 60, whole, 6);
                near(ctx, "as far across as to a side", wide, across, wide * 0.06);
                near(ctx, "less far up", wide / flatness, high, wide * 0.08);
                if (flatness == 1) near(ctx, "round", wide, oblique, wide * 0.1);
                var smoke = new Cells(grid.smoke());
                near(ctx, "as dense as asked for", 2, smoke.get(32, 32, 32, 3), 0.02);
                near(ctx, "in most of it", 2, smoke.get(42, 32, 32, 3), 0.05);
                near(ctx, "none beyond", 0, smoke.get(2, 32, 32, 3), 1e-3);
            }
        }
        // a shot goes through, and the hole closes
        try (var sim = new VfxSim(graph -> {
            VFXGraph.setOption(filling(graph, 60, 1, new Vector3f(8), new Vector3f(), 64).initialize, InitializeContext.NAME, "Gas");
            var shot = new VfxGraphs(graph, FeedSmokeContext.class).capacity(4).start(SetAttributeBlock.Lifetime.class, 0.1f).start(SetAttributeBlock.Position.class, new Vector3f(0, 0, -3.9f));
            var later = graph.addBlock(shot.spawn, SpawnPeriodicBlock.class);
            VFXGraph.setInput(later, "count", 1f);
            VFXGraph.setInput(later, "first", 1.5f);
            VFXGraph.setInput(later, "period", 100f);
            VFXGraph.setOption(shot.output, SystemReference.SYSTEM, "Gas");
            VFXGraph.setOption(shot.output, SmokeOutputContext.ALONG, SmokeOutputContext.ON_LINE);
            VFXGraph.setInput(shot.output, "end", new Vector3f(0, 0, 3.9f));
            VFXGraph.setInput(shot.output, "radius", 0.4f);
            for (var none : new String[]{"smokeRate", "heatRate", "carry"}) VFXGraph.setInput(shot.output, none, 0f);
            VFXGraph.setInput(shot.output, "clearRate", 60f);
        }).step(0.025)) {
            float before = new Cells(VfxSmokeScenario.grid(sim.run(1.4)).smoke()).get(32, 32, 32, 3);
            float least = 9;
            for (int i = 0; i < 12; i++) least = Math.min(least, new Cells(VfxSmokeScenario.grid(sim.run(0.025)).smoke()).get(32, 32, 32, 3));
            var half = new Cells(VfxSmokeScenario.grid(sim.run(0.6)).smoke());
            ctx.log("in between %.3f on the line, %.3f and %.3f beside it".formatted(half.get(32, 32, 32, 3), half.get(34, 32, 32, 3), half.get(35, 32, 32, 3)));
            ctx.check("still open", half.get(32, 32, 32, 3) < 0.6, "< 0.6", half.get(32, 32, 32, 3));
            ctx.check("and closed next to that", half.get(35, 32, 32, 3) > 1, "> 1", half.get(35, 32, 32, 3));
            float after = new Cells(VfxSmokeScenario.grid(sim.run(1.6)).smoke()).get(32, 32, 32, 3);
            ctx.log("on the line %.3f before the shot, %.3f with it, %.3f a second later".formatted(before, least, after));
            ctx.check("a hole", before > 1.9 && least < 0.4, "< 0.4", least);
            ctx.check("that closes", after > 1.9, "> 1.9", after);
        }
        // when the particle is gone
        try (var sim = new VfxSim(graph -> {
            var system = filling(graph, 40, 1, new Vector3f(8), new Vector3f(), 48).start(SetAttributeBlock.Lifetime.class, 1f);
            VfxSmokeScenario.set(system, SmokeOutputContext.DISSIPATION, 4f);
        }).step(0.025)) {
            var there = VfxSmokeScenario.grid(sim.run(0.9));
            ctx.check("there while it is", volume(there, filled(there), (x, y, z) -> true) > 20);
            var gone = VfxSmokeScenario.grid(sim.run(2));
            near(ctx, "no space without its particle", 0, volume(gone, filled(gone), (x, y, z) -> true), 0);
            ctx.check("and the smoke goes", new Cells(gone.smoke()).max(3) < 0.02, "< 0.02", new Cells(gone.smoke()).max(3));
        }
        for (var bad : new float[]{Float.NaN, Float.POSITIVE_INFINITY, 1e30f, -5, 0}) {
            for (var port : new String[]{"volume", "density", "fillSpeed", "fillRate", "holesLast", "softness", "flatness", "roughness"}) {
                try (var sim = new VfxSim(graph -> VFXGraph.setInput(filling(graph, 20, 1, new Vector3f(6), new Vector3f(), 32).output, port, bad)).step(0.025)) {
                    var smoke = new Cells(VfxSmokeScenario.grid(sim.run(0.3)).smoke());
                    ctx.check(port + " of " + bad + " leaves numbers", smoke.allFinite() && smoke.max(3) >= 0 && smoke.max(3) <= 256);
                }
            }
        }
    }

    /** How many cells it goes on from the middle in a direction. */
    private static double reaches(Cells filled, double x, double y, double z) {
        double way = 0;
        while (way < filled.width / 2.0 - 1 && filled.at(filled.width / 2.0 + x * way, filled.height / 2.0 + y * way, filled.depth / 2.0 + z * way, 0) > 0.05) way += 0.05;
        return way;
    }

    private static void fillsMore(TestContext ctx) {
        try (var sim = new VfxSim(graph -> filling(graph, 12, 1, new Vector3f(12, 6, 12), new Vector3f(), 72).capacity(16).burst(2)
                .startBetween(SetAttributeBlock.Position.class, new Vector3f(-4, 0, -4), new Vector3f(4, 0, 4))).step(0.025)) {
            var grid = VfxSmokeScenario.grid(sim.run(2));
            near(ctx, "each has its own", 36, volume(grid, filled(grid), (x, y, z) -> true), 4);
        }
        try (var sim = new VfxSim(graph -> filling(graph, 2, 1, new Vector3f(12, 6, 12), new Vector3f(), 72).capacity(64).burst(40)
                .startBetween(SetAttributeBlock.Position.class, new Vector3f(-5, -1, -5), new Vector3f(5, 1, 5))).step(0.025)) {
            var grid = VfxSmokeScenario.grid(sim.run(1));
            double whole = volume(grid, filled(grid), (x, y, z) -> true);
            ctx.check("no more than there is room for", whole > 8 && whole < 18, "16", whole);
        }
    }

    /** Two rooms of 5 by 5 by 3 blocks beside each other, with a door in one corner of the wall between. */
    private static Block rooms(ServerLevel level, BlockPos pos, int x, int y, int z) {
        if (y == 0) return Blocks.STONE;
        boolean around = Math.abs(x) <= 6 && Math.abs(z) <= 3 && y <= 4;
        boolean inside = Math.abs(x) <= 5 && Math.abs(z) <= 2 && y <= 3 && x != 0;
        boolean door = x == 0 && z == 2 && y < 3;
        return around && !inside && !door ? Blocks.STONE : Blocks.AIR;
    }

    private static void fillsRooms(TestContext ctx, boolean open) {
        // the box goes from below the floor to above the roof
        var origin = new Vector3d(ORIGIN.get().getX() + 0.5, ORIGIN.get().getY(), ORIGIN.get().getZ() + 0.5);
        try (var sim = new VfxSim(graph -> filling(graph, 100, 1.4f, new Vector3f(15, 6, 9), new Vector3f(0, 2.5f, 0), 96)
                .start(SetAttributeBlock.Position.class, new Vector3f(-3, 1.1f, -1))).in(ctx.level(), origin).step(0.025)) {
            var grid = VfxSmokeScenario.grid(sim.run(0.5));
            var early = filled(grid);
            grid = VfxSmokeScenario.grid(sim.run(4.5));
            var filled = filled(grid);
            double first = volume(grid, filled, (x, y, z) -> x < -0.5), second = volume(grid, filled, (x, y, z) -> x > 0.5);
            double far = volume(grid, filled, (x, y, z) -> x > 3.5 && z < -0.5), near = volume(grid, filled, (x, y, z) -> x > 0.5 && x < 2.5 && z > 0.5);
            ctx.log("%s: after 0.5 s %.1f, in the end %.1f in the first room and %.1f in the second, %.1f by the door and %.1f in the far corner".formatted(open ? "open" : "shut",
                    volume(grid, early, (x, y, z) -> true), first, second, near, far));
            var smoke = new Cells(grid.smoke());
            double outside = 0, inside = 0;
            for (int z = 0; z < grid.depth; z++) for (int y = 0; y < grid.height; y++) for (int x = 0; x < grid.width; x++) {
                double wide = Math.abs(x + 0.5 - grid.width / 2.0) * grid.place().cell, high = (y + 0.5 - grid.height / 2.0) * grid.place().cell + 2.5, deep = Math.abs(z + 0.5 - grid.depth / 2.0) * grid.place().cell;
                if (wide < 5.5 && deep < 2.5 && high > 1 && high < 4) inside = Math.max(inside, smoke.get(x, y, z, 3));
                else outside = Math.max(outside, smoke.get(x, y, z, 3));
            }
            ctx.check("none on the other side of a wall", outside == 0 && inside > 1.9, 0, outside);
            near(ctx, "up to the walls", 75, first, 8);
            if (open) {
                near(ctx, "the rest is next door", 25, second, 6);
                ctx.check("where the door is", near > 5 && far < 1, "> 5", near);
            } else {
                near(ctx, "none next door", 0, second, 0);
            }
        }
    }

    // ---- places ------------------------------------------------------------------------------

    interface Site {
        Block at(ServerLevel level, BlockPos pos, int x, int y, int z);
    }

    private static void fill(ServerLevel level, Site site) {
        var origin = ORIGIN.get();
        for (var pos : BlockPos.betweenClosed(origin.offset(-WIDE, 0, -WIDE), origin.offset(WIDE, HIGH, WIDE))) {
            var state = site.at(level, pos, pos.getX() - origin.getX(), pos.getY() - origin.getY(), pos.getZ() - origin.getZ()).defaultBlockState();
            if (level.getBlockState(pos) != state) level.setBlock(pos, state, Block.UPDATE_ALL);
        }
    }

    static void site(ScenarioBuilder s, String name, Site site) {
        s.server(name, sc -> {
            ORIGIN.set(LightSite.claim(sc.player()).above(40));
            sc.level().setDayTime(18000);
            fill(sc.level(), site);
            var origin = ORIGIN.get();
            sc.player().getAbilities().flying = true;
            sc.player().onUpdateAbilities();
            sc.player().teleportTo(sc.level(), origin.getX() + 0.5, origin.getY() + 3.4, origin.getZ() - 9.5, 0, 10);
        }).serverTicks(20).ticks(10).timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null
                && ctx.level().getBlockState(ORIGIN.get().offset(WIDE, 0, WIDE)).is(Blocks.STONE));
    }

    // ---- light on smoke ----------------------------------------------------------------------

    /** Where the ball of smoke is, from the block the effect is at. */
    private static final Vector3f BALL = new Vector3f(0, 4, 0);

    /** A ball of smoke that stays as it is, in the middle of its box. */
    private static void ball(VFXGraph graph, float rate, float strength, int shadows, String lighting) {
        var system = VfxSmokeScenario.calm(graph).capacity(1).space("World").start(SetAttributeBlock.Position.class, BALL);
        VfxSmokeScenario.set(system, OutputContext.LIGHTING, lighting);
        VfxSmokeScenario.set(system, SmokeOutputContext.BOX_CENTER, BALL);
        VfxSmokeScenario.set(system, SmokeOutputContext.LAMPS, strength);
        VfxSmokeScenario.set(system, SmokeOutputContext.LAMP_SHADOWS, shadows);
        VfxSmokeScenario.set(system, SmokeOutputContext.SCATTERING, 0f);
        VFXGraph.setInput(system.output, "radius", 1.6f);
        VFXGraph.setInput(system.output, "smokeRate", rate);
        VFXGraph.setInput(system.output, "heatRate", 0f);
    }

    private static void play(ScenarioBuilder s, String name, Consumer<VFXGraph> graph) {
        s.step("play " + name, ctx -> {
            VfxTest.graph("blast", graph);
            VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VfxTest.path("blast")));
        }).waitUntil("it is there", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() > 0.6);
    }

    static SmokeGrid playing() {
        var emitter = VfxTest.playing();
        var smoke = emitter.smokes().getFirst().grid();
        if (smoke == null) throw new IllegalStateException("No smoke");
        return smoke;
    }

    private static DynamicLight lamp(double x, double y, double z, float intensity, float range) {
        var at = Vec3.atBottomCenterOf(ORIGIN.get()).add(x, y, z);
        var light = PhotonLights.add(new DynamicLight().at(at.x, at.y, at.z).color(1, 0.5f, 0.25f).intensity(intensity).range(range));
        LIGHTS.add(light);
        return light;
    }

    private static void dark(ScenarioBuilder s) {
        s.step("lights out", ctx -> {
            LIGHTS.forEach(PhotonLights::remove);
            LIGHTS.clear();
            VfxTest.stop();
        });
    }

    /** What a light gives in the open. */
    private static double open(double away, double intensity, double range) {
        double window = Math.max(0, 1 - Math.pow(away / range, 4));
        return intensity * window * window / (away * away + 1);
    }

    private static float at(Cells cells, double x, double y, double z) {
        int middle = cells.width / 2;
        double cells24 = cells.width / 4.0;
        return cells.get((int) (middle + x * cells24), (int) (middle + y * cells24), (int) (middle + z * cells24), 0);
    }

    private static void lamps(ScenarioBuilder s) {
        play(s, "thin smoke", graph -> ball(graph, 0.05f, 1, 0, OutputContext.LIGHT_OBJECT));
        s.ticks(4).step("dark", ctx -> ctx.check("nothing is worked out without a light", playing().lamps() == null));
        s.step("a light", ctx -> lamp(-4, 4, 0, 6, 12)).ticks(4).step("lit", ctx -> {
            var grid = playing();
            var lamps = new Cells(Objects.requireNonNull(grid.lamps()));
            ctx.check("all of it is a number", lamps.allFinite());
            // every other cell of 48 over 4 blocks
            for (int x : new int[]{6, 9, 12, 15, 18}) {
                var world = new Vector3d(x + 0.5, 12.5, 12.5).mul(2 * grid.place().cell).add(grid.place().corner());
                double peak = open(world.distance(LIGHTS.getFirst().position), 6, 12);
                near(ctx, "red at " + x, 1 - Math.exp(-peak), lamps.get(x, 12, 12, 0), 0.01);
                near(ctx, "half as much green", lamps.get(x, 12, 12, 0) * 0.5, lamps.get(x, 12, 12, 1), 0.01);
            }
            near(ctx, "none where there is no smoke", 0, lamps.get(0, 0, 0, 0), 0);
        });
        dark(s);
        var ahead = new float[2];
        play(s, "thick smoke", graph -> ball(graph, 6, 1, 4, OutputContext.LIGHT_OBJECT));
        s.step("a light", ctx -> lamp(-4, 4, 0, 6, 12)).ticks(4).step("it is dark behind", ctx -> {
            var lamps = new Cells(Objects.requireNonNull(playing().lamps()));
            float near = at(lamps, -1.2, 0, 0), middle = at(lamps, 0, 0, 0), far = at(lamps, 1.2, 0, 0);
            ctx.log("towards the light %.3f, in the middle %.3f, behind %.3f".formatted(near, middle, far));
            ctx.check("less in the middle", middle < near * 0.5, "< " + near * 0.5, middle);
            ctx.check("and less behind", far < near * 0.25, "< " + near * 0.25, far);
            ahead[0] = near;
        }).screenshot("lamp_left");
        s.step("many more", ctx -> {
            for (int i = 0; i < 60; i++) lamp(Math.cos(i) * 5, 4 + Math.sin(i * 1.7) * 2, Math.sin(i) * 5, 0.2f, 7);
        }).ticks(4).step("no harm in many", ctx -> {
            var lamps = new Cells(Objects.requireNonNull(playing().lamps()));
            ctx.check("numbers", lamps.allFinite());
            ctx.check("brighter", at(lamps, 1.2, 0, 0) > 0.05 && at(lamps, -1.2, 0, 0) >= ahead[0], "> 0.05", at(lamps, 1.2, 0, 0));
        }).step("switched off", ctx -> LIGHTS.forEach(light -> light.enabled = false)).ticks(4)
                .step("dark once more", ctx -> ctx.check("not lit", !playing().light(new CommandList(Objects.requireNonNull(GpuDevice.get())),
                        Objects.requireNonNull(VfxTest.playing().instance().latestPose()), null)));
        dark(s);
        site(s, "a wall", (level, pos, x, y, z) -> y == 0 || x == -3 ? Blocks.STONE : Blocks.AIR);
        play(s, "smoke behind a wall", graph -> ball(graph, 0.05f, 1, 0, OutputContext.LIGHT_OBJECT));
        s.step("a light", ctx -> lamp(-5, 4, 0, 8, 14)).ticks(30).step("the wall is in the way", ctx -> {
            var lamps = new Cells(Objects.requireNonNull(playing().lamps()));
            near(ctx, "none comes through", 0, lamps.max(0), 0.01);
            ctx.log("maps " + DynamicLightRenderer.lastVisibilityMapCount());
        });
        dark(s);
        site(s, "a lamp", (level, pos, x, y, z) -> y == 0 ? Blocks.STONE : x == -3 && y == 4 && z == 0 ? Blocks.GLOWSTONE : Blocks.AIR);
        play(s, "smoke next to it", graph -> ball(graph, 0.05f, 1, 0, OutputContext.LIGHT_WORLD));
        s.ticks(10).step("each place has its own light", ctx -> {
            var around = new Cells(Objects.requireNonNull(playing().around()));
            int middle = around.width / 2;
            ctx.log("next to it %.2f, in the middle %.2f, on the other side %.2f".formatted(around.get(0, middle, middle, 0) * 15,
                    around.get(middle, middle, middle, 0) * 15, around.get(around.width - 1, middle, middle, 0) * 15));
            near(ctx, "next to it", 14, around.get(0, middle, middle, 0) * 15, 1.01);
            near(ctx, "in the middle", 12, around.get(middle, middle, middle, 0) * 15, 1.01);
            near(ctx, "on the other side", 10, around.get(around.width - 1, middle, middle, 0) * 15, 1.01);
        }).screenshot("lamp_block");
        dark(s);
    }
}
