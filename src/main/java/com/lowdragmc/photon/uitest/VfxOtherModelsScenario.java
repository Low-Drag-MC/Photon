package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BlocksModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BrokenModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector3i;

/** Effects made for one model, given others while they play. */
@LDLRegisterClient(name = "vfx_other_models", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxOtherModelsScenario implements UIScenario {
    private static final Vector3i HOUSE = new Vector3i(9, 0, -6);
    /** Which of the emitters of the graph that is. */
    private static final int STATUE = 2;

    @Override
    public void define(ScenarioBuilder s) {
        VfxTargetsScenario.build(s, "a floor, and a small house beside it", level -> {
            level.setDayTime(5000);
            var origin = VfxTargetsScenario.ORIGIN.get();
            for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) VfxTargetsScenario.set(level, origin.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState());
            for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) for (int y = 0; y < 3; y++) {
                boolean wall = x != 1 || z != 1, corner = x != 1 && z != 1;
                if (y == 2 || wall) VfxTargetsScenario.set(level, origin.offset(HOUSE.x + x, y, HOUSE.z + z),
                        (y == 2 ? Blocks.BRICKS : corner ? Blocks.OAK_LOG : y == 1 ? Blocks.GLASS : Blocks.OAK_PLANKS).defaultBlockState());
            }
        }, new Vec3(1.6, 1.9, 4.4), new Vec3(0, 1.1, 0));

        var models = new LinkedHashMap<String, IModelSource>();
        models.put("its own", null);
        models.put("iron golem", new EntityModelSource(EntityModelSource.Whose.Nobody, 0, EntityType.IRON_GOLEM));
        models.put("villager", new EntityModelSource(EntityModelSource.Whose.Nobody, 0, EntityType.VILLAGER));
        models.put("anvil", new JsonModelSource(ResourceLocation.parse("minecraft:block/anvil")));
        models.put("house", new BlocksModelSource(new Vector3i(3, 3, 3), new Vector3i()).setAway(new Vector3i(HOUSE.x + 1, -1, HOUSE.z + 1)));
        models.forEach((name, model) -> {
            broken(s, name, model);
            petals(s, name, model);
        });
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> VfxTest.clean())
                .server("put the player back", sc -> {
                    VfxTargetsScenario.clear(sc.level());
                    LightSite.release(sc.player());
                });
    }

    private static void play(TestContext ctx, String preset) {
        VfxTest.glError();
        VfxTest.play(ctx, VfxTargetsScenario.ORIGIN.get().above(), VfxTest.emitter(VFXPresets.path(preset)));
    }

    private static void at(ScenarioBuilder s, double moment) {
        s.waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment);
    }

    private static void broken(ScenarioBuilder s, String name, IModelSource model) {
        s.step("break " + name, ctx -> {
            play(ctx, "breaking_statue");
            var runtime = VfxTest.playing().getRuntime();
            runtime.setVariable("hitsPerSecond", 0f);
            if (model == null) return;
            var broken = new BrokenModelSource(model, 300);
            long start = System.nanoTime();
            broken.getMesh();
            ctx.log("cutting " + name + ": " + (System.nanoTime() - start) / 1_000_000 + " ms");
            runtime.setVariable("mesh", broken);
        });
        at(s, 0.5);
        s.step("nothing falls by itself", ctx -> {
            var pieces = VfxSim.particles(VfxTest.playing().instance(), STATUE);
            ctx.check(name + ": is in pieces", pieces.size() > 200, "> 200", pieces.size());
            ctx.check(name + ": all hold", pieces.stream().allMatch(piece -> piece.get("sinceRelease") < 0), 0, pieces.stream().filter(piece -> piece.get("sinceRelease") >= 0).count());
        }).screenshot("break_" + name.replace(' ', '_') + "_1");
        for (int i = 0; i < 6; i++) {
            int shot = i;
            s.step("hit it", ctx -> {
                var place = VfxTargetsScenario.at((shot % 3 - 1) * 0.3, 1.2 + shot * 0.12, 0.2);
                VfxTest.playing().send("hit", 1, new Vector3d(place.x, place.y, place.z), Map.of("velocity", new Vector3f(-6, 0, -40)));
            }).ticks(3);
        }
        s.screenshot("break_" + name.replace(' ', '_') + "_2").ticks(24).screenshot("break_" + name.replace(' ', '_') + "_3").step("stop", ctx -> VfxTest.stop());
    }

    private static void petals(ScenarioBuilder s, String name, IModelSource model) {
        s.step("scatter " + name, ctx -> {
            play(ctx, "gommage");
            if (model != null) VfxTest.playing().getRuntime().setVariable("creature", model);
        });
        for (var moment : new double[]{0.5, 2.6, 4}) {
            at(s, moment);
            s.screenshot("petals_" + name.replace(' ', '_') + "_" + moment);
        }
        s.step("stop", ctx -> VfxTest.stop());
    }
}
