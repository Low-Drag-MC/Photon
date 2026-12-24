package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.client.scene.ParticleManager;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.TransformRef;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.DummyWorld;
import com.lowdragmc.photon.client.FXSceneOptions;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.IEffectExecutor;
import com.lowdragmc.photon.client.gameobject.CameraAnchorObject;
import com.lowdragmc.photon.client.gameobject.EmptyFXObject;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.collider.ColliderConfig;
import com.lowdragmc.photon.client.gameobject.collider.ColliderObject;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.beam.BeamConfig;
import com.lowdragmc.photon.client.gameobject.emitter.beam.BeamEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.AdditionalGPUDataSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.ForceOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.SubEmittersSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.TrailsSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.TriggersSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleAdditionalGPUDataSetting;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailAdditionalGPUDataSetting;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.forcefield.ForceFieldObject;
import com.lowdragmc.photon.client.gameobject.light.FogVolumeObject;
import com.lowdragmc.photon.client.gameobject.light.LightObject;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailLifetimeMode;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailSamplingMode;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.AraTrailParticleRenderer;
import com.lowdragmc.photon.client.gameobject.particle.renderer.BeamParticleRenderer;
import com.lowdragmc.photon.client.gameobject.particle.renderer.CameraMotion;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TileParticleRenderer;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TrailParticleRenderer;
import com.lowdragmc.photon.client.light.DynamicLight;
import com.lowdragmc.photon.client.light.DynamicLightManager;
import com.lowdragmc.photon.client.light.FogProvider;
import com.lowdragmc.photon.client.light.FogVolume;
import com.lowdragmc.photon.client.light.LightProvider;
import com.lowdragmc.photon.client.render.PhotonBakeWork;
import com.lowdragmc.photon.client.render.PhotonParticleRenderTypes;
import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.lowdragmc.photon.client.render.PhotonViewSettings;
import com.lowdragmc.photon.client.render.PhotonWorldRenderState;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Plays an effect deterministically in a {@link DummyWorld} at a given site, moving its root along a fixed path, and
 * records what every renderer path would draw: the CPU vertices, the instanced streams, the jobs its emitters bake, and
 * the dynamic lights and fog volumes it submits. Shared by the far-from-origin precision scenarios.
 */
final class PrecisionHarness {
    static final int TICKS = 60;
    static final int CAPTURE_EVERY = 5;
    static final float[] PARTIAL_TICKS = {0.31f, 0.77f};

    private PrecisionHarness() {
    }

    record Site(String name, double x, double y, double z) {
        Site offset(String name, double dx, double dz) {
            return new Site(name, x + dx, y, z + dz);
        }
    }

    /** An effect to play; {@code internal} builds it with {@link FX#createInternalRuntime()}. */
    record Case(String name, Supplier<FX> fx, boolean internal) {
    }

    /** One named array of floats a frame recorded; ints are stored as their bits. */
    record Stream(String tag, float[] data) {
    }

    record Frame(int tick, float partialTicks, List<Stream> streams) {
    }

    /** A recording; {@code worldNoise}: a World-space emitter sampled a noise field, which depends on where it plays. */
    record Result(List<Frame> frames, boolean worldNoise) {
    }

    // ---- corpus -----------------------------------------------------------------------------------------

    static List<Case> corpus() {
        var cases = new ArrayList<Case>();
        cases.addAll(builtCases());
        var ids = new ArrayList<>(FXHelper.listAllFX());
        ids.sort(Comparator.comparing(Identifier::toString));
        for (var id : ids) {
            cases.add(new Case("fx/" + id, () -> FXHelper.getFX(id), false));
        }
        return cases;
    }

    static List<Case> builtCases() {
        var cases = new ArrayList<Case>();
        cases.add(built("world_slow", () -> {
            var emitter = particles(ParticleConfig.Space.World);
            emitter.config.setStartSpeed(NumberFunction.constant(0.4f));
            return List.of(emitter);
        }));
        cases.add(built("local_hierarchy", () -> {
            var parent = new EmptyFXObject();
            parent.transform().localPosition(new Vector3f(0.7f, 1.1f, -0.4f));
            parent.transform().localRotation(new Quaternionf().rotateXYZ(0.3f, 0.9f, -0.2f));
            var emitter = particles(ParticleConfig.Space.Local);
            emitter.transform().localPosition(new Vector3f(0.25f, -0.3f, 0.6f));
            emitter.transform().parent(parent.transform(), false);
            return List.of(parent, emitter);
        }));
        cases.add(built("custom_space", () -> {
            var space = new EmptyFXObject();
            space.transform().localPosition(new Vector3f(-1.3f, 0.4f, 0.9f));
            space.transform().localRotation(new Quaternionf().rotateY(0.8f));
            var emitter = particles(ParticleConfig.Space.Custom);
            emitter.config.customSpace.setTransformId(space.transform().id());
            return List.of(space, emitter);
        }));
        cases.add(built("collision", () -> {
            var emitter = particles(ParticleConfig.Space.World);
            emitter.config.setStartSpeed(NumberFunction.constant(2f));
            emitter.config.setGravityModifier(NumberFunction.constant(1f));
            emitter.config.physics.setEnable(true);
            emitter.config.physics.setBounceChance(NumberFunction.constant(0.5f));
            return List.of(emitter);
        }));
        cases.add(built("trails_module", () -> {
            var emitter = particles(ParticleConfig.Space.World);
            emitter.config.setStartSpeed(NumberFunction.constant(1.5f));
            emitter.config.forceOverLifetime.setEnable(true);
            emitter.config.forceOverLifetime.setMode(ForceOverLifetimeSetting.Mode.Velocity);
            emitter.config.forceOverLifetime.setForce(new NumberFunction3(2f, 0f, 1f));
            var trails = emitter.config.trails;
            trails.setEnable(true);
            trails.setTrailType(TrailsSetting.TrailType.TRAIL);
            trails.setMode(TrailsSetting.Mode.Particles);
            trails.setRatio(1f);
            trails.setLifetime(NumberFunction.constant(0.5f));
            trails.setLifetimeMode(TrailLifetimeMode.Window);
            return List.of(emitter);
        }));
        cases.add(built("trail_emitter", () -> List.of(new TrailEmitter())));
        cases.add(built("ara_world", () -> List.of(new AraTrailEmitter())));
        cases.add(built("ara_local", () -> {
            var ara = new AraTrailEmitter();
            ara.config.space = AraTrailConfig.TrailSpace.Local;
            ara.transform().localPosition(new Vector3f(0.4f, 0.2f, 0.1f));
            return List.of(ara);
        }));
        cases.add(built("beam", () -> {
            var beam = new BeamEmitter();
            beam.transform().localRotation(new Quaternionf().rotateXYZ(0.4f, 1.1f, 0f));
            return List.of(beam);
        }));
        cases.add(built("camera_anchor", () -> {
            var anchor = new CameraAnchorObject();
            var emitter = particles(ParticleConfig.Space.Local);
            emitter.transform().parent(anchor.transform(), false);
            return List.of(anchor, emitter);
        }));
        return cases;
    }

