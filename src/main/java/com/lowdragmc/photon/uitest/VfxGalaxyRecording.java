package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.GradientValue;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIRecording;
import com.lowdragmc.photon.PhotonConfig;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxBuildRecording.*;

/** The galaxy over a pool at night: as it is, with a shader pack, and with other values in its variables. */
@LDLRegisterClient(name = "vfx_galaxy", group = "photon_tools", registry = UIRecording.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxGalaxyRecording implements UIRecording {
    private static final String PACK = System.getProperty("photon.film.pack", "ComplementaryReimagined_r5.5.1.zip");
    private static final int[][] SKIES = {
            {0x003C6CFF, 0xFF3C8CFF, 0xFF5E70FF, 0xFFA85CF0, 0xFFFF4FA0, 0xFFFF7A78, 0xFFFFA868, 0xFFFFF0D8, 0x00FFF0D8},
            {0x00103CC0, 0xFF1048D8, 0xFF0C8CE0, 0xFF0CB0B4, 0xFF14B87C, 0xFF30A858, 0xFF689838, 0xFF8C8838, 0x008C8838},
            {0x00600C40, 0xFF98103C, 0xFFC81C34, 0xFFDC3820, 0xFFD85418, 0xFFC06818, 0xFFA87020, 0xFF987038, 0x00987038}};

    @Override
    public void configure(ScenarioOptions options) {
        options.requiresWorld(true).scenarioTimeoutMs(900_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        String colours = named("Colors", "配色"), arms = named("Arms", "旋臂");
        VfxTargetsScenario.filming = true;
        VfxTargetsScenario.build(s, "a pool at night", VfxGalaxy::pool, new Vec3(0.8, 2.6, 13), new Vec3(0, 4.4, 0));
        s.server("somebody", sc -> {
            VfxTargetsScenario.stand(sc.level(), EntityType.VILLAGER, -0.45, 7.2, 180);
            VfxTargetsScenario.stand(sc.level(), EntityType.CAT, 0.75, 7.0, 170);
        });
        for (boolean lit : new boolean[]{false, true}) {
            s.step("the picture", ctx -> {
                LightTestConfig.selectShaderPack(lit ? PACK : null);
                LightTestConfig.set(PhotonConfig.INSTANCE.fxInShaderPack, Boolean.TRUE);
                LightTestConfig.set(ctx.mc().options.fov(), 65);
                ctx.mc().options.hideGui = true;
                VfxTest.stop();
            }).ticks(lit ? 100 : 20);
            s.take(lit ? "lit" : "plain", options -> options.size(1920, 1080).cursor(false).noPoster(), t -> {
                t.step("play", ctx -> {
                    var emitter = VfxTest.emitter(VfxTest.save("galaxy", VfxGalaxy.load("variables")));
                    emitter.transform().localPosition(new Vector3f(0, 6.6f, -2.5f));
                    emitter.transform().localScale(new Vector3f(1.95f));
                    emitter.transform().localRotation(new Quaternionf().rotateX((float) Math.toRadians(56)).rotateZ((float) Math.toRadians(-14)));
                    VfxTest.play(ctx, VfxTargetsScenario.ORIGIN.get(), emitter);
                });
                t.timeoutMs(60_000).waitUntil("it is there", ctx -> VfxTest.isPlaying() && VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() > 8);
                mark(t, "glide");
                VfxTargetsScenario.glides(t, "over the pier", 8, 1, way -> stare(way * 0.5f));
                mark(t, "variables");
                if (lit) for (int i = 1; i < 3; i++) {
                    int next = i;
                    t.step("others", ctx -> VfxTest.playing().getRuntime().setVariable(arms, next == 1 ? 3 : 5));
                    mark(t, "sky " + i);
                    VfxTargetsScenario.glides(t, "another sky " + i, 10, 1, way -> {
                        VfxTest.playing().getRuntime().setVariable(colours, between(SKIES[next - 1], SKIES[next], Math.min(way * 4, 1)));
                        stare(0.5f + (next - 1 + way) * 0.25f);
                    });
                }
                mark(t, "end");
            });
        }
        s.teardown("clean up", ctx -> {
            ctx.mc().options.hideGui = false;
            VfxTargetsScenario.filming = false;
            VfxTest.clean();
            LightTestConfig.restore();
        }).server("put the player back", sc -> {
            VfxTargetsScenario.clear(sc.level());
            LightSite.release(sc.player());
        });
    }

    private static void stare(float way) {
        double angle = Math.toRadians(94 + 36 * way), far = 14 - 3.4 * way;
        VfxTargetsScenario.stare(VfxTargetsScenario.at(Math.cos(angle) * far, 2.7 - 0.9 * way, Math.sin(angle) * far), VfxTargetsScenario.at(0, 5.5, 0));
    }

    private static GradientValue between(int[] from, int[] to, float way) {
        float share = way * way * (3 - 2 * way);
        var colours = new int[from.length];
        for (int i = 0; i < colours.length; i++) colours[i] = FastColor.ARGB32.lerp(share, from[i], to[i]);
        return new GradientValue(new GradientColor(colours), RenderTypeGraphTypes.BlendMode.BLEND);
    }
}
