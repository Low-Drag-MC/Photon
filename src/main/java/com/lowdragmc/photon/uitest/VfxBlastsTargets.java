package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Rotations;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxTargetsScenario.HIGH;
import static com.lowdragmc.photon.uitest.VfxTargetsScenario.LONG;
import static com.lowdragmc.photon.uitest.VfxTargetsScenario.ORIGIN;
import static com.lowdragmc.photon.uitest.VfxTargetsScenario.build;
import static com.lowdragmc.photon.uitest.VfxTargetsScenario.builds;
import static com.lowdragmc.photon.uitest.VfxTargetsScenario.film;
import static com.lowdragmc.photon.uitest.VfxTargetsScenario.set;
import static com.lowdragmc.photon.uitest.VfxTargetsScenario.stand;

/** The scenes of {@link VfxTargetsScenario} for explosions and smoke. */
final class VfxBlastsTargets {
    private VfxBlastsTargets() {
    }

    static void put(Map<String, Consumer<ScenarioBuilder>> scenes) {
        scenes.put("meteor", VfxBlastsTargets::meteor);
        scenes.put("blasts", VfxBlastsTargets::blasts);
        scenes.put("portal", VfxBlastsTargets::portal);
        scenes.put("tactical", VfxBlastsTargets::tactical);
        scenes.put("rooms", VfxBlastsTargets::rooms);
        scenes.put("reactive", VfxBlastsTargets::reactive);
        scenes.put("laser", VfxBlastsTargets::laser);
        scenes.put("storm", VfxBlastsTargets::storm);
    }

    private static void play(ScenarioBuilder s, String name) {
        play(s, name, Map.of());
    }

