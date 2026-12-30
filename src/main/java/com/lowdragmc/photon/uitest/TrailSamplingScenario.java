package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.DummyWorld;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.FXSceneOptions;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.IEffectExecutor;
import com.lowdragmc.photon.client.fx.VanillaParticleHost;
import com.lowdragmc.photon.client.gameobject.CameraAnchorObject;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.ForceOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.TrailsSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailLifetimeMode;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailPoseSampler;
import com.lowdragmc.photon.client.gameobject.particle.TrailSamplingMode;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle.Point;
import com.lowdragmc.photon.client.gameobject.particle.renderer.AraTrailParticleRenderer;
import com.lowdragmc.photon.client.gameobject.particle.renderer.CameraMotion;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TrailParticleRenderer;
import com.lowdragmc.photon.uitest.AraTrailFoldScenario.MeshCapture;
import com.lowdragmc.photon.uitest.TrailReviewFixesScenario.StripCapture;
import net.minecraft.client.Camera;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.DoublePredicate;

/**
 * Frame / Fixed Rate trail sampling. A fast swing keeps its arc: every sample lies on it at the rate's own times, facing
 * the way the emitter did, with the life and inertia it has had since, at any time scale. Drawing a frame again or
 * through the instanced path records nothing twice, and the head still follows the frame without hiding the newest
 * sample. Emission switched off and on, and the mode switched while running, leave no stray points; Min Distance and
 * Max Length still apply; particle trails and the plain trail's history sample the same way; in a running effect the
 * pose the executor reports reaches an emitter offset from the root. Old saves load as Tick.
 */
