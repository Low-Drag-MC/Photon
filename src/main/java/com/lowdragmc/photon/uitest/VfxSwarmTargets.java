package com.lowdragmc.photon.uitest;

import static com.lowdragmc.photon.uitest.VfxTargetsScenario.*;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.mojang.authlib.GameProfile;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The scenes of {@link VfxTargetsScenario} for the presets with many that act on each other. */
final class VfxSwarmTargets {
    private VfxSwarmTargets() {
    }

    static void put(Map<String, Consumer<ScenarioBuilder>> scenes) {
        scenes.put("balls", VfxSwarmTargets::balls);
        scenes.put("picture", VfxSwarmTargets::picture);
        scenes.put("fish", VfxSwarmTargets::fish);
        scenes.put("horde", VfxSwarmTargets::horde);
        scenes.put("books", VfxSwarmTargets::books);
        scenes.put("cells", VfxSwarmTargets::cells);
        scenes.put("scans", VfxSwarmTargets::scans);
        scenes.put("ribbons", VfxSwarmTargets::ribbons);
    }

    private static void play(ScenarioBuilder s, String name) {
        s.step("play " + name, ctx -> {
            VfxTest.glError();
            VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath(name)));
        });
    }

    private static void shots(ScenarioBuilder s, String name, float... moments) {
        for (var moment : moments) {
            s.timeoutMs(20_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                    .screenshot(name + "_%04.1f".formatted(moment));
        }
    }

    // ---- 32 ----------------------------------------------------------------------------------

    private static void balls(ScenarioBuilder s) {
        build(s, "a yard with pillars", level -> {
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), ((x >> 1) + (z >> 1) & 1) == 0 ? Blocks.GRAY_CONCRETE.defaultBlockState() : Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
                boolean pillar = Math.abs(x + 3) <= 1 && Math.abs(z - 2) <= 1 || Math.abs(x - 4) <= 1 && Math.abs(z + 3) <= 0 || Math.abs(x + 1) <= 0 && Math.abs(z + 6) <= 1;
                if (pillar) for (int y = 0; y < 7; y++) set(level, ORIGIN.get().offset(x, y, z), Blocks.SMOOTH_QUARTZ.defaultBlockState());
            }
        }, new Vec3(0, 7.5, 13), new Vec3(0, 1, 0));
        s.server("day", sc -> sc.level().setDayTime(5000)).ticks(5);
        builds(s, "colliding_balls");
        film(s, "balls", t -> {
            play(t, "colliding_balls");
            shots(t, "balls", 2, 4, 6, 8, 10, 12, 14);
            t.server("look closely", sc -> look(sc.player(), at(2, 3.5, 6), at(0, 0.8, 0)));
            shots(t, "balls", 15, 16, 18);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 46 ----------------------------------------------------------------------------------

    private static void picture(ScenarioBuilder s) {
        build(s, "a gallery", level -> {
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), Blocks.POLISHED_BLACKSTONE.defaultBlockState());
                if (z == -7) for (int y = 0; y < 9; y++) set(level, ORIGIN.get().offset(x, y, z), Blocks.GRAY_CONCRETE.defaultBlockState());
                if (x % 4 == 0 && z % 4 == 0) set(level, ORIGIN.get().offset(x, 6, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15));
            }
            stand(level, EntityType.VILLAGER, -9, 0, 90);
        }, new Vec3(1.8, 2.6, 6.2), new Vec3(0, 2.4, 0));
        builds(s, "living_picture");
        film(s, "picture", t -> {
            t.step("play it", ctx -> {
                VfxTest.glError();
                VfxTest.play(ctx, ORIGIN.get().above(2), VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath("living_picture")));
            });
            shots(t, "picture", 1);
            for (int i = 0; i <= 40; i++) {
                int step = i;
                t.server("walk on", sc -> sc.level().getEntitiesOfClass(Mob.class, new AABB(ORIGIN.get()).inflate(30))
                        .forEach(mob -> mob.moveTo(at(-5 + step * 0.25, 0.9, 0.1)))).ticks(1);
                if (i % 5 == 0) t.screenshot("picture_walk_%02d".formatted(i));
            }
            for (int i = 1; i <= 4; i++) t.ticks(30).screenshot("picture_after_" + i);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 30 ----------------------------------------------------------------------------------

    /** Flat boulders on top of each other. */
    private static void stack(ServerLevel level, Random luck, double x, double z, double wide, int from, int high) {
        var stones = List.of(Blocks.STONE, Blocks.ANDESITE, Blocks.STONE, Blocks.TUFF, Blocks.POLISHED_ANDESITE);
        double y = from;
        while (y < high) {
            double tall = 1.6 + luck.nextDouble() * 1.6, r = wide * (0.75 + luck.nextDouble() * 0.5), stretch = 0.8 + luck.nextDouble() * 0.4;
            double cx = x + (luck.nextDouble() - 0.5) * wide * 0.5, cz = z + (luck.nextDouble() - 0.5) * wide * 0.5, middle = y + tall / 2;
            var stone = stones.get(luck.nextInt(stones.size())).defaultBlockState();
            for (int bx = (int) Math.floor(cx - r - 1); bx <= cx + r + 1; bx++) for (int bz = (int) Math.floor(cz - r - 1); bz <= cz + r + 1; bz++) {
                for (int by = (int) Math.floor(y); by <= y + tall; by++) {
                    double dx = (bx - cx) / (r * stretch), dz = (bz - cz) / (r / stretch), dy = (by - middle) / (tall * 0.62);
                    if (dx * dx + dz * dz + dy * dy * dy * dy < 1 && by < HIGH && Math.abs(bx) <= LONG && Math.abs(bz) <= LONG) set(level, ORIGIN.get().offset(bx, by, bz), stone);
                }
            }
            y += tall * 0.85;
        }
    }

    private static void rocks(ServerLevel level) {
        level.setDayTime(6000);
        var luck = new Random(11);
        for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
            set(level, ORIGIN.get().offset(x, -1, z), (luck.nextInt(4) == 0 ? Blocks.ANDESITE : Blocks.STONE).defaultBlockState());
        }
        double[][] stacks = {{-9, -4, 3, 12}, {-13, 3, 3.6, 10}, {-5, -10, 3, 14}, {6, -8, 3.4, 14}, {11, -2, 3.2, 12}, {14, 5, 3.4, 9}, {0, 1, 1.9, 4}, {-6, 6, 2.6, 3},
                {5, 4, 2, 2}, {1, -13, 4, 9}, {-17, -8, 5, 14}, {18, -8, 5, 14}, {-20, 6, 5, 13}, {21, 6, 5, 13}, {10, 10, 2.2, 4}, {-11, 11, 2.5, 5}};
        for (var stack : stacks) stack(level, luck, stack[0], stack[1], stack[2], 0, (int) stack[3]);
        for (int x = -LONG; x <= LONG; x++) for (int y = 0; y <= HIGH; y++) set(level, ORIGIN.get().offset(x, y, -26), Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
        stand(level, EntityType.DOLPHIN, 0, -24, 0);
    }

    private static void fish(ScenarioBuilder s) {
        build(s, "rocks", VfxSwarmTargets::rocks, new Vec3(0, 9.5, 17), new Vec3(0, 3.6, -2));
        builds(s, "fish_school");
        film(s, "fish", t -> {
            t.step("play it", ctx -> {
                VfxTest.glError();
                VfxTest.play(ctx, ORIGIN.get().above(5), VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath("fish_school")));
            });
            shots(t, "fish", 1, 3, 5, 7, 9, 11, 13, 15);
            for (int i = 0; i <= 60; i++) {
                int step = i;
                t.server("somebody comes", sc -> {
                    // through the school that is by the mossy rock at that time, and round to the others
                    double away = (step - 11) * 0.32, turn = Math.max(0, step - 26) * 0.08;
                    var to = at(-6 + away * 0.95, 4 + Math.sin(step * 0.1), 6 - away * 0.35 - turn * turn * 2);
                    sc.level().getEntitiesOfClass(Mob.class, new AABB(ORIGIN.get()).inflate(40)).forEach(mob -> {
                        mob.moveTo(to.x, to.y, to.z, -110, 0);
                        mob.setYBodyRot(-110);
                        mob.setYHeadRot(-110);
                    });
                }).ticks(1);
                if (i % 4 == 0) t.screenshot("fish_burst_%02d".formatted(i));
            }
            t.server("it leaves", sc -> sc.level().getEntitiesOfClass(Mob.class, new AABB(ORIGIN.get()).inflate(40)).forEach(Mob::discard));
            for (int i = 1; i <= 4; i++) t.ticks(30).screenshot("fish_joins_" + i);
            t.server("look closely", sc -> look(sc.player(), at(-2.5, 6.5, 6.5), at(0.5, 4, -3)));
            for (int i = 0; i < 12; i++) t.ticks(4).screenshot("fish_near_%02d".formatted(i));
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 29 ----------------------------------------------------------------------------------

    private static final int VISITOR = -29_000;

    /** Somebody with a lantern who is only there for the client. */
    private static void visitor(double x, double y, double z, float turn, boolean lantern) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        var to = at(x, y, z);
        var player = (RemotePlayer) level.getEntity(VISITOR);
        if (player == null) {
            player = new RemotePlayer(level, new GameProfile(new UUID(0, 6), "Visitor"));
            player.setId(VISITOR);
            player.moveTo(to.x, to.y, to.z, turn, 0);
            player.setYBodyRot(turn);
            player.setYHeadRot(turn);
            level.addEntity(player);
        }
        player.lerpTo(to.x, to.y, to.z, turn, 0, 3);
        player.setYHeadRot(turn);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(lantern ? Items.LANTERN : Items.AIR));
    }

    private static void leave() {
        var level = Minecraft.getInstance().level;
        if (level != null) level.removeEntity(VISITOR, Entity.RemovalReason.DISCARDED);
    }

    private static void cellar(ServerLevel level) {
        level.setDayTime(6000);
        var luck = new Random(5);
        for (int x = -15; x <= 15; x++) for (int z = -13; z <= 13; z++) {
            boolean tile = (x & 1) == 0 && (z & 1) == 0;
            set(level, ORIGIN.get().offset(x, -1, z), (tile ? Blocks.CHISELED_SANDSTONE : luck.nextInt(5) == 0 ? Blocks.CUT_SANDSTONE : Blocks.SMOOTH_SANDSTONE).defaultBlockState());
            boolean wall = Math.abs(x) == 15 || z == -13;
            for (int y = 0; wall && y < 8; y++) {
                boolean hole = z == -13 && Math.abs(x + 3) <= 1 && y < 3;
                var stone = hole ? Blocks.AIR : y == 5 ? Blocks.CHISELED_RED_SANDSTONE : luck.nextInt(6) == 0 ? Blocks.SANDSTONE : Blocks.CUT_SANDSTONE;
                set(level, ORIGIN.get().offset(x, y, z), stone.defaultBlockState());
            }
            if (z == -13) set(level, ORIGIN.get().offset(x, 0, -16), Blocks.STONE_BRICKS.defaultBlockState());
        }
        for (int x = -6; x <= 0; x++) for (int z = -16; z < -13; z++) {
            set(level, ORIGIN.get().offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState());
            for (int y = 0; y < 4; y++) if (x == -6 || x == 0 || z == -16 || y > 2) set(level, ORIGIN.get().offset(x, y, z), Blocks.STONE_BRICKS.defaultBlockState());
        }
        // a gallery on the right with a stair up to it, a low one on the left, and what stands about
        for (int x = 7; x <= 14; x++) for (int z = -12; z <= 1; z++) for (int y = 0; y < 3; y++) {
            set(level, ORIGIN.get().offset(x, y, z), (y == 2 ? Blocks.SPRUCE_PLANKS : Blocks.CUT_RED_SANDSTONE).defaultBlockState());
        }
        for (int i = 0; i < 3; i++) for (int x = 9; x <= 12; x++) for (int y = 0; y <= i; y++) {
            var stair = Blocks.RED_SANDSTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH);
            set(level, ORIGIN.get().offset(x, y, 4 - i), y == i ? stair : Blocks.CUT_RED_SANDSTONE.defaultBlockState());
        }
        for (int x = -14; x <= -9; x++) for (int z = -4; z <= 6; z++) set(level, ORIGIN.get().offset(x, 0, z), Blocks.CUT_RED_SANDSTONE.defaultBlockState());
        int[][] barrels = {{-6, -9, 2}, {-7, -9, 1}, {-6, -8, 1}, {3, -11, 1}, {4, -11, 2}, {-12, 1, 2}, {-13, 1, 1}, {4, 4, 1}, {13, -4, 4}, {12, -4, 4}};
        for (var barrel : barrels) for (int y = 0; y < barrel[2]; y++) {
            set(level, ORIGIN.get().offset(barrel[0], y, barrel[1]), Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        }
        for (int x : new int[]{-8, 6}) for (int z : new int[]{-6, 3}) for (int y = 0; y < 8; y++) {
            set(level, ORIGIN.get().offset(x, y, z), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState());
        }
    }

    /** The one lamp of the site, where the visitor carries theirs. */
    private static void lamp(ServerLevel level, BlockPos[] was, @Nullable BlockPos now) {
        if (was[0] != null && !was[0].equals(now)) level.setBlockAndUpdate(was[0], Blocks.AIR.defaultBlockState());
        if (now != null && level.getBlockState(now).isAir()) {
            level.setBlockAndUpdate(now, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 14));
            was[0] = now;
        } else if (now == null) {
            was[0] = null;
        }
    }

    private static void walk(ScenarioBuilder t, String name, BlockPos[] lamp, int steps, int every, double x, double z, double toX, double toZ) {
        float turn = (float) Math.toDegrees(Math.atan2(x - toX, toZ - z));
        for (int i = 0; i <= steps; i++) {
            double way = i / (double) steps, px = x + (toX - x) * way, pz = z + (toZ - z) * way;
            t.step("walks", ctx -> visitor(px, 0, pz, turn, lamp != null)).ticks(1);
            if (lamp != null) t.server("with the lantern", sc -> lamp(sc.level(), lamp, BlockPos.containing(at(px, 1.2, pz))));
            if (i % every == 0) t.screenshot(name + "_%02d".formatted(i));
        }
    }

    private static void horde(ScenarioBuilder s) {
        build(s, "a cellar", VfxSwarmTargets::cellar, new Vec3(0, 4.4, 9.5), new Vec3(-0.5, 0.4, -1));
        builds(s, "silverfish_horde");
        film(s, "horde", t -> {
            t.step("somebody is there", ctx -> visitor(0, 0, 2, 180, false)).ticks(10);
            t.step("play it", ctx -> {
                VfxTest.glError();
                VfxTest.play(ctx, ORIGIN.get().offset(-3, 0, -14), VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath("silverfish_horde")));
            });
            shots(t, "horde", 1, 2, 3, 4, 5, 6, 7, 8);
            walk(t, "horde_walks", null, 48, 4, 0, 2, -3, -4);
            t.server("look closely", sc -> look(sc.player(), at(-5.5, 2.2, 1.5), at(-3, 0.3, -4)));
            for (int i = 0; i < 6; i++) t.ticks(3).screenshot("horde_near_%d".formatted(i));
            var lamp = new BlockPos[1];
            t.server("night falls", sc -> {
                sc.level().setDayTime(18000);
                look(sc.player(), at(0, 4.4, 9.5), at(-0.5, 0.4, -1));
                lamp(sc.level(), lamp, BlockPos.containing(at(-3, 1.2, -4)));
            }).step("lights the lantern", ctx -> visitor(-3, 0, -4, 60, true));
            for (int i = 0; i < 8; i++) t.ticks(8).screenshot("horde_night_%d".formatted(i));
            walk(t, "horde_night_walks", lamp, 56, 4, -3, -4, 3.5, 1.5);
            t.server("and out", sc -> lamp(sc.level(), lamp, null)).step("out", ctx -> visitor(3.5, 0, 1.5, 60, false));
            for (int i = 0; i < 4; i++) t.ticks(10).screenshot("horde_dark_%d".formatted(i));
            t.server("day", sc -> sc.level().setDayTime(6000)).ticks(10);
            t.step("some of them are struck", ctx -> {
                VfxTest.playing().getRuntime().setVariable("strikeAt", new Vector3f(2.5f, 0, 18));
                VfxTest.playing().getRuntime().setVariable("strikeReach", 2.6f);
            }).ticks(2).step("only then", ctx -> VfxTest.playing().getRuntime().setVariable("strikeReach", 0f));
            for (int i = 0; i < 10; i++) t.ticks(i < 4 ? 2 : 14).screenshot("horde_struck_%d".formatted(i));
            t.step("stop", ctx -> {
                VfxTest.stop();
                leave();
            });
        });
    }

    // ---- 19 ----------------------------------------------------------------------------------

    /** Where the shelves stand and which way their fronts turn, in degrees. */
    private static final double[][] SHELVES = {{-6, -8, 0}, {0, -8, 0}, {6, -8, 0}, {10, -4, -90}, {10, 2, -90}, {-10, -3, 90}};

    private static void library(ServerLevel level) {
        level.setDayTime(3000);
        for (int x = -11; x <= 11; x++) for (int z = -9; z <= 9; z++) {
            set(level, ORIGIN.get().offset(x, -1, z), ((x + z & 1) == 0 ? Blocks.POLISHED_DEEPSLATE : Blocks.DEEPSLATE_TILES).defaultBlockState());
            boolean back = z == -9, side = x == 11 || x == -11 && z < 2;
            for (int y = 0; (back || side) && y < 8; y++) {
                boolean beam = y == 4 || y == 7 || (back ? Math.floorMod(x, 6) == 3 : Math.floorMod(z, 6) == 5);
                boolean window = y == 5 && (back ? Math.floorMod(x, 6) == 0 : Math.floorMod(z, 6) == 2);
                set(level, ORIGIN.get().offset(x, y, z), (beam ? Blocks.STRIPPED_SPRUCE_LOG : window ? Blocks.GLASS : Blocks.WHITE_TERRACOTTA).defaultBlockState());
            }
        }
        for (var shelf : SHELVES) {
            for (int i = -3; i <= 3; i++) for (int y = 0; y <= 3; y++) {
                var at = shelf[2] == 0 ? ORIGIN.get().offset((int) shelf[0] + i, y, (int) shelf[1]) : ORIGIN.get().offset((int) shelf[0], y, (int) shelf[1] + i);
                var board = Blocks.DARK_OAK_TRAPDOOR.defaultBlockState();
                set(level, at, Math.abs(i) == 3 ? Blocks.DARK_OAK_PLANKS.defaultBlockState() : y == 3 ? Blocks.DARK_OAK_SLAB.defaultBlockState() : board);
            }
        }
        int[][] carpets = {{-5, -4, 3, 3}, {2, -3, 3, 4}, {-1, 3, 5, 3}};
        for (var carpet : carpets) for (int x = 0; x < carpet[2]; x++) for (int z = 0; z < carpet[3]; z++) {
            set(level, ORIGIN.get().offset(carpet[0] + x, 0, carpet[1] + z), Blocks.RED_CARPET.defaultBlockState());
        }
        for (int x = -8; x <= -6; x++) set(level, ORIGIN.get().offset(x, 0, 4), Blocks.SPRUCE_PLANKS.defaultBlockState());
        set(level, ORIGIN.get().offset(-7, 1, 4), Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 3).setValue(BlockStateProperties.LIT, true));
        set(level, ORIGIN.get().offset(7, 0, 5), Blocks.LECTERN.defaultBlockState());
    }

    private static void books(ScenarioBuilder s) {
        build(s, "a library", VfxSwarmTargets::library, new Vec3(-0.5, 3.4, 5.5), new Vec3(0, 1.5, -5));
        builds(s, "haunted_shelf");
        film(s, "books", t -> {
            t.step("play it on every shelf", ctx -> {
                VfxTest.glError();
                visitor(0, 0, 8, 180, false);
                VfxTest.play(ctx, ORIGIN.get(), Arrays.stream(SHELVES).map(shelf -> {
                    var emitter = VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath("haunted_shelf"));
                    emitter.getConfig().setRandomSeed((int) (shelf[0] * 31 + shelf[1]));
                    emitter.transform().position(new Vector3f((float) shelf[0], -0.5f, (float) shelf[1]));
                    emitter.transform().rotation(new Quaternionf().rotationY((float) Math.toRadians(shelf[2])));
                    return emitter;
                }).toArray(IFXObject[]::new));
            });
            shots(t, "books", 1);
            walk(t, "books_come", null, 50, 2, 0, 6, 0, -4);
            for (int i = 0; i < 12; i++) t.ticks(3).screenshot("books_whirl_%02d".formatted(i));
            walk(t, "books_along", null, 24, 4, 0, -4, 5, -4);
            t.server("from the middle", sc -> look(sc.player(), at(0, 2.2, -0.5), at(5, 1.6, -5)));
            for (int i = 0; i < 6; i++) t.ticks(3).screenshot("books_near_%d".formatted(i));
            t.server("step back", sc -> look(sc.player(), at(-0.5, 3.4, 5.5), at(0, 1.5, -5)));
            walk(t, "books_leave", null, 40, 4, 5, -4, 1, 11);
            for (int i = 0; i < 12; i++) t.ticks(7).screenshot("books_back_%02d".formatted(i));
            t.step("stop", ctx -> {
                VfxTest.stop();
                leave();
            });
        });
    }

    // ---- 31 ----------------------------------------------------------------------------------

    /** Where the middle of the cave is and how wide it is, from the way in at 0 to its end at 1. */
    private static double[] cave(double z) {
        double[][] middles = {{26, 0, 6.5, 5}, {22, 0, 6.5, 4.6}, {13, -2, 7.1, 5.6}, {4, 2.2, 5.9, 5.8}, {-5, -1.8, 7.1, 6}, {-14, 0.6, 6.9, 5.6}, {-23, 0, 6.5, 4.6}, {-27, 0, 6.5, 3}};
        for (int i = 1; i < middles.length; i++) {
            if (z < middles[i][0] && i < middles.length - 1) continue;
            double t = Math.clamp((middles[i - 1][0] - z) / (middles[i - 1][0] - middles[i][0]), 0, 1);
            t = t * t * (3 - 2 * t);
            var is = new double[3];
            for (int k = 0; k < 3; k++) is[k] = middles[i - 1][k + 1] + (middles[i][k + 1] - middles[i - 1][k + 1]) * t;
            return is;
        }
        throw new IllegalStateException();
    }

    private static void flesh(ServerLevel level) {
        level.setDayTime(18000);
        var luck = new Random(3);
        for (int z = -30; z <= 30; z++) {
            var cave = cave(z);
            for (int x = -14; x <= 14; x++) for (int y = -1; y <= HIGH; y++) {
                double dx = x - cave[0], dy = (y - cave[1]) * 1.05;
                double lumps = 0.7 * Math.sin(x * 0.7 + z * 0.5) * Math.sin(y * 0.8 - z * 0.35) + 0.5 * Math.sin(z * 0.9 + y * 0.6);
                double wide = cave[2] + 1.1 + lumps, far = Math.hypot(dx, dy);
                if (far < wide && z > -28) continue;
                if (far > wide + 2.6) continue;
                boolean end = z < -26;
                int kind = luck.nextInt(12);
                set(level, ORIGIN.get().offset(x, y, z), (end ? Blocks.SHROOMLIGHT : kind == 0 ? Blocks.CRIMSON_HYPHAE : kind < 3 ? Blocks.RED_TERRACOTTA : Blocks.NETHER_WART_BLOCK).defaultBlockState());
            }
        }
        for (int z = 24; z >= -24; z -= 6) {
            set(level, ORIGIN.get().offset((int) Math.round(cave(z)[0]), 6, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, z < -14 ? 14 : 8));
        }
        // what grows across it, thick at both ends
        double[][] roots = {{-3, 14, 2.5, 11}, {4, 6, 5.5, -3}, {-5, -2, -1, -9}, {5.5, -8, 1, -13}, {-4.5, 8, -6, 0}, {1, -3, 6, -8}, {-1, -11, -5.5, -16}};
        for (var root : roots) {
            double lean = luck.nextDouble() * 6;
            for (double t = 0; t <= 1; t += 0.02) {
                double x = root[0] + (root[2] - root[0]) * t + Math.sin(t * 5 + lean) * 1.1, z = root[1] + (root[3] - root[1]) * t + Math.cos(t * 4 + lean);
                double y = -1 + 15 * t, thick = 0.35 + 1.1 * Math.pow(Math.abs(t - 0.5) * 2, 3);
                for (int bx = (int) Math.floor(x - thick); bx <= x + thick; bx++) for (int bz = (int) Math.floor(z - thick); bz <= z + thick; bz++) {
                    if (Math.hypot(bx - x, bz - z) <= thick + 0.3) set(level, ORIGIN.get().offset(bx, (int) Math.round(y), bz), Blocks.CRIMSON_HYPHAE.defaultBlockState());
                }
            }
        }
    }

    private static void swimmer(ScenarioBuilder t, double x, double y, double z, float turn) {
        t.server("somebody swims", sc -> sc.level().getEntitiesOfClass(Mob.class, new AABB(ORIGIN.get()).inflate(40)).forEach(mob -> {
            var to = at(x, y, z);
            mob.moveTo(to.x, to.y, to.z, turn, 0);
            mob.setYBodyRot(turn);
            mob.setYHeadRot(turn);
        }));
    }

    private static void cells(ScenarioBuilder s) {
        build(s, "a cave of flesh", VfxSwarmTargets::flesh, new Vec3(-1, 6.8, 12), new Vec3(0.5, 6.4, -8));
        builds(s, "swimming_cells");
        film(s, "cells", t -> {
            t.step("play it", ctx -> {
                VfxTest.glError();
                VfxTest.play(ctx, ORIGIN.get().offset(0, 6, 22), VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath("swimming_cells")));
            });
            shots(t, "cells", 1, 2, 4, 6, 8, 10);
            for (int i = 0; i <= 80; i++) {
                double way = i / 80.0;
                t.server("on through it", sc -> look(sc.player(), at(-1 + 2.6 * way, 6.8 - way, 12 - 15 * way), at(0.5 - way, 6.4, -8 - 12 * way))).ticks(1);
                if (i % 5 == 0) t.screenshot("cells_on_%02d".formatted(i));
            }
            for (int i = 0; i < 12; i++) t.ticks(3).screenshot("cells_there_%02d".formatted(i));
            t.server("somebody is there", sc -> {
                look(sc.player(), at(-1, 6.8, 12), at(0.5, 6.4, -8));
                stand(sc.level(), EntityType.GLOW_SQUID, 0.5, 4, 180);
            });
            for (int i = 0; i <= 60; i++) {
                double way = i / 60.0;
                swimmer(t, -0.6 + Math.sin(way * 5) * 0.8, 6.1 + Math.sin(way * 7) * 0.5, 7.5 - 6 * way, 180);
                t.ticks(1);
                if (i % 5 == 0) t.screenshot("cells_part_%02d".formatted(i));
            }
            t.server("back from the light", sc -> look(sc.player(), at(0.5, 6.5, -16), at(-1, 6.6, 0)));
            for (int i = 0; i < 4; i++) t.ticks(10).screenshot("cells_lit_%d".formatted(i));
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 43 ----------------------------------------------------------------------------------

    private static void darkHall(ServerLevel level) {
        level.setDayTime(18000);
        for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
            double far = Math.hypot(x, z);
            set(level, ORIGIN.get().offset(x, -1, z), (far > 6.5 ? Blocks.BLACK_CONCRETE : far > 5.4 ? Blocks.POLISHED_DEEPSLATE : Blocks.DEEPSLATE_TILES).defaultBlockState());
            if (Math.max(Math.abs(x), Math.abs(z)) == LONG) for (int y = 0; y < HIGH; y++) set(level, ORIGIN.get().offset(x, y, z), Blocks.BLACK_CONCRETE.defaultBlockState());
        }
        for (int i = 0; i < 8; i++) {
            var at = ORIGIN.get().offset((int) Math.round(Math.cos(i * Math.PI / 4) * 7), 0, (int) Math.round(Math.sin(i * Math.PI / 4) * 7));
            level.setBlock(at, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 5), Block.UPDATE_ALL);
        }
    }

    private static void scans(ScenarioBuilder s) {
        build(s, "a dark hall", VfxSwarmTargets::darkHall, new Vec3(0, 3.7, 6.2), new Vec3(0, 1.7, 0));
        builds(s, "scan_morph");
        film(s, "scans", t -> {
            play(t, "scan_morph");
            shots(t, "scans", 1.5f, 2.9f);
            for (int i = 0; i < 18; i++) shots(t, "scans", 3.1f + i * 0.2f);
            for (int i = 0; i <= 40; i++) {
                double turn = i / 40.0 * 0.8;
                t.server("round it", sc -> look(sc.player(), at(Math.sin(turn) * 6.2, 3.7, Math.cos(turn) * 6.2), at(0, 1.7, 0))).ticks(1);
                if (i % 10 == 0) t.screenshot("scans_round_%02d".formatted(i));
            }
            for (int i = 0; i < 18; i++) shots(t, "scans", 9.3f + i * 0.2f);
            t.server("close to it", sc -> look(sc.player(), at(1.5, 1.6, 4.2), at(0, 0.7, 0)));
            shots(t, "scans", 13.5f, 14.5f);
            t.server("stand back", sc -> look(sc.player(), at(0, 4, 8), at(0, 1, 0)));
            shots(t, "scans", 25.5f);
            for (int i = 0; i <= 24; i++) {
                float way = i / 24f;
                t.step("carry it", ctx -> VfxTest.playing().transform().localPosition(new Vector3f((float) Math.sin(way * Math.PI * 2) * 3.5f, (float) Math.sin(way * Math.PI) * 1.5f, 0))).ticks(1);
                if (i % 3 == 0) t.screenshot("scans_carried_%02d".formatted(i));
            }
            for (int i = 0; i < 3; i++) t.ticks(4).screenshot("scans_put_down_" + i);
            t.step("no more", ctx -> VfxTest.playing().remove(false));
            for (int i = 0; i < 6; i++) t.ticks(2).screenshot("scans_end_" + i);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 23 ----------------------------------------------------------------------------------

    private static void slab(ServerLevel level) {
        level.setDayTime(18000);
        var luck = new Random(23);
        for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
            double far = Math.hypot(x, z);
            int kind = luck.nextInt(8);
            set(level, ORIGIN.get().offset(x, -1, z), (far < 3.4 ? Blocks.POLISHED_DEEPSLATE : far < 4.4 ? Blocks.DEEPSLATE_BRICKS : kind < 3 ? Blocks.CRACKED_DEEPSLATE_TILES : kind < 5 ? Blocks.COBBLED_DEEPSLATE : Blocks.DEEPSLATE_TILES).defaultBlockState());
            if (far > 7 && luck.nextInt(26) == 0) set(level, ORIGIN.get().offset(x, 0, z), Blocks.COBBLED_DEEPSLATE_SLAB.defaultBlockState());
        }
        for (var at : new int[][]{{-7, -5, 9}, {7, -6, 12}, {-4, -10, 5}, {5, -11, 12}, {-11, 1, 12}, {11, 0, 4}}) {
            for (int y = 0; y < at[2]; y++) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
                if (y < at[2] - 1 || luck.nextBoolean()) set(level, ORIGIN.get().offset(at[0] + x, y, at[1] + z), Blocks.DEEPSLATE_BRICKS.defaultBlockState());
            }
        }
        for (int x = -12; x <= 12; x += 6) for (int z = -12; z <= 12; z += 6) level.setBlock(ORIGIN.get().offset(x, 5, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 5), Block.UPDATE_ALL);
        set(level, ORIGIN.get().offset(2, 0, 1), Blocks.COBBLED_DEEPSLATE_SLAB.defaultBlockState());
        set(level, ORIGIN.get().offset(-2, 0, -2), Blocks.DEEPSLATE_BRICK_STAIRS.defaultBlockState());
    }

    private static void ribbons(ScenarioBuilder s) {
        build(s, "a broken yard", VfxSwarmTargets::slab, new Vec3(0.3, 2.9, 3.9), new Vec3(0, 0.6, 0));
        builds(s, "fire_ribbons");
        film(s, "ribbons", t -> {
            play(t, "fire_ribbons");
            for (int i = 0; i < 48; i++) shots(t, "ribbons", 0.1f + i * 0.1f);
            for (int i = 0; i <= 30; i++) {
                float way = i / 30f;
                t.step("carry it", ctx -> VfxTest.playing().transform().localPosition(new Vector3f((float) Math.sin(way * Math.PI * 2) * 2, 0, 0))).ticks(1);
                if (i % 3 == 0) t.screenshot("ribbons_carried_%02d".formatted(i));
            }
            t.step("no more", ctx -> VfxTest.playing().remove(false));
            for (int i = 0; i < 8; i++) t.ticks(2).screenshot("ribbons_end_" + i);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }
}
