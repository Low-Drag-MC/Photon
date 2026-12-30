package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.photon.client.fx.EntityEffectExecutor;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Rotations;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import static com.lowdragmc.photon.uitest.VfxTargetsScenario.*;

/** The scenes of {@link VfxTargetsScenario} for the presets of things that break. */
final class VfxPiecesTargets {
    private VfxPiecesTargets() {
    }

    static void put(Map<String, Consumer<ScenarioBuilder>> scenes) {
        scenes.put("statue", VfxPiecesTargets::statue);
        scenes.put("frost", VfxPiecesTargets::frost);
        scenes.put("polygons", VfxPiecesTargets::polygons);
        scenes.put("blackhole", VfxPiecesTargets::blackHole);
        scenes.put("incinerator", VfxPiecesTargets::incinerator);
        scenes.put("flash", VfxPiecesTargets::flash);
    }

    private static void until(ScenarioBuilder s, float moment) {
        s.timeoutMs(20_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment);
    }

    /** With {@code -Dphoton.vfx.motion=true}: one picture after the other, slowed down, to see it move. */
    private static void closely(ScenarioBuilder s, String name, int pictures) {
        if (!Boolean.getBoolean("photon.vfx.motion")) return;
        s.step("slowly", ctx -> pace(ctx, 0.2f));
        for (int i = 0; i < pictures; i++) s.screenshot(name + "_motion_%02d".formatted(i));
        s.step("as fast as before", ctx -> pace(ctx, 1));
    }

    private static void pace(TestContext ctx, float pace) {
        if (VfxTest.isPlaying()) {
            VfxTest.playing().setSelfTimeScale(pace);
            return;
        }
        for (var object : ctx.<EntityEffectExecutor>get("effect").getRuntime().getObjects().values()) if (object instanceof VFXEmitter emitter) emitter.setSelfTimeScale(pace);
    }

    // ---- 47 ----------------------------------------------------------------------------------

    /** When, and where from the middle of the ground under it. */
    private static final float[][] SHOTS = {
            {1.2f, -1.2f, 1.05f, 0.88f}, {1.35f, -0.9f, 0.9f, 0.88f}, {1.5f, -1.05f, 0.7f, 0.88f}, {1.9f, -0.5f, 1.1f, 0.88f}, {2.05f, -0.3f, 0.75f, 0.88f},
            {2.2f, -0.1f, 1f, 0.88f}, {2.6f, 0.3f, 0.9f, 0.88f}, {2.75f, 0.2f, 0.55f, 0.88f}, {3.3f, 0.75f, 1.15f, 0.85f}, {3.45f, 1f, 1.35f, 0.6f},
            {4f, 0.65f, 1.75f, 0.35f}, {4.2f, 0.55f, 2f, 0.35f}, {4.8f, -0.75f, 1.7f, 0.45f}, {5f, -0.4f, 1.75f, 0.45f}, {5.6f, 0.45f, 2.6f, 0.4f},
            {5.75f, 0.2f, 2.35f, 0.4f}, {6.3f, 1.15f, 0.95f, 0.88f}, {6.45f, 1.35f, 0.7f, 0.88f}, {6.6f, 1.2f, 0.4f, 0.88f}, {7.2f, 0.75f, 0.3f, 0.88f}, {7.35f, 0.5f, 0.5f, 0.88f}
    };

