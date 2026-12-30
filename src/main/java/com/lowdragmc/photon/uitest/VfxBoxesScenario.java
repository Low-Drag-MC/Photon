package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.BoxTurns;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.liquid.LiquidGrid;
import com.lowdragmc.photon.client.vfx.smoke.SmokeGrid;
import com.lowdragmc.photon.uitest.VfxSmokeScenario.Cells;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxSim.STEP;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

/** The boxes that gases and liquids are in: turned with the effect, turned while it plays, and of a size that changes. */
@LDLRegisterClient(name = "vfx_boxes", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxBoxesScenario implements UIScenario {
    private static final Vector3d ORIGIN = new Vector3d(100_000, 64, -200_000);
    private static final double RIGHT_ANGLE = Math.PI / 2;

    @Override
    public void define(ScenarioBuilder s) {
        s.step("a long gas lies like the effect", VfxBoxesScenario::lies)
                .step("what is in it stays while the effect turns", VfxBoxesScenario::turns)
                .step("and goes on the way it went", VfxBoxesScenario::goesOn)
                .step("a gas gets more room", VfxBoxesScenario::grows)
                .step("the box of a gas goes elsewhere", VfxBoxesScenario::moves)
                .step("a turned tank", VfxBoxesScenario::tank)
                .step("other stuff in one that is turned", VfxBoxesScenario::stuff)
                .step("a tank gets longer", VfxBoxesScenario::longer)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    /** A gas in a box of 8 by 2 by 2, fed for a moment close to its far end. */
    private static VfxSim gas(String turns, Consumer<VfxGraphs> with) {
        return new VfxSim(graph -> {
            var gas = VfxSmokeScenario.calm(graph).space(VFXSpace.WORLD.id()).start(SetAttributeBlock.Position.class, new Vector3f(3, 0, 0));
            VFXGraph.setOption(gas.output, BoxTurns.OPTION, turns);
            VfxSmokeScenario.set(gas, SmokeOutputContext.BOX_SIZE, new Vector3f(8, 2, 2));
            VfxSmokeScenario.set(gas, SmokeOutputContext.RESOLUTION, 96);
            VFXGraph.setInput(gas.output, "heatRate", 0f);
            with.accept(gas);
        }).step(STEP);
    }

    private static VfxSim gas(String turns) {
        return gas(turns, gas -> {
        });
    }

    private static double amount(SmokeGrid grid) {
        return new Cells(grid.smoke()).sum(3) * Math.pow(grid.place().cell, 3);
    }

    /** From the origin. */
    private static Vector3d middle(SmokeGrid grid, Matrix4f pose) {
        return grid.place().toWorld(pose, ORIGIN).get(new Matrix4d()).transformPosition(new Cells(grid.smoke()).center(3));
    }

    private static Vector3d size(AABB box) {
        return new Vector3d(box.getXsize(), box.getYsize(), box.getZsize());
    }

    private static void lies(TestContext ctx) {
        double usual;
        try (var sim = gas(BoxTurns.UPRIGHT).at(new Matrix4f(), ORIGIN).run(0.3)) {
            usual = amount(VfxSmokeScenario.grid(sim));
        }
        record Lie(String name, String turns, Matrix4f pose, Vector3d expected) {
        }
        float slanted = 0.7f;
        double along = 8 * Math.cos(slanted) + 2 * Math.sin(slanted), across = 8 * Math.sin(slanted) + 2 * Math.cos(slanted);
        for (var lie : List.of(new Lie("as it is", BoxTurns.UPRIGHT, new Matrix4f(), new Vector3d(8, 2, 2)),
                new Lie("a quarter turn", BoxTurns.UPRIGHT, new Matrix4f().rotateY((float) RIGHT_ANGLE), new Vector3d(2, 2, 8)),
                new Lie("half a turn", BoxTurns.UPRIGHT, new Matrix4f().rotateY((float) Math.PI), new Vector3d(8, 2, 2)),
                new Lie("a bit", BoxTurns.UPRIGHT, new Matrix4f().rotateY(0.03f), new Vector3d(8, 2, 2)),
                new Lie("slanted", BoxTurns.UPRIGHT, new Matrix4f().rotateY(slanted), new Vector3d(along, 2, across)),
                new Lie("on end", BoxTurns.WHOLLY, new Matrix4f().rotateZ((float) RIGHT_ANGLE), new Vector3d(2, 8, 2)),
                new Lie("mirrored", BoxTurns.WHOLLY, new Matrix4f().rotateY((float) RIGHT_ANGLE).scale(1, 1, -1), new Vector3d(2, 2, 8)))) {
            try (var sim = gas(lie.turns).at(lie.pose, ORIGIN).run(0.3)) {
                var grid = VfxSmokeScenario.grid(sim);
                var size = size(grid.place().whole(sim.instance.latestPose()));
                ctx.check(lie.name + ": the box", size.distance(lie.expected) < 0.05, lie.expected, size);
                near(ctx, lie.name + ": as much in it", usual, amount(grid), usual * 0.03);
                near(ctx, lie.name + ": where the particle is", 0, middle(grid, lie.pose).distance(new Vector3d(lie.pose.transformPosition(new Vector3f(3, 0, 0)))), 0.03);
            }
        }
        // what rises keeps its room above
        try (var sim = gas(BoxTurns.UPRIGHT).at(new Matrix4f().rotateY((float) RIGHT_ANGLE).rotateX(1), ORIGIN).run(STEP)) {
            var size = size(VfxSmokeScenario.grid(sim).place().whole(sim.instance.latestPose()));
            near(ctx, "tilted it still stands upright", 0, size.distance(new Vector3d(2, 2, 8)), 0.05);
        }
        // a cube covers the same wherever it is turned to
        try (var sim = gas(BoxTurns.UPRIGHT, gas -> VfxSmokeScenario.set(gas, SmokeOutputContext.BOX_SIZE, new Vector3f(8))).at(new Matrix4f().rotateY(slanted), ORIGIN).run(STEP)) {
            var size = size(VfxSmokeScenario.grid(sim).place().whole(sim.instance.latestPose()));
            near(ctx, "a cube stays along the blocks", 0, size.distance(new Vector3d(8)), 0.05);
        }
    }

    private static void turns(TestContext ctx) {
        // close to the middle, so that it is inside however the box is turned
        try (var sim = gas(BoxTurns.UPRIGHT, gas -> gas.start(SetAttributeBlock.Position.class, new Vector3f(0.2f, 0.1f, 0.1f)).start(SetAttributeBlock.Lifetime.class, 0.2f)).at(new Matrix4f(), ORIGIN).run(0.4)) {
            var first = VfxSmokeScenario.grid(sim);
            double usual = amount(first);
            var middle = middle(first, new Matrix4f());
            ctx.check("there is something", usual > 0.05, "> 0.05", usual);
            int turned = 0;
            var axes = first.place().axes(sim.instance.latestPose());
            for (int i = 1; i <= 30; i++) {
                var pose = new Matrix4f().rotateY((float) RIGHT_ANGLE * i / 30);
                var grid = VfxSmokeScenario.grid(sim.at(pose, ORIGIN).run(STEP));
                var now = grid.place().axes(sim.instance.latestPose());
                if (!now.equals(axes, 1e-6f)) turned++;
                axes = now;
                near(ctx, "as much after %d of 30".formatted(i), usual, amount(grid), usual * 0.02);
                near(ctx, "in the same place", 0, middle(grid, pose).distance(middle), 0.03);
            }
            ctx.log("turned %d times".formatted(turned));
            ctx.check("only as often as it has to", turned >= 3 && turned <= 15, "3..15", turned);
            var size = size(VfxSmokeScenario.grid(sim).place().whole(sim.instance.latestPose()));
            near(ctx, "in the end it lies across", 0, size.distance(new Vector3d(2, 2, 8)), 0.05);
        }
    }

    /** The mean velocity of the gas where there is smoke, along the world's axes. */
    private static Vector3d speed(SmokeGrid grid, Matrix4f pose) {
        var flow = new Cells(grid.flow());
        var smoke = new Cells(grid.smoke());
        var sum = new Vector3d();
        double all = 0;
        for (int z = 0; z < grid.depth; z++) for (int y = 0; y < grid.height; y++) for (int x = 0; x < grid.width; x++) {
            double much = smoke.get(x, y, z, 3);
            if (much < 1e-3) continue;
            all += much;
            sum.add(much * flow.at(x + 1, y + 0.5, z + 0.5, 0), much * flow.at(x + 0.5, y + 1, z + 0.5, 1), much * flow.at(x + 0.5, y + 0.5, z + 1, 2));
        }
        return grid.place().velocityToWorld(pose).get(new Matrix4d()).transformDirection(sum.div(all));
    }

    private static void goesOn(TestContext ctx) {
        for (boolean turning : new boolean[]{false, true}) {
            try (var sim = gas(BoxTurns.UPRIGHT, gas -> gas.start(SetAttributeBlock.Position.class, new Vector3f(-0.6f, 0, 0)).start(SetAttributeBlock.Lifetime.class, 0.15f)
                    .start(SetAttributeBlock.Velocity.class, new Vector3f(8, 2, 0))).at(new Matrix4f(), ORIGIN).run(0.2)) {
                var before = speed(VfxSmokeScenario.grid(sim), new Matrix4f());
                var pose = turning ? new Matrix4f().rotateY(0.6f) : new Matrix4f();
                var after = speed(VfxSmokeScenario.grid(sim.at(pose, ORIGIN).run(STEP)), pose);
                ctx.log("turning %s: %s, then %s".formatted(turning, before, after));
                ctx.check("it was moving", before.x > 0.5, "> 0.5", before.x);
                near(ctx, (turning ? "turned" : "not turned") + ": the same way as before", 0, after.distance(before), before.length() * 0.2);
            }
        }
    }

    private static VfxSim roomy(VFXSpace space) {
        return gas(BoxTurns.UPRIGHT, gas -> {
            gas.space(space.id()).start(SetAttributeBlock.Position.class, new Vector3f(0.4f, 0, 0)).start(SetAttributeBlock.Lifetime.class, 0.2f);
            gas.graph.expose("size", RenderTypeGraphTypes.VEC3, new Vector3f(3), gas.output, SmokeOutputContext.BOX_SIZE);
            gas.graph.expose("center", RenderTypeGraphTypes.VEC3, new Vector3f(), gas.output, SmokeOutputContext.BOX_CENTER);
        });
    }

    private static void grows(TestContext ctx) {
        for (var space : VFXSpace.values()) {
            try (var sim = roomy(space).at(new Matrix4f(), ORIGIN).run(0.4)) {
                double usual = amount(VfxSmokeScenario.grid(sim));
                var middle = middle(VfxSmokeScenario.grid(sim), new Matrix4f());
                near(ctx, space + ": the size it has by itself", 3, size(VfxSmokeScenario.grid(sim).place().whole(sim.instance.latestPose())).x, 0.1);
                SmokeGrid last = VfxSmokeScenario.grid(sim);
                int made = 0;
                for (int i = 1; i <= 40; i++) {
                    sim.instance.set("size", new Vector3f(3 + 3 * i / 40f, 3, 3));
                    var grid = VfxSmokeScenario.grid(sim.run(STEP));
                    if (grid != last) made++;
                    last = grid;
                }
                sim.run(0.4);
                var grid = VfxSmokeScenario.grid(sim);
                ctx.check(space + ": not made anew all the time", made >= 3 && made <= 14, "3..14", made);
                near(ctx, space + ": as large as asked for", 0, size(grid.place().whole(sim.instance.latestPose())).distance(new Vector3d(6, 3, 3)), 0.35);
                near(ctx, space + ": as much in it", usual, amount(grid), usual * 0.12);
                near(ctx, space + ": in the same place", 0, middle(grid, new Matrix4f()).distance(middle), 0.04);
            }
        }
    }

    private static void moves(TestContext ctx) {
        for (var space : VFXSpace.values()) {
            try (var sim = roomy(space).at(new Matrix4f(), ORIGIN).run(0.4)) {
                double usual = amount(VfxSmokeScenario.grid(sim));
                var middle = middle(VfxSmokeScenario.grid(sim), new Matrix4f());
                for (int i = 1; i <= 20; i++) {
                    sim.instance.set("center", new Vector3f(0.5f * i / 20, 0, 0));
                    sim.run(STEP);
                }
                var grid = VfxSmokeScenario.grid(sim);
                var box = grid.place().whole(sim.instance.latestPose()).getCenter();
                near(ctx, space + ": the box is there", 0.5, box.x - ORIGIN.x, 0.05);
                near(ctx, space + ": as much in it", usual, amount(grid), usual * 0.03);
                near(ctx, space + ": in the same place", 0, middle(grid, new Matrix4f()).distance(middle), 0.03);
            }
        }
    }

    private static VfxSim dam(String kind, VFXSpace space, Matrix4f pose) {
        return VfxSim.keeping(graph -> {
            var tank = VfxLiquidScenario.tank(graph, 8192, new Vector3f(-2, 0, -1), new Vector3f(-1, 1, 1)).space(space.id());
            VFXGraph.setOption(VfxLiquidScenario.liquid(tank), LiquidBlock.MATERIAL, kind);
        }).step(STEP).at(pose, ORIGIN);
    }

    /** Where the drops are, seen from the effect. */
    private static List<Vector3f> places(VfxSim sim, Matrix4f pose) {
        var back = pose.invert(new Matrix4f());
        return sim.particles().stream().map(p -> back.transformPosition(new Vector3f(p.get("position", 0), p.get("position", 1), p.get("position", 2)))).toList();
    }

    private static double[] look(List<Vector3f> drops) {
        var middle = new Vector3d();
        var low = new Vector3f(Float.MAX_VALUE);
        var high = new Vector3f(-Float.MAX_VALUE);
        for (var drop : drops) {
            middle.add(drop);
            low.min(drop);
            high.max(drop);
        }
        middle.div(drops.size());
        return new double[]{middle.x, middle.y, middle.z, low.x, low.y, low.z, high.x, high.y, high.z};
    }

    private static final List<String> LOOKS = List.of("middle x", "middle y", "middle z", "low x", "low y", "low z", "high x", "high y", "high z");

    private static void same(TestContext ctx, String name, String kind) {
        double[] expected = null;
        for (float angle : new float[]{0, (float) RIGHT_ANGLE, 0.6f}) {
            var pose = new Matrix4f().translate(0.5f, 0, -0.25f).rotateY(angle);
            try (var sim = dam(kind, VFXSpace.WORLD, pose)) {
                for (int i = 0; i < 3; i++) {
                    var look = look(places(sim.run(0.4), pose));
                    ctx.log("%s at %.2f after %.1f s: middle %.3f %.3f %.3f, %.3f..%.3f, %.3f..%.3f, %.3f..%.3f".formatted(name, angle, 0.4 * (i + 1), look[0], look[1], look[2],
                            look[3], look[6], look[4], look[7], look[5], look[8]));
                    for (int side = 0; side < 3; side++) {
                        double wall = side == 1 ? 1.5 : side == 0 ? 2 : 1, center = side == 1 ? 1.5 : 0;
                        ctx.check("%s at %.2f: inside, %s".formatted(name, angle, LOOKS.get(3 + side)), look[3 + side] > center - wall - 0.02 && look[6 + side] < center + wall + 0.02,
                                (center - wall) + ".." + (center + wall), look[3 + side] + ".." + look[6 + side]);
                    }
                    if (i < 2) continue;
                    if (expected == null) expected = look;
                    for (int n = 0; n < 3; n++) near(ctx, "%s at %.2f: %s as unturned".formatted(name, angle, LOOKS.get(n)), expected[n], look[n], 0.06);
                }
            }
        }
    }

    private static void tank(TestContext ctx) {
        same(ctx, "water", LiquidBlock.LIQUID);
    }

    private static void stuff(TestContext ctx) {
        same(ctx, "sand", LiquidBlock.SAND);
        same(ctx, "jelly", LiquidBlock.JELLY);
    }

    private static float cell(VfxSim sim) {
        LiquidGrid grid = sim.instance.systems().getFirst().existing(LiquidGrid.class);
        return grid.place().cell;
    }

    private static void longer(TestContext ctx) {
        for (var space : VFXSpace.values()) {
            NodeModel[] liquid = new NodeModel[1];
            try (var sim = VfxSim.keeping(graph -> {
                var tank = VfxLiquidScenario.tank(graph, 16384, new Vector3f(-2, 0, -1), new Vector3f(2, 1, 1)).space(space.id());
                liquid[0] = VfxLiquidScenario.liquid(tank);
                graph.expose("size", RenderTypeGraphTypes.VEC3, new Vector3f(4, 3, 2), liquid[0], LiquidBlock.BOX_SIZE);
            }).step(STEP).at(new Matrix4f(), ORIGIN)) {
                var before = look(places(sim.run(1), new Matrix4f()));
                float usual = cell(sim);
                for (int i = 1; i <= 30; i++) {
                    sim.instance.set("size", new Vector3f(4 + 4 * i / 30f, 3, 2));
                    sim.run(STEP);
                }
                var drops = places(sim.run(5), new Matrix4f());
                var after = look(drops);
                ctx.log("%s: %.3f high, then %.3f, from %.2f to %.2f".formatted(space, before[1], after[1], after[3], after[6]));
                ctx.check(space + ": all there", drops.size() == 16384, 16384, drops.size());
                near(ctx, space + ": cells as large as before", usual, cell(sim), 0);
                ctx.check(space + ": it has run to both ends", after[3] < -3.9 && after[6] > 3.9, "-4..4", after[3] + ".." + after[6]);
                near(ctx, space + ": and is half as high", before[1] / 2, after[1], 0.06);
            }
        }
    }
}
