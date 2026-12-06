package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.TransformRef;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.collision.CollisionEvent;
import com.lowdragmc.photon.client.collision.Contact;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.timeline.AnimationTrack;
import com.lowdragmc.photon.client.fx.timeline.Clip;
import com.lowdragmc.photon.client.fx.timeline.property.ConfigPropertyType;
import com.lowdragmc.photon.client.fx.timeline.property.ConfigValueType;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.collider.ColliderConfig;
import com.lowdragmc.photon.client.gameobject.collider.ColliderObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.AdditionalGPUDataSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.CustomData;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.ForceOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RotationOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.SubEmitterCapacityPool;
import com.lowdragmc.photon.client.gameobject.emitter.data.SubEmittersSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.TriggersSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Sphere;
import com.lowdragmc.photon.client.gameobject.emitter.particle.EmitParams;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailLifetimeMode;
import com.lowdragmc.photon.gui.editor.view.timeline.PhotonTrackTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The review fixes of the Unity-particles port, run on real objects: old saves loaded through the datafix behave as
 * before, and the runtime fixes hold in simulation.
 */
@LDLRegisterClient(name = "unity_particles_fixes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class UnityParticlesFixesScenario implements UIScenario {

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon").requiresWorld(true).scenarioTimeoutMs(240_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("old save: a physics gravity curve still runs over each particle's life and goes with physics", ctx -> {
            var linear = new Curve(0, 1, 0, 1, "lifetime", "gravity",
                    new ECBCurves(0, 0, 1 / 3f, 1 / 3f, 2 / 3f, 2 / 3f, 1, 1));
            var legacy = loadV6GravityEmitter(linear, true);
            ctx.check("the upgrade marks the emitter Legacy", legacy.config.getGravityMode() == ParticleConfig.GravityMode.Legacy,
                    ParticleConfig.GravityMode.Legacy, legacy.config.getGravityMode());
            var unity = loadV6GravityEmitter(linear, true);
            unity.config.setGravityMode(ParticleConfig.GravityMode.Unity);
            float legacyVy = fallLateInEmitter(legacy);
            float unityVy = fallLateInEmitter(unity);
            // particle t runs 0..0.5 over the ten ticks: the old 0.04 blocks/tick² times the mean of the ramp
            float expected = 0f;
            for (int i = 1; i <= 10; i++) expected -= 0.04f * (i / 20f);
            ctx.check("Legacy: a particle born late in the emitter still starts weightless",
                    Math.abs(legacyVy - expected) < 0.25f * Math.abs(expected), expected, legacyVy);
            ctx.check("Unity: the same particle would fall by the emitter's time instead",
                    unityVy < legacyVy * 2f, "< " + legacyVy * 2f, unityVy);

            var noPhysics = loadV6GravityEmitter(linear, true);
            noPhysics.config.physics.setEnable(false);
            float floatingVy = fallLateInEmitter(noPhysics);
            ctx.check("Legacy gravity goes when physics is switched off", floatingVy == 0f, 0f, floatingVy);

            var fromCode = gravityEmitter(true);
            setGravityTheOldWay(fromCode, linear);
            float codeVy = fallLateInEmitter(fromCode);
            ctx.check("the deprecated physics.setGravity falls like the upgraded save", Math.abs(codeVy - legacyVy) < 1e-6f,
                    legacyVy, codeVy);
            float readBack = gravityTheOldWay(fromCode).get(0.75f, () -> 0f).floatValue();
            ctx.check("...and physics.getGravity reads the old units back", Math.abs(readBack - 0.75f) < 1e-4f, 0.75f, readBack);
        })

        .step("old save: disabled modules the timeline switches on keep their legacy modes, even through a save", ctx -> {
            var emitter = new ParticleEmitter();
            emitter.config.rotationOverLifetime.setEnable(false);
            emitter.config.forceOverLifetime.setEnable(false);
            var track = (AnimationTrack) PhotonTrackTypes.ANIMATION.create().targetId(emitter.id());
            for (var path : List.of("rotationOverLifetime.enable", "forceOverLifetime.enable")) {
                var property = new ConfigPropertyType(path, ConfigValueType.BOOL, path).create(emitter);
                property.putKey(0, 0, 1);
                track.properties().add(property);
            }
            var fx = new FX();
            fx.getFxData().objects().add(emitter);
            fx.getFxData().timeline().tracks().add(track);
            var tag = fx.serializeNBT(Platform.getFrozenRegistry());
            var config = firstConfig(tag);
            // what V5 wrote for a module that was off: the switch alone
            config.put("rotationOverLifetime", onlySwitch(false));
            config.put("forceOverLifetime", onlySwitch(false));
            tag.putInt("version", 5);
            var loaded = load(FXHelper.applyVersionFixes(tag));
            ctx.check("rotation stays AbsoluteAngle while off",
                    loaded.config.rotationOverLifetime.getMode() == RotationOverLifetimeSetting.Mode.AbsoluteAngle
                            && !loaded.config.rotationOverLifetime.isEnable(),
                    RotationOverLifetimeSetting.Mode.AbsoluteAngle, loaded.config.rotationOverLifetime.getMode());
            ctx.check("force stays Velocity while off",
                    loaded.config.forceOverLifetime.getMode() == ForceOverLifetimeSetting.Mode.Velocity,
                    ForceOverLifetimeSetting.Mode.Velocity, loaded.config.forceOverLifetime.getMode());
            var saved = new FX();
            saved.getFxData().objects().add(loaded);
            var resaved = load(saved.serializeNBT(Platform.getFrozenRegistry()));
            ctx.check("a save of the disabled modules keeps both modes",
                    resaved.config.rotationOverLifetime.getMode() == RotationOverLifetimeSetting.Mode.AbsoluteAngle
                            && resaved.config.forceOverLifetime.getMode() == ForceOverLifetimeSetting.Mode.Velocity,
                    "AbsoluteAngle / Velocity", resaved.config.rotationOverLifetime.getMode() + " / "
                            + resaved.config.forceOverLifetime.getMode());
        })

        .step("old save: trails, on or off, keep the lifetime each vertex was recorded with", ctx -> {
            var particles = new ParticleEmitter();
            particles.config.trails.setEnable(false);
            var trail = new TrailEmitter();
            var fx = new FX();
            fx.getFxData().objects().addAll(List.of(particles, trail));
            var tag = fx.serializeNBT(Platform.getFrozenRegistry());
            var objects = tag.getCompoundOrEmpty("fxData").getListOrEmpty("fxObjects");
            var particleConfig = objects.getCompoundOrEmpty(0).getCompoundOrEmpty("data").getCompoundOrEmpty("config");
            particleConfig.put("trails", onlySwitch(false));
            objects.getCompoundOrEmpty(1).getCompoundOrEmpty("data").getCompoundOrEmpty("config").remove("lifetimeMode");
            tag.putInt("version", 7);
            var loaded = new FX();
            loaded.deserializeNBT(Platform.getFrozenRegistry(), FXHelper.applyVersionFixes(tag));
            var loadedParticles = (ParticleEmitter) loaded.getFxData().objects().get(0);
            var loadedTrail = (TrailEmitter) loaded.getFxData().objects().get(1);
            ctx.check("a disabled particle trail module comes back Per Vertex",
                    loadedParticles.config.trails.getLifetimeMode() == TrailLifetimeMode.PerVertex,
                    TrailLifetimeMode.PerVertex, loadedParticles.config.trails.getLifetimeMode());
            ctx.check("a Trail emitter comes back Per Vertex", loadedTrail.config.getLifetimeMode() == TrailLifetimeMode.PerVertex,
                    TrailLifetimeMode.PerVertex, loadedTrail.config.getLifetimeMode());
            ctx.check("the particle lifetime mode is left alone",
                    loadedParticles.config.getLifetimeMode() == particles.config.getLifetimeMode(),
                    particles.config.getLifetimeMode(), loadedParticles.config.getLifetimeMode());
            ctx.check("new trails default to Window", new TrailEmitter().config.getLifetimeMode() == TrailLifetimeMode.Window
                    && new ParticleEmitter().config.trails.getLifetimeMode() == TrailLifetimeMode.Window);
        })

        .step("triggers: a trigger sub-emitter needs no trigger action; switching off forgets who was inside", ctx -> {
            var sim = new Sim(ctx);
            var host = triggerEmitter();
            var template = new ParticleEmitter();
            template.setName("template");
            template.config.setDuration(5);
            var collider = sphereCollider(0f);
            host.config.triggers.getColliders().add(new TransformRef(collider.transform()));
            var entry = new SubEmittersSetting.Emitter();
            entry.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
            entry.setHierarchyTarget(new TransformRef(template.transform()));
            entry.setEvent(SubEmittersSetting.Event.TriggerEnter);
            host.config.subEmitters.setEnable(true);
            host.config.subEmitters.getEmitters().add(entry);
            sim.start(host, template, collider);
            try {
                host.emit(EmitParams.create().position(-3f, 0f, 0f).velocity(1f, 0f, 0f));
                sim.tick(6);
                ctx.check("TriggerEnter spawned its sub-emitter with every action Ignore",
                        !host.getSpawnedRuntimes().isEmpty(), ">= 1", host.getSpawnedRuntimes().size());
            } finally {
                sim.stop();
            }

            var watched = new Sim(ctx);
            var mover = triggerEmitter();
            mover.config.triggers.setEnter(TriggersSetting.Action.Callback);
            var wall = sphereCollider(0f);
            mover.config.triggers.getColliders().add(new TransformRef(wall.transform()));
            var enters = new AtomicInteger();
            mover.addTriggerListener((emitter, event) -> {
                if (event.type() == TriggersSetting.EventType.Enter) enters.addAndGet(event.particles().size());
            });
            watched.start(mover, wall);
            try {
                mover.emit(EmitParams.create().position(-6f, 0f, 0f).velocity(1f, 0f, 0f));
                watched.tick(2);
                mover.config.triggers.setEnable(false);
                watched.tick(10); // passes through the sphere unwatched
                mover.config.triggers.setEnable(true);
                watched.tick(2);
                ctx.check("switching triggers back on does not sweep across the gap", enters.get() == 0, 0, enters.get());
            } finally {
                watched.stop();
            }

            var lone = new Sim(ctx);
            var outside = triggerEmitter();
            outside.config.triggers.setOutside(TriggersSetting.Action.Callback);
            var off = sphereCollider(0f);
            outside.config.triggers.getColliders().add(new TransformRef(off.transform()));
            var outsides = new AtomicInteger();
            outside.addTriggerListener((emitter, event) -> {
                if (event.type() == TriggersSetting.EventType.Outside) outsides.addAndGet(event.particles().size());
            });
            lone.start(outside, off);
            try {
                off.setSelfActive(false);
                outside.emit(EmitParams.create().position(5f, 0f, 0f).velocity(0f, 0f, 0f));
                lone.tick(2);
                ctx.check("Outside still fires when no listed collider is active", outsides.get() >= 1, ">= 1", outsides.get());
            } finally {
                lone.stop();
            }
        })

        .step("sub-emitter surface filters apply to trigger contacts", ctx -> {
            var entry = new SubEmittersSetting.Emitter();
            entry.setEvent(SubEmittersSetting.Event.TriggerEnter);
            entry.setSurface(SubEmittersSetting.Surface.Entities);
            var block = new CollisionEvent(CollisionEvent.Type.TRIGGER_ENTER, new Vector3f(), new Vector3f(0, 1, 0),
                    Contact.BLOCK, Blocks.STONE.defaultBlockState(), 0L, 1f);
            var entity = new CollisionEvent(CollisionEvent.Type.TRIGGER_ENTER, new Vector3f(), new Vector3f(0, 1, 0),
                    Contact.ENTITY, null, 0L, 1f);
            ctx.check("an Entities trigger entry ignores a block trigger", !entry.accepts(block), false, entry.accepts(block));
            ctx.check("an Entities trigger entry takes an entity trigger", entry.accepts(entity), true, entry.accepts(entity));
            ctx.check("the Triggers module's volume events carry no contact and pass", entry.accepts(null), true, entry.accepts(null));
        })

        .step("sub-emitter: a target that would copy its own requester is refused", ctx -> {
            var self = new ParticleEmitter();
            self.setName("self");
            var child = new ParticleEmitter();
            child.setName("child");
            child.transform().parent(self.transform());
            var sibling = new ParticleEmitter();
            sibling.setName("sibling");
            var fx = new FX();
            fx.getFxData().objects().addAll(List.of(self, child, sibling));
            var runtime = fx.createInternalRuntime();
            ctx.check("an emitter cannot copy itself", runtime.instantiateSubtree(self.id(), true, self) == null);
            ctx.check("an emitter cannot copy its ancestor", runtime.instantiateSubtree(self.id(), true, child) == null);
            var copy = runtime.instantiateSubtree(sibling.id(), true, self);
            ctx.check("a sibling is copied", copy != null);
            if (copy == null) return;
            var siblingCopy = copy.objects.get(sibling.id());
            ctx.check("the copy keeps the template's id", siblingCopy != null);
            ctx.check("a copy cannot start the chain that made it again",
                    copy.instantiateSubtree(sibling.id(), true, siblingCopy) == null);
            ctx.check("a copy still finds the rest of the effect", copy.getSceneObject(self.id()) == self);
        })

        .step("sub-emitter: templates that only start each other are reported as never playing", ctx -> {
            var a = new ParticleEmitter();
            a.setName("template a");
            var b = new ParticleEmitter();
            b.setName("template b");
            var c = new ParticleEmitter();
            c.setName("started by a playing emitter");
            var starter = new ParticleEmitter();
            starter.setName("starter");
            for (var pair : List.of(List.of(a, b), List.of(b, a), List.of(starter, c))) {
                var entry = new SubEmittersSetting.Emitter();
                entry.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
                entry.setHierarchyTarget(new TransformRef(pair.get(1).transform()));
                pair.get(0).config.subEmitters.setEnable(true);
                pair.get(0).config.subEmitters.getEmitters().add(entry);
            }
            var fx = new FX();
            fx.getFxData().objects().addAll(List.of(a, b, c, starter));
            var executor = new BlockEffectExecutor(fx, ctx.level(), probe(ctx));
            executor.setAllowMulti(true);
            executor.start();
            var idle = executor.getRuntime().getIdleSubEmitterTemplates();
            executor.getRuntime().destroy(true);
            ctx.check("a and b never play, c does", idle.equals(java.util.Set.of(a.id(), b.id())),
                    java.util.Set.of(a.getName(), b.getName()), idle.size() + " idle");
        })

        .step("sub-emitter: looping copies started by a host go with it", ctx -> {
            var host = new ParticleEmitter();
            host.setName("host");
            host.config.setLooping(true);
            host.config.setStartLifetime(NumberFunction.constant(200));
            host.config.emission.setEmissionRate(NumberFunction.constant(1));
            var template = new ParticleEmitter();
            template.setName("looping template");
            template.config.setLooping(true);
            var entry = new SubEmittersSetting.Emitter();
            entry.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
            entry.setHierarchyTarget(new TransformRef(template.transform()));
            entry.setEvent(SubEmittersSetting.Event.Birth);
            host.config.subEmitters.setEnable(true);
            host.config.subEmitters.getEmitters().add(entry);
            var fx = new FX();
            fx.getFxData().objects().addAll(List.of(host, template));
            var executor = new BlockEffectExecutor(fx, ctx.level(), probe(ctx));
            executor.setAllowMulti(true);
            executor.start();
            ctx.put("hostExecutor", executor);
        })
        .ticks(10)
        .step("sub-emitter: ...and are destroyed with it", ctx -> {
            BlockEffectExecutor executor = ctx.get("hostExecutor");
            var runtime = executor.getRuntime();
            ctx.require("the host effect runs", runtime != null);
            var host = runtime.objects.values().stream().filter(o -> "host".equals(o.getName()))
                    .map(ParticleEmitter.class::cast).findFirst().orElseThrow();
            var spawned = new ArrayList<>(host.getSpawnedRuntimes());
            long live = spawned.stream().filter(FXRuntime::isValid).count();
            ctx.check("births started looping copies that are still running", live >= 1, ">= 1", live);
            runtime.destroy(true);
            long alive = spawned.stream().filter(FXRuntime::isValid).count();
            ctx.check("destroying the host destroys every copy it started", alive == 0, 0, alive);
        })

        .step("sub-emitter: copies follow the timeline that animates their template", ctx -> {
            var host = new ParticleEmitter();
            host.setName("animated host");
            host.config.setLooping(true);
            host.config.setStartLifetime(NumberFunction.constant(200));
            host.config.emission.setEmissionRate(NumberFunction.constant(1));
            var template = new ParticleEmitter();
            template.setName("animated template");
            template.config.setLooping(true);
            var entry = new SubEmittersSetting.Emitter();
            entry.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
            entry.setHierarchyTarget(new TransformRef(template.transform()));
            entry.setEvent(SubEmittersSetting.Event.Birth);
            host.config.subEmitters.setEnable(true);
            host.config.subEmitters.getEmitters().add(entry);
            var track = (AnimationTrack) PhotonTrackTypes.ANIMATION.create().targetId(template.id());
            var property = new ConfigPropertyType("renderer.maxParticleSize", ConfigValueType.FLOAT, "renderer.maxParticleSize")
                    .create(template);
            property.putKey(0, 0, 0.2f);
            property.putKey(0, 40, 1f);
            track.properties().add(property);
            var fx = new FX();
            fx.getFxData().objects().addAll(List.of(host, template));
            fx.getFxData().timeline().tracks().add(track);
            var executor = new BlockEffectExecutor(fx, ctx.level(), probe(ctx));
            executor.setAllowMulti(true);
            executor.start();
            ctx.put("animatedExecutor", executor);
        })
        .ticks(25)
        .step("sub-emitter: ...old and new copies alike", ctx -> {
            BlockEffectExecutor executor = ctx.get("animatedExecutor");
            var runtime = executor.getRuntime();
            ctx.require("the animated effect runs", runtime != null);
            var host = (ParticleEmitter) runtime.objects.values().stream()
                    .filter(o -> "animated host".equals(o.getName())).findFirst().orElseThrow();
            var template = (ParticleEmitter) runtime.objects.values().stream()
                    .filter(o -> "animated template".equals(o.getName())).findFirst().orElseThrow();
            float animated = template.runtime().renderer.maxParticleSize.get();
            var copies = host.getSpawnedRuntimes().stream().filter(FXRuntime::isValid)
                    .map(copy -> (ParticleEmitter) copy.objects.get(template.id())).toList();
            ctx.check("the template is part way along its key", animated > 0.55f && animated < 0.95f, "0.55 .. 0.95", animated);
            ctx.check("several copies are playing", copies.size() >= 10, ">= 10", copies.size());
            long behind = copies.stream().filter(copy -> copy.runtime().renderer.maxParticleSize.get() != animated).count();
            ctx.check("every copy, even the first, has the template's animated value", behind == 0, 0, behind);
            runtime.destroy(true);
        })

        .step("sub-emitter: inheritDuration gives a copy its parent particle's lifetime", ctx -> {
            ctx.put("durationExecutor", startDurationHost(ctx, false));
            ctx.put("legacyDurationExecutor", startDurationHost(ctx, true));
        })
        .ticks(3)
        .step("sub-emitter: ...unless an old save never had it reach particle emitters", ctx -> {
            float inherited = durationCopyLifetime(ctx.get("durationExecutor"));
            float legacy = durationCopyLifetime(ctx.get("legacyDurationExecutor"));
            ctx.check("the copy lasts as long as its parent particle", inherited == 30f, 30f, inherited);
            ctx.check("an old save keeps the template's own duration", legacy == 100f, 100f, legacy);
        })

        .step("a control clip plays an emitter that does not play on awake", ctx -> {
            var emitter = new ParticleEmitter();
            emitter.setName("controlled dormant");
            emitter.config.setPlayOnAwake(false);
            emitter.config.setStartLifetime(NumberFunction.constant(100));
            emitter.config.emission.setEmissionRate(NumberFunction.constant(1));
            var control = PhotonTrackTypes.CONTROL.create();
            control.clips().add(new Clip(0, 40, 1).targetId(emitter.id()));
            var fx = new FX();
            fx.getFxData().objects().add(emitter);
            fx.getFxData().timeline().tracks().add(control);
            var executor = new BlockEffectExecutor(fx, ctx.level(), probe(ctx));
            executor.setAllowMulti(true);
            executor.start();
            ctx.put("controlledExecutor", executor);
        })
        .ticks(5)
        .step("...and emits under it", ctx -> {
            BlockEffectExecutor executor = ctx.get("controlledExecutor");
            var emitter = (ParticleEmitter) executor.getRuntime().objects.values().stream()
                    .filter(o -> "controlled dormant".equals(o.getName())).findFirst().orElseThrow();
            int count = emitter.getParticleAmount();
            ctx.check("the clip started it", !emitter.isPlaybackStopped() && count > 0, "> 0 particles", count);
            executor.getRuntime().destroy(true);
        })

        .step("a fixed seed replays the same particles whatever seed a restart passes", ctx -> {
            var emitter = new ParticleEmitter();
            emitter.config.setAutoRandomSeed(false);
            emitter.config.setRandomSeed(42L);
            emitter.config.shape.setShape(new Sphere());
            emitter.config.emission.setEmissionRate(NumberFunction.constant(5));
            var first = restartWithSeed(emitter, 123L);
            var second = restartWithSeed(emitter, 999L);
            ctx.check("the same 15 spawn points", first.equals(second) && first.size() == 15, first, second);
        })

        .step("prewarm on a moving emitter does not replay this tick's motion", ctx -> {
            int warmed = movingDistanceEmitter(20);
            int cold = movingDistanceEmitter(0);
            ctx.check("distance emission counts the path once", warmed == cold, cold, warmed);
        })

        .step("ring buffer: a batch larger than the ring keeps its newest, in one pass", ctx -> {
            var emitter = new ParticleEmitter();
            emitter.config.setRingBufferMode(ParticleConfig.RingBufferMode.PauseUntilReplaced);
            emitter.config.setMaxParticles(10_000);
            emitter.config.setStartLifetime(NumberFunction.constant(1000));
            emitter.config.emission.setEmissionRate(NumberFunction.constant(0));
            emitter.reset();
            emitter.emit(EmitParams.create().position(1f, 0f, 0f), 10_000);
            emitter.tick();
            long start = System.nanoTime();
            emitter.emit(EmitParams.create().position(2f, 0f, 0f), 10_000);
            emitter.tick();
            long ms = (System.nanoTime() - start) / 1_000_000;
            var tiles = UnityParticlesFixesScenario.tiles(emitter);
            boolean allNew = tiles.stream().allMatch(p -> p.getSimPos(1f).x > 1.5f);
            ctx.check("the ring holds the newest 10000", tiles.size() == 10_000 && allNew, 10_000, tiles.size());
            ctx.log("replacing 10000 ring particles took " + ms + " ms");
            ctx.check("replacing a full ring of 10000 is linear (< 1 s)", ms < 1000, "< 1000 ms", ms);
        })

        .step("a dormant emitter and a non-looping ring both let their effect end", ctx -> {
            var dormant = new ParticleEmitter();
            dormant.config.setPlayOnAwake(false);
            ctx.put("dormantExecutor", startAlone(ctx, dormant, 0));

            var ring = new ParticleEmitter();
            ring.config.setLooping(false);
            ring.config.setDuration(10);
            ring.config.setStartLifetime(NumberFunction.constant(30));
            ring.config.setMaxParticles(5);
            ring.config.setRingBufferMode(ParticleConfig.RingBufferMode.PauseUntilReplaced);
            ring.config.emission.setEmissionRate(NumberFunction.constant(1));
            ctx.put("ringExecutor", startAlone(ctx, ring, 2));
        })
        .ticks(60)
        .step("...the effects finished and left the engine", ctx -> {
            BlockEffectExecutor dormant = ctx.get("dormantExecutor");
            BlockEffectExecutor ring = ctx.get("ringExecutor");
            var dormantRuntime = dormant.getRuntime();
            var ringRuntime = ring.getRuntime();
            ctx.check("the dormant effect finished", dormantRuntime == null || dormantRuntime.isFinished() && !dormantRuntime.isValid(),
                    "finished", dormantRuntime == null ? "gone" : "valid=" + dormantRuntime.isValid());
            ctx.check("the non-looping ring effect finished", ringRuntime == null || ringRuntime.isFinished() && !ringRuntime.isValid(),
                    "finished", ringRuntime == null ? "gone" : "valid=" + ringRuntime.isValid());
        })

        .step("limit velocity holds from the first step; a velocity set from code survives reset", ctx -> {
            var limited = new ParticleEmitter();
            limited.config.setSimulationSpace(ParticleConfig.Space.World);
            limited.config.emission.setEmissionRate(NumberFunction.constant(0));
            limited.config.limitVelocity.setEnable(true);
            limited.config.limitVelocity.setLimit(NumberFunction.constant(4f));
            limited.config.limitVelocity.setDampen(1f);
            limited.reset();
            limited.emit(EmitParams.create().position(0f, 0f, 0f).velocity(1f, 0f, 0f));
            float last = 0f;
            var steps = new ArrayList<Float>();
            for (int i = 0; i < 3; i++) {
                limited.tick();
                float x = tiles(limited).getFirst().getSimPos(1f).x;
                steps.add(x - last);
                last = x;
            }
            ctx.check("20 blocks/s limited to 4 moves at most 0.2 a tick, the first tick too",
                    steps.stream().allMatch(step -> step <= 0.2f + 1e-4f) && last > 0.3f, "<= 0.2 each", steps);

            var custom = new ParticleEmitter();
            custom.config.setEmitterVelocityMode(ParticleConfig.EmitterVelocityMode.Custom);
            custom.setCustomEmitterVelocity(0f, 6f, 0f);
            custom.reset();
            custom.tick();
            ctx.check("6 blocks/s set from code is 0.3 a tick after reset", Math.abs(custom.getVelocity().y - 0.3f) < 1e-5f,
                    0.3f, custom.getVelocity().y);
        })

        .step("render passes with different attribute layouts do not batch", ctx -> {
            var one = withCustomStreams(1);
            var oneMore = withCustomStreams(1);
            var two = withCustomStreams(2);
            // emitters only batch when they draw with the same materials
            for (var other : List.of(oneMore, two)) {
                var materials = other.config.renderer.getMaterials();
                materials.clear();
                materials.addAll(one.config.renderer.getMaterials());
            }
            // 1.21 put custom streams into the vertex format, so its render pass had to key on them. 26.1's CPU
            // vertices are one fixed format (PhotonPipelines.PARTICLE_FORMAT) and custom data travels in each job's
            // records, which the drain never merges into a run: what batches is the same render type, without records
            ctx.check("same materials draw with the same render type, so they batch",
                    renderType(one) != null && renderType(one) == renderType(oneMore));
            ctx.check("custom streams are no vertex attributes: one stream and two share it too",
                    renderType(one) == renderType(two));
            int oneTexels = one.config.additionalGPUDataSetting.customDataTexels();
            int twoTexels = two.config.additionalGPUDataSetting.customDataTexels();
            ctx.check("the custom-data records keep one stride whatever the stream count",
                    oneTexels == twoTexels, "equal", oneTexels + " / " + twoTexels);
        })

        .step("custom data channels draw their own randoms; a stream saved before keeps one shared", ctx -> {
            var fresh = new CustomData();
            fresh.setChannelCount(2);
            fresh.getChannels().set(0, new RandomConstant(0, 1));
            fresh.getChannels().set(1, new RandomConstant(0, 1));
            var oldTag = fresh.toNBT();
            oldTag.remove("independentRandom");
            var old = CustomData.fromNBT(oldTag);
            ctx.check("a new stream is independent", fresh.isIndependentRandom());
            ctx.check("a stream saved before the option loads shared", !old.isIndependentRandom());
            ctx.check("...and re-saves without the key", !old.toNBT().contains("independentRandom"));
            ctx.check("a copy keeps the setting", fresh.copy().isIndependentRandom() && !old.copy().isIndependentRandom());

            var freshXY = customXY(fresh);
            var oldXY = customXY(old);
            int n = freshXY.size(), independent = 0, shared = 0, sameX = 0;
            for (int i = 0; i < n; i++) {
                if (freshXY.get(i)[0] != freshXY.get(i)[1]) independent++;
                if (oldXY.get(i)[0] == oldXY.get(i)[1]) shared++;
                if (freshXY.get(i)[0] == oldXY.get(i)[0]) sameX++;
            }
            ctx.check("64 particles each", n == 64 && oldXY.size() == 64, 64, n);
            ctx.check("independent: x and y differ on every particle", independent == n, n, independent);
            ctx.check("shared: x equals y on every particle, as before", shared == n, n, shared);
            ctx.check("x keeps the stream's old random", sameX == n, n, sameX);
        })

        .step("a shared sub-emitter budget is counted once per tick", ctx -> {
            var template = new ParticleEmitter();
            var a = new ParticleEmitter();
            var b = new ParticleEmitter();
            a.setSubEmitterTemplate(template);
            b.setSubEmitterTemplate(template);
            a.emit(5);
            b.emit(3);
            int aSees = SubEmitterCapacityPool.occupiedByOthers(template, a, 7);
            int bSees = SubEmitterCapacityPool.occupiedByOthers(template, b, 7);
            ctx.check("one count serves the whole group: a sees b's 3, b sees a's 5", aSees == 3 && bSees == 5,
                    "3 / 5", aSees + " / " + bSees);
            a.emit(1);
            int taken = SubEmitterCapacityPool.occupiedByOthers(template, b, 7);
            ctx.check("what a copy takes later in the tick counts at once", taken == 6, 6, taken);
            a.reset();
            int sameTick = SubEmitterCapacityPool.occupiedByOthers(template, b, 7);
            ctx.check("within the tick the count holds", sameTick == 6, 6, sameTick);
            int nextTick = SubEmitterCapacityPool.occupiedByOthers(template, b, 8);
            ctx.check("the next tick counts again", nextTick == 0, 0, nextTick);
            a.setSubEmitterTemplate(null);
            b.setSubEmitterTemplate(null);
        });
    }

    // ---- old saves

    private static ParticleEmitter gravityEmitter(boolean physics) {
        var emitter = new ParticleEmitter();
        emitter.config.setDuration(100);
        emitter.config.setLooping(false);
        emitter.config.setStartLifetime(NumberFunction.constant(20));
        emitter.config.emission.setEmissionRate(NumberFunction.constant(0));
        emitter.config.physics.setEnable(physics);
        return emitter;
    }

    @SuppressWarnings("removal")
    private static void setGravityTheOldWay(ParticleEmitter emitter, NumberFunction gravity) {
        emitter.config.physics.setGravity(gravity);
    }

    @SuppressWarnings("removal")
    private static NumberFunction gravityTheOldWay(ParticleEmitter emitter) {
        return emitter.config.physics.getGravity();
    }

    private static ParticleEmitter loadV6GravityEmitter(Curve gravity, boolean physics) {
        var emitter = gravityEmitter(physics);
        emitter.config.setGravityModifier(gravity);
        var fx = new FX();
        fx.getFxData().objects().add(emitter);
        var tag = fx.serializeNBT(Platform.getFrozenRegistry());
        var config = firstConfig(tag);
        // V6 kept gravity on the physics module, in the old units
        var legacyGravity = config.get("gravityModifier").copy();
        config.remove("gravityModifier");
        config.remove("gravityMode");
        config.getCompoundOrEmpty("physics").put("gravity", legacyGravity);
        tag.putInt("version", 6);
        return load(FXHelper.applyVersionFixes(tag));
    }

    /** Vertical velocity of a particle born at 80% of the emitter's duration, ten ticks later. */
    private static float fallLateInEmitter(ParticleEmitter emitter) {
        emitter.reset();
        for (int i = 0; i < 80; i++) emitter.tick();
        emitter.emit(EmitParams.create().position(0f, 0f, 0f).velocity(0f, 0f, 0f));
        for (int i = 0; i < 10; i++) emitter.tick();
        return tiles(emitter).getFirst().getStoredVelocity().y;
    }

    private static CompoundTag firstConfig(CompoundTag fxTag) {
        return fxTag.getCompoundOrEmpty("fxData").getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("config");
    }

    private static CompoundTag onlySwitch(boolean enabled) {
        var tag = new CompoundTag();
        tag.putBoolean("_enable", enabled);
        return tag;
    }

    private static ParticleEmitter load(CompoundTag fxTag) {
        var fx = new FX();
        fx.deserializeNBT(Platform.getFrozenRegistry(), fxTag);
        return (ParticleEmitter) fx.getFxData().objects().getFirst();
    }

    // ---- runtime

    private static List<String> restartWithSeed(ParticleEmitter emitter, long clipSeed) {
        emitter.reset();
        emitter.setRandomSeed(clipSeed);
        for (int i = 0; i < 3; i++) emitter.tick();
        var points = new ArrayList<String>();
        for (var tile : tiles(emitter)) {
            var p = tile.getSimPos(1f);
            points.add("%.5f,%.5f,%.5f".formatted(p.x, p.y, p.z));
        }
        return points;
    }

    /** Particles after moving a block a tick for six ticks, the first three of them a start delay. */
    private static int movingDistanceEmitter(int prewarm) {
        var emitter = new ParticleEmitter();
        emitter.config.setLooping(true);
        emitter.config.setDuration(40);
        emitter.config.setPrewarm(prewarm);
        emitter.config.setStartDelay(NumberFunction.constant(3));
        emitter.config.setStartLifetime(NumberFunction.constant(200));
        emitter.config.setSimulationSpace(ParticleConfig.Space.World);
        emitter.config.emission.setEmissionRate(NumberFunction.constant(0));
        emitter.config.emission.setDistanceRate(NumberFunction.constant(2));
        emitter.config.emission.setDistanceMode(EmissionSetting.DistanceMode.Density);
        emitter.reset();
        for (int i = 0; i < 6; i++) {
            emitter.transform().position(new Vector3f(i, 0, 0));
            emitter.tick();
        }
        return emitter.getParticleAmount();
    }

    /** Stream 0's uploaded x and y for 64 particles of a fixed-seed emitter carrying {@code stream}. */
    private static List<float[]> customXY(CustomData stream) {
        var emitter = new ParticleEmitter();
        emitter.config.setAutoRandomSeed(false);
        emitter.config.setRandomSeed(7L);
        emitter.config.setStartLifetime(NumberFunction.constant(1000));
        emitter.config.emission.setEmissionRate(NumberFunction.constant(0));
        var gpu = emitter.config.additionalGPUDataSetting;
        var streams = new ListTag();
        streams.add(stream.toNBT());
        var tag = new CompoundTag();
        tag.put("custom_data", streams);
        gpu.deserializeAdditionalNBT(tag, Platform.getFrozenRegistry());
        gpu.setEnable(true);
        emitter.reset();
        emitter.emit(EmitParams.create(), 64);
        emitter.tick();
        var out = new ArrayList<float[]>();
        var buffer = FloatBuffer.allocate(AdditionalGPUDataSetting.MAX_CUSTOM_DATA * 4);
        for (var tile : tiles(emitter)) {
            buffer.clear();
            gpu.uploadCustomRecord(tile, buffer, 0);
            out.add(new float[]{buffer.get(0), buffer.get(1)});
        }
        return out;
    }

    @Nullable
    private static net.minecraft.client.renderer.rendertype.RenderType renderType(ParticleEmitter emitter) {
        return emitter.config.renderer.getMaterials().getFirst()
                .getRenderType(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS);
    }

    private static ParticleEmitter withCustomStreams(int count) {
        var emitter = new ParticleEmitter();
        var streams = new ListTag();
        for (int i = 0; i < count; i++) streams.add(new CustomData().toNBT());
        var tag = new CompoundTag();
        tag.put("custom_data", streams);
        emitter.config.additionalGPUDataSetting.deserializeAdditionalNBT(tag, Platform.getFrozenRegistry());
        emitter.config.additionalGPUDataSetting.setEnable(true);
        return emitter;
    }

    private static BlockEffectExecutor startDurationHost(TestContext ctx, boolean legacy) {
        var host = new ParticleEmitter();
        host.setName("duration host");
        host.config.setLooping(true);
        host.config.setStartLifetime(NumberFunction.constant(30));
        host.config.emission.setEmissionRate(NumberFunction.constant(0));
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.setCount(NumberFunction.constant(1));
        host.config.emission.getBursts().add(burst);
        var template = new ParticleEmitter();
        template.setName("duration template");
        template.config.setDuration(100);
        var entry = new SubEmittersSetting.Emitter();
        entry.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
        entry.setHierarchyTarget(new TransformRef(template.transform()));
        entry.setEvent(SubEmittersSetting.Event.Birth);
        entry.setInheritDuration(true);
        entry.setLegacyDuration(legacy);
        host.config.subEmitters.setEnable(true);
        host.config.subEmitters.getEmitters().add(entry);
        var fx = new FX();
        fx.getFxData().objects().addAll(List.of(host, template));
        var executor = new BlockEffectExecutor(fx, ctx.level(), probe(ctx));
        executor.setAllowMulti(true);
        executor.start();
        return executor;
    }

    private static float durationCopyLifetime(BlockEffectExecutor executor) {
        var runtime = executor.getRuntime();
        var host = (ParticleEmitter) runtime.objects.values().stream()
                .filter(o -> "duration host".equals(o.getName())).findFirst().orElseThrow();
        var copy = host.getSpawnedRuntimes().stream().filter(FXRuntime::isValid).findFirst().orElseThrow();
        var emitter = copy.objects.values().stream().filter(ParticleEmitter.class::isInstance)
                .map(ParticleEmitter.class::cast).findFirst().orElseThrow();
        runtime.destroy(true);
        return emitter.getLifetime();
    }

    private static BlockPos probe(TestContext ctx) {
        var player = ctx.requirePlayer();
        return player.blockPosition().relative(player.getDirection(), 6).above(2);
    }

    private static BlockEffectExecutor startAlone(TestContext ctx, ParticleEmitter emitter, int offset) {
        var fx = new FX();
        fx.getFxData().objects().add(emitter);
        var executor = new BlockEffectExecutor(fx, ctx.level(), probe(ctx).east(offset));
        executor.setAllowMulti(true);
        executor.start();
        return executor;
    }

    private static ParticleEmitter triggerEmitter() {
        var emitter = new ParticleEmitter();
        emitter.config.setPlayOnAwake(false);
        emitter.config.setSimulationSpace(ParticleConfig.Space.World);
        emitter.config.setStartLifetime(NumberFunction.constant(200));
        emitter.config.setStartSize(new NumberFunction3(0.2f, 0.2f, 0.2f));
        emitter.config.triggers.setEnable(true);
        emitter.config.triggers.setInside(TriggersSetting.Action.Ignore);
        emitter.config.triggers.setOutside(TriggersSetting.Action.Ignore);
        emitter.config.triggers.setEnter(TriggersSetting.Action.Ignore);
        emitter.config.triggers.setExit(TriggersSetting.Action.Ignore);
        return emitter;
    }

    private static ColliderObject sphereCollider(float x) {
        var collider = new ColliderObject();
        collider.config.setShape(ColliderConfig.Shape.Sphere);
        collider.config.setRadius(1f);
        collider.transform().position(new Vector3f(x, 0, 0));
        return collider;
    }

    static List<TileParticle> tiles(ParticleEmitter emitter) {
        var out = new ArrayList<TileParticle>();
        for (var queue : emitter.getParticles().values()) {
            for (var particle : queue) {
                if (particle instanceof TileParticle tile && tile.isAlive()) out.add(tile);
            }
        }
        return out;
    }

    /** An effect ticked by hand, so a check sees each tick. */
    static final class Sim {
        private final TestContext ctx;
        private FXRuntime runtime;

        Sim(TestContext ctx) {
            this.ctx = ctx;
        }

        void start(IFXObject... objects) {
            var fx = new FX();
            fx.getFxData().objects().addAll(List.of(objects));
            runtime = fx.createInternalRuntime();
            var executor = new CollisionBenchScenario.BenchExecutor(ctx.level(), RandomSource.create(7L));
            for (var object : runtime.objects.values()) {
                object.setEffect(executor);
                object.reset();
                object.setLevel(ctx.level());
            }
        }

        void tick(int ticks) {
            for (int i = 0; i < ticks; i++) {
                for (var object : runtime.objects.values()) {
                    if (object instanceof FXObject fxObject) fxObject.tick();
                }
            }
        }

        void stop() {
            for (var object : runtime.objects.values()) {
                if (object instanceof FXObject fxObject) fxObject.remove(true);
            }
        }
    }
}