    private static void statue(ScenarioBuilder s) {
        build(s, "a plaza in daylight", level -> {
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), (Math.floorMod(x, 4) == 2 || Math.floorMod(z, 4) == 2 ? Blocks.CUT_RED_SANDSTONE : Blocks.SMOOTH_RED_SANDSTONE).defaultBlockState());
                int high = Math.min(5, Math.min((-z - 9) / 2, (x + z + 14) / 2));
                for (int y = 0; y < high; y++) set(level, ORIGIN.get().offset(x, y, z), (y % 2 == 0 ? Blocks.CUT_RED_SANDSTONE : Blocks.LIGHT_BLUE_TERRACOTTA).defaultBlockState());
            }
        }, new Vec3(1.9, 1.9, 3.5), new Vec3(0.1, 1.4, 0));
        s.server("day", sc -> sc.level().setDayTime(4000)).ticks(5);
        builds(s, "breaking_statue");
        film(s, "statue", t -> {
            t.step("play it", ctx -> {
                VfxTest.glError();
                VfxTest.play(ctx, ORIGIN.get().above(), VfxTest.emitter(VFXPresets.path("breaking_statue")));
                VfxTest.playing().getRuntime().setVariable("hitsPerSecond", 0f);
            });
            until(t, 0.6f);
            t.screenshot("statue_00.6");
            int picture = 0;
            for (var shot : SHOTS) {
                until(t, shot[0]);
                t.step("a shot", ctx -> {
                    var place = at(shot[1], shot[2], shot[3]);
                    var way = place.subtract(at(0.2, 1.4, 5)).normalize().scale(60);
                    VfxTest.playing().send("hit", 1, new Vector3d(place.x, place.y, place.z), Map.of("velocity", way.toVector3f()));
                });
                if (shot == SHOTS[10]) closely(t, "statue", 24);
                if (picture++ % 2 == 0) t.ticks(2).screenshot("statue_%04.1f".formatted(shot[0]));
            }
            for (var moment : new float[]{8, 9, 11}) {
                until(t, moment);
                t.screenshot("statue_%04.1f".formatted(moment));
            }
            view(t, "look closely", new Vec3(0.3, 1.5, 3.4), new Vec3(0.6, 0.5, 0));
            t.ticks(10).screenshot("statue_close");
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 15 ----------------------------------------------------------------------------------

    private static Entity creature(TestContext ctx, EntityType<?> type) {
        return ctx.level().getEntities(null, new AABB(ORIGIN.get()).inflate(48)).stream().filter(entity -> entity.getType() == type).findFirst().orElseThrow();
    }

    private static void frost(ScenarioBuilder s) {
        build(s, "a dark floor", level -> {
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), ((x + z & 1) == 0 ? Blocks.POLISHED_DEEPSLATE : Blocks.DEEPSLATE_TILES).defaultBlockState());
                if (x % 6 == 0 && z % 6 == 0) set(level, ORIGIN.get().offset(x, 3, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 5));
            }
            stand(level, EntityType.IRON_GOLEM, 0, 0, -60);
            stand(level, EntityType.SNOW_GOLEM, 8, -5, 60);
        }, new Vec3(-0.6, 2.5, 6.6), new Vec3(0.8, 1.25, 0));
        s.waitUntil("someone is there", ctx -> someone(ctx) != null);
        builds(s, "frost_prison");
        film(s, "frost", t -> {
            playOn(t, "frost_prison", ctx -> creature(ctx, EntityType.IRON_GOLEM));
            closely(t, "frost_a", 24);
            moments(t, "frost", 0.2f, 0.45f, 0.6f, 0.9f, 1.5f, 2.6f, 3.1f);
            closely(t, "frost_b", 24);
            moments(t, "frost", 3.25f, 3.3f, 3.4f, 3.6f, 4f, 5f, 7f, 9f);
            stopIt(t);
        });
    }

    // ---- 24 ----------------------------------------------------------------------------------

    private static void polygons(ScenarioBuilder s) {
        build(s, "a floor of large tiles by day", level -> {
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), ((Math.floorDiv(x, 2) + Math.floorDiv(z, 2) & 1) == 0 ? Blocks.POLISHED_ANDESITE : Blocks.SMOOTH_STONE).defaultBlockState());
            }
            stand(level, EntityType.IRON_GOLEM, 0, 0, 0);
        }, new Vec3(-0.75, 2.9, 2.75), new Vec3(-0.02, 1.25, 0));
        s.server("day", sc -> sc.level().setDayTime(4500)).ticks(5);
        s.waitUntil("someone is there", ctx -> someone(ctx) != null);
        builds(s, "polygon_swap");
        film(s, "polygons", t -> {
            playOn(t, "polygon_swap", ctx -> creature(ctx, EntityType.IRON_GOLEM));
            moments(t, "polygons_a", 0.3f, 0.8f, 1.3f);
            closely(t, "polygons_a", 24);
            moments(t, "polygons_b", 2.4f, 2.9f, 3.3f, 3.8f, 4.2f, 4.7f, 5.2f, 5.7f);
            closely(t, "polygons_b", 24);
            moments(t, "polygons_c", 6.7f, 7.2f, 8f, 8.7f, 9.2f, 9.8f);
            moments(t, "polygons_d", 10.4f, 11f, 11.6f, 12.2f, 12.8f, 13.6f, 14.6f, 15.5f);
            stopIt(t);
        });
    }

    // ---- 44 ----------------------------------------------------------------------------------

    private static void blackHole(ScenarioBuilder s) {
        build(s, "a dark plain with pillars", level -> {
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), (Math.floorMod(x * 7 + z * 13, 5) == 0 ? Blocks.END_STONE_BRICKS : Blocks.END_STONE).defaultBlockState());
            }
            for (int i = 0; i < 9; i++) {
                int x = -24 + i * 6, z = -12 - (i * 5) % 11, high = 5 + (i * 7) % 6;
                for (int y = 0; y < high; y++) for (int a = 0; a < 2; a++) for (int b = 0; b < 2; b++) {
                    set(level, ORIGIN.get().offset(x + a, y, z + b), (y == high - 1 ? Blocks.SEA_LANTERN : y % 3 == 2 ? Blocks.PURPUR_PILLAR : Blocks.PURPUR_BLOCK).defaultBlockState());
                }
            }
        }, new Vec3(-1, 5.6, 13), new Vec3(0, 5, 0));
        s.server("night", sc -> sc.level().setDayTime(18000)).ticks(5);
        builds(s, "black_hole");
        film(s, "blackhole", t -> {
            t.step("play it", ctx -> {
                VfxTest.glError();
                VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path("black_hole")));
            });
            t.server("from afar", sc -> look(sc.player(), at(-1, 6.6, 15), at(0, 5, 0)));
            for (var moment : new float[]{0.7f, 1.4f, 2.2f, 3.2f}) {
                until(t, moment);
                t.screenshot("blackhole_a_%03.1f".formatted(moment));
            }
            until(t, 5);
            closely(t, "blackhole", 24);
            float[][] from = {{-1, 6.6f, 15}, {-6, 7.5f, 13}, {-3, 5.6f, 8}, {4, 3, 10}, {5, 9, 11}, {-1, 6.6f, 15}};
            glides(t, "blackhole_b", 5.6f, from.length - 1, way -> stare(along(from, way), at(0, 5, 0)));
            for (var moment : new float[]{11, 12.8f, 13.3f, 13.7f, 13.9f, 14.05f, 14.2f, 14.5f, 15.5f}) {
                until(t, moment);
                t.screenshot("blackhole_c_%04.1f".formatted(moment));
            }
            t.step("stop", ctx -> VfxTest.stop());
            t.server("by day", sc -> sc.level().setDayTime(5000)).step("play it again", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path("black_hole"))));
            until(t, 4.5f);
            t.screenshot("blackhole_day");
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 37 ----------------------------------------------------------------------------------

    private static void incinerator(ScenarioBuilder s) {
        build(s, "a dark floor", level -> {
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), (Math.floorDiv(x, 2) + Math.floorDiv(z, 2) & 1) == 0 ? Blocks.POLISHED_DEEPSLATE.defaultBlockState() : Blocks.DEEPSLATE_TILES.defaultBlockState());
                if (Math.floorMod(x, 6) == 0 && Math.floorMod(z, 6) == 0) set(level, ORIGIN.get().offset(x, 5, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 7));
            }
            set(level, ORIGIN.get().offset(0, 3, 1), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 11));
            set(level, ORIGIN.get().offset(10, 0, 0), Blocks.SNOW_BLOCK.defaultBlockState());
            var knight = new ArmorStand(level, at(0, 0, 0).x, at(0, 0, 0).y, at(0, 0, 0).z);
            knight.setYRot(-90);
            knight.setShowArms(true);
            knight.setNoBasePlate(true);
            knight.setRightArmPose(new Rotations(-88, 0, 0));
            knight.setLeftArmPose(new Rotations(-70, 35, 0));
            knight.setItemSlot(EquipmentSlot.HEAD, Items.IRON_HELMET.getDefaultInstance());
            knight.setItemSlot(EquipmentSlot.CHEST, Items.IRON_CHESTPLATE.getDefaultInstance());
            knight.setItemSlot(EquipmentSlot.LEGS, Items.IRON_LEGGINGS.getDefaultInstance());
            knight.setItemSlot(EquipmentSlot.FEET, Items.IRON_BOOTS.getDefaultInstance());
            level.addFreshEntity(knight);
        }, new Vec3(8.6, 6.2, 7.6), new Vec3(4.6, 0.3, -0.4));
        builds(s, "incinerator_beam");
        film(s, "incinerator", t -> {
            t.step("play it", ctx -> {
                VfxTest.glError();
                VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path("incinerator_beam")));
            });
            for (var moment : new float[]{0.4f, 0.7f, 1, 1.4f, 1.8f, 2.1f, 2.25f, 2.4f, 2.55f, 2.7f, 2.86f, 3, 3.4f, 3.9f, 4.1f, 4.25f, 4.4f, 4.5f, 4.65f, 4.9f, 5.4f, 6.4f, 7.2f, 7.6f}) {
                until(t, moment);
                if (moment == 3.4f) t.server("it burns black", sc -> set(sc.level(), ORIGIN.get().offset(10, 0, 0), Blocks.COAL_BLOCK.defaultBlockState()));
                t.screenshot("incinerator_%04.2f".formatted(moment));
                if (moment == 0.4f || moment == 2.1f || moment == 4.1f) closely(t, "incinerator_" + (int) moment, 32);
            }
            t.step("stop", ctx -> VfxTest.stop());
            t.server("day", sc -> sc.level().setDayTime(4000)).ticks(5);
            t.step("play it by day", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path("incinerator_beam"))));
            for (var moment : new float[]{0.7f, 1.4f, 2.25f, 3, 4.25f}) {
                until(t, moment);
                t.screenshot("incinerator_day_%04.2f".formatted(moment));
            }
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 36 ----------------------------------------------------------------------------------

    /** Goes from place to place by itself, in red from head to foot. */
    private static void runner(ServerLevel level, double x, double z) {
        level.getServer().setDifficulty(Difficulty.EASY, true);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
        stand(level, EntityType.SKELETON, x, z, -90);
        var one = creature(level);
        Map.of(EquipmentSlot.HEAD, Items.LEATHER_HELMET, EquipmentSlot.CHEST, Items.LEATHER_CHESTPLATE, EquipmentSlot.LEGS, Items.LEATHER_LEGGINGS, EquipmentSlot.FEET, Items.LEATHER_BOOTS).forEach((slot, what) -> {
            var item = what.getDefaultInstance();
            item.set(DataComponents.DYED_COLOR, new DyedItemColor(slot == EquipmentSlot.FEET ? 0xD8A018 : 0xB01212, false));
            one.setItemSlot(slot, item);
        });
        one.goalSelector.removeAllGoals(goal -> true);
        one.targetSelector.removeAllGoals(goal -> true);
        one.setNoAi(false);
    }

    private static Skeleton creature(ServerLevel level) {
        return level.getEntitiesOfClass(Skeleton.class, new AABB(ORIGIN.get()).inflate(48)).getFirst();
    }

    /** On a line without corners through all of these places, from 0 to 1. */
    private static Vec3 along(float[][] places, float way) {
        float on = Math.min(way * (places.length - 1), places.length - 1.001f);
        int i = (int) on;
        float[] before = places[Math.max(i - 1, 0)], from = places[i], to = places[i + 1], after = places[Math.min(i + 2, places.length - 1)];
        return at(Mth.catmullrom(on - i, before[0], from[0], to[0], after[0]), Mth.catmullrom(on - i, before[1], from[1], to[1], after[1]), Mth.catmullrom(on - i, before[2], from[2], to[2], after[2]));
    }

    private static void go(ScenarioBuilder s, double x, double z) {
        s.server("go there", sc -> {
            var to = at(x, 0, z);
            creature(sc.level()).getNavigation().moveTo(to.x, to.y, to.z, 0.5);
        });
    }

    private static void flash(ScenarioBuilder s) {
        build(s, "a hall of large tiles", level -> {
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState());
                if (z == -9 && x > -6) for (int y = 0; y < 8; y++) set(level, ORIGIN.get().offset(x, y, z), Blocks.POLISHED_ANDESITE.defaultBlockState());
                if (Math.floorMod(x, 6) == 0 && Math.floorMod(z, 6) == 0) set(level, ORIGIN.get().offset(x, 6, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 9));
            }
            for (int x = 4; x < 9; x++) for (int z = -7; z < -3; z++) for (int y = 0; y < (x == 4 ? 1 : 2); y++) set(level, ORIGIN.get().offset(x, y, z), Blocks.BROWN_TERRACOTTA.defaultBlockState());
            for (int x = -11; x < -7; x++) for (int z = -5; z < -1; z++) set(level, ORIGIN.get().offset(x, 0, z), Blocks.BROWN_TERRACOTTA.defaultBlockState());
            for (int y = 0; y < 3; y++) set(level, ORIGIN.get().offset(-9, y + 1, -3), Blocks.QUARTZ_PILLAR.defaultBlockState());
            runner(level, -4, 0);
        }, new Vec3(-1.2, 3.1, 6.2), new Vec3(-1.6, 1.3, 0));
        s.waitUntil("someone is there", ctx -> someone(ctx) != null);
        builds(s, "living_lightning");
        film(s, "flash", t -> {
            playOn(t, "living_lightning", ctx -> creature(ctx, EntityType.SKELETON));
            go(t, 4, 0.5);
            closely(t, "flash", 48);
            t.timeoutMs(20_000).waitUntil("it plays", ctx -> instance(ctx) != null);
            // keeps up with it, and turns around it
            glides(t, "flash", 7.5f, 30, way -> {
                double turned = Math.toRadians(-25 + way * 75);
                Minecraft.getInstance().level.getEntitiesOfClass(Skeleton.class, new AABB(ORIGIN.get()).inflate(48)).stream().findFirst().ifPresent(one -> {
                    var them = one.getPosition(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true));
                    stare(them.add(Math.sin(turned) * 5.2, 2.5, Math.cos(turned) * 5.2), them.add(0, 1.15, 0));
                });
            });
            t.server("day", sc -> sc.level().setDayTime(4000));
            moments(t, "flash_day", 8.3f, 8.6f, 8.9f, 9.2f, 9.5f, 9.8f);
            stopIt(t);
        });
        s.server("as peaceful as before", sc -> sc.level().getServer().setDifficulty(Difficulty.PEACEFUL, true));
    }
}
