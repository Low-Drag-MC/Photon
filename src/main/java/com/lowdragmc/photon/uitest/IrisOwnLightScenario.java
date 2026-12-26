package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import com.lowdragmc.photon.client.light.DynamicLight;
import com.lowdragmc.photon.client.light.PhotonLights;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.function.Consumer;

/**
 * A wall that glows by itself in a layer beneath the effects, lit by a dynamic light: what else is laid beneath the
 * effects, over it or under it, must not change how it is lit.
 */
@LDLRegisterClient(name = "iris_own_light", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class IrisOwnLightScenario implements UIScenario {
    private static final int LOAD_WAIT_FRAMES = 1200;
    private static final float[] GLOW = {.1f, .02f, .25f, 1}, NOTHING = {0, 0, 0, 1};

    private enum Laid {ALONE, UNDER_NOTHING, OVER_NOTHING}

    private static boolean asking;
    private static Laid laid;
    private static HDRTarget glow, nothing;

    private static final Consumer<RenderLevelStageEvent> SUBMIT = event -> {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !asking) return;
        var plan = PackScene.planned();
        if (plan == null || laid == null) return;
        if (glow == null || glow.width != plan.width() || glow.height != plan.height()) {
            int bound = GlStateManager.getBoundFramebuffer();
            forget();
            glow = filled(plan, GLOW);
            nothing = filled(plan, NOTHING);
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        }
        if (laid == Laid.OVER_NOTHING) submit(nothing);
        submit(glow);
        if (laid == Laid.UNDER_NOTHING) submit(nothing);
    };

    private static void submit(HDRTarget layer) {
        PackScene.submit(PackScene.EFFECTS - 1, layer.getColorTextureId(), PackScene.LayerAlpha.SEEN_THROUGH, () -> {
        });
    }

    private static HDRTarget filled(PackScene.Plan plan, float[] color) {
        var layer = new HDRTarget(plan.width(), plan.height(), GL11.GL_LINEAR, false);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, layer.frameBufferId);
        RenderSystem.colorMask(true, true, true, true);
        GL30.glClearBufferfv(GL11.GL_COLOR, 0, color);
        return layer;
    }

    private static void forget() {
        if (glow != null) glow.destroyBuffers();
        if (nothing != null) nothing.destroyBuffers();
        glow = nothing = null;
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(300_000).defaultTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        String pack = IrisPackSceneScenario.packs(s).stream().filter(name -> !IrisPackSceneScenario.REFUSED.containsKey(name))
                .findFirst().orElseThrow();
        int[] waited = {0};
        long[] asked = {0};
        s.step("a wall by night", ctx -> {
                    ctx.put("hideGui", ctx.mc().options.hideGui);
                    ctx.mc().options.hideGui = true;
                    LightTestConfig.set(PhotonConfig.INSTANCE.dynamicLights, true);
                    LightTestConfig.set(PhotonConfig.INSTANCE.fxInShaderPack, true);
                    NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, SUBMIT);
                })
                .server("build it", sc -> {
                    var at = LightSite.claim(sc.player()).above();
                    var level = sc.level();
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                    level.setDayTime(18000);
                    level.setWeatherParameters(1_000_000, 0, false, false);
                    for (var pos : BlockPos.betweenClosed(at.offset(-9, 0, 8), at.offset(9, 9, 8))) {
                        level.setBlockAndUpdate(pos, Blocks.GRAY_CONCRETE.defaultBlockState());
                    }
                    sc.player().teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, -8);
                })
                .step("load " + pack, ctx -> LightTestConfig.selectShaderPack(pack))
                .step("wait for it", ctx -> {
                    if (!IrisCompat.isUsingShaderPack() && ++waited[0] < LOAD_WAIT_FRAMES) ctx.repeat(pack);
                })
                .step("ask", ctx -> {
                    asking = true;
                    asked[0] = System.currentTimeMillis();
                })
                // longer than a pack that shows something else is given
                .waitUntil("a while before nothing but black", ctx -> System.currentTimeMillis() - asked[0] > 30_000)
                .check("the pack is not given up for a view that is too dark", ctx ->
                        !String.valueOf(IrisCompat.packSceneStatus()).startsWith("not possible"))
                .server("day", sc -> sc.level().setDayTime(6000))
                .waitUntil("the plan", ctx -> PackScene.planned() != null)
                .server("night", sc -> sc.level().setDayTime(18000))
                .step("the glow alone, unlit", ctx -> laid = Laid.ALONE)
                .ticks(120)
                .screenshot("own_light_unlit")
                .step("a light before it", ctx -> {
                    var player = ctx.requirePlayer();
                    ctx.put("light", PhotonLights.add(new DynamicLight().at(player.getX(), player.getY() + 3, player.getZ() + 5)
                            .color(1f, 0.9f, 0.8f).intensity(12).range(12).shadows(false)));
                })
                .ticks(60)
                .screenshot("own_light_alone");
        for (Laid with : new Laid[]{Laid.UNDER_NOTHING, Laid.OVER_NOTHING}) {
            s.step(with.name(), ctx -> laid = with).ticks(40).screenshot("own_light_" + with);
        }
        s.step("it is lit the same", ctx -> {
            double[] alone = wall(ctx, "alone");
            double lit = apart(alone, wall(ctx, "unlit"));
            ctx.check("the light shows on what glows", lit > 10, "> 10", lit);
            for (Laid with : new Laid[]{Laid.UNDER_NOTHING, Laid.OVER_NOTHING}) {
                double apart = apart(alone, wall(ctx, with.name()));
                ctx.check("as it is alone: " + with, apart < 2, "< 2", apart);
            }
        }).teardown("as it was", ctx -> {
            NeoForge.EVENT_BUS.unregister(SUBMIT);
            asking = false;
            laid = null;
            forget();
            if (ctx.get("light") != null) PhotonLights.remove(ctx.get("light"));
            Boolean hideGui = ctx.get("hideGui");
            ctx.mc().options.hideGui = hideGui != null && hideGui;
            LightTestConfig.restore();
            var server = ctx.mc().getSingleplayerServer();
            var player = server.getPlayerList().getPlayer(ctx.requirePlayer().getUUID());
            server.execute(() -> LightSite.release(player));
        });
    }

    private static double[] wall(TestContext ctx, String name) {
        var picture = ScreenshotCompare.load(ctx, "own_light_" + name);
        ctx.require("the capture exists (" + name + ")", picture != null);
        double[] mean = picture.mean(picture.middle(0.3));
        ctx.log("%s: %.1f %.1f %.1f".formatted(name, mean[0], mean[1], mean[2]));
        return mean;
    }

    private static double apart(double[] a, double[] b) {
        return Math.max(Math.abs(a[0] - b[0]), Math.max(Math.abs(a[1] - b[1]), Math.abs(a[2] - b[2])));
    }
}
