package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaProjection.Orientation;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * KilaMaterial's projection boxes in the world: the decal's uv, shown by the UV debug view, read back at ground points
 * and compared with the box the particle's pose sets, for every orientation on the CPU and instanced paths in Local
 * and World space, under a scaled emitter and on a cube model; then what the box keeps, drawn for real.
 */
@LDLRegisterClient(name = "kila_projection_pose", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class KilaProjectionPoseScenario implements UIScenario {
    static final float HEIGHT = 0.75f;
    static final Vector3f SIZE = new Vector3f(2.4f, 3f, 2f);
    static final float SHARE = 0.4f;
    static final float DEPTH = 1.5f;
    static final Vector3f SHAPE_OFFSET = new Vector3f(0.3f, 0f, 0.2f);
    static final Quaternionf EMITTER_ROTATION = new Quaternionf().rotateY(rad(-50)).rotateX(rad(8));
    /** degrees, as the config takes them */
    static final Vector3f START_ROTATION = new Vector3f(10, 35, 6);
    static final float[][] OFFSETS = {{0, 0}, {-0.35f, -0.3f}, {0.35f, -0.3f}, {-0.35f, 0.3f}, {0.35f, 0.3f}};
    /** per uv channel */
    static final float TOLERANCE = 0.04f;
    private static final float SCALE = 1.6f;
    private static final Orientation[] ORIENTATIONS = Orientation.values();
    private static final ParticleConfig.Space[] SPACES = {ParticleConfig.Space.World, ParticleConfig.Space.Local};

    private static final AtomicReference<Long> DAY_TIME = new AtomicReference<>();
    private static final AtomicReference<Boolean> DAYLIGHT = new AtomicReference<>(true);
    private static final Matrix4f VIEW_PROJECTION = new Matrix4f();
    private static final Vec3[] CAMERA = {Vec3.ZERO};
    private static final Consumer<RenderLevelStageEvent> CAMERA_CAPTURE = event -> {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        VIEW_PROJECTION.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        CAMERA[0] = event.getCamera().getPosition();
    };
    private static final Map<String, Shot> SHOTS = new HashMap<>();

    /** The decal box: uv = (R⁻¹ (p - centre)).xz / (2 extent) + 0.5, as kila.fsh has it. */
    record Box(Vector3f centre, Quaternionf rotation, Vector3f extent) {
        Vector3f local(Vector3f p) {
            return new Quaternionf(rotation).conjugate().transform(new Vector3f(p).sub(centre));
        }

        Vector2f uv(Vector3f p) {
            var d = local(p);
            return new Vector2f(d.x / (2 * extent.x) + 0.5f, d.z / (2 * extent.z) + 0.5f);
        }

        /** How far out of the box, as a share of its extent per axis: below 1 is inside. */
        float reach(Vector3f p) {
            var d = local(p);
            return Math.max(Math.max(Math.abs(d.x) / extent.x, Math.abs(d.y) / extent.y), Math.abs(d.z) / extent.z);
        }
    }

    /** The emitter's scale and whether the particle is a unit cube model rather than a billboard. */
    record Pose(float scale, boolean model) {
        static final Pose PLAIN = new Pose(1, false);
    }

    /** A Local round beyond the orientation and space matrix. */
    private record Extra(String tag, Orientation orientation, Pose pose, boolean instanced) {
    }

    private static final List<Extra> EXTRAS = List.of(
            new Extra("pose_particle_local_scaled_cpu", Orientation.PARTICLE, new Pose(SCALE, false), false),
            new Extra("pose_particle_local_scaled_gpu", Orientation.PARTICLE, new Pose(SCALE, false), true),
            new Extra("pose_emitter_local_scaled_cpu", Orientation.EMITTER, new Pose(SCALE, false), false),
            new Extra("pose_particle_local_model_cpu", Orientation.PARTICLE, new Pose(1, true), false),
            new Extra("pose_particle_local_model_gpu", Orientation.PARTICLE, new Pose(1, true), true));

    /** What a capture was taken of: the box, the ground and the camera it was seen from. */
    private record Shot(@Nullable Box box, float groundY, Matrix4f viewProjection, Vec3 camera) {
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "render").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("hide the gui and watch the camera", ctx -> {
                    ctx.put("hideGui", ctx.mc().options.hideGui);
                    ctx.mc().options.hideGui = true;
                    SHOTS.clear();
                    NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, CAMERA_CAPTURE);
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
                .step("look down at the ground ahead", ctx -> {
                    var player = ctx.requirePlayer();
                    float yaw = player.getDirection().toYRot();
                    player.setYRot(yaw);
                    player.yRotO = yaw;
                    player.setXRot(35);
                    player.xRotO = 35;
                })
                .frames(20)
                .screenshot("pose_bare");
        for (var orientation : ORIENTATIONS) {
            for (var space : SPACES) {
                for (var instanced : new boolean[]{false, true}) {
                    round(s, tag(orientation, space, instanced), () -> debugUv(orientation), orientation, space, Pose.PLAIN,
                            instanced);
                }
            }
        }
        for (var extra : EXTRAS) {
            round(s, extra.tag(), () -> debugUv(extra.orientation()), extra.orientation(), ParticleConfig.Space.Local,
                    extra.pose(), extra.instanced());
        }
        // drawn for real: what is in the box is painted, what is out of it is not
        round(s, "keep_emitter_cpu", () -> painted(Orientation.EMITTER), Orientation.EMITTER, ParticleConfig.Space.World,
                Pose.PLAIN, false);
        round(s, "keep_particle_gpu", () -> painted(Orientation.PARTICLE), Orientation.PARTICLE, ParticleConfig.Space.World,
                Pose.PLAIN, true);
        s.step("the pictures", KilaProjectionPoseScenario::comparePictures)
                .teardown("stop any effect", KilaProjectionPoseScenario::stop)
                .teardown("restore", ctx -> {
                    NeoForge.EVENT_BUS.unregister(CAMERA_CAPTURE);
                    ctx.mc().options.hideGui = ctx.get("hideGui", false);
                    var player = ctx.mc().player;
                    if (player != null) player.setXRot(0);
                })
                .teardownServer("let the sun move again", sc -> {
                    if (DAY_TIME.get() == null) return;
                    sc.level().setDayTime(DAY_TIME.get());
                    sc.level().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(DAYLIGHT.get(), sc.level().getServer());
                    DAY_TIME.set(null);
                });
    }

    private static void round(ScenarioBuilder s, String tag, Supplier<KilaMaterial> material, Orientation orientation,
                              ParticleConfig.Space space, Pose pose, boolean instanced) {
        s.step("start " + tag, ctx -> start(ctx, material.get(), space, pose, instanced))
                .frames(10)
                .step("record " + tag, ctx -> record(ctx, tag, orientation, space, pose))
                .screenshot(tag)
                .step("stop " + tag, KilaProjectionPoseScenario::stop);
    }

    static float rad(float degrees) {
        return (float) Math.toRadians(degrees);
    }

    private static String tag(Orientation orientation, ParticleConfig.Space space, boolean instanced) {
        return "pose_" + orientation.name().toLowerCase() + "_" + space.name().toLowerCase() + (instanced ? "_gpu" : "_cpu");
    }

    static KilaMaterial projected(Orientation orientation) {
        var material = new KilaMaterial();
        material.worldLight = false;
        material.fog = false;
        material.main.texture.texture = KilaTextures.WHITE;
        material.projection.setEnable(true);
        material.projection.orientation = orientation;
        material.projection.size = SHARE;
        material.projection.depth = DEPTH;
        material.projection.fade = 1;
        return material;
    }

    /** The decal's uv as colour, wherever the quad covers. */
    static KilaMaterial debugUv(Orientation orientation) {
        var material = projected(orientation);
        material.debugView = KilaMaterial.DebugView.UV;
        return material;
    }

    private static KilaMaterial painted(Orientation orientation) {
        var material = projected(orientation);
        material.color = new HDRColor(1f, 0.2f, 0.9f, 1f, 1f);
        return material;
    }

    /** One still billboard, big enough to cover its decal from here, turned and offset as the box rounds want. */
    static ParticleEmitter emitter(KilaMaterial material, ParticleConfig.Space space, boolean instanced) {
        return emitter(material, space, Pose.PLAIN, instanced);
    }

    static ParticleEmitter emitter(KilaMaterial material, ParticleConfig.Space space, Pose pose, boolean instanced) {
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setLooping(true);
        config.setDuration(200);
        config.setStartLifetime(NumberFunction.constant(200));
        config.setStartSpeed(NumberFunction.constant(0));
        config.setStartSize(new NumberFunction3(SIZE.x, SIZE.y, SIZE.z));
        config.setStartRotation(new NumberFunction3(START_ROTATION.x, START_ROTATION.y, START_ROTATION.z));
        config.setSimulationSpace(space);
        config.renderer.setMaxParticleSize(0);
        config.renderer.setUseGPUInstance(instanced);
        config.setMaxParticles(1);
        config.shape.setPosition(new NumberFunction3(SHAPE_OFFSET.x, SHAPE_OFFSET.y, SHAPE_OFFSET.z));
        config.shape.setScale(new NumberFunction3(0, 0, 0));
        config.emission.setEmissionRate(NumberFunction.constant(0));
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.setCount(NumberFunction.constant(1));
        burst.cycles = 1;
        config.emission.getBursts().add(burst);
        config.renderer.getMaterials().clear();
        config.renderer.getMaterials().add(new MaterialSetting(material));
        if (pose.model()) {
            config.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
            config.renderer.setModel(new MeshData(new ObjModelSource(Photon.id("models/cube.obj"))));
        }
        emitter.transform().localRotation(new Quaternionf(EMITTER_ROTATION));
        emitter.transform().localScale(new Vector3f(pose.scale()));
        return emitter;
    }

    private static void start(TestContext ctx, KilaMaterial material, ParticleConfig.Space space, Pose pose, boolean instanced) {
        stop(ctx);
        var fx = new FX();
        fx.getFxData().objects().add(emitter(material, space, pose, instanced));
        var player = ctx.requirePlayer();
        var pos = player.blockPosition().relative(player.getDirection(), 3);
        var executor = new BlockEffectExecutor(fx, player.level(), pos);
        executor.setOffset(0, HEIGHT - 0.5f, 0);
        executor.setAllowMulti(false);
        executor.start();
        ctx.put("executor", executor);
        ctx.put("ground", (float) pos.getY());
        ctx.check("the effect started", executor.getRuntime() != null, "a runtime", "null");
    }

    private static void stop(TestContext ctx) {
        var executor = ctx.<BlockEffectExecutor>get("executor");
        if (executor != null && executor.getRuntime() != null) executor.getRuntime().destroy(true);
        ctx.state().remove("executor");
    }

    @Nullable
    static TileParticle particle(Iterable<?> objects) {
        for (var object : objects) {
            if (!(object instanceof ParticleEmitter emitter)) continue;
            for (var queue : emitter.getParticles().values()) {
                for (var particle : queue) {
                    if (particle instanceof TileParticle tile) return tile;
                }
            }
        }
        return null;
    }

    @Nullable
    static Box expected(Orientation orientation, ParticleConfig.Space space, Vector3f centre) {
        return expected(orientation, space, centre, 1);
    }

    /** The box the shader should build: the particle's centre; turned and sized as the orientation says. */
    @Nullable
    static Box expected(Orientation orientation, ParticleConfig.Space space, Vector3f centre, float scale) {
        var size = new Vector3f(SIZE).mul(scale);
        var turned = new Quaternionf().rotateY(rad(START_ROTATION.y)).rotateX(rad(START_ROTATION.x)).rotateZ(rad(START_ROTATION.z));
        return switch (orientation) {
            // the quad's width is twice the billboard's size; the decal is that times the share
            case GROUND -> new Box(centre, new Quaternionf(), new Vector3f(size.x * SHARE, DEPTH, size.x * SHARE));
            case QUAD -> null;
            case EMITTER -> new Box(centre, new Quaternionf(EMITTER_ROTATION), new Vector3f(size.x * SHARE, DEPTH, size.z * SHARE));
            // Local carries the emitter's rotation; World leaves it behind
            case PARTICLE -> new Box(centre, space == ParticleConfig.Space.Local
                    ? new Quaternionf(EMITTER_ROTATION).mul(turned) : turned, size.mul(SHARE));
        };
    }

    private static void record(TestContext ctx, String tag, Orientation orientation, ParticleConfig.Space space, Pose pose) {
        var executor = ctx.<BlockEffectExecutor>get("executor");
        ctx.require("the effect of " + tag + " runs", executor != null && executor.getRuntime() != null);
        var particle = particle(executor.getRuntime().objects.values());
        ctx.require("the particle of " + tag + " is alive", particle != null);
        var centre = particle.getWorldPos(0);
        var root = executor.getRuntime().getRoot().transform().position();
        var placed = new Vector3f(root).add(new Quaternionf(EMITTER_ROTATION).transform(new Vector3f(SHAPE_OFFSET).mul(pose.scale())));
        ctx.check("the particle of " + tag + " sits where its turned emitter put it", centre.distance(placed) < 1e-3,
                placed.toString(), centre.toString());
        SHOTS.put(tag, new Shot(expected(orientation, space, centre, pose.scale()), ctx.<Float>get("ground"),
                new Matrix4f(VIEW_PROJECTION), CAMERA[0]));
    }

    /** Window pixel of a world point, or null off screen. */
    @Nullable
    private static int[] pixel(TestContext ctx, Shot shot, Vector3f p) {
        var c = shot.camera();
        var clip = shot.viewProjection().transform(new Vector4f((float) (p.x - c.x), (float) (p.y - c.y), (float) (p.z - c.z), 1f));
        if (clip.w <= 0) return null;
        var window = ctx.mc().getWindow();
        int x = Math.round((clip.x / clip.w * 0.5f + 0.5f) * window.getWidth());
        int y = Math.round((0.5f - clip.y / clip.w * 0.5f) * window.getHeight());
        if (x < 4 || y < 4 || x > window.getWidth() - 4 || y > window.getHeight() - 4) return null;
        return new int[]{x, y};
    }

    private static ScreenshotCompare capture(TestContext ctx, String tag) {
        var capture = ScreenshotCompare.load(ctx, tag);
        ctx.require("the " + tag + " capture exists", capture != null);
        return capture;
    }

    private static double[] around(ScreenshotCompare capture, int[] at) {
        return capture.mean(new ScreenshotCompare.Region(at[0] - 1, at[1] - 1, at[0] + 2, at[1] + 2));
    }

    /** Reads the uv the UV view shows at each ground point and compares it with the box's. */
    static void checkUv(TestContext ctx, String tag, ScreenshotCompare capture, Box box, float groundY,
                        Function<Vector3f, int[]> project) {
        List<String> misses = new ArrayList<>();
        int read = 0;
        for (var offset : OFFSETS) {
            var ground = new Vector3f(box.centre().x + offset[0], groundY, box.centre().z + offset[1]);
            var uv = box.uv(ground);
            ctx.require("the ground point %s of %s is well inside its decal".formatted(ground, tag),
                    uv.x > 0.06f && uv.x < 0.94f && uv.y > 0.06f && uv.y < 0.94f);
            var at = project.apply(ground);
            if (at == null) {
                misses.add(ground + " off screen");
                continue;
            }
            var rgb = around(capture, at);
            float u = (float) (rgb[0] / 255);
            float v = (float) (rgb[1] / 255);
            read++;
            if (Math.abs(u - uv.x) > TOLERANCE || Math.abs(v - uv.y) > TOLERANCE || rgb[2] > 8) {
                misses.add("at %d,%d uv %.3f %.3f (b %.0f), expected %.3f %.3f".formatted(at[0], at[1], u, v, rgb[2], uv.x, uv.y));
            }
        }
        ctx.check(tag + ": the decal's uv at every ground point is the box's", misses.isEmpty() && read == OFFSETS.length,
                OFFSETS.length + " points within " + TOLERANCE, misses.isEmpty() ? read + " read" : String.join("; ", misses));
    }

    private static void comparePictures(TestContext ctx) {
        var bare = capture(ctx, "pose_bare");
        var window = ctx.mc().getWindow();
        var middle = new ScreenshotCompare.Region(window.getWidth() / 8, window.getHeight() / 8,
                window.getWidth() * 7 / 8, window.getHeight() * 7 / 8);
        for (var orientation : ORIENTATIONS) {
            for (var space : SPACES) {
                var cpuTag = tag(orientation, space, false);
                var gpuTag = tag(orientation, space, true);
                var cpu = capture(ctx, cpuTag);
                var gpu = capture(ctx, gpuTag);
                var drawn = cpu.diff(bare, 30, middle);
                ctx.check(cpuTag + " draws its decal", drawn.count() > 2000, "> 2000 px", drawn.count() + " px");
                var apart = gpu.diff(cpu, 6, middle);
                ctx.check(gpuTag + " draws as the CPU path does", apart.count() <= drawn.count() / 200 + 20,
                        "<= " + (drawn.count() / 200 + 20) + " px", apart.count() + " px at " + apart.box());
                for (var tag : new String[]{cpuTag, gpuTag}) {
                    var shot = SHOTS.get(tag);
                    ctx.require("the " + tag + " round was recorded", shot != null);
                    if (shot.box() == null) continue;
                    checkUv(ctx, tag, tag.equals(cpuTag) ? cpu : gpu, shot.box(), shot.groundY(), p -> pixel(ctx, shot, p));
                }
            }
        }
        // the same particle: Local turns its box with the emitter, World does not, far enough apart to tell
        var worldShot = SHOTS.get(tag(Orientation.PARTICLE, ParticleConfig.Space.World, false));
        var local = SHOTS.get(tag(Orientation.PARTICLE, ParticleConfig.Space.Local, false)).box();
        var world = worldShot.box();
        float apart = 0;
        for (var offset : OFFSETS) {
            var ground = new Vector3f(world.centre().x + offset[0], worldShot.groundY(), world.centre().z + offset[1]);
            apart = Math.max(apart, local.uv(ground).distance(world.uv(ground)));
        }
        ctx.check("the uv points tell a Local particle box from a World one", apart > TOLERANCE * 3,
                "> " + TOLERANCE * 3, apart);

        for (var extra : EXTRAS) {
            var shot = SHOTS.get(extra.tag());
            ctx.require("the " + extra.tag() + " round was recorded", shot != null && shot.box() != null);
            var capture = capture(ctx, extra.tag());
            var drawn = capture.diff(bare, 30, middle);
            ctx.check(extra.tag() + " draws its decal", drawn.count() > 2000, "> 2000 px", drawn.count() + " px");
            if (extra.instanced()) {
                var cpu = capture(ctx, extra.tag().replace("_gpu", "_cpu"));
                var gpuApart = capture.diff(cpu, 6, middle);
                ctx.check(extra.tag() + " draws as the CPU path does", gpuApart.count() <= drawn.count() / 200 + 20,
                        "<= " + (drawn.count() / 200 + 20) + " px", gpuApart.count() + " px at " + gpuApart.box());
            }
            checkUv(ctx, extra.tag(), capture, shot.box(), shot.groundY(), p -> pixel(ctx, shot, p));
        }
        // far enough from what the box would read at a scale of 1 to tell
        var scaledShot = SHOTS.get("pose_particle_local_scaled_cpu");
        var scaled = scaledShot.box();
        var unscaled = new Box(scaled.centre(), scaled.rotation(), new Vector3f(scaled.extent()).div(SCALE));
        float scaleApart = 0;
        for (var offset : OFFSETS) {
            var ground = new Vector3f(scaled.centre().x + offset[0], scaledShot.groundY(), scaled.centre().z + offset[1]);
            scaleApart = Math.max(scaleApart, scaled.uv(ground).distance(unscaled.uv(ground)));
        }
        ctx.check("the uv points tell a scaled box from an unscaled one", scaleApart > TOLERANCE * 1.5f,
                "> " + TOLERANCE * 1.5f, scaleApart);

        for (var tag : new String[]{"keep_emitter_cpu", "keep_particle_gpu"}) checkCoverage(ctx, tag, bare);
    }

    /** Points well inside the box take the colour; points well out of it, the scene. */
    private static void checkCoverage(TestContext ctx, String tag, ScreenshotCompare bare) {
        var shot = SHOTS.get(tag);
        ctx.require("the " + tag + " round was recorded", shot != null && shot.box() != null);
        var capture = capture(ctx, tag);
        var box = shot.box();
        var square = new Box(box.centre(), new Quaternionf(), box.extent());
        List<String> wrong = new ArrayList<>();
        int inside = 0;
        int outside = 0;
        int turnedAway = 0;
        for (float dx = -1.6f; dx <= 1.61f; dx += 0.1f) {
            for (float dz = -1.6f; dz <= 1.61f; dz += 0.1f) {
                var ground = new Vector3f(box.centre().x + dx, shot.groundY(), box.centre().z + dz);
                float reach = box.reach(ground);
                if (reach > 0.9f && reach < 1.12f) continue;
                var at = pixel(ctx, shot, ground);
                if (at == null) continue;
                var rgb = around(capture, at);
                var scene = around(bare, at);
                if (reach <= 0.9f) {
                    inside++;
                    if (Math.abs(rgb[0] - 255) > 30 || Math.abs(rgb[1] - 51) > 30 || Math.abs(rgb[2] - 229) > 30) {
                        wrong.add("in at %d,%d: %.0f %.0f %.0f".formatted(at[0], at[1], rgb[0], rgb[1], rgb[2]));
                    }
                } else {
                    outside++;
                    if (square.reach(ground) < 0.9f) turnedAway++;
                    if (Math.abs(rgb[0] - scene[0]) > 12 || Math.abs(rgb[1] - scene[1]) > 12 || Math.abs(rgb[2] - scene[2]) > 12) {
                        wrong.add("out at %d,%d: %.0f %.0f %.0f".formatted(at[0], at[1], rgb[0], rgb[1], rgb[2]));
                    }
                }
            }
        }
        ctx.require(tag + ": enough points on both sides (%d in, %d out), some only the turn leaves out (%d)"
                .formatted(inside, outside, turnedAway), inside >= 6 && outside >= 6 && turnedAway >= 1);
        ctx.check(tag + ": the decal fills its box and nothing past it", wrong.isEmpty(),
                inside + " in, " + outside + " out (" + turnedAway + " that an unturned box would keep)",
                wrong.size() + " wrong: " + String.join("; ", wrong.subList(0, Math.min(8, wrong.size()))));
    }
}