    /**
     * Built effects for the modules that meet the world: collisions and sub-emitters, colliders and triggers, force
     * fields, lights and fog, ground snap, a raycast beam and colliding Ara trails. Far scenarios only: the compat
     * baselines were taken before these existed.
     */
    static List<Case> featureCases() {
        var cases = new ArrayList<Case>();
        cases.add(built("sub_emitters", () -> {
            var onCollision = burst(ParticleConfig.Space.World, 6);
            var onDeath = burst(ParticleConfig.Space.World, 4);
            var follower = particles(ParticleConfig.Space.Local);
            follower.config.setStartLifetime(NumberFunction.constant(10));
            var parent = particles(ParticleConfig.Space.World);
            parent.config.setStartSpeed(NumberFunction.constant(1.5f));
            parent.config.setStartLifetime(NumberFunction.constant(25));
            parent.config.setGravityModifier(NumberFunction.constant(1f));
            parent.config.physics.setEnable(true);
            parent.config.physics.setBounceChance(NumberFunction.constant(0.5f));
            parent.config.subEmitters.setEnable(true);
            parent.config.subEmitters.getEmitters().add(subEmitter(onCollision, SubEmittersSetting.Event.Collision, false));
            parent.config.subEmitters.getEmitters().add(subEmitter(onDeath, SubEmittersSetting.Event.Death, false));
            parent.config.subEmitters.getEmitters().add(subEmitter(follower, SubEmittersSetting.Event.Birth, true));
            return List.of(parent, onCollision, onDeath, follower);
        }));
        cases.add(built("colliders_triggers", () -> {
            var solid = new ColliderObject();
            solid.config.setShape(ColliderConfig.Shape.Sphere);
            solid.config.setRadius(1.2f);
            solid.transform().localPosition(new Vector3f(1.8f, 0.4f, 0.3f));
            var trigger = new ColliderObject();
            trigger.config.setShape(ColliderConfig.Shape.Sphere);
            trigger.config.setRadius(1.5f);
            trigger.config.setTrigger(true);
            trigger.transform().localPosition(new Vector3f(-1.2f, 0.2f, 1.4f));
            var onEnter = burst(ParticleConfig.Space.World, 3);
            var emitter = particles(ParticleConfig.Space.World);
            emitter.config.setStartSpeed(NumberFunction.constant(1.2f));
            emitter.config.setGravityModifier(NumberFunction.constant(0.5f));
            emitter.config.physics.setEnable(true);
            emitter.config.triggers.setEnable(true);
            emitter.config.triggers.getColliders().add(new TransformRef(trigger.transform()));
            emitter.config.triggers.setEnter(TriggersSetting.Action.Callback);
            emitter.config.subEmitters.setEnable(true);
            emitter.config.subEmitters.getEmitters().add(subEmitter(onEnter, SubEmittersSetting.Event.TriggerEnter, false));
            return List.of(solid, trigger, emitter, onEnter);
        }));
        cases.add(built("force_field", () -> {
            var field = new ForceFieldObject();
            field.config.setEndRange(4);
            field.config.setGravity(NumberFunction.constant(0.6f));
            field.config.setRotationSpeed(NumberFunction.constant(1.5f));
            field.config.setDrag(NumberFunction.constant(0.2f));
            field.transform().localPosition(new Vector3f(1.5f, 0.5f, -0.5f));
            var emitter = particles(ParticleConfig.Space.World);
            emitter.config.externalForces.setEnable(true);
            return List.of(field, emitter);
        }));
        cases.add(built("lights_fog", () -> {
            var light = new LightObject();
            light.config.setLooping(true);
            light.config.setLifetime(40);
            light.config.setRange(NumberFunction.constant(8));
            light.transform().localPosition(new Vector3f(0.5f, 1.5f, 0.25f));
            var fog = new FogVolumeObject();
            fog.config.setDensity(NumberFunction.constant(0.4f));
            fog.transform().localPosition(new Vector3f(-1f, 0.5f, 1f));
            var emitter = particles(ParticleConfig.Space.World);
            emitter.config.lightEmission.setEnable(true);
            emitter.config.lightEmission.setRange(NumberFunction.constant(3));
            return List.of(light, fog, emitter);
        }));
        cases.add(built("trails_unresolved_custom", () -> {
            // a Custom space whose transform is not there falls back to World, and its particles' trails with it
            var emitter = particles(ParticleConfig.Space.Custom);
            emitter.config.customSpace.setTransformId(new UUID(0x5eed, 0x5eed));
            emitter.config.setStartSpeed(NumberFunction.constant(0.6f));
            var trails = emitter.config.trails;
            trails.setEnable(true);
            trails.setTrailType(TrailsSetting.TrailType.TRAIL);
            trails.setMode(TrailsSetting.Mode.Particles);
            trails.setRatio(1f);
            trails.setLifetime(NumberFunction.constant(0.5f));
            return List.of(emitter);
        }));
        cases.add(built("ground_snap", () -> {
            var emitter = particles(ParticleConfig.Space.World);
            emitter.config.setStartSpeed(NumberFunction.constant(0.1f));
            emitter.config.shape.getGroundSnap().setEnable(true);
            emitter.config.shape.getGroundSnap().setOffset(0.05f);
            return List.of(emitter);
        }));
        cases.add(built("beam_raycast", () -> {
            var config = new BeamConfig();
            config.setRaycast(BeamConfig.RaycastMode.BLOCKS);
            var beam = new BeamEmitter(config);
            beam.transform().localPosition(new Vector3f(3, 0.3f, 0.2f));
            beam.transform().localRotation(new Quaternionf().rotationY((float) (-Math.PI / 2)));
            return List.of(beam);
        }));
        cases.add(built("ara_custom_physics", () -> {
            var space = new EmptyFXObject();
            space.transform().localPosition(new Vector3f(0.6f, 0.2f, -0.4f));
            space.transform().localRotation(new Quaternionf().rotationY(0.5f));
            var ara = new AraTrailEmitter();
            ara.config.space = AraTrailConfig.TrailSpace.Custom;
            ara.config.customSpace.setTransformId(space.transform().id());
            ara.config.physicsSetting.setEnable(true);
            ara.config.physicsSetting.gravity.set(0, -0.6f, 0);
            ara.config.physicsSetting.collideWithBlocks = true;
            ara.config.physicsSetting.collisionBounce = 0.3f;
            return List.of(space, ara);
        }));
        // trails sampling between ticks keep the poses they sampled from
        cases.add(built("trails_frame", () -> {
            var emitter = particles(ParticleConfig.Space.World);
            emitter.config.setStartSpeed(NumberFunction.constant(1.2f));
            var trails = emitter.config.trails;
            trails.setEnable(true);
            trails.setTrailType(TrailsSetting.TrailType.TRAIL);
            trails.setMode(TrailsSetting.Mode.Particles);
            trails.setRatio(1f);
            trails.setLifetime(NumberFunction.constant(0.5f));
            trails.config.setSamplingMode(TrailSamplingMode.Frame);
            return List.of(emitter);
        }));
        cases.add(built("trail_emitter_fixed_rate", () -> {
            var trail = new TrailEmitter();
            trail.config.setSamplingMode(TrailSamplingMode.FixedRate);
            trail.config.setSampleRate(90);
            return List.of(trail);
        }));
        cases.add(built("ara_world_fixed_rate", () -> {
            var ara = new AraTrailEmitter();
            ara.config.samplingMode = TrailSamplingMode.FixedRate;
            ara.config.sampleRate = 90;
            return List.of(ara);
        }));
        cases.add(built("ara_local_frame", () -> {
            var ara = new AraTrailEmitter();
            ara.config.space = AraTrailConfig.TrailSpace.Local;
            ara.config.samplingMode = TrailSamplingMode.Frame;
            ara.transform().localPosition(new Vector3f(0.4f, 0.2f, 0.1f));
            return List.of(ara);
        }));
        cases.add(built("ara_custom_frame", () -> {
            var space = new EmptyFXObject();
            space.transform().localPosition(new Vector3f(0.6f, 0.2f, -0.4f));
            space.transform().localRotation(new Quaternionf().rotationY(0.5f));
            var ara = new AraTrailEmitter();
            ara.config.space = AraTrailConfig.TrailSpace.Custom;
            ara.config.customSpace.setTransformId(space.transform().id());
            ara.config.samplingMode = TrailSamplingMode.Frame;
            return List.of(space, ara);
        }));
        cases.add(built("camera_relative_data", () -> {
            var emitter = particles(ParticleConfig.Space.World);
            emitter.config.renderer.setUseGPUInstance(true);
            var data = emitter.config.additionalGPUDataSetting;
            data.setEnable(true);
            enabledChannels(data).add("addition_gpu_data.camera_relative_position");
            return List.of(emitter);
        }));
        cases.add(built("parallel", () -> {
            var field = new ForceFieldObject();
            field.config.setEndRange(5);
            field.config.setGravity(NumberFunction.constant(0.5f));
            field.config.setRotationSpeed(NumberFunction.constant(1.2f));
            field.transform().localPosition(new Vector3f(1f, 0.6f, -0.8f));
            var world = burst(ParticleConfig.Space.World, 400);
            world.config.setStartLifetime(NumberFunction.constant(30));
            world.config.setStartSpeed(NumberFunction.constant(1.2f));
            world.config.setGravityModifier(NumberFunction.constant(0.4f));
            world.config.externalForces.setEnable(true);
            world.config.noise.setEnable(true);
            var local = burst(ParticleConfig.Space.Local, 400);
            local.config.setStartLifetime(NumberFunction.constant(30));
            local.config.externalForces.setEnable(true);
            local.config.noise.setEnable(true);
            for (var emitter : List.of(world, local)) {
                emitter.config.setParallelUpdate(true);
            }
            return List.of(field, world, local);
        }));
        return cases;
    }

