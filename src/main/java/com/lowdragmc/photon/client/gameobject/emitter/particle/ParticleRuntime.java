package com.lowdragmc.photon.client.gameobject.emitter.particle;

import com.lowdragmc.lowdraglib2.math.Range;
import com.lowdragmc.photon.client.gameobject.emitter.data.ColorOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.ColorBySpeedSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.CustomDataRuntime;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.ExternalForcesSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.ForceOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.InheritVelocitySetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.LifetimeByEmitterSpeedSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.LimitVelocitySetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.NoiseSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RotationBySpeedSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.SizeBySpeedSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.UVAnimationSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.LightEmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.LightOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhysicsSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RotationOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.ShapeSetting;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.SizeOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.SubEmittersSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.TrailsSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.TriggersSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.VelocityOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Per-{@link ParticleEmitter}-instance runtime layer. It aggregates one runtime per animatable
 * sub-setting (each {@code Setting.Runtime} is co-located with its config setting and holds named
 * {@link com.lowdragmc.photon.client.gameobject.RuntimeValue} slots written by the timeline + the
 * value-use behaviour that used to live on the setting). The authored {@code config} stays immutable pure
 * data; a slot with no timeline value falls back to it. All reads are direct field access — no map, no
 * reflection.
 */
public class ParticleRuntime {
    public final ParticleConfig config;
    public final EmissionSetting.Runtime emission;
    public final ShapeSetting.Runtime shape;
    public final PhysicsSetting.Runtime physics;
    public final TriggersSetting.Runtime triggers;
    public final SizeOverLifetimeSetting.Runtime sizeOverLifetime;
    public final RotationOverLifetimeSetting.Runtime rotationOverLifetime;
    public final ForceOverLifetimeSetting.Runtime forceOverLifetime;
    public final ExternalForcesSetting.Runtime externalForces;
    public final LightOverLifetimeSetting.Runtime lights;
    public final ColorOverLifetimeSetting.Runtime colorOverLifetime;
    public final VelocityOverLifetimeSetting.Runtime velocityOverLifetime;
    public final LimitVelocitySetting.Runtime limitVelocity;
    public final InheritVelocitySetting.Runtime inheritVelocity;
    public final LifetimeByEmitterSpeedSetting.Runtime lifetimeByEmitterSpeed;
    public final ColorBySpeedSetting.Runtime colorBySpeed;
    public final SizeBySpeedSetting.Runtime sizeBySpeed;
    public final RotationBySpeedSetting.Runtime rotationBySpeed;
    public final NoiseSetting.Runtime noise;
    public final UVAnimationSetting.Runtime uvAnimation;
    public final LightEmissionSetting.Runtime lightEmission;
    public final TrailsSetting.Runtime trails;
    public final SubEmittersSetting.Runtime subEmitters;
    /** Per-instance override of the additional-GPU custom-data VALUES (structure stays from config). */
    public final CustomDataRuntime customData;

    // top-level ParticleConfig values (read directly by the emitter/particle, not via a setting)
    public final RuntimeValue<NumberFunction> startColor;
    public final RuntimeValue<NumberFunction> gravityModifier;
    public final RuntimeValue<NumberFunction> startDelay;
    public final RuntimeValue<ParticleConfig.DelayMode> delayMode;
    public final RuntimeValue<NumberFunction> startLifetime;
    public final RuntimeValue<NumberFunction> startSpeed;
    public final RuntimeValue<NumberFunction3> startSize;
    public final RuntimeValue<NumberFunction3> startRotation;
    public final RuntimeValue<Integer> duration;
    public final RuntimeValue<Boolean> autoPrewarm;
    public final RuntimeValue<Integer> prewarm;
    public final RuntimeValue<Float> simulationSpeed;
    public final RuntimeValue<ParticleConfig.ScalingMode> scalingMode;
    public final RuntimeValue<ParticleConfig.EmitterVelocityMode> emitterVelocityMode;
    public final RuntimeValue<Vector3f> customEmitterVelocity;
    public final RuntimeValue<Integer> maxParticles;
    public final RuntimeValue<Boolean> looping;
    public final RuntimeValue<Boolean> playOnAwake;
    public final RuntimeValue<ParticleConfig.StopAction> stopAction;
    public final RuntimeValue<ParticleConfig.RingBufferMode> ringBufferMode;
    public final RuntimeValue<Range> ringBufferLoopRange;
    public final RuntimeValue<Boolean> parallelUpdate;

