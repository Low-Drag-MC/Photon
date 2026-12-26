package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.IrisCompositeMode;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import net.minecraft.world.level.GameRules;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Iris rebuilds its pipeline and every render target without a resource reload: the R key
 * ({@code Iris.reload()}) and shaders off/on. FX playing across either must still reach the frame.
 * Packs missing from {@code shaderpacks/} are skipped.
 */
@LDLRegisterClient(name = "iris_reload_fx", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class IrisReloadScenario implements UIScenario {
    private static final int LOAD_WAIT_FRAMES = 600;
    private static final int MIN_DRAWN_PIXELS = 5_000;

    /**
     * @param mode   null lets the resolver decide
     * @param inside whether they are to become part of the pack's picture, not to go over the finished frame
     */
    private record Setup(String tag, String pack, @Nullable IrisCompositeMode mode, boolean inside) {
        IrisCompositeMode expected() {
            return mode == null ? IrisCompositeMode.AFTER_PACK : mode;
        }
    }

    private static final List<Setup> SETUPS = List.of(
            new Setup("bsl", "BSL_v10.1.3.zip", null, true),
            new Setup("bsl_over", "BSL_v10.1.3.zip", null, false),
            new Setup("bsl_in_place", "BSL_v10.1.3.zip", IrisCompositeMode.PREMULTIPLIED_ACCUM, false),
            new Setup("solas", "Solas Shader V3.6.zip", null, true),
            new Setup("photon_pack", "photon_v1.3b.zip", null, true),
            new Setup("photon_pack_in_place", "photon_v1.3b.zip", IrisCompositeMode.PREMULTIPLIED_ACCUM, false));

    private static final AtomicReference<Long> DAY_TIME = new AtomicReference<>();
    private static final AtomicReference<Boolean> DAYLIGHT = new AtomicReference<>(true);

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(600_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("hide the gui", ctx -> {
                    ctx.put("hideGui", ctx.mc().options.hideGui);
                    ctx.mc().options.hideGui = true;
                })
                .server("pin the sun at noon", sc -> {
                    var level = sc.level();
                    DAY_TIME.set(level.getDayTime());
                    DAYLIGHT.set(level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT));
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                    level.setDayTime(6000);
                })
                .ticks(2)
                .waitUntil("noon reached the client", ctx -> ctx.mc().level != null
                        && Math.abs(ctx.mc().level.getDayTime() % 24000 - 6000) < 40)
                .ticks(10)
                .step("look down at the ground ahead", ctx -> {
                    var player = ctx.requirePlayer();
                    player.setXRot(20);
                    player.xRotO = 20;
                    player.yRotO = player.getYRot();
                });

        for (var setup : SETUPS) {
            String tag = setup.tag();
            String pack = setup.pack();
            if (!LightTestConfig.hasShaderPack(pack)) continue;
            int[] waited = {0};
            s.step("load " + tag, ctx -> {
                        waited[0] = 0;
                        IrisCompat.setModeOverride(setup.mode());
                        LightTestConfig.set(PhotonConfig.INSTANCE.fxInShaderPack, setup.inside());
                        LightTestConfig.selectShaderPack(pack);
                    })
                    .step("wait for " + tag, ctx -> {
                        if (!IrisCompat.isUsingShaderPack() && ++waited[0] < LOAD_WAIT_FRAMES) ctx.repeat(tag);
                    })
                    .timeoutMs(30_000)
                    .frames(120)
                    .screenshot("irisreload_empty_loaded_" + tag)
                    .step("start the quad (" + tag + ")", IrisReloadScenario::start)
                    .frames(10)
                    .screenshot("irisreload_fx_loaded_" + tag)
                    .step("record the mode (" + tag + ")", ctx -> {
                        var target = IrisCompat.diagnosticsTarget();
                        ctx.put("mode_" + tag, target == null ? "none" : target.compositeMode().name());
                    })
                    // the R key
                    .step("reload the pack (" + tag + ")", ctx -> LightTestConfig.selectShaderPack(pack))
                    .frames(120)
                    .screenshot("irisreload_fx_reloaded_" + tag)
                    .step("stop the quad after the reload (" + tag + ")", IrisReloadScenario::stop)
                    .frames(10)
                    .screenshot("irisreload_empty_reloaded_" + tag)
                    .step("restart the quad (" + tag + ")", IrisReloadScenario::start)
                    .frames(10)
                    .step("shaders off (" + tag + ")", ctx -> LightTestConfig.selectShaderPack(null))
                    .frames(10)
                    .step("shaders back on (" + tag + ")", ctx -> {
                        waited[0] = 0;
                        LightTestConfig.selectShaderPack(pack);
                    })
                    .frames(120)
                    .step("wait until the pack takes it in (" + tag + ")", ctx -> {
                        if (setup.inside() && !isTakenIn() && ++waited[0] < LOAD_WAIT_FRAMES) ctx.repeat(tag);
                    })
                    .timeoutMs(30_000)
                    .step("record how (" + tag + ")", ctx -> ctx.put("taken_" + tag, isTakenIn()))
                    .screenshot("irisreload_fx_toggled_" + tag)
                    .step("stop the quad after the toggle (" + tag + ")", IrisReloadScenario::stop)
                    .frames(10)
                    .screenshot("irisreload_empty_toggled_" + tag)
                    .step("the pictures (" + tag + ")", ctx -> compare(ctx, setup));
        }

        s.teardown("stop any effect", IrisReloadScenario::stop)
                .teardown("restore", ctx -> {
                    Boolean hideGui = ctx.get("hideGui");
                    ctx.mc().options.hideGui = hideGui != null && hideGui;
                    ctx.requirePlayer().setXRot(0);
                    IrisCompat.setModeOverride(null);
                    LightTestConfig.restore();
                })
                .teardownServer("let the sun move again", sc -> {
                    if (DAY_TIME.get() == null) return;
                    var level = sc.level();
                    level.setDayTime(DAY_TIME.get());
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(DAYLIGHT.get(), level.getServer());
                    DAY_TIME.set(null);
                });
    }

    private static boolean isTakenIn() {
        return String.valueOf(IrisCompat.packSceneStatus()).startsWith("before");
    }

    private static void start(TestContext ctx) {
        stop(ctx);
        var material = new KilaMaterial();
        material.worldLight = false;
        material.fog = false;
        material.main.texture.texture = KilaTextures.WHITE;
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setLooping(true);
        config.setDuration(200);
        config.setStartLifetime(NumberFunction.constant(200));
        config.setStartSpeed(NumberFunction.constant(0));
        config.setStartSize(new NumberFunction3(1.4, 1.4, 1.4));
        config.setMaxParticles(1);
        config.shape.setScale(new NumberFunction3(0, 0, 0));
        config.emission.setEmissionRate(NumberFunction.constant(0));
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.setCount(NumberFunction.constant(1));
        burst.cycles = 1;
        config.emission.getBursts().add(burst);
        config.renderer.getMaterials().clear();
        config.renderer.getMaterials().add(new MaterialSetting(material));
        var fx = new FX();
        fx.getFxData().objects().add(emitter);
        var player = ctx.requirePlayer();
        var pos = player.blockPosition().relative(player.getDirection(), 3);
        var executor = new BlockEffectExecutor(fx, player.level(), pos);
        executor.setOffset(0.5, 0.9, 0.5);
        executor.setAllowMulti(false);
        executor.start();
        ctx.put("executor", executor);
    }

    private static void stop(TestContext ctx) {
        var executor = ctx.<BlockEffectExecutor>get("executor");
        if (executor != null && executor.getRuntime() != null) {
            executor.getRuntime().destroy(true);
        }
        ctx.state().remove("executor");
    }

    /** Pixels the quad changed, against the empty scene captured right after it. */
    private static int drawn(TestContext ctx, String stage, String tag) {
        var fx = ScreenshotCompare.load(ctx, "irisreload_fx_" + stage + "_" + tag);
        var empty = ScreenshotCompare.load(ctx, "irisreload_empty_" + stage + "_" + tag);
        ctx.require("the " + stage + " captures exist (" + tag + ")", fx != null && empty != null);
        var window = ctx.mc().getWindow();
        var region = new ScreenshotCompare.Region(window.getWidth() / 6, window.getHeight() / 8,
                window.getWidth() * 5 / 6, window.getHeight() * 3 / 4);
        return fx.diff(empty, 60, region).count();
    }

    private static void compare(TestContext ctx, Setup setup) {
        String tag = setup.tag();
        String mode = ctx.get("mode_" + tag);
        ctx.check("the layer goes where it should (" + tag + ")", setup.expected().name().equals(mode),
                setup.expected().name(), mode);
        boolean taken = ctx.get("taken_" + tag);
        // it also counts as such while that is not known yet
        ctx.check("the pack's own picture takes it in (" + tag + ")", taken == setup.inside(), setup.inside(), taken);
        int loaded = drawn(ctx, "loaded", tag);
        ctx.require("the quad is on screen before any reload (" + tag + ")", loaded > MIN_DRAWN_PIXELS);
        int reloaded = drawn(ctx, "reloaded", tag);
        ctx.check("the quad survives the R key (" + tag + ")", reloaded > loaded / 2,
                "> " + loaded / 2 + " px", reloaded + " px");
        int toggled = drawn(ctx, "toggled", tag);
        ctx.check("the quad survives shaders off and on (" + tag + ")", toggled > loaded / 2,
                "> " + loaded / 2 + " px", toggled + " px");
    }
}
