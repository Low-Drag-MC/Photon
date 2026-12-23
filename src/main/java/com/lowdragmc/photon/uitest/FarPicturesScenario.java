package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.ServerContext;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaProjection.Orientation;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.render.PhotonOit;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * What the GPU makes of a far camera, which the precision scenarios only check up to the buffers: seen from the same
 * pose near the world origin and 13 million blocks out, a KilaMaterial box projection and, through improved
 * transparency (which a projection never joins, ignoring depth), a plain quad must land on the same pixels, and a
 * shader must read the low half of the camera position back from the engine block, the legacy-depth one included.
 */
@LDLRegisterClient(name = "far_pictures", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class FarPicturesScenario implements UIScenario {
    // the same place within a block: as floats the far one is off by 0.3 and 0.2
    private static final double NEAR_X = 8.3, NEAR_Z = 8.3;
    private static final double FAR_X = 13_000_008.3, FAR_Z = 7_000_008.3;
    private static final int PAINTED = 60;

    private static final List<String> PROBES = List.of("far_probe", "far_probe_native");
    private static final AtomicReference<Vec3> HOME = new AtomicReference<>();
    private static final AtomicReference<Long> DAY_TIME = new AtomicReference<>();
    private static final AtomicReference<Boolean> DAYLIGHT = new AtomicReference<>(true);

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "render", "precision").requiresWorld(true).scenarioTimeoutMs(300_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("hide the gui, shaders off, Photon's OIT on", ctx -> {
                    HiddenGui.hide(ctx.mc());
                    // Iris turns improved transparency off while its shaders are enabled
                    if (IrisCompat.isModInstalled()) LightTestConfig.selectShaderPack(null);
                    LightTestConfig.set(PhotonConfig.INSTANCE.orderIndependentTransparency, true);
                    LightTestConfig.set(ctx.mc().options.chunkSectionFadeInTime(), 0.0);
                })
                .server("pin the sun at noon", sc -> {
                    HOME.set(sc.player().position());
                    var level = sc.level();
                    DAY_TIME.set(TestClock.time(level));
                    DAYLIGHT.set(TestClock.advancing(level));
                    TestClock.setAdvancing(level, false);
                    TestClock.set(level, 6000);
                })
                .ticks(2);
        site(s, "near", NEAR_X, NEAR_Z);
        site(s, "far", FAR_X, FAR_Z);
        for (var probe : PROBES) {
            for (var instanced : new boolean[]{false, true}) {
                var tag = probe + (instanced ? "_gpu" : "_cpu");
                s.step("start " + tag, ctx -> play(ctx, probe(probe, instanced), 1.5))
                        .frames(10)
                        .step("note the camera of " + tag, ctx -> ctx.put(tag, ctx.mc().gameRenderer.mainCamera().position()))
                        .screenshot(tag)
                        .step("stop " + tag, FarPicturesScenario::stop);
            }
        }
        s.step("the box and the quad land on the same pixels as near the origin", FarPicturesScenario::compareBoxes)
                .step("the shader reads the camera's low half", FarPicturesScenario::readProbes)
                .teardown("stop any effect", FarPicturesScenario::stop)
                .teardown("restore", ctx -> {
                    HiddenGui.restore(ctx.mc());
                    LightTestConfig.restore();
                    var player = ctx.mc().player;
                    if (player != null) player.setXRot(0);
                })
                .teardownServer("go home and let the sun move again", sc -> {
                    var home = HOME.getAndSet(null);
                    if (home != null) teleport(sc, home.x, home.y, home.z);
                    if (DAY_TIME.get() == null) return;
                    TestClock.set(sc.level(), DAY_TIME.get());
                    TestClock.setAdvancing(sc.level(), DAYLIGHT.get());
                    DAY_TIME.set(null);
                });
    }

    private static void teleport(ServerContext sc, double x, double y, double z) {
        sc.player().teleportTo(sc.level(), x, y, z, Set.<Relative>of(), 0, 35, true);
    }

    private static void site(ScenarioBuilder s, String site, double x, double z) {
        s.server("go " + site, sc -> teleport(sc, x, HOME.get().y, z))
                .waitUntil(site + " reached the client", ctx -> ctx.mc().player != null && Math.abs(ctx.mc().player.getX() - x) < 0.01
                        && Math.abs(ctx.mc().player.getZ() - z) < 0.01 && ctx.mc().player.onGround())
                .ticks(20)
                .step("look down " + site, ctx -> {
                    var player = ctx.requirePlayer();
                    player.setYRot(0);
                    player.yRotO = 0;
                    player.setXRot(35);
                    player.xRotO = 35;
                })
                .frames(2);
        for (var oit : new boolean[]{false, true}) {
            var view = site + (oit ? "_oit" : "");
            s.step("improved transparency " + (oit ? "on" : "off") + " " + site,
                            ctx -> LightTestConfig.set(ctx.mc().options.improvedTransparency(), oit))
                    .frames(20)
                    .waitUntil(view + " sections compiled", ctx -> ctx.mc().levelRenderer.hasRenderedAllSections())
                    .frames(40)
                    .screenshot(view + "_bare");
            for (var instanced : new boolean[]{false, true}) {
                var tag = view + (instanced ? "_gpu" : "_cpu");
                s.step("start " + tag, ctx -> {
                            var material = KilaProjectionPoseScenario.painted(Orientation.PARTICLE);
                            material.projection.setEnable(!oit);
                            play(ctx, KilaProjectionPoseScenario.emitter(material, ParticleConfig.Space.World, instanced),
                                    KilaProjectionPoseScenario.HEIGHT - 0.5);
                        })
                        .frames(10)
                        .step("how " + tag + " is drawn", ctx -> ctx.check(tag + (oit ? " joins" : " stays out of") + " the OIT phases",
                                PhotonOit.drawsLastFrame() > 0 == oit, oit ? "> 0" : "0", PhotonOit.drawsLastFrame()))
                        .screenshot(tag)
                        .step("stop " + tag, FarPicturesScenario::stop);
            }
        }
    }

    /** One opaque quad over the whole view. */
    private static ParticleEmitter probe(String shader, boolean instanced) {
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setLooping(true);
        config.setDuration(200);
        config.setStartLifetime(NumberFunction.constant(200));
        config.setStartSpeed(NumberFunction.constant(0));
        config.setStartSize(new NumberFunction3(60, 60, 60));
        config.renderer.setMaxParticleSize(0);
        config.renderer.setUseGPUInstance(instanced);
        config.setMaxParticles(1);
        config.shape.setScale(new NumberFunction3(0, 0, 0));
        config.emission.setEmissionRate(NumberFunction.constant(0));
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.setCount(NumberFunction.constant(1));
        burst.cycles = 1;
        config.emission.getBursts().add(burst);
        var setting = new MaterialSetting(new CustomShaderMaterial(Photon.id("devtest/" + shader)))
                .setDepthTest(false).setDepthMask(false).setCull(false);
        setting.getBlendMode().setEnableBlend(false);
        config.renderer.getMaterials().clear();
        config.renderer.getMaterials().add(setting);
        return emitter;
    }

    private static void play(TestContext ctx, ParticleEmitter emitter, double height) {
        stop(ctx);
        var fx = new FX();
        fx.getFxData().objects().add(emitter);
        var player = ctx.requirePlayer();
        var executor = new BlockEffectExecutor(fx, player.level(), player.blockPosition().relative(player.getDirection(), 3));
        executor.setOffset(0, height, 0);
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

    private static ScreenshotCompare capture(TestContext ctx, String tag) {
        var capture = ScreenshotCompare.load(ctx, tag);
        ctx.require("the " + tag + " capture exists", capture != null);
        return capture;
    }

    private static void compareBoxes(TestContext ctx) {
        for (var path : List.of("_cpu", "_gpu", "_oit_cpu", "_oit_gpu")) {
            var bare = path.startsWith("_oit") ? "_oit_bare" : "_bare";
            var near = painted(ctx, "near" + path, "near" + bare);
            var far = painted(ctx, "far" + path, "far" + bare);
            int width = capture(ctx, "near_bare").whole().right();
            int either = 0, both = 0;
            for (int i = 0; i < near.length; i++) {
                if (near[i] || far[i]) either++;
                if (near[i] && far[i]) both++;
            }
            ctx.check(path.substring(1) + ": the effect is on screen", both > width, "> " + width + " px", both + " of " + either + " px");
            ctx.check(path.substring(1) + ": it covers the same pixels far away", both >= either * 0.98,
                    ">= 98% shared", "%.2f%% of %d px".formatted(100.0 * both / Math.max(either, 1), either));
        }
    }

    /** Where the effect shows. */
    private static boolean[] painted(TestContext ctx, String tag, String bareTag) {
        var picture = capture(ctx, tag);
        var bare = capture(ctx, bareTag);
        int width = picture.whole().right(), height = picture.whole().bottom();
        var painted = new boolean[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int a = picture.rgb(x, y), b = bare.rgb(x, y);
                int off = Math.max(Math.abs((a >> 16 & 0xFF) - (b >> 16 & 0xFF)),
                        Math.max(Math.abs((a >> 8 & 0xFF) - (b >> 8 & 0xFF)), Math.abs((a & 0xFF) - (b & 0xFF))));
                painted[y * width + x] = off > PAINTED;
            }
        }
        return painted;
    }

    private static void readProbes(TestContext ctx) {
        for (var probe : PROBES) {
            for (var tag : List.of(probe + "_cpu", probe + "_gpu")) {
                var camera = ctx.<Vec3>get(tag);
                var picture = capture(ctx, tag);
                int rgb = picture.rgb(picture.whole().right() / 2, picture.whole().bottom() / 2);
                double[] read = {(rgb >> 16 & 0xFF) / 127.5 - 1, (rgb >> 8 & 0xFF) / 127.5 - 1, (rgb & 0xFF) / 127.5 - 1};
                double[] low = {camera.x - (float) camera.x, camera.y - (float) camera.y, camera.z - (float) camera.z};
                ctx.require(tag + ": the camera is off its float position", Math.abs(low[0]) > 0.1 && Math.abs(low[2]) > 0.1);
                double off = Math.max(Math.abs(read[0] - low[0]), Math.max(Math.abs(read[1] - low[1]), Math.abs(read[2] - low[2])));
                ctx.check(tag + ": the shader reads what the float camera position dropped", off < 0.02,
                        "%.3f %.3f %.3f".formatted(low[0], low[1], low[2]), "%.3f %.3f %.3f".formatted(read[0], read[1], read[2]));
            }
        }
    }
}