    /** Co-located per-instance render-override slots (material / renderer settings): {@code getX()} reads
     *  slot-or-config per field, no whole-renderer copy. Sits alongside the other {@code createRuntime()}
     *  layers. Batching-safe via equals-merge (see the lazy {@link #overridePass}). */
    public final ParticleRendererSetting.Runtime renderer;
    /** The per-emitter override render pass (lazy; wraps {@link #renderer}), or null while no slot is set. */
    @Nullable private PhotonFXRenderPass overridePass;

    public ParticleRuntime(ParticleConfig config) {
        this.config = config;
        this.startColor = new RuntimeValue<>(config::getStartColor);
        this.gravityModifier = new RuntimeValue<>(config::getGravityModifier);
        this.startDelay = new RuntimeValue<>(config::getStartDelay);
        this.delayMode = new RuntimeValue<>(config::getDelayMode);
        this.startLifetime = new RuntimeValue<>(config::getStartLifetime);
        this.startSpeed = new RuntimeValue<>(config::getStartSpeed);
        this.startSize = new RuntimeValue<>(config::getStartSize);
        this.startRotation = new RuntimeValue<>(config::getStartRotation);
        this.duration = new RuntimeValue<>(config::getDuration);
        this.autoPrewarm = new RuntimeValue<>(config::isAutoPrewarm);
        this.prewarm = new RuntimeValue<>(config::getPrewarm);
        this.simulationSpeed = new RuntimeValue<>(config::getSimulationSpeed);
        this.scalingMode = new RuntimeValue<>(config::getScalingMode);
        this.emitterVelocityMode = new RuntimeValue<>(config::getEmitterVelocityMode);
        this.customEmitterVelocity = new RuntimeValue<>(config::getCustomEmitterVelocity);
        this.maxParticles = new RuntimeValue<>(config::getMaxParticles);
        this.looping = new RuntimeValue<>(config::isLooping);
        this.playOnAwake = new RuntimeValue<>(config::isPlayOnAwake);
        this.stopAction = new RuntimeValue<>(config::getStopAction);
        this.ringBufferMode = new RuntimeValue<>(config::getRingBufferMode);
        this.ringBufferLoopRange = new RuntimeValue<>(config::getRingBufferLoopRange);
        this.parallelUpdate = new RuntimeValue<>(config::isParallelUpdate);
        this.emission = config.emission.createRuntime();
        this.shape = config.shape.createRuntime();
        this.physics = config.physics.createRuntime();
        this.triggers = config.triggers.createRuntime();
        this.sizeOverLifetime = config.sizeOverLifetime.createRuntime();
        this.rotationOverLifetime = config.rotationOverLifetime.createRuntime();
        this.forceOverLifetime = config.forceOverLifetime.createRuntime();
        this.externalForces = config.externalForces.createRuntime();
        this.lights = config.lights.createRuntime();
        this.colorOverLifetime = config.colorOverLifetime.createRuntime();
        this.velocityOverLifetime = config.velocityOverLifetime.createRuntime();
        this.limitVelocity = config.limitVelocity.createRuntime();
        this.inheritVelocity = config.inheritVelocity.createRuntime();
        this.lifetimeByEmitterSpeed = config.lifetimeByEmitterSpeed.createRuntime();
        this.colorBySpeed = config.colorBySpeed.createRuntime();
        this.sizeBySpeed = config.sizeBySpeed.createRuntime();
        this.rotationBySpeed = config.rotationBySpeed.createRuntime();
        this.noise = config.noise.createRuntime();
        this.uvAnimation = config.uvAnimation.createRuntime();
        this.lightEmission = config.lightEmission.createRuntime();
        this.trails = config.trails.createRuntime();
        this.subEmitters = config.subEmitters.createRuntime();
        this.customData = new CustomDataRuntime(config.additionalGPUDataSetting);
        this.renderer = config.renderer.createRuntime();
    }

