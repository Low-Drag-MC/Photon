package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.FXCompositeMode;
import net.minecraft.client.Screenshot;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * The level rendered twice in one frame, as a camera that draws to a texture does: a red quad before the player for the
 * first, a blue one behind for the second. Each picture holds its own quad and not the other.
 */
@LDLRegisterClient(name = "level_rendered_twice", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class LevelRenderedTwiceScenario implements UIScenario {

    private static final int SEEN = 5_000;
    private static final String EFFECTS = "effects";

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack, effects composited late", ctx -> {
                    LightTestConfig.selectShaderPack(null);
                    LightTestConfig.set(PhotonConfig.INSTANCE.fxCompositeMode, FXCompositeMode.LATE);
                    var server = ctx.mc().getSingleplayerServer();
                    server.execute(() -> server.overworld().setWeatherParameters(1_000_000, 0, false, false));
                })
                // rain is blue
                .timeoutMs(20_000).waitUntil("the sky is clear", ctx -> ctx.mc().level.getRainLevel(1) == 0)
                .ticks(40)
                .step("a red quad ahead, a blue one behind", ctx -> {
                    var ahead = ctx.requirePlayer().getDirection();
                    look(ctx, ahead);
                    ctx.put("ahead", ahead);
                    ctx.put(EFFECTS, new ArrayList<BlockEffectExecutor>());
                    quad(ctx, "red_concrete", ahead, 6);
                    // farther, so that it would not cover the red one if that were there
                    quad(ctx, "blue_concrete", ahead.getOpposite(), 14);
                })
                .frames(8)
                .step("render the level ahead, then behind, in one frame", ctx -> {
                    var ahead = ctx.<Direction>get("ahead");
                    int[] first = render(ctx, ahead);
                    int[] second = render(ctx, ahead.getOpposite());
                    look(ctx, ahead);
                    ctx.check("ahead is the red one", first[0] > SEEN, "> " + SEEN + " px", first[0]);
                    ctx.check("and not the blue one", first[1] == 0, "0 px", first[1]);
                    ctx.check("behind is the blue one", second[1] > SEEN, "> " + SEEN + " px", second[1]);
                    ctx.check("and not the red one again", second[0] == 0, "0 px", second[0]);
                })
                .teardown("stop the effects", ctx -> {
                    var effects = ctx.<List<BlockEffectExecutor>>get(EFFECTS);
                    if (effects == null) return;
                    for (var effect : effects) {
                        if (effect.getRuntime() != null) effect.getRuntime().destroy(true);
                    }
                })
                .teardown("restore", ctx -> LightTestConfig.restore());
    }

    private static void look(TestContext ctx, Direction to) {
        var player = ctx.requirePlayer();
        player.setYRot(to.toYRot());
        player.yRotO = to.toYRot();
        player.setXRot(0);
        player.xRotO = 0;
    }

    /** The level as seen looking {@code to}: how many pixels are red, and how many blue. */
    private static int[] render(TestContext ctx, Direction to) {
        look(ctx, to);
        var mc = ctx.mc();
        var target = mc.getMainRenderTarget();
        target.bindWrite(true);
        mc.gameRenderer.renderLevel(mc.getTimer());
        int red = 0;
        int blue = 0;
        try (var image = Screenshot.takeScreenshot(target)) {
            for (int pixel : image.getPixelsRGBA()) {
                int r = pixel & 0xFF;
                int g = pixel >> 8 & 0xFF;
                int b = pixel >> 16 & 0xFF;
                if (r > 100 && g < 60 && b < 60) red++;
                if (b > 100 && r < 80 && g < 80) blue++;
            }
        }
        target.bindWrite(true);
        return new int[]{red, blue};
    }

    private static void quad(TestContext ctx, String block, Direction to, int distance) {
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setLooping(true);
        config.setDuration(200);
        config.setStartLifetime(NumberFunction.constant(200));
        config.setStartSpeed(NumberFunction.constant(0));
        config.setStartSize(new NumberFunction3(3, 3, 3));
        config.setMaxParticles(1);
        config.shape.setScale(new NumberFunction3(0, 0, 0));
        config.emission.setEmissionRate(NumberFunction.constant(0));
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.setCount(NumberFunction.constant(1));
        burst.cycles = 1;
        config.emission.getBursts().add(burst);
        config.renderer.getMaterials().add(new MaterialSetting(
                new TextureMaterial(ResourceLocation.withDefaultNamespace("textures/block/" + block + ".png"))));

        var fx = new FX();
        fx.getFxData().objects().add(emitter);
        var player = ctx.requirePlayer();
        var executor = new BlockEffectExecutor(fx, player.level(), player.blockPosition().relative(to, distance));
        executor.setOffset(0, 1.5, 0);
        executor.setAllowMulti(false);
        executor.start();
        ctx.<List<BlockEffectExecutor>>get(EFFECTS).add(executor);
    }
}
