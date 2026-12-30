package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.IrisCompositeMode;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import net.minecraft.world.level.GameRules;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Stacked screen distortion under shader packs: stacks only under AFTER_PACK. Packs missing from
 * {@code shaderpacks/} are skipped. Writes {@code stack_pack.md}.
 */
@LDLRegisterClient(name = "kila_stack_pack", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class KilaStackPackScenario implements UIScenario {
    private static final int LOAD_WAIT_FRAMES = 600;
    private static final long SETTLE_MILLIS = 5_000;
    private static final double SIZE = 1.4;
    private static final int MIN_DRAWN_PIXELS = 5_000;

    /** {@code mode} null lets the resolver classify the pack. */
    private record Setup(String tag, String pack, @Nullable IrisCompositeMode mode) {
    }

    private record Round(String tag, Supplier<KilaMaterial> material) {
    }

    private static final List<Setup> SETUPS = List.of(
            new Setup("bsl_auto", "BSL_v10.1.3.zip", null),
            new Setup("bsl_in_place", "BSL_v10.1.3.zip", IrisCompositeMode.PREMULTIPLIED_ACCUM),
            new Setup("kappa_auto", "Kappa_v5.4_T2.zip", null));

    private static final List<Round> ROUNDS = List.of(
            new Round("solid", KilaStackPackScenario::solid),
            new Round("still_stack", () -> haze(0, true)),
            new Round("moving_stack", () -> haze(0.06f, true)),
            new Round("still_plain", () -> haze(0, false)),
            new Round("moving_plain", () -> haze(0.06f, false)));

    private static final AtomicReference<Long> DAY_TIME = new AtomicReference<>();
    private static final AtomicReference<Boolean> DAYLIGHT = new AtomicReference<>(true);
    private static final List<String> ROWS = new ArrayList<>();

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(600_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("hide the gui", ctx -> {
                    ctx.mc().options.hideGui = true;
                    ROWS.clear();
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
            if (!LightTestConfig.hasShaderPack(setup.pack())) continue;
            int[] waited = {0};
            s.step("load " + setup.tag(), ctx -> {
                        waited[0] = 0;
                        IrisCompat.setModeOverride(setup.mode());
                        LightTestConfig.selectShaderPack(setup.pack());
                    })
                    .step("wait for " + setup.tag(), ctx -> {
                        if (!IrisCompat.isUsingShaderPack() && ++waited[0] < LOAD_WAIT_FRAMES) ctx.repeat(setup.tag());
                    })
                    // settling, not a speed check: a freshly loaded pack draws its first frames slowly
                    .timeoutMs(30_000)
                    .frames(120);
            IrisPackSceneScenario.settle(s, setup.tag(), SETTLE_MILLIS);
            s.screenshot("sp_base_" + setup.tag());
            for (var round : ROUNDS) {
                String name = round.tag() + "_" + setup.tag();
                s.screenshot("sp_before_" + name)
                        .step("start " + name, ctx -> start(ctx, round.material().get()))
                        .frames(10)
                        .screenshot("sp_" + name)
                        .step("after " + name, ctx -> {
                            ctx.put("stacking_" + name, ctx.<KilaMaterial>get("material").screenDistortion.stacking);
                            var target = IrisCompat.diagnosticsTarget();
                            ctx.put("mode_" + setup.tag(), target == null ? "none" : target.compositeMode().name());
                        })
                        .step("stop " + name, KilaStackPackScenario::stop)
                        // drawn into the pack's picture, it stays in the pack's temporal history for a while: what is
                        // white all over the longest, and what comes next is held against the picture without it
                        .frames(round.tag().equals("solid") ? 240 : 60);
            }
            s.step("the pictures (" + setup.tag() + ")", ctx -> compare(ctx, setup));
        }

        s.step("write the table", KilaStackPackScenario::writeTable)
                .teardown("stop any effect", KilaStackPackScenario::stop)
                .teardown("restore", ctx -> {
                    ctx.mc().options.hideGui = false;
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

    private static KilaMaterial unlit() {
        var material = new KilaMaterial();
        material.worldLight = false;
        material.fog = false;
        material.main.texture.texture = KilaTextures.WHITE;
        return material;
    }

    private static KilaMaterial solid() {
        return unlit();
    }

    /** Held still, so captures compare. */
    private static KilaMaterial haze(float strength, boolean stack) {
        var material = unlit();
        material.screenDistortion.setEnable(true);
        material.screenDistortion.texture.noise(KilaTexture.Noise.GRADIENT, 3);
        material.screenDistortion.texture.scroll(0, 0);
        material.screenDistortion.strength.value = strength;
        material.screenDistortion.stack = stack;
        return material;
    }

    private static void start(TestContext ctx, KilaMaterial material) {
        stop(ctx);
        ctx.put("material", material);
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setLooping(true);
        config.setDuration(200);
        config.setStartLifetime(NumberFunction.constant(200));
        config.setStartSpeed(NumberFunction.constant(0));
        config.setStartSize(new NumberFunction3(SIZE, SIZE, SIZE));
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

    private static ScreenshotCompare capture(TestContext ctx, String name) {
        var capture = ScreenshotCompare.load(ctx, "sp_" + name);
        ctx.require("the " + name + " capture exists", capture != null);
        return capture;
    }

    private static void compare(TestContext ctx, Setup setup) {
        String tag = setup.tag();
        var window = ctx.mc().getWindow();
        var region = new ScreenshotCompare.Region(window.getWidth() / 6, window.getHeight() / 8,
                window.getWidth() * 5 / 6, window.getHeight() * 3 / 4);
        var base = capture(ctx, "base_" + tag);
        var located = capture(ctx, "solid_" + tag).diff(base, 60, region);
        ctx.require("the solid quad is on screen (" + tag + ")",
                located.changed() != null && located.count() > MIN_DRAWN_PIXELS);
        var quad = located.changed();
        var inside = new ScreenshotCompare.Region(quad.left() + 4, quad.top() + 4, quad.right() - 4, quad.bottom() - 4);
        // packs animate clouds and jitter TAA: weigh changes inside the quad against a box beside it. And their eye
        // adaptation is still settling when the base is taken, brightening every capture after it: that drift is
        // measured beside too
        var beside = beside(inside, window.getWidth());

        String mode = ctx.get("mode_" + tag);
        boolean afterPack = IrisCompositeMode.AFTER_PACK.name().equals(mode);
        boolean stacking = ctx.<Boolean>get("stacking_moving_stack_" + tag);
        ctx.check("stacks exactly when the layer lands after the pack (" + tag + ", " + mode + ")",
                stacking == afterPack, afterPack, stacking);

        var stillStack = capture(ctx, "still_stack_" + tag);
        var stillPlain = capture(ctx, "still_plain_" + tag);
        var movingStack = capture(ctx, "moving_stack_" + tag);
        var movingPlain = capture(ctx, "moving_plain_" + tag);
        // against what was there right before: a pack's exposure and temporal history have moved on since the base
        var beforeStill = capture(ctx, "before_still_stack_" + tag);
        var beforeMoving = capture(ctx, "before_moving_stack_" + tag);
        int stillStackIn = stillStack.diff(beforeStill, 12, inside, beside).count();
        int stillStackBeside = stillStack.diff(beforeStill, 12, beside, beside).count();
        int stillPlainIn = stillPlain.diff(capture(ctx, "before_still_plain_" + tag), 12, inside, beside).count();
        int movingStackIn = movingStack.diff(beforeMoving, 12, inside, beside).count();
        int movingStackBeside = movingStack.diff(beforeMoving, 12, beside, beside).count();
        int movingPlainIn = movingPlain.diff(capture(ctx, "before_moving_plain_" + tag), 12, inside, beside).count();

        ctx.check("the stacked haze bends the frame (" + tag + ")", movingStackIn > movingStackBeside * 2 + 2000,
                "> " + (movingStackBeside * 2 + 2000) + " px", movingStackIn + " px");
        if (stacking) {
            // the far edge of the ground is a line across it that may be a pixel higher or lower in any frame
            int most = stillStackBeside * 3 / 2 + inside.right() - inside.left();
            ctx.check("a still stacked haze leaves the finished frame alone (" + tag + ")",
                    stillStackIn < most, "< " + most + " px", stillStackIn + " px");
        } else {
            int apart = movingStack.diff(movingPlain, 12, inside, beside).count();
            int apartBeside = movingStack.diff(movingPlain, 12, beside, beside).count();
            ctx.check("off the after-pack path a stacked haze draws as an unstacked one (" + tag + ")",
                    apart < apartBeside * 3 / 2 + movingPlainIn / 10 + 50,
                    "< " + (apartBeside * 3 / 2 + movingPlainIn / 10 + 50) + " px", apart + " px");
        }
        ROWS.add("| %s | %s | %s | %s | %d | %d | %d | %d | %d | %d |".formatted(tag, setup.pack(), mode,
                stacking, (inside.right() - inside.left()) * (inside.bottom() - inside.top()), stillStackBeside,
                stillStackIn, stillPlainIn, movingStackIn, movingPlainIn));
    }

    /** {@code box} moved sideways, onto the same mix of sky and ground. */
    private static ScreenshotCompare.Region beside(ScreenshotCompare.Region box, int screenWidth) {
        int width = box.right() - box.left();
        int left = box.right() + width / 4;
        if (left + width > screenWidth) left = Math.max(0, box.left() - width - width / 4);
        return new ScreenshotCompare.Region(left, box.top(), left + width, box.bottom());
    }

    private static void writeTable(TestContext ctx) {
        var text = new StringBuilder("# Stacked screen distortion under shader packs\n\n")
                .append("Pixels inside the quad that differ from the empty scene (threshold 12). \"still\" is strength 0: ")
                .append("ideally invisible. \"beside\" is the still stacked capture in a same-sized box next to the quad.\n\n")
                .append("| setup | pack | mode | stacking | quad px | beside | still stack | still plain | moving stack | moving plain |\n")
                .append("|---|---|---|---|---|---|---|---|---|---|\n");
        ROWS.forEach(row -> text.append(row).append('\n'));
        var file = ctx.outDir().resolve("stack_pack.md");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text.toString());
        } catch (IOException e) {
            ctx.check("table written", false, file.toString(), e.getMessage());
        }
    }
}