    /**
     * The render pass this emitter draws through: its per-instance override pass when any render slot is
     * overridden (lazily built to wrap {@link #renderer}), else the shared {@code config.particleRenderType}
     * (fast path, unchanged batching). Reverting all slots disposes the override pass.
     */
    public PhotonFXRenderPass effectiveRenderPass() {
        if (renderer.hasOverride()) {
            if (overridePass == null) {
                overridePass = config.createRenderPass(renderer);
            }
            return overridePass;
        }
        if (overridePass != null) {
            overridePass.clearInstance();
            overridePass = null;
        }
        return config.particleRenderType;
    }

    /** Whether this emitter currently has any render-override slot set (drives {@link #effectiveRenderPass()}). */
    public boolean hasRenderOverride() {
        return renderer.hasOverride();
    }

    /** Drop every render-override slot (revert to the shared pass) and free the override pass's GL. */
    public void clearRenderOverride() {
        renderer.clear();
        if (overridePass != null) {
            overridePass.clearInstance();
            overridePass = null;
        }
    }

    public ParticleConfig.DelayMode getDelayMode() {
        var mode = delayMode.get();
        return mode == null ? ParticleConfig.DelayMode.Emitter : mode;
    }

    public ParticleConfig.RingBufferMode getRingBufferMode() {
        var mode = ringBufferMode.get();
        return mode == null ? ParticleConfig.RingBufferMode.Disabled : mode;
    }

    public ParticleConfig.StopAction getStopAction() {
        var action = stopAction.get();
        return action == null ? ParticleConfig.StopAction.None : action;
    }

    public ParticleConfig.ScalingMode getScalingMode() {
        var mode = scalingMode.get();
        return mode == null ? ParticleConfig.ScalingMode.Hierarchy : mode;
    }

    public ParticleConfig.EmitterVelocityMode getEmitterVelocityMode() {
        var mode = emitterVelocityMode.get();
        return mode == null ? ParticleConfig.EmitterVelocityMode.Transform : mode;
    }

    public float getGravityModifier(TileParticle particle) {
        var function = gravityModifier.get();
        if (config.getGravityMode() == ParticleConfig.GravityMode.Legacy) {
            if (!physics.isEnable()) return 0f;
            return sampleGravity(function, particle.getT(), particle);
        }
        return sampleGravity(function, particle.getEmitter().getT(), particle);
    }

    private static float sampleGravity(NumberFunction function, float t, TileParticle particle) {
        if (function instanceof Constant constant) return constant.getNumber().floatValue();
        return function.get(t, () -> particle.getMemRandom("gravity")).floatValue();
    }

    /** Clear every timeline override (fall back to authored config). Called on emitter reset. */
    public void clear() {
        startColor.clear();
        gravityModifier.clear();
        startDelay.clear();
        delayMode.clear();
        startLifetime.clear();
        startSpeed.clear();
        startSize.clear();
        startRotation.clear();
        duration.clear();
        autoPrewarm.clear();
        prewarm.clear();
        simulationSpeed.clear();
        scalingMode.clear();
        emitterVelocityMode.clear();
        customEmitterVelocity.clear();
        maxParticles.clear();
        looping.clear();
        playOnAwake.clear();
        stopAction.clear();
        ringBufferMode.clear();
        ringBufferLoopRange.clear();
        parallelUpdate.clear();
        emission.clear();
        shape.clear();
        physics.clear();
        triggers.clear();
        sizeOverLifetime.clear();
        rotationOverLifetime.clear();
        forceOverLifetime.clear();
        externalForces.clear();
        lights.clear();
        colorOverLifetime.clear();
        velocityOverLifetime.clear();
        limitVelocity.clear();
        inheritVelocity.clear();
        lifetimeByEmitterSpeed.clear();
        colorBySpeed.clear();
        sizeBySpeed.clear();
        rotationBySpeed.clear();
        noise.clear();
        uvAnimation.clear();
        lightEmission.clear();
        trails.clear();
        subEmitters.clear();
        customData.clear();
        clearRenderOverride();
    }
}
