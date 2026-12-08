package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.TransformRef;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.timeline.AnimationTrack;
import com.lowdragmc.photon.client.fx.timeline.property.ConfigPropertyType;
import com.lowdragmc.photon.client.fx.timeline.property.ConfigValueType;
import com.lowdragmc.photon.client.fx.timeline.property.PositionPropertyType;
import com.lowdragmc.photon.client.gameobject.collider.ColliderConfig;
import com.lowdragmc.photon.client.gameobject.collider.ColliderObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.NoiseSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.SubEmittersSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.TrailsSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Box;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Dot;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Sphere;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.gui.editor.view.timeline.PhotonTrackTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Edge cases of the Unity-particles port found by the second review: particle randoms, legacy noise, sub-emitter
 * copies and the timeline, ring-buffer evictions, prewarm and colliders reached from a copy.
 */
@LDLRegisterClient(name = "unity_particles_edge_cases", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class UnityParticlesEdgeCasesScenario implements UIScenario {

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon").requiresWorld(true).scenarioTimeoutMs(180_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("particle randoms asked for by name do not depend on which module asks first", ctx -> {
            var first = seeded();
            var second = seeded();
            var a = UnityParticlesFixesScenario.tiles(first);
            var b = UnityParticlesFixesScenario.tiles(second);
            ctx.require("both emitted two", a.size() == 2 && b.size() == 2);
            var pa = a.getFirst();
            var pb = b.getFirst();
            float a1 = pa.getMemRandom("colorOverLifetime");
            float a2 = pa.getMemRandom("noise-size");
            float a3 = pa.getMemRandom("noise-seed", random -> (float) random.nextGaussian());
            float b3 = pb.getMemRandom("noise-seed", random -> (float) random.nextGaussian());
            float b2 = pb.getMemRandom("noise-size");
            float b1 = pb.getMemRandom("colorOverLifetime");
            ctx.check("the same particle draws the same values in either order", a1 == b1 && a2 == b2 && a3 == b3,
                    a1 + " " + a2 + " " + a3, b1 + " " + b2 + " " + b3);
            ctx.check("two names draw apart", a1 != a2, "different", a1 + " / " + a2);
            float other = a.get(1).getMemRandom("colorOverLifetime");
            ctx.check("another particle draws its own", other != a1, "different", other + " / " + a1);
        })

        .step("old save: noise keeps its per-particle wobble, even switched off", ctx -> {
            var saved = new ParticleEmitter();
            var fx = new FX();
            fx.getFxData().objects().add(saved);
            var tag = fx.serializeNBT(Platform.getFrozenRegistry());
            // what V5 wrote for a module that was off: the switch alone
            var off = new CompoundTag();
            off.putBoolean("_enable", false);
            firstConfig(tag).put("noise", off);
            tag.putInt("version", 5);
            var loaded = load(FXHelper.applyVersionFixes(tag));
            var noise = loaded.config.noise;
            var position = noise.getPosition().get(0f, () -> 0f);
            ctx.check("stamped legacy with the old defaults while off",
                    noise.isLegacy() && !noise.isEnable() && noise.getQuality() == NoiseSetting.Quality.Noise2D
                            && position.equals(new Vector3f(0.1f), 1e-6f),
                    "legacy, off, Noise2D, 0.1", noise.isLegacy() + ", " + noise.isEnable() + ", " + noise.getQuality() + ", " + position);
            var again = new FX();
            again.getFxData().objects().add(loaded);
            var resaved = load(again.serializeNBT(Platform.getFrozenRegistry()));
            ctx.check("a save of the switched-off module keeps the stamp", resaved.config.noise.isLegacy(), true, false);
            ctx.check("a new emitter's noise is the field", !new ParticleEmitter().config.noise.isLegacy(), false, true);

            var legacy = noisy(true);
            var field = noisy(false);
            var born = new IdentityHashMap<TileParticle, Vector3f>();
            for (var emitter : List.of(legacy, field)) {
                emitter.tick();
                for (var tile : UnityParticlesFixesScenario.tiles(emitter)) born.put(tile, tile.getSimPosWithoutNoise(0f));
            }
            for (int i = 0; i < 9; i++) {
                legacy.tick();
                field.tick();
            }
            var wobbling = UnityParticlesFixesScenario.tiles(legacy);
            int stayed = 0, offset = 0, outside = 0, resized = 0, turned = 0;
            // the old noise sums octaves of Perlin noise, which reach about twice the amount
            for (var tile : wobbling) {
                var stored = tile.getSimPosWithoutNoise(0f);
                var drawn = tile.getSimPos(0f).sub(stored);
                if (born.containsKey(tile) && stored.equals(born.get(tile), 1e-5f)) stayed++;
                if (drawn.length() > 1e-4f) offset++;
                if (Math.abs(drawn.x) > 1f || Math.abs(drawn.y) > 1f || Math.abs(drawn.z) > 1f) outside++;
                float size = tile.getRealSize(0f).x;
                if (Math.abs(size - 1f) > 1e-4f && Math.abs(size - 1f) <= 0.6f) resized++;
                var rotation = tile.getRealRotation(0f);
                if (Math.abs(rotation.x) > 1e-5f && rotation.z == 0f) turned++;
            }
            int n = wobbling.size();
            ctx.check("legacy: the stored position stays where it was born", n == 20 && stayed == n, 20, stayed + " of " + n);
            ctx.check("legacy: drawn offset from it, within the position amount", offset >= n - 1 && outside == 0,
                    "offset, |x|,|y|,|z| <= 2 x 0.5", offset + " offset, " + outside + " outside");
            ctx.check("legacy: size adds the noise to the start size", resized >= n - 1, n, resized);
            ctx.check("legacy: rotation turns X only", turned >= n - 1, n, turned);
            float bound = wobbling.isEmpty() ? 0f : TrailsSetting.Runtime.sizeUpperBound(wobbling.getFirst());
            ctx.check("legacy: a trail's size bound adds the noise to the start size", Math.abs(bound - 1.6f) < 1e-4f,
                    "1 + 2 x 0.3", bound);

            var flowing = UnityParticlesFixesScenario.tiles(field);
            int moved = 0, drawnAtStored = 0;
            for (var tile : flowing) {
                var stored = tile.getSimPosWithoutNoise(0f);
                if (born.containsKey(tile) && !stored.equals(born.get(tile), 1e-3f)) moved++;
                if (tile.getSimPos(0f).equals(stored, 0f)) drawnAtStored++;
            }
            ctx.check("field: the noise moves the stored position and draws it there",
                    flowing.size() == 20 && moved == 20 && drawnAtStored == 20, 20, moved + " moved, " + drawnAtStored + " drawn there");
        })

        .step("sub-emitter: a copy started after its timeline ended takes the animated values", ctx -> {
            var host = birthHost("late host");
            var template = new ParticleEmitter();
            template.setName("late template");
            template.config.setLooping(true);
            host.config.subEmitters.getEmitters().add(birth(template));
            var track = (AnimationTrack) PhotonTrackTypes.ANIMATION.create().targetId(template.id());
            var size = new ConfigPropertyType("renderer.maxParticleSize", ConfigValueType.FLOAT, "renderer.maxParticleSize")
                    .create(template);
            size.putKey(0, 0, 0.2f);
            size.putKey(0, 10, 1f);
            track.properties().add(size);
            var position = PositionPropertyType.INSTANCE.create(template);
            position.putKey(0, 0, 0);
            position.putKey(0, 10, 5);
            track.properties().add(position);
            var fx = new FX();
            fx.getFxData().objects().addAll(List.of(host, template));
            fx.getFxData().timeline().tracks().add(track);
            ctx.put("lateExecutor", start(ctx, fx));
        })
        .ticks(25)
        .step("...and its placement stays where it was born, not on the template's track", ctx -> {
            BlockEffectExecutor executor = ctx.get("lateExecutor");
            var runtime = executor.getRuntime();
            ctx.require("the effect runs", runtime != null);
            var host = (ParticleEmitter) runtime.findObject("late host");
            var template = (ParticleEmitter) runtime.findObject("late template");
            var copies = host.getSpawnedRuntimes().stream().filter(FXRuntime::isValid)
                    .map(copy -> (ParticleEmitter) copy.objects.get(template.id())).toList();
            float animated = template.runtime().renderer.maxParticleSize.get();
            ctx.check("the template holds the key's end", animated == 1f, 1f, animated);
            ctx.check("copies were started long after the timeline ended", copies.size() >= 15, ">= 15", copies.size());
            long behind = copies.stream().filter(copy -> copy.runtime().renderer.maxParticleSize.get() != animated).count();
            ctx.check("every copy has the animated value", behind == 0, 0, behind);
            ctx.check("the track moved the template", Math.abs(template.transform().localPosition().x - 5f) < 1e-4f,
                    5f, template.transform().localPosition().x);
            long moved = copies.stream().filter(copy -> copy.transform().localPosition().length() > 1e-4f).count();
            ctx.check("no copy is moved off its spawn point", moved == 0, 0, moved);
            runtime.destroy(true);
        })

        .step("sub-emitter: stopping a host with clear takes the copies it started", ctx -> {
            var host = birthHost("stopped host");
            var template = new ParticleEmitter();
            template.setName("stopped template");
            template.config.setLooping(true);
            host.config.subEmitters.getEmitters().add(birth(template));
            var fx = new FX();
            fx.getFxData().objects().addAll(List.of(host, template));
            ctx.put("stopExecutor", start(ctx, fx));
        })
        .ticks(5)
        .step("...right away", ctx -> {
            BlockEffectExecutor executor = ctx.get("stopExecutor");
            var runtime = executor.getRuntime();
            var host = (ParticleEmitter) runtime.findObject("stopped host");
            var copies = new ArrayList<>(host.getSpawnedRuntimes());
            long before = copies.stream().filter(FXRuntime::isValid).count();
            ctx.check("copies are playing", before >= 3, ">= 3", before);
            host.stop(true);
            long after = copies.stream().filter(FXRuntime::isValid).count();
            ctx.check("none outlives stop(true)", after == 0, 0, after);
            runtime.destroy(true);
        })

        .step("sub-emitter: a host stopped without clear ends the looping copies it started", ctx -> {
            var host = birthHost("winding host");
            var loop = new ParticleEmitter();
            loop.setName("winding loop");
            loop.config.setLooping(true);
            var once = new ParticleEmitter();
            once.setName("winding once");
            once.config.setLooping(false);
            once.config.setDuration(200);
            host.config.subEmitters.getEmitters().addAll(List.of(birth(loop), birth(once)));
            var fx = new FX();
            fx.getFxData().objects().addAll(List.of(host, loop, once));
            ctx.put("windExecutor", start(ctx, fx));
        })
        .ticks(5)
        .step("...as it stops, and any it starts after; one-shots play out", ctx -> {
            BlockEffectExecutor executor = ctx.get("windExecutor");
            var runtime = executor.getRuntime();
            var host = (ParticleEmitter) runtime.findObject("winding host");
            var loop = runtime.findObject("winding loop");
            var once = runtime.findObject("winding once");
            var copies = new ArrayList<>(host.getSpawnedRuntimes());
            var loops = copies.stream().filter(copy -> copy.objects.containsKey(loop.id())).toList();
            var onces = copies.stream().filter(copy -> copy.objects.containsKey(once.id())).toList();
            long loopsBefore = loops.stream().filter(FXRuntime::isValid).count();
            long oncesBefore = onces.stream().filter(FXRuntime::isValid).count();
            ctx.check("both kinds of copy are playing", loopsBefore >= 3 && oncesBefore >= 3, ">= 3 / >= 3",
                    loopsBefore + " / " + oncesBefore);
            host.stop(false);
            long loopsAfter = loops.stream().filter(FXRuntime::isValid).count();
            long oncesAfter = onces.stream().filter(FXRuntime::isValid).count();
            ctx.check("a looping copy, which would never end, winds down with its host", loopsAfter == 0, 0, loopsAfter);
            ctx.check("a one-shot copy plays out", oncesAfter == oncesBefore, oncesBefore, oncesAfter);
            var lateLoop = runtime.instantiateSubtree(loop.id(), false, host);
            var lateOnce = runtime.instantiateSubtree(once.id(), false, host);
            ctx.require("copies can still be made", lateLoop != null && lateOnce != null);
            for (var late : List.of(lateLoop, lateOnce)) {
                late.emit(executor);
                host.trackSpawnedRuntime(late);
            }
            ctx.check("a looping copy started after the host stopped winds down at once", !lateLoop.isValid());
            ctx.check("...a one-shot one plays", lateOnce.isValid());
            onces.forEach(copy -> copy.destroy(true));
            lateOnce.destroy(true);
            runtime.destroy(true);
        })

        .step("sub-emitter: a host deleted from its effect takes the copies it started", ctx -> {
            var host = birthHost("deleted host");
            var template = new ParticleEmitter();
            template.setName("deleted template");
            template.config.setLooping(true);
            host.config.subEmitters.getEmitters().add(birth(template));
            var fx = new FX();
            fx.getFxData().objects().addAll(List.of(host, template));
            ctx.put("deleteExecutor", start(ctx, fx));
        })
        .ticks(5)
        .step("...with it", ctx -> {
            BlockEffectExecutor executor = ctx.get("deleteExecutor");
            var runtime = executor.getRuntime();
            var host = (ParticleEmitter) runtime.findObject("deleted host");
            var copies = new ArrayList<>(host.getSpawnedRuntimes());
            long before = copies.stream().filter(FXRuntime::isValid).count();
            ctx.check("copies are playing", before >= 3, ">= 3", before);
            host.destroy();
            long after = copies.stream().filter(FXRuntime::isValid).count();
            ctx.check("none outlives its host", after == 0, 0, after);
            runtime.destroy(true);
        })

        .step("playback: a negative prewarm plays from the start; simulate(0) pauses only what plays", ctx -> {
            var sim = new UnityParticlesFixesScenario.Sim(ctx);
            var once = new ParticleEmitter();
            once.setName("negative prewarm");
            once.config.setLooping(false);
            once.config.setDuration(20);
            once.config.setPrewarm(-5);
            once.config.setStartLifetime(NumberFunction.constant(10));
            once.config.emission.setEmissionRate(NumberFunction.constant(1));
            sim.start(once);
            try {
                sim.tick(3);
                int alive = UnityParticlesFixesScenario.tiles(once).size();
                ctx.check("it plays as if it had no prewarm", alive >= 1 && alive <= 4, "1 .. 4", alive);
            } finally {
                sim.stop();
            }
            var stopped = new ParticleEmitter();
            stopped.stop();
            stopped.simulate(0);
            ctx.check("a stopped emitter stays stopped", stopped.isPlaybackStopped() && !stopped.isPlaybackPaused());
            var playing = new ParticleEmitter();
            playing.simulate(0);
            ctx.check("a playing one pauses", playing.isPlaybackPaused());
        })

        .step("ring buffer: a particle cut past twice the cap dies like any other", ctx -> {
            var sim = new UnityParticlesFixesScenario.Sim(ctx);
            var host = new ParticleEmitter();
            host.setName("ring host");
            host.config.setLooping(true);
            host.config.setStartLifetime(NumberFunction.constant(1000));
            host.config.setMaxParticles(2);
            host.config.setRingBufferMode(ParticleConfig.RingBufferMode.LoopUntilReplaced);
            host.config.emission.setEmissionRate(NumberFunction.constant(1));
            var template = new ParticleEmitter();
            template.setName("death template");
            template.config.setDuration(5);
            var death = birth(template);
            death.setEvent(SubEmittersSetting.Event.Death);
            host.config.subEmitters.setEnable(true);
            host.config.subEmitters.getEmitters().add(death);
            sim.start(host, template);
            try {
                Set<TileParticle> seen = Collections.newSetFromMap(new IdentityHashMap<>());
                for (int i = 0; i < 12; i++) {
                    sim.tick(1);
                    seen.addAll(UnityParticlesFixesScenario.tiles(host));
                }
                host.config.emission.setEmissionRate(NumberFunction.constant(0));
                sim.tick(2);
                var left = UnityParticlesFixesScenario.tiles(host);
                var cut = seen.stream().filter(tile -> !left.contains(tile)).toList();
                long removed = cut.stream().filter(TileParticle::isRemoved).count();
                ctx.check("never more than twice the cap", left.size() <= 4, "<= 4", left.size());
                ctx.check("particles were cut", cut.size() >= 5, ">= 5", cut.size());
                ctx.check("each cut particle is removed", removed == cut.size(), cut.size(), removed);
                int deaths = host.getSpawnedRuntimes().size();
                ctx.check("each fired its Death sub-emitter", deaths == cut.size(), cut.size(), deaths);
            } finally {
                sim.stop();
            }
        })

        .step("prewarm: deaths during the warm-up spawn nothing, births of the survivors still do", ctx -> {
            var sim = new UnityParticlesFixesScenario.Sim(ctx);
            var host = new ParticleEmitter();
            host.setName("prewarmed host");
            host.config.setLooping(true);
            host.config.setDuration(100);
            host.config.setPrewarm(40);
            host.config.setStartLifetime(NumberFunction.constant(5));
            host.config.emission.setEmissionRate(NumberFunction.constant(2));
            var onBirth = new ParticleEmitter();
            onBirth.setName("birth template");
            onBirth.config.setDuration(5);
            var onDeath = new ParticleEmitter();
            onDeath.setName("death template");
            onDeath.config.setDuration(5);
            var death = birth(onDeath);
            death.setEvent(SubEmittersSetting.Event.Death);
            host.config.subEmitters.setEnable(true);
            host.config.subEmitters.getEmitters().addAll(List.of(birth(onBirth), death));
            sim.start(host, onBirth, onDeath);
            try {
                sim.tick(1);
                int alive = UnityParticlesFixesScenario.tiles(host).size();
                long births = host.getSpawnedRuntimes().stream().filter(copy -> copy.objects.containsKey(onBirth.id())).count();
                long deaths = host.getSpawnedRuntimes().stream().filter(copy -> copy.objects.containsKey(onDeath.id())).count();
                ctx.check("the warm-up left particles alive", alive >= 8, ">= 8", alive);
                ctx.check("no burst of the warm-up's deaths on the first frame", deaths <= 6, "<= 6 (about 70 died)", deaths);
                ctx.check("the particles alive started their birth sub-emitters", births >= alive - 2 && births <= alive + 2,
                        alive, births);
            } finally {
                sim.stop();
            }
        })

        .step("sub-emitter: a copy collides with the colliders of the effect it was copied from", ctx -> {
            var host = new ParticleEmitter();
            host.setName("dropping host");
            host.config.setLooping(false);
            // still playing at the check: a host that ends lets go of the copies it started
            host.config.setDuration(200);
            host.config.setStartLifetime(NumberFunction.constant(200));
            host.config.setStartSpeed(NumberFunction.constant(0));
            host.config.shape.setShape(new Dot());
            host.config.emission.setEmissionRate(NumberFunction.constant(0));
            var burst = new EmissionSetting.Burst();
            burst.time = 0;
            burst.cycles = 1;
            burst.setCount(NumberFunction.constant(1));
            host.config.emission.getBursts().add(burst);
            var template = new ParticleEmitter();
            template.setName("falling template");
            template.config.setLooping(false);
            template.config.setDuration(20);
            template.config.setSimulationSpace(ParticleConfig.Space.World);
            template.config.setStartLifetime(NumberFunction.constant(200));
            template.config.setStartSize(new NumberFunction3(0.2f, 0.2f, 0.2f));
            template.config.setStartSpeed(NumberFunction.constant(0));
            template.config.shape.setShape(new Box());
            template.config.shape.setScale(new NumberFunction3(1, 0, 1));
            template.config.emission.setEmissionRate(NumberFunction.constant(0));
            var drop = new EmissionSetting.Burst();
            drop.time = 0;
            drop.cycles = 1;
            drop.setCount(NumberFunction.constant(20));
            template.config.emission.getBursts().add(drop);
            template.config.physics.setEnable(true);
            template.config.setGravityModifier(NumberFunction.constant(1));
            host.config.subEmitters.setEnable(true);
            host.config.subEmitters.getEmitters().add(birth(template));
            var plane = new ColliderObject();
            plane.setName("host plane");
            plane.config.setShape(ColliderConfig.Shape.Plane);
            plane.transform().localPosition(new Vector3f(0, -1, 0));
            var fx = new FX();
            fx.getFxData().objects().addAll(List.of(host, template, plane));
            ctx.put("dropExecutor", start(ctx, fx));
        })
        .ticks(40)
        .step("...and comes to rest on it", ctx -> {
            BlockEffectExecutor executor = ctx.get("dropExecutor");
            var runtime = executor.getRuntime();
            var host = (ParticleEmitter) runtime.findObject("dropping host");
            var template = runtime.findObject("falling template");
            float planeY = runtime.findObject("host plane").transform().position().y;
            var fallen = new ArrayList<TileParticle>();
            for (var copy : host.getSpawnedRuntimes()) {
                if (copy.objects.get(template.id()) instanceof ParticleEmitter emitter) {
                    fallen.addAll(UnityParticlesFixesScenario.tiles(emitter));
                }
            }
            long through = fallen.stream().filter(tile -> tile.getWorldPos(1f).y < planeY - 1e-3f).count();
            ctx.check("the copy's particles fell", fallen.size() == 20, 20, fallen.size());
            ctx.check("none went through the host's plane", through == 0, 0, through + " below " + planeY);
            runtime.destroy(true);
        });
    }

    private static ParticleEmitter seeded() {
        var emitter = new ParticleEmitter();
        emitter.config.setAutoRandomSeed(false);
        emitter.config.setRandomSeed(42L);
        emitter.config.emission.setEmissionRate(NumberFunction.constant(0));
        emitter.reset();
        emitter.emit(2);
        emitter.tick();
        return emitter;
    }

    /** Twenty still particles in a sphere under noise of position 0.5, size 0.3 and rotation 90. */
    private static ParticleEmitter noisy(boolean legacy) {
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setStartLifetime(NumberFunction.constant(100));
        config.setStartSpeed(NumberFunction.constant(0));
        config.setStartSize(new NumberFunction3(1f, 1f, 1f));
        config.setGravityModifier(NumberFunction.constant(0));
        config.shape.setShape(new Sphere());
        config.emission.setEmissionRate(NumberFunction.constant(0));
        var noise = config.noise;
        noise.setEnable(true);
        noise.setLegacy(legacy);
        noise.setPosition(new NumberFunction3(0.5f, 0.5f, 0.5f));
        noise.setSize(NumberFunction.constant(0.3f));
        noise.setRotation(NumberFunction.constant(90));
        emitter.reset();
        emitter.emit(20);
        return emitter;
    }

    private static ParticleEmitter birthHost(String name) {
        var host = new ParticleEmitter();
        host.setName(name);
        host.config.setLooping(true);
        host.config.setStartLifetime(NumberFunction.constant(200));
        host.config.emission.setEmissionRate(NumberFunction.constant(1));
        host.config.subEmitters.setEnable(true);
        return host;
    }

    private static SubEmittersSetting.Emitter birth(ParticleEmitter template) {
        var entry = new SubEmittersSetting.Emitter();
        entry.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
        entry.setHierarchyTarget(new TransformRef(template.transform()));
        entry.setEvent(SubEmittersSetting.Event.Birth);
        return entry;
    }

    private static BlockEffectExecutor start(TestContext ctx, FX fx) {
        var player = ctx.requirePlayer();
        var executor = new BlockEffectExecutor(fx, ctx.level(), player.blockPosition().relative(player.getDirection(), 6).above(2));
        executor.setAllowMulti(true);
        executor.start();
        return executor;
    }

    private static CompoundTag firstConfig(CompoundTag fxTag) {
        return fxTag.getCompoundOrEmpty("fxData").getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("config");
    }

    private static ParticleEmitter load(CompoundTag fxTag) {
        var fx = new FX();
        fx.deserializeNBT(Platform.getFrozenRegistry(), fxTag);
        return (ParticleEmitter) fx.getFxData().objects().getFirst();
    }
}
