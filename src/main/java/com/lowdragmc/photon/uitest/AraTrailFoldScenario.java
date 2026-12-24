package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle.Point;
import com.lowdragmc.photon.client.gameobject.particle.renderer.AraTrailParticleRenderer;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TrailParticleRenderer;
import com.lowdragmc.photon.client.render.PhotonViewSettings;
import com.lowdragmc.photon.client.render.PhotonWorldRenderState;
import com.lowdragmc.photon.client.render.PixelTexture;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.IntFunction;

/**
 * Ara Trail flat ribbons at turns sharper than their segments are long: no triangle of the mesh faces the other way
 * (the inside of the turn used to cross over and fold), the outside keeps its full width, the instanced path builds
 * the same vertices and draws the same pixels, and the head's section doesn't swing round when the emitter stops dead
 * or lag behind a spinning Local blade between ticks.
 */
@LDLRegisterClient(name = "ara_trail_folds", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class AraTrailFoldScenario implements UIScenario {
    private final List<BlockEffectExecutor> executors = new ArrayList<>();

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "trail").requiresWorld(true).scenarioTimeoutMs(180_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("hand-built paths: corners, polygons, zigzags, a tight circle; CPU and instanced vertices", ctx -> {
            var camera = ctx.mc().gameRenderer.mainCamera();
            var origin = camera.position().toVector3f().add(0, 0, -6);
            for (float turn : new float[]{90f, 150f, 175f}) {
                staticPath(ctx, camera, "corner " + (int) turn, corner(origin, turn), 0.3f);
            }
            for (float turn : new float[]{30f, 60f, 120f}) {
                staticPath(ctx, camera, "polygon " + (int) turn, polygon(origin, turn, 0.1f), 0.3f);
            }
            for (float turn : new float[]{60f, 170f}) {
                staticPath(ctx, camera, "zigzag " + (int) turn, zigzag(origin, turn), 0.3f);
            }
            var circle = new ArrayList<Vector3f>();
            for (int i = 0; i < 40; i++) {
                double a = i * Math.PI * 2 / 12;
                circle.add(new Vector3f(origin).add((float) Math.cos(a) * 0.2f, (float) Math.sin(a) * 0.2f, i * 0.01f));
            }
            staticPath(ctx, camera, "circle r0.2", circle, 0.4f);
            // the same corner receding from the camera: a fold that only exists on screen
            var receding = new ArrayList<Vector3f>();
            for (var p : corner(new Vector3f(), 150f)) {
                receding.add(new Vector3f(origin).add(p.x, p.y * 0.3f, -p.y * 3f));
            }
            staticPath(ctx, camera, "corner 150 receding", receding, 0.3f);
            // control: squashing keeps the whole texture width on what is left of each side
            staticPath(ctx, camera, "circle r0.2, squashed texture", circle, 0.4f, true);
            staticPath(ctx, camera, "corner 150, squashed texture", corner(origin, 150f), 0.3f, true);
            // the same wander the plain average tangent pinches shut at 3-5 points (AraTrailFoldTest)
            for (long seed : new long[]{1, 32, 61}) {
                var coming = towardCamera(origin, seed, 24);
                staticPath(ctx, camera, "coming at the camera, seed " + seed, coming, 0.3f);
                var mesh = new MeshCapture();
                var ae = new AraTrailEmitter();
                var config = ae.config;
                config.thickness = 0.3f;
                config.emit = false;
                var trail = new AraTrailParticle(ae, config);
                fill(trail, coming);
                new AraTrailParticleRenderer(config).renderQueue(mesh, List.of(trail), camera, 0f);
                int pinched = mesh.pinched();
                ctx.check("coming at the camera, seed " + seed + ": no point pinched shut", pinched == 0, 0, pinched);
            }
            negativeThickness(ctx, camera, origin);
        })

        .step("sprint then stop dead", ctx -> {
            var camera = ctx.mc().gameRenderer.mainCamera();
            var origin = camera.position().toVector3f().add(0, -1, -6);
            IntFunction<Vector3f> straight = tick -> new Vector3f(origin).add(Math.min(tick, 20) * 0.28f - 3f, 0, 0);
            IntFunction<Vector3f> tight = tick -> {
                double a = Math.min(tick, 20) * 0.9;
                return new Vector3f(origin).add((float) Math.cos(a) * 0.3f, (float) Math.sin(a) * 0.3f, 0);
            };
            sprint(ctx, camera, "straight", straight, c -> {});
            sprint(ctx, camera, "straight, inertia", straight, c -> {
                c.physicsSetting.setEnable(true);
                c.physicsSetting.inertia = 1f;
            });
            sprint(ctx, camera, "straight, inertia, smoothness 4", straight, c -> {
                c.physicsSetting.setEnable(true);
                c.physicsSetting.inertia = 1f;
                c.smoothness = 4;
            });
            sprint(ctx, camera, "straight, rising", straight, c -> {
                c.physicsSetting.setEnable(true);
                c.physicsSetting.gravity = new Vector3f(0, 3f, 0);
            });
            sprint(ctx, camera, "tight circle", tight, c -> {});
            sprint(ctx, camera, "tight circle, inertia", tight, c -> {
                c.physicsSetting.setEnable(true);
                c.physicsSetting.inertia = 1f;
            });
        })

        .step("a blade spun with Local alignment: the head section turns with it between ticks", ctx -> {
            var camera = ctx.mc().gameRenderer.mainCamera();
            var pivot = camera.position().toVector3f().add(0, 0, -6);
            spinningBlade(ctx, camera, pivot, 1, false);
            spinningBlade(ctx, camera, pivot, 4, false);
            spinningBlade(ctx, camera, pivot, 1, true);
        })

        .step("spawn folding ara trails in the world, drawn on the CPU", ctx -> {
            stopAll();
            registerBandTexture();
            Phase3RenderPipelineScenario.aimSkyward(ctx, 0f);
            var fx = new FX();
            for (var name : new String[]{"circle", "corner"}) {
                var emitter = new AraTrailEmitter();
                emitter.setName(name);
                emitter.config.renderer.getMaterials().clear();
                emitter.config.renderer.getMaterials().add(new MaterialSetting(
                        new TextureMaterial(BANDS_TEX)).setDepthMask(true).setCull(false));
                emitter.config.renderer.setUseGPUInstance(false);
                emitter.config.thickness = name.equals("circle") ? 0.8f : 0.45f;
                fx.getFxData().objects().add(emitter);
            }
            start(ctx, fx);
        })
        .ticks(3)
        .step("pause the game", ctx -> ctx.mc().gui.setScreen(new FreezeScreen()))
        .ticks(2)
        .step("lay the paths down", ctx -> {
            ctx.require("the game is paused, so nothing moves between the two captures", ctx.mc().isPaused());
            var basis = Phase3RenderPipelineScenario.cameraBasis(ctx);
            var eye = new Vector3f((float) basis.eye().x, (float) basis.eye().y, (float) basis.eye().z);
            var circle = new ArrayList<Vector3f>();
            for (int i = 0; i < 22; i++) {
                double a = i * Math.toRadians(300) / 21;
                float r = 0.5f + i * 0.01f;
                circle.add(new Vector3f(eye).add(Phase3RenderPipelineScenario.toLocalOffset(basis,
                        -1.6f + (float) Math.cos(a) * r, (float) Math.sin(a) * r, 6f)));
            }
            lay(runtimeEmitter("circle"), circle);
            var corner = new ArrayList<Vector3f>();
            for (var p : corner(new Vector3f(), 150f)) {
                corner.add(new Vector3f(eye).add(Phase3RenderPipelineScenario.toLocalOffset(basis, 1.2f + p.x * 1.5f, -0.8f + p.y * 1.5f, 6f)));
            }
            lay(runtimeEmitter("corner"), corner);
        })
        .frames(4)
        .screenshot("ara_folds_cpu")
        .step("switch the trails to GPU instancing", ctx -> {
            int instanced = instancedCount(runtimeEmitter("circle"), runtimeEmitter("corner"));
            ctx.check("the CPU capture drew no trail instanced", instanced == 0, 0, instanced);
            drainGlErrors();
            for (var name : new String[]{"circle", "corner"}) runtimeEmitter(name).config.renderer.setUseGPUInstance(true);
        })
        .frames(4)
        .screenshot("ara_folds_gpu")
        .step("CPU and GPU draw the same pixels", ctx -> {
            int instanced = instancedCount(runtimeEmitter("circle"), runtimeEmitter("corner"));
            ctx.check("the GPU capture drew both trails instanced", instanced == 2, 2, instanced);
            int error = drainGlErrors();
            ctx.check("no GL error while instancing", error == 0, 0, "0x" + Integer.toHexString(error));
            var cpu = ScreenshotCompare.load(ctx, "ara_folds_cpu");
            var gpu = ScreenshotCompare.load(ctx, "ara_folds_gpu");
            ctx.require("loaded both captures", cpu != null && gpu != null && cpu.sameSizeAs(gpu));
            var whole = cpu.whole();
            var sky = gpu.mean(new ScreenshotCompare.Region(0, 0, whole.right(), whole.bottom() / 10));
            int drawn = 0;
            // the sky between the clouds and the horizon, where the trails are
            for (int y = whole.bottom() * 3 / 10; y < whole.bottom() * 4 / 5; y++) {
                for (int x = 0; x < whole.right(); x++) {
                    int c = cpu.rgb(x, y);
                    if (Math.abs(((c >> 16) & 0xFF) - sky[0]) + Math.abs(((c >> 8) & 0xFF) - sky[1]) + Math.abs((c & 0xFF) - sky[2]) > 90) drawn++;
                }
            }
            ctx.check("the CPU frame shows the trails", drawn > 2000, "> 2000 pixels", drawn);
            var diff = cpu.diff(gpu, 48, whole);
            int allowed = Math.max(60, drawn / 200);
            ctx.check("the GPU draws the same pixels as the CPU", diff.count() <= allowed, "<= " + allowed, diff.count() + " " + diff.box());
        })
        .step("unpause and stop", ctx -> {
            ctx.mc().gui.setScreen(null);
            stopAll();
        });

        s.teardown("stop effects, unpause", ctx -> {
            if (ctx.mc().gui.screen() instanceof FreezeScreen) ctx.mc().gui.setScreen(null);
            stopAll();
            releaseBandTexture();
        });
    }

    static final Identifier BANDS_TEX = Photon.id("uitest/ribbon_bands");
    private static @Nullable PixelTexture bands;

    /** Eight colour bands across v, so a cut or squashed texture shows in the pixels. */
    static void registerBandTexture() {
        releaseBandTexture();
        int[][] rgb = {{250, 10, 10}, {10, 250, 10}, {10, 10, 250}, {250, 245, 10}, {10, 240, 250}, {250, 10, 240}, {245, 245, 245}, {250, 130, 10}};
        var img = new NativeImage(64, 64, false);
        for (int y = 0; y < 64; y++) {
            var c = rgb[y / 8];
            for (int x = 0; x < 64; x++) img.setPixel(x, y, ARGB.color(255, c[0], c[1], c[2]));
        }
        bands = new PixelTexture(BANDS_TEX::toString, img).register(BANDS_TEX);
    }

    static void releaseBandTexture() {
        if (bands != null) bands.close();
        bands = null;
    }

    // ---- paths ----

    /** Ten points up, a turn of {@code turn} degrees, ten more. */
    static List<Vector3f> corner(Vector3f origin, float turn) {
        var path = new ArrayList<Vector3f>();
        var at = new Vector3f(origin);
        double heading = Math.PI / 2;
        for (int i = 0; i < 21; i++) {
            path.add(new Vector3f(at));
            if (i == 10) heading -= Math.toRadians(turn);
            at.add(0.1f * (float) Math.cos(heading), 0.1f * (float) Math.sin(heading), 0f);
        }
        return path;
    }

    /** Turning the same way every point, rising slowly so laps don't coincide. */
    static List<Vector3f> polygon(Vector3f origin, float turn, float step) {
        var path = new ArrayList<Vector3f>();
        var at = new Vector3f(origin);
        double heading = 0;
        for (int i = 0; i < 24; i++) {
            path.add(new Vector3f(at));
            heading += Math.toRadians(turn);
            at.add(step * (float) Math.cos(heading), step * (float) Math.sin(heading), 0.003f);
        }
        return path;
    }

    /** A wander coming at the camera from {@code origin} (the camera 6 along +z): AraTrailFoldTest's towardCamera. */
    private static List<Vector3f> towardCamera(Vector3f origin, long seed, int count) {
        var random = new Random(seed);
        var path = new ArrayList<Vector3f>();
        var at = new Vector3f(origin);
        var direction = new Vector3f(1, 0, 0);
        for (int i = 0; i < count; i++) {
            path.add(new Vector3f(at));
            direction.add((random.nextFloat() - 0.5f) * 0.4f, (random.nextFloat() - 0.5f) * 0.4f, (random.nextFloat() - 0.5f) * 0.4f)
                    .normalize().add(0, 0, 0.6f).normalize();
            at.add(new Vector3f(direction).mul(0.05f + random.nextFloat() * 0.2f));
        }
        return path;
    }

    private static List<Vector3f> zigzag(Vector3f origin, float turn) {
        var path = new ArrayList<Vector3f>();
        var at = new Vector3f(origin);
        double heading = 0;
        for (int i = 0; i < 24; i++) {
            path.add(new Vector3f(at));
            heading += Math.toRadians(i % 2 == 0 ? turn : -turn);
            at.add(0.1f * (float) Math.cos(heading), 0.1f * (float) Math.sin(heading), 0f);
        }
        return path;
    }

    // ---- hand-built trails ----

    private static void staticPath(TestContext ctx, Camera camera, String label, List<Vector3f> path, float thickness) {
        staticPath(ctx, camera, label, path, thickness, false);
    }

    private static void staticPath(TestContext ctx, Camera camera, String label, List<Vector3f> path, float thickness, boolean squash) {
        var ae = new AraTrailEmitter();
        var config = ae.config;
        config.thickness = thickness;
        config.emit = false;
        config.squashTextureInTurns = squash;
        var trail = new AraTrailParticle(ae, config);
        fill(trail, path);
        var renderer = new AraTrailParticleRenderer(config);
        var mesh = new MeshCapture();
        renderer.renderQueue(mesh, List.of(trail), camera, 0f);
        var facing = mesh.facing();
        ctx.check(label + ": every vertex is finite", mesh.nonFinite == 0, 0, mesh.nonFinite);
        ctx.check(label + ": no triangle folds over", facing.folded() == 0, 0, facing);

        // the instanced path: the uploaded point texels, expanded the way ARA_TRAIL_INSTANCE does
        ctx.require(label + ": instances uploaded", upload(renderer, trail, camera, 0f));
        var gpu = expandUploadedRibbon(path.size());
        float worst = 0f;
        for (int i = 0; i < Math.min(gpu.positions.size(), mesh.positions.size()); i++) {
            worst = Math.max(worst, gpu.positions.get(i).distance(mesh.positions.get(i)));
        }
        ctx.check(label + ": the instanced path builds the same vertices",
                gpu.positions.size() == mesh.positions.size() && worst < 1e-4f,
                mesh.positions.size() + " within 1e-4", gpu.positions.size() + " off by " + worst);
        ctx.check(label + ": no instanced triangle folds over", gpu.facing().folded() == 0, 0, gpu.facing());
        float worstUv = 0f;
        for (int i = 0; i < Math.min(gpu.uvs.size(), mesh.uvs.size()); i++) {
            worstUv = Math.max(worstUv, gpu.uvs.get(i).distance(mesh.uvs.get(i)));
        }
        ctx.check(label + ": the instanced path gives the same uvs", gpu.uvs.size() == mesh.uvs.size() && worstUv < 1e-4f,
                mesh.uvs.size() + " within 1e-4", gpu.uvs.size() + " off by " + worstUv);
        textureAcross(ctx, label, mesh, path.size(), squash);
    }

    /** A negative thickness draws the ribbon the other way round, as it always did, rather than pinching it shut. */
    private static void negativeThickness(TestContext ctx, Camera camera, Vector3f origin) {
        var path = new ArrayList<Vector3f>();
        for (int i = 0; i < 16; i++) path.add(new Vector3f(origin).add(i * 0.2f - 1.5f, i * i * 0.004f, 0));
        var ae = new AraTrailEmitter();
        ae.config.thickness = -0.3f;
        ae.config.emit = false;
        var trail = new AraTrailParticle(ae, ae.config);
        fill(trail, path);
        var renderer = new AraTrailParticleRenderer(ae.config);
        var mesh = new MeshCapture();
        renderer.renderQueue(mesh, List.of(trail), camera, 0f);
        int pinched = mesh.pinched(), cut = -1;
        if (upload(renderer, trail, camera, 0f)) {
            var staged = stagedPoints();
            cut = 0;
            for (int i = 0; i < staged.limit() / 16; i++) {
                if (staged.get(16 * i + 7) < 1f || staged.get(16 * i + 11) < 1f) cut++;
            }
        }
        ctx.check("negative thickness: drawn the other way round, nothing pinched or pulled in, CPU and GPU",
                mesh.positions.size() > 30 && pinched == 0 && cut == 0, "0 / 0", pinched + " / " + cut);
    }

    private static void fill(AraTrailParticle trail, List<Vector3f> path) {
        trail.getPoints().clear();
        for (int i = 0; i < path.size(); i++) {
            trail.getPoints().add(new Point(new Vector3f(path.get(i)), new Vector3f(), new Vector3f(1, 0, 0),
                    new Vector3f(0, 0, 1), new Vector4f(1), 1, i, 10f));
        }
    }

    private static final FloatBuffer STAGED_POINTS = FloatBuffer.allocate(1 << 16);
    private static final FloatBuffer STAGED_INSTANCES = FloatBuffer.allocate(1 << 14);

    /** Fills the instanced path's buffers the way the bake does, preparation included; false when nothing would be drawn. */
    static boolean upload(AraTrailParticleRenderer renderer, AraTrailParticle trail, Camera camera, float partialTicks) {
        STAGED_POINTS.clear();
        STAGED_INSTANCES.clear();
        AraTrailParticleRenderer.prepareAll(List.of(trail), partialTicks);
        int instances = renderer.fillInstances(List.of(trail), camera, partialTicks, false, STAGED_INSTANCES, STAGED_POINTS, null, null);
        STAGED_POINTS.flip();
        STAGED_INSTANCES.flip();
        return instances > 0;
    }

    /** The trail's instanced fill, after the same per-frame preparation the bake gives it. */
    static boolean upload(TrailParticleRenderer renderer, TrailParticle trail, Camera camera, float partialTicks) {
        STAGED_POINTS.clear();
        STAGED_INSTANCES.clear();
        TrailParticleRenderer.prepareAll(List.of(trail), partialTicks);
        int instances = renderer.fillInstances(List.of(trail), camera, partialTicks, STAGED_INSTANCES, STAGED_POINTS,
                trail.getConfig().additionalGPUDataSetting, null, null);
        STAGED_POINTS.flip();
        STAGED_INSTANCES.flip();
        return instances > 0;
    }

    /** The point texels the last upload staged: 16 floats a point, pos+u / offset / normal / color. */
    static FloatBuffer stagedPoints() {
        return STAGED_POINTS;
    }

    /** The instance records the last upload staged. */
    static FloatBuffer stagedInstances() {
        return STAGED_INSTANCES;
    }

    /**
     * Across the ribbon, after an instanced upload of the same span: cut (the default), v at the path point is still the
     * middle of the texture wherever a side was pulled in; squashed, every side keeps its full v.
     */
    private static void textureAcross(TestContext ctx, String label, MeshCapture mesh, int points, boolean squash) {
        var staged = stagedPoints();
        var records = stagedInstances();
        float vA = records.get(1), vB = records.get(2), mid = (vA + vB) * 0.5f;
        int segments = mesh.positions.size() / 6, cut = 0, off = 0;
        float worst = 0f;
        for (int k = 0; k <= segments && k < points; k++) {
            // segment k's triangles are (B1, B0, A0), (A0, A1, B1); the last point only has the previous segment's
            int a = k < segments ? 6 * k + 2 : 6 * segments - 2, b = k < segments ? 6 * k + 1 : 6 * segments - 1;
            if (staged.get(16 * k + 7) < 1f || staged.get(16 * k + 11) < 1f) cut++;
            var pa = mesh.positions.get(a);
            var pb = mesh.positions.get(b);
            float va = mesh.uvs.get(a).y, vb = mesh.uvs.get(b).y;
            float error;
            if (squash) {
                error = Math.max(Math.abs(va - vA), Math.abs(vb - vB));
            } else {
                var across = new Vector3f(pa).sub(pb);
                if (across.lengthSquared() < 1e-12f) continue;
                var point = new Vector3f(staged.get(16 * k), staged.get(16 * k + 1), staged.get(16 * k + 2));
                float t = new Vector3f(point).sub(pb).dot(across) / across.lengthSquared();
                error = Math.abs(vb + t * (va - vb) - mid);
            }
            worst = Math.max(worst, error);
            if (error > 1e-4f) off++;
        }
        ctx.check(label + (squash ? ": every side keeps its whole texture width" : ": the texture stays centred on the path where a side is cut"),
                off == 0, "0 within 1e-4", off + ", worst " + worst + ", " + cut + " points cut");
    }

    /** Mirrors the ARA_TRAIL_INSTANCE vertex expansion over the staged point texels of one span. */
    static MeshCapture expandUploadedRibbon(int points) {
        var staged = stagedPoints();
        var records = stagedInstances();
        int stride = records.limit() / Math.max(points - 1, 1);
        var out = new MeshCapture();
        // base quad (0,+1) (0,-1) (1,+1) (1,-1), indices 3 1 0 / 0 2 3
        int[] corners = {3, 1, 0, 0, 2, 3};
        for (int c = 0; c + 1 < points; c++) {
            float vA = records.get(c * stride + 1), vB = records.get(c * stride + 2), crop = records.get(c * stride + 3);
            for (int corner : corners) {
                int x = corner / 2;
                float y = corner % 2 == 0 ? 1f : -1f;
                int at = (c + x) * 16;
                float reach = y > 0 ? staged.get(at + 7) : staged.get(at + 11);
                out.addVertex(staged.get(at) + staged.get(at + 4) * y * reach,
                        staged.get(at + 1) + staged.get(at + 5) * y * reach,
                        staged.get(at + 2) + staged.get(at + 6) * y * reach);
                out.setNormal(staged.get(at + 8), staged.get(at + 9), staged.get(at + 10));
                float uvReach = 1f + (reach - 1f) * crop;
                out.setUv(staged.get(at + 3), vB + (vA - vB) * (y * uvReach * 0.5f + 0.5f));
            }
        }
        return out;
    }

    // ---- simulated trails ----

    /** How the emitter's position reaches the trail. */
    enum Motion {
        /** a particle-module trail: the head drawn at the particle's lerp(previous, current) and simulated at current */
        PARTICLE,
        /** an emitter an executor moves every frame (the entity's interpolated eye): the tick reads the last frame's */
        FRAME,
        /** an emitter moved once per tick by code: no interpolation at all */
        TICK
    }

    private static void sprint(TestContext ctx, Camera camera, String label, IntFunction<Vector3f> path,
                               Consumer<AraTrailConfig> setup) {
        for (var motion : Motion.values()) {
            sprint(ctx, camera, label + " (" + motion.name().toLowerCase() + ")", path, setup, motion);
        }
    }

    private static void sprint(TestContext ctx, Camera camera, String label, IntFunction<Vector3f> path,
                               Consumer<AraTrailConfig> setup, Motion motion) {
        var ae = new AraTrailEmitter();
        var config = ae.config;
        config.thickness = 0.4f;
        config.time = 1f;
        setup.accept(config);
        ae.transform().position(path.apply(0));
        var trail = new AraTrailParticle(ae, config);
        trail.setPrevPosition(path.apply(0));
        int[] tick = {0};
        if (motion == Motion.PARTICLE) {
            trail.setWorldPositionSupplier(pt -> path.apply(tick[0] - 1).lerp(path.apply(tick[0]), pt));
        }
        var renderer = new AraTrailParticleRenderer(config);
        int frames = 0, folded = 0, foldedFrames = 0, nonFinite = 0;
        float swingMoving = 0f, swingStopped = 0f;
        String worst = null;
        Vector3f lastHead = null;
        for (tick[0] = 1; tick[0] <= 30; tick[0]++) {
            if (motion == Motion.TICK) ae.transform().position(path.apply(tick[0]));
            trail.updateTick(1f);
            for (float pt : new float[]{0f, 0.25f, 0.5f, 0.75f}) {
                if (motion == Motion.FRAME) ae.transform().position(path.apply(tick[0] - 1).lerp(path.apply(tick[0]), pt));
                var mesh = new MeshCapture();
                renderer.renderQueue(mesh, List.of(trail), camera, pt);
                nonFinite += mesh.nonFinite;
                if (mesh.positions.size() < 3) {
                    lastHead = null;
                    continue;
                }
                frames++;
                var facing = mesh.facing();
                folded += facing.folded();
                if (facing.folded() > 0) {
                    foldedFrames++;
                    if (worst == null) worst = "tick " + tick[0] + " pt " + pt + " " + facing;
                }
                var head = mesh.headSection();
                // a section is a line: the same one with + and - swapped (the trail reversing at the head) is no swing
                if (lastHead != null && head != null && tick[0] > 3) {
                    float swing = (float) Math.toDegrees(lastHead.angle(head));
                    swing = Math.min(swing, 180f - swing);
                    if (tick[0] <= 20) swingMoving = Math.max(swingMoving, swing);
                    else swingStopped = Math.max(swingStopped, swing);
                }
                lastHead = head;
            }
        }
        Photon.LOGGER.info("[ara_trail_folds] {}: {} frames, {} folded triangles in {} frames (first {}), head swing moving {} stopped {}",
                label, frames, folded, foldedFrames, worst, swingMoving, swingStopped);
        ctx.check(label + ": frames drawn", frames >= 100, ">= 100", frames);
        ctx.check(label + ": every vertex is finite", nonFinite == 0, 0, nonFinite);
        ctx.check(label + ": no triangle folds over", folded == 0, 0,
                folded + " in " + foldedFrames + " frames" + (worst == null ? "" : ", first " + worst));
        // an emitter moved once a tick jumps round the tight circle 52 degrees at a time by itself; a particle's trail
        // is drawn from where the particle was a tick ago while its points already flew on, so inertia there is
        // the trail's own motion
        boolean ownMotion = label.startsWith("tight") && (motion == Motion.TICK || motion == Motion.PARTICLE && label.contains("inertia"));
        float limit = ownMotion ? 60f : 30f;
        ctx.check(label + ": the head section turns smoothly", swingMoving < limit && swingStopped < limit, "< " + limit + " deg",
                "moving " + swingMoving + " stopped " + swingStopped);
    }

    /**
     * A blade swung round a pivot, posed through the suppliers the way a particle module or a bone feeds it: drawn between
     * ticks, the head's section lies along the blade at that frame's angle (CPU and instanced), and World Tile runs the
     * texture on from the previous point by the distance the head has actually come.
     */
    private static void spinningBlade(TestContext ctx, Camera camera, Vector3f pivot, int smoothness, boolean physics) {
        String label = "spinning Local blade, smoothness " + smoothness + (physics ? ", inertia" : "");
        float step = (float) Math.toRadians(40), radius = 1.5f;
        var ae = new AraTrailEmitter();
        var config = ae.config;
        config.alignment = AraTrailConfig.TrailAlignment.Local;
        config.textureMode = AraTrailConfig.TextureMode.WorldTile;
        config.smoothness = smoothness;
        config.thickness = 0.4f;
        if (physics) {
            config.physicsSetting.setEnable(true);
            config.physicsSetting.inertia = 1f;
        }
        var trail = new AraTrailParticle(ae, config);
        int[] tick = {0};
        trail.setWorldPositionSupplier(pt -> bladeAlong((tick[0] - 1 + pt) * step).mul(radius).add(pivot));
        trail.setWorldRightSupplier(pt -> bladeAcross((tick[0] - 1 + pt) * step));
        trail.setWorldForwardSupplier(pt -> new Vector3f(0, 0, 1));
        trail.setPrevPosition(new Vector3f(pivot).add(0, radius, 0));
        var renderer = new AraTrailParticleRenderer(config);
        int frames = 0, disturbed = 0;
        float cpu = 0, gpu = 0, cpuTexture = 0, gpuTexture = 0;
        for (tick[0] = 1; tick[0] <= 12; tick[0]++) {
            trail.updateTick(1f);
            if (tick[0] < 3) continue;
            for (float pt : new float[]{0.25f, 0.5f, 0.75f}) {
                var blade = bladeAlong((tick[0] - 1 + pt) * step);
                var before = pointState(trail);
                var mesh = new MeshCapture();
                renderer.renderQueue(mesh, List.of(trail), camera, pt);
                var head = mesh.headSection();
                cpu = Math.max(cpu, head == null ? 90f : lineAngle(head, blade));
                ctx.require(label + ": instances uploaded", upload(renderer, trail, camera, pt));
                // the newest point is staged first: pos+u / offset / normal / color
                var staged = stagedPoints();
                gpu = Math.max(gpu, lineAngle(new Vector3f(staged.get(4), staged.get(5), staged.get(6)), blade));
                if (smoothness == 1) {
                    // segment 0 is (B1, B0, A0), (A0, A1, B1)
                    float run = mesh.pathPoint(2, 1).distance(mesh.pathPoint(4, 0));
                    cpuTexture = Math.max(cpuTexture, Math.abs(Math.abs(mesh.uvs.get(1).x - mesh.uvs.get(4).x) - run));
                    float gpuRun = new Vector3f(staged.get(0), staged.get(1), staged.get(2)).distance(staged.get(16), staged.get(17), staged.get(18));
                    gpuTexture = Math.max(gpuTexture, Math.abs(Math.abs(staged.get(3) - staged.get(19)) - gpuRun));
                }
                if (!Arrays.equals(before, pointState(trail))) disturbed++;
                frames++;
            }
        }
        ctx.check(label + ": frames drawn", frames == 30, 30, frames);
        ctx.check(label + ": drawing leaves the simulated points as they were", disturbed == 0, 0, disturbed + " frames");
        ctx.check(label + ": the head section lies along the blade at the frame's angle", cpu < 0.5f && gpu < 0.5f,
                "< 0.5 deg", "cpu " + cpu + " gpu " + gpu);
        if (smoothness == 1) {
            ctx.check(label + ", world tile: the head's texture runs on by the distance it has come",
                    cpuTexture < 1e-3f && gpuTexture < 1e-3f, "< 1e-3", "cpu " + cpuTexture + " gpu " + gpuTexture);
        }
    }

    static float[] pointState(AraTrailParticle trail) {
        var points = trail.getPoints();
        var state = new float[points.size() * 11];
        for (int i = 0; i < points.size(); i++) {
            var p = points.get(i);
            int k = i * 11;
            state[k] = p.position.x;
            state[k + 1] = p.position.y;
            state[k + 2] = p.position.z;
            state[k + 3] = p.normal.x;
            state[k + 4] = p.normal.y;
            state[k + 5] = p.normal.z;
            state[k + 6] = p.tangent.x;
            state[k + 7] = p.tangent.y;
            state[k + 8] = p.tangent.z;
            state[k + 9] = p.texcoord;
            state[k + 10] = p.life;
        }
        return state;
    }

    private static Vector3f bladeAlong(float angle) {
        return new Vector3f((float) -Math.sin(angle), (float) Math.cos(angle), 0);
    }

    private static Vector3f bladeAcross(float angle) {
        return new Vector3f((float) Math.cos(angle), (float) Math.sin(angle), 0);
    }

    /** Degrees between two lines (a section has no sign). */
    private static float lineAngle(Vector3f a, Vector3f b) {
        float degrees = (float) Math.toDegrees(a.angle(b));
        return Math.min(degrees, 180f - degrees);
    }

    // ---- world ----

    private void start(TestContext ctx, FX fx) {
        var player = ctx.mc().player;
        ctx.require("client player exists", player != null);
        var eye = player.getEyePosition(1f);
        var bp = BlockPos.containing(eye);
        var exec = new BlockEffectExecutor(fx, player.level(), bp);
        exec.setOffset(eye.x - (bp.getX() + 0.5), eye.y - (bp.getY() + 0.5), eye.z - (bp.getZ() + 0.5));
        exec.setAllowMulti(true);
        exec.start();
        executors.add(exec);
        ctx.require("FX executor started", exec.getRuntime() != null);
    }

    private void stopAll() {
        for (var exec : executors) {
            if (exec.getRuntime() != null) exec.getRuntime().destroy(true);
        }
        executors.clear();
    }

    private AraTrailEmitter runtimeEmitter(String name) {
        for (var exec : executors) {
            if (exec.getRuntime() == null) continue;
            for (IFXObject object : exec.getRuntime().objects.values()) {
                if (object instanceof AraTrailEmitter e && name.equals(e.getName())) return e;
            }
        }
        throw new IllegalStateException("no running ara trail " + name);
    }

    /** Replaces the running trail with a still path: no head following the emitter, nothing ageing out. */
    private static void lay(AraTrailEmitter emitter, List<Vector3f> path) {
        try {
            var field = AraTrailEmitter.class.getDeclaredField("trailParticle");
            field.setAccessible(true);
            var trail = (AraTrailParticle) field.get(emitter);
            emitter.config.emit = false;
            fill(trail, path);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** How many of the emitters the bake draws instanced: 26.1 keeps no draw counter, and decides afresh each frame. */
    static int instancedCount(Emitter... emitters) {
        int instanced = 0;
        try {
            var bake = Emitter.class.getDeclaredMethod("bakeBatches", PhotonViewSettings.class, List.class, Camera.class, float.class);
            bake.setAccessible(true);
            for (var emitter : emitters) {
                var jobs = new ArrayList<PhotonWorldRenderState.DrawJob>();
                bake.invoke(emitter, PhotonViewSettings.DEFAULT, jobs, Minecraft.getInstance().gameRenderer.mainCamera(), 0f);
                boolean any = false;
                for (var job : jobs) {
                    if (job instanceof PhotonWorldRenderState.InstancedJob) {
                        any = true;
                    } else if (job instanceof PhotonWorldRenderState.Job cpu) {
                        cpu.mesh().close();
                        cpu.buffer().close();
                    }
                }
                if (any) instanced++;
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return instanced;
    }

    /** The GL backend's first pending error, 0 for none. */
    static int drainGlErrors() {
        if (LightTestConfig.onVulkan()) return 0;
        int first = 0;
        for (int i = 0; i < 64; i++) {
            int error = GL11.glGetError();
            if (error == GL11.GL_NO_ERROR) break;
            if (first == 0) first = error;
        }
        return first;
    }

    static final class FreezeScreen extends Screen {
        FreezeScreen() {
            super(Component.empty());
        }

        @Override
        public boolean isPauseScreen() {
            return true;
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics) {
        }

        @Override
        public void extractBackground(GuiGraphicsExtractor graphics) {
        }
    }

    // ---- mesh capture ----

    record Facing(int forward, int backward) {
        int folded() {
            return Math.min(forward, backward);
        }
    }

    /** The CPU mesh as drawn: a triangle list with the vertex normals. */
    static final class MeshCapture implements VertexConsumer {
        final List<Vector3f> positions = new ArrayList<>();
        final List<Vector3f> normals = new ArrayList<>();
        final List<Vector2f> uvs = new ArrayList<>();
        /** Each vertex's colour as written, 0xRRGGBBAA. */
        final IntArrayList colors = new IntArrayList();
        int nonFinite;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) nonFinite++;
            positions.add(new Vector3f(x, y, z));
            normals.add(new Vector3f());
            uvs.add(new Vector2f());
            colors.add(0);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) nonFinite++;
            normals.getLast().set(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            colors.set(colors.size() - 1, (r & 0xFF) << 24 | (g & 0xFF) << 16 | (b & 0xFF) << 8 | a & 0xFF);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            if (!Float.isFinite(u) || !Float.isFinite(v)) nonFinite++;
            uvs.getLast().set(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }

        /** Triangles facing along / against their vertex normals; edge-on ones and slivers flat to rounding count as neither. */
        Facing facing() {
            int forward = 0, backward = 0;
            for (int t = 0; t + 2 < positions.size(); t += 3) {
                var p0 = positions.get(t);
                var p1 = positions.get(t + 1);
                var p2 = positions.get(t + 2);
                var geometric = new Vector3f(p1).sub(p0).cross(new Vector3f(p2).sub(p0));
                float area = geometric.length();
                float longest = Math.max(p0.distanceSquared(p1), Math.max(p1.distanceSquared(p2), p2.distanceSquared(p0)));
                if (area < 1e-4f * longest || area < 1e-9f) continue;
                var normal = new Vector3f(normals.get(t)).add(normals.get(t + 1)).add(normals.get(t + 2));
                float facing = geometric.dot(normal) / (area * Math.max(normal.length(), 1e-6f));
                if (facing > 0.05f) forward++;
                else if (facing < -0.05f) backward++;
            }
            return new Facing(forward, backward);
        }

        /** Points whose two sides both closed onto the point: segment k's triangles are (B1, B0, A0), (A0, A1, B1). */
        int pinched() {
            int segments = positions.size() / 6, pinched = 0;
            for (int k = 0; k < segments; k++) {
                if (positions.get(6 * k + 1).distance(positions.get(6 * k + 2)) < 1e-5f) pinched++;
            }
            if (segments > 0 && positions.get(6 * segments - 2).distance(positions.get(6 * segments - 1)) < 1e-5f) pinched++;
            return pinched;
        }

        /** Where the path crosses the section from vertex {@code b} to {@code a}: the middle of the texture, wherever a side was cut. */
        Vector3f pathPoint(int a, int b) {
            float va = uvs.get(a).y, vb = uvs.get(b).y;
            float t = Math.abs(va - vb) < 1e-6f ? 0.5f : (0.5f - vb) / (va - vb);
            return new Vector3f(positions.get(b)).lerp(positions.get(a), t);
        }

        /** The newest point's section (+ side minus - side): the first triangle is (B1, B0, A0). */
        Vector3f headSection() {
            if (positions.size() < 3) return null;
            var section = new Vector3f(positions.get(2)).sub(positions.get(1));
            return section.lengthSquared() < 1e-10f ? null : section;
        }
    }
}
