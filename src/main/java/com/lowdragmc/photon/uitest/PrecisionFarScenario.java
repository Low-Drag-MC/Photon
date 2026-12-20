package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.DummyWorld;
import com.lowdragmc.photon.client.FXSceneOptions;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.gameobject.EmptyFXObject;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.TrailsSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.SpawnFrame;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailHistoryWindow;
import com.lowdragmc.photon.client.gameobject.particle.TrailLifetimeMode;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TrailParticleRenderer;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Every effect drawn far from the world origin must look the way it does near it. An effect simulates relative to an
 * origin on a 4096 grid, so at 1M blocks it must draw exactly what it draws at the same spot relative to that origin
 * near the world origin (the "near twin"): the same effect, path, camera and terrain, moved by up to 29M blocks, must
 * draw the same camera-relative geometry within 1e-3 blocks, colours within rounding. The error against the home site
 * itself, which is up to 2048 blocks from the twin and carries the float rounding found there, is reported only.
 * Custom data buffers may carry absolute world positions and are reported apart.
 */
@LDLRegisterClient(name = "precision_far", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class PrecisionFarScenario implements UIScenario {
    static final double TOLERANCE = 1e-3;
    // the run keeping its origin draws 6000 blocks from it, and a ribbon's normals over points a hair apart turn
    // that rounding into hundredths; a value the new origin missed is thousands of blocks off
    static final double REBASE_TOLERANCE = 0.25;
    static final double CENSUS_TOLERANCE = 0.02;
    static final PrecisionHarness.Site HOME = PrecisionCompatScenario.SITES.get(0);
    static final List<PrecisionHarness.Site> FAR = List.of(
            HOME.offset("1M-aligned", 999_424, 999_424),
            HOME.offset("1M", 1_000_000, 1_000_000),
            HOME.offset("13M-aligned", 12_996_608, 12_996_608),
            HOME.offset("13M", 13_000_000, 13_000_000),
            HOME.offset("-13M", -13_000_000, -13_000_000),
            HOME.offset("29M-aligned", 28_999_680, 28_999_680),
            HOME.offset("29M", 29_000_000, 29_000_000));

    /** The site near the world origin that sits where {@code far} sits relative to its effect's origin. */
    static PrecisionHarness.Site nearTwin(PrecisionHarness.Site far) {
        return new PrecisionHarness.Site(far.name() + "~near", far.x() - FXObject.originFor(far.x()), far.y(),
                far.z() - FXObject.originFor(far.z()));
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "precision").requiresWorld(true).scenarioTimeoutMs(3_600_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        PrecisionHarness.warmUp(s);
        s.step("far sites draw what their near twins draw", ctx -> {
            var report = new StringBuilder("case,site,worldNoise,twinMaxError,twinPackedRounding,homeMaxError,customDataTwinMaxError,detail\n");
            var cases = new ArrayList<>(PrecisionHarness.corpus());
            cases.addAll(PrecisionHarness.featureCases());
            int[] passed = new int[FAR.size()];
            double[] worstTwin = new double[FAR.size()], worstHome = new double[FAR.size()];
            long start = System.nanoTime();
            for (var c : cases) {
                var home = PrecisionHarness.play(c, HOME, true);
                for (int i = 0; i < FAR.size(); i++) {
                    var site = FAR.get(i);
                    var far = PrecisionHarness.play(c, site, true);
                    var twin = PrecisionHarness.play(c, nearTwin(site), true);
                    var twinDiff = PrecisionHarness.compare(twin.frames(), far.frames(), TOLERANCE,
                            tag -> !tag.startsWith("inst-customDataBuffer"), true);
                    var twinRounding = PrecisionHarness.compare(twin.frames(), far.frames(), Double.POSITIVE_INFINITY,
                            tag -> !tag.startsWith("inst-customDataBuffer"), true);
                    var custom = PrecisionHarness.compare(twin.frames(), far.frames(), TOLERANCE,
                            tag -> tag.startsWith("inst-customDataBuffer"), true);
                    var homeDiff = PrecisionHarness.compare(home.frames(), far.frames(), 0,
                            tag -> !tag.startsWith("inst-customDataBuffer"));
                    if (c.name().equals(System.getenv("PHOTON_PRECISION_TRACE"))) trace(site, twin, far);
                    double twinError = error(twinDiff);
                    double homeError = error(homeDiff);
                    report.append(c.name()).append(',').append(site.name()).append(',').append(home.worldNoise())
                            .append(',').append(twinError).append(',')
                            .append(twinRounding == null ? 0 : twinRounding.packedRounding).append(',')
                            .append(homeError).append(',')
                            .append(custom == null ? 0 : custom.structure != null ? "structure" : custom.max).append(',')
                            .append(twinDiff == null ? "" : '"' + twinDiff.toString().replace('"', '\'') + '"').append('\n');
                    if (twinDiff == null) passed[i]++;
                    worstTwin[i] = Math.max(worstTwin[i], twinError);
                    worstHome[i] = Math.max(worstHome[i], homeError);
                    ctx.check(c.name() + " at " + site.name() + " draws what it draws at its near twin", twinDiff == null,
                            "within " + TOLERANCE, twinDiff);
                }
            }
            var root = Minecraft.getInstance().gameDirectory.toPath().resolve("photon_precision");
            PrecisionCompatScenario.write(root.resolve("far-report.csv"), report.toString().getBytes(StandardCharsets.UTF_8));
            for (int i = 0; i < FAR.size(); i++) {
                ctx.log(String.format("%s: %d/%d cases within %s of the near twin (worst %s); worst against home %s",
                        FAR.get(i).name(), passed[i], cases.size(), TOLERANCE, worstTwin[i], worstHome[i]));
            }
            ctx.log(String.format("%d cases, %.1fs", cases.size(), (System.nanoTime() - start) / 1e9));
        });
        s.step("public positions stay in world space far away", PrecisionFarScenario::publicPositions);
        s.step("trail points and spawn frames keep their meaning", ctx -> {
            trailData(ctx, HOME);
            trailData(ctx, FAR.get(1));
        });
        s.step("World noise is one field across FX origins", PrecisionFarScenario::noiseAcrossOrigins);
        s.step("an effect that moves far takes the origin where it is", ctx -> {
            followsOrigin(ctx, new PrecisionHarness.Site("moved", 1000.3, 64, -700.6), 5200, -4700, 8192, -4096);
            followsOrigin(ctx, new PrecisionHarness.Site("teleported", 1_000_000.3, 64, -700.6), -999_700, 0, 0, 0);
        });
        s.step("a new origin moves every FX-space value an effect keeps", PrecisionFarScenario::rebaseCensus);
        s.step("a trail kept through the world API stays where it was recorded", PrecisionFarScenario::worldApiTrails);
        s.step("a particle written for an older Photon takes its effect back to the world origin", PrecisionFarScenario::oldPhotonParticles);
        // The frame right after: later ones part as the rounding of one or the other run meets a block edge or a bounce.
        // Trails sampling at a fixed rate leave closely spaced points at the site, 5200 blocks behind the camera, where the
        // new origin rounds them as the old one rounds the new points; their ribbon's side reaches amplify that to a
        // whole width. They are compared once those points expired, and drawn alike before that.
        s.step("taking a new origin changes nothing an effect draws", ctx -> {
            var site = new PrecisionHarness.Site("moved", 1000.3, 64, -700.6);
            var jump = new PrecisionHarness.Jump(24.5, 5200, -4700);
            var cases = new ArrayList<PrecisionHarness.Case>();
            cases.addAll(PrecisionHarness.builtCases());
            cases.addAll(PrecisionHarness.featureCases());
            Predicate<String> values = tag -> !tag.startsWith("inst-customDataBuffer");
            double worst = 0;
            for (var c : cases) {
                var keptRun = PrecisionHarness.play(c, site, true, jump, false);
                var followedRun = PrecisionHarness.play(c, site, true, jump, true);
                var traced = System.getenv("PHOTON_PRECISION_TRACE");
                if (traced != null && c.name().matches(traced)) {
                    trace(new PrecisionHarness.Site("rebase-" + c.name().substring("built/".length()), 0, 0, 0), keptRun, followedRun);
                }
                int tick = c.name().endsWith("_fixed_rate") ? 45 : 25;
                var kept = keptRun.frames().stream().filter(f -> f.tick() == tick).toList();
                var followed = followedRun.frames().stream().filter(f -> f.tick() == tick).toList();
                var diff = PrecisionHarness.compare(kept, followed, REBASE_TOLERANCE, values, true);
                var rounding = PrecisionHarness.compare(kept, followed, 0, values, true);
                double error = rounding == null ? 0 : rounding.structure != null ? Double.POSITIVE_INFINITY : rounding.max;
                worst = Math.max(worst, error);
                ctx.check(c.name() + " draws the same keeping or moving its origin", !kept.isEmpty() && diff == null,
                        "within " + REBASE_TOLERANCE + " at tick " + tick, kept.isEmpty() ? "no frames" : diff == null ? "max " + error : diff);
                if (tick != 25) {
                    var first = PrecisionHarness.compare(keptRun.frames().stream().filter(f -> f.tick() == 25).toList(),
                            followedRun.frames().stream().filter(f -> f.tick() == 25).toList(), Double.POSITIVE_INFINITY, values, true);
                    ctx.check(c.name() + " draws as much right after the new origin", first == null, "same streams", first);
                }
            }
            ctx.log(String.format("%d cases, worst difference %s", cases.size(), worst));
        });
    }

    // the older float API keeps world meaning however far out: positions, simulation-space round trips, matrices
    private static void publicPositions(TestContext ctx) {
        var site = FAR.get(1);
        var world = new DummyWorld();
        var manager = new PhotonParticleManager(FXSceneOptions.DEFAULT);
        manager.play();
        world.setParticleManager(manager);
        var space = new EmptyFXObject();
        space.transform().localPosition(new Vector3f(-1.3f, 0.4f, 0.9f));
        space.transform().localRotation(new Quaternionf().rotateY(0.8f));
        var custom = PrecisionHarness.particles(ParticleConfig.Space.Custom);
        custom.config.customSpace.setTransformId(space.transform().id());
        var missing = PrecisionHarness.particles(ParticleConfig.Space.Custom);
        missing.config.customSpace.setTransformId(UUID.randomUUID());
        var emitters = Map.of("world", PrecisionHarness.particles(ParticleConfig.Space.World),
                "local", PrecisionHarness.particles(ParticleConfig.Space.Local), "custom", custom, "custom without its space", missing);
        var fx = new FX();
        fx.getFxData().objects().add(space);
        fx.getFxData().objects().addAll(emitters.values());
        var runtime = fx.createInternalRuntime();
        var executor = new PrecisionHarness.MovingExecutor(world, site, 1, true);
        executor.root = runtime.root;
        executor.place(0);
        runtime.emit(executor);
        try {
            for (int tick = 1; tick <= 20; tick++) {
                executor.time = tick;
                manager.tick();
            }
            for (var entry : emitters.entrySet()) {
                var emitter = (ParticleEmitter) runtime.objects.get(entry.getValue().id());
                double worst = 0;
                int count = 0;
                for (var queue : emitter.getParticles().values()) {
                    for (var p : queue) {
                        if (!(p instanceof TileParticle tile) || !tile.isAlive()) continue;
                        count++;
                        var exact = tile.getWorldPosition(0, new Vector3d());
                        worst = Math.max(worst, exact.distance(new Vector3d(tile.getWorldPos(0))));
                        var viaMatrix = tile.getSpaceTransform().transformPosition(tile.getSimPos(0), new Vector3f());
                        worst = Math.max(worst, exact.distance(new Vector3d(viaMatrix)));
                        var stored = tile.getRawSimPos(0);
                        tile.setSimPos(tile.getSimPos(0), false);
                        worst = Math.max(worst, new Vector3d(stored).distance(new Vector3d(tile.getRawSimPos(0))));
                        tile.setRawSimPos(stored, false);
                    }
                }
                ctx.check(entry.getKey() + " particles at " + site.name() + " read and take world positions", count > 0 && worst < 0.25,
                        "within 0.25 of the exact world position", count + " particles, worst " + worst);
            }
        } finally {
            runtime.destroy(true);
            manager.clear();
        }
    }

    // near the world origin the older getters hand out the live FX-space objects; far away, world-space copies
    private static void trailData(TestContext ctx, PrecisionHarness.Site site) {
        var world = new DummyWorld();
        var manager = new PhotonParticleManager(FXSceneOptions.DEFAULT);
        manager.play();
        world.setParticleManager(manager);
        var objects = new ArrayList<IFXObject>();
        for (var space : List.of(ParticleConfig.Space.World, ParticleConfig.Space.Local)) {
            var emitter = PrecisionHarness.particles(space);
            var trails = emitter.config.trails;
            trails.setEnable(true);
            trails.setTrailType(TrailsSetting.TrailType.TRAIL);
            trails.setMode(TrailsSetting.Mode.Particles);
            trails.setRatio(1f);
            trails.setLifetime(NumberFunction.constant(0.5f));
            trails.setLifetimeMode(space == ParticleConfig.Space.World ? TrailLifetimeMode.Window : TrailLifetimeMode.PerVertex);
            objects.add(emitter);
        }
        var ribbons = PrecisionHarness.particles(ParticleConfig.Space.World);
        ribbons.config.trails.setEnable(true);
        ribbons.config.trails.setTrailType(TrailsSetting.TrailType.TRAIL);
        ribbons.config.trails.setMode(TrailsSetting.Mode.Ribbon);
        ribbons.config.trails.setRibbonCount(3);
        objects.add(ribbons);
        objects.add(new TrailEmitter());
        objects.add(new AraTrailEmitter());
        var local = new AraTrailEmitter();
        local.config.space = AraTrailConfig.TrailSpace.Local;
        local.transform().localPosition(new Vector3f(0.4f, 0.2f, 0.1f));
        objects.add(local);
        var fx = new FX();
        fx.getFxData().objects().addAll(objects);
        var runtime = fx.createInternalRuntime();
        var executor = new PrecisionHarness.MovingExecutor(world, site, 1, true);
        executor.root = runtime.root;
        executor.place(0);
        runtime.emit(executor);
        boolean near = runtime.root instanceof FXObject root && root.isFxOriginZero();
        var center = runtime.root instanceof FXObject root ? root.getWorldPosition(new Vector3d()) : new Vector3d();
        int trails = 0, points = 0, aras = 0, frames = 0, strips = 0, samples = 0, renderPoints = 0;
        var problems = new ArrayList<String>();
        try {
            for (int tick = 1; tick <= 20; tick++) {
                executor.time = tick;
                manager.tick();
            }
            for (var object : runtime.objects.values()) {
                if (!(object instanceof IParticleEmitter emitter)) continue;
                var origin = emitter.self().getFxOrigin(new Vector3d());
                if (emitter instanceof ParticleEmitter owner) {
                    var fxFrame = owner.currentFxSpawnFrame();
                    var frame = owner.currentSpawnFrame();
                    if (near || fxFrame == null || !owner.simulatesInWorldSpace()) {
                        if (frame != fxFrame) problems.add("the emitter's spawn frame is not the stored one");
                    } else {
                        frames++;
                        expectWorld(problems, "emitter spawn frame origin", origin, center, originOf(frame), originOf(fxFrame));
                    }
                }
                var particles = particlesOf(emitter);
                if (emitter instanceof ParticleEmitter owner && owner.config.trails.isEnable()
                        && owner.config.trails.getMode() == TrailsSetting.Mode.Ribbon) {
                    var prepared = owner.ribbonTrails().prepare(owner, owner.config.trails.getRibbonCount(), false);
                    strips += prepared.size();
                    particles.addAll(prepared);
                }
                for (var particle : particles) {
                    if (particle instanceof TrailParticle trail) {
                        trail.prepareForRender(0);
                        trails++;
                        points += compareTails(problems, "tails", near, origin, center, trail.getTails(), trail.getFxTails());
                        points += compareTails(problems, "raw tails", near, origin, center, trail.getRawTails(), trail.getFxRawTails());
                        points += compareTails(problems, "render tails", near, origin, center, trail.getRenderTails(), trail.getFxRenderTails());
                        samples += compareHistory(problems, near || trail.isLocalSpace(), origin, center, trail.getHistory(), trail.getFxHistory());
                        renderPoints += compareRenderPoints(problems, near, center, trail);
                    } else if (particle instanceof AraTrailParticle ara) {
                        aras++;
                        var fxPoints = ara.getFxPoints();
                        var worldPoints = ara.getPoints();
                        boolean worldSpace = ara.config.space == AraTrailConfig.TrailSpace.World;
                        if (near || !worldSpace) {
                            if (worldPoints != fxPoints) problems.add("ara points are not the live list");
                        } else {
                            if (worldPoints.size() != fxPoints.size()) problems.add("ara point count");
                            for (int i = 0; i < Math.min(worldPoints.size(), fxPoints.size()); i++) {
                                points++;
                                expectWorld(problems, "ara point", origin, center, worldPoints.get(i).position, fxPoints.get(i).position);
                            }
                        }
                        var previous = ara.getPrevPosition();
                        if (previous.distance((float) center.x, (float) center.y, (float) center.z) > 64) {
                            problems.add("ara previous position " + previous + " is not near " + center);
                        }
                        ara.setPrevPosition(new Vector3f(previous));
                        if (ara.getPrevPosition().distance(previous) > 0.07f) {
                            problems.add("ara previous position moved by a round trip: " + previous + " -> " + ara.getPrevPosition());
                        }
                        // getWorldToTrail maps a world position into the space getPoints answers in
                        var fxHead = ara.getFxPosition();
                        var worldHead = new Vector3d(fxHead).add(origin);
                        var viaWorld = ara.getWorldToTrail().transformPosition(
                                new Vector3f((float) worldHead.x, (float) worldHead.y, (float) worldHead.z));
                        var expected = new Vector3d(ara.getFxToTrail().transformPosition(new Vector3f(fxHead)));
                        if (!near && worldSpace) expected.add(origin);
                        if (near ? !viaWorld.equals(ara.getFxToTrail().transformPosition(new Vector3f(fxHead)))
                                : expected.distance(new Vector3d(viaWorld)) > 0.2) {
                            problems.add("ara world-to-trail puts the head at " + viaWorld + ", not " + expected);
                        }
                        if (!worldPoints.isEmpty()) {
                            var target = new Vector3f(worldPoints.getLast().position).add(0.25f, 0, 0);
                            ara.emitPoint(target);
                            var back = ara.getPoints().getLast().position;
                            if (near ? !back.equals(target) : back.distance(target) > 0.07f) {
                                problems.add("ara emitPoint " + target + " came back as " + back);
                            }
                        }
                    } else if (particle instanceof TileParticle tile && tile.getFxSpawnFrame() != null) {
                        frames++;
                        var fxFrame = tile.getFxSpawnFrame();
                        var frame = tile.getSpawnFrame();
                        if (near) {
                            if (frame != fxFrame) problems.add("spawn frame is not the stored one");
                        } else {
                            expectWorld(problems, "spawn frame origin", origin, center,
                                    new Vector3f(frame.originX(), frame.originY(), frame.originZ()),
                                    new Vector3f(fxFrame.originX(), fxFrame.originY(), fxFrame.originZ()));
                        }
                    }
                }
            }
        } finally {
            runtime.destroy(true);
            manager.clear();
        }
        ctx.check("trail points and spawn frames at " + site.name() + (near ? " are the live objects" : " read in world space"),
                problems.isEmpty() && trails > 0 && points > 0 && aras > 1 && frames > 0 && strips > 0 && samples > 0 && renderPoints > 0,
                "no problems, every kind seen", trails + " trails (" + strips + " ribbon strips), " + points + " points, "
                        + samples + " history samples, " + renderPoints + " render points, " + aras + " ara trails, " + frames
                        + " spawn frames; " + (problems.isEmpty() ? "ok" : problems.size() + " problems, first: " + problems.get(0)));
    }

    // a World particle standing still keeps its world position through the move, and the new ones are exact again
    private static void followsOrigin(TestContext ctx, PrecisionHarness.Site site, double jumpX, double jumpZ,
                                      double originX, double originZ) {
        var world = new DummyWorld();
        var manager = new PhotonParticleManager(FXSceneOptions.DEFAULT);
        manager.play();
        world.setParticleManager(manager);
        var emitter = PrecisionHarness.particles(ParticleConfig.Space.World);
        emitter.config.setStartSpeed(NumberFunction.constant(0));
        var fx = new FX();
        fx.getFxData().objects().add(emitter);
        var runtime = fx.createInternalRuntime();
        var executor = new PrecisionHarness.MovingExecutor(world, site, 1, true);
        executor.root = runtime.root;
        executor.place(0);
        runtime.emit(executor);
        var root = (FXObject) runtime.root;
        try {
            for (int tick = 1; tick <= 5; tick++) {
                executor.time = tick;
                manager.tick();
                executor.place(tick);
            }
            var live = (ParticleEmitter) runtime.objects.values().stream().filter(o -> o instanceof ParticleEmitter)
                    .findFirst().orElseThrow();
            var old = (TileParticle) live.getParticles().values().stream().flatMap(Collection::stream)
                    .filter(p -> p instanceof TileParticle).findFirst().orElseThrow();
            var before = old.getWorldPosition(1f, new Vector3d());
            var originBefore = root.getFxOrigin(new Vector3d());
            executor.jump = new PrecisionHarness.Jump(6, jumpX, jumpZ);
            List<IParticle> earlier = List.of();
            for (int tick = 6; tick <= 10; tick++) {
                executor.place(tick);
                executor.time = tick;
                manager.tick();
                // the jump tick spreads its particles along the way there, as an emitter's sub-tick spawns do
                if (tick == 6) earlier = live.getParticles().values().stream().flatMap(Collection::stream).toList();
            }
            var origin = root.getFxOrigin(new Vector3d());
            var after = old.getWorldPosition(1f, new Vector3d());
            float newest = 0;
            for (var particle : live.getParticles().values().stream().flatMap(Collection::stream).toList()) {
                if (particle instanceof TileParticle tile && !earlier.contains(tile)) {
                    var raw = tile.getRawSimPos(1f);
                    newest = Math.max(newest, Math.max(Math.abs(raw.x), Math.abs(raw.z)));
                }
            }
            ctx.check(site.name() + ": the origin follows the effect", origin.x == originX && origin.z == originZ,
                    originX + ", " + originZ, originBefore + " -> " + origin);
            // to float rounding where it is, which is all HEAD had there
            double rounding = Math.max(1e-3, Math.max(Math.ulp((float) before.x), Math.ulp((float) before.z)));
            ctx.check(site.name() + ": a particle left behind stays where it was", before.distance(after) <= rounding,
                    "within " + rounding, before + " -> " + after);
            ctx.check(site.name() + ": new particles are stored close to the origin", newest > 0 && newest < 2048,
                    "under 2048", newest);
        } finally {
            runtime.destroy(true);
            manager.clear();
        }
    }

    // Three runs of each effect jumping farther from a far site: keeping its origin; keeping it from a site 4096 blocks
    // over, whose FX-space values are the first run's bit for bit and whose world values are 4096 apart; and following.
    // A value the second run shares is in FX space and must move by the origin's step, one it offsets must stay.
    private static void rebaseCensus(TestContext ctx) {
        var site = new PrecisionHarness.Site("census", 5000.3, 64, -13000.6);
        var twin = new PrecisionHarness.Site("census-twin", site.x() + 4096, 64, site.z() - 4096);
        var jump = new PrecisionHarness.Jump(24.5, 5200, -6000);
        // the origin goes from (4096, -12288) to (8192, -20480); the first run's FX x is positive, its FX z negative
        double stepX = -4096, stepZ = 8192;
        var cases = new ArrayList<PrecisionHarness.Case>(PrecisionHarness.builtCases());
        cases.addAll(PrecisionHarness.featureCases());
        var report = new StringBuilder();
        for (var c : cases) {
            var kept = census(c, site, jump, false, null);
            var offset = census(c, twin, jump, false, kept);
            var followed = census(c, site, jump, true, kept);
            int fx = 0, world = 0, absent = 0;
            var invariant = new ArrayList<String>();
            var wrong = new ArrayList<String>();
            var missing = new ArrayList<String>();
            for (int tick = 25; tick <= 27; tick++) {
                var k = kept.get(tick);
                var t = offset.get(tick);
                var f = followed.get(tick);
                if (k == null || t == null || f == null) {
                    wrong.add("no census at tick " + tick);
                    continue;
                }
                if (f.get("#originX") != 8192 || f.get("#originZ") != -20480) {
                    wrong.add("tick " + tick + " origin " + f.get("#originX") + ", " + f.get("#originZ"));
                }
                // per path: "fx", "world", "same" or what is wrong with it
                var verdicts = new java.util.LinkedHashMap<String, String>();
                for (var e : k.entrySet()) {
                    var path = e.getKey();
                    if (path.startsWith("#")) continue;
                    double kv = e.getValue();
                    Double tv = t.get(path), fv = f.get(path);
                    if (tv == null || fv == null) {
                        absent++;
                        if (missing.size() < 8) missing.add(tick + " " + path + (tv == null ? " (twin)" : " (followed)"));
                        continue;
                    }
                    String verdict;
                    if (Math.abs(tv - kv) <= CENSUS_TOLERANCE) {
                        double expected = kv + (kv > 0 ? stepX : stepZ);
                        verdict = Math.abs(fv - expected) <= CENSUS_TOLERANCE ? "fx"
                                : Math.abs(fv - kv) <= CENSUS_TOLERANCE ? "same"
                                : kv + " -> " + fv + ", expected " + expected;
                    } else if (Math.abs(Math.abs(tv - kv) - 4096) <= CENSUS_TOLERANCE) {
                        verdict = Math.abs(fv - kv) <= CENSUS_TOLERANCE ? "world" : kv + " -> " + fv + ", a world value";
                    } else {
                        verdict = "twin " + kv + " vs " + tv;
                    }
                    verdicts.put(path, verdict);
                }
                // near zero in the first run and far out in the followed one: moved by an origin step it should not have.
                // A turned matrix's single components may cross the floor; the matrix as a whole may not appear.
                var keptMatrices = new java.util.HashSet<String>();
                for (var path : k.keySet()) if (path.indexOf('#') > 0) keptMatrices.add(path.substring(0, path.indexOf('#')));
                for (var e : f.entrySet()) {
                    var path = e.getKey();
                    if (path.startsWith("#") || k.containsKey(path)) continue;
                    if (path.indexOf('#') > 0 && keptMatrices.contains(path.substring(0, path.indexOf('#')))) continue;
                    wrong.add(tick + " " + path + ": near zero keeping the origin, " + e.getValue() + " following it");
                }
                // a matrix is right when its translation or the point it maps to zero moved as a position does
                var matrices = new java.util.LinkedHashMap<String, List<String>[]>();
                for (var e : verdicts.entrySet()) {
                    int hash = e.getKey().indexOf('#');
                    if (hash < 0) {
                        switch (e.getValue()) {
                            case "fx" -> fx++;
                            case "world" -> world++;
                            case "same" -> {
                                if (!translationFree(c.name(), e.getKey())) invariant.add(tick + " " + e.getKey());
                            }
                            default -> wrong.add(tick + " " + e.getKey() + ": " + e.getValue());
                        }
                        continue;
                    }
                    @SuppressWarnings("unchecked")
                    var parts = matrices.computeIfAbsent(e.getKey().substring(0, hash), key -> new List[]{new ArrayList<String>(), new ArrayList<String>()});
                    parts[e.getKey().charAt(hash + 1) == 't' ? 0 : 1].add(e.getValue());
                }
                for (var e : matrices.entrySet()) {
                    var moved = java.util.Arrays.stream(e.getValue())
                            .filter(part -> !part.isEmpty() && part.stream().allMatch(v -> v.equals("fx") || v.equals("world")))
                            .findFirst();
                    if (moved.isPresent()) {
                        if (moved.get().contains("fx")) fx++;
                        else world++;
                    } else if (java.util.Arrays.stream(e.getValue()).flatMap(List::stream).allMatch(v -> v.equals("same") || v.equals("fx") || v.equals("world"))) {
                        invariant.add(tick + " " + e.getKey() + " (matrix)");
                    } else {
                        wrong.add(tick + " " + e.getKey() + " (matrix): " + java.util.Arrays.toString(e.getValue()));
                    }
                }
            }
            report.append("== ").append(c.name()).append(": fx ").append(fx).append(", world ").append(world)
                    .append(", unexplained same ").append(invariant.size()).append(", absent ").append(absent)
                    .append(", wrong ").append(wrong.size()).append('\n');
            wrong.forEach(line -> report.append("  wrong ").append(line).append('\n'));
            missing.forEach(line -> report.append("  absent ").append(line).append('\n'));
            invariant.forEach(line -> report.append("  invariant ").append(line).append('\n'));
            ctx.check(c.name() + ": every FX-space value moves with the origin, every world value stays", wrong.isEmpty(),
                    "none wrong", wrong.size() + " wrong, first " + (wrong.isEmpty() ? "" : wrong.getFirst()));
            ctx.check(c.name() + ": the census saw FX-space values", fx > 0, "some", fx);
            ctx.check(c.name() + ": nothing far from zero kept its value but velocities and lengths", invariant.isEmpty(),
                    "none", invariant);
            ctx.check(c.name() + ": the runs kept the same state", absent <= (c.name().endsWith("parallel") ? 64 : 0),
                    "every path in all three", absent + " absent");
        }
        var root = Minecraft.getInstance().gameDirectory.toPath().resolve("photon_precision");
        PrecisionCompatScenario.write(root.resolve("rebase-census.txt"), report.toString().getBytes(StandardCharsets.UTF_8));
    }

    // 2.2.13's trails module, and a mod copying it, kept a particle's trail in its simulation space through the world
    // API: where that space is World, or falls back to it, the points are world floats, which a new origin must leave.
    // Without a space the points are world ones as well. And a particle of an emitter that is no ParticleEmitter, in
    // a space that is the world, answers world positions as its simulation ones.
    private static void worldApiTrails(TestContext ctx) {
        var jump = new PrecisionHarness.Jump(24.5, 5200, -4700);
        var c = PrecisionHarness.built("world_api_trails", () -> {
            var unresolved = PrecisionHarness.particles(ParticleConfig.Space.Custom);
            unresolved.config.customSpace.setTransformId(new UUID(0x5eed, 0x5eed));
            unresolved.config.setStartSpeed(NumberFunction.constant(0.6f));
            var world = PrecisionHarness.particles(ParticleConfig.Space.World);
            world.config.setStartSpeed(NumberFunction.constant(0.6f));
            return List.of(unresolved, world, new TrailEmitter());
        });
        Field particlesField;
        try {
            particlesField = ParticleEmitter.class.getDeclaredField("particles");
            particlesField.setAccessible(true);
        } catch (NoSuchFieldException e) {
            throw new RuntimeException(e);
        }
        var kinds = List.of("in its space", "without a space");
        for (var site : List.of(new PrecisionHarness.Site("moved", 1000.3, 64, -700.6),
                new PrecisionHarness.Site("census", 5000.3, 64, -13000.6))) {
            var trails = new java.util.IdentityHashMap<TileParticle, TrailParticle[]>();
            double[][] worst = new double[kinds.size()][3];
            double[] foreign = new double[2];
            int[] seen = new int[2];
            PrecisionHarness.afterFrames = (tick, runtime) -> {
                for (var object : runtime.objects.values()) {
                    if (object instanceof TrailEmitter trailEmitter && (tick == 22 || tick == 26)) {
                        var config = new ParticleConfig();
                        config.setSimulationSpace(ParticleConfig.Space.Custom);
                        config.customSpace.setTransformId(new UUID(0x5eed, 0x5eed));
                        var tile = new TileParticle(trailEmitter, config);
                        var world = tile.getWorldPos(0);
                        foreign[0] = Math.max(foreign[0], tile.getSimPos(0).distance(world));
                        foreign[1] = Math.max(foreign[1], new Vector3d(world).distance(trailEmitter.getWorldPosition(new Vector3d())));
                        seen[1]++;
                    }
                    if (!(object instanceof ParticleEmitter emitter)) continue;
                    Map<?, ? extends Collection<IParticle>> queues;
                    try {
                        //noinspection unchecked
                        queues = (Map<?, ? extends Collection<IParticle>>) particlesField.get(emitter);
                    } catch (IllegalAccessException e) {
                        throw new RuntimeException(e);
                    }
                    var born = new ArrayList<TileParticle>();
                    for (var queue : queues.values()) {
                        for (var particle : queue) {
                            if (particle instanceof TileParticle tile && !tile.isRemoved() && !trails.containsKey(tile)) born.add(tile);
                        }
                    }
                    for (var tile : born) {
                        var pair = new TrailParticle[kinds.size()];
                        for (int k = 0; k < pair.length; k++) {
                            var trail = new TrailParticle(emitter, emitter.config.trails.config);
                            trail.setHeadPositionSupplier(tile::getWorldPos);
                            if (k == 0) {
                                trail.setLocalSpace(true, tile::getSimPos, tile::getSpaceTransform);
                            } else {
                                trail.setLocalSpace(true, tile::getWorldPos, null);
                            }
                            trail.setOnUpdate(() -> {
                                if (tile.isRemoved()) trail.setRemoved(true);
                            });
                            emitter.emitParticle(trail);
                            pair[k] = trail;
                        }
                        trails.put(tile, pair);
                    }
                }
                if (tick < 20) return;
                var point = new Vector3f();
                for (var e : trails.entrySet()) {
                    var tile = e.getKey();
                    if (tile.isRemoved()) continue;
                    var head = tile.getWorldPos(0);
                    var fxHead = tile.getFxPos(0);
                    for (int k = 0; k < kinds.size(); k++) {
                        var trail = e.getValue()[k];
                        if (trail.isRemoved()) continue;
                        seen[0]++;
                        var tails = trail.getTails();
                        for (int i = 0; i < tails.size(); i++) worst[k][0] = Math.max(worst[k][0], tails.getPosition(i, point).distance(head));
                        var fxTails = trail.getFxTails();
                        for (int i = 0; i < fxTails.size(); i++) worst[k][1] = Math.max(worst[k][1], fxTails.getPosition(i, point).distance(fxHead));
                        var history = trail.getHistory();
                        for (int i = 0; i < history.size(); i++) worst[k][2] = Math.max(worst[k][2], history.samplePosition(i, point).distance(head));
                    }
                }
            };
            try {
                PrecisionHarness.play(c, site, true, jump, true);
            } finally {
                PrecisionHarness.afterFrames = null;
            }
            ctx.check(site.name() + ": trails were made and kept", seen[0] > 200, "over 200 trail ticks", seen[0]);
            for (int k = 0; k < kinds.size(); k++) {
                var kind = kinds.get(k);
                ctx.check(site.name() + ", " + kind + ": world points stay by their particle", worst[k][0] < 64, "within 64 blocks", worst[k][0]);
                ctx.check(site.name() + ", " + kind + ": FX points stay by their particle", worst[k][1] < 64, "within 64 blocks", worst[k][1]);
                ctx.check(site.name() + ", " + kind + ": the history stays by its particle", worst[k][2] < 64, "within 64 blocks", worst[k][2]);
            }
            ctx.check(site.name() + ": another emitter's particles were made", seen[1] == 2, "2", seen[1]);
            ctx.check(site.name() + ": their simulation position is their world one", foreign[0] < 0.01, "within 0.01", foreign[0]);
            ctx.check(site.name() + ": and that is by their emitter", foreign[1] < 16, "within 16 blocks", foreign[1]);
        }
    }

    private static void oldPhotonParticles(TestContext ctx) {
        var oldParticle = OldPhotonParticle.define();
        ctx.check("Photon's own particles follow an origin", FXObject.followsFxOrigin(TileParticle.class), "true",
                FXObject.followsFxOrigin(TileParticle.class));
        ctx.check("one from another mod without shiftFxSpace does not", !FXObject.followsFxOrigin(oldParticle), "false",
                FXObject.followsFxOrigin(oldParticle));
        var c = PrecisionHarness.built("old_photon_particles", () -> {
            var first = PrecisionHarness.particles(ParticleConfig.Space.World);
            first.config.setStartSpeed(NumberFunction.constant(0.6f));
            var second = PrecisionHarness.particles(ParticleConfig.Space.World);
            second.config.setStartSpeed(NumberFunction.constant(0.6f));
            return List.of(first, second);
        });
        java.lang.reflect.Method drain;
        try {
            drain = ParticleEmitter.class.getDeclaredMethod("drainWaitToAdded", int.class);
            drain.setAccessible(true);
        } catch (NoSuchMethodException e) {
            throw new RuntimeException(e);
        }
        var origins = new double[3];
        boolean[] held = new boolean[3];
        var before = new java.util.IdentityHashMap<TileParticle, Vector3d>();
        double[] worst = {0};
        int[] compared = {0};
        PrecisionHarness.afterFrames = (tick, runtime) -> {
            var emitters = runtime.objects.values().stream()
                    .filter(ParticleEmitter.class::isInstance).map(ParticleEmitter.class::cast).toList();
            if (emitters.size() != 2) return;
            var first = emitters.get(0);
            var second = emitters.get(1);
            try {
                if (tick == 20) {
                    origins[0] = first.fxOriginX();
                    for (var emitter : emitters) {
                        for (var particle : particlesOf(emitter)) {
                            if (particle instanceof TileParticle tile && !tile.isRemoved()) {
                                before.put(tile, tile.getWorldPosition(1, new Vector3d()));
                            }
                        }
                    }
                    // put straight into the queue, it waits there for the world origin, and Photon's own go on
                    var old = (IParticle) oldParticle.getConstructor(IParticleEmitter.class, ParticleConfig.class)
                            .newInstance(first, first.config);
                    var own = new TileParticle(first, first.config);
                    first.waitToAdded.add(old);
                    first.waitToAdded.add(own);
                    drain.invoke(first, 1000);
                    held[0] = first.waitToAdded.contains(old) && !first.followsFxOrigin();
                    held[2] = !first.waitToAdded.contains(own)
                            && first.getParticles().values().stream().anyMatch(queue -> queue.contains(own));
                    first.waitToAdded.remove(old);
                    // emitted, it keeps the effect at the world origin from then on
                    var emitted = (IParticle) oldParticle.getConstructor(IParticleEmitter.class, ParticleConfig.class)
                            .newInstance(second, second.config);
                    second.emitParticle(emitted);
                    held[1] = !second.followsFxOrigin();
                    second.waitToAdded.remove(emitted);
                } else if (tick == 21) {
                    origins[1] = first.fxOriginX() + Math.abs(first.fxOriginZ());
                    for (var e : before.entrySet()) {
                        if (e.getKey().isRemoved()) continue;
                        worst[0] = Math.max(worst[0], e.getKey().getWorldPosition(0, new Vector3d()).distance(e.getValue()));
                        compared[0]++;
                    }
                } else if (tick == 30) {
                    origins[2] = first.fxOriginX() + Math.abs(first.fxOriginZ());
                }
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        };
        try {
            PrecisionHarness.play(c, new PrecisionHarness.Site("census", 5000.3, 64, -13000.6), true);
        } finally {
            PrecisionHarness.afterFrames = null;
        }
        ctx.check("the effect played away from the world origin", origins[0] == 4096, "4096", origins[0]);
        ctx.check("a particle put in the queue waits there", held[0], "held", held[0]);
        ctx.check("an emitted one holds the effect at the world origin", held[1], "held", held[1]);
        ctx.check("at the next tick the effect is at the world origin", origins[1] == 0, "0", origins[1]);
        ctx.check("and it stays there", origins[2] == 0, "0", origins[2]);
        ctx.check("one of Photon's own waiting with it was not held", held[2], "joined", held[2]);
        ctx.check("the effect's particles were compared", compared[0] > 20, "over 20", compared[0]);
        ctx.check("they stayed where they were in the world", worst[0] < 0.01, "within 0.01", worst[0]);

        // taken in at the world origin straight through the queue, it keeps the effect there when it moves far
        double[] moved = {Double.NaN, Double.NaN};
        boolean[] joined = {false};
        PrecisionHarness.afterFrames = (tick, runtime) -> {
            var first = runtime.objects.values().stream()
                    .filter(ParticleEmitter.class::isInstance).map(ParticleEmitter.class::cast).findFirst().orElse(null);
            if (first == null) return;
            try {
                if (tick == 10) {
                    first.waitToAdded.add((IParticle) oldParticle.getConstructor(IParticleEmitter.class, ParticleConfig.class)
                            .newInstance(first, first.config));
                } else if (tick == 12) {
                    joined[0] = first.getParticles().values().stream().flatMap(Collection::stream).anyMatch(oldParticle::isInstance);
                } else if (tick == 30) {
                    moved[0] = first.getWorldPosition(new Vector3d()).x;
                    moved[1] = first.fxOriginX() + Math.abs(first.fxOriginZ());
                }
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        };
        try {
            PrecisionHarness.play(c, new PrecisionHarness.Site("moved", 1000.3, 64, -700.6), true,
                    new PrecisionHarness.Jump(24.5, 5200, -4700), true);
        } finally {
            PrecisionHarness.afterFrames = null;
        }
        ctx.check("one taken in at the world origin joined the effect", joined[0], "joined", joined[0]);
        ctx.check("the effect then moved far", moved[0] > 4096 + 1000, "beyond 5096", moved[0]);
        ctx.check("and kept the world origin", moved[1] == 0, "0", moved[1]);

        // put among the emitter's particles behind its back, the move that comes across it is undone at once
        double[] across = {Double.NaN, Double.NaN};
        PrecisionHarness.afterFrames = (tick, runtime) -> {
            var first = runtime.objects.values().stream()
                    .filter(ParticleEmitter.class::isInstance).map(ParticleEmitter.class::cast).findFirst().orElse(null);
            if (first == null) return;
            try {
                if (tick == 10) {
                    var old = (IParticle) oldParticle.getConstructor(IParticleEmitter.class, ParticleConfig.class)
                            .newInstance(first, first.config);
                    first.getParticles().get(old.getRenderType()).add(old);
                } else if (tick == 25) {
                    across[0] = first.fxOriginX() + Math.abs(first.fxOriginZ());
                } else if (tick == 30) {
                    across[1] = first.fxOriginX() + Math.abs(first.fxOriginZ());
                }
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        };
        // the emitters tick before the root, so the holder's own move is the one to undo
        var order = PrecisionHarness.forcedOrder;
        PrecisionHarness.forcedOrder = "TON";
        try {
            PrecisionHarness.play(c, new PrecisionHarness.Site("moved", 1000.3, 64, -700.6), true,
                    new PrecisionHarness.Jump(24.5, 5200, -4700), true);
        } finally {
            PrecisionHarness.afterFrames = null;
            PrecisionHarness.forcedOrder = order;
        }
        ctx.check("one that got in behind the emitter's back keeps the world origin through the move", across[0] == 0,
                "0", across[0]);
        ctx.check("and after it", across[1] == 0, "0", across[1]);
    }

    /** A TileParticle subclass from another mod, written before FX space: it does not override shiftFxSpace. */
    private static final class OldPhotonParticle extends ClassLoader {
        private static final String NAME = "net.example.oldphoton.OldTileParticle";

        private OldPhotonParticle() {
            super(TileParticle.class.getClassLoader());
        }

        static Class<?> define() {
            var superName = org.objectweb.asm.Type.getInternalName(TileParticle.class);
            var descriptor = org.objectweb.asm.Type.getMethodDescriptor(org.objectweb.asm.Type.VOID_TYPE,
                    org.objectweb.asm.Type.getType(IParticleEmitter.class), org.objectweb.asm.Type.getType(ParticleConfig.class));
            var writer = new org.objectweb.asm.ClassWriter(org.objectweb.asm.ClassWriter.COMPUTE_MAXS);
            writer.visit(org.objectweb.asm.Opcodes.V17, org.objectweb.asm.Opcodes.ACC_PUBLIC | org.objectweb.asm.Opcodes.ACC_SUPER,
                    NAME.replace('.', '/'), null, superName, null);
            var init = writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC, "<init>", descriptor, null, null);
            init.visitCode();
            init.visitVarInsn(org.objectweb.asm.Opcodes.ALOAD, 0);
            init.visitVarInsn(org.objectweb.asm.Opcodes.ALOAD, 1);
            init.visitVarInsn(org.objectweb.asm.Opcodes.ALOAD, 2);
            init.visitMethodInsn(org.objectweb.asm.Opcodes.INVOKESPECIAL, superName, "<init>", descriptor, false);
            init.visitInsn(org.objectweb.asm.Opcodes.RETURN);
            init.visitMaxs(0, 0);
            init.visitEnd();
            writer.visitEnd();
            var bytes = writer.toByteArray();
            return new OldPhotonParticle().defineClass(NAME, bytes, 0, bytes.length);
        }
    }

    // the same wherever the effect is: a velocity (the jump's own, here) or a tick's step, a length along a trail, and a
    // position in a Custom simulation space, which is the space object's and moves with the effect
    private static boolean translationFree(String name, String path) {
        return path.matches(".*\\.(velocity|lastStep)\\.[xyz]") || path.endsWith(".texcoord")
                || name.endsWith("custom_space") && path.contains(".particles{");
    }

    private static Map<Integer, Map<String, Double>> census(PrecisionHarness.Case c, PrecisionHarness.Site site,
                                                            PrecisionHarness.Jump jump, boolean follow,
                                                            @Nullable Map<Integer, Map<String, Double>> like) {
        var takes = new java.util.HashMap<Integer, Map<String, Double>>();
        PrecisionHarness.afterFrames = (tick, runtime) -> {
            if (tick < 25 || tick > 27) return;
            var paths = like == null || !like.containsKey(tick) ? null : like.get(tick).keySet();
            var take = FxStateCensus.take(runtime, paths);
            var origin = runtime.getOrigin();
            take.put("#originX", origin.x);
            take.put("#originZ", origin.z);
            takes.put(tick, take);
        };
        try {
            PrecisionHarness.play(c, site, true, jump, follow);
        } finally {
            PrecisionHarness.afterFrames = null;
        }
        return takes;
    }

    // two effects either side of the 6144 origin boundary put a particle on the same world point: one field, one value.
    // At 0.3 the field does not repeat every 4096 blocks, so sampling relative to each effect's origin would differ.
    private static void noiseAcrossOrigins(TestContext ctx) {
        var world = new DummyWorld();
        var manager = new PhotonParticleManager(FXSceneOptions.DEFAULT);
        manager.play();
        world.setParticleManager(manager);
        var point = new Vector3f(6150.37f, 64.2f, -12345.6f);
        var sites = List.of(new PrecisionHarness.Site("noise-west", 6100, 64, -12345),
                new PrecisionHarness.Site("noise-east", 6190, 64, -12345));
        var origins = new ArrayList<Double>();
        var fields = new ArrayList<Vector3f>();
        var runtimes = new ArrayList<FXRuntime>();
        try {
            var emitters = new ArrayList<ParticleEmitter>();
            var executors = new ArrayList<PrecisionHarness.MovingExecutor>();
            for (var site : sites) {
                var emitter = PrecisionHarness.particles(ParticleConfig.Space.World);
                emitter.config.noise.setEnable(true);
                emitter.config.noise.setFrequency(0.3f);
                var fx = new FX();
                fx.getFxData().objects().add(emitter);
                var runtime = fx.createInternalRuntime();
                runtimes.add(runtime);
                var executor = new PrecisionHarness.MovingExecutor(world, site, 1, true);
                executor.root = runtime.root;
                executor.place(0);
                runtime.emit(executor);
                executors.add(executor);
            }
            for (int tick = 1; tick <= 3; tick++) {
                for (var executor : executors) executor.time = tick;
                manager.tick();
            }
            for (var runtime : runtimes) {
                for (var object : runtime.objects.values()) {
                    if (object instanceof ParticleEmitter emitter) emitters.add(emitter);
                }
            }
            for (var emitter : emitters) {
                origins.add(emitter.fxOriginX());
                var tile = (TileParticle) emitter.getParticles().values().stream().flatMap(Collection::stream)
                        .filter(p -> p instanceof TileParticle).findFirst().orElseThrow();
                tile.setSimPos(point.x, point.y, point.z, true);
                fields.add(emitter.runtime().noise.sampleField(tile, new Vector3f()));
            }
        } finally {
            runtimes.forEach(runtime -> runtime.destroy(true));
            manager.clear();
        }
        ctx.check("the two effects have different FX origins", origins.size() == 2 && !origins.get(0).equals(origins.get(1)),
                "4096 and 8192", origins);
        ctx.check("the same world point reads the same noise in both", fields.size() == 2
                        && fields.get(0).distance(fields.get(1)) < 1e-3f, "within 1e-3", fields);
    }

    private static List<IParticle> particlesOf(IParticleEmitter emitter) {
        var all = new ArrayList<IParticle>();
        if (emitter instanceof ParticleEmitter particles) {
            particles.getParticles().values().forEach(all::addAll);
        } else if (emitter instanceof TrailEmitter || emitter instanceof AraTrailEmitter) {
            try {
                var field = emitter.getClass().getDeclaredField("trailParticle");
                field.setAccessible(true);
                if (field.get(emitter) instanceof IParticle particle) all.add(particle);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }
        return all;
    }

    private static int compareTails(List<String> problems, String what, boolean near, Vector3d origin, Vector3d center,
                                    TrailParticle.TailArray world, TrailParticle.TailArray fx) {
        if (near) {
            if (world != fx) problems.add(what + " are not the live array");
            return fx.size();
        }
        if (world == fx) problems.add(what + " are the FX-space array");
        if (world.size() != fx.size()) problems.add(what + " count " + world.size() + " vs " + fx.size());
        int count = Math.min(world.size(), fx.size());
        for (int i = 0; i < count; i++) {
            expectWorld(problems, what, origin, center, world.getPosition(i), fx.getPosition(i));
            if (!world.getColor(i).equals(fx.getColor(i)) || world.getWidth(i) != fx.getWidth(i)
                    || world.getLifeTime(i) != fx.getLifeTime(i)) {
                problems.add(what + " attributes differ at " + i);
            }
        }
        return count;
    }

    private static int compareHistory(List<String> problems, boolean live, Vector3d origin, Vector3d center,
                                      TrailHistoryWindow world, TrailHistoryWindow fx) {
        if (live) {
            if (world != fx) problems.add("history is not the live window");
            return fx.size();
        }
        if (world == fx) problems.add("history is the FX-space window");
        if (world.size() != fx.size() || world.clock() != fx.clock()) {
            problems.add("history " + world.size() + " samples at " + world.clock() + " vs " + fx.size() + " at " + fx.clock());
        }
        int count = Math.min(world.size(), fx.size());
        for (int i = 0; i < count; i++) {
            expectWorld(problems, "history sample", origin, center, world.samplePosition(i, new Vector3f()), fx.samplePosition(i, new Vector3f()));
            if (world.sampleTime(i) != fx.sampleTime(i)) problems.add("history sample time differs at " + i);
        }
        return count;
    }

    // the old entry point takes the camera in world space, the new one in FX space: same camera-relative points
    private static int compareRenderPoints(List<String> problems, boolean near, Vector3d center, TrailParticle trail) {
        var renderer = new TrailParticleRenderer(trail.getConfig());
        var camera = new Vector3d(center).add(3, 2, 5);
        int count = renderer.collectRenderPoints(trail, new Vector3f((float) camera.x, (float) camera.y, (float) camera.z), 0);
        var fromWorld = new ArrayList<Vector3f>();
        for (int i = 0; i < count; i++) fromWorld.add(renderer.renderPoint(i, new Vector3f()));
        int fxCount = renderer.collectFxRenderPoints(trail, trail.getEmitter().worldToFx(camera.x, camera.y, camera.z, new Vector3f()), 0);
        if (fxCount != count) {
            problems.add("render points " + count + " from a world camera vs " + fxCount + " from an FX one");
            return 0;
        }
        for (int i = 0; i < count; i++) {
            var fx = renderer.renderPoint(i, new Vector3f());
            if (near ? !fx.equals(fromWorld.get(i)) : fx.distance(fromWorld.get(i)) > 0.07f) {
                problems.add("render point " + i + " " + fromWorld.get(i) + " from a world camera vs " + fx);
            }
            if (fx.length() > 64) problems.add("render point " + fx + " is not camera-relative");
        }
        return count;
    }

    private static Vector3f originOf(SpawnFrame frame) {
        return new Vector3f(frame.originX(), frame.originY(), frame.originZ());
    }

    // a float world position: the FX-space one plus the origin, to float rounding there, and near the effect
    private static void expectWorld(List<String> problems, String what, Vector3d origin, Vector3d center, Vector3f world, Vector3f fx) {
        var exact = new Vector3d(fx).add(origin);
        if (exact.distance(new Vector3d(world)) > 0.07) problems.add(what + " " + world + " is not " + exact);
        if (exact.distance(center) > 64) problems.add(what + " " + exact + " is far from the effect at " + center);
    }

    private static double error(PrecisionHarness.Diff diff) {
        return diff == null ? 0 : diff.structure != null ? Double.POSITIVE_INFINITY : diff.max;
    }

    // where a case's far frames first part from its twin's: per frame and stream, how many values differ and by how much
    private static void trace(PrecisionHarness.Site site, PrecisionHarness.Result twin, PrecisionHarness.Result far) {
        var out = new StringBuilder();
        for (int f = 0; f < Math.min(twin.frames().size(), far.frames().size()); f++) {
            var a = twin.frames().get(f);
            var b = far.frames().get(f);
            for (int s = 0; s < Math.min(a.streams().size(), b.streams().size()); s++) {
                var sa = a.streams().get(s).data();
                var sb = b.streams().get(s).data();
                if (sa.length != sb.length) {
                    out.append(f).append(' ').append(a.streams().get(s).tag()).append(" length ").append(sa.length)
                            .append(" vs ").append(sb.length).append('\n');
                    continue;
                }
                int count = 0, first = -1, at = -1;
                double max = 0;
                for (int i = 0; i < sa.length; i++) {
                    if (Float.floatToRawIntBits(sa[i]) == Float.floatToRawIntBits(sb[i])) continue;
                    if (first < 0) first = i;
                    count++;
                    if (Float.isFinite(sa[i]) && Float.isFinite(sb[i]) && Math.abs((double) sa[i] - sb[i]) > max) {
                        max = Math.abs((double) sa[i] - sb[i]);
                        at = i;
                    }
                }
                if (count > 0) {
                    out.append(f).append(" tick ").append(a.tick()).append(" pt ").append(a.partialTicks()).append(' ')
                            .append(a.streams().get(s).tag()).append(" differ ").append(count).append('/').append(sa.length)
                            .append(" max ").append(max).append(" first [").append(first).append("] ")
                            .append(sa[first]).append(" vs ").append(sb[first]);
                    // trail points lead with their camera-relative position: how far out the differing ones are
                    var tag = a.streams().get(s).tag();
                    if (tag.contains("pointDataBuffer")) {
                        int stride = 4 * (tag.contains("AraTrail") ? 4 : 3);
                        double near = 0, beyond = 0;
                        int nearCount = 0, beyondCount = 0;
                        for (int i = 0; i < sa.length; i++) {
                            int base = i - i % stride;
                            if (Float.floatToRawIntBits(sa[i]) == Float.floatToRawIntBits(sb[i]) || base + 2 >= sa.length) continue;
                            double d = Math.abs((double) sa[i] - sb[i]);
                            if (new Vector3f(sa[base], sa[base + 1], sa[base + 2]).length() < 1000) {
                                near = Math.max(near, d);
                                nearCount++;
                            } else {
                                beyond = Math.max(beyond, d);
                                beyondCount++;
                            }
                        }
                        out.append(" within 1000 blocks ").append(nearCount).append(" max ").append(near)
                                .append(", beyond ").append(beyondCount).append(" max ").append(beyond);
                    }
                    if (at >= 0) {
                        out.append(" max at [").append(at).append("]:");
                        for (int i = Math.max(0, at - 8); i < Math.min(sa.length, at + 9); i++) {
                            out.append(i == at ? " *" : " ").append(sa[i]).append('/').append(sb[i]);
                        }
                    }
                    out.append('\n');
                }
            }
        }
        var root = Minecraft.getInstance().gameDirectory.toPath().resolve("photon_precision");
        PrecisionCompatScenario.write(root.resolve("trace-" + site.name() + ".txt"), out.toString().getBytes(StandardCharsets.UTF_8));
    }
}
