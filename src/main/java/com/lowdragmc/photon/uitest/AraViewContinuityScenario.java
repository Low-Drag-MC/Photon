package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Gradient;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.AraTrailParticleRenderer;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleFunction;

/**
 * A camera-facing Ara Trail seen close to edge-on, drawn at 120 fps: held still, on a climbing circle and on an S-curve,
 * the camera on the circle's tangent or crossing it, without physics, with inertia, and thrown up. Each frame's vertices
 * are taken apart into path points and sections. World Tile texturing only labels the stretch of trail a section belongs
 * to; the geometry is the same in every texture mode.
 */
@LDLRegisterClient(name = "ara_view_continuity", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class AraViewContinuityScenario implements UIScenario {
    private static final int FRAMES_PER_TICK = 6;
    private static final int TICKS = 80;
    private static final float HALF_WIDTH = 0.4f;
    /** Spacing of the trail stretches followed from frame to frame, in texture u (blocks). */
    private static final float FOLLOWED = 0.1f;
    /**
     * The very end of the tail is left out: the cut there slides along the oldest segment, so a stretch on it turns from
     * the section across that segment to the one at the point after it, by half the turn there (far more seen edge-on).
     */
    private static final float TAIL_END = 0.05f;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "trail").scenarioTimeoutMs(240_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("a view-aligned trail stays whole and turns smoothly from frame to frame", ctx -> {
            var c = new Vector3f(0, 64, 0);
            float r = 1.5f;
            DoubleFunction<Vector3f> still = t -> new Vector3f(c);
            DoubleFunction<Vector3f> circle = t -> new Vector3f(c).add((float) Math.cos(t * 0.16) * r, (float) (t * 0.04), (float) Math.sin(t * 0.16) * r);
            DoubleFunction<Vector3f> sCurve = t -> new Vector3f(c).add((float) (t * 0.12 - 4), 0, (float) Math.sin(t * 0.25) * r);
            // on the circle's tangent line at angle 0, a little above it, looking along it
            DoubleFunction<Vector3f> onTangent = t -> new Vector3f(c).add(r, 1.2f, -6f);
            DoubleFunction<Vector3f> acrossTangent = t -> new Vector3f(c).add(r + (float) ((t - TICKS / 2.0) * 0.08), 1.2f, -6f);
            for (int smoothness : new int[]{4, 1}) {
                for (var physics : Physics.values()) {
                    String setup = "smoothness " + smoothness + ", " + physics.label;
                    if (physics != Physics.NONE) run(ctx, "still, " + setup, still, onTangent, smoothness, physics);
                    run(ctx, "circle, " + setup, circle, onTangent, smoothness, physics);
                    run(ctx, "s-curve, " + setup, sCurve, onTangent, smoothness, physics);
                    run(ctx, "circle, camera crossing its tangent, " + setup, circle, acrossTangent, smoothness, physics);
                }
            }
        });
        s.step("a constant colour keeps its 8-bit value through smoothing, from frame to frame", ctx -> {
            var c = new Vector3f(0, 64, 0);
            DoubleFunction<Vector3f> still = t -> new Vector3f(c);
            DoubleFunction<Vector3f> circle = t -> new Vector3f(c).add((float) Math.cos(t * 0.151) * 0.971f, 0, (float) Math.sin(t * 0.151) * 0.971f);
            for (int smoothness : new int[]{2, 3, 4, 8}) {
                keepsItsColour(ctx, "rising plume held still, smoothness " + smoothness, still, smoothness);
                keepsItsColour(ctx, "rising plume circling, smoothness " + smoothness, circle, smoothness);
            }
        });
        s.step("the head neither ages at a tick nor draws back behind the newest point", ctx -> {
            for (int smoothness : new int[]{1, 4}) {
                headKeepsItsAge(ctx, smoothness);
                for (float timeScale : new float[]{1f, 2f}) lagged(ctx, smoothness, timeScale);
            }
        });
    }

    /** Colour over segment time reads a point's age: the head's must not jump each time a tick emits the point under it. */
    private static void headKeepsItsAge(TestContext ctx, int smoothness) {
        var ae = new AraTrailEmitter();
        var config = ae.config;
        config.alignment = AraTrailConfig.TrailAlignment.View;
        config.smoothness = smoothness;
        config.time = 0.25f;
        config.timeInterval = 0f;
        config.minDistance = 0f;
        config.colorOverSegmentTime = new Gradient(new GradientColor(0xFFFFFFFF, 0xFF000000));
        var c = new Vector3f(0, 64, 0);
        DoubleFunction<Vector3f> circle = t -> new Vector3f(c).add((float) Math.cos(t * 0.16) * 1.5f, 0, (float) Math.sin(t * 0.16) * 1.5f);
        ae.transform().position(circle.apply(0));
        var trail = new AraTrailParticle(ae, config);
        trail.setPrevPosition(circle.apply(0));
        var renderer = new AraTrailParticleRenderer(config);
        var camera = new Camera();
        place(camera, new Vector3f(c).add(0, 3, -5));
        int frames = 0, low = 255, high = 0;
        try {
            for (int tick = 1; tick <= 40; tick++) {
                ae.transform().position(circle.apply(tick));
                trail.updateTick(1f);
                for (int f = 0; f < FRAMES_PER_TICK; f++) {
                    float pt = f / (float) FRAMES_PER_TICK;
                    ae.transform().position(circle.apply(tick + pt));
                    var mesh = new AraTrailFoldScenario.MeshCapture();
                    renderer.renderQueue(mesh, List.of(trail), camera, pt);
                    if (tick <= 10 || mesh.colors.size() < 6) continue;
                    int red = mesh.colors.getInt(1) >>> 24;
                    low = Math.min(low, red);
                    high = Math.max(high, red);
                    frames++;
                }
            }
        } finally {
            renderer.dispose();
        }
        String label = "segment-time colour, smoothness " + smoothness;
        Photon.LOGGER.info("[ara_view_continuity] {}: head red {}..{} over {} frames", label, low, high, frames);
        ctx.check(label + ": frames drawn", frames > 100, "> 100", frames);
        ctx.check(label + ": the head's colour holds from frame to frame", high - low <= 1, "<= 1", low + ".." + high);
    }

    /**
     * An emitter that moves once a game tick, drawn lagging (each frame lerps from the last tick's pose) and sped up so
     * a tick runs in substeps that don't move it: the head is drawn back onto the newest point, never behind it.
     */
    private static void lagged(TestContext ctx, int smoothness, float timeScale) {
        var ae = new AraTrailEmitter();
        var config = ae.config;
        config.alignment = AraTrailConfig.TrailAlignment.View;
        config.smoothness = smoothness;
        config.time = 1f;
        ae.setSelfTimeScale(timeScale);
        var c = new Vector3f(0, 64, 0);
        DoubleFunction<Vector3f> line = t -> new Vector3f(c).add((float) (t * 0.3), 0, 0);
        ae.transform().position(line.apply(0));
        var trail = new AraTrailParticle(ae, config);
        trail.setPrevPosition(line.apply(0));
        var renderer = new AraTrailParticleRenderer(config);
        var camera = new Camera();
        place(camera, new Vector3f(c).add(3, 3, -5));
        int frames = 0, back = 0;
        try {
            for (int tick = 1; tick <= 30; tick++) {
                ae.transform().position(line.apply(tick));
                for (int substep = 0; substep < timeScale; substep++) trail.updateTick(1f);
                for (int f = 0; f < FRAMES_PER_TICK; f++) {
                    float pt = f / (float) FRAMES_PER_TICK;
                    ae.transform().position(line.apply(tick - 1 + pt));
                    var mesh = new AraTrailFoldScenario.MeshCapture();
                    renderer.renderQueue(mesh, List.of(trail), camera, pt);
                    var points = points(mesh);
                    if (tick <= 3 || points.size() < 3) continue;
                    frames++;
                    if (points.get(1).centre.x - points.get(0).centre.x > 1e-4f) back++;
                }
            }
        } finally {
            renderer.dispose();
        }
        String label = "lagging emitter, smoothness " + smoothness + ", time scale " + timeScale;
        Photon.LOGGER.info("[ara_view_continuity] {}: {} frames, {} drawn back behind the newest point", label, frames, back);
        ctx.check(label + ": frames drawn", frames > 100, "> 100", frames);
        ctx.check(label + ": the head is never drawn behind the newest point", back == 0, 0, back);
    }

    /**
     * The Soul Ink updraft's settings with a colour a shader decodes bytes from (green 174 as a seed): smoothing must
     * hand every vertex the bytes it was given, or the seed flickers as the trail's points move past.
     */
    private static void keepsItsColour(TestContext ctx, String label, DoubleFunction<Vector3f> path, int smoothness) {
        var ae = new AraTrailEmitter();
        var config = ae.config;
        config.alignment = AraTrailConfig.TrailAlignment.View;
        config.textureMode = AraTrailConfig.TextureMode.Tile;
        config.smoothness = smoothness;
        config.thickness = 0.22f;
        config.time = 0.532f;
        config.timeInterval = 0.048f;
        config.minDistance = 0f;
        config.maxLength = 0.92f;
        config.lengthFade = 0.35f;
        config.initialColor = 0xFF33AE80;
        config.initialVelocity = new Vector3f(0, 0.54f, 0);
        config.physicsSetting.setEnable(true);
        config.physicsSetting.inertia = 0.051f;
        config.physicsSetting.velocitySmoothing = 0.18f;
        config.physicsSetting.damping = 0.43f;
        config.physicsSetting.gravity = new Vector3f(0, 1.15f, 0);
        ae.transform().position(path.apply(0));
        var trail = new AraTrailParticle(ae, config);
        trail.setPrevPosition(path.apply(0));
        var renderer = new AraTrailParticleRenderer(config);
        var camera = new Camera();
        place(camera, path.apply(0).add(0, 1, -4));
        int vertices = 0, off = 0, worst = 0;
        try {
            for (int tick = 1; tick <= 60; tick++) {
                ae.transform().position(path.apply(tick));
                trail.updateTick(1f);
                for (int f = 0; f < 3; f++) {
                    ae.transform().position(path.apply(tick + f / 3.0));
                    var mesh = new AraTrailFoldScenario.MeshCapture();
                    renderer.renderQueue(mesh, List.of(trail), camera, f / 3f);
                    for (int i = 0; i < mesh.colors.size(); i++) {
                        int rgb = mesh.colors.getInt(i) >>> 8;
                        vertices++;
                        if (rgb != 0x33AE80) {
                            off++;
                            worst = Math.max(worst, Math.max(Math.abs((rgb >> 16) - 0x33),
                                    Math.max(Math.abs((rgb >> 8 & 0xFF) - 0xAE), Math.abs((rgb & 0xFF) - 0x80))));
                        }
                    }
                }
            }
        } finally {
            renderer.dispose();
        }
        Photon.LOGGER.info("[ara_view_continuity] {}: {} vertices, {} off the colour (by up to {})", label, vertices, off, worst);
        ctx.check(label + ": vertices drawn", vertices > 1000, "> 1000", vertices);
        ctx.check(label + ": every vertex has the trail's colour bytes", off == 0, 0, off + " (by up to " + worst + ")");
    }

    private enum Physics {
        NONE("no physics"), INERTIA("inertia and gravity"), THROWN_UP("thrown up under gravity");

        final String label;

        Physics(String label) {
            this.label = label;
        }
    }

    private static void run(TestContext ctx, String label, DoubleFunction<Vector3f> path, DoubleFunction<Vector3f> eye,
                            int smoothness, Physics physics) {
        var ae = new AraTrailEmitter();
        var config = ae.config;
        config.alignment = AraTrailConfig.TrailAlignment.View;
        config.textureMode = AraTrailConfig.TextureMode.WorldTile;
        config.smoothness = smoothness;
        config.thickness = HALF_WIDTH;
        config.time = 1.5f;
        if (physics != Physics.NONE) {
            config.physicsSetting.setEnable(true);
            config.physicsSetting.inertia = physics == Physics.INERTIA ? 1f : 0f;
            config.physicsSetting.gravity = new Vector3f(0, -6f, 0);
            if (physics == Physics.THROWN_UP) config.initialVelocity = new Vector3f(0, 3f, 0);
        }
        ae.transform().position(path.apply(0));
        var trail = new AraTrailParticle(ae, config);
        trail.setPrevPosition(path.apply(0));
        var renderer = new AraTrailParticleRenderer(config);
        var camera = new Camera();
        int frames = 0, nonFinite = 0, folded = 0, headPinched = 0, pinched = 0, crossed = 0, gpuFrames = 0, gpuOff = 0, disturbed = 0;
        float gpuWorst = 0, stretchAtTick = 0, stretchInTick = 0, headAtTick = 0, headInTick = 0;
        Int2ObjectOpenHashMap<Vector3f> previous = null;
        Vector3f previousHead = null;
        try {
            for (int tick = 1; tick <= TICKS; tick++) {
                // the tick samples the pose a frame at partial ticks 0 draws
                ae.transform().position(path.apply(tick));
                trail.updateTick(1f);
                for (int f = 0; f < FRAMES_PER_TICK; f++) {
                    float pt = f / (float) FRAMES_PER_TICK;
                    ae.transform().position(path.apply(tick + pt));
                    place(camera, eye.apply(tick + pt));
                    var mesh = new AraTrailFoldScenario.MeshCapture();
                    var before = AraTrailFoldScenario.pointState(trail);
                    renderer.renderQueue(mesh, List.of(trail), camera, pt);
                    if (!Arrays.equals(before, AraTrailFoldScenario.pointState(trail))) disturbed++;
                    nonFinite += mesh.nonFinite;
                    var points = points(mesh);
                    if (points.size() < 3) {
                        previous = null;
                        previousHead = null;
                        continue;
                    }
                    frames++;
                    folded += mesh.facing().folded();
                    float arc = 0;
                    for (int k = 0; k < points.size(); k++) {
                        if (k > 0) arc += points.get(k).centre.distance(points.get(k - 1).centre);
                        if (points.get(k).section.length() >= 1e-4f) continue;
                        pinched++;
                        if (arc < HALF_WIDTH) headPinched++;
                    }
                    for (int k = 0; k + 1 < points.size(); k++) {
                        var a = points.get(k).section;
                        var b = points.get(k + 1).section;
                        if (a.length() >= 1e-4f && b.length() >= 1e-4f && a.dot(b) < 0) crossed++;
                    }
                    if (f % 3 == 0) {
                        ctx.require(label + ": instances uploaded", renderer.uploadInstances(List.of(trail), camera, pt));
                        if (!Arrays.equals(before, AraTrailFoldScenario.pointState(trail))) disturbed++;
                        var gpu = AraTrailFoldScenario.expandUploadedRibbon(points.size());
                        gpuFrames++;
                        if (gpu.positions.size() != mesh.positions.size()) {
                            gpuOff++;
                        } else {
                            for (int i = 0; i < gpu.positions.size(); i++) {
                                gpuWorst = Math.max(gpuWorst, gpu.positions.get(i).distance(mesh.positions.get(i)));
                            }
                        }
                    }
                    var stretches = followed(points);
                    var head = points.getFirst().section.length() >= 1e-4f ? points.getFirst().section.normalize(new Vector3f()) : null;
                    if (previous != null && tick > 10) {
                        float worst = 0;
                        for (var entry : stretches.int2ObjectEntrySet()) {
                            var then = previous.get(entry.getIntKey());
                            if (then != null) worst = Math.max(worst, degrees(entry.getValue(), then));
                        }
                        float headTurn = head != null && previousHead != null ? degrees(head, previousHead) : 0;
                        if (f == 0) {
                            stretchAtTick = Math.max(stretchAtTick, worst);
                            headAtTick = Math.max(headAtTick, headTurn);
                        } else {
                            stretchInTick = Math.max(stretchInTick, worst);
                            headInTick = Math.max(headInTick, headTurn);
                        }
                    }
                    previous = stretches;
                    previousHead = head;
                }
            }
        } finally {
            renderer.dispose();
        }
        Photon.LOGGER.info("[ara_view_continuity] {}: {} frames, folded {}, pinched {} (by the head {}), neighbours crossed {}, "
                        + "a stretch of trail turned at most {} deg between frames at a tick ({} within one), the head {} ({}), "
                        + "gpu {} frames, {} off by count, worst {}",
                label, frames, folded, pinched, headPinched, crossed, stretchAtTick, stretchInTick, headAtTick, headInTick,
                gpuFrames, gpuOff, gpuWorst);
        ctx.check(label + ": frames drawn", frames > 300, "> 300", frames);
        ctx.check(label + ": every vertex is finite", nonFinite == 0, 0, nonFinite);
        ctx.check(label + ": drawing leaves the simulated points as they were", disturbed == 0, 0, disturbed + " frames");
        ctx.check(label + ": no triangle folds over", folded == 0, 0, folded);
        ctx.check(label + ": the head never pinches shut", headPinched == 0, 0, headPinched);
        ctx.check(label + ": the instanced path builds the same vertices", gpuOff == 0 && gpuWorst < 1e-4f,
                "0 / < 1e-4", gpuOff + " / " + gpuWorst);
        // a tick's new point must not jolt what the frames before it drew: seen this close to edge-on a frame within a
        // tick turns it too, but a jolt turns it several times as far
        ctx.check(label + ": the trail turns no more at a tick than between the frames within one",
                stretchAtTick <= Math.max(stretchInTick * 1.5f, 8f), "<= max(1.5 x " + stretchInTick + ", 8)", stretchAtTick);
        ctx.check(label + ": the head turns no more at a tick than between the frames within one",
                headAtTick <= Math.max(headInTick * 1.5f, 8f), "<= max(1.5 x " + headInTick + ", 8)", headAtTick);
    }

    private static float degrees(Vector3f a, Vector3f b) {
        return (float) Math.toDegrees(a.angle(b));
    }

    record RenderedPoint(Vector3f centre, Vector3f section, float u) {}

    /** Each drawn point's path point, section (+ side minus - side) and u, newest first: segment k is (B1, B0, A0), (A0, A1, B1). */
    private static List<RenderedPoint> points(AraTrailFoldScenario.MeshCapture mesh) {
        var points = new ArrayList<RenderedPoint>();
        int segments = mesh.positions.size() / 6;
        for (int k = 0; k < segments; k++) {
            points.add(point(mesh, 6 * k + 2, 6 * k + 1));
        }
        if (segments > 0) points.add(point(mesh, 6 * segments - 2, 6 * segments - 1));
        return points;
    }

    private static RenderedPoint point(AraTrailFoldScenario.MeshCapture mesh, int a, int b) {
        return new RenderedPoint(mesh.pathPoint(a, b), new Vector3f(mesh.positions.get(a)).sub(mesh.positions.get(b)), mesh.uvs.get(b).x);
    }

    /**
     * The section (normalized) at every {@link #FOLLOWED} of texture u from the newest half width to the end of the tail
     * ({@link #TAIL_END}), keyed by the u: World
     * Tile u is the distance the emitter had come when it laid that stretch down, so the key follows it from frame to frame.
     * Pinched stretches are left out.
     */
    private static Int2ObjectOpenHashMap<Vector3f> followed(List<RenderedPoint> points) {
        var out = new Int2ObjectOpenHashMap<Vector3f>();
        float newest = points.getFirst().u - HALF_WIDTH, oldest = points.getLast().u + TAIL_END;
        for (int k = 0; k + 1 < points.size(); k++) {
            var a = points.get(k);
            var b = points.get(k + 1);
            if (a.section.length() < 1e-4f || b.section.length() < 1e-4f) continue;
            float high = Math.min(a.u, newest), low = Math.max(b.u, oldest);
            for (int key = (int) Math.ceil(low / FOLLOWED); key * FOLLOWED <= high; key++) {
                float f = a.u == b.u ? 0 : (a.u - key * FOLLOWED) / (a.u - b.u);
                var section = new Vector3f(a.section).lerp(b.section, f);
                if (section.length() >= 1e-4f) out.putIfAbsent(key, section.normalize());
            }
        }
        return out;
    }

    private static final Method SET_POSITION;

    static {
        try {
            SET_POSITION = Camera.class.getDeclaredMethod("setPosition", Vec3.class);
            SET_POSITION.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void place(Camera camera, Vector3f eye) {
        try {
            SET_POSITION.invoke(camera, new Vec3(eye.x, eye.y, eye.z));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