    private static ParticleEmitter burst(ParticleConfig.Space space, int count) {
        var emitter = particles(space);
        emitter.config.setStartLifetime(NumberFunction.constant(12));
        emitter.config.emission.setEmissionRate(NumberFunction.constant(0f));
        var burst = new EmissionSetting.Burst();
        burst.setCount(NumberFunction.constant(count));
        emitter.config.emission.getBursts().add(burst);
        return emitter;
    }

    private static SubEmittersSetting.Emitter subEmitter(IFXObject template, SubEmittersSetting.Event event, boolean follow) {
        var entry = new SubEmittersSetting.Emitter();
        entry.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
        entry.setHierarchyTarget(new TransformRef(template.transform()));
        entry.setEvent(event);
        entry.setEmitProbability(NumberFunction.constant(1f));
        entry.setFollowParent(follow);
        return entry;
    }

    static Case built(String name, Supplier<List<IFXObject>> objects) {
        return new Case("built/" + name, () -> {
            var fx = new FX();
            fx.getFxData().objects().addAll(objects.get());
            return fx;
        }, true);
    }

    @SuppressWarnings("unchecked")
    private static Set<String> enabledChannels(ParticleAdditionalGPUDataSetting setting) {
        try {
            var field = ParticleAdditionalGPUDataSetting.class.getDeclaredField("additionalData");
            field.setAccessible(true);
            return (Set<String>) field.get(setting);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static ParticleEmitter particles(ParticleConfig.Space space) {
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setSimulationSpace(space);
        config.setStartLifetime(NumberFunction.constant(40));
        config.setStartSize(new NumberFunction3(0.15, 0.15, 0.15));
        config.setStartSpeed(NumberFunction.constant(1f));
        config.emission.setEmissionRate(NumberFunction.constant(20f));
        return emitter;
    }

    /**
     * Plays every case once and lets the client run for a few seconds, so meshes, textures and shapes that load in
     * the background are in place before anything is recorded.
     */
    static void warmUp(ScenarioBuilder s) {
        s.step("warm up: preload and play every case once", ctx -> {
            var ids = new ArrayList<>(FXHelper.listAllFX());
            for (var id : ids) {
                try {
                    FXHelper.preloadNow(id);
                } catch (Throwable ignored) {
                }
            }
            for (var c : corpus()) play(c, new Site("warm", 5.31, 64, 3.17), true);
            ctx.put("precisionWarmedAt", System.nanoTime());
        });
        s.timeoutMs(30_000).step("warm up: let background loads finish", ctx -> {
            long since = ctx.<Long>get("precisionWarmedAt");
            if (System.nanoTime() - since < 4_000_000_000L) ctx.repeat("background loads");
        });
        s.step("warm up: play every case again", ctx -> {
            for (var c : corpus()) play(c, new Site("warm", 5.31, 64, 3.17), true);
        });
    }

    // ---- playing --------------------------------------------------------------------------------------

    /** Where the root is at {@code time} ticks, relative to the site: a wandering, turning path. */
    static double[] path(double time) {
        return new double[]{
                1.6 * Math.sin(time * 0.05) + time * 0.13,
                0.35 * Math.sin(time * 0.11),
                1.2 * Math.cos(time * 0.07) - time * 0.08};
    }

    static float yaw(double time) {
        return (float) (time * 0.021);
    }

    /** A seeded executor moving the root once per frame, like an entity-anchored effect. */
    static final class MovingExecutor implements IEffectExecutor {
        final Level level;
        final Site site;
        final RandomSource random;
        final boolean precise;
        IFXObject root;
        double time;
        @Nullable
        Jump jump;

        MovingExecutor(Level level, Site site, long seed, boolean precise) {
            this.level = level;
            this.site = site;
            this.random = RandomSource.create(seed);
            this.precise = precise && SET_WORLD_POSITION != null;
        }

        @Override
        public Level getLevel() {
            return level;
        }

        @Override
        public RandomSource getRandomSource() {
            return random;
        }

        void place(double time) {
            var p = path(time);
            if (jump != null && time >= jump.at()) {
                p[0] += jump.x();
                p[2] += jump.z();
            }
            if (precise) {
                try {
                    SET_WORLD_POSITION.invoke(root, site.x + p[0], site.y + p[1], site.z + p[2]);
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException(e);
                }
            } else {
                root.updatePos(new Vector3f((float) (site.x + p[0]), (float) (site.y + p[1]), (float) (site.z + p[2])));
            }
            root.updateRotation(new Quaternionf().rotationY(yaw(time)));
        }

        @Override
        public void updateFXObjectFrame(IFXObject fxObject, float partialTicks) {
            if (fxObject == root) place(time + partialTicks);
        }
    }

    /** The double-precision placement, once it exists; the harness compiles and runs against older code too. */
    static final Method SET_WORLD_POSITION = optionalMethod(IFXObject.class, "setWorldPosition",
            double.class, double.class, double.class);

    /** The root moved by {@code (x, 0, z)} from tick {@code at} on, like a teleport. */
    record Jump(double at, double x, double z) {
    }

    /** {@link #play(Case, Site, boolean)} with the root jumping, and effects following their origin or keeping it. */
    static Result play(Case c, Site site, boolean precise, Jump jump, boolean followOrigin) {
        var field = optionalField(FXObject.class, "followOrigin");
        if (field == null) return play(c, site, precise, jump);
        try {
            field.setBoolean(null, followOrigin);
            return play(c, site, precise, jump);
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        } finally {
            try {
                field.setBoolean(null, true);
            } catch (IllegalAccessException ignored) {
            }
        }
    }

    /** Handed each tick and the playing runtime once the tick's frames are drawn. */
    static volatile BiConsumer<Integer, FXRuntime> afterFrames;

    static Result play(Case c, Site site, boolean precise) {
        return play(c, site, precise, null);
    }

    private static Result play(Case c, Site site, boolean precise, @Nullable Jump jump) {
        var world = new DummyWorld();
        floor(world, site);
        if (jump != null) floor(world, new Site(site.name(), site.x + jump.x(), site.y, site.z + jump.z()));
        var manager = scene(world);
        var executor = new MovingExecutor(world, site, c.name().hashCode() * 31L + 7, precise);
        executor.jump = jump;
        var frames = new ArrayList<Frame>();
        FX fx;
        try {
            fx = c.fx().get();
        } catch (Throwable e) {
            frames.add(new Frame(0, 0, List.of(new Stream("load-error:" + e.getClass().getName(), new float[0]))));
            return new Result(frames, false);
        }
        if (fx == null) {
            frames.add(new Frame(0, 0, List.of(new Stream("load-null", new float[0]))));
            return new Result(frames, false);
        }
        boolean[] worldNoise = {false};
        var runtime = c.internal() ? fx.createInternalRuntime() : fx.createRuntime();
        executor.root = runtime.root;
        executor.place(0);
        runtime.emit(executor);

        var camera = new Camera();
        try {
            int frameIndex = 0;
            for (int tick = 1; tick <= TICKS; tick++) {
                executor.time = tick;
                manager.tick();
                if (tick == 1 && rootTicksLast) moveToEnd(manager, runtime.root);
                if (c.name().equals(System.getenv("PHOTON_PRECISION_DUMP"))) census(manager, tick, site);
                for (float pt : PARTIAL_TICKS) {
                    boolean capture = tick % CAPTURE_EVERY == 0;
                    var streams = frame(manager, camera, executor, site, tick, pt, frameIndex++, capture, worldNoise);
                    if (capture) frames.add(new Frame(tick, pt, streams));
                }
                var inspect = afterFrames;
                if (inspect != null) inspect.accept(tick, runtime);
            }
        } finally {
            runtime.destroy(true);
            manager.clear();
        }
        return new Result(frames, worldNoise[0]);
    }

    /** A playing scene for {@code world}; LDLib2's manager only builds its engine once it has a ClientLevel. */
    static PhotonParticleManager scene(DummyWorld world) {
        var manager = new PhotonParticleManager(FXSceneOptions.DEFAULT);
        manager.play();
        world.setParticleManager(manager);
        manager.setLevel(DummyWorld.ClientSupport.asClientWorld(world));
        return manager;
    }

    /** Set to have every {@link #play} tick the root after the objects of its effect. */
    static volatile boolean rootTicksLast;

    private static Collection<FXObject> liveObjects(PhotonParticleManager manager) {
        ParticleEngine engine = getField(manager, ParticleManager.class, "engine");
        Map<?, ParticleGroup<?>> groups = getField(engine, ParticleEngine.class, "particles");
        var group = groups.get(PhotonParticleRenderTypes.FX);
        return group == null ? List.of() : getField(group, ParticleGroup.class, "particles");
    }

    private static void moveToEnd(PhotonParticleManager manager, IFXObject object) {
        var live = liveObjects(manager);
        if (object instanceof FXObject fxObject && live.remove(fxObject)) live.add(fxObject);
    }

    static final StringBuilder CENSUS = new StringBuilder();

    private static void census(PhotonParticleManager manager, int tick, Site site) {
        CENSUS.append("tick ").append(tick).append(' ').append(site.name()).append('\n');
        for (var object : liveObjects(manager)) {
            CENSUS.append("  ").append(object.getName()).append(' ').append(object.getClass().getSimpleName());
            if (object instanceof IParticleEmitter emitter) CENSUS.append(" n=").append(emitter.getParticleAmount());
            var p = object.transform().position();
            CENSUS.append(" pos=").append(p.x).append(',').append(p.y).append(',').append(p.z)
                    .append(" alive=").append(object.isAlive()).append('\n');
        }
    }

    private static void floor(DummyWorld world, Site site) {
        int cx = (int) Math.floor(site.x), cy = (int) Math.floor(site.y) - 3, cz = (int) Math.floor(site.z);
        var stone = Blocks.STONE.defaultBlockState();
        var pos = new BlockPos.MutableBlockPos();
        for (int dx = -20; dx <= 28; dx++) {
            for (int dz = -28; dz <= 20; dz++) {
                world.setBlock(pos.set(cx + dx, cy, cz + dz), stone, 3);
            }
        }
        // a wall to run into
        for (int dy = 1; dy <= 4; dy++) {
            for (int dz = -6; dz <= 6; dz++) {
                world.setBlock(pos.set(cx + 5, cy + dy, cz + dz), stone, 3);
            }
        }
    }

    private static List<Stream> frame(PhotonParticleManager manager, Camera camera,
                                      MovingExecutor executor, Site site, int tick, float pt, int frameIndex,
                                      boolean capture, boolean[] worldNoise) {
        CameraMotion.beginFrame();
        setStatic(CameraMotion.class, "frameTime", frameIndex * 16_000_000L);
        double time = tick + pt;
        var p = path(time);
        // a jump takes the player along, as a teleport does
        var jump = executor.jump;
        if (jump != null && time >= jump.at()) {
            p[0] += jump.x();
            p[2] += jump.z();
        }
        setCamera(camera, site.x + p[0] - 2.6, site.y + p[1] + 1.7, site.z + p[2] - 5.3,
                (float) (20 + time * 0.9), 14f);
        executor.time = tick;
        // as PhotonParticleGroup extracts a frame: every object is driven, then the visible emitters draw
        var objects = new ArrayList<>(liveObjects(manager));
        for (var object : objects) {
            object.extractFrame(camera, pt);
            if (object instanceof ParticleEmitter emitter && emitter.config.noise.isEnable()
                    && emitter.config.getSimulationSpace() == ParticleConfig.Space.World) {
                worldNoise[0] = true;
            }
        }
        var streams = new ArrayList<Stream>();
        if (!capture) return streams;
        RuntimeValue.advance(); // as a bake begins
        var shared = sharedJobs(objects, camera, pt);
        int next = 0;
        int index = 0;
        for (var object : objects) {
            if (!(object instanceof Emitter emitter) || !emitter.isVisible()) continue;
            var tag = index++ + ":" + emitter.getClass().getSimpleName();
            var jobs = jobs(tag, emitter, camera, pt);
            for (var job : jobs) {
                var data = next < shared.size() ? shared.get(next++).data() : new float[0];
                if (!sameBits(job.data(), data)) throw new IllegalStateException("the workers baked " + job.tag() + " differently");
            }
            streams.addAll(jobs);
            int g = 0;
            for (var group : groups(emitter)) {
                streams.add(cpu(tag + "/" + g, group, camera, pt));
                streams.addAll(instanced(tag + "/" + g++, group, camera, pt));
            }
        }
        streams.add(lights(executor.level, site, pt));
        streams.add(fogs(executor.level, site, pt));
        return streams;
    }

    // ---- capture ----------------------------------------------------------------------------------------

    private static final Method BAKE_BATCHES = method(Emitter.class, "bakeBatches",
            PhotonViewSettings.class, List.class, Camera.class, float.class);
    private static final Method CHANNEL_MASK = method(Emitter.class, "materialChannelMask", List.class);

    private static final Method DRAIN = method(PhotonBakeWork.Sink.class, "drainInto", List.class, boolean.class);

    /** What the emitter really bakes: each job's kind and, by it, its CPU vertex positions or its offset and instance records. */
    private static List<Stream> jobs(String tag, Emitter emitter, Camera camera, float pt) {
        var jobs = new ArrayList<PhotonWorldRenderState.DrawJob>();
        try {
            BAKE_BATCHES.invoke(emitter, PhotonViewSettings.DEFAULT, jobs, camera, pt);
        } catch (Throwable e) {
            return List.of(new Stream("job-error:" + tag + ":" + rootCause(e), new float[0]));
        }
        return streams(tag, jobs);
    }

    /** The jobs of every emitter baked as a frame bakes them: into one sink, whose deferred part runs on the workers. */
    private static List<Stream> sharedJobs(List<FXObject> objects, Camera camera, float pt) {
        var sink = new PhotonBakeWork.Sink();
        var jobs = new ArrayList<PhotonWorldRenderState.DrawJob>();
        try {
            for (var object : objects) {
                if (object instanceof Emitter emitter && emitter.isVisible()) {
                    BAKE_BATCHES.invoke(emitter, PhotonViewSettings.DEFAULT, sink, camera, pt);
                }
            }
            DRAIN.invoke(sink, jobs, true);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
        return streams("shared", jobs);
    }

    private static boolean sameBits(float[] a, float[] b) {
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            if (Float.floatToRawIntBits(a[i]) != Float.floatToRawIntBits(b[i])) return false;
        }
        return true;
    }

    private static List<Stream> streams(String tag, List<PhotonWorldRenderState.DrawJob> jobs) {
        var streams = new ArrayList<Stream>();
        // the jobs of one group share its mesh
        var meshes = new IdentityHashMap<MeshData, float[]>();
        for (int i = 0; i < jobs.size(); i++) {
            switch (jobs.get(i)) {
                case PhotonWorldRenderState.InstancedJob job -> {
                    var geometry = job.geometry();
                    int stride = job.geometryKey().layout().strideFloats();
                    var data = new float[3 + geometry.instanceCount() * stride];
                    data[0] = job.positionOffset().x;
                    data[1] = job.positionOffset().y;
                    data[2] = job.positionOffset().z;
                    var records = geometry.instances().duplicate().order(ByteOrder.nativeOrder()).asFloatBuffer();
                    records.get(geometry.instanceFirst() * stride, data, 3, data.length - 3);
                    streams.add(new Stream("job-inst:" + tag + "/" + i + ":" + job.geometryKey().variant(), data));
                }
                case PhotonWorldRenderState.Job job -> streams.add(new Stream("job-cpu:" + tag + "/" + i,
                        meshes.computeIfAbsent(job.mesh(), PrecisionHarness::positions)));
            }
        }
        for (var job : jobs) {
            if (job instanceof PhotonWorldRenderState.Job cpu) {
                cpu.mesh().close();
                cpu.buffer().close();
            }
        }
        return streams;
    }

    private static float[] positions(MeshData mesh) {
        var state = mesh.drawState();
        var bytes = mesh.vertexBuffer();
        int stride = PhotonPipelines.PARTICLE_FORMAT.getVertexSize();
        var positions = new float[state.vertexCount() * 3];
        for (int v = 0; v < positions.length; v++) {
            positions[v] = bytes.getFloat(bytes.position() + v / 3 * stride + v % 3 * Float.BYTES);
        }
        return positions;
    }

    /** Particles one renderer draws together, both ways: the emitter's own, or the trails embedded in a particle emitter. */
    private record Group(Object renderer, Collection<IParticle> particles, RendererSetting.Runtime runtime,
                         AdditionalGPUDataSetting setting, PhotonPipelines.InstancedVariant variant) {
    }

    // jobs() has run: the emitter made the renderers it draws with
    private static List<Group> groups(Emitter emitter) {
        var groups = new ArrayList<Group>();
        switch (emitter) {
            case ParticleEmitter owner -> {
                TileParticleRenderer tiles = getField(owner, ParticleEmitter.class, "extractRenderer");
                TrailParticleRenderer trails = getField(owner, ParticleEmitter.class, "trailExtractRenderer");
                AraTrailParticleRenderer aras = getField(owner, ParticleEmitter.class, "araTrailExtractRenderer");
                var setting = owner.config.trails;
                for (var queue : owner.getParticles().values()) {
                    var head = queue.peek();
                    if (head instanceof TileParticle && tiles != null) {
                        groups.add(new Group(tiles, queue, owner.rendererRuntime(), owner.config.additionalGPUDataSetting,
                                PhotonPipelines.InstancedVariant.TILE));
                    } else if (head instanceof TrailParticle && trails != null) {
                        groups.add(new Group(trails, queue, setting.config.defaultRenderRuntime,
                                setting.config.additionalGPUDataSetting, PhotonPipelines.InstancedVariant.TRAIL));
                    } else if (head instanceof AraTrailParticle && aras != null) {
                        groups.add(ara(aras, queue, setting.araConfig, setting.araConfig.defaultRenderRuntime));
                    }
                }
            }
            case BeamEmitter beam -> {
                BeamParticleRenderer renderer = getField(beam, BeamEmitter.class, "extractRenderer");
                if (renderer != null) groups.add(new Group(renderer, List.of(beamParticle(beam)),
                        beam.rendererRuntime(), beamConfig(beam).additionalGPUDataSetting, PhotonPipelines.InstancedVariant.BEAM));
            }
            case TrailEmitter trail -> {
                TrailParticleRenderer renderer = getField(trail, TrailEmitter.class, "extractRenderer");
                IParticle particle = getField(trail, TrailEmitter.class, "trailParticle");
                if (renderer != null) groups.add(new Group(renderer, List.of(particle), trail.rendererRuntime(),
                        trail.config.additionalGPUDataSetting, PhotonPipelines.InstancedVariant.TRAIL));
            }
            case AraTrailEmitter ara -> {
                AraTrailParticleRenderer renderer = getField(ara, AraTrailEmitter.class, "extractRenderer");
                IParticle particle = getField(ara, AraTrailEmitter.class, "trailParticle");
                if (renderer != null) groups.add(ara(renderer, List.of(particle), ara.config, ara.rendererRuntime()));
            }
            default -> {
            }
        }
        return groups;
    }

    private static BeamConfig beamConfig(BeamEmitter beam) {
        return getField(beam, BeamEmitter.class, "config");
    }

    private static IParticle beamParticle(BeamEmitter beam) {
        return getField(beam, BeamEmitter.class, "beamParticle");
    }

    private static Group ara(AraTrailParticleRenderer renderer, Collection<IParticle> particles, AraTrailConfig config,
                             RendererSetting.Runtime runtime) {
        return new Group(renderer, particles, runtime, config.additionalGPUDataSetting, config.section.isEnable()
                ? PhotonPipelines.InstancedVariant.ARA_TUBE : PhotonPipelines.InstancedVariant.ARA);
    }

    private static Stream cpu(String tag, Group group, Camera camera, float pt) {
        var capture = new FloatCapture();
        try {
            switch (group.renderer()) {
                case TileParticleRenderer tile -> tile.renderQueue(capture, group.particles(), camera, pt);
                case BeamParticleRenderer beam -> beam.renderQueue(capture, group.particles(), camera, pt);
                case TrailParticleRenderer trail -> trail.renderQueue(capture, group.particles(), camera, pt);
                case AraTrailParticleRenderer ara -> ara.renderQueue(capture, group.particles(), camera, pt);
                default -> throw new IllegalStateException();
            }
        } catch (Throwable e) {
            return new Stream("cpu-error:" + tag + ":" + rootCause(e), new float[0]);
        }
        return new Stream("cpu:" + tag, capture.values.toFloatArray());
    }

    private static final String[] STAGED = {"instances", "points", "data", "custom"};
    private static final FloatBuffer[] STAGING = new FloatBuffer[STAGED.length];

    static {
        for (int i = 0; i < STAGING.length; i++) STAGING[i] = FloatBuffer.allocate(1 << 21);
    }

    /** The streams the instanced bake stages for the group, whether or not it draws instanced. */
    private static List<Stream> instanced(String tag, Group group, Camera camera, float pt) {
        for (var buffer : STAGING) buffer.clear();
        var particles = group.particles();
        var setting = group.setting();
        int count;
        try {
            setting.setMaterialMask((long) CHANNEL_MASK.invoke(null, group.runtime().getMaterials()));
            setting.setCustomDataMaterialUsed(true);
            setting.planAttribs(group.variant().layout.strideFloats());
            FloatBuffer instances = STAGING[0], points = STAGING[1], data = STAGING[2];
            var custom = setting.hasCustomRecord() && group.variant().usesCustomData ? STAGING[3] : null;
            count = switch (group.renderer()) {
                case TileParticleRenderer tile -> tile.fillInstances(particles, camera, pt, instances,
                        group.setting(), data, custom);
                case BeamParticleRenderer beam -> beam.fillInstances(particles, camera, pt, instances, setting, data, custom);
                case TrailParticleRenderer trail -> {
                    TrailParticleRenderer.prepareAll(particles, pt);
                    yield trail.fillInstances(particles, camera, pt, instances, points,
                            (TrailAdditionalGPUDataSetting) setting, data, custom);
                }
                case AraTrailParticleRenderer ara -> {
                    prepareAra(particles, pt);
                    yield ara.fillInstances(particles, camera, pt,
                            group.variant() == PhotonPipelines.InstancedVariant.ARA_TUBE, instances, points, data, custom);
                }
                default -> throw new IllegalStateException();
            };
        } catch (Throwable e) {
            return List.of(new Stream("inst-error:" + tag + ":" + rootCause(e), new float[0]));
        }
        var streams = new ArrayList<Stream>();
        streams.add(new Stream("inst-count:" + tag, new float[]{count}));
        for (int i = 0; i < STAGING.length; i++) {
            if (STAGING[i].position() == 0) continue;
            var staged = new float[STAGING[i].position()];
            STAGING[i].get(0, staged);
            streams.add(new Stream("inst-" + STAGED[i] + ":" + tag, staged));
        }
        return streams;
    }

    private static final Method PREPARE_ARA = optionalMethod(AraTrailParticleRenderer.class, "prepareAll",
            Collection.class, float.class);

    // older code sampled nothing between ticks
    private static void prepareAra(Collection<IParticle> particles, float pt) throws ReflectiveOperationException {
        if (PREPARE_ARA != null) PREPARE_ARA.invoke(null, particles, pt);
    }

    private static Stream lights(Level level, Site site, float pt) {
        var lights = new ArrayList<DynamicLight>();
        for (var provider : providers(level, "providers", LightProvider.class)) {
            provider.submitLights(() -> {
                var light = new DynamicLight();
                lights.add(light);
                return light;
            }, pt);
        }
        var records = new ArrayList<float[]>();
        for (var light : lights) {
            records.add(new float[]{
                    (float) (light.position.x - site.x), (float) (light.position.y - site.y), (float) (light.position.z - site.z),
                    light.color.x, light.color.y, light.color.z, light.intensity, light.range});
        }
        return new Stream("lights", flattenSorted(records));
    }

    private static Stream fogs(Level level, Site site, float pt) {
        var fogs = new ArrayList<FogVolume>();
        for (var provider : providers(level, "fogProviders", FogProvider.class)) {
            provider.submitFog(() -> {
                var fog = new FogVolume();
                fogs.add(fog);
                return fog;
            }, pt);
        }
        var records = new ArrayList<float[]>();
        for (var fog : fogs) {
            records.add(new float[]{
                    (float) (fog.position.x - site.x), (float) (fog.position.y - site.y), (float) (fog.position.z - site.z),
                    fog.axes.m00, fog.axes.m11, fog.axes.m22, fog.density});
        }
        return new Stream("fogs", flattenSorted(records));
    }

    private static float[] flattenSorted(List<float[]> records) {
        records.sort((a, b) -> {
            for (int i = 0; i < Math.min(a.length, b.length); i++) {
                int c = Float.compare(Math.round(a[i] * 64f) / 64f, Math.round(b[i] * 64f) / 64f);
                if (c != 0) return c;
            }
            return Integer.compare(a.length, b.length);
        });
        var out = new FloatArrayList();
        for (var r : records) out.addElements(out.size(), r);
        return out.toFloatArray();
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> providers(Level level, String field, Class<T> type) {
        try {
            var scene = method(DynamicLightManager.class, "scene", Level.class).invoke(null, level);
            var set = (Collection<T>) getField(scene, scene.getClass(), field);
            return new ArrayList<>(set);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    /** Every value a vertex carries, in call order; ints as their float bits. */
    static final class FloatCapture implements VertexConsumer {
        final FloatArrayList values = new FloatArrayList();

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            values.add(x);
            values.add(y);
            values.add(z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            values.add(Float.intBitsToFloat((a << 24) | (r << 16) | (g << 8) | b));
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            values.add(Float.intBitsToFloat(argb));
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            values.add(width);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            values.add(u);
            values.add(v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            values.add(Float.intBitsToFloat(u));
            values.add(Float.intBitsToFloat(v));
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            values.add(Float.intBitsToFloat(u));
            values.add(Float.intBitsToFloat(v));
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            values.add(u);
            values.add(v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            values.add(x);
            values.add(y);
            values.add(z);
            return this;
        }
    }

    // ---- comparing --------------------------------------------------------------------------------------

    static final int SAMPLES = 2048;

    /**
     * A recording small enough to keep: per stream its tag, length, a hash of every value, and up to
     * {@link #SAMPLES} evenly spaced values for tolerance comparisons.
     */
    static byte[] encode(List<Frame> frames) {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeInt(frames.size());
            for (var frame : frames) {
                out.writeInt(frame.tick());
                out.writeFloat(frame.partialTicks());
                out.writeInt(frame.streams().size());
                for (var stream : frame.streams()) {
                    var data = stream.data();
                    out.writeUTF(stream.tag());
                    out.writeInt(data.length);
                    out.writeLong(hash(data));
                    int stride = stride(data.length);
                    for (int i = 0; i < data.length; i += stride) out.writeInt(Float.floatToRawIntBits(data[i]));
                }
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return bytes.toByteArray();
    }

    record Stored(int tick, float partialTicks, List<StoredStream> streams) {
    }

    record StoredStream(String tag, int length, long hash, float[] samples) {
    }

    static List<Stored> decode(byte[] data) {
        var frames = new ArrayList<Stored>();
        try (var in = new DataInputStream(new java.io.ByteArrayInputStream(data))) {
            int count = in.readInt();
            for (int f = 0; f < count; f++) {
                int tick = in.readInt();
                float pt = in.readFloat();
                int streams = in.readInt();
                var list = new ArrayList<StoredStream>(streams);
                for (int s = 0; s < streams; s++) {
                    var tag = in.readUTF();
                    int length = in.readInt();
                    long hash = in.readLong();
                    int stride = stride(length);
                    var samples = new float[(length + stride - 1) / stride];
                    for (int i = 0; i < samples.length; i++) samples[i] = Float.intBitsToFloat(in.readInt());
                    list.add(new StoredStream(tag, length, hash, samples));
                }
                frames.add(new Stored(tick, pt, list));
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return frames;
    }

    private static int stride(int length) {
        return Math.max(1, (length + SAMPLES - 1) / SAMPLES);
    }

    private static long hash(float[] data) {
        long h = 0xcbf29ce484222325L;
        for (float v : data) {
            h ^= Float.floatToRawIntBits(v);
            h *= 0x100000001b3L;
            h ^= h >>> 29;
        }
        return h;
    }

    /**
     * How a recording differs from a stored one: null when every stream hashes the same, or, with a tolerance,
     * when the sampled values agree within it.
     */
    static Diff compareStored(List<Stored> expected, List<Frame> actual, double tolerance) {
        var diff = new Diff();
        if (expected.size() != actual.size()) {
            diff.structure = "frames " + expected.size() + " vs " + actual.size();
            return diff;
        }
        for (int f = 0; f < expected.size(); f++) {
            var a = expected.get(f).streams();
            var b = actual.get(f).streams();
            if (a.size() != b.size()) {
                diff.structure = "frame " + f + ": streams " + a.size() + " vs " + b.size() + " " + tags(a) + " vs "
                        + b.stream().map(Stream::tag).toList();
                return diff;
            }
            for (int s = 0; s < a.size(); s++) {
                var sa = a.get(s);
                var sb = b.get(s);
                if (!sa.tag().equals(sb.tag()) || sa.length() != sb.data().length) {
                    diff.structure = "frame " + f + " stream " + s + ": " + sa.tag() + "[" + sa.length() + "] vs "
                            + sb.tag() + "[" + sb.data().length + "]";
                    return diff;
                }
                if (sa.hash() == hash(sb.data())) continue;
                diff.hashes++;
                int stride = stride(sa.length());
                for (int i = 0, k = 0; i < sa.length(); i += stride, k++) {
                    float x = sa.samples()[k], y = sb.data()[i];
                    if (Float.floatToRawIntBits(x) == Float.floatToRawIntBits(y)) continue;
                    diff.values++;
                    double error = isBits(x) || isBits(y) || !Float.isFinite(x) || !Float.isFinite(y)
                            ? Double.POSITIVE_INFINITY : Math.abs((double) x - y);
                    if (error > diff.max) {
                        diff.max = error;
                        diff.where = "frame " + f + " (tick " + expected.get(f).tick() + " pt "
                                + expected.get(f).partialTicks() + ") " + sa.tag() + " [" + i + "]: " + x + " vs " + y;
                    }
                }
            }
        }
        if (diff.hashes == 0) return null;
        return tolerance > 0 && diff.max <= tolerance ? null : diff;
    }

    private static List<String> tags(List<StoredStream> streams) {
        return streams.stream().map(StoredStream::tag).toList();
    }

    /** How two recordings differ: null when they agree within {@code tolerance} (0 = bit for bit). */
    static Diff compare(List<Frame> expected, List<Frame> actual, double tolerance) {
        return compare(expected, actual, tolerance, tag -> true);
    }

    /** As {@link #compare(List, List, double)}, counting value differences only in streams {@code include} accepts. */
    static Diff compare(List<Frame> expected, List<Frame> actual, double tolerance, Predicate<String> include) {
        return compare(expected, actual, tolerance, include, false);
    }

    /**
     * As {@link #compare(List, List, double, Predicate)}; with {@code packedRounding}, a packed int (a color) whose
     * bytes each moved by at most one counts as rounding, not as a difference.
     */
    static Diff compare(List<Frame> expected, List<Frame> actual, double tolerance, Predicate<String> include,
                        boolean packedRounding) {
        var diff = new Diff();
        if (expected.size() != actual.size()) {
            diff.structure = "frames " + expected.size() + " vs " + actual.size();
            return diff;
        }
        for (int f = 0; f < expected.size(); f++) {
            var a = expected.get(f).streams();
            var b = actual.get(f).streams();
            if (a.size() != b.size()) {
                diff.structure = "frame " + f + ": streams " + a.size() + " vs " + b.size();
                return diff;
            }
            for (int s = 0; s < a.size(); s++) {
                var sa = a.get(s);
                var sb = b.get(s);
                if (!sa.tag().equals(sb.tag()) || sa.data().length != sb.data().length) {
                    diff.structure = "frame " + f + " stream " + s + ": " + sa.tag() + "[" + sa.data().length + "] vs "
                            + sb.tag() + "[" + sb.data().length + "]";
                    return diff;
                }
                if (!include.test(sa.tag())) continue;
                for (int i = 0; i < sa.data().length; i++) {
                    float x = sa.data()[i], y = sb.data()[i];
                    int bx = Float.floatToRawIntBits(x), by = Float.floatToRawIntBits(y);
                    if (bx == by) continue;
                    if (packedRounding && (isPacked(x) && isPacked(y) && byteDistance(bx, by) <= 1
                            || isByteStep(x, y))) {
                        diff.packedRounding++;
                        continue;
                    }
                    diff.values++;
                    double error;
                    if (isBits(x) || isBits(y) || !Float.isFinite(x) || !Float.isFinite(y)) {
                        error = Double.POSITIVE_INFINITY;
                    } else {
                        error = Math.abs((double) x - y);
                    }
                    if (error > diff.max) {
                        diff.max = error;
                        diff.where = "frame " + f + " (tick " + expected.get(f).tick() + " pt " + expected.get(f).partialTicks()
                                + ") " + sa.tag() + " [" + i + "]: " + x + " vs " + y;
                    }
                }
            }
        }
        return diff.structure == null && diff.max <= tolerance ? null : diff;
    }

    /** A non-zero subnormal is an int stored as float bits, never a coordinate. */
    private static boolean isBits(float v) {
        return v != 0 && Math.abs(v) < Float.MIN_NORMAL;
    }

    /** Float bits that can only be a packed int: subnormal, NaN, infinite or beyond any coordinate. */
    private static boolean isPacked(float v) {
        return isBits(v) || !Float.isFinite(v) || Math.abs(v) > 1e30f;
    }

    /** Two colour channels a byte apart, as {@code n / 255} floats. */
    private static boolean isByteStep(float x, float y) {
        double a = x * 255.0, b = y * 255.0;
        return Math.abs(a - Math.rint(a)) < 1e-3 && Math.abs(b - Math.rint(b)) < 1e-3 && Math.abs(Math.rint(a) - Math.rint(b)) == 1;
    }

    private static int byteDistance(int a, int b) {
        int max = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            max = Math.max(max, Math.abs(((a >>> shift) & 0xFF) - ((b >>> shift) & 0xFF)));
        }
        return max;
    }

    static final class Diff {
        String structure;
        int hashes;
        int values;
        int packedRounding;
        double max;
        String where;

        @Override
        public String toString() {
            if (structure != null) return "structure differs: " + structure;
            return (hashes > 0 ? hashes + " streams hash differently, " : "") + values + " values differ, max " + max
                    + " at " + where + (packedRounding > 0 ? ", " + packedRounding + " packed values off by one" : "");
        }
    }

    // ---- reflection -------------------------------------------------------------------------------------

    private static final Method SET_POSITION = method(Camera.class, "setPosition", Vec3.class);
    private static final Method SET_ROTATION = method(Camera.class, "setRotation", float.class, float.class);

    private static void setCamera(Camera camera, double x, double y, double z, float yaw, float pitch) {
        try {
            SET_ROTATION.invoke(camera, yaw, pitch);
            SET_POSITION.invoke(camera, new Vec3(x, y, z));
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    @Nullable
    static Field optionalField(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException e) {
            return null;
        }
    }

    private static Method optionalMethod(Class<?> owner, String name, Class<?>... parameters) {
        try {
            return owner.getMethod(name, parameters);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    private static Method method(Class<?> owner, String name, Class<?>... parameters) {
        try {
            var method = owner.getDeclaredMethod(name, parameters);
            method.setAccessible(true);
            return method;
        } catch (NoSuchMethodException e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T getField(Object owner, Class<?> type, String name) {
        try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return (T) field.get(owner);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    private static void setStatic(Class<?> type, String name, long value) {
        try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            field.setLong(null, value);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    private static String rootCause(Throwable e) {
        while (e.getCause() != null) e = e.getCause();
        return e.getClass().getSimpleName();
    }
}
