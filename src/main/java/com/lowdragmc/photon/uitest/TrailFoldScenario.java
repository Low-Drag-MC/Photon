package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.particle.TrailLifetimeMode;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TrailParticleRenderer;
import com.lowdragmc.photon.uitest.TrailReviewFixesScenario.StripCapture;
import net.minecraft.client.Camera;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

/**
 * Trails (the plain Trail emitter, Window and Per Vertex) at turns too tight for their width: the strip never shows a
 * triangle's back, the CPU strip and the instanced expansion agree vertex for vertex and uv for uv, the texture is cut
 * with the strip about its middle (or squashed when asked), and in the world the GPU draws the CPU's pixels.
 */
@LDLRegisterClient(name = "trail_folds", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class TrailFoldScenario implements UIScenario {
    private final List<BlockEffectExecutor> executors = new ArrayList<>();

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "trail").requiresWorld(true).scenarioTimeoutMs(180_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("hand-built paths through the trail emitter, CPU strip and instanced expansion", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var origin = camera.getPosition().toVector3f().add(0, 0, -6);
            for (var mode : TrailLifetimeMode.values()) {
                for (float turn : new float[]{90f, 150f, 175f}) {
                    path(ctx, camera, mode, "corner " + (int) turn, AraTrailFoldScenario.corner(origin, turn), 0.3f, false);
                }
                for (float turn : new float[]{60f, 120f}) {
                    path(ctx, camera, mode, "polygon " + (int) turn, AraTrailFoldScenario.polygon(origin, turn, 0.1f), 0.3f, false);
                }
                var circle = new ArrayList<Vector3f>();
                for (int i = 0; i < 40; i++) {
                    double a = i * Math.PI * 2 / 12;
                    circle.add(new Vector3f(origin).add((float) Math.cos(a) * 0.2f, (float) Math.sin(a) * 0.2f, i * 0.01f));
                }
                path(ctx, camera, mode, "circle r0.2", circle, 0.4f, false);
                var receding = new ArrayList<Vector3f>();
                for (var p : AraTrailFoldScenario.corner(new Vector3f(), 150f)) {
                    receding.add(new Vector3f(origin).add(p.x, p.y * 0.3f, -p.y * 3f));
                }
                path(ctx, camera, mode, "corner 150 receding", receding, 0.3f, false);
                // control: squashing keeps the whole texture width on what is left of each side
                path(ctx, camera, mode, "circle r0.2, squashed texture", circle, 0.4f, true);
                negativeWidth(ctx, camera, mode, origin);
            }
        })

        .step("sprint round a tight circle, then stop dead", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var origin = camera.getPosition().toVector3f().add(0, -1, -6);
            IntFunction<Vector3f> tight = tick -> {
                double a = Math.min(tick, 20) * 0.9;
                return new Vector3f(origin).add((float) Math.cos(a) * 0.15f, (float) Math.sin(a) * 0.15f, 0);
            };
            for (var mode : TrailLifetimeMode.values()) {
                var te = trailEmitter(mode, 0.3f, false);
                var path = new ArrayList<Vector3f>();
                for (int tick = 0; tick <= 30; tick++) path.add(tight.apply(tick));
                var head = new PathHead(path);
                var trail = new TrailParticle(te, te.config);
                trail.setHeadPositionSupplier(head::at);
                var renderer = new TrailParticleRenderer(te.config);
                var stats = new Stats();
                try {
                    for (int tick = 1; tick <= 30; tick++) {
                        head.index = tick;
                        trail.syncOrigin();
                        trail.updateTick(1f);
                        for (float pt : new float[]{0f, 0.25f, 0.5f, 0.75f}) {
                            stats.frame(renderer, trail, camera, pt, false, "tick " + tick + " pt " + pt);
                        }
                    }
                } finally {
                    renderer.dispose();
                }
                stats.report(ctx, mode + " sprint and stop", false, 100);
            }
        })

        .step("spawn folding trails in the world, drawn on the CPU", ctx -> {
            stopAll();
            AraTrailFoldScenario.registerBandTexture();
            Phase3RenderPipelineScenario.aimSkyward(ctx, 0f);
            var fx = new FX();
            for (var name : new String[]{"circle", "corner"}) {
                var emitter = new TrailEmitter(new TrailConfig());
                emitter.setName(name);
                emitter.config.setLifetimeMode(TrailLifetimeMode.PerVertex);
                emitter.config.setTime(100_000);
                emitter.config.renderer.getMaterials().clear();
                emitter.config.renderer.getMaterials().add(new MaterialSetting(
                        new TextureMaterial(AraTrailFoldScenario.BANDS_TEX)).setDepthMask(true).setCull(false));
                emitter.config.renderer.setUseGPUInstance(false);
                fx.getFxData().objects().add(emitter);
            }
            start(ctx, fx);
        })
        .ticks(3)
        .step("pause the game", ctx -> ctx.mc().setScreen(new AraTrailFoldScenario.FreezeScreen()))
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
            lay(runtimeEmitter("circle"), circle, 0.7f);
            var corner = new ArrayList<Vector3f>();
            for (var p : AraTrailFoldScenario.corner(new Vector3f(), 150f)) {
                corner.add(new Vector3f(eye).add(Phase3RenderPipelineScenario.toLocalOffset(basis, 1.2f + p.x * 1.5f, -0.8f + p.y * 1.5f, 6f)));
            }
            lay(runtimeEmitter("corner"), corner, 0.4f);
            ctx.put("instancedBefore", AraTrailFoldScenario.instancedDrawCalls());
        })
        .frames(4)
        .screenshot("trail_folds_cpu")
        .step("switch the trails to GPU instancing", ctx -> {
            long cpuDraws = AraTrailFoldScenario.instancedDrawCalls() - ctx.<Long>get("instancedBefore");
            ctx.check("the CPU capture made no instanced draw", cpuDraws == 0, 0, cpuDraws);
            AraTrailFoldScenario.drainGlErrors();
            for (var name : new String[]{"circle", "corner"}) runtimeEmitter(name).config.renderer.setUseGPUInstance(true);
            ctx.put("instancedBefore", AraTrailFoldScenario.instancedDrawCalls());
        })
        .frames(4)
        .screenshot("trail_folds_gpu")
        .step("CPU and GPU draw the same pixels", ctx -> {
            long gpuDraws = AraTrailFoldScenario.instancedDrawCalls() - ctx.<Long>get("instancedBefore");
            ctx.check("the GPU capture drew both trails instanced", gpuDraws >= 2, ">= 2", gpuDraws);
            int error = AraTrailFoldScenario.drainGlErrors();
            ctx.check("no GL error while instancing", error == 0, 0, "0x" + Integer.toHexString(error));
            var cpu = ScreenshotCompare.load(ctx, "trail_folds_cpu");
            var gpu = ScreenshotCompare.load(ctx, "trail_folds_gpu");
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
            ctx.mc().setScreen(null);
            stopAll();
        });

        s.teardown("stop effects, unpause", ctx -> {
            if (ctx.mc().screen instanceof AraTrailFoldScenario.FreezeScreen) ctx.mc().setScreen(null);
            stopAll();
            ctx.mc().getTextureManager().release(AraTrailFoldScenario.BANDS_TEX);
        });
    }

    private static TrailEmitter trailEmitter(TrailLifetimeMode mode, float width, boolean squash) {
        var te = new TrailEmitter(new TrailConfig());
        te.config.setLifetimeMode(mode);
        te.config.setTime(400);
        te.config.setMinVertexDistance(0.001f);
        te.config.setWidthOverTrail(NumberFunction.constant(width));
        te.config.setSquashTextureInTurns(squash);
        return te;
    }

    private static void path(TestContext ctx, Camera camera, TrailLifetimeMode mode, String name, List<Vector3f> path,
                             float width, boolean squash) {
        var te = trailEmitter(mode, width, squash);
        var head = new PathHead(path);
        var trail = new TrailParticle(te, te.config);
        trail.setHeadPositionSupplier(head::at);
        var renderer = new TrailParticleRenderer(te.config);
        var stats = new Stats();
        try {
            for (int tick = 1; tick < path.size(); tick++) {
                head.index = tick;
                trail.syncOrigin();
                trail.updateTick(1f);
                if (tick < path.size() - 1) continue;
                for (float pt : new float[]{0f, 0.5f}) {
                    stats.frame(renderer, trail, camera, pt, squash, "pt " + pt);
                }
            }
        } finally {
            renderer.dispose();
        }
        stats.report(ctx, mode + " " + name, squash, 2);
    }

    /** A negative width draws the strip the other way round, as it always did: a gentle path keeps its full width. */
    private static void negativeWidth(TestContext ctx, Camera camera, TrailLifetimeMode mode, Vector3f origin) {
        var path = new ArrayList<Vector3f>();
        for (int i = 0; i < 16; i++) path.add(new Vector3f(origin).add(i * 0.2f - 1.5f, i * i * 0.004f, 0));
        var te = trailEmitter(mode, -0.3f, false);
        var head = new PathHead(path);
        var trail = new TrailParticle(te, te.config);
        trail.setHeadPositionSupplier(head::at);
        var renderer = new TrailParticleRenderer(te.config);
        try {
            for (int tick = 1; tick < path.size(); tick++) {
                head.index = tick;
                trail.syncOrigin();
                trail.updateTick(1f);
            }
            var cpu = new StripCapture();
            renderer.renderQueue(cpu, List.of(trail), camera, 0f);
            int sections = (cpu.positions.size() - 4) / 2, narrow = 0, cut = -1;
            for (int k = 0; k < sections; k++) {
                if (cpu.positions.get(2 + 2 * k).distance(cpu.positions.get(3 + 2 * k)) < 0.5f) narrow++;
            }
            if (sections >= 2 && renderer.uploadInstances(List.of(trail), camera, 0f)
                    && AraTrailFoldScenario.stagedPoints().limit() == 12 * (sections + 2)) {
                cut = 0;
                for (var reach : Expanded.of(sections).reach()) if (reach.x < 1f || reach.y < 1f) cut++;
            }
            ctx.check(mode + " negative width: drawn the other way round at its whole width, CPU and GPU",
                    sections >= 10 && narrow == 0 && cut == 0, ">= 10 sections, 0 / 0 narrowed", sections + " sections, " + narrow + " / " + cut);
        } finally {
            renderer.dispose();
        }
    }

    private static final class Stats {
        int frames, nonFinite, folded, gpuFolded, mismatch, textureOff, cut;
        float worstPosition, worstUv, worstTexture;
        String firstFold, firstMismatch, firstTexture;

        void frame(TrailParticleRenderer renderer, TrailParticle trail, Camera camera, float pt, boolean squash, String at) {
            var cpu = new StripCapture();
            renderer.renderQueue(cpu, List.of(trail), camera, pt);
            nonFinite += cpu.nonFinite;
            int sections = (cpu.positions.size() - 4) / 2;
            if (sections < 2) return;
            frames++;
            int f = folded(cpu.positions);
            if (f > 0 && firstFold == null) firstFold = at + ": " + f + " of " + 2 * (sections - 1);
            folded += f;

            if (!renderer.uploadInstances(List.of(trail), camera, pt)) {
                mismatch++;
                if (firstMismatch == null) firstMismatch = at + ": nothing uploaded";
                return;
            }
            if (AraTrailFoldScenario.stagedPoints().limit() != 12 * (sections + 2)) {
                mismatch++;
                if (firstMismatch == null) firstMismatch = at + ": " + sections + " CPU sections, GPU points staged "
                        + AraTrailFoldScenario.stagedPoints().limit() / 12 + " (2 pads)";
                return;
            }
            var gpu = Expanded.of(sections);
            gpuFolded += folded(gpu.strip());
            for (int k = 0; k < sections; k++) {
                float position = Math.max(cpu.positions.get(2 + 2 * k).distance(gpu.up.get(k)),
                        cpu.positions.get(3 + 2 * k).distance(gpu.down.get(k)));
                float uv = Math.max(cpu.uvs.get(2 + 2 * k).distance(gpu.upUv.get(k)), cpu.uvs.get(3 + 2 * k).distance(gpu.downUv.get(k)));
                worstPosition = Math.max(worstPosition, position);
                worstUv = Math.max(worstUv, uv);
                if ((position > 1e-4f || uv > 1e-4f) && firstMismatch == null) {
                    firstMismatch = at + " point " + k + "/" + sections + ": off by " + position + " / uv " + uv;
                }
                if (position > 1e-4f || uv > 1e-4f) mismatch++;

                if (gpu.reach.get(k).x < 1f || gpu.reach.get(k).y < 1f) cut++;
                float vUp = cpu.uvs.get(2 + 2 * k).y, vDown = cpu.uvs.get(3 + 2 * k).y, error;
                if (squash) {
                    error = Math.max(Math.abs(vUp - gpu.v0), Math.abs(vDown - gpu.v1));
                } else {
                    var up = cpu.positions.get(2 + 2 * k);
                    var down = cpu.positions.get(3 + 2 * k);
                    var across = new Vector3f(up).sub(down);
                    if (across.lengthSquared() < 1e-12f) continue;
                    float t = new Vector3f(gpu.point.get(k)).sub(down).dot(across) / across.lengthSquared();
                    error = Math.abs(vDown + t * (vUp - vDown) - (gpu.v0 + gpu.v1) * 0.5f);
                }
                worstTexture = Math.max(worstTexture, error);
                if (error > 1e-4f) {
                    textureOff++;
                    if (firstTexture == null) firstTexture = at + " point " + k + ": " + error;
                }
            }
        }

        void report(TestContext ctx, String label, boolean squash, int minFrames) {
            ctx.check(label + ": drawn, every vertex finite", frames >= minFrames && nonFinite == 0,
                    ">= " + minFrames + " / 0", frames + " / " + nonFinite);
            ctx.check(label + ": no triangle of the strip faces away", folded == 0, 0,
                    folded + (firstFold == null ? "" : " first " + firstFold));
            ctx.check(label + ": the instanced expansion builds the same vertices and uvs, and folds nowhere either",
                    mismatch == 0 && gpuFolded == 0, "0 / 0 within 1e-4",
                    mismatch + " / " + gpuFolded + ", worst " + worstPosition + " / uv " + worstUv
                            + (firstMismatch == null ? "" : ", first " + firstMismatch));
            ctx.check(label + (squash ? ": every side keeps its whole texture width" : ": the texture stays centred on the path where a side is cut"),
                    textureOff == 0, "0 within 1e-4", textureOff + ", worst " + worstTexture + ", " + cut + " points cut"
                            + (firstTexture == null ? "" : ", first " + firstTexture));
        }
    }

    /**
     * Strip triangles facing away from the camera. Section k is (up, down) at 2 + 2k; an unfolded quad's
     * (up_k, down_k, up_k+1) and (down_k, down_k+1, up_k+1) both face the camera (positions are camera-relative).
     */
    static int folded(List<Vector3f> p) {
        int sections = (p.size() - 4) / 2;
        int folded = 0;
        for (int k = 0; k + 1 < sections; k++) {
            var up = p.get(2 + 2 * k);
            var down = p.get(3 + 2 * k);
            var up1 = p.get(4 + 2 * k);
            var down1 = p.get(5 + 2 * k);
            if (facesAway(up, down, up1)) folded++;
            if (facesAway(down, down1, up1)) folded++;
        }
        return folded;
    }

    private static boolean facesAway(Vector3f p0, Vector3f p1, Vector3f p2) {
        var geometric = new Vector3f(p1).sub(p0).cross(new Vector3f(p2).sub(p0));
        float area = geometric.length();
        float longest = Math.max(p0.distanceSquared(p1), Math.max(p1.distanceSquared(p2), p2.distanceSquared(p0)));
        if (area < 1e-4f * longest || area < 1e-9f) return false;
        var toCamera = new Vector3f(p0).add(p1).add(p2).negate();
        return geometric.dot(toCamera) / (area * toCamera.length()) < -0.05f;
    }

    /** TRAIL_INSTANCE, mirrored over the staged point texels and instance records of one trail. */
    private record Expanded(List<Vector3f> up, List<Vector3f> down, List<Vector2f> upUv, List<Vector2f> downUv,
                            List<Vector3f> point, List<Vector2f> reach, float v0, float v1) {

        static Expanded of(int points) {
            var staged = AraTrailFoldScenario.stagedPoints();
            var records = AraTrailFoldScenario.stagedInstances();
            int stride = records.limit() / (points - 1);
            var out = new Expanded(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
                    new ArrayList<>(), new ArrayList<>(), records.get(2), records.get(3));
            for (int i = 0; i < points - 1; i++) {
                int c = Float.floatToRawIntBits(records.get(i * stride));
                float v0 = records.get(i * stride + 2), v1 = records.get(i * stride + 3);
                var pC = texel(staged, c, 0);
                var pN = texel(staged, c + 1, 0);
                var pPrev = texel(staged, c - 1, 0);
                var pNext2 = texel(staged, c + 2, 0);
                var seg = new Vector3f(pN).sub(pC);
                var sCurr = new Vector3f(seg).cross(pC);
                var sPrev = pPrev.equals(pC) ? new Vector3f(sCurr) : new Vector3f(pC).sub(pPrev).cross(pPrev);
                var sNext = pNext2.equals(pN) ? new Vector3f(sCurr) : new Vector3f(pNext2).sub(pN).cross(pN);
                Vector3f nCurr;
                if (sCurr.lengthSquared() > 1e-30f) nCurr = new Vector3f(sCurr).normalize();
                else if (sPrev.lengthSquared() > 1e-30f) nCurr = new Vector3f(sPrev).normalize();
                else if (sNext.lengthSquared() > 1e-30f) nCurr = new Vector3f(sNext).normalize();
                else {
                    var n = seg.lengthSquared() > 1e-30f ? new Vector3f(seg).normalize() : new Vector3f(0, 1, 0);
                    nCurr = new Vector3f(Math.abs(n.x) > 0.9f ? 0 : 1, Math.abs(n.x) > 0.9f ? 1 : 0, 0).cross(n).normalize();
                }
                var nPrev = sPrev.lengthSquared() > 1e-30f ? new Vector3f(sPrev).normalize() : nCurr;
                var nNext = sNext.lengthSquared() > 1e-30f ? new Vector3f(sNext).normalize() : nCurr;
                float crop = staged.get(c * 12 + 11);
                for (int x = 0; x < 2; x++) {
                    if (x == 1 && i < points - 2) continue;
                    var avg = x == 0 ? new Vector3f(nPrev).add(nCurr).mul(0.5f) : new Vector3f(nCurr).add(nNext).mul(0.5f);
                    int at = x == 0 ? c : c + 1;
                    var p = x == 0 ? pC : pN;
                    float width = staged.get(at * 12 + 3), u = staged.get(at * 12 + 8);
                    float plus = staged.get(at * 12 + 9), minus = staged.get(at * 12 + 10);
                    out.up.add(new Vector3f(avg).mul(width * plus).add(p));
                    out.down.add(new Vector3f(avg).mul(-width * minus).add(p));
                    float upReach = 1f + (plus - 1f) * crop, downReach = 1f + (minus - 1f) * crop;
                    out.upUv.add(new Vector2f(u, v1 + (v0 - v1) * (upReach * 0.5f + 0.5f)));
                    out.downUv.add(new Vector2f(u, v1 + (v0 - v1) * (-downReach * 0.5f + 0.5f)));
                    out.point.add(new Vector3f(p));
                    out.reach.add(new Vector2f(plus, minus));
                }
            }
            return out;
        }

        private static Vector3f texel(java.nio.FloatBuffer staged, int point, int texel) {
            int at = point * 12 + texel * 4;
            return new Vector3f(staged.get(at), staged.get(at + 1), staged.get(at + 2));
        }

        /** As a strip capture lays it out: [up, up], (up, down) per point, [up, up]. */
        List<Vector3f> strip() {
            var out = new ArrayList<Vector3f>();
            out.add(up.getFirst());
            out.add(up.getFirst());
            for (int k = 0; k < up.size(); k++) {
                out.add(up.get(k));
                out.add(down.get(k));
            }
            out.add(up.getLast());
            out.add(up.getLast());
            return out;
        }
    }

    /** Moves along the path one point a tick; the head at partial tick pt sits between the last two. */
    static final class PathHead {
        final List<Vector3f> path;
        int index;

        PathHead(List<Vector3f> path) {
            this.path = path;
        }

        Vector3f at(float partialTicks) {
            var from = path.get(Math.max(index - 1, 0));
            var to = path.get(Math.min(index, path.size() - 1));
            return new Vector3f(from).lerp(to, Mth.clamp(partialTicks, 0f, 1f));
        }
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

    private TrailEmitter runtimeEmitter(String name) {
        for (var exec : executors) {
            if (exec.getRuntime() == null) continue;
            for (IFXObject object : exec.getRuntime().objects.values()) {
                if (object instanceof TrailEmitter e && name.equals(e.getName())) return e;
            }
        }
        throw new IllegalStateException("no running trail " + name);
    }

    /** Replaces the running trail with a still path: its head on the last point, nothing ageing out. */
    private static void lay(TrailEmitter emitter, List<Vector3f> path, float width) {
        try {
            var field = TrailEmitter.class.getDeclaredField("trailParticle");
            field.setAccessible(true);
            var trail = (TrailParticle) field.get(emitter);
            var tails = trail.getRawTails();
            tails.clear();
            for (int i = 0; i < path.size(); i++) {
                tails.add(new TrailParticle.Tail(new Vector3f(path.get(i)), 1000 + i, new Vector4f(1), width));
            }
            var head = new Vector3f(path.getLast());
            trail.setHeadPositionSupplier(pt -> new Vector3f(head));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
