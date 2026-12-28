package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Smoke and fire in the world, for a look at them. */
@LDLRegisterClient(name = "vfx_smoke_views", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxSmokeViewsScenario implements UIScenario {
    private static final int HALF = 9;
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();

    @Override
    public void configure(ScenarioOptions options) {
        options.defaultTimeoutMs(20_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack", ctx -> {
                    LightTestConfig.selectShaderPack(null);
                    ctx.put("hideGui", ctx.mc().options.hideGui);
                    ctx.mc().options.hideGui = true;
                    for (var name : new String[]{"smoke", "burning_gas"}) VfxTest.save(name, VFXPresets.all().get(name).get());
                    VfxTest.graph("smoke_local", graph -> column(graph).space(VFXSpace.LOCAL.id()));
                })
                .server("build the site", sc -> {
                    ORIGIN.set(LightSite.claim(sc.player()).above(40));
                    build(sc.level(), false);
                    sc.level().setDayTime(4000);
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    look(sc.player(), 0, 2.2, -6, 0, 0);
                })
                .serverTicks(20)
                .timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null && !ctx.level().getBlockState(ORIGIN.get().offset(HALF, -1, HALF)).isAir());
        shot(s, "plume", "smoke", 1, 4, 8);
        shot(s, "fire", "burning_gas", 0.5, 2, 4);

        s.server("something in the way", sc -> {
            for (var pos : BlockPos.betweenClosed(ORIGIN.get().offset(-1, 2, -1), ORIGIN.get().offset(1, 2, 1))) set(sc.level(), pos, Blocks.BRICKS.defaultBlockState());
            for (var pos : BlockPos.betweenClosed(ORIGIN.get().offset(1, 0, -3), ORIGIN.get().offset(1, 2, -3))) set(sc.level(), pos, Blocks.OAK_FENCE.defaultBlockState());
        }).serverTicks(5);
        shot(s, "under_a_ceiling", "smoke", 6);

        s.server("night", sc -> {
            build(sc.level(), true);
            sc.level().setDayTime(18000);
        }).serverTicks(30);
        shot(s, "night_plume", "smoke", 6);
        shot(s, "night_fire", "burning_gas", 4);

        s.server("step inside", sc -> {
            sc.level().setDayTime(4000);
            look(sc.player(), 0.4, 0.3, -1.2, 0, -30);
        }).serverTicks(10);
        shot(s, "inside", "smoke", 5);
        s.server("step back", sc -> look(sc.player(), 0, 2.2, -6, 0, 0)).serverTicks(10);
        shot(s, "tilted", "smoke_local", object -> {
            object.transform().rotation(new Quaternionf().rotateZ((float) Math.toRadians(50)));
            object.transform().scale(new Vector3f(0.7f));
        }, 4);

        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> {
                    VfxTest.clean();
                    Boolean hidden = ctx.get("hideGui");
                    ctx.mc().options.hideGui = hidden != null && hidden;
                    LightTestConfig.restore();
                })
                .server("put the player back", sc -> {
                    for (var pos : BlockPos.betweenClosed(ORIGIN.get().offset(-HALF, -1, -HALF), ORIGIN.get().offset(HALF, 9, HALF))) {
                        set(sc.level(), pos, Blocks.AIR.defaultBlockState());
                    }
                    LightSite.release(sc.player());
                });
    }

    private static VfxGraphs column(VFXGraph graph) {
        var system = new VfxGraphs(graph, SmokeOutputContext.class).capacity(64).rate(20).start(SetAttributeBlock.Lifetime.class, 0.5f)
                .start(SetAttributeBlock.Velocity.class, new Vector3f(0, 1.5f, 0)).start(SetAttributeBlock.Color.class, new HDRColor(0.3f, 0.5f, 0.9f, 1, 1));
        VFXGraph.setInput(system.output, "radius", 0.35f);
        return system;
    }

    private static void set(net.minecraft.server.level.ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS);
    }

    private static void look(net.minecraft.server.level.ServerPlayer player, double x, double y, double z, float yaw, float pitch) {
        var origin = ORIGIN.get();
        player.teleportTo(player.serverLevel(), origin.getX() + 0.5 + x, origin.getY() + y - 1.62, origin.getZ() + 0.5 + z, yaw, pitch);
    }

    private static void build(net.minecraft.server.level.ServerLevel level, boolean lamp) {
        var origin = ORIGIN.get();
        for (var pos : BlockPos.betweenClosed(origin.offset(-HALF, -1, -HALF), origin.offset(HALF, 9, HALF))) {
            var at = pos.subtract(origin);
            boolean even = (at.getX() + at.getY() + at.getZ() & 1) == 0;
            set(level, pos, (at.getY() < 0 || at.getZ() > HALF - 2 ? even ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.GRAY_CONCRETE : Blocks.AIR).defaultBlockState());
        }
        if (lamp) level.setBlock(origin.offset(-3, 0, 1), Blocks.GLOWSTONE.defaultBlockState(), Block.UPDATE_ALL);
    }

    private static void shot(ScenarioBuilder s, String name, String graph, double... moments) {
        shot(s, name, graph, object -> { }, moments);
    }

    private static void shot(ScenarioBuilder s, String name, String graph, Consumer<FXObject> with, double... moments) {
        s.step(name, ctx -> {
            VfxTest.stop();
            var emitter = VfxTest.emitter(VfxTest.path(graph));
            with.accept(emitter);
            VfxTest.play(ctx, ORIGIN.get(), emitter);
        });
        for (double moment : moments) {
            s.waitUntil(name + " at " + moment, ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                    .screenshot(moments.length == 1 ? name : name + "_" + moment);
        }
        s.step("what is in it", ctx -> check(ctx, name));
    }

    private static void check(TestContext ctx, String name) {
        var instance = VfxTest.playing().instance();
        var system = instance.systems().getFirst();
        var grid = system.smoke(system.program().system().outputs().getFirst());
        ctx.check(name + ": there is a grid", grid != null);
        if (grid == null) return;
        var smoke = new VfxSmokeScenario.Cells(grid.smoke());
        var flow = new VfxSmokeScenario.Cells(grid.flow());
        ctx.log("%s: %d x %d x %d cells, densest %.2f, hottest %.2f, fastest %.2f, box %s".formatted(name, grid.width, grid.height, grid.depth,
                smoke.max(3), flow.max(3), flow.max(1), grid.box(instance.latestPose())));
        ctx.check(name + ": numbers all over", smoke.allFinite() && flow.allFinite());
        ctx.check(name + ": something to see", smoke.max(3) > 0.1, "> 0.1", smoke.max(3));
    }
}
