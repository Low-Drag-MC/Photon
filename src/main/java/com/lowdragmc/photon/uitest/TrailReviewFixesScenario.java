package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.curve.ExplicitCubicBezierCurve2;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.ForceOverLifetimeSetting;
import com.lowdragmc.photon.utils.ValueIONbt;
import com.lowdragmc.lowdraglib2.utils.Vector3fHelper;
import com.lowdragmc.photon.client.gameobject.emitter.data.TrailsSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Color;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Gradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.RandomColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.RibbonTrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailHistoryWindow;
import com.lowdragmc.photon.client.gameobject.particle.TrailLifetimeMode;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TrailParticleRenderer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Trail review fixes: Per Vertex lifetimes reproduce the pre-window trail step for step, a resting trail
 * never draws a zero-length segment, the frame-projected tail end never steps back, the Window retention
 * is a true bound, local-space trails follow a moved and rotated emitter, ribbon strips keep their
 * particles (and let go of them when the count drops), a Window trail keeps its length at any simulation
 * speed, smoothing grows with the gap rather than its square, a Per Vertex head keeps the oldest tail's
 * colour, and the lifetime mode survives NBT while the module is disabled.
 */
@LDLRegisterClient(name = "trail_review_fixes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class TrailReviewFixesScenario implements UIScenario {

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "trail").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("Per Vertex reproduces the pre-window trail (vertex sets and lifetimes)", ctx -> {
            // 1 -> 0: a vertex made at age a gets 20 - a ticks, so every vertex lives to age 20
            var falling = new Curve(0f, 1f, 0f, 1f, "lifetime", "trail length",
                    new ECBCurves(0f, 1f, 1f / 3f, 2f / 3f, 2f / 3f, 1f / 3f, 1f, 0f));
            checkAgainstLegacy(ctx, "curve lifetime",
                    movingEmitter(20f, falling, 0.05f, true, TrailLifetimeMode.PerVertex), 24);
            // fractional lifetimes: a window would add a cut-in vertex at the cutoff that the old trail never had
            checkAgainstLegacy(ctx, "constant lifetime (7.4 ticks)",
                    movingEmitter(20f, NumberFunction.constant(0.37f), 0.05f, true, TrailLifetimeMode.PerVertex), 24);
            checkAgainstLegacy(ctx, "dieWithParticles=false (5.4 ticks)",
                    movingEmitter(6f, NumberFunction.constant(0.9f), 0.05f, false, TrailLifetimeMode.PerVertex), 20);

            var perVertex = movingEmitter(20f, falling.copy(), 0.05f, true, TrailLifetimeMode.PerVertex);
            var window = movingEmitter(20f, falling.copy(), 0.05f, true, TrailLifetimeMode.Window);
            for (int i = 0; i < 16; i++) {
                perVertex.tick();
                window.tick();
            }
            var pvTrail = firstTrail(perVertex);
            var wTrail = firstTrail(window);
            ctx.require("both trails alive at age 16", pvTrail != null && wTrail != null);
            float pvSpan = span(pvTrail.getRawTails());
            float wSpan = span(wTrail.getRawTails());
            ctx.check("Per Vertex keeps the whole path of a shrinking lifetime, Window cuts it to the current lifetime",
                    pvSpan > 12f && wSpan < 6f && pvSpan > 2f * wSpan, "pv > 12, window < 6", "pv " + pvSpan + ", window " + wSpan);
            ctx.check("Per Vertex trail is not frame-projected", !pvTrail.isFrameProjected()
                    && pvTrail.getLifetimeMode() == TrailLifetimeMode.PerVertex, true, pvTrail.getLifetimeMode());
            ctx.check("Window trail is frame-projected", wTrail.isFrameProjected(), true, wTrail.getLifetimeMode());

            // a TrailEmitter reads the mode from TrailConfig; Time animated mid-life
            var te = new TrailEmitter();
            te.config.setLifetimeMode(TrailLifetimeMode.PerVertex);
            te.config.setMinVertexDistance(0.3f);
            var head = new MovingHead();
            var trail = standaloneTrail(te, head);
            var legacy = new LegacyTrail();
            int mismatches = 0;
            String firstMismatch = null;
            for (int tick = 1; tick <= 50; tick++) {
                te.config.setTime(tick < 20 ? 12 : 4);
                // steps over minVertexDistance, then under it (the sole vertex is dragged along), then rests
                head.moveTo(tick < 30 ? tick * 0.5f : 15f + Math.min(tick - 30, 6) * 0.1f);
                trail.syncOrigin();
                legacy.update(1f, trail.isRemoved(), trail.getHeadPosition(), trail.getLifetimeSupplier(), te.config.getMinVertexDistance());
                trail.updateTick(1f);
                var diff = legacy.diff(trail.getRawTails());
                if (diff != null) {
                    mismatches++;
                    if (firstMismatch == null) firstMismatch = "tick " + tick + ": " + diff;
                }
            }
            ctx.check("TrailEmitter Per Vertex (animated Time, fast/slow head, rest) matches the legacy trail every tick",
                    mismatches == 0, 0, mismatches + (firstMismatch == null ? "" : " first " + firstMismatch));
            te.config.setLifetimeMode(TrailLifetimeMode.Window);
            head.moveTo(8f);
            trail.syncOrigin();
            trail.updateTick(1f);
            ctx.check("switching the mode restarts the trail", trail.getHistory().size() == 1
                    && trail.isFrameProjected(), 1, trail.getHistory().size());
        })

        .step("a resting trail never yields NaN or zero-length segments (CPU strip + GPU points)", ctx -> {
            var camera = ctx.mc().gameRenderer.mainCamera();
            var cameraPos = camera.position().toVector3f();
            var problems = new ArrayList<String>();
            for (var mode : TrailLifetimeMode.values()) {
                var emitter = movingEmitter(40f, NumberFunction.constant(0.25f), 0.05f, true, mode);
                emitter.config.forceOverLifetime.setEnable(false); // the particle never moves
                emitter.reset();
                emitter.emit(1);
                var renderer = new TrailParticleRenderer();
                int collapsed = 0;
                for (int tick = 1; tick <= 38; tick++) {
                    emitter.tick();
                    var trail = firstTrail(emitter);
                    if (trail == null) continue;
                    for (float pt : new float[]{0f, 0.5f, 1f}) {
                        renderFrame(renderer, trail, camera, cameraPos, pt, mode + " particle tick " + tick, problems);
                        if (tick > 12 && gpuPoints(renderer, trail, cameraPos, pt).size() <= 1) collapsed++;
                    }
                }
                ctx.check(mode + ": a particle at rest past its window collapses to one point", collapsed == 26 * 3, 78, collapsed);

                // moves for four ticks, then rests: the recorded path collapses into the rest point
                var te = new TrailEmitter();
                te.config.setLifetimeMode(mode);
                te.config.setTime(6);
                te.config.setMinVertexDistance(0.05f);
                var head = new MovingHead();
                var trail = standaloneTrail(te, head);
                var standaloneRenderer = new TrailParticleRenderer();
                int restCollapsed = 0;
                for (int tick = 1; tick <= 30; tick++) {
                    head.moveTo(Math.min(tick, 4) * 0.5f);
                    trail.syncOrigin();
                    trail.updateTick(1f);
                    for (float pt : new float[]{0f, 0.25f, 0.5f, 0.75f, 1f}) {
                        renderFrame(standaloneRenderer, trail, camera, cameraPos, pt, mode + " moved-then-rest tick " + tick, problems);
                        if (tick > 14 && gpuPoints(standaloneRenderer, trail, cameraPos, pt).size() <= 1) restCollapsed++;
                    }
                }
                ctx.check(mode + ": a moved-then-resting trail collapses once its window passes", restCollapsed == 16 * 5, 80, restCollapsed);
            }
            ctx.check("every frame is finite, without coincident neighbours, and CPU == GPU points",
                    problems.isEmpty(), "[]", problems.size() > 5 ? problems.subList(0, 5) + " ... (" + problems.size() + ")" : problems);
        })

        .step("the frame-projected tail end never steps back (minVertexDistance gaps)", ctx -> {
            var camera = ctx.mc().gameRenderer.mainCamera();
            var cameraPos = camera.position().toVector3f();
            var te = new TrailEmitter();
            te.config.setTime(5);
            te.config.setMinVertexDistance(0.75f); // samples land every other tick at 0.4 per tick
            var head = new MovingHead();
            var trail = standaloneTrail(te, head);
            var renderer = new TrailParticleRenderer();
            var problems = new ArrayList<String>();
            float lastTailEnd = Float.NEGATIVE_INFINITY;
            float lastCpuTailEnd = Float.NEGATIVE_INFINITY;
            int backward = 0, cpuBackward = 0, offExpected = 0, frames = 0;
            String firstBad = null;
            for (int tick = 1; tick <= 50; tick++) {
                // one jump past minVertexDistance, then 0.4 per tick: a sample every other tick
                head.moveTo(0.8f + tick * 0.4f);
                trail.syncOrigin();
                trail.updateTick(1f);
                for (float pt : new float[]{0f, 0.25f, 0.5f, 0.75f}) {
                    trail.prepareForRender(pt);
                    var tails = trail.getRenderTails();
                    if (tails.size() < 2) continue;
                    frames++;
                    float tailEnd = tails.getPosition(0).x;
                    if (tailEnd < lastTailEnd - 1e-4f) {
                        backward++;
                        if (firstBad == null) firstBad = "tick " + tick + " pt " + pt + ": " + lastTailEnd + " -> " + tailEnd;
                    }
                    lastTailEnd = tailEnd;
                    float headX = head.at(pt).x;
                    if (tick > 9 && Math.abs(tailEnd - (headX - 0.4f * 5)) > 1e-3f) offExpected++;

                    var strip = renderFrame(renderer, trail, camera, cameraPos, pt, "moving tick " + tick, problems);
                    if (!strip.isEmpty()) {
                        float cpuTailEnd = strip.getFirst().x;
                        if (cpuTailEnd < lastCpuTailEnd - 1e-3f) cpuBackward++;
                        lastCpuTailEnd = cpuTailEnd;
                    }
                }
            }
            ctx.check("frames rendered", frames > 150, "> 150", frames);
            ctx.check("the projected tail end only moves forward", backward == 0, 0, backward + (firstBad == null ? "" : " first " + firstBad));
            ctx.check("the drawn strip's tail end only moves forward", cpuBackward == 0, 0, cpuBackward);
            ctx.check("the tail end sits exactly Time ticks behind the head", offExpected == 0, 0, offExpected);
            ctx.check("CPU strip and GPU points agree and stay finite", problems.isEmpty(), "[]",
                    problems.size() > 5 ? problems.subList(0, 5) : problems);
        })

        .step("the Window retention is a real upper bound (narrow curve peak, size-affected lifetime)", ctx -> {
            // 0.1 of a 100-tick life (10 ticks), spiking to the full life at t = 0.53 only
            var peak = new Curve(0f, 1f, 0f, 1f, 0.1f, "lifetime", "trail length");
            var segments = peak.getCurves().getSegments();
            segments.clear();
            segments.add(line(0f, 0.1f, 0.52f, 0.1f));
            segments.add(line(0.52f, 0.1f, 0.53f, 1f));
            segments.add(line(0.53f, 1f, 0.54f, 0.1f));
            segments.add(line(0.54f, 0.1f, 1f, 0.1f));
            var peakEmitter = movingEmitter(100f, peak, 0.05f, true, TrailLifetimeMode.Window);
            checkReveal(ctx, "narrow lifetime peak", peakEmitter, 60, 50f);

            // window = 0.25 * 40 * size: size 0.5 (5 ticks) until t = 0.7, then 4 (40 ticks)
            var sizeEmitter = movingEmitter(40f, NumberFunction.constant(0.25f), 0.05f, true, TrailLifetimeMode.Window);
            sizeEmitter.config.setStartSize(new NumberFunction3(1f, 1f, 1f));
            var size = new Curve(0f, 4f, 0f, 4f, 0.5f, "lifetime", "size");
            var sizeSegments = size.getCurves().getSegments();
            sizeSegments.clear();
            sizeSegments.add(line(0f, 0.125f, 0.69f, 0.125f));
            sizeSegments.add(line(0.69f, 0.125f, 0.7f, 1f));
            sizeSegments.add(line(0.7f, 1f, 1f, 1f));
            sizeEmitter.config.sizeOverLifetime.setEnable(true);
            sizeEmitter.config.sizeOverLifetime.setSize(new NumberFunction3(size, size.copy(), size.copy()));
            sizeEmitter.config.trails.setSizeAffectsLifetime(true);
            // the emit below reads the edits from the next epoch
            RuntimeValue.advance();
            sizeEmitter.reset();
            sizeEmitter.emit(1);
            checkReveal(ctx, "sizeAffectsLifetime growth", sizeEmitter, 36, 35f);

            var noisy = movingEmitter(40f, NumberFunction.constant(0.25f), 0.05f, true, TrailLifetimeMode.Window);
            noisy.config.setStartSize(new NumberFunction3(1f, 1f, 1f));
            noisy.config.noise.setEnable(true);
            noisy.config.noise.setSize(NumberFunction.constant(1f));
            noisy.config.trails.setSizeAffectsLifetime(true);
            RuntimeValue.advance();
            noisy.reset();
            noisy.emit(1);
            noisy.tick();
            float bound = TrailsSetting.Runtime.sizeUpperBound(firstTile(noisy));
            float largest = 0f;
            for (int i = 0; i < 38 && firstTile(noisy) != null; i++) {
                noisy.tick();
                largest = Math.max(largest, Vector3fHelper.max(firstTile(noisy).getRealSize(0)));
            }
            ctx.check("noise growing the particle stays under the retention bound", largest > 1.05f && largest <= bound,
                    "1.05 .. " + bound, largest);
        })

        .step("local-space trails follow an offset and rotated emitter", ctx -> {
            var camera = ctx.mc().gameRenderer.mainCamera();
            var cameraPos = camera.position().toVector3f();
            for (var mode : TrailLifetimeMode.values()) {
                var emitter = movingEmitter(40f, NumberFunction.constant(1f), 0.05f, true, mode);
                emitter.config.setSimulationSpace(ParticleConfig.Space.Local);
                emitter.config.trails.setWorldSpace(false);
                var origin = new Vector3f(5f, 2f, -3f);
                var rotation = new Quaternionf().rotationY(Mth.HALF_PI);
                emitter.transform().localPosition(origin);
                emitter.transform().localRotation(rotation);
                emitter.reset();
                emitter.emit(1);
                for (int i = 0; i < 10; i++) emitter.tick();
                var trail = firstTrail(emitter);
                var tile = firstTile(emitter);
                ctx.require(mode + ": local trail and particle alive", trail != null && tile != null);
                ctx.check(mode + ": the trail records in simulation space", trail.isLocalSpace(), true, trail.isLocalSpace());

                var dir = rotation.transform(new Vector3f(1f, 0f, 0f));
                var particleNow = tile.getWorldPos(0f);
                ctx.check(mode + ": the particle itself travels along the rotated axis",
                        offLine(particleNow, origin, dir) < 1e-3f && new Vector3f(particleNow).sub(origin).dot(dir) > 5f,
                        "on the line through (5,2,-3)", particleNow);

                trail.prepareForRender(0.5f);
                var raw = positions(trail.getRawTails());
                var drawn = positions(trail.getRenderTails());
                var renderer = new TrailParticleRenderer();
                var strip = renderFrame(renderer, trail, camera, cameraPos, 0.5f, mode + " local", new ArrayList<>());
                float worst = 0f;
                for (var list : List.of(raw, drawn, strip)) {
                    for (var p : list) {
                        worst = Math.max(worst, offLine(p, origin, dir));
                        if (new Vector3f(p).sub(origin).dot(dir) < -1e-3f) worst = Float.POSITIVE_INFINITY;
                    }
                }
                ctx.check(mode + ": recorded, projected and drawn points lie on the emitter's rotated path",
                        worst < 1e-3f && raw.size() >= 2 && drawn.size() >= 2, "< 1e-3", worst + " (raw " + raw.size() + ", drawn " + drawn.size() + ")");
                if (mode == TrailLifetimeMode.Window) {
                    var drawnHead = drawn.getLast();
                    var particleHead = tile.getWorldPos(0.5f);
                    ctx.check("Window: the drawn head is the particle at this frame", drawnHead.distance(particleHead) < 1e-3f,
                            particleHead, drawnHead);
                }

                var before = new Matrix4f(tile.getSpaceTransform());
                emitter.transform().localPosition(new Vector3f(-4f, 1f, 6f));
                emitter.transform().localRotation(new Quaternionf().rotationY(Mth.PI / 4f));
                var after = new Matrix4f(tile.getSpaceTransform());
                ctx.require(mode + ": the emitter really moved", !after.equals(before, 1e-3f));
                var map = new Matrix4f(after).mul(new Matrix4f(before).invert());
                trail.prepareForRender(0.5f);
                float moved = Math.max(maxMappedError(raw, positions(trail.getRawTails()), map),
                        maxMappedError(drawn, positions(trail.getRenderTails()), map));
                ctx.check(mode + ": moving and turning the emitter carries the whole trail with it",
                        moved < 1e-3f, "< 1e-3", moved);
            }
        })

        .step("ribbon strips keep their particles; CPU and GPU agree; colour uses trails-color", ctx -> {
            var camera = ctx.mc().gameRenderer.mainCamera();
            var cameraPos = camera.position().toVector3f();
            var emitter = ribbonEmitter(8f, 2, false);
            emitter.config.trails.setInheritParticleColor(false);
            var colorOverLifetime = new RandomColor(0xFFFF0000, 0xFF0000FF);
            emitter.config.trails.setColorOverLifetime(colorOverLifetime);
            emitter.config.trails.config.setColorOverTrail(new Color(0xFFFFFFFF));
            for (int i = 0; i < 6; i++) {
                emitter.emit(1);
                emitter.tick();
            }
            var strips = emitter.ribbonTrails().prepare(emitter, 2, false);
            ctx.require("two strips", strips.size() == 2);
            var strip0 = (RibbonTrailParticle) strips.get(0);
            var strip1 = (RibbonTrailParticle) strips.get(1);
            ctx.check("strip 0 links serials 0, 2, 4 (oldest first)", serials(strip0).equals(List.of(0, 2, 4)), "[0, 2, 4]", serials(strip0));
            ctx.check("strip 1 links serials 1, 3, 5", serials(strip1).equals(List.of(1, 3, 5)), "[1, 3, 5]", serials(strip1));

            var renderer = new TrailParticleRenderer();
            var problems = new ArrayList<String>();
            for (float pt : new float[]{0f, 0.5f, 1f}) {
                var cpu = renderFrame(renderer, strip1, camera, cameraPos, pt, "ribbon pt " + pt, problems);
                ctx.check("ribbon pt " + pt + ": the strip draws all three particles", cpu.size() == 3, 3, cpu.size());
            }
            ctx.check("ribbon CPU strip == GPU points", problems.isEmpty(), "[]", problems);

            strip1.prepareForRender(0.5f);
            float colorError = 0f;
            var members = strip1.getMembers();
            for (int i = 0; i < members.size(); i++) {
                var p = members.get(i);
                int c = colorOverLifetime.get(p.getT(0.5f), () -> p.getMemRandom("trails-color")).intValue();
                var expected = emitter.getRGBAColor().mul(ColorUtils.red(c), ColorUtils.green(c), ColorUtils.blue(c), ColorUtils.alpha(c));
                var actual = strip1.getTails().getColor(i);
                colorError = Math.max(colorError, expected.sub(actual).length());
            }
            ctx.check("ribbon colorOverLifetime draws each particle's trails-color random", colorError < 1e-3f, "< 1e-3", colorError);

            // the oldest particle dies: nobody changes strip
            TileParticle oldest = null;
            for (var tile : tiles(emitter)) if (tile.getSerial() == 0) oldest = tile;
            ctx.require("serial 0 alive", oldest != null);
            for (int i = 0; i < 8 && !oldest.isRemoved(); i++) emitter.tick();
            ctx.require("serial 0 died", oldest.isRemoved());
            strips = emitter.ribbonTrails().prepare(emitter, 2, false);
            ctx.check("after the oldest dies, strip 0 keeps 2, 4", strips.size() == 2 && strips.get(0) == strip0
                    && serials(strip0).equals(List.of(2, 4)), "[2, 4]", serials(strip0));
            ctx.check("after the oldest dies, strip 1 keeps 1, 3, 5", strips.size() == 2 && strips.get(1) == strip1
                    && serials(strip1).equals(List.of(1, 3, 5)), "[1, 3, 5]", serials(strip1));

            // a particle killed mid-ribbon only leaves its own strip
            for (var tile : tiles(emitter)) if (tile.getSerial() == 3) tile.setRemoved(true);
            strips = emitter.ribbonTrails().prepare(emitter, 2, false);
            ctx.check("killing serial 3 leaves strip 1 with 1, 5", serials(strip1).equals(List.of(1, 5)), "[1, 5]", serials(strip1));
            ctx.check("strip 0 is untouched", serials(strip0).equals(List.of(2, 4)), "[2, 4]", serials(strip0));

            emitter.reset();
            var afterReset = emitter.ribbonTrails().prepare(emitter, 2, false);
            ctx.check("reset clears every strip", afterReset.isEmpty() && strip0.getMembers().isEmpty()
                    && strip1.getMembers().isEmpty() && strip0.getTails().isEmpty() && strip1.getTails().isEmpty(),
                    true, afterReset.size() + " strips, members " + strip0.getMembers().size() + "/" + strip1.getMembers().size());

            // more ribbons than particles
            for (boolean attach : new boolean[]{false, true}) {
                var few = ribbonEmitter(40f, 5, attach);
                for (int i = 0; i < 3; i++) {
                    few.emit(1);
                    few.tick();
                }
                var fewStrips = few.ribbonTrails().prepare(few, 5, attach);
                int points = 0;
                for (var strip : fewStrips) {
                    var ribbon = (RibbonTrailParticle) strip;
                    ribbon.prepareForRender(0.5f);
                    points += ribbon.getTails().size();
                }
                if (attach) {
                    ctx.check("ribbonCount 5 with 3 particles + attach: one particle-to-emitter strip each",
                            fewStrips.size() == 3 && points == 6, "3 strips / 6 points", fewStrips.size() + " / " + points);
                } else {
                    ctx.check("ribbonCount 5 with 3 particles: no strip has two particles to join",
                            fewStrips.isEmpty(), 0, fewStrips.size());
                }
            }
        })

        .step("lowering ribbonCount drops the extra slots and their particles", ctx -> {
            var emitter = ribbonEmitter(40f, 5, false);
            for (int i = 0; i < 10; i++) {
                emitter.emit(1);
                emitter.tick();
            }
            var manager = emitter.ribbonTrails();
            var five = manager.prepare(emitter, 5, false);
            ctx.require("five strips of two", five.size() == 5);
            var two = manager.prepare(emitter, 2, false);
            ctx.check("two strips of five", two.size() == 2
                    && serials((RibbonTrailParticle) two.get(0)).equals(List.of(0, 2, 4, 6, 8))
                    && serials((RibbonTrailParticle) two.get(1)).equals(List.of(1, 3, 5, 7, 9)),
                    "[0, 2, 4, 6, 8] / [1, 3, 5, 7, 9]", two.size() + " strips");
            int held = 0, slots = -1;
            try {
                var slotMembers = (List<?>) field(manager, "slotMembers");
                slots = slotMembers.size();
                for (var members : slotMembers) held += ((List<?>) members).size();
            } catch (ReflectiveOperationException e) {
                ctx.check("read slotMembers: " + e, false);
            }
            ctx.check("only the two live slots hold particles", slots == 2 && held == 10, "2 slots / 10 particles",
                    slots + " slots / " + held + " particles");
        })

        .step("a Window trail is its window long at simulation speed 1, 2 and 3 (CPU strip == GPU points)", ctx -> {
            var camera = ctx.mc().gameRenderer.mainCamera();
            var cameraPos = camera.position().toVector3f();
            var problems = new ArrayList<String>();
            for (float speed : new float[]{1f, 2f, 3f}) {
                // one block per simulated tick and a 10-tick window: 10 blocks from tail to head
                var emitter = movingEmitter(60f, NumberFunction.constant(1f / 6f), 0.05f, true, TrailLifetimeMode.Window);
                emitter.config.setSimulationSpeed(speed);
                var renderer = new TrailParticleRenderer();
                float worst = 0f;
                int frames = 0;
                for (int tick = 1; tick * speed <= 45; tick++) {
                    emitter.tick();
                    var trail = firstTrail(emitter);
                    if (trail == null || tick * speed < 15) continue;
                    for (float pt : new float[]{0f, 0.25f, 0.5f, 0.75f, 1f}) {
                        var strip = renderFrame(renderer, trail, camera, cameraPos, pt, "speed " + speed + " tick " + tick, problems);
                        if (strip.size() < 2) continue;
                        frames++;
                        worst = Math.max(worst, Math.abs(strip.getLast().x - strip.getFirst().x - 10f));
                    }
                }
                ctx.check("speed " + speed + ": the drawn trail is its 10-tick window, 10 blocks", frames >= 50 && worst < 0.01f,
                        "|length - 10| < 0.01", "worst " + worst + " over " + frames + " frames");
            }
            ctx.check("CPU strip == GPU points at every speed", problems.isEmpty(), "[]",
                    problems.size() > 5 ? problems.subList(0, 5) : problems);
        })

        .step("smoothing a Window trail adds a point per minVertexDistance of a gap, not per its square", ctx -> {
            var camera = ctx.mc().gameRenderer.mainCamera();
            var cameraPos = camera.position().toVector3f();
            var te = new TrailEmitter(); // smoothed by default
            te.config.setTime(4);
            te.config.setMinVertexDistance(0.1f);
            // 10 blocks along x and 6 across every tick: every corner turns, every gap is 11.66 blocks
            int[] tick = {0};
            var trail = new TrailParticle(te, te.config);
            trail.setHeadPositionSupplier(pt -> new Vector3f(
                    Mth.lerp(pt, (tick[0] - 1) * 10f, tick[0] * 10f),
                    Mth.lerp(pt, ((tick[0] - 1) & 1) * 6f, (tick[0] & 1) * 6f), 0f));
            for (int t = 1; t <= 8; t++) {
                tick[0] = t;
                trail.syncOrigin();
                trail.updateTick(1f);
            }
            var renderer = new TrailParticleRenderer();
            var problems = new ArrayList<String>();
            renderFrame(renderer, trail, camera, cameraPos, 0.5f, "zig-zag", problems);
            trail.prepareForRender(0.5f);
            int points = trail.getRenderTails().size();
            // at most 6 raw points, ceil(11.66 / 0.1) = 117 steps per gap; the square would be 13600
            ctx.check("smoothed points stay within one per minVertexDistance", points > 200 && points <= 6 * 117,
                    "200 .. " + 6 * 117, points);
            ctx.check("CPU strip == GPU points", problems.isEmpty(), "[]", problems.size() > 5 ? problems.subList(0, 5) : problems);
        })

        .step("smoothing a gap many thousand minVertexDistances wide stops at a bounded number of points", ctx -> {
            var te = new TrailEmitter();
            te.config.setTime(4);
            int[] tick = {0};
            var trail = new TrailParticle(te, te.config);
            // a zig-zag a thousand blocks a tick: some 23,000 points per gap if nothing bounded them
            trail.setHeadPositionSupplier(pt -> new Vector3f(
                    Mth.lerp(pt, (tick[0] - 1) * 1000f, tick[0] * 1000f),
                    Mth.lerp(pt, ((tick[0] - 1) & 1) * 600f, (tick[0] & 1) * 600f), 0f));
            for (int t = 1; t <= 8; t++) {
                tick[0] = t;
                trail.syncOrigin();
                trail.updateTick(1f);
            }
            trail.prepareForRender(0.5f);
            int points = trail.getRenderTails().size();
            ctx.check("still smoothed, at most 256 points a gap", points > 256 && points <= 6 * 256, "257 .. " + 6 * 256,
                    points);
        })

        .step("a Per Vertex trail's live head takes the oldest tail's colour and width (CPU strip and GPU points)", ctx -> {
            var camera = ctx.mc().gameRenderer.mainCamera();
            var cameraPos = camera.position().toVector3f();
            var te = new TrailEmitter();
            te.config.setLifetimeMode(TrailLifetimeMode.PerVertex);
            te.config.setTime(40);
            te.config.setMinVertexDistance(0.05f);
            var gradient = new GradientColor();
            gradient.getRgbP().clear();
            gradient.addRGB(0f, 1f, 0f, 0f);
            gradient.addRGB(1f, 0f, 0f, 1f);
            gradient.getAP().clear();
            gradient.addAlpha(0f, 1f);
            gradient.addAlpha(1f, 1f);
            te.config.setColorOverTrail(new Gradient(gradient));
            te.config.setWidthOverTrail(new Curve(0f, 1f, 0f, 1f, "trail", "width",
                    new ECBCurves(0f, 0.5f, 1f / 3f, 0.4f, 2f / 3f, 0.3f, 1f, 0.2f)));
            var head = new MovingHead();
            var trail = standaloneTrail(te, head);
            for (int tick = 1; tick <= 8; tick++) {
                head.moveTo(tick * 0.5f);
                trail.syncOrigin();
                trail.updateTick(1f);
            }
            var renderer = new TrailParticleRenderer();
            var capture = new StripCapture();
            renderer.renderQueue(capture, List.of(trail), camera, 0.5f);
            int n = capture.midpoints().size();
            ctx.require("the head is drawn after the tails", n >= 3);
            ctx.check("CPU: the head has the oldest tail's colour, not the newest's",
                    capture.pointColor(n - 1) == capture.pointColor(0) && capture.pointColor(n - 1) != capture.pointColor(n - 2),
                    Integer.toHexString(capture.pointColor(0)),
                    Integer.toHexString(capture.pointColor(n - 1)) + " (newest tail " + Integer.toHexString(capture.pointColor(n - 2)) + ")");
            ctx.check("CPU: the head has the oldest tail's width",
                    Math.abs(capture.pointWidth(n - 1) - capture.pointWidth(0)) < 1e-4f
                            && Math.abs(capture.pointWidth(n - 1) - capture.pointWidth(n - 2)) > 1e-3f,
                    capture.pointWidth(0), capture.pointWidth(n - 1));

            int count = renderer.collectRenderPoints(trail, cameraPos, 0.5f);
            ctx.require("GPU points", count == n);
            try {
                float[] blue = (float[]) field(renderer, "cb");
                float[] red = (float[]) field(renderer, "cr");
                float[] width = (float[]) field(renderer, "width");
                ctx.check("GPU: the head has the oldest tail's colour and width",
                        red[count - 1] == red[0] && blue[count - 1] == blue[0] && width[count - 1] == width[0]
                                && width[count - 1] != width[count - 2],
                        "r " + red[0] + " b " + blue[0] + " w " + width[0],
                        "r " + red[count - 1] + " b " + blue[count - 1] + " w " + width[count - 1]);
            } catch (ReflectiveOperationException e) {
                ctx.check("read the renderer scratch: " + e, false);
            }
        })

        .step("lifetimeMode NBT: disabled module, old saves, stamped saves, TrailConfig", ctx -> {
            HolderGetter.Provider provider = ctx.level() != null ? ctx.level().registryAccess() : RegistryAccess.EMPTY;
            var setting = new TrailsSetting();
            setting.setEnable(false);
            setting.setLifetimeMode(TrailLifetimeMode.PerVertex);
            setting.setWorldSpace(true);
            var saved = ValueIONbt.toTag(setting, provider);
            ctx.check("a disabled module writes lifetimeMode as the string \"PerVertex\"",
                    saved.get("lifetimeMode") instanceof StringTag && "PerVertex".equals(saved.getStringOr("lifetimeMode", "")),
                    "PerVertex", saved.get("lifetimeMode"));
            var reloaded = new TrailsSetting();
            ValueIONbt.fromTag(reloaded, provider, saved);
            ctx.check("disabled round trip keeps PerVertex + worldSpace", !reloaded.isEnable()
                    && reloaded.getLifetimeMode() == TrailLifetimeMode.PerVertex && reloaded.isWorldSpace(),
                    "PerVertex/true", reloaded.getLifetimeMode() + "/" + reloaded.isWorldSpace());

            var oldDisabled = new CompoundTag();
            oldDisabled.putBoolean("_enable", false);
            ValueIONbt.fromTag(reloaded, provider, oldDisabled);
            ctx.check("an old disabled save (only _enable) loads with defaults, even into a reused setting",
                    !reloaded.isEnable() && reloaded.getLifetimeMode() == TrailLifetimeMode.Window && !reloaded.isWorldSpace(),
                    "Window/false", reloaded.getLifetimeMode() + "/" + reloaded.isWorldSpace());

            var stamped = oldDisabled.copy();
            stamped.putString("lifetimeMode", "PerVertex");
            stamped.putBoolean("worldSpace", true);
            var fresh = new TrailsSetting();
            ValueIONbt.fromTag(fresh, provider, stamped);
            ctx.check("a stamped disabled save is read", fresh.getLifetimeMode() == TrailLifetimeMode.PerVertex
                    && fresh.isWorldSpace() && !fresh.isEnable(), "PerVertex/true", fresh.getLifetimeMode() + "/" + fresh.isWorldSpace());

            var oldEnabled = new CompoundTag();
            oldEnabled.putBoolean("_enable", true);
            var enabled = new TrailsSetting();
            enabled.setLifetimeMode(TrailLifetimeMode.PerVertex);
            ValueIONbt.fromTag(enabled, provider, oldEnabled);
            ctx.check("an old enabled save without the key is Window", enabled.isEnable()
                    && enabled.getLifetimeMode() == TrailLifetimeMode.Window, "Window", enabled.getLifetimeMode());

            var config = new TrailConfig();
            config.setLifetimeMode(TrailLifetimeMode.PerVertex);
            var configTag = ValueIONbt.toTag(config, provider);
            var configReloaded = new TrailConfig();
            ValueIONbt.fromTag(configReloaded, provider, configTag);
            ctx.check("TrailConfig writes and reads lifetimeMode", "PerVertex".equals(configTag.getStringOr("lifetimeMode", ""))
                    && configReloaded.getLifetimeMode() == TrailLifetimeMode.PerVertex, "PerVertex", configTag.get("lifetimeMode"));
            var oldConfig = ValueIONbt.toTag(config, provider);
            oldConfig.remove("lifetimeMode");
            var oldConfigLoaded = new TrailConfig();
            ValueIONbt.fromTag(oldConfigLoaded, provider, oldConfig);
            ctx.check("a TrailConfig without the key is Window", oldConfigLoaded.getLifetimeMode() == TrailLifetimeMode.Window,
                    "Window", oldConfigLoaded.getLifetimeMode());

            // where the key sits in a saved object, for the datafixer
            var particleEmitter = new ParticleEmitter();
            particleEmitter.config.trails.setLifetimeMode(TrailLifetimeMode.PerVertex);
            var trailEmitter = new TrailEmitter();
            trailEmitter.config.setLifetimeMode(TrailLifetimeMode.PerVertex);
            var particlePaths = new ArrayList<String>();
            var trailPaths = new ArrayList<String>();
            findKey(ValueIONbt.toTag(particleEmitter, provider), "", "lifetimeMode", particlePaths);
            findKey(ValueIONbt.toTag(trailEmitter, provider), "", "lifetimeMode", trailPaths);
            ctx.log("ParticleEmitter lifetimeMode paths: " + particlePaths);
            ctx.log("TrailEmitter lifetimeMode paths: " + trailPaths);
            ctx.check("ParticleEmitter saves the trails module's lifetimeMode", particlePaths.stream()
                    .anyMatch(p -> p.endsWith("trails.lifetimeMode=PerVertex")), "...trails.lifetimeMode=PerVertex", particlePaths);
            ctx.check("TrailEmitter saves its config's lifetimeMode", trailPaths.stream()
                    .anyMatch(p -> p.endsWith("config.lifetimeMode=PerVertex")), "...config.lifetimeMode=PerVertex", trailPaths);
        });
    }

    // ---------------------------------------------------------------------------------------------

    /** The trail update from before the history window (319aeee), kept as an independent reference. */
    private static final class LegacyTrail {
        private final List<float[]> vertices = new ArrayList<>();

        void copyFrom(TrailParticle.TailArray tails) {
            vertices.clear();
            for (int i = 0; i < tails.size(); i++) {
                var p = tails.getPosition(i);
                vertices.add(new float[]{p.x, p.y, p.z, tails.getLifeTime(i)});
            }
        }

        void update(float dt, boolean removed, Vector3f headPos, Supplier<Float> lifetime, float minVertexDistance) {
            for (var v : vertices) v[3] -= dt;
            vertices.removeIf(v -> !(v[3] >= 0));
            if (removed) return;
            boolean shouldAdd = true;
            if (!vertices.isEmpty()) {
                var last = vertices.getLast();
                if (headPos.distanceSquared(new Vector3f(last[0], last[1], last[2])) < minVertexDistance * minVertexDistance) {
                    shouldAdd = false;
                }
            }
            if (shouldAdd) {
                vertices.add(new float[]{headPos.x, headPos.y, headPos.z, lifetime.get()});
            } else if (vertices.size() == 1) {
                vertices.set(0, new float[]{headPos.x, headPos.y, headPos.z, lifetime.get()});
            }
        }

        boolean isEmpty() {
            return vertices.isEmpty();
        }

        /** Null when {@code tails} holds exactly these vertices and lifetimes. */
        String diff(TrailParticle.TailArray tails) {
            if (tails.size() != vertices.size()) return "size " + tails.size() + " vs legacy " + vertices.size();
            for (int i = 0; i < vertices.size(); i++) {
                var v = vertices.get(i);
                var p = tails.getPosition(i);
                if (p.x != v[0] || p.y != v[1] || p.z != v[2] || tails.getLifeTime(i) != v[3]) {
                    return "vertex " + i + " " + p + "/" + tails.getLifeTime(i) + " vs legacy ("
                            + v[0] + ", " + v[1] + ", " + v[2] + ")/" + v[3];
                }
            }
            return null;
        }
    }

    private static void checkAgainstLegacy(TestContext ctx, String name, ParticleEmitter emitter, int ticks) {
        var legacy = new LegacyTrail();
        TrailParticle trail = null;
        float minVertexDistance = emitter.config.trails.config.getMinVertexDistance();
        int compared = 0, mismatches = 0, vanishedEarly = 0;
        String firstMismatch = null;
        for (int tick = 1; tick <= ticks; tick++) {
            emitter.tick();
            var current = firstTrail(emitter);
            if (trail == null) {
                if (current == null) continue;
                trail = current;
                legacy.copyFrom(trail.getRawTails());
                var hooked = trail;
                var original = hooked.getOnUpdate();
                // runs after the trail's own update, before the removal sync: the same inputs it just used
                hooked.setOnUpdate(() -> {
                    legacy.update(1f, hooked.isRemoved(), hooked.getHeadPosition(), hooked.getLifetimeSupplier(), minVertexDistance);
                    if (original != null) original.run();
                });
                continue;
            }
            if (current != trail) {
                // with dieWithParticles the trail goes with its particle; otherwise only once its vertices ran out
                boolean diesWithParticle = emitter.config.trails.isDieWithParticles();
                if (diesWithParticle ? !trail.isRemoved() : !legacy.isEmpty()) vanishedEarly++;
                break;
            }
            compared++;
            var diff = legacy.diff(trail.getRawTails());
            if (diff != null) {
                mismatches++;
                if (firstMismatch == null) firstMismatch = "tick " + tick + ": " + diff;
            }
        }
        ctx.check(name + ": compared over enough ticks", compared >= 4, ">= 4", compared);
        ctx.check(name + ": every tick's vertices and lifetimes equal the legacy trail", mismatches == 0, 0,
                mismatches + " of " + compared + (firstMismatch == null ? "" : ", first " + firstMismatch));
        ctx.check(name + ": the trail lives exactly as long as its vertices", vanishedEarly == 0, 0, vanishedEarly);
    }

    private static void checkReveal(TestContext ctx, String name, ParticleEmitter emitter, int ticks, float minWindow) {
        float bestWindow = 0f, spanAtBest = 0f, headAtBest = 0f;
        for (int tick = 1; tick <= ticks; tick++) {
            emitter.tick();
            var trail = firstTrail(emitter);
            if (trail == null || trail.getRawTails().size() < 2) continue;
            float window = trail.getLifetimeSupplier().get();
            if (window > bestWindow) {
                bestWindow = window;
                var tails = trail.getRawTails();
                spanAtBest = span(tails);
                headAtBest = tails.getPosition(tails.size() - 1).x;
            }
        }
        // the particle starts at x = 0, so the trail can reach back at most headAtBest
        float expected = Math.min(bestWindow, headAtBest);
        ctx.check(name + ": the lifetime reaches its peak", bestWindow >= minWindow, ">= " + minWindow, bestWindow);
        ctx.check(name + ": the peak reveals the whole path the window covers", spanAtBest >= expected - 2f,
                ">= " + (expected - 2f), spanAtBest + " (window " + bestWindow + ")");
    }

    private static ParticleEmitter baseEmitter() {
        var emitter = new ParticleEmitter();
        emitter.config.setPlayOnAwake(true);
        emitter.config.setAutoRandomSeed(false);
        emitter.config.setRandomSeed(12345L);
        emitter.config.emission.setEmissionRate(NumberFunction.constant(0f));
        return emitter;
    }

    /** One particle from the origin moving +1 block per tick along X, with a trail. */
    static ParticleEmitter movingEmitter(float life, NumberFunction trailLifetime, float minVertexDistance,
                                                 boolean dieWithParticles, TrailLifetimeMode mode) {
        var emitter = baseEmitter();
        emitter.config.setSimulationSpace(ParticleConfig.Space.World);
        emitter.config.shape.setEnable(false);
        emitter.config.setStartLifetime(NumberFunction.constant(life));
        emitter.config.setStartSpeed(NumberFunction.constant(0f));
        emitter.config.forceOverLifetime.setEnable(true);
        emitter.config.forceOverLifetime.setMode(ForceOverLifetimeSetting.Mode.Velocity);
        emitter.config.forceOverLifetime.setForce(new NumberFunction3(20f, 0f, 0f));
        var trails = emitter.config.trails;
        trails.setEnable(true);
        trails.setTrailType(TrailsSetting.TrailType.TRAIL);
        trails.setMode(TrailsSetting.Mode.Particles);
        trails.setRatio(1f);
        trails.setLifetime(trailLifetime);
        trails.setLifetimeMode(mode);
        trails.setDieWithParticles(dieWithParticles);
        trails.config.setMinVertexDistance(minVertexDistance);
        emitter.reset();
        emitter.emit(1);
        return emitter;
    }

    private static ParticleEmitter ribbonEmitter(float life, int ribbonCount, boolean attach) {
        var emitter = baseEmitter();
        emitter.config.setSimulationSpace(ParticleConfig.Space.World);
        emitter.config.shape.setEnable(false);
        emitter.config.setStartLifetime(NumberFunction.constant(life));
        emitter.config.setStartSpeed(NumberFunction.constant(0f));
        emitter.config.forceOverLifetime.setEnable(true);
        emitter.config.forceOverLifetime.setMode(ForceOverLifetimeSetting.Mode.Velocity);
        emitter.config.forceOverLifetime.setForce(new NumberFunction3(20f, 0f, 0f));
        emitter.config.trails.setEnable(true);
        emitter.config.trails.setTrailType(TrailsSetting.TrailType.TRAIL);
        emitter.config.trails.setMode(TrailsSetting.Mode.Ribbon);
        emitter.config.trails.setRibbonCount(ribbonCount);
        emitter.config.trails.setAttachRibbonsToTransform(attach);
        emitter.reset();
        return emitter;
    }

    /** A head that behaves like a particle: drawn at lerp(previous, current, partialTicks), sampled at 0. */
    static final class MovingHead {
        float previous, current;

        void moveTo(float x) {
            previous = current;
            current = x;
        }

        Vector3f at(float partialTicks) {
            return new Vector3f(Mth.lerp(partialTicks, previous, current), 0f, 0f);
        }
    }

    static TrailParticle standaloneTrail(TrailEmitter emitter, MovingHead head) {
        var trail = new TrailParticle(emitter, emitter.config);
        trail.setHeadPositionSupplier(head::at);
        return trail;
    }

    /**
     * Draws one frame through both renderer paths, records any non-finite value, coincident neighbour or
     * CPU/GPU disagreement into {@code problems}, and returns the CPU strip's points in world space.
     */
    private static List<Vector3f> renderFrame(TrailParticleRenderer renderer, TrailParticle trail, Camera camera,
                                              Vector3f cameraPos, float pt, String label, List<String> problems) {
        var capture = new StripCapture();
        renderer.renderQueue(capture, List.of(trail), camera, pt);
        if (capture.nonFinite > 0) problems.add(label + " pt " + pt + ": " + capture.nonFinite + " non-finite CPU values");
        var cpu = capture.midpoints();

        var gpu = gpuPoints(renderer, trail, cameraPos, pt);
        for (int i = 0; i < gpu.size(); i++) {
            if (!gpu.get(i).isFinite()) problems.add(label + " pt " + pt + ": non-finite GPU point " + i);
            if (i > 0 && gpu.get(i).distanceSquared(gpu.get(i - 1)) <= TrailHistoryWindow.COINCIDENT_DISTANCE_SQ) {
                problems.add(label + " pt " + pt + ": coincident GPU points " + (i - 1) + "/" + i + " at " + gpu.get(i));
            }
        }
        int gpuDrawn = gpu.size() >= 2 ? gpu.size() : 0;
        if (cpu.size() != gpuDrawn) {
            problems.add(label + " pt " + pt + ": CPU " + cpu.size() + " points vs GPU " + gpuDrawn);
        } else {
            for (int i = 0; i < cpu.size(); i++) {
                // a side pulled in at a tight turn moves the section's middle off the point, never the section itself
                if (capture.sectionDistance(i, gpu.get(i)) > 1e-3f) {
                    problems.add(label + " pt " + pt + ": point " + i + " CPU " + cpu.get(i) + " vs GPU " + gpu.get(i));
                    break;
                }
            }
        }
        var world = new ArrayList<Vector3f>(cpu.size());
        for (var p : cpu) world.add(new Vector3f(p).add(cameraPos));
        return world;
    }

    /** Camera-relative points the instanced path would upload. */
    static List<Vector3f> gpuPoints(TrailParticleRenderer renderer, TrailParticle trail, Vector3f cameraPos, float pt) {
        trail.prepareForRender(pt);
        int count = renderer.collectRenderPoints(trail, cameraPos, pt);
        var out = new ArrayList<Vector3f>(Math.max(count, 0));
        for (int i = 0; i < count; i++) {
            out.add(renderer.renderPoint(i, new Vector3f()));
        }
        return out;
    }

    /** Collects the strip's vertices: [up, up] then an (up, down) pair per point, then two degenerate ups. */
    static final class StripCapture implements VertexConsumer {
        final List<Vector3f> positions = new ArrayList<>();
        final List<Integer> colors = new ArrayList<>();
        final List<Vector2f> uvs = new ArrayList<>();
        int nonFinite;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) nonFinite++;
            positions.add(new Vector3f(x, y, z));
            colors.add(0);
            uvs.add(new Vector2f());
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            colors.set(colors.size() - 1, (a << 24) | (r << 16) | (g << 8) | b);
            return this;
        }

        /** Point {@code i}'s colour and the distance between its two strip vertices. */
        int pointColor(int i) {
            return colors.get(2 + 2 * i);
        }

        float pointWidth(int i) {
            return positions.get(2 + 2 * i).distance(positions.get(3 + 2 * i));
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
        public VertexConsumer setNormal(float x, float y, float z) {
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) nonFinite++;
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            colors.set(colors.size() - 1, argb);
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }

        /** How far {@code point} lies from point {@code i}'s section, the segment between its two strip vertices. */
        float sectionDistance(int i, Vector3f point) {
            var up = positions.get(2 + 2 * i);
            var across = new Vector3f(positions.get(3 + 2 * i)).sub(up);
            float length = across.lengthSquared();
            float t = length > 0f ? Math.min(Math.max(new Vector3f(point).sub(up).dot(across) / length, 0f), 1f) : 0f;
            return new Vector3f(up).fma(t, across).distance(point);
        }

        /** Camera-relative centre of each point's (up, down) pair. */
        List<Vector3f> midpoints() {
            var out = new ArrayList<Vector3f>();
            for (int i = 2; i + 1 < positions.size() - 2; i += 2) {
                out.add(new Vector3f(positions.get(i)).add(positions.get(i + 1)).mul(0.5f));
            }
            return out;
        }
    }

    private static ExplicitCubicBezierCurve2 line(float x0, float y0, float x1, float y1) {
        return new ExplicitCubicBezierCurve2(new Vector2f(x0, y0),
                new Vector2f(x0 + (x1 - x0) / 3f, y0 + (y1 - y0) / 3f),
                new Vector2f(x0 + 2f * (x1 - x0) / 3f, y0 + 2f * (y1 - y0) / 3f),
                new Vector2f(x1, y1));
    }

    static TrailParticle firstTrail(ParticleEmitter emitter) {
        var queue = emitter.getParticles().get(emitter.config.trails.config.particleRenderType);
        if (queue == null) return null;
        for (IParticle p : queue) {
            if (p instanceof TrailParticle trail) return trail;
        }
        return null;
    }

    private static TileParticle firstTile(ParticleEmitter emitter) {
        var tiles = tiles(emitter);
        return tiles.isEmpty() ? null : tiles.getFirst();
    }

    private static List<TileParticle> tiles(ParticleEmitter emitter) {
        var out = new ArrayList<TileParticle>();
        for (var queue : emitter.getParticles().values()) {
            for (IParticle p : queue) {
                if (p instanceof TileParticle tile && !tile.isRemoved()) out.add(tile);
            }
        }
        return out;
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static List<Integer> serials(RibbonTrailParticle strip) {
        return strip.getMembers().stream().map(TileParticle::getSerial).toList();
    }

    private static float span(TrailParticle.TailArray tails) {
        if (tails.size() < 2) return 0f;
        return tails.getPosition(tails.size() - 1).x - tails.getPosition(0).x;
    }

    private static List<Vector3f> positions(TrailParticle.TailArray tails) {
        var out = new ArrayList<Vector3f>(tails.size());
        for (int i = 0; i < tails.size(); i++) out.add(tails.getPosition(i));
        return out;
    }

    private static float offLine(Vector3f p, Vector3f origin, Vector3f dir) {
        var rel = new Vector3f(p).sub(origin);
        return rel.sub(new Vector3f(dir).mul(rel.dot(dir))).length();
    }

    private static float maxMappedError(List<Vector3f> before, List<Vector3f> after, Matrix4f map) {
        if (before.size() != after.size() || before.isEmpty()) return Float.POSITIVE_INFINITY;
        float worst = 0f;
        for (int i = 0; i < before.size(); i++) {
            var expected = map.transformPosition(new Vector3f(before.get(i)));
            worst = Math.max(worst, expected.distance(after.get(i)));
        }
        return worst;
    }

    private static void findKey(Tag tag, String path, String key, List<String> out) {
        if (tag instanceof CompoundTag compound) {
            for (var name : compound.keySet()) {
                var child = compound.get(name);
                var childPath = path.isEmpty() ? name : path + "." + name;
                if (name.equals(key) && child instanceof StringTag string) {
                    out.add(childPath + "=" + string.value());
                }
                findKey(child, childPath, key, out);
            }
        } else if (tag instanceof ListTag list) {
            for (int i = 0; i < list.size(); i++) {
                findKey(list.get(i), path + "[" + i + "]", key, out);
            }
        }
    }
}
