package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.EntityEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Presets made after what others did with Niagara, each in a place like the one it was shown in. */
@LDLRegisterClient(name = "vfx_targets", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxTargetsScenario implements UIScenario {
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    /** {@code -Dphoton.vfx.targets=anemones,curtain} for some of them alone. */
    private static final String WANTED = "photon.vfx.targets";
    private static final int WIDE = 14, LONG = 30, HIGH = 14;

    @Override
    public void define(ScenarioBuilder s) {
        var pack = System.getProperty("photon.vfx.pack", "");
        s.step("shader pack " + pack, ctx -> LightTestConfig.selectShaderPack(pack.isEmpty() ? null : pack)).ticks(pack.isEmpty() ? 0 : 100);
        var wanted = List.of(System.getProperty(WANTED, "").split(","));
        Map.<String, Consumer<ScenarioBuilder>>of("stones", VfxTargetsScenario::stones, "lightning", VfxTargetsScenario::lightning, "missiles", VfxTargetsScenario::missiles, "lidar", VfxTargetsScenario::lidar,
                "anemones", VfxTargetsScenario::anemones, "curtain", VfxTargetsScenario::curtain,
                "gommage", VfxTargetsScenario::gommage, "teleport", VfxTargetsScenario::teleport, "afterimage", VfxTargetsScenario::afterimage).forEach((name, scene) -> {
            if (wanted.contains("") || wanted.contains(name)) scene.accept(s);
        });
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> {
                    VfxTest.clean();
                    LightTestConfig.restore();
                })
                .server("put the player back", sc -> {
                    clear(sc.level());
                    LightSite.release(sc.player());
                });
    }

    // ---- places ------------------------------------------------------------------------------

    private static void clear(ServerLevel level) {
        var origin = ORIGIN.get();
        for (var entity : level.getEntitiesOfClass(Entity.class, new AABB(origin).inflate(48), entity -> !(entity instanceof ServerPlayer))) entity.discard();
        for (var pos : BlockPos.betweenClosed(origin.offset(-WIDE, -1, -LONG), origin.offset(WIDE, HIGH, LONG))) set(level, pos, Blocks.AIR.defaultBlockState());
    }

    private static void set(ServerLevel level, BlockPos pos, BlockState state) {
        if (level.getBlockState(pos) != state) level.setBlock(pos, state, Block.UPDATE_CLIENTS);
    }

    private static void look(ServerPlayer player, Vec3 from, Vec3 at) {
        var way = at.subtract(from);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(player.serverLevel(), from.x, from.y - player.getEyeHeight(), from.z,
                (float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))));
    }

    private static Vec3 at(double x, double y, double z) {
        return Vec3.atBottomCenterOf(ORIGIN.get()).add(x, y, z);
    }

    private static void stand(ServerLevel level, EntityType<? extends Mob> type, double x, double z, float turn) {
        var mob = type.create(level);
        if (mob == null) return;
        var at = at(x, 0, z);
        mob.moveTo(at.x, at.y, at.z, turn, 0);
        mob.setYHeadRot(turn);
        mob.setYBodyRot(turn);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
    }

    private static void build(ScenarioBuilder s, String name, Consumer<ServerLevel> build, Vec3 from, Vec3 to) {
        s.server(name, sc -> {
            ORIGIN.set(LightSite.claim(sc.player()).above(40));
            clear(sc.level());
            sc.level().setDayTime(18000);
            build.accept(sc.level());
            look(sc.player(), at(from.x, from.y, from.z), at(to.x, to.y, to.z));
        }).serverTicks(30).ticks(20).timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null
                && !ctx.level().getBlockState(ORIGIN.get().offset(0, -1, 0)).isAir());
    }

    // ---- 08 ----------------------------------------------------------------------------------

    private static void missiles(ScenarioBuilder s) {
        build(s, "an empty stage", level -> {
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), ((x >> 1) + (z >> 1) & 1) == 0 ? Blocks.GRAY_CONCRETE.defaultBlockState() : Blocks.CYAN_TERRACOTTA.defaultBlockState());
            }
            for (int x = -8; x <= 8; x += 8) for (int z = -8; z <= 8; z += 8) {
                set(level, ORIGIN.get().offset(x, 9, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 13));
            }
            set(level, ORIGIN.get().above(), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 11));
            stand(level, EntityType.VILLAGER, 0.3, 0.2, 200);
        }, new Vec3(0, 1.7, 11), new Vec3(0, 3.6, 0));
        builds(s, "missile_swarm");
        s.step("play the missiles", ctx -> {
            VfxTest.glError();
            VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath("missile_swarm")));
        });
        for (var moment : new float[]{0.7f, 1f, 1.3f, 1.7f, 2.2f, 3f, 4.5f}) {
            s.waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                    .screenshot("missiles_%03.1f".formatted(moment));
        }
        s.step("stop", ctx -> VfxTest.stop());
    }

    private static void builds(ScenarioBuilder s, String name) {
        s.step(name + " builds", ctx -> {
            long start = System.nanoTime();
            var problems = VFXPrograms.get(BuiltinResourceProvider.TYPE.createFullPath(name)).program().problems();
            ctx.check(name + " builds", problems.isEmpty(), List.of(), problems);
            ctx.log(name + " took " + (System.nanoTime() - start) / 1_000_000 + " ms to build");
        }).timeoutMs(60_000);
    }

    // ---- 34 ----------------------------------------------------------------------------------

    private static void walk(ServerLevel level, double x, double z) {
        level.getEntitiesOfClass(Mob.class, new AABB(ORIGIN.get()).inflate(48)).forEach(mob -> {
            var at = at(x, 0, z);
            mob.moveTo(at.x, at.y, at.z, mob.getYRot(), 0);
        });
    }

    private static void hall(ServerLevel level, int half, int high, BlockState wall) {
        for (int x = -half; x <= half; x++) for (int z = -half; z <= half; z++) {
            set(level, ORIGIN.get().offset(x, -1, z), wall);
            set(level, ORIGIN.get().offset(x, high, z), wall);
        }
        for (int i = -half; i <= half; i++) for (int y = 0; y < high; y++) {
            for (var pos : new BlockPos[]{new BlockPos(i, y, -half), new BlockPos(-half, y, i), new BlockPos(half, y, i)}) set(level, ORIGIN.get().offset(pos), wall);
        }
        for (int x = -half; x <= half; x += 4) for (int z = -half; z <= half; z += 4) {
            set(level, ORIGIN.get().offset(x, high - 1, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 6));
        }
    }

    /** Someone walks through from one side to the other. */
    private static void crossed(ScenarioBuilder s, String name, double from, double to, double z) {
        s.ticks(60).screenshot(name + "_rests");
        for (int i = 0; i <= 12; i++) {
            double x = from + (to - from) * i / 12;
            s.server("walk", sc -> walk(sc.level(), x, z)).ticks(4);
            if (i % 3 == 2) s.screenshot(name + "_walk" + i);
        }
        s.ticks(30).screenshot(name + "_after");
        s.step("stop", ctx -> VfxTest.stop());
    }

    private static void anemones(ScenarioBuilder s) {
        build(s, "a dark hall", level -> {
            hall(level, 7, 6, Blocks.BLACK_CONCRETE.defaultBlockState());
            set(level, ORIGIN.get().offset(0, 2, 2), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 13));
            stand(level, EntityType.VILLAGER, -4, 0, 90);
        }, new Vec3(0.2, 1.6, 3.3), new Vec3(-0.1, 0.7, 0));
        builds(s, "anemones");
        s.step("play them", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath("anemones"))));
        crossed(s, "anemones", -3, 3, -0.2);
    }

    private static void curtain(ScenarioBuilder s) {
        build(s, "a darker one", level -> {
            hall(level, 7, 4, Blocks.BLACK_CONCRETE.defaultBlockState());
            stand(level, EntityType.VILLAGER, 0, -4, 0);
        }, new Vec3(0.4, 1.5, 4.3), new Vec3(0, 1.9, 0));
        builds(s, "strand_curtain");
        s.step("play it", ctx -> VfxTest.play(ctx, ORIGIN.get().above(3), VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath("strand_curtain"))));
        s.ticks(60).screenshot("curtain_rests");
        for (int i = 0; i <= 12; i++) {
            double z = -3 + i * 0.5;
            s.server("walk", sc -> walk(sc.level(), Math.sin(z) * 0.8, z)).ticks(4);
            if (i % 3 == 0) s.screenshot("curtain_walk%02d".formatted(i));
        }
        s.ticks(30).screenshot("curtain_after").step("stop", ctx -> VfxTest.stop());
    }

    // ---- 33 ----------------------------------------------------------------------------------

    private static void stones(ScenarioBuilder s) {
        build(s, "a dark floor", level -> {
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) set(level, ORIGIN.get().offset(x, -1, z), Blocks.BLACK_CONCRETE.defaultBlockState());
            for (int x = -9; x <= 9; x += 6) for (int z = -9; z <= 9; z += 6) {
                set(level, ORIGIN.get().offset(x, 5, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15));
            }
        }, new Vec3(0, 11, 0.05), new Vec3(0, 0, 0));
        builds(s, "stone_patterns");
        s.step("play them", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath("stone_patterns"))));
        // the later patterns only for one who asks for this scene
        for (var moment : System.getProperty(WANTED, "").isEmpty() ? new float[]{1f, 3f, 8.8f, 10.5f} : new float[]{1f, 3f, 8.8f, 10.5f, 17.8f, 26.8f, 35.8f}) {
            s.timeoutMs(20_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                    .screenshot("stones_%04.1f".formatted(moment));
            if (moment == 8.8f) {
                s.server("look closely", sc -> look(sc.player(), at(2.2, 1.75, 2.2), at(0.9, 0, 0.5))).ticks(6).screenshot("stones_close");
                s.server("look down again", sc -> look(sc.player(), at(0, 11, 0.05), at(0, 0, 0)));
            }
        }
        s.step("stop", ctx -> VfxTest.stop());
    }

    // ---- 35 ----------------------------------------------------------------------------------

    private static void lightning(ScenarioBuilder s) {
        stage(s, EntityType.WANDERING_TRADER, 2, new Vec3(-3.5, 5.5, 7.5), new Vec3(1, 0.4, 0));
        s.server("more of them", sc -> {
            stand(sc.level(), EntityType.VILLAGER, 3.4, 2.6, 130);
            stand(sc.level(), EntityType.HORSE, 6.4, -2.4, 60);
            stand(sc.level(), EntityType.VILLAGER, 1.8, -4.6, -30);
        });
        builds(s, "chain_lightning");
        s.step("cast it", ctx -> VfxTest.play(ctx, ORIGIN.get().offset(-4, 1, 1), VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath("chain_lightning"))));
        for (var moment : new float[]{0.16f, 0.3f, 0.6f, 1f, 1.35f, 1.8f}) {
            s.waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                    .screenshot("lightning_%04.2f".formatted(moment));
        }
        s.server("look closely", sc -> look(sc.player(), at(4.2, 2, 6.2), at(2.8, 0.9, 2))).waitUntil("the next one", ctx -> VfxTest.playing().instance().clock() >= 3.2f)
                .screenshot("lightning_close");
        s.step("stop", ctx -> VfxTest.stop());
    }

    // ---- 26, 27, 28 --------------------------------------------------------------------------

    private static void stage(ScenarioBuilder s, EntityType<? extends Mob> type, int light, Vec3 from, Vec3 to) {
        build(s, "a stage", level -> {
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), ((x + z & 1) == 0 ? Blocks.POLISHED_DEEPSLATE : Blocks.DEEPSLATE_TILES).defaultBlockState());
                if (x == -WIDE || z == -WIDE) for (int y = 0; y < 6; y++) set(level, ORIGIN.get().offset(x, y, z), Blocks.DEEPSLATE_BRICKS.defaultBlockState());
            }
            for (int x = -9; x <= 9; x += 6) for (int z = -9; z <= 9; z += 6) {
                set(level, ORIGIN.get().offset(x, 4, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, light));
            }
            stand(level, type, 0, 0, 20);
        }, from, to);
        s.waitUntil("someone is there", ctx -> someone(ctx) != null);
    }

    private static Entity someone(TestContext ctx) {
        return ctx.level().getEntities(null, new AABB(ORIGIN.get()).inflate(48)).stream().filter(Mob.class::isInstance).findFirst().orElse(null);
    }

    private static void playOn(ScenarioBuilder s, String name) {
        s.step("play " + name, ctx -> {
            var fx = new FX();
            fx.getFxData().objects().add(VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath(name)));
            var executor = new EntityEffectExecutor(fx, ctx.level(), someone(ctx), EntityEffectExecutor.AutoRotate.NONE);
            executor.start();
            ctx.put("effect", executor);
        });
    }

    private static VFXInstance instance(TestContext ctx) {
        return ctx.<EntityEffectExecutor>get("effect").getRuntime().getObjects().values().stream()
                .filter(VFXEmitter.class::isInstance).map(VFXEmitter.class::cast).findFirst().orElseThrow().instance();
    }

    private static void moments(ScenarioBuilder s, String name, float... moments) {
        for (var moment : moments) {
            s.waitUntil(moment + " s into it", ctx -> instance(ctx) != null && instance(ctx).clock() >= moment).screenshot(name + "_%03.1f".formatted(moment));
        }
    }

    private static void stopIt(ScenarioBuilder s) {
        s.step("stop it", ctx -> ctx.<EntityEffectExecutor>get("effect").getRuntime().destroy(true)).ticks(3);
    }

    private static void gommage(ScenarioBuilder s) {
        stage(s, EntityType.VILLAGER, 15, new Vec3(-0.9, 1.5, 2.7), new Vec3(0.7, 1.45, 0));
        builds(s, "gommage");
        s.screenshot("gommage_before");
        playOn(s, "gommage");
        moments(s, "gommage", 0.3f, 1f, 1.8f, 2.6f, 3.4f, 4.2f, 5.2f, 6.5f);
        stopIt(s);
    }

    private static void teleport(ScenarioBuilder s) {
        stage(s, EntityType.WANDERING_TRADER, 12, new Vec3(-0.8, 1.7, 3.8), new Vec3(0.1, 1.5, 0));
        builds(s, "teleport_out");
        builds(s, "teleport_in");
        playOn(s, "teleport_out");
        moments(s, "teleport_out", 0.2f, 0.5f, 0.8f, 1.1f, 1.4f, 1.8f);
        stopIt(s);
        playOn(s, "teleport_in");
        moments(s, "teleport_in", 0.2f, 0.5f, 0.8f, 1.1f, 1.4f, 1.8f);
        stopIt(s);
    }

    private static void afterimage(ScenarioBuilder s) {
        stage(s, EntityType.HORSE, 11, new Vec3(0, 2.2, 5.6), new Vec3(0, 0.9, 0));
        builds(s, "afterimage");
        playOn(s, "afterimage");
        for (int i = 0; i <= 48; i++) {
            double turn = i * 0.13;
            s.server("run", sc -> sc.level().getEntitiesOfClass(Mob.class, new AABB(ORIGIN.get()).inflate(48)).forEach(mob -> {
                var at = at(Math.sin(turn) * 4, 0, Math.cos(turn * 2) * 1.5);
                var way = at.subtract(mob.position());
                float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z));
                mob.moveTo(at.x, at.y, at.z, yaw, 0);
                mob.setYHeadRot(yaw);
                mob.setYBodyRot(yaw);
            })).ticks(1);
            if (i % 8 == 7) s.screenshot("afterimage_%02d".formatted(i));
        }
        stopIt(s);
    }

    // ---- 42 ----------------------------------------------------------------------------------

    private static void house(ServerLevel level, int side, int from, int to, int high, BlockState wall) {
        for (int z = from; z <= to; z++) for (int y = 0; y < high; y++) {
            boolean pillar = z == from || z == to;
            boolean window = !pillar && (z - from) % 3 != 0 && y % 4 >= 1 && y % 4 <= 2;
            var front = ORIGIN.get().offset(side * 7, y, z);
            set(level, front, window ? ((z * 7 + y * 3 + from) % 5 == 0 ? Blocks.SHROOMLIGHT : Blocks.BLACK_STAINED_GLASS).defaultBlockState() : wall);
            if (window) set(level, front.offset(side, 0, 0), Blocks.BLACK_CONCRETE.defaultBlockState());
            else if (pillar) set(level, front.offset(-side, 0, 0), wall);
        }
        for (int z = from; z <= to; z++) {
            set(level, ORIGIN.get().offset(side * 6, high, z), Blocks.STONE_BRICK_SLAB.defaultBlockState());
            set(level, ORIGIN.get().offset(side * 7, high, z), Blocks.STONE_BRICKS.defaultBlockState());
        }
    }

    private static void car(ServerLevel level, int x, int z, BlockState paint) {
        for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) {
            set(level, ORIGIN.get().offset(x + j, 0, z + i), paint);
            if (i == 1 || i == 2) set(level, ORIGIN.get().offset(x + j, 1, z + i), Blocks.TINTED_GLASS.defaultBlockState());
        }
    }

    private static void street(ServerLevel level) {
        for (int x = -8; x <= 8; x++) for (int z = -LONG; z <= LONG; z++) {
            set(level, ORIGIN.get().offset(x, -1, z), (Math.abs(x) <= 4 ? Blocks.GRAY_CONCRETE : Blocks.STONE_BRICKS).defaultBlockState());
        }
        var walls = List.of(Blocks.BRICKS, Blocks.TERRACOTTA, Blocks.MUD_BRICKS, Blocks.GRANITE);
        for (int side = -1; side <= 1; side += 2) for (int i = 0; i < 7; i++) {
            int from = -LONG + i * 9;
            house(level, side, from, Math.min(from + 7, LONG), 8 + (i * 5 + side * 2 + 7) % 5, walls.get((i + side + 1) % 4).defaultBlockState());
        }
        for (int z = -24; z <= 24; z += 12) for (int side = -1; side <= 1; side += 2) {
            for (int y = 0; y < 4; y++) set(level, ORIGIN.get().offset(side * 5, y, z), Blocks.DARK_OAK_FENCE.defaultBlockState());
            set(level, ORIGIN.get().offset(side * 5, 4, z), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false));
        }
        car(level, 3, 4, Blocks.YELLOW_CONCRETE.defaultBlockState());
        car(level, -4, -4, Blocks.WHITE_CONCRETE.defaultBlockState());
        car(level, -4, 12, Blocks.RED_CONCRETE.defaultBlockState());
        stand(level, EntityType.VILLAGER, 3.2, 0, 90);
        stand(level, EntityType.IRON_GOLEM, -2.6, 6, 220);
        stand(level, EntityType.HORSE, 2.4, 10, 30);
        for (int z = -LONG; z <= LONG; z++) set(level, ORIGIN.get().offset(0, 0, z), Blocks.RAIL.defaultBlockState());
        var cart = EntityType.MINECART.create(level);
        if (cart == null) return;
        var start = at(0, 0.1, -16);
        cart.moveTo(start.x, start.y, start.z, 0, 0);
        level.addFreshEntity(cart);
    }

    private static Entity cart(TestContext ctx) {
        return ctx.level().getEntities(null, new AABB(ORIGIN.get()).inflate(48)).stream()
                .filter(entity -> entity.getType() == EntityType.MINECART).findFirst().orElse(null);
    }

    private static void drive(ServerLevel level, double speed) {
        level.getEntitiesOfClass(Entity.class, new AABB(ORIGIN.get()).inflate(48), entity -> entity.getType() == EntityType.MINECART)
                .forEach(cart -> cart.setDeltaMovement(0, 0, speed));
    }

    private static void lidar(ScenarioBuilder s) {
        build(s, "a street at night", VfxTargetsScenario::street, new Vec3(2.2, 4.2, -25), new Vec3(0, 0.8, -8));
        builds(s, "lidar");
        s.waitUntil("there is a cart", ctx -> cart(ctx) != null).step("play the scanner", ctx -> {
            var fx = new FX();
            fx.getFxData().objects().add(VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath("lidar")));
            var executor = new EntityEffectExecutor(fx, ctx.level(), cart(ctx), EntityEffectExecutor.AutoRotate.NONE);
            executor.start();
            ctx.put("scanner", executor);
        });
        s.ticks(12).screenshot("lidar_begins").ticks(40).screenshot("lidar_behind");
        for (int i = 0; i < 6; i++) s.server("drive on", sc -> drive(sc.level(), 0.35)).ticks(12);
        s.screenshot("lidar_drives");
        s.server("look down on it", sc -> look(sc.player(), at(0.5, 24, -6), at(0, 0, 3))).ticks(10).screenshot("lidar_above");
        s.server("look along the street", sc -> look(sc.player(), at(-1.5, 1.8, 17), at(0.6, 2.4, 0))).ticks(10).screenshot("lidar_ahead");
        s.server("look at the creatures", sc -> look(sc.player(), at(1.2, 2.2, 1.5), at(-1, 1.2, 8))).ticks(6).screenshot("lidar_creatures");
        s.step("stop it", ctx -> ctx.<EntityEffectExecutor>get("scanner").getRuntime().destroy(true)).ticks(3);
    }
}
