package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.ServerContext;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.PortalRole;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDriver;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaLayer;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaPresets;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaRamp;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Box;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.FXProjectConverter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3f;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Example effects for occlusion parallax and stencil portals, rendered in the world for screenshots, and saved as
 * {@code photon/fx/portal_examples/*.fx}.
 */
@LDLRegisterClient(name = "portal_showcase", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class PortalShowcaseScenario implements UIScenario {
    private static final String PACK = "ComplementaryReimagined_r5.5.1.zip";
    private static final int LOAD_WAIT_FRAMES = 600;
    private static final String DIR = "portal_examples";

    private static final AtomicReference<Long> DAY_TIME = new AtomicReference<>();
    private static final AtomicReference<Boolean> DAYLIGHT = new AtomicReference<>(true);
    private static final AtomicReference<double[]> HOME = new AtomicReference<>();
    private static final List<BlockPos> BUILT = new ArrayList<>();

    private static final ParticleRendererSetting.Mode FLAT = ParticleRendererSetting.Mode.Horizontal;
    private static final ParticleRendererSetting.Mode UPRIGHT = ParticleRendererSetting.Mode.VerticalBillboard;
    private static final ParticleRendererSetting.Mode FACING = ParticleRendererSetting.Mode.Billboard;

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(900_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.server("stop the sun", sc -> {
                    var level = sc.level();
                    var player = sc.player();
                    DAY_TIME.set(level.getDayTime());
                    DAYLIGHT.set(level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT));
                    HOME.set(new double[]{player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot()});
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                })
                .step("hide the gui", ctx -> {
                    ctx.put("hideGui", ctx.mc().options.hideGui);
                    ctx.mc().options.hideGui = true;
                })
                .step("no shader pack", ctx -> {
                    ctx.put("waited", 0);
                    LightTestConfig.selectShaderPack(null);
                })
                .step("wait for the plain path", ctx -> {
                    int waited = ctx.<Integer>get("waited");
                    ctx.put("waited", waited + 1);
                    if (IrisCompat.isUsingShaderPack() && waited < LOAD_WAIT_FRAMES) ctx.repeat("plain");
                })
                .step("save the examples", PortalShowcaseScenario::saveExamples);

        // the abyss opening, then held open
        time(s, "abyss", 18000);
        look(s, "abyss", 42);
        s.step("start abyss", ctx -> start(ctx, PortalShowcaseScenario::abyss, 5))
                .ticks(6)
                .screenshot("abyss_open_1")
                .ticks(8)
                .screenshot("abyss_open_2")
                .ticks(10)
                .screenshot("abyss_open_3")
                .ticks(50)
                .screenshot("abyss")
                .step("stop abyss", PortalShowcaseScenario::stop);

        // a window into somewhere else, from the front and from the side
        time(s, "window", 13200);
        look(s, "window", 4);
        s.step("start window", ctx -> start(ctx, PortalShowcaseScenario::window, 6))
                .ticks(30)
                .screenshot("window")
                .server("step aside", sc -> {
                    var player = sc.player();
                    var dir = player.getDirection();
                    var target = player.blockPosition().relative(dir, 6);
                    var side = dir.getClockWise();
                    double x = player.getX() + side.getStepX() * 3.5;
                    double z = player.getZ() + side.getStepZ() * 3.5;
                    double y = player.getY();
                    double dx = target.getX() + 0.5 - x;
                    double dz = target.getZ() + 0.5 - z;
                    double dy = target.getY() + WINDOW_Y - (y + player.getEyeHeight());
                    float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                    float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
                    player.teleportTo(sc.level(), x, y, z, yaw, pitch);
                })
                .ticks(10)
                .frames(10)
                .screenshot("window_aside")
                .server("step back", PortalShowcaseScenario::goHome)
                .ticks(10)
                .step("stop window", PortalShowcaseScenario::stop);

        // a ward the mist does not enter
        time(s, "ward", 14500);
        look(s, "ward", 38);
        s.step("start ward", ctx -> start(ctx, PortalShowcaseScenario::ward, 6))
                .ticks(30)
                .screenshot("ward")
                .step("stop ward", PortalShowcaseScenario::stop);

        // occlusion parallax, off then on
        time(s, "noon", 6000);
        look(s, "lava", 24);
        for (var on : new boolean[]{false, true}) {
            var tag = on ? "on" : "off";
            s.step("start lava " + tag, ctx -> start(ctx, dir -> lavaDecal(on), 4))
                    .ticks(5)
                    .screenshot("lava_" + tag)
                    .step("stop lava " + tag, PortalShowcaseScenario::stop);
        }
        look(s, "rune", 32);
        for (var on : new boolean[]{false, true}) {
            var tag = on ? "on" : "off";
            s.step("start rune " + tag, ctx -> start(ctx, dir -> runeStone(on), 3))
                    .ticks(5)
                    .screenshot("rune_" + tag)
                    .step("stop rune " + tag, PortalShowcaseScenario::stop);
        }

        // a parallax decal laid over a step and a slab
        s.server("build a step and a slab", sc -> {
                    var player = sc.player();
                    var direction = player.getDirection();
                    var centre = player.blockPosition().relative(direction, 4);
                    var step = centre.relative(direction.getClockWise());
                    var slab = centre.relative(direction.getCounterClockWise());
                    sc.level().setBlockAndUpdate(step, Blocks.STONE.defaultBlockState());
                    sc.level().setBlockAndUpdate(slab, Blocks.SMOOTH_STONE_SLAB.defaultBlockState());
                    BUILT.add(step);
                    BUILT.add(slab);
                })
                .ticks(5)
                .waitUntil("sections compiled", ctx -> ctx.mc().levelRenderer.hasRenderedAllSections());
        look(s, "terrain", 30);
        for (var on : new boolean[]{false, true}) {
            var tag = on ? "on" : "off";
            s.step("start terrain " + tag, ctx -> start(ctx, dir -> terrainDecal(on), 4))
                    .ticks(5)
                    .screenshot("terrain_" + tag)
                    .step("stop terrain " + tag, PortalShowcaseScenario::stop);
        }
        s.server("take the blocks away", PortalShowcaseScenario::unbuild);

        if (LightTestConfig.hasShaderPack(PACK)) {
            int[] waited = {0};
            s.step("load the pack", ctx -> {
                        waited[0] = 0;
                        LightTestConfig.selectShaderPack(PACK);
                    })
                    .step("wait for the pack", ctx -> {
                        boolean loaded = IrisCompat.isUsingShaderPack() && IrisCompat.packName().contains(PACK);
                        if (!loaded && ++waited[0] < LOAD_WAIT_FRAMES) ctx.repeat("pack");
                    })
                    .frames(60);
            time(s, "abyss pack", 18000);
            look(s, "abyss pack", 42);
            s.step("start abyss (pack)", ctx -> start(ctx, PortalShowcaseScenario::abyss, 5))
                    .ticks(60)
                    .frames(30)
                    .screenshot("abyss_pack")
                    .step("stop abyss (pack)", PortalShowcaseScenario::stop);
            time(s, "window pack", 13200);
            look(s, "window pack", 4);
            s.step("start window (pack)", ctx -> start(ctx, PortalShowcaseScenario::window, 6))
                    .ticks(30)
                    .frames(30)
                    .screenshot("window_pack")
                    .step("stop window (pack)", PortalShowcaseScenario::stop);
            time(s, "ward pack", 14500);
            look(s, "ward pack", 38);
            s.step("start ward (pack)", ctx -> start(ctx, PortalShowcaseScenario::ward, 6))
                    .ticks(30)
                    .frames(30)
                    .screenshot("ward_pack")
                    .step("stop ward (pack)", PortalShowcaseScenario::stop);
        }

        s.teardown("stop any effect", PortalShowcaseScenario::stop)
                .teardown("restore", ctx -> {
                    ctx.mc().options.hideGui = ctx.get("hideGui", false);
                    IrisCompat.setModeOverride(null);
                    LightTestConfig.restore();
                })
                .teardownServer("put the world back", sc -> {
                    unbuild(sc);
                    goHome(sc);
                    HOME.set(null);
                    if (DAY_TIME.get() == null) return;
                    var level = sc.level();
                    level.setDayTime(DAY_TIME.get());
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(DAYLIGHT.get(), level.getServer());
                    DAY_TIME.set(null);
                });
    }

    private static void time(ScenarioBuilder s, String tag, long time) {
        s.server("time for " + tag, sc -> sc.level().setDayTime(time))
                .ticks(2)
                .waitUntil("the client has the time for " + tag, ctx -> ctx.mc().level != null
                        && Math.abs(ctx.mc().level.getDayTime() % 24000 - time) < 40)
                .ticks(5);
    }

    private static void look(ScenarioBuilder s, String tag, float pitch) {
        s.step("look down for " + tag, ctx -> {
            var player = ctx.requirePlayer();
            player.setXRot(pitch);
            player.xRotO = pitch;
            player.yRotO = player.getYRot();
        });
    }

    private static void goHome(ServerLevel level, ServerPlayer player) {
        var home = HOME.get();
        if (home == null) return;
        player.teleportTo(level, home[0], home[1], home[2], (float) home[3], (float) home[4]);
    }

    private static void goHome(ServerContext sc) {
        goHome(sc.level(), sc.player());
    }

    private static void unbuild(ServerContext sc) {
        for (var pos : BUILT) sc.level().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        BUILT.clear();
    }

    private static void start(TestContext ctx, Function<Direction, FX> scene, int distance) {
        stop(ctx);
        var player = ctx.requirePlayer();
        var dir = player.getDirection();
        var executor = new BlockEffectExecutor(scene.apply(dir), player.level(), player.blockPosition().relative(dir, distance));
        executor.setOffset(0.5, 0, 0.5);
        executor.setAllowMulti(false);
        executor.start();
        ctx.put("executor", executor);
        ctx.check("the effect started", executor.getRuntime() != null, "a runtime", "null");
    }

    private static void stop(TestContext ctx) {
        var executor = ctx.<BlockEffectExecutor>get("executor");
        if (executor != null && executor.getRuntime() != null) executor.getRuntime().destroy(true);
        ctx.state().remove("executor");
    }

    /** Each example as an {@code .fx} and, converted the way the editor converts one, as a project. */
    static void saveExamples(TestContext ctx) {
        try {
            save("abyss_rift", abyss(Direction.SOUTH));
            save("dimension_window", window(Direction.SOUTH));
            save("mist_ward", ward(Direction.SOUTH));
            save("lava_crack_decal", lavaDecal(true));
            save("rune_stone", runeStone(true));
            ctx.check("the examples were saved", true, "saved", "saved");
        } catch (Exception e) {
            ctx.check("the examples were saved", false, "saved", e.toString());
        }
    }

    private static void save(String name, FX fx) throws Exception {
        var tag = fx.serializeNBT(Platform.getFrozenRegistry());
        tag.putInt("version", FXProject.VERSION);
        var file = new File(LDLib2.getAssetsDir(), Photon.MOD_ID + "/fx/" + DIR + "/" + name + FX.SUFFIX);
        Files.createDirectories(file.getParentFile().toPath());
        NbtIo.writeCompressed(tag, file.toPath());
        FXProjectConverter.convertFile(file, new File(LDLib2.getAssetsDir(), DIR + "/" + name + FXProject.TYPE.getSuffix()));
    }

    // ---- the abyss ---------------------------------------------------------------------------------

    private static final float ABYSS_SIZE = 5.5f;
    private static final float ABYSS_CUTOFF = 0.35f;

    /** A ragged hole in the ground onto a lava floor six blocks down; the hole tears open over two seconds. */
    static FX abyss(Direction dir) {
        var fx = new FX();
        var objects = fx.getFxData().objects();

        var floorMaterial = KilaPresets.LAVA_CRACK.create();
        floorMaterial.projection.setEnable(false);
        floorMaterial.main.texture.tiling(5, 5);
        floorMaterial.parallax.height.tiling(5, 5);
        floorMaterial.parallax.depth.value = 0.015f;
        floorMaterial.color = new HDRColor(1f, 1f, 1f, 1f, 2.5f);
        objects.add(content(at(one("Lava Floor", FLAT, 18, 18, floorMaterial), 0, -6, 0), PortalRole.INSIDE, "abyss", 0));

        var heat = unlit(KilaTextures.SOFT_CIRCLE, BlendMode.Preset.ADDITIVE, new HDRColor(1f, 0.35f, 0.08f, 1f, 1.2f));
        objects.add(content(at(one("Heat", FLAT, 10, 10, heat), 0, -4.5f, 0), PortalRole.INSIDE, "abyss", 1));

        var murk = unlit(KilaTextures.NOISE_CLOUD, BlendMode.Preset.ALPHA, new HDRColor(0.05f, 0.02f, 0.02f, 1f, 1f));
        murk.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
        murk.main.texture.tiling(2, 2);
        murk.main.texture.scroll(0.01f, 0.006f);
        murk.alpha.value = 0.85f;
        murk.mask1.setEnable(true);
        objects.add(content(at(one("Murk", FLAT, 8, 8, murk), 0, -1.6f, 0), PortalRole.INSIDE, "abyss", 2));

        var deepEmbers = rising(stream("Deep Embers", KilaPresets.SPARKS.create(), 3, 65, new RandomConstant(0.08, 0.2)), 0.09f);
        deepEmbers.config.shape.setScale(new NumberFunction3(8, 0, 8));
        objects.add(content(at(deepEmbers, 0, -5.8f, 0), PortalRole.INSIDE, "abyss", 3));

        objects.add(grow(portal(at(one("Opening", FLAT, ABYSS_SIZE, ABYSS_SIZE, ragged(0.6f, 1.5f)), 0, 0.02f, 0),
                PortalRole.HIDDEN_MASK, "abyss", ABYSS_CUTOFF)));
        objects.add(grow(at(one("Burning Lip", FLAT, ABYSS_SIZE, ABYSS_SIZE, rim(ragged(0.6f, 1.5f), ABYSS_CUTOFF, 4,
                new float[]{0.5f, 0.05f, 0f}, new float[]{1f, 0.75f, 0.3f}, new float[]{1f, 0.3f, 0.02f})), 0, 0.03f, 0)));

        var escaping = rising(stream("Escaping Embers", KilaPresets.SPARKS.create(), 0.5f, 40, new RandomConstant(0.06, 0.14)), 0.05f);
        escaping.config.shape.setScale(new NumberFunction3(2.4, 0, 2.4));
        objects.add(at(escaping, 0, 0.1f, 0));
        return fx;
    }

    // ---- the window --------------------------------------------------------------------------------

    private static final float WINDOW_Y = 2.1f;
    private static final float WINDOW_W = 3.4f;
    private static final float WINDOW_H = 4.6f;
    private static final float WINDOW_CUTOFF = 0.35f;

    /** An upright tear in the air onto a starry nebula twenty blocks deep, there whichever way it is seen from. */
    static FX window(Direction dir) {
        var fx = new FX();
        var objects = fx.getFxData().objects();
        var side = dir.getClockWise();

        var nebula = unlit(KilaTextures.NOISE_CLOUD, BlendMode.Preset.ALPHA, HDRColor.white());
        nebula.main.texture.tiling(1.5f, 1.5f);
        nebula.main.texture.scroll(0.004f, 0.002f);
        nebula.layer.setEnable(true);
        nebula.layer.texture.texture = KilaTextures.NOISE_PERLIN;
        nebula.layer.texture.tiling(3, 3);
        nebula.layer.blend = KilaLayer.Blend.MULTIPLY;
        nebula.layer.affectsAlpha = false;
        nebula.layer.strength.value = 0.6f;
        nebula.ramp.setEnable(true);
        nebula.ramp.input = KilaRamp.Input.LUMINANCE;
        keys(nebula.ramp.gradient, new float[][]{{0, 0.01f, 0.005f, 0.03f}, {0.25f, 0.03f, 0.015f, 0.1f},
                {0.45f, 0.2f, 0.05f, 0.38f}, {0.65f, 0.65f, 0.22f, 0.6f}, {0.85f, 1f, 0.7f, 0.65f}, {1, 1f, 1f, 1f}}, null);
        objects.add(content(at(one("Nebula", UPRIGHT, 90, 60, nebula), dir.getStepX() * 22, 4, dir.getStepZ() * 22),
                PortalRole.INSIDE, "window", 0));

        var planet = unlit(KilaTextures.GLOW, BlendMode.Preset.ADDITIVE, new HDRColor(0.75f, 0.45f, 1f, 1f, 2f));
        objects.add(content(at(one("Planet", FACING, 10, 10, planet),
                dir.getStepX() * 17 - side.getStepX() * 5, 6, dir.getStepZ() * 17 - side.getStepZ() * 5), PortalRole.INSIDE, "window", 1));

        var starMaterial = unlit(KilaTextures.GLOW, BlendMode.Preset.ADDITIVE, new HDRColor(0.85f, 0.9f, 1f, 1f, 3f));
        starMaterial.intensity.value = 0.3f;
        starMaterial.intensity.bind(KilaDriver.Source.RANDOM, 1.2f);
        var stars = emitter("Stars", starMaterial);
        stars.config.setDuration(2000);
        stars.config.setStartLifetime(NumberFunction.constant(2000));
        stars.config.setStartSize(uniform(new RandomConstant(0.06, 0.25)));
        stars.config.setMaxParticles(450);
        stars.config.shape.setShape(new Box());
        stars.config.shape.setScale(dir.getAxis() == Direction.Axis.X ? new NumberFunction3(3, 18, 30) : new NumberFunction3(30, 18, 3));
        burst(stars, 450);
        objects.add(content(at(stars, dir.getStepX() * 14, 4, dir.getStepZ() * 14), PortalRole.INSIDE, "window", 2));

        objects.add(portal(at(one("Window", UPRIGHT, WINDOW_W, WINDOW_H, ragged(0.35f, 1)), 0, WINDOW_Y, 0),
                PortalRole.HIDDEN_MASK, "window", WINDOW_CUTOFF));
        objects.add(at(one("Window Rim", UPRIGHT, WINDOW_W, WINDOW_H, rim(ragged(0.35f, 1), WINDOW_CUTOFF, 3,
                new float[]{0.3f, 0.1f, 0.8f}, new float[]{0.6f, 0.95f, 1f}, new float[]{0.7f, 0.3f, 1f})), 0, WINDOW_Y, 0));

        var circle = KilaPresets.GROUND_CIRCLE.create();
        circle.color = new HDRColor(0.65f, 0.4f, 1f, 1f, 3f);
        objects.add(at(one("Ground Circle", FACING, 7, 7, circle), 0, 0.6f, 0));

        var motes = unlit(KilaTextures.GLOW, BlendMode.Preset.ADDITIVE, new HDRColor(0.6f, 0.7f, 1f, 1f, 3f));
        var drift = rising(stream("Motes", motes, 0.4f, 70, new RandomConstant(0.05, 0.12)), 0.02f);
        drift.config.shape.setScale(new NumberFunction3(3, 4, 3));
        objects.add(at(drift, 0, WINDOW_Y, 0));
        return fx;
    }

    // ---- the ward ----------------------------------------------------------------------------------

    private static final float WARD_SIZE = 8;
    private static final float WARD_CUTOFF = 0.3f;

    /** Ground mist all around, kept out of a circle by a hidden mask, the circle's edge lit where the mist stops. */
    static FX ward(Direction dir) {
        var fx = new FX();
        var objects = fx.getFxData().objects();
        float[][] layers = {{0.12f, 0.012f, 0.004f}, {0.42f, -0.008f, 0.01f}, {0.75f, 0.006f, -0.012f}};
        int order = 0;
        for (var layer : layers) {
            var mist = unlit(KilaTextures.NOISE_CLOUD, BlendMode.Preset.ALPHA, new HDRColor(0.72f, 0.8f, 0.95f, 1f, 1f));
            mist.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
            mist.main.texture.tiling(2, 2);
            mist.main.texture.scroll(layer[1], layer[2]);
            mist.alpha.value = 0.65f;
            mist.mask1.setEnable(true);
            mist.mask1.power = 0.6f;
            objects.add(content(at(one("Mist " + (order + 1), FLAT, 22, 22, mist), 0, layer[0], 0), PortalRole.OUTSIDE, "ward", order++));
        }

        var puff = KilaPresets.SMOKE.create();
        puff.color = new HDRColor(0.72f, 0.8f, 0.95f, 0.45f, 1f);
        puff.worldLight = false;
        var puffs = emitter("Mist Puffs", puff);
        puffs.config.setDuration(2000);
        puffs.config.setStartLifetime(NumberFunction.constant(2000));
        puffs.config.setStartSize(uniform(new RandomConstant(2.2, 3.6)));
        puffs.config.setMaxParticles(40);
        puffs.config.shape.setShape(new Box());
        puffs.config.shape.setScale(new NumberFunction3(16, 0.6, 16));
        burst(puffs, 40);
        objects.add(content(at(puffs, 0, 0.7f, 0), PortalRole.OUTSIDE, "ward", order));

        objects.add(portal(at(one("Ward", FLAT, WARD_SIZE, WARD_SIZE, ragged(0, 1)), 0, 0.42f, 0),
                PortalRole.HIDDEN_MASK, "ward", WARD_CUTOFF));
        objects.add(at(one("Ward Edge", FLAT, WARD_SIZE, WARD_SIZE, rim(ragged(0, 1), WARD_CUTOFF, 2.5f,
                new float[]{0.1f, 0.3f, 0.8f}, new float[]{0.6f, 1f, 1f}, new float[]{0.2f, 0.6f, 1f})), 0, 0.43f, 0));
        objects.add(at(one("Ground Circle", FACING, 9, 9, KilaPresets.GROUND_CIRCLE.create()), 0, 0.6f, 0));

        var motes = unlit(KilaTextures.GLOW, BlendMode.Preset.ADDITIVE, new HDRColor(0.4f, 0.85f, 1f, 1f, 3f));
        var drift = rising(stream("Motes", motes, 0.6f, 80, new RandomConstant(0.05, 0.12)), 0.025f);
        drift.config.shape.setScale(new NumberFunction3(5, 0, 5));
        objects.add(at(drift, 0, 0.1f, 0));
        return fx;
    }

    // ---- parallax ----------------------------------------------------------------------------------

    /** The lava-crack preset: a decal painted onto the ground, its cracks sunk in with occlusion parallax. */
    static FX lavaDecal(boolean parallax) {
        var material = KilaPresets.LAVA_CRACK.create();
        material.parallax.setEnable(parallax);
        var fx = new FX();
        fx.getFxData().objects().add(at(one("Lava Cracks", FACING, 5, 5, material), 0, 0.5f, 0));
        return fx;
    }

    /** The same decal over a step and a slab: the parallax follows the surface it lands on. */
    static FX terrainDecal(boolean parallax) {
        var material = KilaPresets.LAVA_CRACK.create();
        material.parallax.setEnable(parallax);
        material.projection.depth = 1.5f;
        var fx = new FX();
        fx.getFxData().objects().add(at(one("Lava Cracks", FACING, 6, 6, material), 0, 0.75f, 0));
        return fx;
    }

    /** A stone slab with a rune circle carved into it, glowing at the bottom of the grooves. */
    static FX runeStone(boolean parallax) {
        var stone = new KilaMaterial();
        stone.doubleSided = true;
        stone.color = new HDRColor(0.62f, 0.62f, 0.66f, 1f, 1f);
        stone.main.texture.texture = KilaTextures.NOISE_CELLS;
        stone.main.texture.tiling(1.5f, 1.5f);
        stone.layer.setEnable(true);
        stone.layer.texture.texture = KilaTextures.NOISE_CLOUD;
        stone.layer.blend = KilaLayer.Blend.MULTIPLY;
        stone.layer.affectsAlpha = false;
        stone.layer.strength.value = 0.5f;
        carve(stone, parallax);

        var glow = unlit(KilaTextures.RUNE_CIRCLE, BlendMode.Preset.ADDITIVE, new HDRColor(0.3f, 0.85f, 1f, 1f, 4f));
        carve(glow, parallax);

        var fx = new FX();
        var slab = at(one("Stone", FLAT, 3, 3, stone), 0, 0.02f, 0);
        var runes = at(one("Runes", FLAT, 3, 3, glow), 0, 0.021f, 0);
        runes.config.renderer.setOrderInLayer(1);
        fx.getFxData().objects().add(slab);
        fx.getFxData().objects().add(runes);
        return fx;
    }

    private static void carve(KilaMaterial material, boolean on) {
        material.parallax.setEnable(on);
        material.parallax.height.texture = KilaTextures.RUNE_CIRCLE;
        material.parallax.height.channel = KilaTexture.Channel.A;
        material.parallax.invert = true;
        material.parallax.depth.value = 0.05f;
        material.parallax.refine = 2;
    }

    // ---- materials ---------------------------------------------------------------------------------

    private static KilaMaterial unlit(ResourceLocation texture, BlendMode.Preset blend, HDRColor color) {
        var material = new KilaMaterial();
        material.worldLight = false;
        material.fog = false;
        material.doubleSided = true;
        material.blend = blend;
        material.color = color;
        material.main.texture.texture = texture;
        return material;
    }

    /** A soft disc torn by noise: the alpha a mask cuts its opening from, and its rim reads the same. */
    private static KilaMaterial ragged(float tear, float tiling) {
        var material = unlit(KilaTextures.SOFT_CIRCLE, BlendMode.Preset.ALPHA, HDRColor.white());
        if (tear > 0) {
            material.layer.setEnable(true);
            material.layer.texture.texture = KilaTextures.NOISE_CLOUD;
            material.layer.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
            material.layer.texture.tiling(tiling, tiling);
            material.layer.texture.scroll(0.01f, 0.006f);
            material.layer.blend = KilaLayer.Blend.MULTIPLY;
            material.layer.strength.value = tear;
        }
        return material;
    }

    /** Lights the band of the mask's alpha around its cutoff: the edge of the opening. */
    private static KilaMaterial rim(KilaMaterial shape, float cutoff, float intensity, float[] outer, float[] edge, float[] inner) {
        shape.blend = BlendMode.Preset.ADDITIVE;
        shape.ramp.setEnable(true);
        shape.ramp.input = KilaRamp.Input.ALPHA;
        shape.ramp.mode = KilaRamp.Mode.REPLACE_ALPHA;
        shape.ramp.intensity = intensity;
        keys(shape.ramp.gradient,
                new float[][]{{0, outer[0], outer[1], outer[2]}, {Math.max(0, cutoff - 0.12f), outer[0], outer[1], outer[2]},
                        {cutoff, edge[0], edge[1], edge[2]}, {Math.min(1, cutoff + 0.08f), inner[0], inner[1], inner[2]},
                        {1, inner[0], inner[1], inner[2]}},
                new float[][]{{0, 0}, {Math.max(0, cutoff - 0.12f), 0}, {cutoff, 1}, {Math.min(1, cutoff + 0.08f), 0}, {1, 0}});
        return shape;
    }

    private static void keys(GradientColor gradient, float[][] rgb, float[][] alpha) {
        gradient.getRgbP().clear();
        for (var k : rgb) gradient.addRGB(k[0], k[1], k[2], k[3]);
        if (alpha == null) return;
        gradient.getAP().clear();
        for (var k : alpha) gradient.addAlpha(k[0], k[1]);
    }

    // ---- emitters ----------------------------------------------------------------------------------

    private static ParticleEmitter emitter(String name, KilaMaterial material) {
        var emitter = new ParticleEmitter();
        emitter.setName(name);
        var config = emitter.config;
        config.setLooping(true);
        config.setStartSpeed(NumberFunction.constant(0));
        config.emission.setEmissionRate(NumberFunction.constant(0));
        // large quads close to the camera; Unity's half-screen cap would shrink them
        config.renderer.setMaxParticleSize(100);
        config.renderer.getMaterials().clear();
        config.renderer.getMaterials().add(new MaterialSetting(material));
        return emitter;
    }

    /** One particle that stays. */
    private static ParticleEmitter one(String name, ParticleRendererSetting.Mode mode, float width, float height, KilaMaterial material) {
        var emitter = emitter(name, material);
        var config = emitter.config;
        config.setDuration(2000);
        config.setStartLifetime(NumberFunction.constant(2000));
        config.setStartSize(new NumberFunction3(width, height, width));
        config.setMaxParticles(1);
        config.shape.setScale(new NumberFunction3(0, 0, 0));
        burst(emitter, 1);
        config.renderer.setRenderMode(mode);
        return emitter;
    }

    private static ParticleEmitter stream(String name, KilaMaterial material, float perTick, int lifetime, NumberFunction size) {
        var emitter = emitter(name, material);
        var config = emitter.config;
        config.setDuration(100);
        config.setStartLifetime(NumberFunction.constant(lifetime));
        config.setStartSize(uniform(size));
        config.setPrewarm(lifetime);
        config.shape.setShape(new Box());
        config.emission.setEmissionRate(NumberFunction.constant(perTick));
        return emitter;
    }

    private static ParticleEmitter rising(ParticleEmitter emitter, float perTick) {
        emitter.config.velocityOverLifetime.setEnable(true);
        emitter.config.velocityOverLifetime.setLinear(new NumberFunction3(0, perTick, 0));
        return emitter;
    }

    /** Grows from nothing to full size over the first two seconds, then holds. */
    private static ParticleEmitter grow(ParticleEmitter emitter) {
        var curve = new Curve(0, 1, 0, 1, "life", "size",
                new ECBCurves(0, 0, 0.004f, 0.7f, 0.012f, 0.97f, 0.02f, 1, 0.02f, 1, 0.3f, 1, 0.6f, 1, 1, 1));
        emitter.config.sizeOverLifetime.setEnable(true);
        emitter.config.sizeOverLifetime.setSize(new NumberFunction3(curve, curve, curve));
        return emitter;
    }

    private static ParticleEmitter portal(ParticleEmitter emitter, PortalRole role, String group, float cutoff) {
        var portal = emitter.config.renderer.getPortal();
        portal.setEnable(true);
        portal.setRole(role);
        portal.setGroup(group);
        portal.setCutoff(cutoff);
        return emitter;
    }

    /** Portal contents draw in their own phase, back to front by their order. */
    private static ParticleEmitter content(ParticleEmitter emitter, PortalRole role, String group, int order) {
        emitter.config.renderer.setOrderInLayer(order);
        return portal(emitter, role, group, 0.5f);
    }

    private static ParticleEmitter at(ParticleEmitter emitter, float x, float y, float z) {
        emitter.transform().localPosition(new Vector3f(x, y, z));
        return emitter;
    }

    private static NumberFunction3 uniform(NumberFunction f) {
        return new NumberFunction3(f, f, f);
    }

    private static void burst(ParticleEmitter emitter, int count) {
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.setCount(NumberFunction.constant(count));
        burst.cycles = 1;
        burst.interval = 1;
        burst.probability = 1;
        emitter.config.emission.getBursts().add(burst);
    }
}