    private static void play(ScenarioBuilder s, String name, Map<String, Object> parameters) {
        s.step("play " + name, ctx -> {
            VfxTest.glError();
            var emitter = VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath(name));
            parameters.forEach(emitter.getConfig().getVariables()::put);
            VfxTest.play(ctx, ORIGIN.get(), emitter);
        });
    }

    private static void shots(ScenarioBuilder s, String name, float... moments) {
        for (var moment : moments) {
            s.timeoutMs(20_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                    .screenshot(name + "_%05.2f".formatted(moment));
        }
    }

    // ---- 07 ----------------------------------------------------------------------------------

    private static void meteor(ScenarioBuilder s) {
        build(s, "a stony field at night", level -> {
            var luck = new Random(7);
            var ground = List.of(Blocks.COARSE_DIRT, Blocks.GRAVEL, Blocks.COBBLED_DEEPSLATE, Blocks.COARSE_DIRT, Blocks.TUFF, Blocks.ROOTED_DIRT);
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), ground.get(luck.nextInt(ground.size())).defaultBlockState());
                if (Math.hypot(x, z) > 5 && luck.nextInt(60) == 0) set(level, ORIGIN.get().offset(x, 0, z), Blocks.COBBLED_DEEPSLATE_SLAB.defaultBlockState());
            }
            for (int y = 0; y < 7; y++) set(level, ORIGIN.get().offset(5, y, -13), Blocks.DARK_OAK_LOG.defaultBlockState());
            for (int x = -3; x <= 3; x++) for (int y = 4; y <= 10; y++) for (int z = -3; z <= 3; z++) {
                if (x * x + z * z + (y - 7) * (y - 7) < 8 + luck.nextInt(6)) set(level, ORIGIN.get().offset(5 + x, y, -13 + z), Blocks.DARK_OAK_LEAVES.defaultBlockState());
            }
            stand(level, EntityType.VILLAGER, -2.6, 7.2, 180);
            stand(level, EntityType.WANDERING_TRADER, -1.4, 7.5, 185);
        }, new Vec3(-1.4, 1.9, 13), new Vec3(-1.8, 3.8, 0));
        builds(s, "meteor_impact");
        film(s, "meteor", t -> {
            play(t, "meteor_impact");
            shots(t, "meteor", 0.6f, 1.1f, 1.25f, 1.35f, 1.5f, 1.7f, 1.9f, 2.2f, 2.6f, 3.2f, 4f, 5f, 6.5f, 8f, 10f, 13f);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 10 ----------------------------------------------------------------------------------

    private static void blasts(ScenarioBuilder s) {
        build(s, "a wide floor at dusk", level -> {
            level.setDayTime(12300);
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) set(level, ORIGIN.get().offset(x, -1, z), Blocks.LIGHT_BLUE_TERRACOTTA.defaultBlockState());
            stand(level, EntityType.VILLAGER, -0.5, 4.6, 160);
        }, new Vec3(0, 5, 9.5), new Vec3(0, 0.9, 0));
        builds(s, "cartoon_blasts");
        film(s, "blasts", t -> {
            play(t, "cartoon_blasts");
            shots(t, "blasts", 0.4f, 0.5f, 0.75f, 0.9f, 1.2f, 1.6f, 1.9f, 2.4f, 3f, 3.3f, 3.6f, 4.6f, 6f, 6.6f, 7.2f, 8f);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 13 ----------------------------------------------------------------------------------

    /** A hollow with rough walls, that deep to each side and that high. */
    private static void cave(ServerLevel level, int wide, int deep, int high, long seed, List<Block> stones) {
        var luck = new Random(seed);
        for (int x = -wide - 3; x <= wide + 3; x++) for (int z = -deep - 3; z <= deep + 3; z++) for (int y = -1; y <= high + 2 && y <= HIGH; y++) {
            double rough = 1.3 * Math.sin(x * 0.7 + y * 0.9) * Math.cos(z * 0.6 - y * 0.5) + 0.8 * Math.sin(x * 1.9 + z * 1.3 + y * 1.7);
            double out = Math.max(Math.max(Math.abs(x) - wide, Math.abs(z) - deep), y - high + Math.hypot(x, z) * 0.12);
            boolean solid = y < 0 || out + rough * 0.6 > 0;
            if (solid && out < 3) set(level, ORIGIN.get().offset(x, y, z), stones.get(luck.nextInt(stones.size())).defaultBlockState());
        }
    }

    private static void portal(ScenarioBuilder s) {
        build(s, "a dark cave", level -> {
            cave(level, 9, 7, 7, 3, List.of(Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE, Blocks.DEEPSLATE, Blocks.TUFF));
            var luck = new Random(5);
            for (int i = 0; i < 26; i++) {
                int x = luck.nextInt(15) - 7, z = luck.nextInt(11) - 5;
                if ((Math.abs(x) > 2 || Math.abs(z) > 1) && !(z > 1 && Math.abs(x) < 4)) set(level, ORIGIN.get().offset(x, 0, z), Blocks.COBBLED_DEEPSLATE_SLAB.defaultBlockState());
            }
        }, new Vec3(-0.4, 1.9, 5.6), new Vec3(1, 1.9, 0));
        builds(s, "smoke_portal");
        film(s, "portal", t -> {
            play(t, "smoke_portal");
            shots(t, "portal", 0.4f, 0.8f, 1.4f, 2.2f, 3f, 4f, 5f, 6f);
            t.server("from the side", sc -> VfxTargetsScenario.look(sc.player(), VfxTargetsScenario.at(-3.4, 1.5, 4), VfxTargetsScenario.at(0.8, 1.7, 0)));
            shots(t, "portal", 7f, 8f);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 09 ----------------------------------------------------------------------------------

    /** Draws with the laser as somebody with it in the hand would, and looks where it goes. */
    private static final class Gunner {
        private static final Consumer<RenderFrameEvent.Pre> EACH_FRAME = event -> move();
        /** When, where in blocks from the middle, and whether it fires on the way there. */
        private static final double[][] WAY = {
                {4.6, 0.6, 3.6, -3.2, 0}, {5.0, 1.7, 4.4, -3.2, 0}, {5.6, 1.7, 2.9, -3.2, 1}, {6.6, 3.2, 3.1, -4, 1}, {7.8, 6.4, 2.6, -5, 1}, {8.3, 7.4, 2.2, -5, 1}, {8.7, 7.2, 1.5, -5, 1},
                {9.6, 5, 1.7, -5, 1}, {10.6, 2.2, 1.3, -3.2, 1}, {11, 1.4, 1.6, -3.2, 1}, {11.3, 1.5, 2.2, -3.2, 1}, {11.8, 2.3, 2.1, -3.2, 1}, {11.9, 2.3, 2.1, -3.2, 0}, {30, 2.3, 2.1, -3.2, 0}};

        private static Vec3 aim(double time) {
            if (time < 4.2) {
                double turn = 1.2 + 3.1 * Math.pow(time, 0.8), far = 0.15 + 0.46 * time;
                return new Vec3(-2.6 + Math.cos(turn) * far, 2.7 + Math.sin(turn) * far, -2);
            }
            for (int i = 1; i < WAY.length; i++) {
                double[] from = WAY[i - 1], to = WAY[i];
                double t = Mth.clamp((time - from[0]) / (to[0] - from[0]), 0, 1);
                if (time < to[0]) return new Vec3(Mth.lerp(t, from[1], to[1]), Mth.lerp(t, from[2], to[2]), Mth.lerp(t, from[3], to[3]));
            }
            return Vec3.ZERO;
        }

        private static Vec3 at(Vec3 local) {
            return VfxTargetsScenario.at(local.x, local.y, local.z);
        }

        private static boolean fires(double time) {
            if (time < 4.2) return time > 0.3;
            for (var point : WAY) if (time < point[0]) return point[4] > 0;
            return false;
        }

        private static void move() {
            var emitter = VfxTest.playing();
            var player = Minecraft.getInstance().player;
            if (player == null || emitter == null || emitter.instance() == null) return;
            double time = emitter.instance().clock();
            var aim = at(aim(time));
            var seen = Vec3.ZERO;
            for (int i = 0; i < 12; i++) seen = seen.add(at(aim(Math.max(time - i * 0.06, 0))).scale(1 / 12.0));
            var eye = player.getEyePosition();
            var to = seen.subtract(eye).normalize();
            float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z)), pitch = (float) -Math.toDegrees(Math.asin(to.y));
            player.setYRot(yaw);
            player.yRotO = player.yHeadRot = player.yHeadRotO = yaw;
            player.setXRot(pitch);
            player.xRotO = pitch;
            var right = to.cross(new Vec3(0, 1, 0)).normalize();
            var from = eye.add(to.scale(1.5)).add(right.scale(0.42)).add(0, -0.36, 0);
            var middle = Vec3.atCenterOf(ORIGIN.get());
            emitter.getRuntime().setVariable("from", from.subtract(middle).toVector3f());
            emitter.getRuntime().setVariable("target", aim.subtract(middle).toVector3f());
            emitter.getRuntime().setVariable("firing", fires(time) ? 1f : 0f);
        }
    }

    private static void laser(ScenarioBuilder s) {
        build(s, "walls of plaster", level -> {
            level.setDayTime(12250);
            var luck = new Random(11);
            var plaster = List.of(Blocks.PACKED_MUD, Blocks.PACKED_MUD, Blocks.PACKED_MUD, Blocks.PACKED_MUD);
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) set(level, ORIGIN.get().offset(x, -1, z), plaster.get(luck.nextInt(4)).defaultBlockState());
            for (int x = -9; x <= 14; x++) for (int y = 0; y < 6; y++) set(level, ORIGIN.get().offset(x, y, -9), Blocks.PACKED_MUD.defaultBlockState());
            for (int z = -9; z < 12; z++) for (int y = 0; y < 6; y++) set(level, ORIGIN.get().offset(-9, y, z), Blocks.PACKED_MUD.defaultBlockState());
            for (int x = -7; x <= 2; x++) for (int y = 0; y < 7; y++) for (int z = -8; z <= 1; z++) {
                if (Math.hypot(Math.hypot(x + 2.6, y + 0.5 - 2.7), z + 4) < 3) set(level, ORIGIN.get().offset(x, y, z), Blocks.PACKED_MUD.defaultBlockState());
            }
            for (int y = 0; y < 7; y++) for (int side = 0; side < 4; side++) {
                set(level, ORIGIN.get().offset(2 + side % 2, y, -4 - side / 2), Blocks.PACKED_MUD.defaultBlockState());
                if (y < 6) set(level, ORIGIN.get().offset(6 + side % 2, y, -6 - side / 2), Blocks.PACKED_MUD.defaultBlockState());
                if (y < 3) set(level, ORIGIN.get().offset(4 + side % 2, y, -5 - side / 2), Blocks.PACKED_MUD.defaultBlockState());
            }
        }, new Vec3(-0.4, 1.8, 3.6), new Vec3(-2.6, 2.7, -2));
        builds(s, "laser_smoke");
        film(s, "laser", t -> {
            play(t, "laser_smoke", Map.of("ownMovement", 0f, "firing", 0f));
            t.step("somebody draws with it", ctx -> NeoForge.EVENT_BUS.addListener(Gunner.EACH_FRAME));
            shots(t, "laser", 0.5f, 1.1f, 1.8f, 2.5f, 3.3f, 4.1f, 4.9f, 5.7f, 6.4f, 7.1f, 7.8f, 8.5f, 9.4f, 10.4f, 11.2f, 11.8f, 13f, 14.5f, 16.5f, 19f);
            t.step("enough", ctx -> {
                NeoForge.EVENT_BUS.unregister(Gunner.EACH_FRAME);
                VfxTest.stop();
            });
        });
        film(s, "burns", t -> {
            t.server("by itself", sc -> VfxTargetsScenario.look(sc.player(), VfxTargetsScenario.at(1.5, 3.4, 6.5), VfxTargetsScenario.at(0, 0.6, 0))).ticks(10);
            play(t, "laser_smoke");
            shots(t, "burns", 1f, 2.5f, 4f, 6f, 8f, 10f, 12f, 15f);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 40 ----------------------------------------------------------------------------------

    private static List<IronGolem> golems(ServerLevel level) {
        return level.getEntitiesOfClass(IronGolem.class, new AABB(ORIGIN.get()).inflate(16));
    }

    private static void storm(ScenarioBuilder s) {
        build(s, "a desert", level -> {
            level.setDayTime(9500);
            var luck = new Random(3);
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
                double rough = Math.sin(x * 0.31 + z * 0.17) + Math.sin(z * 0.43 - x * 0.11) + luck.nextDouble() * 0.9;
                set(level, ORIGIN.get().offset(x, -1, z), (rough > 1.1 ? Blocks.SMOOTH_SANDSTONE : rough < -0.9 ? Blocks.SMOOTH_RED_SANDSTONE : Blocks.SANDSTONE).defaultBlockState());
                if (rough > 1.75 && Math.hypot(x, z) > 3) set(level, ORIGIN.get().offset(x, 0, z), Blocks.SMOOTH_SANDSTONE_SLAB.defaultBlockState());
                double wall = Math.hypot(x, z) - 19 + rough;
                if (wall > 0) for (int y = 0; y < Math.min(wall * 1.6, HIGH); y++) set(level, ORIGIN.get().offset(x, y, z), (luck.nextInt(3) == 0 ? Blocks.TERRACOTTA : Blocks.RED_SANDSTONE).defaultBlockState());
            }
            soldier(level, -1.8, 5.6, 200, 0x6A4A30, new ItemStack(Items.IRON_SWORD));
            stand(level, EntityType.IRON_GOLEM, 7, 0.5, 90);
        }, new Vec3(-0.6, 2.3, 9.5), new Vec3(-0.2, 2.2, 0));
        builds(s, "sandstorm");
        film(s, "storm", t -> {
            play(t, "sandstorm");
            shots(t, "storm", 1f, 2f, 3f);
            t.server("somebody large wakes up", sc -> golems(sc.level()).forEach(golem -> {
                golem.goalSelector.removeAllGoals(goal -> true);
                golem.targetSelector.removeAllGoals(goal -> true);
                golem.setNoAi(false);
            }));
            shots(t, "storm", 4f, 5f);
            t.server("and walks by", sc -> golems(sc.level()).forEach(golem -> {
                var to = VfxTargetsScenario.at(-8, 0, 0.5);
                golem.getNavigation().moveTo(to.x, to.y, to.z, 1.1);
            }));
            shots(t, "storm", 6f, 6.5f, 7f, 7.5f, 8f, 9f, 10f, 12f);
            t.server("close to the ground", sc -> VfxTargetsScenario.look(sc.player(), VfxTargetsScenario.at(4, 0.9, 7), VfxTargetsScenario.at(-3, 1.4, 0)));
            shots(t, "storm", 13.5f, 15f);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 11 ----------------------------------------------------------------------------------

    /** Has a stand turn, swing its arms and kick, as time goes by. */
    private static final class Dancer {
        @Nullable
        private static ArmorStand stand;
        private static final Consumer<RenderFrameEvent.Pre> EACH_FRAME = event -> move();

        private static double swing(double time, double from, double to) {
            return Mth.smoothstep(Mth.clamp((time - from) / (to - from), 0, 1));
        }

        /** Up to one and down again. */
        private static double kick(double time, double at, double lasts) {
            double t = (time - at) / lasts;
            return t < 0 || t > 1 ? 0 : t < 0.4 ? swing(t, 0, 0.4) : 1 - swing(t, 0.4, 1);
        }

        private static void move() {
            var emitter = VfxTest.playing();
            if (stand == null || emitter == null || emitter.instance() == null) return;
            double time = emitter.instance().clock() % 8;
            double turn = 360 * swing(time, 1.6, 2.7) - 720 * swing(time, 4.4, 6) + 360 * swing(time, 7, 7.8);
            float yaw = (float) (turn + 12 * Math.sin(time * Math.PI / 2));
            stand.setYRot(yaw);
            stand.yRotO = stand.yBodyRot = stand.yBodyRotO = stand.yHeadRot = stand.yHeadRotO = yaw;
            double out = Math.max(kick(time, 1.4, 1.6), kick(time, 4.2, 2.2)), right = kick(time, 3, 0.9), left = kick(time, 6.1, 0.9);
            stand.setRightArmPose(new Rotations((float) (-70 * Math.sin(time * Math.PI) - 60 * left), 0, (float) (15 + 75 * out + 30 * right)));
            stand.setLeftArmPose(new Rotations((float) (70 * Math.sin(time * Math.PI) - 60 * right), 0, (float) (-15 - 75 * out - 30 * left)));
            stand.setRightLegPose(new Rotations((float) (-105 * right + 12 * Math.sin(time * Math.PI)), 0, (float) (4 + 10 * out)));
            stand.setLeftLegPose(new Rotations((float) (-105 * left - 12 * Math.sin(time * Math.PI)), 0, (float) (-4 - 10 * out)));
            stand.setBodyPose(new Rotations((float) (12 * (left + right)), 0, 0));
        }

        private static void begins(TestContext ctx) {
            stand = ctx.level().getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(6)).getFirst();
            NeoForge.EVENT_BUS.addListener(EACH_FRAME);
        }

        private static void ends() {
            NeoForge.EVENT_BUS.unregister(EACH_FRAME);
            stand = null;
        }
    }

    private static void reactive(ScenarioBuilder s) {
        build(s, "a bright hall", level -> {
            level.setDayTime(2600);
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), ((x + z & 1) == 0 ? Blocks.SMOOTH_SANDSTONE : Blocks.BIRCH_PLANKS).defaultBlockState());
            }
            for (int x = -LONG; x <= LONG; x++) for (int y = 0; y <= HIGH; y++) set(level, ORIGIN.get().offset(x, y, -8), Blocks.BROWN_TERRACOTTA.defaultBlockState());
            soldier(level, 0, 0, 0, 0x2F52C8, ItemStack.EMPTY);
        }, new Vec3(0.4, 1.7, 3.7), new Vec3(0, 1.3, 0));
        builds(s, "reactive_smoke");
        film(s, "reactive", t -> {
            play(t, "reactive_smoke");
            t.step("it moves", Dancer::begins);
            shots(t, "reactive", 0.7f, 1.3f, 1.8f, 2.2f, 2.6f, 3.1f, 3.4f, 3.8f, 4.4f, 4.9f, 5.3f, 5.8f, 6.3f, 6.6f, 7.4f, 8.4f, 10.2f, 12.9f);
            t.step("nobody", ctx -> {
                Dancer.ends();
                VfxTest.stop();
            });
        });
        film(s, "wisps", t -> {
            t.server("it leaves", sc -> sc.level().getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(8)).forEach(ArmorStand::discard)).ticks(6);
            play(t, "reactive_smoke");
            shots(t, "wisps", 1f, 2.5f, 5f);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 12 ----------------------------------------------------------------------------------

    private static void arena(ServerLevel level) {
        level.setDayTime(4500);
        for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= 13; z++) {
            boolean dark = Math.abs(x - 6) < 2 && z > -4 || z == 7 && x < 0;
            boolean red = x > 7 && z < 3 && z > -6;
            set(level, ORIGIN.get().offset(x, -1, z), (dark ? Blocks.GRAY_CONCRETE : red ? Blocks.RED_CONCRETE : (x + z) % 7 == 0 ? Blocks.SMOOTH_QUARTZ : Blocks.WHITE_CONCRETE).defaultBlockState());
        }
        for (int x = -LONG; x <= LONG; x++) for (int y = 0; y < 8; y++) {
            boolean door = Math.abs(x + 8) < 2 && y < 5;
            var wall = door ? Blocks.BLACK_CONCRETE : y == 3 && x < -2 ? Blocks.BLUE_CONCRETE : y == 3 && x > 2 ? Blocks.RED_CONCRETE : y == 5 && x < -2 ? Blocks.LIGHT_BLUE_CONCRETE : y == 5 && x > 2 ? Blocks.ORANGE_CONCRETE : Blocks.WHITE_CONCRETE;
            set(level, ORIGIN.get().offset(x, y, -9), wall.defaultBlockState());
        }
        for (int y = 0; y < 6; y++) for (int side = -1; side <= 1; side += 2) for (int z = -8; z < 5; z += 6) set(level, ORIGIN.get().offset(side * 9, y, z), Blocks.QUARTZ_PILLAR.defaultBlockState());
    }

    private static void soldier(ServerLevel level, double x, double z, float turn, int color, ItemStack holds) {
        var at = VfxTargetsScenario.at(x, 0, z);
        var stand = new ArmorStand(level, at.x, at.y, at.z);
        stand.setYRot(turn);
        stand.setShowArms(true);
        stand.setNoBasePlate(true);
        // it takes aim with what it has
        stand.setRightArmPose(holds.isEmpty() ? new Rotations(0, 0, 0) : new Rotations(-85, 20, 0));
        stand.setLeftArmPose(holds.isEmpty() ? new Rotations(0, 0, 0) : new Rotations(-80, 45, 0));
        var dye = new DyedItemColor(color, false);
        for (var each : Map.of(EquipmentSlot.CHEST, Items.LEATHER_CHESTPLATE, EquipmentSlot.LEGS, Items.LEATHER_LEGGINGS, EquipmentSlot.FEET, Items.LEATHER_BOOTS, EquipmentSlot.HEAD, Items.LEATHER_HELMET).entrySet()) {
            var item = new ItemStack(each.getValue());
            item.set(DataComponents.DYED_COLOR, dye);
            stand.setItemSlot(each.getKey(), item);
        }
        stand.setItemSlot(EquipmentSlot.MAINHAND, holds);
        level.addFreshEntity(stand);
    }

    private static void tactical(ScenarioBuilder s) {
        build(s, "a white arena by day", level -> {
            arena(level);
            soldier(level, -2.7, 6.9, 190, 0xC03028, new ItemStack(Items.CROSSBOW));
        }, new Vec3(-1.4, 2.2, 9.4), new Vec3(-0.1, 1.8, 0));
        builds(s, "tactical_smoke");
        film(s, "tactical", t -> {
            play(t, "tactical_smoke");
            shots(t, "tactical", 0.6f, 1.6f, 1.9f, 2.4f, 3.2f, 4.6f, 5.3f, 6f, 7f, 7.8f, 9f, 10f, 10.2f, 10.6f, 11.4f, 13f, 15f, 18f);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    /** Rooms and a corridor, seen from above through their roof of glass. */
    private static void rooms(ScenarioBuilder s) {
        build(s, "rooms", level -> {
            level.setDayTime(4500);
            var plan = List.of(
                    "###############",
                    "#....#....#...#",
                    "#....#....#...#",
                    "#....#........#",
                    "#.........#...#",
                    "###.#######...#",
                    "#.........#...#",
                    "#.........#...#",
                    "#....#....#...#",
                    "###############");
            for (int z = 0; z < plan.size(); z++) for (int x = 0; x < 15; x++) for (int y = -1; y < 4; y++) {
                boolean wall = plan.get(z).charAt(x) == '#';
                var block = y == -1 ? (x + z) % 2 == 0 ? Blocks.WHITE_CONCRETE : Blocks.SMOOTH_QUARTZ : wall ? y == 1 ? Blocks.RED_CONCRETE : Blocks.WHITE_CONCRETE : y == 3 ? Blocks.BARRIER : Blocks.AIR;
                set(level, ORIGIN.get().offset(x - 7, y, z - 5), block.defaultBlockState());
            }
        }, new Vec3(0, 13, 6.5), new Vec3(0, 0, -0.6));
        builds(s, "tactical_smoke");
        film(s, "rooms", t -> {
            play(t, "tactical_smoke", Map.of("thrownFrom", new Vector3f(0.2f, 0.4f, 1.6f), "volume", 170f, "ownShots", 0f, "ownBlasts", 0f));
            shots(t, "rooms", 1.4f, 1.7f, 2.0f, 2.4f, 3f, 4f, 6f, 9f);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }
}
