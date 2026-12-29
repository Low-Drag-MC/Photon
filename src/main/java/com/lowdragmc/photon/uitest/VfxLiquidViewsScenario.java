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
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LiquidOutputContext;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Liquids and loose stuff in the world, for a look at them. */
@LDLRegisterClient(name = "vfx_liquid_views", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxLiquidViewsScenario implements UIScenario {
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
                    VfxTest.graph("water", graph -> pool(graph, LiquidBlock.LIQUID));
                    VfxTest.graph("water_half", graph -> VFXGraph.setOption(pool(graph, LiquidBlock.LIQUID).output, LiquidOutputContext.HALF, true));
                    VfxTest.graph("sand", graph -> {
                        var sand = pool(graph, LiquidBlock.SAND).start(SetAttributeBlock.Color.class, new HDRColor(0.86f, 0.73f, 0.5f, 1, 1));
                        VFXGraph.setOption(sand.output, LiquidOutputContext.KIND, LiquidOutputContext.GRAINS);
                    });
                    VfxTest.graph("lava", graph -> {
                        var lava = pool(graph, LiquidBlock.LIQUID).start(SetAttributeBlock.Color.class, new HDRColor(1, 0.35f, 0.06f, 1, 1.6f));
                        VFXGraph.setOption(lava.output, LiquidOutputContext.MURK, 8f);
                        VFXGraph.setInput(lava.output, "glow", 0.7f);
                    });
                    for (int thousands : new int[]{100, 300}) {
                        VfxTest.graph("water_" + thousands, graph -> pool(graph, LiquidBlock.LIQUID, thousands * 1000, thousands == 100 ? 3 : 5));
                        VfxTest.graph("water_half_" + thousands, graph -> VFXGraph.setOption(pool(graph, LiquidBlock.LIQUID, thousands * 1000, thousands == 100 ? 3 : 5).output, LiquidOutputContext.HALF, true));
                    }
                    VfxTest.graph("water_local", graph -> pool(graph, LiquidBlock.LIQUID).space(VFXSpace.LOCAL.id()));
                })
                .server("build the site", sc -> {
                    ORIGIN.set(LightSite.claim(sc.player()).above(40));
                    build(sc.level(), true, false);
                    sc.level().setDayTime(4000);
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    look(sc.player(), 1, 4, -6.5, 8, 28);
                })
                .serverTicks(20)
                .timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null && !ctx.level().getBlockState(ORIGIN.get().offset(HALF, -1, HALF)).isAir());
        shot(s, "dam", "water", 0.35, 0.8, 1.5, 3, 7);
        shot(s, "half", "water_half", 1.5);
        shot(s, "local", "water_local", 1.5);
        s.server("close to it", sc -> look(sc.player(), 1.2, 1.9, -3.2, 20, 24)).serverTicks(5);
        shot(s, "close", "water", 1.2, 7);
        shot(s, "sand_close", "sand", 1.2, 3);
        s.server("back again", sc -> look(sc.player(), 1, 4, -6.5, 8, 28)).serverTicks(5);
        shot(s, "sand", "sand", 0.5, 3);
        shot(s, "lava", "lava", 1);
        s.server("night", sc -> {
            build(sc.level(), true, true);
            sc.level().setDayTime(18000);
        }).serverTicks(30);
        shot(s, "night", "water", 1.5);
        shot(s, "night_lava", "lava", 1.5);

        s.server("day", sc -> {
            build(sc.level(), true, false);
            sc.level().setDayTime(4000);
        }).serverTicks(20);
        for (var name : new String[]{"water", "water_100", "water_half_100", "water_300", "water_half_300"}) cost(s, name);

        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> {
                    VfxTest.clean();
                    Boolean hidden = ctx.get("hideGui");
                    ctx.mc().options.hideGui = hidden != null && hidden;
                    LightTestConfig.restore();
                })
                .server("put the player back", sc -> {
                    build(sc.level(), false, false);
                    LightSite.release(sc.player());
                });
    }

    private static void cost(ScenarioBuilder s, String name) {
        s.step(name + " runs", ctx -> {
            VfxTest.stop();
            VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VfxTest.path(name)));
        }).waitUntil(name + " is there", ctx -> VfxTest.playing().instance() != null && !VfxTest.playing().instance().systems().isEmpty());
        s.step(name + " is measured", ctx -> VfxTest.playing().instance().setMeasured(true))
                .waitUntil(name + " ran for a while", ctx -> VfxTest.playing().instance().clock() > 2.5)
                .step(name + " costs", ctx -> {
                    var system = VfxTest.playing().instance().systems().getFirst();
                    ctx.log("cost of %s: %.2f ms to move and %.2f ms to draw %d drops at %d frames a second".formatted(name, system.meter().simulation(),
                            system.meter().drawing(), system.alive(), ctx.mc().getFps()));
                }).screenshot("cost_" + name);
    }

    /** A block of it that falls apart in the basin. */
    private static VfxGraphs pool(VFXGraph graph, String material) {
        return pool(graph, material, 49152, 2);
    }

    private static VfxGraphs pool(VFXGraph graph, String material, int count, float height) {
        var system = new VfxGraphs(graph, LiquidOutputContext.class).capacity(count).burst(count).space(VFXSpace.WORLD.id())
                .start(SetAttributeBlock.Lifetime.class, 1000f)
                .startBetween(SetAttributeBlock.Position.class, new Vector3f(-3, 0, -2), new Vector3f(count > 200_000 ? 1 : -1.5f, height, 2));
        VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -9.81f, 0));
        var liquid = system.each(LiquidBlock.class);
        VFXGraph.setOption(liquid, LiquidBlock.MATERIAL, material);
        VFXGraph.setOption(liquid, LiquidBlock.BOX_SIZE, new Vector3f(8, 3 + height / 2, 6));
        VFXGraph.setOption(liquid, LiquidBlock.BOX_CENTER, new Vector3f(0, 1.5f, 0));
        VFXGraph.setOption(liquid, LiquidBlock.RESOLUTION, 64);
        return system;
    }

    private static void set(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS);
    }

    private static void look(ServerPlayer player, double x, double y, double z, float yaw, float pitch) {
        var origin = ORIGIN.get();
        player.teleportTo(player.serverLevel(), origin.getX() + 0.5 + x, origin.getY() + y - 1.62, origin.getZ() + 0.5 + z, yaw, pitch);
    }

    private static void build(ServerLevel level, boolean there, boolean lamp) {
        var origin = ORIGIN.get();
        for (var pos : BlockPos.betweenClosed(origin.offset(-HALF, -1, -HALF), origin.offset(HALF, 9, HALF))) {
            var at = pos.subtract(origin);
            boolean even = (at.getX() + at.getY() + at.getZ() & 1) == 0;
            boolean rim = at.getY() == 0 && Math.max(Math.abs(at.getX()) - 4, Math.abs(at.getZ()) - 3) == 0 && Math.abs(at.getX()) <= 4 && Math.abs(at.getZ()) <= 3;
            var state = !there ? Blocks.AIR : at.getY() < 0 || at.getZ() > HALF - 2 ? even ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.GRAY_CONCRETE
                    : rim ? Blocks.STONE_BRICKS : at.getX() == 1 && at.getZ() == 1 && at.getY() < 2 ? Blocks.OAK_LOG : Blocks.AIR;
            set(level, pos, state.defaultBlockState());
        }
        if (lamp) level.setBlock(origin.offset(-2, 0, 4), Blocks.GLOWSTONE.defaultBlockState(), Block.UPDATE_ALL);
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
        s.step(name + " is drawn", ctx -> check(ctx, name));
    }

    private static void check(TestContext ctx, String name) {
        var emitter = VfxTest.playing();
        ctx.check(name + ": it has a surface", emitter.liquids().size() == 1 && emitter.liquids().getFirst().drops() != null);
        ctx.log(name + ": " + emitter.instance().systems().getFirst().alive() + " drops, around " + emitter.getCullBox(1));
    }
}
