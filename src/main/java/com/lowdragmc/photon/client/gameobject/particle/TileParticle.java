package com.lowdragmc.photon.client.gameobject.particle;

import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRColorFunction;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.collision.Contact;
import com.lowdragmc.photon.client.collision.ContactMemory;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.emitter.data.CustomSpace;
import com.lowdragmc.photon.client.gameobject.emitter.data.ForceOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RotationBySpeedSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RotationOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.ValueSpace;
import com.lowdragmc.photon.client.gameobject.emitter.data.InheritVelocitySetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.SubEmittersSetting;
import com.lowdragmc.photon.client.gameobject.emitter.particle.EmitParams;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRuntime;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import org.joml.*;

import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;
import java.lang.Math;
import java.util.function.Function;

/**
 * Tile particle is the common particle that can be rendered in the game.
 */
@ParametersAreNonnullByDefault
public class TileParticle implements IParticle {
    public static final Direction[] MODEL_SIDES = new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP, Direction.DOWN, null};
    /**
     * Basic data
     */
    /** Position in simulation space, World space stored relative to the effect's FX origin (see {@link #getRawSimPos}). */
    protected float localX, localY, localZ;
    protected float localXo, localYo, localZo;
    /** The frame this particle was born into; {@code null} == identity. @see SpawnFrame */
    @Nullable
    protected SpawnFrame spawnFrame;
    protected float rotationX = 180, rotationY = 180, rotationZ = 180; // rotation
    protected float rotationXo = 180, rotationYo = 180, rotationZo = 180;
    /** Accumulated angular-velocity rotation (radians) in own axes and World/Custom outer axes. */
    protected float accumRotX, accumRotY, accumRotZ;
    protected float accumOuterRotX, accumOuterRotY, accumOuterRotZ;
    protected float accumOuterRotXo, accumOuterRotYo, accumOuterRotZo;
    @Getter
    protected int simStepCount;
    protected float sizeX = 1, sizeY = 1, sizeZ = 1; // size
    protected float sizeXo = 1, sizeYo = 1, sizeZo = 1;
    protected float r = 1, g = 1, b = 1, a = 1; // color
    protected float ro = 1, go = 1, bo = 1, ao = 1;
    protected float velocityX, velocityY, velocityZ; // velocity in simulation space
    protected int light = -1;
    /**
     * Physics
     */
    @Setter @Getter
    protected boolean collided;
    /**
     * Life cycle
     */
    @Setter @Getter
    protected float delay; // fractional ticks: consumed by dt per step, not one whole tick per substep
    @Setter @Getter
    protected float age;
    @Setter @Getter
    protected float lifetime;
    @Setter @Getter
    protected boolean isRemoved;
    protected boolean ringDisplaced;
    protected boolean birthTriggered;

    // runtime
    @Getter
    protected float t;
    /** When a particle that never dies of age ends, set once its emitter winds down; negative until then. */
    protected float endAge = -1;
    @Getter
    protected Vector3f initialSize;
    protected Vector3f initialRotation;
    protected Vector4f initialColor;
    @Nullable
    protected Vector4f shapeColorTint;
    protected boolean isFirstCollision;
    /** Contact state carried between collision steps. */
    protected int contactAxes;
    protected long contactTarget = -1;
    /** The triggers this particle is inside, by contact identity (PhysicsSetting collision triggers). */
    @Nullable
    protected long[] triggers;
    protected int triggerCount;
    /** Standalone TriggersSetting collider indices this particle was inside last step. */
    @Nullable
    protected long[] moduleTriggers;
    protected int moduleTriggerCount;
    /** In FX space. */
    protected float triggerPrevWorldX, triggerPrevWorldY, triggerPrevWorldZ;
    protected boolean triggerPrevValid;
    /**
     * What it is stuck to, as a contact kind (-1: nothing), and where its collision box came to rest: in the world
     * on a block or fluid, from the centre of an entity, in the frame of a collider. For blocks, the surface normal
     * and the box's half extents, to probe for the surface when blocks change.
     */
    protected byte stuckKind = -1;
    protected long stuckKey;
    protected int stuckVersion;
    protected float stuckX, stuckY, stuckZ, stuckNx, stuckNy, stuckNz, stuckHx, stuckHy, stuckHz;
    protected int bounces, impacts;
    /** While {@link #setup} runs, where {@link #setSimPos} takes what the shape writes as it is. */
    private boolean settingUp;
    /** Targets this particle already reported, for per-particle de-duplication; game thread. */
    @Nullable
    private ContactMemory reportedTargets;
    /** Emission order within the emitter; orders deferred spawns deterministically. */
    @Getter
    protected int serial;
    private int spawnSequence;
    @Getter
    protected ParticleConfig config;
    /** The owning emitter's per-instance runtime layer (timeline overrides + moved value behaviour). */
    @Getter
    protected ParticleRuntime runtime;
    @Getter
    protected IParticleEmitter emitter;
    @Getter
    protected final MemRandom memRandom = new MemRandom();
    @Getter
    public RandomSource randomSource;
    private final long randomSeed;
    @Getter
    protected int particleBatchIndex;
    @Getter
    protected int particleBatchCount = 1;

    public TileParticle(IParticleEmitter emitter, ParticleConfig config) {
        this(emitter, config, null);
    }

    public TileParticle(IParticleEmitter emitter, ParticleConfig config, @Nullable EmitParams emitParams) {
        this.emitter = emitter;
        this.config = config;
        this.runtime = emitter instanceof ParticleEmitter pe ? pe.runtime() : new ParticleRuntime(config);
        long seed = emitParams != null && emitParams.randomSeed != null
                ? emitParams.randomSeed
                : emitter.getRandomSource().nextLong();
        this.randomSeed = seed;
        this.randomSource = RandomSource.create(seed);
        setup(emitParams);
    }

    public void setup() {
        setup(null);
    }

    public void setup(@Nullable EmitParams emitParams) {
        settingUp = true;
        try {
            setupParticle(emitParams);
        } finally {
            settingUp = false;
        }
    }

    private void setupParticle(@Nullable EmitParams emitParams) {
        if (emitter instanceof ParticleEmitter particleEmitter) {
            particleBatchIndex = particleEmitter.nextParticleBatchIndex();
            particleBatchCount = particleEmitter.getParticleBatchCount();
            serial = particleEmitter.nextParticleSerial();
        } else {
            particleBatchIndex = 0;
            particleBatchCount = 1;
        }
        var emitterT = emitter.getT();
        var subInherit = emitter instanceof ParticleEmitter pe ? pe.getSubEmitterInheritance() : null;
        // start values come from the runtime layer (timeline override if set, else authored config)
        if (emitParams == null && runtime.getDelayMode() == ParticleConfig.DelayMode.Particle) {
            setDelay(Math.max(0f, runtime.startDelay.get().get(randomSource, emitterT).floatValue()));
        } else {
            setDelay(0f);
        }
        if (emitParams != null && emitParams.startLifetime != null) {
            setLifetime(Math.max(0f, emitParams.startLifetime));
        } else {
            var baseLifetime = runtime.startLifetime.get().get(randomSource, emitterT).floatValue();
            if (runtime.lifetimeByEmitterSpeed.isEnable()) {
                baseLifetime = runtime.lifetimeByEmitterSpeed.getLifetime(this, emitter, baseLifetime);
            } else {
                baseLifetime = Math.max(0f, baseLifetime);
            }
            if (subInherit != null && subInherit.lifetimeSecondsFactor() >= 0f && baseLifetime > 0f) {
                baseLifetime = Math.max(1e-4f, baseLifetime * subInherit.lifetimeSecondsFactor());
            }
            setLifetime(baseLifetime);
        }

        this.shapeColorTint = null;
        boolean bypassShape = emitParams != null && emitParams.position != null
                && !emitParams.applyShapeToPosition && emitParams.velocity != null;
        if (!bypassShape) {
            runtime.shape.setupParticle(this, emitter);
            if (isRemoved) return;
        }
        // the shape wrote emitter-local position/velocity; apply ScalingMode and re-express in simulation space
        var scalingMode = runtime.getScalingMode();
        if (config.getSimulationSpace() == ParticleConfig.Space.Local) {
            if (!bypassShape && scalingMode == ParticleConfig.ScalingMode.Shape) {
                var hScale = emitter.transform().scale();
                setSimPos(localX * hScale.x, localY * hScale.y, localZ * hScale.z, true);
            }
        } else {
            var hierarchyToFx = emitter.fxLocalToWorld();
            var effectiveToFx = emitter instanceof ParticleEmitter particleEmitter
                    ? particleEmitter.getEffectiveEmitterToFx()
                    : hierarchyToFx;
            var posToFx = scalingMode == ParticleConfig.ScalingMode.Local ? effectiveToFx : hierarchyToFx;
            var fxToSim = emitter.getFxToSim();
            if (!bypassShape) {
                var pos = new Vector3f(localX, localY, localZ).mulPosition(posToFx).mulPosition(fxToSim);
                setSimPos(pos, true);
                var vel = fxToSim.transformDirection(effectiveToFx.transformDirection(new Vector3f(velocityX, velocityY, velocityZ)));
                setInternalVelocity(vel);
            }
            // the frame we are born into, shared with every particle emitted at this emitter pose
            this.spawnFrame = emitter instanceof ParticleEmitter particleEmitter
                    ? particleEmitter.currentFxSpawnFrame()
                    : new SpawnFrame(effectiveToFx, emitter.fxWorldToLocal(),
                            fxToSim, emitter.getSimToFx());
        }
        if (emitParams != null && emitParams.position != null) {
            if (emitParams.applyShapeToPosition) {
                setSimPos(localX + emitParams.position.x, localY + emitParams.position.y, localZ + emitParams.position.z, true);
            } else {
                setSimPos(emitParams.position.x, emitParams.position.y, emitParams.position.z, true, true);
            }
        }
        if (emitParams == null || emitParams.position == null || emitParams.applyShapeToPosition) {
            runtime.shape.snapToGround(this, emitter);
            // no ground to stand on, and it should not live without: the emitter drops it
            if (isRemoved) return;
        }
        Vector3f alignDir = null;
        if (!bypassShape && runtime.shape.isAlignToDirection()) {
            var dir = new Vector3f(velocityX, velocityY, velocityZ);
            if (dir.lengthSquared() > 1e-12f && dir.isFinite()) {
                alignDir = dir.normalize();
            }
        }
        if (emitParams != null && emitParams.velocity != null) {
            setInternalVelocity(new Vector3f(emitParams.velocity));
        } else {
            float spd = runtime.startSpeed.get().get(randomSource, emitterT).floatValue();
            if (alignDir != null && spd < 0f) {
                alignDir.negate();
            }
            mulInternalVelocity(spd);
            if (config.getSimulationSpace() != ParticleConfig.Space.Local
                    && runtime.inheritVelocity.isEnable()
                    && runtime.inheritVelocity.getMode() == InheritVelocitySetting.Mode.INITIAL) {
                addInternalVelocity(worldDirToSim(runtime.inheritVelocity.getVelocity(this, emitter)));
            }
        }
        if (emitParams != null && emitParams.startSize3D != null) {
            this.initialSize = new Vector3f(emitParams.startSize3D);
        } else {
            this.initialSize = runtime.startSize.get().get(randomSource, emitterT);
            // non-Local particles are not rendered through the emitter matrix, so bake the emitter's
            // effective spawn-time scale (relative to the simulation space) into the size instead
            if (config.getSimulationSpace() != ParticleConfig.Space.Local) {
                var effectiveScale = emitter instanceof ParticleEmitter particleEmitter
                        ? particleEmitter.getEffectiveEmitterScale()
                        : emitter.transform().scale();
                var simScale = emitter.getSimSpaceScale();
                this.initialSize.mul(
                        Math.abs(simScale.x) > 1e-6f ? effectiveScale.x / simScale.x : 0f,
                        Math.abs(simScale.y) > 1e-6f ? effectiveScale.y / simScale.y : 0f,
                        Math.abs(simScale.z) > 1e-6f ? effectiveScale.z / simScale.z : 0f);
            }
        }
        if (emitParams != null && emitParams.rotation3D != null) {
            this.initialRotation = new Vector3f(emitParams.rotation3D).mul(Mth.TWO_PI / 360f);
        } else {
            this.initialRotation = runtime.startRotation.get().get(randomSource, emitterT).mul(Mth.TWO_PI / 360);
        }
        if (alignDir != null) {
            float alignPitch = (float) -Math.atan2(alignDir.y, Math.hypot(alignDir.x, alignDir.z));
            float alignYaw = (float) Math.atan2(alignDir.x, alignDir.z);
            this.initialRotation.add(alignPitch, alignYaw, 0f);
        }
        var startColor = runtime.startColor.get();
        if (emitParams != null && emitParams.startColorHDR != null) {
            this.initialColor = new Vector4f(emitParams.startColorHDR);
        } else if ((emitParams == null || emitParams.startColor == null) && startColor instanceof HDRColorFunction hdr) {
            this.initialColor = new Vector4f();
            hdr.sampleHDR(emitterT, randomSource::nextFloat, this.initialColor);
        } else {
            int color = emitParams != null && emitParams.startColor != null
                    ? emitParams.startColor
                    : startColor.get(randomSource, emitterT).intValue();
            this.initialColor = new Vector4f(ColorUtils.red(color), ColorUtils.green(color), ColorUtils.blue(color), ColorUtils.alpha(color));
        }
        if (this.shapeColorTint != null) {
            this.initialColor.mul(this.shapeColorTint);
        }
        if (subInherit != null) {
            if (subInherit.color() != null) {
                this.initialColor.mul(subInherit.color());
            }
            if (subInherit.size() != null) {
                this.initialSize.mul(subInherit.size());
            }
            if (subInherit.rotation() != null) {
                this.initialRotation.add(subInherit.rotation());
            }
        }
        setSize(initialSize);
        setRotation(initialRotation);
        setColor(initialColor);
        // origin first (updateLight reads partial 0); no motion here: the first updateTick is the first step
        this.localXo = this.localX;
        this.localYo = this.localY;
        this.localZo = this.localZ;
        updateColor();
        updateSize();
        updateRotation();
        updateLight();
        updateOrigin();

        if (runtime.trails.isEnable() && emitter instanceof ParticleEmitter particleEmitter) {
            runtime.trails.setup(particleEmitter, this);
        }
    }

    public void mulShapeColorTint(float r, float g, float b, float a) {
        if (this.shapeColorTint == null) {
            this.shapeColorTint = new Vector4f(r, g, b, a);
        } else {
            this.shapeColorTint.mul(r, g, b, a);
        }
    }

    /** Shift a newly spawned particle along the emitter's sub-tick movement path in simulation space. */
    public void applySubTickSpawnOffset(float dxSim, float dySim, float dzSim) {
        this.localX += dxSim;
        this.localY += dySim;
        this.localZ += dzSim;
        this.localXo = this.localX;
        this.localYo = this.localY;
        this.localZo = this.localZ;
        if (this.spawnFrame != null) {
            this.spawnFrame = this.spawnFrame.withOriginOffset(dxSim, dySim, dzSim);
        }
        // the ground under where it was really born
        runtime.shape.resnapToGround(this, emitter);
    }

    /** Fire the Birth sub-emitter once when this particle is ready (delay elapsed). */
    public void triggerBirthIfReady() {
        if (!birthTriggered && delay <= 0f) {
            birthTriggered = true;
            if (runtime.subEmitters.isEnable()) {
                runtime.subEmitters.triggerEvent(this, SubEmittersSetting.Event.Birth);
            }
        }
    }

    public boolean isRingDisplaced() {
        return ringDisplaced;
    }

    /**
     * Evict from the ring buffer: {@code killImmediately} snaps to the final visuals and removes it; otherwise
     * ({@code LoopUntilReplaced}) it leaves the loop and plays out to T = 1.
     */
    public void markRingDisplaced(boolean killImmediately) {
        if (this.ringDisplaced && !killImmediately) return;
        this.ringDisplaced = true;
        if (killImmediately && !isRemoved) {
            if (lifetime > 0f) {
                this.t = 1f;
            }
            this.updateColor();
            this.updateSize();
            this.updateRotation();
            this.updateLight();
            setRemoved(true);
            if (runtime.subEmitters.isEnable()) {
                runtime.subEmitters.triggerEvent(this, SubEmittersSetting.Event.Death);
            }
        }
    }

    @Override
    public PhotonFXRenderPass getRenderType() {
        return config.particleRenderType;
    }

    /** A file naming no known mode reads as null: play once. */
    private ParticleLifetime.Mode lifetimeMode() {
        var mode = config.getLifetimeMode();
        return mode == null ? ParticleLifetime.Mode.Once : mode;
    }

    @Override
    public float getT(float partialTicks) {
        if (getLifetime() <= 0) {
            return Mth.clamp(t, 0, 1); // infinite particle: hold current t instead of dividing by zero
        }
        var mode = lifetimeMode();
        if (mode.cyclic()) {
            return ParticleLifetime.t(mode, age + partialTicks, getLifetime(), endAge);
        }
        var ringMode = runtime.getRingBufferMode();
        if (ringMode == ParticleConfig.RingBufferMode.LoopUntilReplaced && !ringDisplaced
                && !(emitter instanceof FXObject obj && obj.hasEnded())) {
            var range = runtime.ringBufferLoopRange.get();
            float loopStart = Math.clamp(range.getMin().floatValue(), 0f, 1f);
            float loopEnd = Math.clamp(range.getMax().floatValue(), loopStart, 1f);
            float startAge = loopStart * lifetime;
            float endAgeLoop = loopEnd * lifetime;
            float span = endAgeLoop - startAge;
            float nextAge = age + partialTicks;
            if (nextAge >= endAgeLoop) {
                nextAge = span > 1e-5f ? startAge + ((nextAge - startAge) % span) : startAge;
            }
            return Mth.clamp(nextAge / lifetime, 0f, 1f);
        }
        return Mth.clamp(t + partialTicks / getLifetime(), 0, 1);
    }

    /**
     * A string key draws from its own seed, so its value does not depend on which key was first asked for: a
     * frame drawn before the particle's first step must not change what a seek replays. Other keys draw in order.
     */
    @Override
    public float getMemRandom(Object object) {
        float value = memRandom.get(object);
        if (!Float.isNaN(value)) return value;
        return memRandom.computeIfAbsent(object, key -> key instanceof String name
                ? (mixSeed(randomSeed, name) >>> 40) * 0x1.0p-24f
                : randomSource.nextFloat());
    }

    @Override
    public float getMemRandom(Object object, Function<RandomSource, Float> randomFunc) {
        float value = memRandom.get(object);
        if (!Float.isNaN(value)) return value;
        return memRandom.computeIfAbsent(object, key -> randomFunc.apply(key instanceof String name
                ? RandomSource.create(mixSeed(randomSeed, name)) : randomSource));
    }

    private static long mixSeed(long seed, String key) {
        long z = seed + key.hashCode() * 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /**
     * Moves the particle to a position in simulation space, which in World space means world coordinates. While
     * the particle is set up, a shape writes its emitter-local position here as it is.
     */
    public void setSimPos(float x, float y, float z, boolean setOrigin) {
        setSimPos(x, y, z, setOrigin, !settingUp);
    }

    private void setSimPos(float x, float y, float z, boolean setOrigin, boolean fromWorld) {
        if (fromWorld && !emitter.isFxOriginZero() && storesFxPositions()) {
            x = (float) (x - emitter.fxOriginX());
            y = (float) (y - emitter.fxOriginY());
            z = (float) (z - emitter.fxOriginZ());
        }
        setRawSimPos(x, y, z, setOrigin);
    }

    public void setSimPos(Vector3f realPos, boolean origin) {
        setSimPos(realPos.x, realPos.y, realPos.z, origin);
    }

    /** {@link #setSimPos} in the stored form: World space relative to the effect's FX origin. */
    public void setRawSimPos(Vector3f position, boolean setOrigin) {
        setRawSimPos(position.x, position.y, position.z, setOrigin);
    }

    /** {@link #setSimPos} in the stored form: World space relative to the effect's FX origin. */
    public void setRawSimPos(float x, float y, float z, boolean setOrigin) {
        this.localX = x;
        this.localY = y;
        this.localZ = z;
        if (setOrigin) {
            this.localXo = x;
            this.localYo = y;
            this.localZo = z;
        }
    }

    public void setInternalVelocity(Vector3f vec) {
        this.velocityX = vec.x;
        this.velocityY = vec.y;
        this.velocityZ = vec.z;
    }

    public void mulInternalVelocity(float mul) {
        this.velocityX *= mul;
        this.velocityY *= mul;
        this.velocityZ *= mul;
    }

    public void addInternalVelocity(Vector3f vec) {
        this.velocityX += vec.x;
        this.velocityY += vec.y;
        this.velocityZ += vec.z;
    }

    public void setRotation(Vector3f rotation) {
        this.rotationX = rotation.x;
        this.rotationY = rotation.y;
        this.rotationZ = rotation.z;
    }

    public void setSize(Vector3f size) {
        this.sizeX = size.x;
        this.sizeY = size.y;
        this.sizeZ = size.z;
    }

    public void mulSize(float size) {
        this.sizeX *= size;
        this.sizeY *= size;
        this.sizeZ *= size;
    }

    public void setColor(Vector4f color) {
        this.r = color.x();
        this.g = color.y();
        this.b = color.z();
        this.a = color.w();
    }

    public void setARGBColor(int color) {
        this.a = ColorUtils.alpha(color);
        this.r = ColorUtils.red(color);
        this.g = ColorUtils.green(color);
        this.b = ColorUtils.blue(color);
    }

    public Vector3f getRealRotation(float partialTicks) {
        return getRealRotation(partialTicks, new Vector3f());
    }

    /** {@link #getRealRotation(float)} written into {@code dest}, for per-frame loops over every particle. */
    public Vector3f getRealRotation(float partialTicks, Vector3f dest) {
        return dest.set(
                Mth.lerp(partialTicks, rotationXo, rotationX),
                Mth.lerp(partialTicks, rotationYo, rotationY),
                Mth.lerp(partialTicks, rotationZo, rotationZ));
    }

    /** Accumulated outer (World/Custom space) angular-velocity rotation in radians, interpolated by {@code partialTicks}. */
    public Vector3f getOuterRotation(float partialTicks) {
        return new Vector3f(
                Mth.lerp(partialTicks, accumOuterRotXo, accumOuterRotX),
                Mth.lerp(partialTicks, accumOuterRotYo, accumOuterRotY),
                Mth.lerp(partialTicks, accumOuterRotZo, accumOuterRotZ));
    }

    @Override
    public void shiftFxSpace(float dx, float dy, float dz) {
        if (storesFxPositions()) {
            localX += dx;
            localY += dy;
            localZ += dz;
            localXo += dx;
            localYo += dy;
            localZo += dz;
            if (spawnFrame != null) spawnFrame = spawnFrame.withOriginOffset(dx, dy, dz);
        }
        if (triggerPrevValid) {
            triggerPrevWorldX += dx;
            triggerPrevWorldY += dy;
            triggerPrevWorldZ += dz;
        }
        // blocks and fluids hold it relative to the origin, entities and colliders in their own frame
        if (stuckKind == Contact.BLOCK || stuckKind == Contact.FLUID) {
            stuckX += dx;
            stuckY += dy;
            stuckZ += dz;
        }
    }

    /**
     * The emitter's frame at spawn in simulation space.
     * @deprecated Photon no longer calls this; use {@link #getFxSpawnFrame}, which stays exact far from the world origin.
     */
    @Deprecated
    @Nullable
    public SpawnFrame getSpawnFrame() {
        if (spawnFrame == null || emitter.isFxOriginZero() || !storesFxPositions()) return spawnFrame;
        return spawnFrame.withOriginOffset((float) emitter.fxOriginX(), (float) emitter.fxOriginY(), (float) emitter.fxOriginZ());
    }

    /** {@link #getSpawnFrame} in the stored form: in World space relative to the effect's FX origin. */
    @Nullable
    public SpawnFrame getFxSpawnFrame() {
        return spawnFrame;
    }

    public Vector3f getRealSize(float partialTicks) {
        return getRealSize(partialTicks, new Vector3f());
    }

    /** {@link #getRealSize(float)} written into {@code dest}, for per-frame loops over every particle. */
    public Vector3f getRealSize(float partialTicks, Vector3f dest) {
        return dest.set(
                Mth.lerp(partialTicks, sizeXo, sizeX),
                Mth.lerp(partialTicks, sizeYo, sizeY),
                Mth.lerp(partialTicks, sizeZo, sizeZ));
    }

    public Vector3f getSimPos() {
        return getSimPos(0);
    }

    /**
     * This particle's offset from the emitter that spawned it, still in simulation-space axes — what
     * "emitter-relative" means for every simulation space alike. Identical to {@link #getSimPos()} in
     * Local space. @see SpawnFrame
     */
    public Vector3f getEmitterRelativePos() {
        return getEmitterRelativePos(0);
    }

    /** @see #getEmitterRelativePos() */
    public Vector3f getEmitterRelativePos(float partialTicks) {
        var pos = getRawSimPos(partialTicks);
        return spawnFrame == null ? pos
                : pos.sub(spawnFrame.originX(), spawnFrame.originY(), spawnFrame.originZ());
    }

    /** End-of-step (partial 1) simulation-space position relative to the emitter's spawn origin. */
    public Vector3f getCurrentEmitterRelativePosWithoutNoise() {
        var pos = getRawSimPosWithoutNoise(1);
        return spawnFrame == null ? pos
                : pos.sub(spawnFrame.originX(), spawnFrame.originY(), spawnFrame.originZ());
    }

    /**
     * End-of-step (partial 1) world position; {@link #getWorldPos()} is the step's start.
     * @deprecated Photon no longer calls this; use {@link #getCurrentFxPosWithoutNoise}.
     */
    @Deprecated
    public Vector3f getCurrentWorldPosWithoutNoise() {
        return emitter.fxToWorldFloat(getCurrentFxPosWithoutNoise());
    }

    /** {@link #getCurrentWorldPosWithoutNoise()} in FX space. */
    public Vector3f getCurrentFxPosWithoutNoise() {
        return getRawSimPosWithoutNoise(1).mulPosition(getSpaceToFx());
    }

    /** Rotate a direction from the spawn frame's axes into simulation space (in place). */
    public Vector3f emitterDirToSim(Vector3f direction) {
        return spawnFrame == null ? direction : spawnFrame.emitterDirToSim(direction);
    }

    /** Rotate a direction from simulation space into the spawn frame's axes (in place). */
    public Vector3f simDirToEmitter(Vector3f direction) {
        return spawnFrame == null ? direction : spawnFrame.simDirToEmitter(direction);
    }

    /** Rotate a direction from world axes into simulation space (in place). Live, not frozen — world
     *  axes are absolute, so only the CURRENT simulation space matters. Skipped entirely in World
     *  simulation space, where the two are the same axes and the matrix is the identity. */
    public Vector3f worldDirToSim(Vector3f direction) {
        return isWorldSimulationSpace() ? direction : getFxToSpace().transformDirection(direction);
    }

    /** Rotate a direction from simulation space into world axes (in place). @see #worldDirToSim */
    public Vector3f simDirToWorld(Vector3f direction) {
        return isWorldSimulationSpace() ? direction : getSpaceToFx().transformDirection(direction);
    }

    private boolean isWorldSimulationSpace() {
        return config.getSimulationSpace() == ParticleConfig.Space.World;
    }

    /**
     * Whether {@link #getRawSimPos} is relative to the effect's FX origin rather than in simulation space: World
     * simulation space, or one that falls back to it.
     */
    public boolean storesFxPositions() {
        // another emitter's identity space is FX space, see IParticleEmitter.getFxToSim
        return emitter instanceof ParticleEmitter particleEmitter ? particleEmitter.simulatesInWorldSpace()
                : (emitter.getWorldToSim().properties() & Matrix4fc.PROPERTY_IDENTITY) != 0;
    }

    /** The position in simulation space, which in World space means world coordinates. */
    public Vector3f getSimPos(float partialTicks) {
        return getSimPos(partialTicks, new Vector3f());
    }

    /** {@link #getSimPos(float)} written into {@code dest}. */
    public Vector3f getSimPos(float partialTicks, Vector3f dest) {
        return rawToSim(getRawSimPos(partialTicks, dest));
    }

    public Vector3f getSimPosWithoutNoise() {
        return getSimPosWithoutNoise(0);
    }

    public Vector3f getSimPosWithoutNoise(float partialTicks) {
        return getSimPosWithoutNoise(partialTicks, new Vector3f());
    }

    public Vector3f getSimPosWithoutNoise(float partialTicks, Vector3f dest) {
        return rawToSim(getRawSimPosWithoutNoise(partialTicks, dest));
    }

    /** A stored position in simulation space: World space is stored relative to the effect's FX origin. */
    private Vector3f rawToSim(Vector3f raw) {
        return settingUp || emitter.isFxOriginZero() || !storesFxPositions() ? raw : emitter.fxToWorldFloat(raw);
    }

    /**
     * The position as stored: simulation space, except that World space is relative to the effect's FX origin
     * ({@link FXObject#getFxOrigin}), so it stays exact far from the world origin. {@link #getSpaceToFx()} maps it to
     * FX space. The same as {@link #getSimPos(float)} within {@link FXObject#ORIGIN_GRID} of the world origin.
     */
    public Vector3f getRawSimPos(float partialTicks) {
        return getRawSimPos(partialTicks, new Vector3f());
    }

    /** {@link #getRawSimPos(float)} written into {@code dest}, for per-frame loops over every particle. */
    public Vector3f getRawSimPos(float partialTicks, Vector3f dest) {
        // field noise moves the particle like a velocity, so it is part of the stored position
        var pos = getRawSimPosWithoutNoise(partialTicks, dest);
        return runtime.noise.isLegacy() ? pos.add(runtime.noise.getLegacyOffset(this, partialTicks)) : pos;
    }

    /** {@link #getRawSimPos(float)} without the legacy noise offset. */
    public Vector3f getRawSimPosWithoutNoise(float partialTicks) {
        return getRawSimPosWithoutNoise(partialTicks, new Vector3f());
    }

    public Vector3f getRawSimPosWithoutNoise(float partialTicks, Vector3f dest) {
        if (isRemoved) {
            return dest.set(localX, localY, localZ);
        }
        return dest.set(Mth.lerp(partialTicks, this.localXo, this.localX),
                Mth.lerp(partialTicks, this.localYo, this.localY),
                Mth.lerp(partialTicks, this.localZo, this.localZ));
    }

    public Vector3f getWorldPos() {
        return getWorldPos(0);
    }

    /**
     * from simulation space to world space (read-only matrix)
     * @deprecated Photon no longer calls this; use {@link #getSpaceToFx}, which maps {@link #getRawSimPos}.
     */
    @Deprecated
    public Matrix4f getSpaceTransform() {
        return emitter.getSimToWorld();
    }

    /**
     * from world space to simulation space (read-only matrix)
     * @deprecated Photon no longer calls this; use {@link #getFxToSpace}.
     */
    @Deprecated
    public Matrix4f getSpaceTransformInverse() {
        return emitter.getWorldToSim();
    }

    /** From the stored position ({@link #getRawSimPos}) to FX space. Read-only. */
    public Matrix4f getSpaceToFx() {
        return emitter.getSimToFx();
    }

    /** From FX space to the stored position ({@link #getRawSimPos}). Read-only. */
    public Matrix4f getFxToSpace() {
        return emitter.getFxToSim();
    }

    public Vector3f getSpaceScale() {
        return emitter.getSimSpaceScale();
    }

    public Quaternionf getSpaceRotation() {
        return emitter.getSimSpaceRotation();
    }

    public Vector3f getWorldPos(float partialTicks) {
        return emitter.fxToWorldFloat(getFxPos(partialTicks));
    }

    /** The world position in double precision, exact at any distance from the world origin. */
    public Vector3d getWorldPosition(float partialTicks, Vector3d dest) {
        return emitter.fxToWorld(getFxPos(partialTicks), dest);
    }

    /** The position in the FX space of the particle's effect: world space relative to its {@link FXObject#getFxOrigin origin}. */
    public Vector3f getFxPos(float partialTicks) {
        var localPosition = getRawSimPos(partialTicks);
        return new Vector3f(localPosition).mulPosition(getSpaceToFx());
    }

    public Vector3f getWorldUp(float partialTicks) {
        return getSpaceRotation().transform(new Vector3f(0, 1, 0));
    }

    public Vector3f getWorldForward(float partialTicks) {
        return getSpaceRotation().transform(new Vector3f(0, 0, -1));
    }

    public Vector3f getWorldRight(float partialTicks) {
        return getSpaceRotation().transform(new Vector3f(1, 0, 0));
    }

    public AABB getRealBoundingBox(float partialTicks) {
        var pos = getWorldPosition(partialTicks, new Vector3d());
        return new AABB(-sizeX / 2, -sizeY / 2, -sizeZ / 2, sizeX / 2, sizeY / 2, sizeZ / 2).move(pos.x, pos.y, pos.z);
    }

    public Vector4f getRealColor(float partialTicks) {
        return getRealColor(partialTicks, new Vector4f());
    }

    public Vector4f getRealColor(float partialTicks, Vector4f dest) {
        var a = Mth.lerp(partialTicks, this.ao, this.a);
        var r = Mth.lerp(partialTicks, this.ro, this.r);
        var g = Mth.lerp(partialTicks, this.go, this.g);
        var b = Mth.lerp(partialTicks, this.bo, this.b);
        return emitter.getRGBAColor(dest).mul(r, g, b, a);
    }

    public Vector4f getRealUVs(float partialTicks) {
        return getRealUVs(partialTicks, new Vector4f());
    }

    /** {@code dest} set to the UV animation's frame when it runs, else to the whole texture. */
    public Vector4f getRealUVs(float partialTicks, Vector4f dest) {
        if ((runtime.uvAnimation.uvChannelMask(false) & 1) != 0) {
            return runtime.uvAnimation.getUVs(this, partialTicks, dest);
        } else {
            return dest.set(0, 0, 1, 1);
        }
    }

    public int getRealLight(float partialTicks) {
        if (runtime.lights.isEnable()) {
            return runtime.lights.getLight(this, partialTicks);
        }
        return light;
    }

    public int getLightColor() {
        return emitter.getLightColor(lightBlockPos(emitter, getFxPos(0)));
    }

    /** The block light is sampled in for an FX-space position: its world position truncated toward zero. */
    static BlockPos lightBlockPos(IFXObject space, Vector3f fx) {
        if (!(space instanceof FXObject object)) return new BlockPos((int) fx.x, (int) fx.y, (int) fx.z);
        var top = object.fxTop();
        return new BlockPos((int) (top.fxOriginX() + fx.x), (int) (top.fxOriginY() + fx.y), (int) (top.fxOriginZ() + fx.z));
    }

    /**
     * should always be called per tick
     */
    public void updateTick(float dt) {
        if (!triggerPrevValid && runtime.triggers.isEnable()) {
            var pos = getFxPos(1f);
            triggerPrevWorldX = pos.x;
            triggerPrevWorldY = pos.y;
            triggerPrevWorldZ = pos.z;
            triggerPrevValid = true;
        }
        if (delay > 0) {
            delay -= dt;
            if (delay > 0) {
                return;
            }
            dt = -delay;
            delay = 0f;
            if (dt <= 1e-6f) {
                triggerBirthIfReady();
                return;
            }
        }

        triggerBirthIfReady();

        var mode = lifetimeMode();
        var cyclic = mode.cyclic() && lifetime > 0f;
        var ringMode = runtime.getRingBufferMode();
        var windingDown = emitter instanceof FXObject object && object.isWindingDown();
        // nothing replaces a ring particle once its emitter ended, so it plays out instead of holding forever
        var ringRetained = !cyclic && lifetime > 0f
                && ringMode != ParticleConfig.RingBufferMode.Disabled
                && !ringDisplaced && !(emitter instanceof FXObject object && object.hasEnded());

        if (ringRetained) {
            if (ringMode == ParticleConfig.RingBufferMode.PauseUntilReplaced) {
                this.age = Math.min(this.age + dt, this.lifetime);
                this.t = Math.min(this.age / this.lifetime, 1f);
            } else {
                var range = runtime.ringBufferLoopRange.get();
                float loopStart = Math.clamp(range.getMin().floatValue(), 0f, 1f);
                float loopEnd = Math.clamp(range.getMax().floatValue(), loopStart, 1f);
                float startAge = loopStart * lifetime;
                float endAgeLoop = loopEnd * lifetime;
                float span = endAgeLoop - startAge;
                this.age += dt;
                if (this.age >= endAgeLoop) {
                    this.age = span > 1e-5f ? startAge + ((this.age - startAge) % span) : startAge;
                }
                this.t = Math.clamp(this.age / lifetime, 0f, 1f);
            }
        } else {
            // what never dies of age ends with its emitter winding down: infinite at once, cyclic at the end of its cycle
            if (endAge < 0 && (cyclic || lifetime <= 0) && windingDown) {
                endAge = cyclic ? ParticleLifetime.endOfCycle(age, lifetime) : age;
            }
            var deathAge = cyclic || lifetime <= 0 ? endAge : lifetime;
            // death: snap t to its final value and apply the final visual state (no motion) so over-lifetime
            // curves reach their endpoints on the frames the dead particle still renders before removal
            if (deathAge >= 0 && this.age >= deathAge) {
                this.age += dt;
                if (lifetime > 0) {
                    this.t = cyclic ? ParticleLifetime.finalT(mode, deathAge, lifetime) : 1;
                }
                this.updateColor();
                this.updateSize();
                this.updateRotation();
                this.updateLight();
                setRemoved(true);
                if (runtime.subEmitters.isEnable()) {
                    runtime.subEmitters.triggerEvent(this, SubEmittersSetting.Event.Death);
                }
                return;
            }
            this.age += dt;
            if (lifetime > 0) {
                // before the update, so curves sample this step's t; a fractional dt can push age past lifetime
                t = cyclic ? ParticleLifetime.t(mode, age, lifetime, endAge) : Math.min(age / lifetime, 1f);
            }
        }

        // update data
        update(dt);

        if (runtime.subEmitters.isEnable()) {
            runtime.subEmitters.triggerTickEvent(this, dt);
        }
    }

    @Override
    public void syncOrigin() {
        updateOrigin();
    }

    protected void updateOrigin() {
        this.localXo = this.localX;
        this.localYo = this.localY;
        this.localZo = this.localZ;
        this.rotationXo = this.rotationX;
        this.rotationYo = this.rotationY;
        this.rotationZo = this.rotationZ;
        this.accumOuterRotXo = this.accumOuterRotX;
        this.accumOuterRotYo = this.accumOuterRotY;
        this.accumOuterRotZo = this.accumOuterRotZ;
        this.sizeXo = this.sizeX;
        this.sizeYo = this.sizeY;
        this.sizeZo = this.sizeZ;
        this.ro = this.r;
        this.go = this.g;
        this.bo = this.b;
        this.ao = this.a;
    }

    protected void update(float dt) {
        simStepCount++;
        updateChanges(dt);
    }

    protected void updateChanges(float dt) {
        this.updatePositionAndInternalVelocity(dt); // NEVER skipped: position/velocity accumulate
        this.integrateRotation(dt);                 // NEVER skipped: angular velocity accumulates
        if (PhotonParticleManager.isFastSimulation()) {
            // seek replay of a tick that will never be rendered: color/rotation/light are pure
            // per-tick recomputes from initial/accumulated values + curves (the final full ticks
            // restore them exactly). Size is NOT pure downstream when (a) collision or the trigger
            // radius reads the size that setSize updates, (b) trails bake getRealSize into persisted
            // tail lifetimes, or (c) LimitVelocity scales aerodynamic drag by particle size.
            var sizeAffectsSimulation = (runtime.physics.isEnable() && runtime.physics.hasCollision())
                    || runtime.triggers.isEnable()
                    || runtime.trails.isEnable()
                    || (runtime.limitVelocity.isEnable() && runtime.limitVelocity.isMultiplyDragBySize());
            if (sizeAffectsSimulation) {
                this.updateSize();
            }
            return;
        }
        this.updateColor();
        this.updateSize();
        this.updateRotation();
        this.updateLight();
    }

    protected void integrateRotation(float dt) {
        if (!(dt > 0f)) return;
        float dtSec = dt * 0.05f;
        if (runtime.rotationOverLifetime.isEnable()
                && runtime.rotationOverLifetime.getMode() == RotationOverLifetimeSetting.Mode.AngularVelocity) {
            var delta = runtime.rotationOverLifetime.getRotation(this, 0).mul(dtSec);
            if (runtime.rotationOverLifetime.spinsOwnAxes(runtime.renderer.getRenderMode())) {
                accumRotX += delta.x;
                accumRotY += delta.y;
                accumRotZ += delta.z;
            } else {
                accumOuterRotX += delta.x;
                accumOuterRotY += delta.y;
                accumOuterRotZ += delta.z;
            }
        }
        if (runtime.rotationBySpeed.isEnable()
                && runtime.rotationBySpeed.getMode() == RotationBySpeedSetting.Mode.AngularVelocity) {
            var delta = runtime.rotationBySpeed.getRotation(this).mul(dtSec);
            accumRotX += delta.x;
            accumRotY += delta.y;
            accumRotZ += delta.z;
        }
        if (runtime.noise.isField()) {
            accumRotZ += runtime.noise.getAngularVelocity(this, getT(-dt * 0.5f), noiseZ) * dtSec;
        }
    }

    protected void updatePositionAndInternalVelocity(float dt) {
        if (runtime.noise.isField()) {
            var field = runtime.noise.sampleField(this, new Vector3f());
            noiseX = field.x;
            noiseY = field.y;
            noiseZ = field.z;
            // the curves are read mid-step; age has already advanced by dt
            var velocity = runtime.noise.getVelocity(this, getT(-dt * 0.5f), noiseX, noiseY, noiseZ);
            noiseVelocityX = velocity.x;
            noiseVelocityY = velocity.y;
            noiseVelocityZ = velocity.z;
        }
        if (runtime.velocityOverLifetime.isEnable()) {
            stepVelocityAddition = runtime.velocityOverLifetime.getVelocityAddition(this, dt);
        }
        try {
            // the limit comes before the move, so even the first step travels at the limited speed
            if (runtime.limitVelocity.isEnable()) {
                runtime.limitVelocity.apply(this, dt);
            }
            moveAndApplyForces(dt);
        } finally {
            stepVelocityAddition = null;
        }
    }

    /** This step's velocity-over-lifetime addition: computed once, shared by the limit and the move. */
    public Vector3f velocityAddition(float dt) {
        var cached = stepVelocityAddition;
        return cached != null ? new Vector3f(cached) : runtime.velocityOverLifetime.getVelocityAddition(this, dt);
    }

    private void moveAndApplyForces(float dt) {
        if (runtime.physics.isEnable() && runtime.physics.hasCollision()
                && emitter instanceof ParticleEmitter particleEmitter) {
            var scene = particleEmitter.collisionScene();
            if (scene != null) {
                ParticlePhysics.step(this, particleEmitter, scene, dt);
                return;
            }
        }
        var velocity = getRealVelocity(dt);         // per-tick velocity (rate)
        var moveX = velocity.x * dt;                // displacement this step
        var moveY = velocity.y * dt;
        var moveZ = velocity.z * dt;
        if (moveX != 0.0 || moveY != 0.0 || moveZ != 0.0) {
            var moveLocal = getFxToSpace().transformDirection(new Vector3f(moveX, moveY, moveZ));
            setRawSimPos(localX + moveLocal.x, localY + moveLocal.y, localZ + moveLocal.z, false);
        }
        applyForces(dt, false, 0, 0, 0, 0, 0, 0);
    }

    /**
     * Folds this step's forces into the stored velocity: force fields, gravity, friction, and contact friction
     * along a surface the step {@code touched} (normal {@code n}, moving at {@code s}).
     */
    void applyForces(float dt, boolean touched, double nx, double ny, double nz, double sx, double sy, double sz) {
        // external force fields: fold into the stored velocity once per tick (direction/gravity/vortex
        // integrate as force * dt, drag damps). Deliberately not part of getRealVelocity(), which must
        // stay side-effect-free and is called several times per tick/frame.
        if (runtime.externalForces.isEnable() && emitter instanceof ParticleEmitter particleEmitter) {
            var fields = particleEmitter.getActiveForceFields();
            if (!fields.isEmpty()) {
                var multiplier = runtime.externalForces.getMultiplier(this);
                if (multiplier != 0) {
                    var fxPos = getFxPos(0);
                    var fxVelocity = getSpaceToFx().transformDirection(new Vector3f(velocityX, velocityY, velocityZ));
                    var size = Math.max(sizeX, Math.max(sizeY, sizeZ));
                    for (var field : fields) {
                        field.applyFx(emitter, fxPos, fxVelocity, size, dt, this, multiplier);
                    }
                    setInternalVelocity(getFxToSpace().transformDirection(fxVelocity));
                }
            }
        }

        if (runtime.forceOverLifetime.isEnable()
                && runtime.forceOverLifetime.getMode() == ForceOverLifetimeSetting.Mode.Acceleration) {
            var force = runtime.forceOverLifetime.getForce(this);
            var forceSpace = runtime.forceOverLifetime.getSimulationSpace();
            if (forceSpace == null || forceSpace == ValueSpace.Local) {
                emitterDirToSim(force);
            } else if (forceSpace == ValueSpace.World) {
                worldDirToSim(force);
            } else if (forceSpace == ValueSpace.Custom) {
                worldDirToSim(CustomSpace.dirToWorld(runtime.forceOverLifetime.getCustomSpace(), emitter.getScene(), force));
            }
            // getForce() is units/s² × 0.05, so × 0.05·dt integrates dv = a·dt_sec in sim blocks/tick
            this.addInternalVelocity(force.mul(0.05f * dt));
        }

        var gravity = runtime.getGravityModifier(this);
        if (gravity != 0f) {
            this.addInternalVelocity(getFxToSpace().transformDirection(
                    new Vector3f(0, -gravity * ParticleConfig.GRAVITY_PER_TICK_SQ * dt, 0)));
        }

        if (runtime.physics.isEnable()) {
            var friction = (float) Math.pow(runtime.physics.getFriction(this), dt);
            this.velocityX *= friction;
            this.velocityY *= friction;
            this.velocityZ *= friction;

            if (touched) {
                var keep = (float) Math.pow(runtime.physics.getCollidedFriction(this), dt);
                if (keep != 1) {
                    // only the slide along the surface slows, relative to the surface (which may be moving)
                    var velocity = getSpaceToFx().transformDirection(new Vector3f(velocityX, velocityY, velocityZ));
                    double rx = velocity.x - sx, ry = velocity.y - sy, rz = velocity.z - sz;
                    double along = rx * nx + ry * ny + rz * nz;
                    velocity.set((float) (sx + along * nx + (rx - along * nx) * keep),
                            (float) (sy + along * ny + (ry - along * ny) * keep),
                            (float) (sz + along * nz + (rz - along * nz) * keep));
                    setInternalVelocity(getFxToSpace().transformDirection(velocity));
                }
            }
        }
    }

    /** The current position plus the legacy noise offset, in FX space: where a collision step starts. */
    Vector3f collisionCenter(Vector3f dest) {
        return collisionNoise(dest).add(localX, localY, localZ).mulPosition(getSpaceToFx());
    }

    /** This tick's legacy noise offset, in simulation space. */
    Vector3f collisionNoise(Vector3f dest) {
        return runtime.noise.isLegacy() ? dest.set(runtime.noise.getLegacyOffset(this, 0)) : dest.zero();
    }

    @Nullable
    private Vector3f stepVelocityAddition;
    /** The noise field where this particle stood when its last step began. */
    private float noiseX, noiseY, noiseZ;
    /** The velocity that field gives this step, in simulation space and blocks per tick. */
    private float noiseVelocityX, noiseVelocityY, noiseVelocityZ;

    public ContactMemory reportedTargets() {
        if (reportedTargets == null) reportedTargets = new ContactMemory();
        return reportedTargets;
    }

    public boolean wasInsideModuleTrigger(long colliderIndex) {
        if (moduleTriggers == null) return false;
        for (int i = 0; i < moduleTriggerCount; i++) {
            if (moduleTriggers[i] == colliderIndex) return true;
        }
        return false;
    }

    public int getModuleTriggerCount() {
        return moduleTriggerCount;
    }

    public long getModuleTrigger(int idx) {
        return moduleTriggers[idx];
    }

    public void setModuleTriggers(long[] ids, int count) {
        if (count <= 0) {
            moduleTriggerCount = 0;
            return;
        }
        if (moduleTriggers == null || moduleTriggers.length < count) {
            int cap = moduleTriggers == null ? Math.max(4, count) : Math.max(moduleTriggers.length * 2, count);
            moduleTriggers = new long[cap];
        }
        System.arraycopy(ids, 0, moduleTriggers, 0, count);
        moduleTriggerCount = count;
    }

    public boolean hasTriggerPrevWorld() {
        return triggerPrevValid;
    }

    /** @deprecated Photon no longer calls this; use {@link #getTriggerPrevFx}. */
    @Deprecated
    public float getTriggerPrevWorldX() {
        double origin = emitter.fxOriginX();
        return origin == 0 ? triggerPrevWorldX : (float) (triggerPrevWorldX + origin);
    }

    /** @deprecated Photon no longer calls this; use {@link #getTriggerPrevFx}. */
    @Deprecated
    public float getTriggerPrevWorldY() {
        double origin = emitter.fxOriginY();
        return origin == 0 ? triggerPrevWorldY : (float) (triggerPrevWorldY + origin);
    }

    /** @deprecated Photon no longer calls this; use {@link #getTriggerPrevFx}. */
    @Deprecated
    public float getTriggerPrevWorldZ() {
        double origin = emitter.fxOriginZ();
        return origin == 0 ? triggerPrevWorldZ : (float) (triggerPrevWorldZ + origin);
    }

    /** @deprecated Photon no longer calls this; use {@link #setTriggerPrevFx}. */
    @Deprecated
    public void setTriggerPrevWorld(float x, float y, float z) {
        var fx = emitter.worldToFx(x, y, z, new Vector3f());
        setTriggerPrevFx(fx.x, fx.y, fx.z);
    }

    /** Where the trigger sweep starts, in FX space. */
    public Vector3f getTriggerPrevFx(Vector3f dest) {
        return dest.set(triggerPrevWorldX, triggerPrevWorldY, triggerPrevWorldZ);
    }

    public void setTriggerPrevFx(float x, float y, float z) {
        this.triggerPrevWorldX = x;
        this.triggerPrevWorldY = y;
        this.triggerPrevWorldZ = z;
        this.triggerPrevValid = true;
    }

    public void clearTriggerPrevWorld() {
        this.triggerPrevValid = false;
    }

    /** The stored velocity alone, in simulation space: without velocity over lifetime or forces. */
    public Vector3f getStoredVelocity() {
        return new Vector3f(velocityX, velocityY, velocityZ);
    }

    /** Ordering key for this particle's next deferred sub-emitter spawn (see {@link #serial}). */
    public long nextSpawnOrder() {
        return ((long) serial << 20) | (spawnSequence++ & 0xFFFFF);
    }

    /**
     * Velocity in simulation space: the stored velocity plus the (non-persistent, re-evaluated
     * per call) velocity-over-lifetime addition.
     */
    public Vector3f getInternalVelocity() {
        return getInternalVelocity(1f);
    }

    public Vector3f getInternalVelocity(float dt) {
        var velocity = new Vector3f(velocityX, velocityY, velocityZ);
        if (runtime.velocityOverLifetime.isEnable()) {
            velocity.add(velocityAddition(dt));
        }
        return velocity;
    }

    /**
     * The total world-space velocity. Composition order:
     * <ol>
     *     <li>{@code simToWorld * (stored velocity + velocityOverLifetime addition)}</li>
     *     <li>{@code + forceOverLifetime} when in legacy {@link ForceOverLifetimeSetting.Mode#Velocity} mode
     *         (Acceleration mode integrates in {@link #applyForces} instead)</li>
     *     <li>{@code + inheritVelocity} (CURRENT mode, non-Local simulation spaces)</li>
     *     <li>{@code * velocityOverLifetime speed modifier}</li>
     *     <li>{@code + simToWorld * noise} (the field noise, which as in Unity the speed modifier leaves alone)</li>
     * </ol>
     * Must stay side-effect-free and cheap; it is called several times per tick/frame.
     */
    public Vector3f getRealVelocity() {
        return getRealVelocity(1f);
    }

    public Vector3f getRealVelocity(float dt) {
        var velocity = getSpaceToFx().transformDirection(getInternalVelocity(dt));
        if (runtime.forceOverLifetime.isEnable()
                && runtime.forceOverLifetime.getMode() == ForceOverLifetimeSetting.Mode.Velocity) {
            var force = runtime.forceOverLifetime.getForce(this);
            var forceSpace = runtime.forceOverLifetime.getSimulationSpace();
            if (forceSpace == null || forceSpace == ValueSpace.Local) {
                // the SPAWN frame's axes, not the emitter's live matrix — same rule as
                // velocityOverLifetime, so the two "Local" dropdowns cannot mean different things.
                // Reading it live would swing the force on particles the emitter already left behind.
                simDirToWorld(emitterDirToSim(force));
            } else if (forceSpace == ValueSpace.Custom) {
                CustomSpace.dirToWorld(runtime.forceOverLifetime.getCustomSpace(), emitter.getScene(), force);
            }
            velocity.add(force);
        }
        if (config.getSimulationSpace() != ParticleConfig.Space.Local
                && runtime.inheritVelocity.isEnable()
                && runtime.inheritVelocity.getMode() == InheritVelocitySetting.Mode.CURRENT) {
            velocity.add(runtime.inheritVelocity.getVelocity(this, emitter));
        }
        if (runtime.velocityOverLifetime.isEnable()) {
            var velocityMultiplier = runtime.velocityOverLifetime.getVelocityMultiplier(this);
            velocity.mul(velocityMultiplier);
        }
        if (runtime.noise.isField()) {
            velocity.add(simDirToWorld(new Vector3f(noiseVelocityX, noiseVelocityY, noiseVelocityZ)));
        }
        return velocity;
    }

    // the module switches are read once per update: every read is a megamorphic config lookup
    protected void updateSize() {
        boolean bySpeed = runtime.sizeBySpeed.isEnable();
        boolean overLifetime = runtime.sizeOverLifetime.isEnable();
        boolean noise = runtime.noise.isEnable();
        if (bySpeed || overLifetime || noise) {
            var size = new Vector3f(initialSize);
            var mul = new Vector3f(1, 1, 1);

            if (noise) {
                if (!runtime.noise.isLegacyStamped()) {
                    mul.mul(Math.max(0f, 1f + runtime.noise.getSizeAmount(this, noiseX)));
                } else {
                    size.add(new Vector3f(runtime.noise.getLegacySize(this, 0)));
                }
            }

            if (bySpeed) {
                mul.mul(runtime.sizeBySpeed.getSize(this));
            }
            if (overLifetime) {
                mul.mul(runtime.sizeOverLifetime.getSize(this, 0));
            }

            setSize(size.mul(mul));
        }
    }

    protected void updateRotation() {
        boolean hasAccum = accumRotX != 0f || accumRotY != 0f || accumRotZ != 0f;
        boolean overLifetime = runtime.rotationOverLifetime.isEnable();
        boolean bySpeed = runtime.rotationBySpeed.isEnable();
        boolean noise = runtime.noise.isEnable();
        if (hasAccum || overLifetime || bySpeed || noise) {
            var rotation = new Vector3f(initialRotation).add(accumRotX, accumRotY, accumRotZ);

            if (overLifetime
                    && runtime.rotationOverLifetime.getMode() == RotationOverLifetimeSetting.Mode.AbsoluteAngle
                    && runtime.rotationOverLifetime.spinsOwnAxes(runtime.renderer.getRenderMode())) {
                rotation.add(runtime.rotationOverLifetime.getRotation(this, 0));
            }

            if (bySpeed
                    && runtime.rotationBySpeed.getMode() == RotationBySpeedSetting.Mode.AbsoluteAngle) {
                rotation.add(runtime.rotationBySpeed.getRotation(this));
            }

            if (noise && runtime.noise.isLegacyStamped()) {
                rotation.x += runtime.noise.getLegacyRotation(this, 0);
            }

            setRotation(rotation);
        }
    }

    protected void updateColor() {
        boolean overLifetime = runtime.colorOverLifetime.isEnable();
        boolean bySpeed = runtime.colorBySpeed.isEnable();
        if (overLifetime || bySpeed) {
            var color = new Vector4f(initialColor);

            if (overLifetime) {
                color.mul(runtime.colorOverLifetime.getColor(this, 0));
            }

            if (bySpeed) {
                color.mul(runtime.colorBySpeed.getColor(this));
            }

            setColor(color);
        }
    }

    protected void updateLight() {
        if (runtime.lights.isEnable()) return;
        // fallback keeps the last light on a (parallel-phase) cache miss; corrected next tick
        light = emitter.getLightColor(lightBlockPos(emitter, getFxPos(0)), Math.max(light, 0));
    }

}
