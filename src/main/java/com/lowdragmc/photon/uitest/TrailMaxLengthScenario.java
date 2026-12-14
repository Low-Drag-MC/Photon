package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorSelectorConfigurator;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.layout.LayoutProperties;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.TrailsSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.particle.TrailHistoryWindow;
import com.lowdragmc.photon.client.gameobject.particle.TrailLifetimeMode;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.AraTrailParticleRenderer;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TrailParticleRenderer;
import com.lowdragmc.photon.uitest.TrailReviewFixesScenario.MovingHead;
import com.lowdragmc.photon.uitest.TrailReviewFixesScenario.StripCapture;
import dev.vfyjxf.taffy.style.TaffyDisplay;
import net.minecraft.client.Camera;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Max Length on trails and ara trails: the drawn path never exceeds it and reaches it once the trail would be
 * longer, the over-trail / over-length curves span what is left (a tapered tail still ends at zero width), the
 * tail end never steps back, CPU and GPU agree, and a scaled local-space trail measures in simulation units.
 * Length Fade takes the alpha down to 0 at the cut, on top of the other colors, and leaves the head alone.
 */
@LDLRegisterClient(name = "trail_max_length", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class TrailMaxLengthScenario implements UIScenario {
    private static final float MAX = 3f;
    private static final float FADE = 0.5f;
    private static final float[] PARTIAL_TICKS = {0f, 0.25f, 0.5f, 0.75f};

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "trail").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("trail emitter: Window and Per Vertex, smoothed or not", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var cameraPos = camera.getPosition().toVector3f();
            for (var mode : TrailLifetimeMode.values()) {
                for (boolean smooth : new boolean[]{false, true}) {
                    var label = mode + (smooth ? " smoothed" : "");
                    var te = smooth ? new TrailEmitter() : new TrailEmitter(new TrailConfig());
                    te.config.setLifetimeMode(mode);
                    te.config.setTime(40);
                    te.config.setMinVertexDistance(0.05f);
                    te.config.setMaxLength(MAX);
                    te.config.setWidthOverTrail(taper(0f, 1f));
                    var head = new MovingHead();
                    var trail = TrailReviewFixesScenario.standaloneTrail(te, head);
                    var renderer = new TrailParticleRenderer(te.config);
                    var stats = new Stats();
                    for (int tick = 1; tick <= 40; tick++) {
                        head.moveTo(tick * 0.5f);
                        trail.syncOrigin();
                        trail.updateTick(1f);
                        for (float pt : new float[]{0f, 0.25f, 0.5f, 0.75f}) {
                            stats.trailFrame(renderer, trail, camera, cameraPos, pt, tick > 10, MAX, label + " tick " + tick);
                        }
                    }
                    stats.report(ctx, label, 30 * 4);

                    te.config.setMaxLength(0f);
                    var full = frame(renderer, trail, camera, cameraPos, 0.5f);
                    ctx.check(label + ": Max Length 0 draws the whole path again", length(full.points) > 15f,
                            "> 15", length(full.points));
                }
            }
        })

        .step("particle trails, and a scaled local-space trail measures in simulation units", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var cameraPos = camera.getPosition().toVector3f();
            for (var mode : TrailLifetimeMode.values()) {
                for (boolean local : new boolean[]{false, true}) {
                    var label = mode + (local ? " local x2" : " world");
                    var emitter = TrailReviewFixesScenario.movingEmitter(40f, NumberFunction.constant(1f), 0.05f, true, mode);
                    emitter.config.trails.config.setMaxLength(MAX);
                    emitter.config.trails.config.setWidthOverTrail(taper(0f, 1f));
                    if (local) {
                        emitter.config.setSimulationSpace(ParticleConfig.Space.Local);
                        emitter.config.trails.setWorldSpace(false);
                        emitter.transform().localScale(new Vector3f(2f));
                        emitter.reset();
                        emitter.emit(1);
                    }
                    var renderer = new TrailParticleRenderer(emitter.config.trails.config);
                    var stats = new Stats();
                    float expected = local ? 2f * MAX : MAX;
                    for (int tick = 1; tick <= 20; tick++) {
                        emitter.tick();
                        var trail = TrailReviewFixesScenario.firstTrail(emitter);
                        if (trail == null) continue;
                        ctx.require(label + ": trail space as set up", trail.isLocalSpace() == local);
                        for (float pt : new float[]{0f, 0.5f}) {
                            stats.trailFrame(renderer, trail, camera, cameraPos, pt, tick > 8, expected, label + " tick " + tick);
                        }
                    }
                    stats.report(ctx, label, 12 * 2);
                }
            }
        })

        .step("ara trail: flat and smoothed, with a tapered Thickness Over Length", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var cameraPos = camera.getPosition().toVector3f();
            for (int smoothness : new int[]{1, 4}) {
                var label = "ara smoothness " + smoothness;
                var ae = new AraTrailEmitter();
                var config = ae.config;
                config.time = 2f;
                config.smoothness = smoothness;
                config.maxLength = MAX;
                // x runs head (0) -> tail (1)
                config.thicknessOverLength = taper(1f, 0f);
                var head = new MovingHead();
                var trail = new AraTrailParticle(ae, config);
                trail.setWorldPositionSupplier(head::at);
                var renderer = new AraTrailParticleRenderer(config);
                int frames = 0, over = 0, short_ = 0, thickTail = 0, backward = 0, nonFinite = 0;
                float lastTail = Float.NEGATIVE_INFINITY;
                String firstBad = null;
                for (int tick = 1; tick <= 40; tick++) {
                    head.moveTo(tick * 0.5f);
                    trail.updateTick(1f);
                    for (float pt : new float[]{0f, 0.25f, 0.5f, 0.75f}) {
                        var capture = new StripCapture();
                        renderer.renderQueue(capture, List.of(trail), camera, pt);
                        nonFinite += capture.nonFinite;
                        if (capture.positions.size() < 3) continue;
                        frames++;
                        float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
                        for (var p : capture.positions) {
                            minX = Math.min(minX, p.x + cameraPos.x);
                            maxX = Math.max(maxX, p.x + cameraPos.x);
                        }
                        float extent = maxX - minX;
                        var at = "tick " + tick + " pt " + pt + ": extent " + extent;
                        if (extent > MAX + 1e-3f) {
                            over++;
                            if (firstBad == null) firstBad = at;
                        }
                        if (tick > 10 && Math.abs(extent - MAX) > 2e-3f) {
                            short_++;
                            if (firstBad == null) firstBad = at;
                        }
                        float tailSpread = 0f;
                        var tailVertices = new ArrayList<Vector3f>();
                        for (var p : capture.positions) {
                            if (p.x + cameraPos.x < minX + 1e-3f) tailVertices.add(p);
                        }
                        for (var a : tailVertices) for (var b : tailVertices) tailSpread = Math.max(tailSpread, a.distance(b));
                        if (tick > 10 && tailSpread > 1e-3f) thickTail++;
                        if (minX < lastTail - 1e-3f) backward++;
                        lastTail = minX;
                    }
                }
                ctx.check(label + ": frames drawn", frames >= 150, ">= 150", frames);
                ctx.check(label + ": never longer than Max Length, and exactly it once the trail would be longer",
                        over == 0 && short_ == 0, "0 / 0", over + " / " + short_ + (firstBad == null ? "" : " first " + firstBad));
                ctx.check(label + ": the taper still reaches zero at the cut tail", thickTail == 0, 0, thickTail);
                ctx.check(label + ": the tail end never steps back", backward == 0, 0, backward);
                ctx.check(label + ": every vertex is finite", nonFinite == 0, 0, nonFinite);

                config.maxLength = 0f;
                var capture = new StripCapture();
                renderer.renderQueue(capture, List.of(trail), camera, 0.5f);
                float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
                for (var p : capture.positions) {
                    minX = Math.min(minX, p.x);
                    maxX = Math.max(maxX, p.x);
                }
                ctx.check(label + ": Max Length 0 draws the whole trail again", maxX - minX > 15f, "> 15", maxX - minX);
            }
        })

        .step("ara trails in the particle module (head drawn at the particle's partial-tick position)", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var cameraPos = camera.getPosition().toVector3f();
            var emitter = TrailReviewFixesScenario.movingEmitter(40f, NumberFunction.constant(1f), 0.05f, true, TrailLifetimeMode.Window);
            var trails = emitter.config.trails;
            trails.setTrailType(TrailsSetting.TrailType.ARA_TRAIL);
            trails.araConfig.maxLength = MAX;
            emitter.reset();
            emitter.emit(1);
            var renderer = new AraTrailParticleRenderer(trails.araConfig);
            int frames = 0, over = 0, off = 0, nonFinite = 0;
            String firstBad = null;
            for (int tick = 1; tick <= 20; tick++) {
                emitter.tick();
                AraTrailParticle trail = null;
                var queue = emitter.getParticles().get(trails.araConfig.particleRenderType);
                if (queue != null) {
                    for (var p : queue) {
                        if (p instanceof AraTrailParticle ara) trail = ara;
                    }
                }
                if (trail == null) continue;
                for (float pt : new float[]{0f, 0.25f, 0.5f, 0.75f}) {
                    var capture = new StripCapture();
                    renderer.renderQueue(capture, List.of(trail), camera, pt);
                    nonFinite += capture.nonFinite;
                    if (capture.positions.size() < 3) continue;
                    frames++;
                    float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
                    for (var p : capture.positions) {
                        minX = Math.min(minX, p.x + cameraPos.x);
                        maxX = Math.max(maxX, p.x + cameraPos.x);
                    }
                    float extent = maxX - minX;
                    if (extent > MAX + 1e-3f) over++;
                    if (tick > 8 && Math.abs(extent - MAX) > 2e-3f) off++;
                    if ((extent > MAX + 1e-3f || (tick > 8 && Math.abs(extent - MAX) > 2e-3f)) && firstBad == null) {
                        firstBad = "tick " + tick + " pt " + pt + ": extent " + extent;
                    }
                }
            }
            ctx.check("particle ara: frames drawn", frames >= 60, ">= 60", frames);
            ctx.check("particle ara: never longer than Max Length, and exactly it once the trail would be longer",
                    over == 0 && off == 0, "0 / 0", over + " / " + off + (firstBad == null ? "" : " first " + firstBad));
            ctx.check("particle ara: every vertex is finite (no zero-length head segment)", nonFinite == 0, 0, nonFinite);
        })

        .step("Length Fade on trails: Window and Per Vertex, smoothed or not, CPU and GPU", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var cameraPos = camera.getPosition().toVector3f();
            for (var mode : TrailLifetimeMode.values()) {
                for (boolean smooth : new boolean[]{false, true}) {
                    var label = "fade " + mode + (smooth ? " smoothed" : "");
                    var te = smooth ? new TrailEmitter() : new TrailEmitter(new TrailConfig());
                    te.config.setLifetimeMode(mode);
                    te.config.setTime(40);
                    te.config.setMinVertexDistance(0.05f);
                    te.config.setMaxLength(MAX);
                    te.config.setColorOverTrail(NumberFunction.color(0xCCFFFFFF));
                    var head = new MovingHead();
                    var trail = TrailReviewFixesScenario.standaloneTrail(te, head);
                    var renderer = new TrailParticleRenderer(te.config);
                    var cpu = new FadeStats();
                    var gpu = new FadeStats();
                    for (int tick = 1; tick <= 30; tick++) {
                        head.moveTo(tick * 0.5f);
                        trail.syncOrigin();
                        trail.updateTick(1f);
                        for (float pt : PARTIAL_TICKS) {
                            var at = "tick " + tick + " pt " + pt;
                            te.config.setLengthFade(0f);
                            var plain = frame(renderer, trail, camera, cameraPos, pt);
                            var plainGpu = gpuAlpha(renderer, plain.gpu.size());
                            te.config.setLengthFade(FADE);
                            var faded = frame(renderer, trail, camera, cameraPos, pt);
                            var fadedGpu = gpuAlpha(renderer, faded.gpu.size());
                            if (faded.points.size() != plain.points.size() || faded.gpu.size() != plain.gpu.size()) {
                                cpu.reshaped++;
                                continue;
                            }
                            cpu.path(faded.points, stripAlpha(faded.capture, faded.points.size()),
                                    stripAlpha(plain.capture, plain.points.size()), tick > 10, 2.5f / 255f, at);
                            gpu.path(faded.gpu, fadedGpu, plainGpu, tick > 10, 1e-4f, at);
                        }
                    }
                    cpu.report(ctx, label + " (cpu)", 100);
                    gpu.report(ctx, label + " (gpu)", 100);
                }
            }
        })

        .step("Length Fade on ara trails: flat and smoothed, CPU and GPU", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var cameraPos = camera.getPosition().toVector3f();
            for (int smoothness : new int[]{1, 4}) {
                var label = "fade ara smoothness " + smoothness;
                var ae = new AraTrailEmitter();
                var config = ae.config;
                config.time = 2f;
                config.smoothness = smoothness;
                config.maxLength = MAX;
                config.colorOverLength = NumberFunction.color(0xCCFFFFFF);
                var head = new MovingHead();
                var trail = new AraTrailParticle(ae, config);
                trail.setWorldPositionSupplier(head::at);
                var renderer = new AraTrailParticleRenderer(config);
                var cpu = new FadeStats();
                var gpu = new FadeStats();
                try {
                    for (int tick = 1; tick <= 30; tick++) {
                        head.moveTo(tick * 0.5f);
                        trail.updateTick(1f);
                        for (float pt : PARTIAL_TICKS) {
                            var at = "tick " + tick + " pt " + pt;
                            config.lengthFade = 0f;
                            var plain = new StripCapture();
                            renderer.renderQueue(plain, List.of(trail), camera, pt);
                            boolean plainUploaded = renderer.uploadInstances(List.of(trail), camera, pt);
                            var plainGpu = plainUploaded ? stagedAra() : new float[0];
                            config.lengthFade = FADE;
                            var faded = new StripCapture();
                            renderer.renderQueue(faded, List.of(trail), camera, pt);
                            boolean fadedUploaded = renderer.uploadInstances(List.of(trail), camera, pt);
                            var fadedGpu = fadedUploaded ? stagedAra() : new float[0];
                            if (faded.positions.size() < 3) continue;
                            ctx.require(label + ": instances uploaded at " + at, plainUploaded && fadedUploaded);
                            if (faded.positions.size() != plain.positions.size() || fadedGpu.length != plainGpu.length) {
                                cpu.reshaped++;
                                continue;
                            }
                            // a straight run along x: how far a vertex is from the head is how far behind it in x
                            int vertices = faded.positions.size();
                            float[] x = new float[vertices], alpha = new float[vertices], plainAlpha = new float[vertices];
                            for (int i = 0; i < vertices; i++) {
                                x[i] = faded.positions.get(i).x + cameraPos.x;
                                alpha[i] = (faded.colors.get(i) >>> 24) / 255f;
                                plainAlpha[i] = (plain.colors.get(i) >>> 24) / 255f;
                            }
                            cpu.alongX(x, alpha, plainAlpha, tick > 10, 2.5f / 255f, at);
                            int points = fadedGpu.length / 2;
                            float[] gx = new float[points], ga = new float[points], gPlain = new float[points];
                            for (int i = 0; i < points; i++) {
                                gx[i] = fadedGpu[2 * i];
                                ga[i] = fadedGpu[2 * i + 1];
                                gPlain[i] = plainGpu[2 * i + 1];
                            }
                            gpu.alongX(gx, ga, gPlain, tick > 10, 1e-4f, at);
                        }
                    }
                } finally {
                    renderer.dispose();
                }
                cpu.report(ctx, label + " (cpu)", 100);
                gpu.report(ctx, label + " (gpu)", 100);
            }
        })

        .step("ara trail: Max Length counts from the head across a gap, and a smoothed curve keeps its shape", ctx -> {
            var camera = ctx.mc().gameRenderer.getMainCamera();
            var cameraPos = camera.getPosition().toVector3f();
            var origin = new Vector3f(cameraPos).add(-1.5f, -0.5f, -6);
            var ae = new AraTrailEmitter();
            ae.config.emit = false;
            ae.config.thickness = 0.1f;
            // two spans 2.7 long, the older along y + 0, the newer along y + 1
            var trail = new AraTrailParticle(ae, ae.config);
            for (int span = 0; span < 2; span++) {
                for (int i = 0; i < 10; i++) {
                    var point = staticPoint(new Vector3f(origin).add(i * 0.3f, span, 0), i);
                    point.discontinuous = span == 0 && i == 9;
                    trail.getPoints().add(point);
                }
            }
            var renderer = new AraTrailParticleRenderer(ae.config);
            try {
                for (float max : new float[]{0f, 4f, 2f}) {
                    ae.config.maxLength = max;
                    ae.config.lengthFade = max == 4f ? 0.5f : 0f;
                    var capture = new StripCapture();
                    renderer.renderQueue(capture, List.of(trail), camera, 0f);
                    var older = SpanExtent.of(capture, cameraPos, origin, 0);
                    var newer = SpanExtent.of(capture, cameraPos, origin, 1);
                    var label = "ara spans, Max Length " + max;
                    float newerLength = max == 2f ? 2f : 2.7f;
                    ctx.check(label + ": the newer span is cut from the head", Math.abs(newer.length() - newerLength) < 1e-3f,
                            newerLength, newer.length());
                    if (max == 2f) {
                        ctx.check(label + ": the older span, wholly past the cut, isn't drawn", older.vertices == 0, 0, older.vertices);
                    } else {
                        float olderLength = max == 4f ? 1.3f : 2.7f;
                        ctx.check(label + ": the older span keeps only what the newer one leaves of Max Length",
                                older.vertices > 0 && Math.abs(older.length() - olderLength) < 1e-3f, olderLength, older.length());
                    }
                    if (max == 4f) {
                        // the older span's newest end lies 2.7 from the head: (4 - 2.7) / (0.5 * 4)
                        ctx.check(label + ": Length Fade measures the older span from the head, not from its own end",
                                Math.abs(older.newestAlpha - 0.65f) < 0.01f && older.oldestAlpha < 0.01f,
                                "0.65 / 0", older.newestAlpha + " / " + older.oldestAlpha);
                    }
                }
            } finally {
                renderer.dispose();
            }

            // the cut renders from fewer points than the whole span: what's left must lie where the uncut trail lies
            var curved = new AraTrailEmitter();
            curved.config.emit = false;
            curved.config.thickness = 0.1f;
            curved.config.smoothness = 4;
            var wave = new AraTrailParticle(curved, curved.config);
            for (int i = 0; i < 40; i++) {
                wave.getPoints().add(staticPoint(new Vector3f(origin).add(i * 0.08f, (float) Math.sin(i * 0.5) * 0.6f, 0), i));
            }
            var waveRenderer = new AraTrailParticleRenderer(curved.config);
            try {
                var whole = new StripCapture();
                waveRenderer.renderQueue(whole, List.of(wave), camera, 0f);
                curved.config.maxLength = 3f;
                var cut = new StripCapture();
                waveRenderer.renderQueue(cut, List.of(wave), camera, 0f);
                int off = 0;
                for (var p : cut.positions) {
                    float nearest = Float.POSITIVE_INFINITY;
                    for (var q : whole.positions) nearest = Math.min(nearest, p.distance(q));
                    if (nearest > 1e-4f) off++;
                }
                ctx.check("smoothed wave cut to 3: only the cut end's vertices are new", cut.positions.size() > 20 && off <= 4,
                        "<= 4 of > 20", off + " of " + cut.positions.size());
            } finally {
                waveRenderer.dispose();
            }
        })

        .step("inspector rows: trail, ara trail and the trails module (hidden for ribbons)", ctx -> {
            var trailLabel = I18n.get("TrailConfig.maxLength");
            var araLabel = I18n.get("AraTrails.maxLength");
            ctx.check("Max Length is translated", !trailLabel.equals("TrailConfig.maxLength") && !araLabel.equals("AraTrails.maxLength"),
                    "translated", trailLabel + " / " + araLabel);
            var trailFade = I18n.get("TrailConfig.lengthFade");
            var araFade = I18n.get("AraTrails.lengthFade");
            ctx.check("Length Fade is translated", !trailFade.equals("TrailConfig.lengthFade") && !araFade.equals("AraTrails.lengthFade"),
                    "translated", trailFade + " / " + araFade);

            var trailGroup = new ConfiguratorGroup("test", false);
            new TrailEmitter().config.buildConfigurator(trailGroup);
            ctx.check("the trail emitter shows Max Length and Length Fade", find(trailGroup, "TrailConfig.maxLength") != null
                    && find(trailGroup, "TrailConfig.lengthFade") != null, trailLabel + ", " + trailFade, labels(trailGroup));
            var araGroup = new ConfiguratorGroup("test", false);
            new AraTrailEmitter().config.buildConfigurator(araGroup);
            ctx.check("the ara trail emitter shows Max Length and Length Fade", find(araGroup, "AraTrails.maxLength") != null
                    && find(araGroup, "AraTrails.lengthFade") != null, araLabel + ", " + araFade, labels(araGroup));

            var trails = new TrailsSetting();
            trails.setEnable(true);
            var group = new ConfiguratorGroup("test", false);
            trails.buildConfigurator(group);
            var row = find(group, "TrailConfig.maxLength");
            ctx.require("the trails module has a Max Length row", row != null);
            var fadeRow = find(group, "TrailConfig.lengthFade");
            ctx.require("the trails module has a Length Fade row", fadeRow != null);
            // control: an existing row the module already hides outside Ribbon mode
            var ribbonCount = find(group, "TrailsSetting.ribbonCount");
            ctx.require("the trails module has a Ribbon Count row", ribbonCount != null);
            ctx.check("shown in Particles mode (control: Ribbon Count hidden)", shown(row) && shown(fadeRow) && !shown(ribbonCount),
                    "true, true / false", shown(row) + ", " + shown(fadeRow) + " / " + shown(ribbonCount));
            trails.setMode(TrailsSetting.Mode.Ribbon);
            group.screenTick();
            ctx.check("hidden in Ribbon mode (control: Ribbon Count shown)", !shown(row) && !shown(fadeRow) && shown(ribbonCount),
                    "false, false / true", shown(row) + ", " + shown(fadeRow) + " / " + shown(ribbonCount));
            trails.setMode(TrailsSetting.Mode.Particles);
            group.screenTick();
            ctx.check("shown again in Particles mode", shown(row) && shown(fadeRow), "true, true", shown(row) + ", " + shown(fadeRow));

            trails.setTrailType(TrailsSetting.TrailType.ARA_TRAIL);
            var selectors = new ArrayList<ConfiguratorSelectorConfigurator<?>>();
            collectSelectors(group, selectors);
            selectors.forEach(ConfiguratorSelectorConfigurator::screenTick);
            ctx.check("the ara trail type shows its own Max Length", find(group, "AraTrails.maxLength") != null
                    && find(group, "TrailConfig.maxLength") == null, araLabel, labels(group));

            // back to a trail while in Ribbon mode: the rebuilt row starts hidden
            trails.setMode(TrailsSetting.Mode.Ribbon);
            group.screenTick();
            trails.setTrailType(TrailsSetting.TrailType.TRAIL);
            selectors.forEach(ConfiguratorSelectorConfigurator::screenTick);
            var rebuilt = find(group, "TrailConfig.maxLength");
            var rebuiltFade = find(group, "TrailConfig.lengthFade");
            ctx.require("the trail type is back", rebuilt != null && rebuiltFade != null);
            ctx.check("the rebuilt rows are hidden in Ribbon mode", !shown(rebuilt) && !shown(rebuiltFade), "false, false",
                    shown(rebuilt) + ", " + shown(rebuiltFade));
            group.screenTick();
            trails.setMode(TrailsSetting.Mode.Particles);
            group.screenTick();
            ctx.check("and shown once back in Particles mode", shown(rebuilt) && shown(rebuiltFade), "true, true",
                    shown(rebuilt) + ", " + shown(rebuiltFade));
        });
    }

    private static Configurator find(UIElement element, String key) {
        if (element instanceof Configurator configurator && configurator.label.getText().equals(Component.translatable(key))) return configurator;
        for (var child : element.getChildren()) {
            var found = find(child, key);
            if (found != null) return found;
        }
        return null;
    }

    /** The inline display a row was given; style is only resolved into layout once the tree is on screen. */
    private static boolean shown(UIElement element) {
        return element.getLayoutStyle().getInline(LayoutProperties.DISPLAY) != TaffyDisplay.NONE;
    }

    private static List<String> labels(UIElement element) {
        var out = new ArrayList<String>();
        collectLabels(element, out);
        return out;
    }

    private static void collectLabels(UIElement element, List<String> out) {
        if (element instanceof Configurator configurator) out.add(configurator.label.getText().getString());
        for (var child : element.getChildren()) collectLabels(child, out);
    }

    private static void collectSelectors(UIElement element, List<ConfiguratorSelectorConfigurator<?>> out) {
        if (element instanceof ConfiguratorSelectorConfigurator<?> selector) out.add(selector);
        for (var child : element.getChildren()) collectSelectors(child, out);
    }

    /** {@code from} at x = 0 to {@code to} at x = 1. */
    private static Curve taper(float from, float to) {
        return new Curve(0f, 1f, 0f, 1f, "x", "y", new ECBCurves(0f, from, 1f / 3f, from + (to - from) / 3f,
                2f / 3f, from + 2f * (to - from) / 3f, 1f, to));
    }

    private record Frame(List<Vector3f> points, StripCapture capture, int gpuPoints, List<Vector3f> gpu) {
    }

    private static Frame frame(TrailParticleRenderer renderer, TrailParticle trail, Camera camera, Vector3f cameraPos, float pt) {
        var capture = new StripCapture();
        renderer.renderQueue(capture, List.of(trail), camera, pt);
        var points = new ArrayList<Vector3f>();
        for (var p : capture.midpoints()) points.add(new Vector3f(p).add(cameraPos));
        var gpu = TrailReviewFixesScenario.gpuPoints(renderer, trail, cameraPos, pt);
        return new Frame(points, capture, gpu.size() >= 2 ? gpu.size() : 0, gpu);
    }

    private static AraTrailParticle.Point staticPoint(Vector3f position, int index) {
        return new AraTrailParticle.Point(position, new Vector3f(), new Vector3f(1, 0, 0), new Vector3f(0, 0, 1),
                new Vector4f(1), 1, index, 1e6f);
    }

    /** The vertices drawn for the span laid along {@code origin.y + row}: their x range and alpha at either end. */
    private record SpanExtent(int vertices, float minX, float maxX, float newestAlpha, float oldestAlpha) {
        static SpanExtent of(StripCapture capture, Vector3f cameraPos, Vector3f origin, int row) {
            int vertices = 0;
            float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY, newest = 0, oldest = 0;
            for (int i = 0; i < capture.positions.size(); i++) {
                var p = capture.positions.get(i);
                if (Math.abs(p.y + cameraPos.y - origin.y - row) > 0.3f) continue;
                vertices++;
                float x = p.x + cameraPos.x;
                float alpha = (capture.colors.get(i) >>> 24) / 255f;
                if (x > maxX) {
                    maxX = x;
                    newest = alpha;
                }
                if (x < minX) {
                    minX = x;
                    oldest = alpha;
                }
            }
            return new SpanExtent(vertices, minX, maxX, newest, oldest);
        }

        float length() {
            return vertices == 0 ? 0 : maxX - minX;
        }
    }

    private static float length(List<Vector3f> points) {
        float length = 0f;
        for (int i = 1; i < points.size(); i++) length += points.get(i).distance(points.get(i - 1));
        return length;
    }

    private static float[] stripAlpha(StripCapture capture, int points) {
        var out = new float[points];
        for (int i = 0; i < points; i++) out[i] = (capture.pointColor(i) >>> 24) / 255f;
        return out;
    }

    /** The alpha of each point the last {@link TrailParticleRenderer#collectRenderPoints} call staged. */
    private static float[] gpuAlpha(TrailParticleRenderer renderer, int points) {
        try {
            var field = TrailParticleRenderer.class.getDeclaredField("ca");
            field.setAccessible(true);
            return java.util.Arrays.copyOf((float[]) field.get(renderer), points);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** (x, alpha) of each point the last ara upload staged. */
    private static float[] stagedAra() {
        var staged = AraTrailFoldScenario.stagedPoints();
        int points = staged.limit() / 16;
        var out = new float[2 * points];
        for (int i = 0; i < points; i++) {
            out[2 * i] = staged.get(16 * i);
            out[2 * i + 1] = staged.get(16 * i + 15);
        }
        return out;
    }

    private static float fade(float fromHead) {
        return Mth.clamp((MAX - fromHead) / (FADE * MAX), 0f, 1f);
    }

    /** Every alpha must be the one drawn without the fade, times the fade at its distance from the head. */
    private static final class FadeStats {
        int frames, wrong, openTail, dimHead, hardWithout, reshaped;
        float worst;
        String firstBad;

        /** Points oldest first, the head last. */
        void path(List<Vector3f> points, float[] alpha, float[] plain, boolean capped, float tolerance, String at) {
            int n = points.size();
            if (n < 2) return;
            frames++;
            float fromHead = 0f;
            for (int i = n - 1; i >= 0; i--) {
                if (i < n - 1) fromHead += points.get(i).distance(points.get(i + 1));
                sample(fromHead, alpha[i], plain[i], tolerance, at + " point " + i + "/" + n);
            }
            ends(alpha[0], plain[0], alpha[n - 1], plain[n - 1], capped, tolerance);
        }

        /** A straight run along +x: the head is the furthest point. */
        void alongX(float[] x, float[] alpha, float[] plain, boolean capped, float tolerance, String at) {
            int n = x.length;
            if (n < 2) return;
            frames++;
            float head = Float.NEGATIVE_INFINITY, tail = Float.POSITIVE_INFINITY;
            for (float v : x) {
                head = Math.max(head, v);
                tail = Math.min(tail, v);
            }
            for (int i = 0; i < n; i++) {
                sample(head - x[i], alpha[i], plain[i], tolerance, at + " x " + x[i]);
                if (x[i] < tail + 1e-3f) ends(alpha[i], plain[i], 1f, 1f, capped, tolerance);
                if (x[i] > head - 1e-3f) ends(0f, 0f, alpha[i], plain[i], false, tolerance);
            }
        }

        private void sample(float fromHead, float alpha, float plain, float tolerance, String at) {
            float expected = plain * fade(fromHead);
            float off = Math.abs(alpha - expected);
            worst = Math.max(worst, off);
            if (off > tolerance) {
                wrong++;
                if (firstBad == null) firstBad = at + " from head " + fromHead + ": " + alpha + " expected " + expected;
            }
        }

        private void ends(float tailAlpha, float tailPlain, float headAlpha, float headPlain, boolean capped, float tolerance) {
            if (capped && tailAlpha > tolerance) openTail++;
            if (capped && tailPlain > 0.5f) hardWithout++;
            if (Math.abs(headAlpha - headPlain) > tolerance) dimHead++;
        }

        void report(TestContext ctx, String label, int minFrames) {
            ctx.check(label + ": frames drawn, the same points with and without the fade", frames >= minFrames && reshaped == 0,
                    ">= " + minFrames + " / 0", frames + " / " + reshaped);
            ctx.check(label + ": each alpha is the unfaded one times the fade at its distance from the head", wrong == 0,
                    "0 within tolerance", wrong + ", worst " + worst + (firstBad == null ? "" : ", first " + firstBad));
            ctx.check(label + ": the cut tail is fully transparent, where it was opaque without the fade",
                    openTail == 0 && hardWithout > 0, "0 / > 0", openTail + " / " + hardWithout);
            ctx.check(label + ": the head keeps its alpha", dimHead == 0, 0, dimHead);
        }
    }

    private static final class Stats {
        int frames, over, off, thickTail, backward, mismatch, nonFinite, coincident;
        float lastTail = Float.NEGATIVE_INFINITY;
        String firstBad;

        void trailFrame(TrailParticleRenderer renderer, TrailParticle trail, Camera camera, Vector3f cameraPos,
                        float pt, boolean capped, float expected, String at) {
            var frame = frame(renderer, trail, camera, cameraPos, pt);
            nonFinite += frame.capture.nonFinite;
            var points = frame.points;
            if (points.size() < 2) return;
            frames++;
            if (points.size() != frame.gpuPoints) {
                mismatch++;
            } else {
                for (int i = 0; i < points.size(); i++) {
                    if (frame.gpu.get(i).distance(new Vector3f(points.get(i)).sub(cameraPos)) > 1e-3f) {
                        mismatch++;
                        break;
                    }
                    if (i > 0 && frame.gpu.get(i).distanceSquared(frame.gpu.get(i - 1)) <= TrailHistoryWindow.COINCIDENT_DISTANCE_SQ) {
                        coincident++;
                    }
                }
            }
            float length = length(points);
            if (length > expected + 1e-3f) {
                over++;
                if (firstBad == null) firstBad = at + " pt " + pt + ": length " + length;
            }
            if (capped && Math.abs(length - expected) > 2e-3f) {
                off++;
                if (firstBad == null) firstBad = at + " pt " + pt + ": length " + length;
            }
            if (frame.capture.pointWidth(0) > 1e-3f) thickTail++;
            float tail = points.getFirst().x;
            if (tail < lastTail - 1e-3f) backward++;
            lastTail = tail;
        }

        void report(TestContext ctx, String label, int minFrames) {
            ctx.check(label + ": frames drawn", frames >= minFrames, ">= " + minFrames, frames);
            ctx.check(label + ": never longer than Max Length, and exactly it once the trail would be longer",
                    over == 0 && off == 0, "0 / 0", over + " / " + off + (firstBad == null ? "" : " first " + firstBad));
            ctx.check(label + ": the width taper still reaches zero at the cut tail", thickTail == 0, 0, thickTail);
            ctx.check(label + ": the tail end never steps back", backward == 0, 0, backward);
            ctx.check(label + ": CPU and GPU draw the same points, none coincident", mismatch == 0 && coincident == 0,
                    "0 / 0", mismatch + " / " + coincident);
            ctx.check(label + ": every vertex is finite", nonFinite == 0, 0, nonFinite);
        }
    }
}
