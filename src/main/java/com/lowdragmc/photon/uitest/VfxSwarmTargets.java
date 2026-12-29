package com.lowdragmc.photon.uitest;

import static com.lowdragmc.photon.uitest.VfxTargetsScenario.*;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The scenes of {@link VfxTargetsScenario} for the presets with many that act on each other. */
final class VfxSwarmTargets {
    private VfxSwarmTargets() {
    }

    static void put(Map<String, Consumer<ScenarioBuilder>> scenes) {
        scenes.put("balls", VfxSwarmTargets::balls);
        scenes.put("picture", VfxSwarmTargets::picture);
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
}