@LDLRegisterClient(name = "trail_sampling", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class TrailSamplingScenario implements UIScenario {
    private static final float RADIUS = 1.5f;
    /** A turn a tick: round the circle in 7.2 ticks, a fast swing. */
    private static final double TURN = Math.toRadians(50);
    private static final float[] PARTIAL_TICKS = {0f, 0.25f, 0.5f, 0.75f};
    private final List<BlockEffectExecutor> executors = new ArrayList<>();

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "trail").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("old saves: without the sampling fields a trail loads as Tick, and a saved choice comes back", ctx -> {
            var provider = ctx.mc().level.registryAccess();
            var ara = new AraTrailConfig();
            var araTag = ara.serializeNBT(provider);
            ctx.require("ara trail config saves the sampling fields", araTag.contains("samplingMode") && araTag.contains("sampleRate"));
            araTag.remove("samplingMode");
            araTag.remove("sampleRate");
            var oldAra = new AraTrailConfig();
            oldAra.deserializeNBT(provider, araTag);
            ctx.check("ara trail saved before sampling: Tick, 60 Hz", oldAra.samplingMode == TrailSamplingMode.Tick
                    && oldAra.sampleRate == 60, "Tick 60", oldAra.samplingMode + " " + oldAra.sampleRate);
            ara.samplingMode = TrailSamplingMode.FixedRate;
            ara.sampleRate = 90;
            var loadedAra = new AraTrailConfig();
            loadedAra.deserializeNBT(provider, ara.serializeNBT(provider));
            ctx.check("ara trail: Fixed Rate 90 saved and loaded", loadedAra.samplingMode == TrailSamplingMode.FixedRate
                    && loadedAra.sampleRate == 90, "FixedRate 90", loadedAra.samplingMode + " " + loadedAra.sampleRate);

            var trail = new TrailConfig();
            var trailTag = trail.serializeNBT(provider);
            ctx.require("trail config saves the sampling fields", trailTag.contains("samplingMode") && trailTag.contains("sampleRate"));
            trailTag.remove("samplingMode");
            trailTag.remove("sampleRate");
            var oldTrail = new TrailConfig();
            oldTrail.deserializeNBT(provider, trailTag);
            ctx.check("trail saved before sampling: Tick, 60 Hz", oldTrail.getSamplingMode() == TrailSamplingMode.Tick
                    && oldTrail.getSampleRate() == 60, "Tick 60", oldTrail.getSamplingMode() + " " + oldTrail.getSampleRate());
            trail.setSamplingMode(TrailSamplingMode.Frame);
            var loadedTrail = new TrailConfig();
            loadedTrail.deserializeNBT(provider, trail.serializeNBT(provider));
            ctx.check("trail: Frame saved and loaded", loadedTrail.getSamplingMode() == TrailSamplingMode.Frame,
                    "Frame", loadedTrail.getSamplingMode());

            // the effects saved in this run directory before sampling existed, if any, read only
            var root = new File(ctx.mc().gameDirectory, "ldlib2/assets/photon/fx");
            var files = new ArrayList<File>();
            collectFx(root, files);
            int old = 0, trails = 0, notTick = 0;
            for (var file : files) {
                var name = root.toPath().relativize(file.toPath()).toString().replace('\\', '/');
                var id = Photon.id(name.substring(0, name.length() - ".fx".length()));
                var raw = FXHelper.readTag(id, false);
                if (raw == null || raw.toString().contains("samplingMode")) continue;
                var fx = FXHelper.getFX(id, false);
                if (fx == null) continue;
                old++;
                for (var object : fx.getFxData().objects()) {
                    var modes = new ArrayList<TrailSamplingMode>();
                    if (object instanceof AraTrailEmitter e) modes.add(e.config.samplingMode);
                    if (object instanceof TrailEmitter e) modes.add(e.config.getSamplingMode());
                    if (object instanceof ParticleEmitter e) {
                        modes.add(e.config.trails.config.getSamplingMode());
                        modes.add(e.config.trails.araConfig.samplingMode);
                    }
                    for (var mode : modes) {
                        trails++;
                        if (mode != TrailSamplingMode.Tick) notTick++;
                    }
                }
            }
            Photon.LOGGER.info("[trail_sampling] {} effects saved before sampling, {} trail configs, {} not Tick", old, trails, notTick);
            ctx.check("every trail in the effects saved before sampling loads as Tick", notTick == 0, 0,
                    notTick + " of " + trails + " in " + old + " files");
        })

        .step("ara: a fast swing keeps its arc, each point facing the way the emitter did, its uv running on", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var swing = new Swing(camera.getPosition().toVector3f().add(0, 0, -6), RADIUS);
            for (var variant : Variant.values()) {
                try (var rig = new AraRig(swing, variant.mode, variant.sampler, 1f, c -> {})) {
                    rig.run(camera, 20);
                    rig.tickAndDraw(camera, true);
                    var points = rig.trail.getPoints();
                    float vertex = 0, sag = 0, timing = 0, life = 0, facing = 0, uv = 0;
                    for (int i = 0; i < points.size(); i++) {
                        var point = points.get(points.size() - 1 - i);
                        vertex = Math.max(vertex, swing.error(point.position));
                        facing = Math.max(facing, Math.max(degrees(point.tangent, swing.outward(point.position)),
                                degrees(point.normal, new Vector3f(0, 0, -1))));
                        if (i > 0) {
                            var newer = points.get(points.size() - i);
                            sag = Math.max(sag, swing.error(new Vector3f(newer.position).add(point.position).mul(0.5f)));
                            uv = Math.max(uv, Math.abs(newer.texcoord - point.texcoord - newer.position.distance(point.position)));
                        }
                        if (variant.mode == TrailSamplingMode.FixedRate) {
                            double age = i / 3.0;
                            life = Math.max(life, Math.abs(point.life - (float) (1 - age / 20)));
                            if (variant.sampler) {
                                timing = Math.max(timing, point.position.distance(swing.position(rig.time(0) - age)));
                            }
                        }
                    }
                    var label = "ara " + variant.label;
                    Photon.LOGGER.info("[trail_sampling] {}: {} points, vertex off the arc {}, chord sag {}, facing off {} deg, uv off {}",
                            label, points.size(), vertex, sag, facing, uv);
                    ctx.check(label + ": each point faces the way the emitter did then", facing < 0.1f, "< 0.1 deg", facing);
                    ctx.check(label + ": the uv runs on by the distance between points", uv < 1e-4f, "< 1e-4", uv);
                    switch (variant) {
                        case TICK -> ctx.check(label + ": a point a tick cuts the arc short (the problem)", sag > 0.1f,
                                "> 0.1", sag);
                        case FRAME -> {
                            ctx.check(label + ": every point on the arc", vertex < 1e-4f, "< 1e-4", vertex);
                            ctx.check(label + ": a point a frame", points.size() >= 80, ">= 80", points.size());
                        }
                        case FIXED -> {
                            ctx.check(label + ": within the frames' chords of the arc", vertex < 0.01f, "< 0.01", vertex);
                            ctx.check(label + ": 60 points a second, each as old as its own time", points.size() >= 59
                                    && life < 1e-4f, ">= 59, < 1e-4", points.size() + ", " + life);
                        }
                        case FIXED_SAMPLED -> {
                            ctx.check(label + ": every point is the pose at its own time", timing < 1e-4f, "< 1e-4", timing);
                            ctx.check(label + ": 60 points a second, each as old as its own time", points.size() >= 59
                                    && life < 1e-4f, ">= 59, < 1e-4", points.size() + ", " + life);
                            ctx.check(label + ": the chords hug the arc", sag < 0.02f, "< 0.02", sag);
                        }
                    }
                }
            }

            // what is drawn with Smoothness 4: the head at the frame, the curve on the arc
            var cameraPos = camera.getPosition().toVector3f();
            for (var variant : new Variant[]{Variant.TICK, Variant.FIXED_SAMPLED}) {
                try (var rig = new AraRig(swing, variant.mode, variant.sampler, 1f, c -> c.smoothness = 4)) {
                    rig.run(camera, 20);
                    var path = pathPoints(rig.draw(camera, 0.5f), cameraPos);
                    // the spline doubles its end points: the two segments at the head, and the one at the tail, bend most
                    float headEnd = 0, body = 0;
                    for (int j = 0; j < path.size() - 5; j++) {
                        float error = swing.error(path.get(j));
                        if (j < 8) headEnd = Math.max(headEnd, error);
                        else body = Math.max(body, error);
                    }
                    float head = path.isEmpty() ? Float.NaN : path.getFirst().distance(swing.position(rig.time(0.5f)));
                    var label = "ara " + variant.label + ", smoothness 4";
                    Photon.LOGGER.info("[trail_sampling] {}: drawn curve off the arc {} by the head, {} along the body", label,
                            headEnd, body);
                    ctx.check(label + ": the head is drawn at the frame's pose", head < 1e-3f, "< 1e-3", head);
                    if (variant.sampler) {
                        ctx.check(label + ": the drawn curve stays on the arc, by the head and along the body",
                                headEnd < 0.01f && body < 1e-3f, "< 0.01 / < 1e-3", headEnd + " / " + body);
                    }
                }
            }
        })

        .step("ara: a frame drawn again or instanced records nothing twice; the head follows without hiding a sample", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var cameraPos = camera.getPosition().toVector3f();
            var swing = new Swing(cameraPos.add(0, 0, -6, new Vector3f()), RADIUS);
            for (int smoothness : new int[]{1, 4}) {
                var label = "ara Fixed Rate 60, real poses, smoothness " + smoothness;
                int frames = 0, diverged = 0, disturbed = 0;
                float cpuHead = 0, gpuHead = 0, newest = 0;
                try (var once = new AraRig(swing, TrailSamplingMode.FixedRate, true, 1f, c -> c.smoothness = smoothness);
                     var often = new AraRig(swing, TrailSamplingMode.FixedRate, true, 1f, c -> c.smoothness = smoothness)) {
                    for (int tick = 1; tick <= 12; tick++) {
                        once.tick();
                        often.tick();
                        for (float pt : PARTIAL_TICKS) {
                            once.draw(camera, pt);
                            often.pose(often.time(pt));
                            often.trail.updateDynamicData(pt);
                            often.trail.sampleFrame(pt);
                            var sampled = state(often.trail);
                            var mesh = often.draw(camera, pt);
                            if (!Arrays.equals(sampled, state(often.trail))) disturbed++;
                            often.draw(camera, pt);
                            boolean uploaded = often.renderer.uploadInstances(List.of(often.trail), camera, pt);
                            often.draw(camera, pt);
                            if (!Arrays.equals(state(once.trail), state(often.trail))) diverged++;
                            if (tick < 3) continue;
                            ctx.require(label + ": instances uploaded", uploaded);
                            frames++;
                            double now = often.time(pt);
                            var path = pathPoints(mesh, cameraPos);
                            cpuHead = Math.max(cpuHead, path.getFirst().distance(swing.position(now)));
                            var staged = AraTrailFoldScenario.stagedPoints();
                            var gpu = new Vector3f(staged.get(0), staged.get(1), staged.get(2)).add(cameraPos);
                            gpuHead = Math.max(gpuHead, gpu.distance(swing.position(now)));
                            if (smoothness == 1) {
                                // the newest sample, at the last 60 Hz step: the head's own point when the frame is on it
                                double latest = Math.floor(now * 3 + 1e-6) / 3;
                                double expected = latest < now - 1e-6 ? latest : latest - 1 / 3.0;
                                newest = Math.max(newest, path.get(1).distance(swing.position(expected)));
                            }
                        }
                    }
                }
                ctx.check(label + ": frames drawn", frames == 40, 40, frames);
                ctx.check(label + ": drawn four times a frame, twice more and instanced, the points are as if drawn once",
                        diverged == 0, 0, diverged);
                ctx.check(label + ": drawing leaves the sampled points as they were", disturbed == 0, 0, disturbed);
                ctx.check(label + ": the head is drawn at the frame's pose, CPU and instanced", cpuHead < 1e-3f && gpuHead < 1e-3f,
                        "< 1e-3", "cpu " + cpuHead + " gpu " + gpuHead);
                if (smoothness == 1) {
                    ctx.check(label + ": the newest sample is drawn where it was taken, behind the head", newest < 1e-3f,
                            "< 1e-3", newest);
                }
            }
        })

        .step("ara: lives and inertia start at each sample's own time", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var cameraPos = camera.getPosition().toVector3f();
            var swing = new Swing(cameraPos.add(0, 0, -6, new Vector3f()), RADIUS);
            var drift = new Vector3f(0, 0, 2); // blocks a second, out of the swing's plane
            try (var rig = new AraRig(swing, TrailSamplingMode.FixedRate, true, 1f, c -> drift(c, drift))) {
                rig.run(camera, 6);
                rig.tick();
                var points = rig.trail.getPoints();
                float[] off = flownOff(rig, swing, drift, points.size());
                ctx.check("ara inertia: at the tick each point has flown for its own age", off[0] < 1e-4f && points.size() == 19,
                        "19 points within 1e-4", points.size() + " points within " + off[0]);
                ctx.check("ara inertia: each life is the lifetime less its own age", off[1] < 1e-5f, "< 1e-5", off[1]);
                float drawn = 0, head = 0;
                for (float pt : new float[]{0.25f, 0.5f, 0.75f}) {
                    var path = pathPoints(rig.draw(camera, pt), cameraPos);
                    double now = rig.time(pt), latest = Math.floor(now * 3 + 1e-6) / 3;
                    head = Math.max(head, path.getFirst().distance(swing.position(now)));
                    for (int j = 1; j < path.size() - 2; j++) {
                        double time = latest - (j - 1) / 3.0;
                        var expected = swing.position(time).add(new Vector3f(drift).mul((float) ((now - time) / 20)));
                        drawn = Math.max(drawn, path.get(j).distance(expected));
                    }
                }
                ctx.check("ara inertia: drawn between ticks, a point sampled then has flown only since", drawn < 1e-3f, "< 1e-3", drawn);
                ctx.check("ara inertia: the head is drawn at the frame's pose, not flown", head < 1e-3f, "< 1e-3", head);
            }
        })

        .step("ara: sped up (in substeps) or slowed down, drawn or not, samples keep the effect's own clock", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var swing = new Swing(camera.getPosition().toVector3f().add(0, 0, -6), RADIUS);
            var drift = new Vector3f(0, 0, 2);
            for (float scale : new float[]{0.5f, 1.5f, 2f}) {
                // undrawn is a trail off screen: only the ticks sample it
                for (boolean drawn : new boolean[]{true, false}) {
                    var label = "ara time scale " + scale + (drawn ? "" : ", undrawn");
                    try (var rig = new AraRig(swing, TrailSamplingMode.FixedRate, true, scale, c -> drift(c, drift))) {
                        rig.run(camera, 8, drawn);
                        rig.tick();
                        // the oldest point is the first pose seen, off the 60 Hz steps
                        float[] off = flownOff(rig, swing, drift, rig.trail.getPoints().size() - 1);
                        ctx.check(label + ", real poses: every point is the pose at its own time, flown for its own age",
                                off[0] < 1e-4f, "< 1e-4", off[0]);
                        ctx.check(label + ", real poses: each life is the lifetime less its own age", off[1] < 1e-5f, "< 1e-5", off[1]);
                    }
                    try (var rig = new AraRig(swing, TrailSamplingMode.FixedRate, false, scale, c -> {})) {
                        rig.run(camera, 8, drawn);
                        rig.tickAndDraw(camera, drawn);
                        // between the poses seen (each frame's, or only each tick's), at the sample's own time
                        float step = drawn ? scale / 4 : scale, off = 0;
                        var points = rig.trail.getPoints();
                        double latest = Math.floor(rig.time(0) * 3 + 1e-6) / 3;
                        for (int i = 0; i < points.size() - 1; i++) {
                            var point = points.get(points.size() - 1 - i);
                            double time = latest - i / 3.0;
                            double from = Math.floor(time / step - 1e-6) * step;
                            var expected = swing.position(from).lerp(swing.position(from + step), (float) ((time - from) / step));
                            off = Math.max(off, point.position.distance(expected));
                        }
                        ctx.check(label + ", interpolated: each point on the line between the poses seen, at its own time",
                                off < 1e-4f, "< 1e-4", off);
                    }
                }
            }
        })

        .step("ara: a trail born part way through a sped-up tick finds where game ticks begin from the next one", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var swing = new Swing(camera.getPosition().toVector3f().add(0, 0, -6), RADIUS);
            for (float scale : new float[]{1.5f, 2f}) {
                for (boolean drawn : new boolean[]{true, false}) {
                    var label = "ara born in the last substep at time scale " + scale + (drawn ? "" : ", undrawn");
                    try (var rig = new AraRig(swing, TrailSamplingMode.FixedRate, true, scale, c -> {})) {
                        rig.tickBornLate();
                        if (drawn) for (float pt : PARTIAL_TICKS) rig.draw(camera, pt);
                        rig.run(camera, 8, drawn);
                        rig.tick();
                        // a newborn trail can't tell how much of its first tick is left: only its first point is off
                        var points = rig.trail.getPoints();
                        float off = 0;
                        for (int i = 1; i < points.size(); i++) {
                            var point = points.get(i);
                            off = Math.max(off, point.position.distance(swing.position(rig.time(0) - (1 - point.life) * 20)));
                        }
                        ctx.check(label + ": every later point is the pose at the time its life tells", off < 1e-4f, "< 1e-4", off);
                    }
                }
            }
        })
        .step("ara and trail: a time scale changed between ticks leaves every sample at the game time it stands for", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var swing = new Swing(camera.getPosition().toVector3f().add(0, 0, -6), RADIUS);
            float[] scales = {1, 2, 2, 0.25f, 0.25f, 1, 1.5f, 0.5f, 3, 1, 1};
            for (boolean drawn : new boolean[]{true, false}) {
                float seen = drawn ? 0.25f : 1f;
                for (boolean sampled : new boolean[]{true, false}) {
                    var label = (drawn ? "" : "undrawn, ") + (sampled ? "real poses" : "interpolated");
                    var spans = new Spans();
                    float off = 0;
                    // an ara trail's clock after a tick is that game tick; frames run on into the next tick's span
                    try (var rig = new AraRig(swing, TrailSamplingMode.FixedRate, sampled, 1f, c -> {})) {
                        double clock = 0;
                        for (int k = 0; k < scales.length; k++) {
                            spans.add(clock, scales[k], k);
                            rig.step(scales[k]);
                            clock += scales[k];
                            if (drawn && k < scales.length - 1) for (float pt : PARTIAL_TICKS) rig.draw(camera, pt);
                        }
                        for (var point : rig.trail.getPoints()) {
                            double game = spans.game(clock - (1 - point.life) * 20);
                            off = Math.max(off, point.position.distance(expected(swing, game, sampled ? 0 : seen)));
                        }
                    }
                    // a tick sped up past its frames leaves steps between the newest sample and pose seen, off the frames' line
                    float limit = drawn && !sampled ? 0.04f : 1e-4f;
                    ctx.check("ara, time scale changing, " + label + ": every point where the emitter was at its game time",
                            off < limit, "< " + limit, off);
                    // a plain trail's tick stands for the game tick before it, and its frames for the span that tick took
                    spans = new Spans();
                    off = 0;
                    try (var rig = new TrailRig(swing, sampled ? Variant.FIXED_SAMPLED : Variant.FIXED, 1f)) {
                        for (int k = 0; k < scales.length; k++) {
                            spans.add(rig.trail.getHistory().clock(), scales[k], k);
                            rig.step(scales[k]);
                            if (drawn && k < scales.length - 1) for (float pt : PARTIAL_TICKS) rig.draw(camera, pt);
                        }
                        var history = rig.trail.getHistory();
                        for (int i = 0; i < history.size(); i++) {
                            double game = spans.game(history.sampleTime(i));
                            off = Math.max(off, history.samplePosition(i, new Vector3f()).distance(expected(swing, game, sampled ? 0 : seen)));
                        }
                    }
                    ctx.check("trail, time scale changing, " + label + ": every sample where the head was at its game time",
                            off < 1e-4f, "< 1e-4", off);
                }
            }
        })
        .step("ara: inertia carries the emitter's velocity between samples, the same however often it is drawn", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var swing = new Swing(camera.getPosition().toVector3f().add(0, 0, -6), RADIUS);
            List<Vector3f> drawnVelocities = new ArrayList<>();
            for (float smoothing : new float[]{1f, 0.5f}) {
                for (boolean drawn : new boolean[]{true, false}) {
                    var label = "ara inertia, velocity smoothing " + smoothing + (drawn ? "" : ", undrawn");
                    try (var rig = new AraRig(swing, TrailSamplingMode.FixedRate, true, 1f, c -> {
                        c.physicsSetting.setEnable(true);
                        c.physicsSetting.inertia = 1;
                        c.physicsSetting.damping = 0;
                        c.physicsSetting.velocitySmoothing = smoothing;
                    })) {
                        rig.run(camera, 8, drawn);
                        rig.tick();
                        var points = rig.trail.getPoints();
                        if (smoothing == 1f) {
                            // unsmoothed, each point flies on as the blade moved from the sample before it
                            double latest = Math.floor(rig.time(0) * 3 + 1e-6) / 3;
                            float off = 0;
                            for (int i = 0; i < points.size() - 1; i++) {
                                double time = latest - i / 3.0;
                                var chord = swing.position(time).sub(swing.position(time - 1 / 3.0)).mul(60f);
                                off = Math.max(off, points.get(points.size() - 1 - i).velocity.distance(chord) / chord.length());
                            }
                            ctx.check(label + ": every point's velocity is the blade's since the sample before",
                                    off < 1e-3f, "< 1e-3 of it", off);
                        } else if (drawn) {
                            for (var point : points) drawnVelocities.add(new Vector3f(point.velocity));
                        } else {
                            float off = points.size() == drawnVelocities.size() ? 0 : Float.POSITIVE_INFINITY;
                            for (int i = 0; i < points.size() && i < drawnVelocities.size(); i++) {
                                off = Math.max(off, points.get(i).velocity.distance(drawnVelocities.get(i)));
                            }
                            ctx.check(label + ": smoothed the same as when drawn at four frames a tick", off < 1e-3f, "< 1e-3", off);
                        }
                    }
                }
            }
        })
        .step("ara: a head Min Distance holds flies only from the time it was moved to", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var swing = new Swing(camera.getPosition().toVector3f().add(0, 0, -6), RADIUS);
            var drift = new Vector3f(0, 0, 2);
            for (boolean drawn : new boolean[]{true, false}) {
                var label = "ara head held by Min Distance" + (drawn ? "" : ", undrawn");
                try (var rig = new AraRig(swing, TrailSamplingMode.FixedRate, true, 1f, c -> {
                    drift(c, drift);
                    c.minDistance = 100;
                })) {
                    rig.run(camera, 4, drawn);
                    rig.tick();
                    var points = rig.trail.getPoints();
                    float off = points.getLast().position.distance(swing.position(rig.time(0)));
                    ctx.check(label + ": two points, the head moved to the newest pose and not flown before it",
                            points.size() == 2 && off < 1e-4f, "2, < 1e-4", points.size() + ", " + off);
                }
            }
        })
        .step("ara: in a trail space moving on its own, samples between poses take the space as it was then", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var swing = new Swing(camera.getPosition().toVector3f().add(0, 0, -6), RADIUS);
            var origin = new Vector3f(swing.pivot()).add(0, -3, 0);
            Path space = time -> new Vector3f(origin).add((float) time * 0.5f, 0, 0);
            Path local = time -> swing.position(time).sub(space.position(time));
            for (boolean drawn : new boolean[]{true, false}) {
                for (boolean sampled : new boolean[]{true, false}) {
                    var label = "ara in a moving Local space" + (drawn ? "" : ", undrawn") + (sampled ? ", real poses" : ", interpolated");
                    try (var rig = new AraRig(space, TrailSamplingMode.FixedRate, false, 1f, c -> c.space = AraTrailConfig.TrailSpace.Local)) {
                        rig.trail.setWorldPositionSupplier(pt -> swing.position(rig.time(pt)));
                        if (sampled) {
                            rig.trail.setPoseSampler((partialTicks, position, rotation) -> {
                                position.set(swing.position(rig.time(partialTicks)));
                                rotation.identity();
                                return true;
                            });
                        }
                        rig.run(camera, 8, drawn);
                        rig.tickAndDraw(camera, drawn);
                        var points = rig.trail.getPoints();
                        double latest = Math.floor(rig.time(0) * 3 + 1e-6) / 3;
                        float off = 0;
                        for (int i = 0; i < points.size(); i++) {
                            var expected = expected(local, latest - i / 3.0, sampled ? 0 : drawn ? 0.25f : 1f);
                            off = Math.max(off, points.get(points.size() - 1 - i).position.distance(expected));
                        }
                        ctx.check(label + ": every point where the emitter was in the space at its time", off < 1e-4f, "< 1e-4", off);
                    }
                }
            }
        })
        .step("ara: emission off and on, and the mode switched while running, leave no stray points", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var swing = new Swing(camera.getPosition().toVector3f().add(0, 0, -6), RADIUS);
            try (var rig = new AraRig(swing, TrailSamplingMode.FixedRate, false, 1f, c -> {})) {
                rig.run(camera, 5);
                rig.emitter.config.emit = false;
                rig.run(camera, 3);
                rig.emitter.config.emit = true;
                rig.run(camera, 4);
                rig.tick();
                var points = rig.trail.getPoints();
                int breaks = 0, inGap = 0;
                double resumed = Double.NaN;
                for (int i = 0; i < points.size(); i++) {
                    var point = points.get(i);
                    double time = rig.time(0) - (1 - point.life) * 20;
                    if (point.discontinuous) {
                        breaks++;
                        if (i + 1 < points.size()) resumed = rig.time(0) - (1 - points.get(i + 1).life) * 20;
                    }
                    if (time > 5 + 2 / 3.0 + 1e-3 && time < 9 - 1e-3) inGap++;
                }
                ctx.check("ara emission off for ticks 6-8: one break, nothing sampled while off, picked up again at tick 9",
                        breaks == 1 && inGap == 0 && Math.abs(resumed - 9) < 1e-3, "1, 0, 9", breaks + ", " + inGap + ", " + resumed);
            }
            try (var rig = new AraRig(swing, TrailSamplingMode.FixedRate, false, 1f, c -> {})) {
                float vertex = 0;
                int nonFinite = 0, unborn = 0;
                for (var mode : new TrailSamplingMode[]{TrailSamplingMode.FixedRate, TrailSamplingMode.Tick, TrailSamplingMode.Frame,
                        TrailSamplingMode.FixedRate, TrailSamplingMode.Tick, TrailSamplingMode.FixedRate}) {
                    rig.emitter.config.samplingMode = mode;
                    for (int tick = 0; tick < 3; tick++) {
                        rig.tick();
                        for (var point : rig.trail.getPoints()) {
                            if (!point.position.isFinite() || !Float.isFinite(point.life)) nonFinite++;
                            if (point.bornAfter != 0) unborn++;
                            vertex = Math.max(vertex, swing.error(point.position));
                        }
                        for (float pt : PARTIAL_TICKS) nonFinite += rig.draw(camera, pt).nonFinite;
                    }
                }
                ctx.check("ara mode switched while running: every point and vertex finite, on the arc, born by the tick",
                        nonFinite == 0 && unborn == 0 && vertex < 0.01f, "0, 0, < 0.01", nonFinite + ", " + unborn + ", " + vertex);
            }
        })

        .step("ara: Min Distance spaces the samples, a still emitter adds none, Max Length still cuts", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var cameraPos = camera.getPosition().toVector3f();
            var origin = cameraPos.add(-1, 0, -6, new Vector3f());
            float speed = 0.045f; // 0.015 a sample at 60 Hz
            Path line = t -> new Vector3f(origin).add((float) (Math.min(t, 40) * speed), 0, 0);
            try (var rig = new AraRig(line, TrailSamplingMode.FixedRate, false, 1f, c -> {
                c.minDistance = 0.1f;
                c.time = 5f;
            })) {
                rig.run(camera, 40);
                var points = rig.trail.getPoints();
                float closest = Float.MAX_VALUE, farthest = 0;
                for (int i = 1; i < points.size() - 1; i++) {
                    float d = points.get(i).position.distance(points.get(i - 1).position);
                    closest = Math.min(closest, d);
                    farthest = Math.max(farthest, d);
                }
                int moving = points.size();
                ctx.check("ara Min Distance 0.1: the points left behind are a Min Distance apart, less one sample at most",
                        closest > 0.085f - 1e-3f && farthest < 0.1f + 1e-3f, "0.085 .. 0.1", closest + " .. " + farthest);
                ctx.check("ara Min Distance 0.1: far fewer points than 60 a second", moving <= 22, "<= 22", moving);
                rig.run(camera, 10);
                ctx.check("ara Min Distance 0.1: standing still adds no points", points.size() == moving, moving, points.size());
            }

            var swing = new Swing(cameraPos.add(0, 0, -6, new Vector3f()), RADIUS);
            float worst = 0;
            try (var rig = new AraRig(swing, TrailSamplingMode.FixedRate, true, 1f, c -> {
                c.smoothness = 4;
                c.maxLength = 2f;
            })) {
                for (int tick = 1; tick <= 12; tick++) {
                    rig.tick();
                    for (float pt : PARTIAL_TICKS) {
                        var path = pathPoints(rig.draw(camera, pt), cameraPos);
                        if (tick < 4) continue;
                        float length = 0;
                        for (int j = 1; j < path.size(); j++) length += path.get(j).distance(path.get(j - 1));
                        worst = Math.max(worst, Math.abs(length - 2f));
                    }
                }
            }
            ctx.check("ara Max Length 2 on a 60 Hz swing: the drawn trail is that long", worst < 0.03f, "< 0.03 off", worst);
        })

        .step("trail: Frame / Fixed Rate fill the history window, once a frame however often it is drawn", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var swing = new Swing(camera.getPosition().toVector3f().add(0, 0, -6), RADIUS);
            for (var variant : Variant.values()) {
                var label = "trail " + variant.label;
                int diverged = 0;
                float onArc = 0, spacing = 0;
                int size;
                double step = switch (variant.mode) {
                    case Tick -> 1;
                    case Frame -> 0.25;
                    case FixedRate -> 1 / 3.0;
                };
                try (var once = new TrailRig(swing, variant); var often = new TrailRig(swing, variant)) {
                    for (int tick = 1; tick <= 15; tick++) {
                        once.tick();
                        often.tick();
                        for (float pt : PARTIAL_TICKS) {
                            once.draw(camera, pt);
                            often.draw(camera, pt);
                            often.draw(camera, pt);
                            often.renderer.uploadInstances(List.of(often.trail), camera, pt);
                            if (!Arrays.equals(once.history(), often.history())) diverged++;
                        }
                    }
                    var history = once.trail.getHistory();
                    size = history.size();
                    for (int i = 0; i < size; i++) {
                        float time = history.sampleTime(i);
                        onArc = Math.max(onArc, history.samplePosition(i, new Vector3f()).distance(swing.position(time)));
                        if (i > 0) spacing = Math.max(spacing, (float) Math.abs(time - history.sampleTime(i - 1) - step));
                    }
                }
                Photon.LOGGER.info("[trail_sampling] {}: {} samples, off the pose at their time {}, spacing off {}", label,
                        size, onArc, spacing);
                ctx.check(label + ": drawn twice and instanced, the history is as if drawn once", diverged == 0, 0, diverged);
                ctx.check(label + ": a sample every " + (float) step + " ticks", spacing < 1e-4f && size >= 15 / step - 1,
                        ">= " + (int) (15 / step - 1) + ", within 1e-4", size + ", " + spacing);
                float limit = variant == Variant.FIXED ? 0.01f : 1e-4f;
                ctx.check(label + ": each sample where the head was at its time", onArc < limit, "< " + limit, onArc);
            }
            try (var rig = new TrailRig(swing, Variant.FIXED)) {
                for (var mode : new TrailSamplingMode[]{TrailSamplingMode.FixedRate, TrailSamplingMode.Tick, TrailSamplingMode.FixedRate,
                        TrailSamplingMode.Frame, TrailSamplingMode.Tick, TrailSamplingMode.FixedRate}) {
                    rig.trail.getConfig().setSamplingMode(mode);
                    for (int tick = 0; tick < 3; tick++) {
                        rig.tick();
                        for (float pt : PARTIAL_TICKS) rig.draw(camera, pt);
                    }
                }
                var history = rig.trail.getHistory();
                float onArc = 0;
                for (int i = 0; i < history.size(); i++) onArc = Math.max(onArc, swing.error(history.samplePosition(i, new Vector3f())));
                ctx.check("trail mode switched while running: every sample on the arc", onArc < 0.01f, "< 0.01", onArc);
            }
        })

        .step("trail: sped up (in substeps) or slowed down, drawn or not, samples keep the effect's own clock", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var swing = new Swing(camera.getPosition().toVector3f().add(0, 0, -6), RADIUS);
            for (float scale : new float[]{0.5f, 2f}) {
                for (boolean drawn : new boolean[]{true, false}) {
                    for (var variant : new Variant[]{Variant.FIXED, Variant.FIXED_SAMPLED}) {
                        var label = "trail time scale " + scale + (drawn ? "" : ", undrawn") + ", " + variant.label;
                        float step = drawn ? scale / 4 : scale, off = 0, spacing = 0;
                        int size;
                        try (var rig = new TrailRig(swing, variant, scale)) {
                            for (int tick = 0; tick < 8; tick++) {
                                rig.tick();
                                if (drawn) for (float pt : PARTIAL_TICKS) rig.draw(camera, pt);
                            }
                            rig.tick();
                            var history = rig.trail.getHistory();
                            size = history.size();
                            for (int i = 0; i < size; i++) {
                                float time = history.sampleTime(i);
                                double from = Math.floor(time / step - 1e-6) * step;
                                var expected = variant.sampler ? swing.position(time)
                                        : swing.position(from).lerp(swing.position(from + step), (float) ((time - from) / step));
                                off = Math.max(off, history.samplePosition(i, new Vector3f()).distance(expected));
                                if (i > 0) spacing = Math.max(spacing, Math.abs(time - history.sampleTime(i - 1) - 1 / 3f));
                            }
                        }
                        int expectedSize = (int) (8 * scale * 3);
                        ctx.check(label + ": a sample every 1/3 tick of its own clock", spacing < 1e-4f && size >= expectedSize,
                                ">= " + expectedSize + ", within 1e-4", size + ", " + spacing);
                        ctx.check(label + (variant.sampler ? ": each sample the pose at its time" : ": each sample on the line between the poses seen"),
                                off < 1e-4f, "< 1e-4", off);
                    }
                }
            }
        })
        .step("particle trails sample too: an ara trail and a Window trail behind a moving particle", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var emitter = TrailReviewFixesScenario.movingEmitter(40f, NumberFunction.constant(1f), 0.05f, true, TrailLifetimeMode.Window);
            var trails = emitter.config.trails;
            trails.setTrailType(TrailsSetting.TrailType.ARA_TRAIL);
            trails.araConfig.samplingMode = TrailSamplingMode.FixedRate;
            trails.araConfig.minDistance = 0.01f;
            emitter.reset();
            emitter.emit(1);
            var araRenderer = new AraTrailParticleRenderer(trails.araConfig);
            AraTrailParticle ara = null;
            try {
                for (int tick = 0; tick < 12; tick++) {
                    emitter.tick();
                    ara = firstOf(emitter, AraTrailParticle.class);
                    if (ara == null) continue;
                    for (float pt : PARTIAL_TICKS) araRenderer.renderQueue(new MeshCapture(), List.of(ara), camera, pt);
                }
            } finally {
                araRenderer.dispose();
            }
            ctx.require("particle ara trail exists", ara != null);
            var points = new ArrayList<Vector3f>();
            for (var point : ara.getPoints()) points.add(point.position);
            float araUneven = unevenAlongX(points.subList(Math.min(points.size(), 6), points.size()));
            ctx.check("particle ara trail at 60 Hz: evenly spaced along the particle's line, never back", araUneven < 1e-3f,
                    "< 1e-3 over " + points.size(), araUneven);

            emitter = TrailReviewFixesScenario.movingEmitter(40f, NumberFunction.constant(1f), 0.05f, true, TrailLifetimeMode.Window);
            emitter.config.trails.config.setSamplingMode(TrailSamplingMode.FixedRate);
            emitter.reset();
            emitter.emit(1);
            var trailRenderer = new TrailParticleRenderer(emitter.config.trails.config);
            TrailParticle trail = null;
            try {
                for (int tick = 0; tick < 12; tick++) {
                    emitter.tick();
                    trail = TrailReviewFixesScenario.firstTrail(emitter);
                    if (trail == null) continue;
                    for (float pt : PARTIAL_TICKS) trailRenderer.renderQueue(new StripCapture(), List.of(trail), camera, pt);
                }
            } finally {
                trailRenderer.dispose();
            }
            ctx.require("particle trail exists", trail != null);
            var history = trail.getHistory();
            var samples = new ArrayList<Vector3f>();
            float spacing = 0;
            for (int i = 0; i < history.size(); i++) {
                samples.add(history.samplePosition(i, new Vector3f()));
                if (i > 0) spacing = Math.max(spacing, Math.abs(history.sampleTime(i) - history.sampleTime(i - 1) - 1 / 3f));
            }
            ctx.check("particle trail at 60 Hz: a sample every third of a tick", spacing < 1e-4f && history.size() >= 30,
                    ">= 30 within 1e-4", history.size() + " within " + spacing);
            float trailUneven = unevenAlongX(samples.subList(Math.min(samples.size(), 6), samples.size()));
            ctx.check("particle trail at 60 Hz: evenly spaced along the particle's line, never back", trailUneven < 1e-3f,
                    "< 1e-3 over " + samples.size(), trailUneven);
        })

        .step("carried without a pose sampler, whatever updates first: every trail follows the poses drawn", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var swing = new Swing(camera.getPosition().toVector3f().add(0, 0, -6), RADIUS);
            for (var host : Host.values()) {
                for (var order : RootOrder.values()) {
                    for (var mode : new TrailSamplingMode[]{TrailSamplingMode.FixedRate, TrailSamplingMode.Frame}) {
                        var worst = new Worst();
                        for (int fps : new int[]{120, 60, 45, 24, 13}) followsDrawn(camera, new CarriedRig(swing, mode, host, order), fps, 1, worst);
                        worst.check(ctx, host + ", root " + order + ", " + mode);
                    }
                }
                for (float rate : new float[]{0.5f, 2}) {
                    var worst = new Worst();
                    for (int fps : new int[]{60, 24}) {
                        followsDrawn(camera, new CarriedRig(swing, TrailSamplingMode.FixedRate, host, RootOrder.FIRST), fps, rate, worst);
                    }
                    worst.check(ctx, host + ", effect at rate " + rate);
                }
            }
        })

        .step("carried without a pose sampler: what ticks still record", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var swing = new Swing(camera.getPosition().toVector3f().add(0, 0, -6), RADIUS);
            for (int fps : new int[]{120, 45}) {
                try (var rig = new CarriedRig(swing, TrailSamplingMode.FixedRate, Host.FRAMES, RootOrder.FIRST)) {
                    rig.run(camera, 14, fps, t -> true);
                    for (var kind : CarriedRig.OWN_PATH) {
                        float off = 0;
                        int checked = 0;
                        for (var sample : rig.samples(kind)) {
                            long tick = Math.round(sample.time);
                            var at = Math.abs(sample.time - tick) < 1e-3 ? rig.particleAt.get(kind).get((int) tick) : null;
                            if (at == null) continue;
                            checked++;
                            off = Math.max(off, sample.position.distance(at));
                        }
                        ctx.check(kind + ", " + fps + " fps: a particle on its own path keeps its pose at each tick",
                                off < 1e-3f && checked >= 10, "< 1e-3 over >= 10", off + " over " + checked);
                    }
                }
            }
            try (var rig = new CarriedRig(swing, TrailSamplingMode.FixedRate, Host.FRAMES, RootOrder.FIRST)) {
                rig.run(camera, 14, 60, t -> t < 6 || t >= 12);
                // a point a tick at best, each up to a frame late: the sag of a chord of 4/3 ticks
                float sag = (float) (RADIUS * (1 - Math.cos(TURN * 2 / 3)));
                for (var kind : CarriedRig.ON_ROOT) {
                    float off = 0;
                    for (var sample : rig.samples(kind)) {
                        var inPlane = new Vector3f(sample.position.x, sample.position.y, swing.pivot.z);
                        if (sample.time > 6.5 && sample.time < 11.5) off = Math.max(off, swing.error(inPlane));
                    }
                    ctx.check(kind + ", hidden for six ticks: they keep its path", off < sag * 1.05f, "< " + sag, off);
                }
            }
            try (var rig = new CarriedRig(swing, TrailSamplingMode.FixedRate, Host.TIMELINE, RootOrder.FIRST)) {
                rig.run(camera, 6, 60, t -> true);
                for (int i = 0; i < 4; i++) rig.tick();
                for (var kind : CarriedRig.ON_ROOT) {
                    float off = 0;
                    int checked = 0;
                    for (var sample : rig.samples(kind)) {
                        if (sample.time < 7 - 1e-3 || Math.abs(sample.time - Math.round(sample.time)) > 1e-3) continue;
                        checked++;
                        off = Math.max(off, sample.position.distance(rig.drawnAt(kind, sample)));
                    }
                    ctx.check(kind + ", four ticks in one frame, each at its real pose: all kept", off < 1e-3f && checked == 4,
                            "< 1e-3 over 4", off + " over " + checked);
                }
            }
            try (var rig = new CarriedRig(swing, TrailSamplingMode.FixedRate, Host.TICKS_TOO, RootOrder.LAST)) {
                rig.run(camera, 6, 60, t -> true);
                PhotonParticleManager.setFastSimulation(true);
                boolean kept = true;
                try {
                    for (int i = 0; i < 12; i++) {
                        rig.tick();
                        for (var kind : CarriedRig.ON_ROOT) kept &= Math.abs(rig.samples(kind).getLast().time - rig.tick) < 1e-3;
                    }
                } finally {
                    PhotonParticleManager.setFastSimulation(false);
                }
                ctx.check("a seek, which draws nothing: every tick records", kept, true, kept);
            }
        })

        .step("carried by frames only: the end of a trail, its speed, and a head held by Min Distance", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var swing = new Swing(camera.getPosition().toVector3f().add(0, 0, -6), RADIUS);
            for (var order : new RootOrder[]{RootOrder.FIRST, RootOrder.LAST_IN_TICKS}) {
                for (int rate : new int[]{20, 60}) {
                    try (var rig = new CarriedRig(swing, TrailSamplingMode.FixedRate, Host.FRAMES, order)) {
                        rig.ara.config.sampleRate = rate;
                        ((TrailEmitter) rig.object("trail")).config.setSampleRate(rate);
                        rig.run(camera, 6, 60, t -> true);
                        rig.tick();
                        for (var kind : List.of("ara", "trail")) {
                            ((Emitter) rig.object(kind)).remove(false);
                            var end = rig.samples(kind).getLast();
                            float off = end.position.distance(rig.pose());
                            ctx.check(kind + ", " + rate + " Hz, root " + order + ": removed in a tick, it ends where it was last drawn",
                                    off < 1e-3f && Math.abs(end.time - rig.tick) < 1e-3, "0 at " + rig.tick, off + " at " + end.time);
                        }
                    }
                }
            }
            try (var rig = new CarriedRig(swing, TrailSamplingMode.FixedRate, Host.FRAMES, RootOrder.FIRST)) {
                rig.run(camera, 6, 60, t -> true);
                rig.tick();
                var moved = rig.pose().add(16, 0, 0);
                for (var kind : List.of("ara", "trail")) {
                    rig.trail(kind, IParticle.class).shiftFxSpace(16, 0, 0);
                    ((Emitter) rig.object(kind)).remove(false);
                    float off = rig.samples(kind).getLast().position.distance(moved);
                    ctx.check(kind + ": the origin moves before it is removed, its end moves along", off < 1e-3f, "< 1e-3", off);
                }
            }
            for (boolean drawn : new boolean[]{true, false}) {
                try (var rig = new CarriedRig(swing, TrailSamplingMode.FixedRate, Host.FRAMES, RootOrder.FIRST)) {
                    rig.ara.config.sampleRate = 20;
                    CarriedRig.still(rig.ara.config);
                    rig.run(camera, 6, 60, t -> true);
                    rig.tick();
                    var last = rig.pose();
                    rig.ara.config.emit = false;
                    if (drawn) rig.draw(camera, 0.3f, true);
                    else rig.tick();
                    var points = rig.araTrail(rig.ara).getPoints();
                    float off = points.getLast().position.distance(last);
                    ctx.check("ara, emission stopped after a tick, then a " + (drawn ? "frame" : "tick") + ": it ends where it was last drawn",
                            off < 1e-3f, "< 1e-3", off);
                }
            }
            float speed = (float) (RADIUS * TURN * 20);
            for (var mode : new TrailSamplingMode[]{TrailSamplingMode.FixedRate, TrailSamplingMode.Frame}) {
                try (var rig = new CarriedRig(swing, mode, Host.FRAMES, RootOrder.FIRST)) {
                    CarriedRig.still(rig.ara.config);
                    rig.ara.config.physicsSetting.inertia = 1;
                    rig.ara.config.physicsSetting.velocitySmoothing = 1;
                    rig.run(camera, 14, 60, t -> true);
                    float fastest = 0, slowest = Float.POSITIVE_INFINITY;
                    var points = rig.araTrail(rig.ara).getPoints();
                    for (int i = 2; i < points.size(); i++) {
                        fastest = Math.max(fastest, points.get(i).velocity.length());
                        slowest = Math.min(slowest, points.get(i).velocity.length());
                    }
                    ctx.check("ara, " + mode + ": points leave at the blade's speed", fastest < speed * 1.05f && slowest > speed * 0.9f,
                            "about " + speed, slowest + " to " + fastest);
                }
            }
            try (var rig = new CarriedRig(swing, TrailSamplingMode.FixedRate, Host.FRAMES, RootOrder.FIRST)) {
                CarriedRig.still(rig.ara.config);
                rig.ara.config.minDistance = 100;
                rig.ara.config.physicsSetting.gravity = new Vector3f(0, -10, 0);
                rig.run(camera, 14, 60, t -> true);
                float fall = rig.araTrail(rig.ara).getPoints().getLast().velocity.length();
                ctx.check("ara, head held by Min Distance: gravity doesn't build up on it", fall < 0.6f, "< a tick's 0.5", fall);
            }
            var anchor = new CameraAnchorObject();
            var child = new AraTrailEmitter();
            child.transform().parent(anchor.transform());
            boolean active = child.isPlacedByFrames();
            anchor.setSelfActive(false);
            ctx.check("under a camera anchor, frames place an emitter while the anchor is active", active && !child.isPlacedByFrames(),
                    "true, false", active + ", " + child.isPlacedByFrames());
        })

        .step("in an effect: the executor reports the root's pose, an emitter offset from the root carries it along", ctx -> {
            var player = ctx.mc().player;
            ctx.require("client player exists", player != null);
            Phase3RenderPipelineScenario.aimSkyward(ctx, 0f);
            var basis = Phase3RenderPipelineScenario.cameraBasis(ctx);
            var eye = new Vector3f((float) basis.eye().x, (float) basis.eye().y, (float) basis.eye().z);
            var pivot = new Vector3f(eye).add(Phase3RenderPipelineScenario.toLocalOffset(basis, 0, 0, 6f));
            var swing = new Swing(pivot, RADIUS);
            var fx = new FX();
            var emitter = new AraTrailEmitter();
            emitter.setName("blade");
            emitter.config.samplingMode = TrailSamplingMode.FixedRate;
            emitter.config.sampleRate = 60;
            emitter.config.minDistance = 0.01f;
            emitter.config.thickness = 0.1f;
            emitter.config.smoothness = 4;
            // out along the blade: the trail runs round a circle half a block wider than the root's
            emitter.transform().localPosition(new Vector3f(0.5f, 0, 0));
            var anchor = new CameraAnchorObject();
            var anchored = new AraTrailEmitter();
            anchored.setName("anchored");
            anchored.config.samplingMode = TrailSamplingMode.FixedRate;
            anchored.transform().parent(anchor.transform());
            fx.getFxData().objects().addAll(List.of(emitter, anchor, anchored));
            var bp = BlockPos.containing(eye.x, eye.y, eye.z);
            long start = VanillaParticleHost.INSTANCE.tickCount();
            // the host's tick count moves before any effect object ticks, whatever order they tick in
            var exec = new BlockEffectExecutor(fx, player.level(), bp) {
                double time(float partialTicks) {
                    return VanillaParticleHost.INSTANCE.tickCount() - start + partialTicks;
                }

                void place(IFXObject root, double time) {
                    root.updatePos(swing.position(time));
                    root.updateRotation(swing.rotation(time));
                }

                @Override
                public void updateFXObjectTick(IFXObject fxObject) {
                    super.updateFXObjectTick(fxObject);
                    if (getRuntime() != null && fxObject == getRuntime().root) place(fxObject, time(0));
                }

                @Override
                public void updateFXObjectFrame(IFXObject fxObject, float partialTicks) {
                    if (getRuntime() != null && fxObject == getRuntime().root) place(fxObject, time(partialTicks));
                }

                final Set<IFXObject> asked = new HashSet<>();

                @Override
                public boolean sampleRootPose(IFXObject root, float partialTicks, Vector3f position, Quaternionf rotation) {
                    asked.add(root);
                    if (getRuntime() == null || root != getRuntime().root) return false;
                    position.set(swing.position(time(partialTicks)));
                    rotation.set(swing.rotation(time(partialTicks)));
                    return true;
                }
            };
            exec.setAllowMulti(true);
            exec.start();
            executors.add(exec);
            ctx.require("FX executor started", exec.getRuntime() != null);
            ctx.put("pivot", pivot);
            ctx.put("asked", exec.asked);
        })
        .ticks(30)
        .step("every point of the running trail is the blade's pose at a 60 Hz step", ctx -> {
            var trail = runningTrail("blade");
            var swing = new Swing(ctx.get("pivot"), RADIUS + 0.5f);
            var points = trail.getPoints();
            float onArc = 0, stepOff = 0;
            for (int i = 0; i < points.size(); i++) {
                onArc = Math.max(onArc, swing.error(points.get(i).position));
                if (i > 0) {
                    double turn = swing.angle(points.get(i).position) - swing.angle(points.get(i - 1).position);
                    turn = Math.IEEEremainder(turn, Math.PI * 2);
                    stepOff = Math.max(stepOff, (float) Math.toDegrees(Math.abs(turn - TURN / 3)));
                }
            }
            Photon.LOGGER.info("[trail_sampling] running trail: {} points, off the wider circle {}, step off {} deg",
                    points.size(), onArc, stepOff);
            ctx.check("running trail: a second's worth of points", points.size() >= 59, ">= 59", points.size());
            ctx.check("running trail: every point on the circle the offset emitter swings round", onArc < 1e-3f, "< 1e-3", onArc);
            ctx.check("running trail: a 60 Hz step of the swing between points", stepOff < 0.05f, "< 0.05 deg", stepOff);
            Set<IFXObject> asked = ctx.get("asked");
            var root = executors.getFirst().getRuntime().root;
            ctx.check("the executor is asked for its own root's pose, never another's", asked.equals(Set.of(root)), "[" + root + "]", asked);
            boolean blade = TrailPoseSampler.fromRoot(runningEmitter("blade"), 0, new Vector3f(), new Quaternionf());
            boolean anchored = TrailPoseSampler.fromRoot(runningEmitter("anchored"), 0, new Vector3f(), new Quaternionf());
            ctx.check("an emitter offset from the root takes the root's pose along; one under a camera anchor doesn't",
                    blade && !anchored, "true, false", blade + ", " + anchored);
        })
        .screenshot("trail_sampling_running")
        .teardown("stop the effect", ctx -> stopAll());
    }

    private enum Variant {
        TICK(TrailSamplingMode.Tick, false, "Tick"),
        FRAME(TrailSamplingMode.Frame, false, "Frame"),
        FIXED(TrailSamplingMode.FixedRate, false, "Fixed Rate 60, interpolated"),
        FIXED_SAMPLED(TrailSamplingMode.FixedRate, true, "Fixed Rate 60, real poses");

        final TrailSamplingMode mode;
        final boolean sampler;
        final String label;

        Variant(TrailSamplingMode mode, boolean sampler, String label) {
            this.mode = mode;
            this.sampler = sampler;
            this.label = label;
        }
    }

    /** A pose over the trail's own time, in ticks. */
    private interface Path {
        Vector3f position(double time);

        default Quaternionf rotation(double time) {
            return new Quaternionf();
        }
    }

    /** A blade swung round a pivot in the xy plane, its right axis pointing out along it. */
    private record Swing(Vector3f pivot, float radius) implements Path {
        @Override
        public Vector3f position(double time) {
            double angle = time * TURN;
            return new Vector3f(pivot).add((float) (Math.cos(angle) * radius), (float) (Math.sin(angle) * radius), 0);
        }

        @Override
        public Quaternionf rotation(double time) {
            return new Quaternionf().rotationZ((float) (time * TURN));
        }

        float error(Vector3f point) {
            float dx = point.x - pivot.x, dy = point.y - pivot.y;
            return Math.max(Math.abs((float) Math.sqrt(dx * dx + dy * dy) - radius), Math.abs(point.z - pivot.z));
        }

        double angle(Vector3f point) {
            return Math.atan2(point.y - pivot.y, point.x - pivot.x);
        }

        Vector3f outward(Vector3f point) {
            return new Vector3f(point.x - pivot.x, point.y - pivot.y, 0);
        }
    }

    /**
     * A standalone ara trail whose emitter is posed along a path by tick and by frame, as an executor does, and stepped
     * in {@link com.lowdragmc.photon.client.gameobject.FXObject#tick()}'s substeps at its time scale.
     */
    private static final class AraRig implements AutoCloseable {
        final AraTrailEmitter emitter = new AraTrailEmitter();
        final AraTrailParticle trail;
        final AraTrailParticleRenderer renderer;
        final Path path;
        final float scale;
        int tick;

        AraRig(Path path, TrailSamplingMode mode, boolean sampler, float scale, Consumer<AraTrailConfig> setup) {
            this.path = path;
            this.scale = scale;
            emitter.setSelfTimeScale(scale);
            var config = emitter.config;
            config.space = AraTrailConfig.TrailSpace.World;
            config.samplingMode = mode;
            config.sampleRate = 60;
            config.minDistance = 0.01f;
            config.thickness = 0.1f;
            config.time = 1f;
            setup.accept(config);
            pose(0);
            trail = new AraTrailParticle(emitter, config);
            trail.setPrevPosition(path.position(0));
            if (sampler) {
                trail.setPoseSampler((partialTicks, position, rotation) -> {
                    position.set(path.position(time(partialTicks)));
                    rotation.set(path.rotation(time(partialTicks)));
                    return true;
                });
            }
            renderer = new AraTrailParticleRenderer(config);
        }

        /** The trail's own time at {@code partialTicks} after the latest tick. */
        double time(float partialTicks) {
            return (tick + partialTicks) * (double) scale;
        }

        void pose(double time) {
            emitter.transform().position(path.position(time));
            emitter.transform().rotation(path.rotation(time));
        }

        void tick() {
            step(scale);
        }

        /** A tick with, when {@code drawn}, a frame at its very time: what a tick owes is left to the frame after it. */
        void tickAndDraw(Camera camera, boolean drawn) {
            tick();
            if (drawn) draw(camera, 0);
        }

        /** A game tick at {@code timeScale}; the rig's own scale stays the clock {@link #time} runs on. */
        void step(float timeScale) {
            emitter.setSelfTimeScale(timeScale);
            tick++;
            pose(time(0));
            trail.syncOrigin();
            for (float owed = timeScale; owed > 1e-6f; owed -= 1f) trail.updateTick(Math.min(owed, 1f));
        }

        /** The first tick of a trail born in its last substep, as a particle's trail is when the particle spawns there. */
        void tickBornLate() {
            tick++;
            pose(time(0));
            trail.updateTick(scale - (float) Math.floor(scale - 1e-6f));
        }

        MeshCapture draw(Camera camera, float partialTicks) {
            pose(time(partialTicks));
            var mesh = new MeshCapture();
            renderer.renderQueue(mesh, List.of(trail), camera, partialTicks);
            return mesh;
        }

        void run(Camera camera, int ticks) {
            run(camera, ticks, true);
        }

        void run(Camera camera, int ticks, boolean drawn) {
            for (int i = 0; i < ticks; i++) {
                tick();
                if (drawn) for (float pt : PARTIAL_TICKS) draw(camera, pt);
            }
        }

        @Override
        public void close() {
            renderer.dispose();
        }
    }

    /** A standalone plain trail whose head is where the path was a tick ago plus the frame, as a moving emitter's is. */
    private static final class TrailRig implements AutoCloseable {
        final TrailEmitter emitter;
        final TrailParticle trail;
        final TrailParticleRenderer renderer;
        final float scale;
        int tick;

        TrailRig(Path path, Variant variant) {
            this(path, variant, 1f);
        }

        TrailRig(Path path, Variant variant, float scale) {
            this.scale = scale;
            emitter = new TrailEmitter(new TrailConfig());
            emitter.setSelfTimeScale(scale);
            emitter.config.setLifetimeMode(TrailLifetimeMode.Window);
            emitter.config.setTime(40);
            emitter.config.setMinVertexDistance(0.01f);
            emitter.config.setSamplingMode(variant.mode);
            emitter.config.setSampleRate(60);
            trail = new TrailParticle(emitter, emitter.config);
            trail.setHeadPositionSupplier(pt -> path.position((tick - 1 + pt) * scale));
            if (variant.sampler) {
                trail.setPoseSampler((partialTicks, position, rotation) -> {
                    position.set(path.position((tick - 1 + partialTicks) * scale));
                    return true;
                });
            }
            renderer = new TrailParticleRenderer(emitter.config);
        }

        void tick() {
            step(scale);
        }

        void step(float timeScale) {
            emitter.setSelfTimeScale(timeScale);
            tick++;
            trail.syncOrigin();
            for (float owed = timeScale; owed > 1e-6f; owed -= 1f) trail.updateTick(Math.min(owed, 1f));
        }

        void draw(Camera camera, float partialTicks) {
            renderer.renderQueue(new StripCapture(), List.of(trail), camera, partialTicks);
        }

        float[] history() {
            var history = trail.getHistory();
            var out = new float[history.size() * 4];
            var position = new Vector3f();
            for (int i = 0; i < history.size(); i++) {
                history.samplePosition(i, position);
                out[i * 4] = position.x;
                out[i * 4 + 1] = position.y;
                out[i * 4 + 2] = position.z;
                out[i * 4 + 3] = history.sampleTime(i);
            }
            return out;
        }

        @Override
        public void close() {
            renderer.dispose();
        }
    }

    /** A point a trail kept: when it was recorded for, on the executor's clock, and where. */
    private record Kept(double time, Vector3f position) {
    }

    /** Who places what, and when: {@code FRAMES} is an executor following an entity or a bone. */
    private enum Host {
        FRAMES, TICKS_TOO, TIMELINE, FRAMES_AND_TIMELINE
    }

    /** When the root updates among the emitters, which differs between launches; opaque trails can draw before it too. */
    private enum RootOrder {
        FIRST, LAST_IN_TICKS, LAST
    }

    /** The farthest any trail of several rigs strayed, and which. */
    private static final class Worst {
        float off, spacing;
        String offAt = "", spacingAt = "", short_ = "";

        void check(TestContext ctx, String label) {
            Photon.LOGGER.info("[trail_sampling] {}: off the poses drawn {} ({}), spacing off {}", label, off, offAt, spacing);
            ctx.check(label + ": every point where the emitter was drawn at its time", off < 2e-3f, "< 2e-3", off + " " + offAt);
            ctx.check(label + ": evenly timed, none missing", spacing < 1e-3f && short_.isEmpty(), "< 1e-3", spacing + " " + spacingAt + short_);
        }
    }

    private static void followsDrawn(Camera camera, CarriedRig rig, int fps, float rate, Worst worst) {
        try (rig) {
            rig.setRate(rate);
            rig.run(camera, 14, fps, t -> true);
            boolean fixed = rig.mode == TrailSamplingMode.FixedRate;
            double step = 1 / (3.0 * rate);
            for (var kind : CarriedRig.ON_ROOT) {
                var at = kind + " at " + fps + " fps";
                var samples = rig.samples(kind);
                // one born at a tick saw no frame before it: right from its first frame on
                double settled = samples.getFirst().time + 20.0 / fps - 1e-3;
                int checked = 0;
                for (int i = 1; i < samples.size(); i++) {
                    var sample = samples.get(i);
                    if (sample.time > rig.poses.lastKey() || sample.time < settled) continue;
                    checked++;
                    float off = sample.position.distance(rig.drawnAt(kind, sample));
                    if (off > worst.off) {
                        worst.off = off;
                        worst.offAt = at + ", t " + sample.time;
                    }
                    // the oldest is the first pose seen, off the 60 Hz steps
                    float spacing = fixed && i > 1 ? (float) Math.abs(sample.time - samples.get(i - 1).time - step) : 0;
                    if (spacing > worst.spacing) {
                        worst.spacing = spacing;
                        worst.spacingAt = at + ", t " + sample.time;
                    }
                }
                if (checked < (int) (10 * (fixed ? 3 * rate : fps / 20.0)) - 2) worst.short_ += ", " + at + " kept " + checked;
            }
        }
    }

    /** A real effect whose root and emitters are ticked, placed and drawn by hand, in any order. */
    private static final class CarriedRig implements IEffectExecutor, AutoCloseable {
        static final List<String> ON_ROOT = List.of("ara", "trail", "particle ara", "particle trail");
        static final List<String> OWN_PATH = List.of("world particle ara", "world particle trail", "own space particle ara",
                "own space particle trail");
        private static final Vector3f DRIFT = new Vector3f(0, 0, 2), SHIFT = new Vector3f(0, 0.3f, 0.4f);

        final DummyWorld world = new DummyWorld();
        final PhotonParticleManager manager = new PhotonParticleManager(FXSceneOptions.DEFAULT);
        final RandomSource random = RandomSource.create(7);
        final Path path;
        final TrailSamplingMode mode;
        final Host host;
        final RootOrder order;
        final FXRuntime runtime;
        final FXObject root;
        final AraTrailEmitter ara;
        /** Where the emitters were when a trail could see them right: at each frame drawn, and at the ticks that place them in time. */
        final TreeMap<Double, Vector3f> poses = new TreeMap<>();
        final Map<String, Map<Integer, Vector3f>> particleAt = new HashMap<>();
        private final AraTrailParticleRenderer araRenderer = new AraTrailParticleRenderer(new AraTrailConfig());
        private final TrailParticleRenderer trailRenderer = new TrailParticleRenderer(new TrailConfig());
        private float rate = 1;
        int tick;

        CarriedRig(Path path, TrailSamplingMode mode, Host host, RootOrder order) {
            this.path = path;
            this.mode = mode;
            this.host = host;
            this.order = order;
            manager.play();
            world.setParticleManager(manager);
            var fx = new FX();
            var ara = new AraTrailEmitter();
            ara.setName("ara");
            sample(ara.config, mode);
            ara.config.time = 5;
            drift(ara.config, DRIFT);
            var trail = new TrailEmitter(new TrailConfig());
            trail.setName("trail");
            sample(trail.config, mode);
            trail.config.setLifetimeMode(TrailLifetimeMode.Window);
            trail.config.setTime(100);
            fx.getFxData().objects().addAll(List.of(ara, trail));
            for (var name : particles()) fx.getFxData().objects().add(particle(name, mode));
            runtime = fx.createRuntime();
            root = (FXObject) runtime.root;
            place(0, true, true);
            runtime.emit(this);
            var onTick = root.getOnUpdateTick();
            root.setOnUpdateTick(() -> {
                onTick.run();
                place(tick, false, true);
            });
            root.setOnUpdateFrame(partialTicks -> place(tick + (double) partialTicks, false, true));
            this.ara = (AraTrailEmitter) object("ara");
            for (var name : particles()) ((ParticleEmitter) object(name)).emit(1);
        }

        private static List<String> particles() {
            var out = new ArrayList<>(List.of("particle ara", "particle trail"));
            out.addAll(OWN_PATH);
            return out;
        }

        private static ParticleEmitter particle(String name, TrailSamplingMode mode) {
            var emitter = TrailReviewFixesScenario.movingEmitter(100f, NumberFunction.constant(1f), 0.01f, true, TrailLifetimeMode.Window);
            emitter.setName(name);
            boolean ownSpace = name.startsWith("own space");
            emitter.config.setSimulationSpace(name.startsWith("world") ? ParticleConfig.Space.World : ParticleConfig.Space.Local);
            // on its own path it speeds up, turning a corner at each tick; else it sits still on the root
            emitter.config.forceOverLifetime.setEnable(OWN_PATH.contains(name));
            emitter.config.forceOverLifetime.setMode(ForceOverLifetimeSetting.Mode.Acceleration);
            var trails = emitter.config.trails;
            trails.setWorldSpace(!ownSpace);
            trails.araConfig.space = ownSpace ? AraTrailConfig.TrailSpace.Local : AraTrailConfig.TrailSpace.World;
            trails.setTrailType(name.endsWith("ara") ? TrailsSetting.TrailType.ARA_TRAIL : TrailsSetting.TrailType.TRAIL);
            sample(trails.araConfig, mode);
            sample(trails.config, mode);
            return emitter;
        }

        private static void sample(AraTrailConfig config, TrailSamplingMode mode) {
            config.samplingMode = mode;
            config.minDistance = 0.001f;
        }

        private static void sample(TrailConfig config, TrailSamplingMode mode) {
            config.setSamplingMode(mode);
            config.setMinVertexDistance(0.001f);
        }

        static void still(AraTrailConfig config) {
            config.initialVelocity.zero();
        }

        void setRate(float rate) {
            this.rate = rate;
            runtime.setRate(rate);
        }

        IFXObject object(String name) {
            for (var object : runtime.objects.values()) if (name.equals(object.getName())) return object;
            throw new IllegalStateException("no " + name);
        }

        @Override
        public Level getLevel() {
            return world;
        }

        @Override
        public RandomSource getRandomSource() {
            return random;
        }

        private void place(double time, boolean executor, boolean timeline) {
            boolean children = host == Host.TIMELINE || host == Host.FRAMES_AND_TIMELINE;
            if (executor && host == Host.FRAMES_AND_TIMELINE) {
                root.updatePos(new Vector3f(SHIFT).mul((float) time));
            } else if (executor && !children) {
                root.updatePos(path.position(time));
                root.updateRotation(path.rotation(time));
            }
            if (!timeline || !children) return;
            for (var object : runtime.objects.values()) {
                if (object == root) continue;
                object.transform().localPosition(path.position(time));
                object.transform().localRotation(path.rotation(time));
            }
        }

        Vector3f pose() {
            return object("trail").transform().position();
        }

        @Override
        public void updateFXObjectTick(IFXObject object) {
            if (host == Host.TICKS_TOO && object == root) place(tick, true, false);
        }

        @Override
        public void updateFXObjectFrame(IFXObject object, float partialTicks) {
            if (object == root) place(tick + (double) partialTicks, true, false);
        }

        private List<FXObject> objects(boolean rootFirst) {
            var out = new ArrayList<FXObject>();
            for (var object : runtime.objects.values()) if (object != root) out.add((FXObject) object);
            out.add(rootFirst ? 0 : out.size(), root);
            return out;
        }

        void tick() {
            tick++;
            for (var object : objects(order == RootOrder.FIRST)) object.tick();
            if (order == RootOrder.FIRST && (host == Host.TICKS_TOO || host == Host.TIMELINE)) poses.put((double) tick, pose());
            for (var kind : OWN_PATH) {
                var tile = firstOf((ParticleEmitter) object(kind), TileParticle.class);
                if (tile == null) continue;
                particleAt.computeIfAbsent(kind, k -> new HashMap<>())
                        .put(tick, new Vector3f(kind.startsWith("own space") ? tile.getRawSimPos(0) : tile.getFxPos(0)));
            }
        }

        void draw(Camera camera, float partialTicks, boolean shown) {
            CameraMotion.beginFrame();
            boolean rootDrawsLast = order == RootOrder.LAST;
            if (!rootDrawsLast) for (var object : objects(true)) object.updateFrame(partialTicks);
            if (shown) {
                poses.put(tick + (double) partialTicks, pose());
                araRenderer.renderQueue(new MeshCapture(), trails("ara", AraTrailParticle.class), camera, partialTicks);
                trailRenderer.renderQueue(new StripCapture(), trails("trail", TrailParticle.class), camera, partialTicks);
            }
            if (rootDrawsLast) for (var object : objects(false)) object.updateFrame(partialTicks);
        }

        /**
         * {@code ticks} ticks with a frame every 1/{@code fps} s, the first 1 ms after a tick, where the pose the tick saw is
         * a whole frame old; {@code shown}: trails drawn then.
         */
        void run(Camera camera, int ticks, int fps, DoublePredicate shown) {
            int frame = 0;
            while (tick < ticks) {
                tick();
                for (double time; (time = 1.02 + frame * 20.0 / fps) < tick + 1; frame++) draw(camera, (float) (time - tick), shown.test(time));
            }
        }

        private List<IParticle> trails(String suffix, Class<? extends IParticle> type) {
            var out = new ArrayList<IParticle>();
            for (var object : runtime.objects.values()) {
                if (object == root || !object.getName().endsWith(suffix)) continue;
                var trail = trail(object.getName(), type);
                if (trail != null) out.add(trail);
            }
            return out;
        }

        private <T extends IParticle> T trail(String kind, Class<T> type) {
            var emitter = object(kind);
            return emitter instanceof ParticleEmitter particles ? firstOf(particles, type)
                    : type.cast(trailOf(emitter instanceof AraTrailEmitter ? AraTrailEmitter.class : TrailEmitter.class, emitter));
        }

        AraTrailParticle araTrail(AraTrailEmitter emitter) {
            return (AraTrailParticle) trailOf(AraTrailEmitter.class, emitter);
        }

        /** What a trail kept, oldest first. */
        List<Kept> samples(String kind) {
            var out = new ArrayList<Kept>();
            if (kind.endsWith("ara")) {
                var trail = trail(kind, AraTrailParticle.class);
                for (var point : trail.getPoints()) {
                    out.add(new Kept(tick + (point.life - trail.getLifeTime()) * 20 / rate, new Vector3f(point.position)));
                }
            } else {
                var history = trail(kind, TrailParticle.class).getHistory();
                for (int i = 0; i < history.size(); i++) {
                    out.add(new Kept(tick + 1 + (history.sampleTime(i) - history.clock()) / rate, history.samplePosition(i, new Vector3f())));
                }
            }
            return out;
        }

        /** Where the poses seen put {@code sample}; the ara trail's points have drifted since. */
        Vector3f drawnAt(String kind, Kept sample) {
            var from = poses.floorEntry(sample.time + 1e-6);
            var to = poses.ceilingEntry(sample.time - 1e-6);
            if (from == null) from = to;
            if (to == null) to = from;
            var at = new Vector3f(from.getValue());
            if (to.getKey() > from.getKey()) at.lerp(to.getValue(), (float) ((sample.time - from.getKey()) / (to.getKey() - from.getKey())));
            if (kind.equals("ara")) at.add(new Vector3f(DRIFT).mul((float) (Math.max(0, tick - sample.time) * rate / 20)));
            return at;
        }

        @Override
        public void close() {
            araRenderer.dispose();
            trailRenderer.dispose();
            runtime.destroy(true);
            manager.clear();
        }
    }

    private static Object trailOf(Class<?> type, Object emitter) {
        try {
            var field = type.getDeclaredField("trailParticle");
            field.setAccessible(true);
            return field.get(emitter);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** The game time each stretch of a trail's own clock stands for, as ticks at changing time scales stepped it. */
    private static final class Spans {
        private final List<double[]> spans = new ArrayList<>();

        void add(double start, double span, double game) {
            spans.add(new double[]{start, span, game});
        }

        double game(double time) {
            for (int i = spans.size() - 1; i >= 0; i--) {
                var span = spans.get(i);
                if (time >= span[0] - 1e-6) return span[2] + (time - span[0]) / span[1];
            }
            return Double.NaN;
        }
    }

    /** Where a trail samples {@code path} at {@code time}: on it, or on the line between the poses seen every {@code seen}. */
    private static Vector3f expected(Path path, double time, float seen) {
        if (seen <= 0) return path.position(time);
        double from = Math.floor(time / seen - 1e-6) * seen;
        return path.position(from).lerp(path.position(from + seen), (float) ((time - from) / seen));
    }

    private static void drift(AraTrailConfig config, Vector3f drift) {
        config.physicsSetting.setEnable(true);
        config.physicsSetting.inertia = 0;
        config.physicsSetting.damping = 0;
        config.initialVelocity = new Vector3f(drift);
    }

    /**
     * At a tick, how far the newest {@code count} points are from the pose at their 60 Hz step carried on by
     * {@code drift} for their age, and how far their lives are from the lifetime less that age.
     */
    private static float[] flownOff(AraRig rig, Swing swing, Vector3f drift, int count) {
        var points = rig.trail.getPoints();
        double now = rig.time(0), latest = Math.floor(now * 3 + 1e-6) / 3;
        float position = 0, life = 0;
        for (int i = 0; i < count; i++) {
            var point = points.get(points.size() - 1 - i);
            double age = now - (latest - i / 3.0);
            var expected = swing.position(now - age).add(new Vector3f(drift).mul((float) (age / 20)));
            position = Math.max(position, point.position.distance(expected));
            life = Math.max(life, Math.abs(point.life - (float) (1 - age / 20)));
        }
        return new float[]{position, life};
    }

    /** How far points stray from stepping forward along x by an even amount on one line; infinite when too few. */
    private static float unevenAlongX(List<Vector3f> points) {
        if (points.size() < 10) return Float.POSITIVE_INFINITY;
        float step = points.get(1).x - points.get(0).x;
        if (!(step > 0.05f)) return Float.POSITIVE_INFINITY;
        float worst = 0;
        for (int i = 1; i < points.size(); i++) {
            var a = points.get(i - 1);
            var b = points.get(i);
            worst = Math.max(worst, Math.max(Math.abs(b.x - a.x - step), Math.max(Math.abs(b.y - a.y), Math.abs(b.z - a.z))));
        }
        return worst;
    }

    private static float degrees(Vector3f a, Vector3f b) {
        return (float) Math.toDegrees(a.angle(b));
    }

    /** The drawn path, newest first, in world space: where each section crosses the middle of the texture. */
    private static List<Vector3f> pathPoints(MeshCapture mesh, Vector3f cameraPos) {
        var out = new ArrayList<Vector3f>();
        int segments = mesh.positions.size() / 6;
        for (int k = 0; k < segments; k++) out.add(mesh.pathPoint(6 * k + 2, 6 * k + 1).add(cameraPos));
        if (segments > 0) out.add(mesh.pathPoint(6 * segments - 2, 6 * segments - 1).add(cameraPos));
        return out;
    }

    private static float[] state(AraTrailParticle trail) {
        var points = trail.getPoints();
        var state = new float[points.size() * 13];
        for (int i = 0; i < points.size(); i++) {
            Point p = points.get(i);
            int k = i * 13;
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
            state[k + 11] = p.bornAfter;
            state[k + 12] = p.discontinuous ? 1 : 0;
        }
        return state;
    }

    private static <T> T firstOf(ParticleEmitter emitter, Class<T> type) {
        for (var queue : emitter.getParticles().values()) {
            for (IParticle particle : queue) {
                if (type.isInstance(particle)) return type.cast(particle);
            }
        }
        return null;
    }

    private static void collectFx(File directory, List<File> out) {
        var children = directory.listFiles();
        if (children == null) return;
        for (var child : children) {
            if (child.isDirectory()) collectFx(child, out);
            else if (child.getName().endsWith(".fx")) out.add(child);
        }
    }

    private AraTrailParticle runningTrail(String name) {
        return (AraTrailParticle) trailOf(AraTrailEmitter.class, runningEmitter(name));
    }

    private AraTrailEmitter runningEmitter(String name) {
        for (var exec : executors) {
            if (exec.getRuntime() == null) continue;
            for (IFXObject object : exec.getRuntime().objects.values()) {
                if (object instanceof AraTrailEmitter e && name.equals(e.getName())) return e;
            }
        }
        throw new IllegalStateException("no running ara trail emitter " + name);
    }

    private void stopAll() {
        for (var exec : executors) {
            if (exec.getRuntime() != null) exec.getRuntime().destroy(true);
        }
        executors.clear();
    }
}
