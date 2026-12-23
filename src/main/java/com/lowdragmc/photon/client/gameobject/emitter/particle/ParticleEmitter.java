package com.lowdragmc.photon.client.gameobject.emitter.particle;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialRequirements;
import com.google.common.collect.Queues;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ColorPattern;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.math.Transform;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.fx.timeline.AnimatedPropertyType;
import com.lowdragmc.photon.client.fx.timeline.property.ConfigValueType;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.FXObjectType;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.RuntimeBinding;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.CustomDataBindings;
import com.lowdragmc.photon.client.gameobject.emitter.data.CollisionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.CustomSpace;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RibbonTrailManager;
import com.lowdragmc.photon.client.gameobject.emitter.data.SubEmitterCapacityPool;
import com.lowdragmc.photon.client.gameobject.emitter.data.SubEmitterInheritance;
import com.lowdragmc.photon.client.gameobject.emitter.data.SubEmitterSnapshot;
import com.lowdragmc.photon.client.gameobject.emitter.data.SubEmittersSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.TrailsSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.TriggersSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.ShapeTextureCache;
import com.lowdragmc.photon.client.gameobject.emitter.data.ValueSpace;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.forcefield.ForceFieldObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MultiMeshModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.VertexAnimation;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.SpawnFrame;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.AraTrailParticleRenderer;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TileParticleRenderer;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TrailParticleRenderer;
import com.lowdragmc.photon.client.render.PhotonCameraUtils;
import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.lowdragmc.photon.client.render.PhotonViewSettings;
import com.lowdragmc.photon.client.render.PhotonVatUniforms;
import com.lowdragmc.photon.client.render.PhotonWorldRenderState;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.DummyWorld;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.collision.CollisionDebug;
import com.lowdragmc.photon.client.collision.ContactMemory;
import com.lowdragmc.photon.client.collision.CollisionEvent;
import com.lowdragmc.photon.client.collision.CollisionScene;
import com.lowdragmc.photon.client.collision.CollisionWorld;
import com.lowdragmc.photon.client.collision.ColliderTarget;
import com.lowdragmc.photon.client.collision.EntityTarget;
import com.lowdragmc.photon.client.collision.BlockBoxSource;
import com.lowdragmc.photon.client.gameobject.collider.ColliderObject;
import com.lowdragmc.photon.client.gameobject.collider.CollisionGizmos;
import com.lowdragmc.photon.client.light.DynamicLightManager;
import com.lowdragmc.photon.client.light.LightProvider;
import com.lowdragmc.photon.client.light.LightSink;
import com.lowdragmc.photon.gui.editor.view.scene.SceneView;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.Camera;
import com.lowdragmc.lowdraglib2.client.utils.RenderUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import oshi.util.tuples.Pair;

import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;
import java.util.*;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.objects.Reference2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * @author KilaBash
 * @date 2023/5/25
 * @implNote ParticleEmitter
 */
@ParametersAreNonnullByDefault
public class ParticleEmitter extends Emitter {
    public static final IGuiTexture ICON = Icons.icon(Photon.MOD_ID, "particle");
    @LDLRegisterClient(name = "particle_emitter", registry = "photon:fx_object")
    public static final FXObjectType TYPE = new FXObjectType() {
        @Override
        public IFXObject create() {
            return new ParticleEmitter();
        }

        @Override
        public IGuiTexture icon() {
            return ICON;
        }

        @Override
        public int version() {
            return 2;
        }

        @Override
        public List<RuntimeBinding> runtimeBindings() {
            return RUNTIME_BINDINGS;
        }

        // custom-data channels are per-CONFIG dynamic (variable stream/channel count), so they can't live
        // in the static RUNTIME_BINDINGS / cached type-level list — enumerate them per target instance.
        @Override
        public List<AnimatedPropertyType> animatableProperties(FXObject target) {
            if (!(target instanceof ParticleEmitter emitter)) {
                return animatableProperties();
            }
            return CustomDataBindings.appendAnimatable(animatableProperties(),
                    emitter.config.additionalGPUDataSetting.customDataStreams(),
                    o -> ((ParticleEmitter) o).runtime().customData);
        }

        @Override
        public RuntimeBinding resolveRuntimeBinding(FXObject target, String path) {
            var b = super.resolveRuntimeBinding(target, path);
            return b != null ? b : CustomDataBindings.resolve(path, o -> ((ParticleEmitter) o).runtime().customData);
        }
    };

    /** Timeline-animatable config values backed by named {@link ParticleRuntime} slots (no map/reflection). */
    public static final List<RuntimeBinding> RUNTIME_BINDINGS = List.of(
            new RuntimeBinding("startDelay", "ParticleConfig.startDelay", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().startDelay),
            new RuntimeBinding("startLifetime", "ParticleConfig.startLifetime", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().startLifetime),
            new RuntimeBinding("startSpeed", "ParticleConfig.startSpeed", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().startSpeed),
            new RuntimeBinding("startSize", "ParticleConfig.startSize", ConfigValueType.NUMBER_FUNCTION3,
                    o -> ((ParticleEmitter) o).runtime().startSize),
            new RuntimeBinding("startRotation", "ParticleConfig.startRotation", ConfigValueType.NUMBER_FUNCTION3,
                    o -> ((ParticleEmitter) o).runtime().startRotation),
            new RuntimeBinding("gravityModifier", "ParticleConfig.gravityModifier", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().gravityModifier),
            new RuntimeBinding("duration", "ParticleConfig.duration", ConfigValueType.INT,
                    o -> ((ParticleEmitter) o).runtime().duration),
            new RuntimeBinding("autoPrewarm", "ParticleConfig.autoPrewarm", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().autoPrewarm),
            new RuntimeBinding("prewarm", "ParticleConfig.prewarm", ConfigValueType.INT,
                    o -> ((ParticleEmitter) o).runtime().prewarm),
            new RuntimeBinding("simulationSpeed", "ParticleConfig.simulationSpeed", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().simulationSpeed),
            new RuntimeBinding("maxParticles", "ParticleConfig.maxParticles", ConfigValueType.INT,
                    o -> ((ParticleEmitter) o).runtime().maxParticles),
            new RuntimeBinding("looping", "ParticleConfig.looping", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().looping),
            new RuntimeBinding("parallelUpdate", "ParticleConfig.parallelUpdate", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().parallelUpdate),
            new RuntimeBinding("emission.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().emission.enable),
            new RuntimeBinding("emission.emissionRate", "EmissionSetting.emissionRate", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().emission.emissionRate),
            new RuntimeBinding("emission.distanceRate", "EmissionSetting.distanceRate", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().emission.distanceRate),
            new RuntimeBinding("shape.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().shape.enable),
            new RuntimeBinding("shape.position", "NoiseSetting.position", ConfigValueType.NUMBER_FUNCTION3,
                    o -> ((ParticleEmitter) o).runtime().shape.position),
            new RuntimeBinding("shape.rotation", "NoiseSetting.rotation", ConfigValueType.NUMBER_FUNCTION3,
                    o -> ((ParticleEmitter) o).runtime().shape.rotation),
            new RuntimeBinding("shape.scale", "ShapeSetting.scale", ConfigValueType.NUMBER_FUNCTION3,
                    o -> ((ParticleEmitter) o).runtime().shape.scale),
            new RuntimeBinding("shape.randomDirectionAmount", "ShapeSetting.randomDirectionAmount", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().shape.randomDirectionAmount),
            new RuntimeBinding("shape.sphericalDirectionAmount", "ShapeSetting.sphericalDirectionAmount", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().shape.sphericalDirectionAmount),
            new RuntimeBinding("shape.randomPositionAmount", "ShapeSetting.randomPositionAmount", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().shape.randomPositionAmount),
            new RuntimeBinding("physics.enable", "PhysicsSetting.enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().physics.enable),
            new RuntimeBinding("triggers.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().triggers.enable),
            new RuntimeBinding("triggers.radiusScale", "TriggersSetting.radiusScale", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().triggers.radiusScale),
            new RuntimeBinding("physics.hasCollision", "PhysicsSetting.hasCollision", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().physics.hasCollision),
            new RuntimeBinding("physics.removedWhenCollided", "PhysicsSetting.removedWhenCollided", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().physics.removedWhenCollided),
            new RuntimeBinding("physics.friction", "PhysicsSetting.friction", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().physics.friction),
            new RuntimeBinding("physics.collidedFriction", "PhysicsSetting.collidedFriction", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().physics.collidedFriction),
            new RuntimeBinding("physics.bounceChance", "PhysicsSetting.bounceChance", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().physics.bounceChance),
            new RuntimeBinding("physics.bounceRate", "PhysicsSetting.bounceRate", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().physics.bounceRate),
            new RuntimeBinding("physics.bounceSpreadRate", "PhysicsSetting.bounceSpreadRate", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().physics.bounceSpreadRate),
            new RuntimeBinding("physics.collision.blocks", "CollisionSetting.blocks", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().physics.collision.blocks),
            new RuntimeBinding("physics.collision.fluids", "CollisionSetting.fluids", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().physics.collision.fluids),
            new RuntimeBinding("physics.collision.entities", "CollisionSetting.entities", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().physics.collision.entities),
            new RuntimeBinding("physics.collision.colliders", "CollisionSetting.colliders", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().physics.collision.colliders),
            new RuntimeBinding("physics.collision.response.dampen", "CollisionSetting.dampen", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().physics.collision.dampen),
            new RuntimeBinding("physics.collision.response.lifetimeLoss", "CollisionSetting.lifetimeLoss", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().physics.collision.lifetimeLoss),
            new RuntimeBinding("sizeOverLifetime.size", "NoiseSetting.size", ConfigValueType.NUMBER_FUNCTION3,
                    o -> ((ParticleEmitter) o).runtime().sizeOverLifetime.size),
            new RuntimeBinding("rotationOverLifetime.roll", "RotationBySpeedSetting.roll", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().rotationOverLifetime.roll),
            new RuntimeBinding("rotationOverLifetime.pitch", "RotationBySpeedSetting.pitch", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().rotationOverLifetime.pitch),
            new RuntimeBinding("rotationOverLifetime.yaw", "RotationBySpeedSetting.yaw", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().rotationOverLifetime.yaw),
            new RuntimeBinding("forceOverLifetime.force", "ForceOverLifetimeSetting.force", ConfigValueType.NUMBER_FUNCTION3,
                    o -> ((ParticleEmitter) o).runtime().forceOverLifetime.force),
            new RuntimeBinding("forceOverLifetime.randomized", "ForceOverLifetimeSetting.randomized", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().forceOverLifetime.randomized),
            new RuntimeBinding("lights.skyLight", "LightOverLifetimeSetting.skyLight", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().lights.skyLight),
            new RuntimeBinding("lights.blockLight", "LightOverLifetimeSetting.blockLight", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().lights.blockLight),
            new RuntimeBinding("startColor", "ParticleConfig.startColor", ConfigValueType.COLOR,
                    o -> ((ParticleEmitter) o).runtime().startColor),
            new RuntimeBinding("colorOverLifetime.color", "ParticleConfig.colorOverLifetime.color", ConfigValueType.COLOR,
                    o -> ((ParticleEmitter) o).runtime().colorOverLifetime.color),
            // ---- animatable enables for every ToggleGroup setting (Part 2) ----
            new RuntimeBinding("colorOverLifetime.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().colorOverLifetime.enable),
            new RuntimeBinding("sizeOverLifetime.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().sizeOverLifetime.enable),
            new RuntimeBinding("rotationOverLifetime.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().rotationOverLifetime.enable),
            new RuntimeBinding("forceOverLifetime.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().forceOverLifetime.enable),
            new RuntimeBinding("externalForces.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().externalForces.enable),
            new RuntimeBinding("externalForces.multiplier", "ExternalForcesSetting.multiplier", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().externalForces.multiplier),
            new RuntimeBinding("lights.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().lights.enable),
            new RuntimeBinding("velocityOverLifetime.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().velocityOverLifetime.enable),
            new RuntimeBinding("limitVelocity.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().limitVelocity.enable),
            new RuntimeBinding("limitVelocity.separateAxes", "LimitVelocitySetting.separateAxes", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().limitVelocity.separateAxes),
            new RuntimeBinding("limitVelocity.limit", "LimitVelocitySetting.limit", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().limitVelocity.limit),
            new RuntimeBinding("limitVelocity.limitAxes", "LimitVelocitySetting.limitAxes", ConfigValueType.NUMBER_FUNCTION3,
                    o -> ((ParticleEmitter) o).runtime().limitVelocity.limitAxes),
            new RuntimeBinding("limitVelocity.dampen", "LimitVelocitySetting.dampen", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().limitVelocity.dampen),
            new RuntimeBinding("limitVelocity.drag", "LimitVelocitySetting.drag", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().limitVelocity.drag),
            new RuntimeBinding("limitVelocity.multiplyDragBySize", "LimitVelocitySetting.multiplyDragBySize", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().limitVelocity.multiplyDragBySize),
            new RuntimeBinding("limitVelocity.multiplyDragByVelocity", "LimitVelocitySetting.multiplyDragByVelocity", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().limitVelocity.multiplyDragByVelocity),
            new RuntimeBinding("inheritVelocity.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().inheritVelocity.enable),
            new RuntimeBinding("lifetimeByEmitterSpeed.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().lifetimeByEmitterSpeed.enable),
            new RuntimeBinding("colorBySpeed.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().colorBySpeed.enable),
            new RuntimeBinding("sizeBySpeed.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().sizeBySpeed.enable),
            new RuntimeBinding("rotationBySpeed.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().rotationBySpeed.enable),
            new RuntimeBinding("noise.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().noise.enable),
            new RuntimeBinding("uvAnimation.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().uvAnimation.enable),
            new RuntimeBinding("lightEmission.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().lightEmission.enable),
            new RuntimeBinding("lightEmission.color", "LightEmissionSetting.color", ConfigValueType.COLOR,
                    o -> ((ParticleEmitter) o).runtime().lightEmission.color),
            new RuntimeBinding("lightEmission.intensity", "LightEmissionSetting.intensity", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().lightEmission.intensity),
            new RuntimeBinding("lightEmission.range", "LightEmissionSetting.range", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().lightEmission.range),
            new RuntimeBinding("trails.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().trails.enable),
            new RuntimeBinding("subEmitters.enable", "enable", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().subEmitters.enable),
            // ---- migrated setting values (Part 1) ----
            new RuntimeBinding("velocityOverLifetime.linear", "VelocityOverLifetimeSetting.linear", ConfigValueType.NUMBER_FUNCTION3,
                    o -> ((ParticleEmitter) o).runtime().velocityOverLifetime.linear),
            new RuntimeBinding("velocityOverLifetime.orbital", "VelocityOverLifetimeSetting.orbital", ConfigValueType.NUMBER_FUNCTION3,
                    o -> ((ParticleEmitter) o).runtime().velocityOverLifetime.orbital),
            new RuntimeBinding("velocityOverLifetime.offset", "VelocityOverLifetimeSetting.offset", ConfigValueType.NUMBER_FUNCTION3,
                    o -> ((ParticleEmitter) o).runtime().velocityOverLifetime.offset),
            new RuntimeBinding("velocityOverLifetime.radial", "VelocityOverLifetimeSetting.radial", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().velocityOverLifetime.radial),
            new RuntimeBinding("velocityOverLifetime.speedModifier", "VelocityOverLifetimeSetting.speedModifier", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().velocityOverLifetime.speedModifier),
            new RuntimeBinding("inheritVelocity.multiply", "InheritVelocitySetting.multiply", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().inheritVelocity.multiply),
            new RuntimeBinding("lifetimeByEmitterSpeed.multiplier", "LifetimeByEmitterSpeedSetting.multiplier", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().lifetimeByEmitterSpeed.multiplier),
            new RuntimeBinding("colorBySpeed.color", "ColorBySpeedSetting.color", ConfigValueType.COLOR,
                    o -> ((ParticleEmitter) o).runtime().colorBySpeed.color),
            new RuntimeBinding("sizeBySpeed.size", "NoiseSetting.size", ConfigValueType.NUMBER_FUNCTION3,
                    o -> ((ParticleEmitter) o).runtime().sizeBySpeed.size),
            new RuntimeBinding("rotationBySpeed.roll", "RotationBySpeedSetting.roll", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().rotationBySpeed.roll),
            new RuntimeBinding("rotationBySpeed.pitch", "RotationBySpeedSetting.pitch", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().rotationBySpeed.pitch),
            new RuntimeBinding("rotationBySpeed.yaw", "RotationBySpeedSetting.yaw", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().rotationBySpeed.yaw),
            new RuntimeBinding("noise.strength", "NoiseSetting.strength", ConfigValueType.NUMBER_FUNCTION3,
                    o -> ((ParticleEmitter) o).runtime().noise.strength),
            new RuntimeBinding("noise.frequency", "NoiseSetting.frequency", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().noise.frequency),
            new RuntimeBinding("noise.scrollSpeed", "NoiseSetting.scrollSpeed", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().noise.scrollSpeed),
            new RuntimeBinding("noise.damping", "NoiseSetting.damping", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().noise.damping),
            new RuntimeBinding("noise.octaves", "NoiseSetting.octaves", ConfigValueType.INT,
                    o -> ((ParticleEmitter) o).runtime().noise.octaves),
            new RuntimeBinding("noise.octaveMultiplier", "NoiseSetting.octaveMultiplier", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().noise.octaveMultiplier),
            new RuntimeBinding("noise.octaveScale", "NoiseSetting.octaveScale", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().noise.octaveScale),
            new RuntimeBinding("noise.position", "NoiseSetting.position", ConfigValueType.NUMBER_FUNCTION3,
                    o -> ((ParticleEmitter) o).runtime().noise.position),
            new RuntimeBinding("noise.rotation", "NoiseSetting.rotation", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().noise.rotation),
            new RuntimeBinding("noise.size", "NoiseSetting.size", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().noise.size),
            new RuntimeBinding("uvAnimation.frameOverTime", "UVAnimationSetting.frameOverTime", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().uvAnimation.frameOverTime),
            new RuntimeBinding("uvAnimation.startFrame", "UVAnimationSetting.startFrame", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().uvAnimation.startFrame),
            new RuntimeBinding("uvAnimation.cycle", "UVAnimationSetting.cycle", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().uvAnimation.cycle),
            new RuntimeBinding("uvAnimation.fps", "UVAnimationSetting.fps", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().uvAnimation.fps),
            new RuntimeBinding("uvAnimation.rowIndex", "UVAnimationSetting.rowIndex", ConfigValueType.INT,
                    o -> ((ParticleEmitter) o).runtime().uvAnimation.rowIndex),
            new RuntimeBinding("trails.ratio", "TrailsSetting.ratio", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().trails.ratio),
            new RuntimeBinding("trails.lifetime", "TrailsSetting.lifetime", ConfigValueType.NUMBER_FUNCTION,
                    o -> ((ParticleEmitter) o).runtime().trails.lifetime),
            new RuntimeBinding("trails.ribbonCount", "TrailsSetting.ribbonCount", ConfigValueType.INT,
                    o -> ((ParticleEmitter) o).runtime().trails.ribbonCount),
            new RuntimeBinding("trails.attachRibbonsToTransform", "TrailsSetting.attachRibbonsToTransform", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().trails.attachRibbonsToTransform),
            new RuntimeBinding("trails.worldSpace", "TrailsSetting.worldSpace", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().trails.worldSpace),
            new RuntimeBinding("trails.dieWithParticles", "TrailsSetting.dieWithParticles", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().trails.dieWithParticles),
            new RuntimeBinding("trails.sizeAffectsWidth", "TrailsSetting.sizeAffectsWidth", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().trails.sizeAffectsWidth),
            new RuntimeBinding("trails.sizeAffectsLifetime", "TrailsSetting.sizeAffectsLifetime", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().trails.sizeAffectsLifetime),
            new RuntimeBinding("trails.inheritParticleColor", "TrailsSetting.inheritParticleColor", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().trails.inheritParticleColor),
            new RuntimeBinding("trails.colorOverLifetime", "TrailsSetting.colorOverLifetime", ConfigValueType.COLOR,
                    o -> ((ParticleEmitter) o).runtime().trails.colorOverLifetime),
            // ---- render settings (pass-level: animating any of these gives the emitter its own override
            //      pass; only per-frame-read fields with no GL baking are exposed — see ParticleRendererSetting.Runtime)
            new RuntimeBinding("renderer.sortingLayer", "photon.emitter.config.renderer.sortingLayer", ConfigValueType.INT,
                    o -> ((ParticleEmitter) o).runtime().renderer.sortingLayer),
            new RuntimeBinding("renderer.orderInLayer", "photon.emitter.config.renderer.orderInLayer", ConfigValueType.INT,
                    o -> ((ParticleEmitter) o).runtime().renderer.orderInLayer),
            new RuntimeBinding("renderer.sortingFudge", "photon.emitter.config.renderer.sortingFudge", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().renderer.sortingFudge),
            new RuntimeBinding("renderer.sortByDistance", "photon.emitter.config.renderer.sortByDistance", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().renderer.sortByDistance),
            new RuntimeBinding("renderer.useGPUInstance", "ParticleRendererSetting.useGPUInstance", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().renderer.useGPUInstance),
            new RuntimeBinding("renderer.velocityScale", "photon.emitter.config.renderer.renderMode.stretchedBillboard.velocityScale", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().renderer.velocityScale),
            new RuntimeBinding("renderer.lengthScale", "photon.emitter.config.renderer.renderMode.stretchedBillboard.lengthScale", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().renderer.lengthScale),
            new RuntimeBinding("renderer.cameraVelocityScale", "ParticleRendererSetting.cameraVelocityScale", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().renderer.cameraVelocityScale),
            new RuntimeBinding("renderer.maxParticleSize", "ParticleRendererSetting.maxParticleSize", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().renderer.maxParticleSize),
            new RuntimeBinding("renderer.freeformStretching", "ParticleRendererSetting.freeformStretching", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().renderer.freeformStretching),
            new RuntimeBinding("renderer.rotateWithStretchDirection", "ParticleRendererSetting.rotateWithStretchDirection", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().renderer.rotateWithStretchDirection),
            new RuntimeBinding("renderer.writeCustomMask", "photon.emitter.config.renderer.writeCustomMask", ConfigValueType.BOOL,
                    o -> ((ParticleEmitter) o).runtime().renderer.writeCustomMask),
            new RuntimeBinding("renderer.maskAlphaCutoff", "photon.emitter.config.renderer.maskAlphaCutoff", ConfigValueType.FLOAT,
                    o -> ((ParticleEmitter) o).runtime().renderer.maskAlphaCutoff));

    @Persisted(subPersisted = true)
    public final ParticleConfig config;

    /** Per-instance runtime layer: named override slots (timeline-driven) over the immutable config. */
    private ParticleRuntime runtime;

    /** Below this queue size, parallelStream scheduling overhead outweighs the win — stay serial. */
    private static final int PARALLEL_UPDATE_MIN_PARTICLES = 128;
    /** Safety upper bound on ticks simulated by {@code autoPrewarm} (60s at 20 TPS). */
    private static final int MAX_AUTO_PREWARM_TICKS = 1200;

    public enum PlaybackState {
        Playing,
        Paused,
        Stopped
    }

    // runtime
    protected boolean hasFirstUpdate = false;
    protected boolean playbackInitialized = false;
    protected PlaybackState playbackState = PlaybackState.Playing;
    protected boolean authoredEmissionActive = true;
    protected boolean stopPending = false;
    protected boolean stopActionFired = false;
    protected float emitterDelayRemaining = 0f;
    protected boolean emitterDelayInitialized = false;
    @Getter @Setter
    protected float accumulatedDistance = 0;
    /** Fractional credit carry for {@code EmissionSetting.DistanceMode.Density}. */
    @Getter @Setter
    protected float distanceEmissionRemainder = 0;
    /** Fractional carry of the time-based emission rate, so a scaled {@code dt} emits whole particles. */
    @Getter @Setter
    protected float emissionRateAccum = 0;
    // Identity-keyed: PhotonFXRenderPass.hashCode reflects mutable RendererSetting fields (e.g. customMask).
    // Insertion-ordered, so passes that tie in sorting draw in the same order every session.
    @Getter
    protected final Map<PhotonFXRenderPass, Queue<IParticle>> particles = new Reference2ObjectLinkedOpenHashMap<>();
    public final Queue<IParticle> waitToAdded = Queues.newArrayDeque();
    protected int particleBatchCount = 1;
    protected int particleBatchCursor = 0;
    private final FloatArrayList birthFractionScratch = new FloatArrayList();
    @Nullable
    private Runnable onStopped;
    private final List<Consumer<ParticleEmitter>> stopListeners = new CopyOnWriteArrayList<>();
    @Nullable
    private ParticleEmitter subEmitterTemplate;
    @Getter @Setter
    private int subEmitterSpawnDepth = 0;
    @Getter @Setter
    @Nullable
    private SubEmitterInheritance subEmitterInheritance;
    @Nullable
    private RibbonTrailManager ribbonTrailManager;

    public RibbonTrailManager ribbonTrails() {
        if (ribbonTrailManager == null) {
            ribbonTrailManager = new RibbonTrailManager();
        }
        return ribbonTrailManager;
    }

    public void setSubEmitterTemplate(@Nullable ParticleEmitter template) {
        if (this.subEmitterTemplate == template) return;
        if (this.subEmitterTemplate != null) {
            SubEmitterCapacityPool.unregister(this.subEmitterTemplate, this);
        }
        this.subEmitterTemplate = template;
        if (template != null) {
            SubEmitterCapacityPool.register(template, this);
        }
    }

    private int effectiveMaxParticles(int rawMax) {
        if (rawMax <= 0 || subEmitterTemplate == null) return rawMax;
        var host = getScene() instanceof FXRuntime fxRuntime ? fxRuntime.getHost() : null;
        return Math.max(0, rawMax - SubEmitterCapacityPool.occupiedByOthers(subEmitterTemplate, this,
                host != null ? host.tickCount() : -1));
    }

    public ParticleEmitter() {
        this(new ParticleConfig());
    }

    public ParticleEmitter(ParticleConfig config) {
        this.config = config;
    }

    /** This emitter's per-instance runtime layer (lazily created; timeline overrides live here). */
    public ParticleRuntime runtime() {
        if (runtime == null) {
            runtime = new ParticleRuntime(config);
        }
        return runtime;
    }

    @Override
    public IGuiTexture getIcon() {
        return ICON;
    }

    @Override
    public FXObjectType getFXObjectType() {
        return TYPE;
    }

    @Override
    public ParticleEmitter shallowCopy() {
        return new ParticleEmitter(config);
    }

    /**
     * The groups {@link #bakeBatches} draws, warmed the way it chooses them (see {@link Emitter#preloadGroup}), and the
     * effects the sub-emitters spawn. Reads the config's renderer: a definition is never played, so no timeline has
     * written a slot.
     */
    @Override
    public void preload(PreloadContext context) {
        var renderer = config.defaultRenderRuntime;
        if (renderer.getRenderMode() != ParticleRendererSetting.Mode.None) {
            var toggled = context.isAnimated(this, "renderer.useGPUInstance");
            var mask = renderer.isWriteCustomMask() || context.isAnimated(this, "renderer.writeCustomMask");
            context.onRenderThread(() -> {
                // the model decides the variant, and loading it — with its pose table, which the CPU path
                // poses from too — is part of the first play
                var model = renderer.getRenderMode() == ParticleRendererSetting.Mode.Model;
                var tangent = model && renderer.isTangent();
                var variants = new LinkedHashSet<PhotonPipelines.InstancedVariant>();
                var source = model ? renderer.getModelSource() : null;
                var multi = source == null ? null : source.asMultiMesh();
                if (multi != null && multi.meshCount() > 1) {
                    // each sub-mesh is drawn — and may be posed — on its own
                    for (int i = 0; i < multi.meshCount(); i++) {
                        var sub = multi.meshAt(i);
                        var vat = TileParticleRenderer.vertexAnimationFor(sub, sub.getMesh()) != null;
                        variants.add(tileVariant(true, tangent, vat));
                    }
                } else {
                    if (source != null) source.getMesh();
                    variants.add(tileVariant(model, tangent, model && TileParticleRenderer.vertexAnimationOf(renderer) != null));
                }
                var instanced = renderer.isUseGPUInstance() || toggled;
                var cpu = !renderer.isUseGPUInstance() || toggled;
                if (!instanced) {
                    preloadGroup(context, renderer, config.additionalGPUDataSetting, geometryMode(), null, true, true,
                            mask);
                } else {
                    for (var variant : variants) {
                        preloadGroup(context, renderer, config.additionalGPUDataSetting, geometryMode(), variant, cpu,
                                true, mask);
                        cpu = false; // the CPU pipelines are the same for every variant
                    }
                }
            });
        }
        var trails = config.trails;
        if (trails.isEnable() || context.isAnimated(this, "trails.enable")) {
            if (trails.getTrailType() == TrailsSetting.TrailType.ARA_TRAIL) {
                var ara = trails.araConfig;
                var tube = ara.section.isEnable();
                var instanced = ara.defaultRenderRuntime.isUseGPUInstance()
                        && (tube || !(ara.highQualityCorners && ara.alignment != AraTrailConfig.TrailAlignment.Local));
                // the bake writes the mask of any flagged renderer, the embedded ones included
                preloadGroup(context, ara.defaultRenderRuntime, ara.additionalGPUDataSetting, PrimitiveTopology.TRIANGLES,
                        instanced ? tube ? PhotonPipelines.InstancedVariant.ARA_TUBE : PhotonPipelines.InstancedVariant.ARA
                                : null, !instanced, false, ara.defaultRenderRuntime.isWriteCustomMask());
            } else {
                var instanced = trails.config.defaultRenderRuntime.isUseGPUInstance();
                preloadGroup(context, trails.config.defaultRenderRuntime, trails.config.additionalGPUDataSetting,
                        PrimitiveTopology.TRIANGLE_STRIP,
                        instanced ? PhotonPipelines.InstancedVariant.TRAIL : null, !instanced, false,
                        trails.config.defaultRenderRuntime.isWriteCustomMask());
            }
        }
        var shapeTexture = config.shape.getTexture();
        if (shapeTexture.isEnable() && shapeTexture.getTexture() != null
                && (config.shape.isEnable() || context.isAnimated(this, "shape.enable"))) {
            var location = shapeTexture.getTexture();
            context.offThread(() -> ShapeTextureCache.preload(location));
        }
        if (config.subEmitters.isEnable() || context.isAnimated(this, "subEmitters.enable")) {
            for (var subEmitter : config.subEmitters.getEmitters()) {
                if (subEmitter.getTargetType() == SubEmittersSetting.TargetType.Resource
                        && subEmitter.getFxLocation() != null) {
                    context.fx(subEmitter.getFxLocation());
                }
            }
        }
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        super.buildConfigurator(father);
        config.buildConfigurator(father);
        MaterialRequirements.addRow(father, config.renderer::getMaterials, config.additionalGPUDataSetting, true,
                config.renderer::isUseGPUInstance, config.renderer::setUseGPUInstance);
    }

    protected TileParticle createNewParticle() {
        return new TileParticle(this, config);
    }

    protected TileParticle createNewParticle(@Nullable EmitParams params) {
        return new TileParticle(this, config, params);
    }

    @Override
    public float simulationTimeScale() {
        if (playbackState == PlaybackState.Paused) {
            return 0f;
        }
        return timeScale() * Math.max(0f, runtime().simulationSpeed.get());
    }

    @Override
    public int getStartDelay() {
        if (runtime().getDelayMode() != ParticleConfig.DelayMode.Emitter) {
            return 0;
        }
        return Math.max(0, Math.round(runtime().startDelay.get().get(0f, () -> 0f).floatValue()));
    }

    @Override
    protected boolean isEmitting() {
        if (!isActive()) {
            return false;
        }
        if (playbackState == PlaybackState.Stopped) {
            return getParticleAmount() != 0;
        }
        return !removed || getParticleAmount() != 0;
    }

    /** Read-only identity fallbacks for world simulation space (never mutated by callers). */
    private static final Matrix4f IDENTITY = new Matrix4f();

    /** Cached scaling-mode matrices for this emitter, keyed on the transform matrix instance + mode. */
    private record ScalingFrame(Matrix4f source, ParticleConfig.ScalingMode mode,
                                Matrix4f toFx, Matrix4f toLocal, Vector3f scale) {
    }

    @Nullable
    private volatile ScalingFrame cachedScalingFrame;

    private static float safeReciprocal(float v) {
        if (Math.abs(v) < 1e-6f || !Float.isFinite(v)) return 0f;
        float r = 1f / v;
        return Float.isFinite(r) ? r : 0f;
    }

    /** In FX space. */
    private ScalingFrame scalingFrame() {
        var source = fxLocalToWorld();
        var mode = runtime().getScalingMode();
        var cached = cachedScalingFrame;
        if (cached != null && cached.source == source && cached.mode == mode) {
            return cached;
        }
        ScalingFrame built;
        if (mode == ParticleConfig.ScalingMode.Hierarchy) {
            built = new ScalingFrame(source, mode, source, fxWorldToLocal(), transform().scale());
        } else {
            var pos = source.getTranslation(new Vector3f());
            var rot = transform().rotation();
            var scale = mode == ParticleConfig.ScalingMode.Local
                    ? new Vector3f(transform().localScale())
                    : new Vector3f(1f, 1f, 1f);
            var toFx = new Matrix4f().translationRotateScale(pos, rot, scale);
            var toLocal = new Matrix4f()
                    .scaling(safeReciprocal(scale.x), safeReciprocal(scale.y), safeReciprocal(scale.z))
                    .rotate(new Quaternionf(rot).conjugate())
                    .translate(-pos.x, -pos.y, -pos.z);
            built = new ScalingFrame(source, mode, toFx, toLocal, scale);
        }
        cachedScalingFrame = built;
        return built;
    }

    /**
     * Emitter-to-world matrix respecting {@link ParticleConfig.ScalingMode} (Hierarchy, Local, or Shape unit-scale).
     * @deprecated Photon no longer calls this; use {@link #getEffectiveEmitterToFx} with {@link #getFxOrigin}, which
     * stays exact far from the world origin.
     */
    @Deprecated
    public Matrix4f getEffectiveEmitterToWorld() {
        return isFxOriginZero() ? scalingFrame().toFx : fxToWorldMatrix(scalingFrame().toFx);
    }

    /**
     * World-to-emitter matrix respecting {@link ParticleConfig.ScalingMode}.
     * @deprecated Photon no longer calls this; use {@link #getEffectiveEmitterFxToLocal}.
     */
    @Deprecated
    public Matrix4f getEffectiveEmitterWorldToLocal() {
        return isFxOriginZero() ? scalingFrame().toLocal : worldToFxMatrix(scalingFrame().toLocal);
    }

    /** {@link #getEffectiveEmitterToWorld()} into FX space. Read-only. */
    public Matrix4f getEffectiveEmitterToFx() {
        return scalingFrame().toFx;
    }

    /** {@link #getEffectiveEmitterWorldToLocal()} from FX space. Read-only. */
    public Matrix4f getEffectiveEmitterFxToLocal() {
        return scalingFrame().toLocal;
    }

    /** {@code toFx} followed by the move from FX space to world space, as a new matrix. */
    private Matrix4f fxToWorldMatrix(Matrix4f toFx) {
        return new Matrix4f().translation((float) fxOriginX(), (float) fxOriginY(), (float) fxOriginZ()).mul(toFx);
    }

    /** The move from world space to FX space followed by {@code fromFx}, as a new matrix. */
    private Matrix4f worldToFxMatrix(Matrix4f fromFx) {
        return new Matrix4f(fromFx).translate((float) -fxOriginX(), (float) -fxOriginY(), (float) -fxOriginZ());
    }

    /** Effective emitter scale applied to particle sizes under {@link ParticleConfig.ScalingMode}. */
    public Vector3f getEffectiveEmitterScale() {
        return new Vector3f(scalingFrame().scale);
    }

    /** Whether particles simulate in world space: World, or a space that falls back to it (see {@link #resolveSimSpaceTransform}). */
    public boolean simulatesInWorldSpace() {
        return config.getSimulationSpace() != ParticleConfig.Space.Local && resolveSimSpaceTransform() == null;
    }

    /**
     * Resolve the transform defining this emitter's simulation space, or null for world space (identity).
     * Custom space falls back to world space while the referenced transform is unresolved.
     */
    @Nullable
    protected Transform resolveSimSpaceTransform() {
        var space = config.getSimulationSpace();
        // null-guard: unknown enum names deserialize to null (legacy data)
        if (space == null || space == ParticleConfig.Space.World) {
            return null;
        }
        if (space == ParticleConfig.Space.Local) {
            return transform();
        }
        return config.customSpace.getTransform(getScene());
    }

    /** Cache for {@link #currentFxSpawnFrame()}, keyed on the matrix instances it was built from. */
    @Nullable
    private SpawnFrame cachedSpawnFrame;
    @Nullable
    private Matrix4f cachedFrameEmitterToFx;
    @Nullable
    private Matrix4f cachedFrameSimToFx;

    /**
     * The {@link SpawnFrame} particles emitted right now should be born into, or {@code null} in Local
     * simulation space (where the emitter's frame IS simulation space, so no conversion is needed).
     *
     * <p>Shared by every particle emitted while the emitter has not moved: {@link Transform} rebuilds
     * its cached matrices <b>as new instances</b> whenever the transform changes, so comparing the two
     * source matrices by reference is an exact staleness check — an emitter that moves gets a fresh
     * frame on its very next particle, exactly as if each particle had read the live matrices itself.
     *
     * @deprecated Photon no longer calls this; use {@link #currentFxSpawnFrame}.
     */
    @Deprecated
    @Nullable
    public SpawnFrame currentSpawnFrame() {
        var frame = currentFxSpawnFrame();
        if (frame == null || isFxOriginZero() || !simulatesInWorldSpace()) return frame;
        return frame.withOriginOffset((float) fxOriginX(), (float) fxOriginY(), (float) fxOriginZ());
    }

    /** {@link #currentSpawnFrame()} as particles store it: in World space relative to the effect's FX origin. */
    @Nullable
    public SpawnFrame currentFxSpawnFrame() {
        if (config.getSimulationSpace() == ParticleConfig.Space.Local) {
            return null;
        }
        var frame = scalingFrame();
        var emitterToFx = frame.toFx;
        var simToFx = getSimToFx();
        if (cachedSpawnFrame != null
                && cachedFrameEmitterToFx == emitterToFx
                && cachedFrameSimToFx == simToFx) {
            return cachedSpawnFrame;
        }
        cachedFrameEmitterToFx = emitterToFx;
        cachedFrameSimToFx = simToFx;
        cachedSpawnFrame = new SpawnFrame(emitterToFx, frame.toLocal,
                getFxToSim(), simToFx);
        return cachedSpawnFrame;
    }

    @Override
    public Matrix4f getSimToWorld() {
        if (isFxOriginZero()) return getSimToFx();
        var simToFx = getSimToFx();
        return simToFx == IDENTITY ? IDENTITY : fxToWorldMatrix(simToFx);
    }

    @Override
    public Matrix4f getWorldToSim() {
        if (isFxOriginZero()) return getFxToSim();
        var fxToSim = getFxToSim();
        return fxToSim == IDENTITY ? IDENTITY : worldToFxMatrix(fxToSim);
    }

    @Override
    public Matrix4f getSimToFx() {
        if (config.getSimulationSpace() == ParticleConfig.Space.Local) {
            return scalingFrame().toFx;
        }
        var simSpace = resolveSimSpaceTransform();
        return simSpace == null ? IDENTITY : FXObject.fxLocalToWorld(simSpace, this);
    }

    @Override
    public Matrix4f getFxToSim() {
        if (config.getSimulationSpace() == ParticleConfig.Space.Local) {
            return scalingFrame().toLocal;
        }
        var simSpace = resolveSimSpaceTransform();
        return simSpace == null ? IDENTITY : FXObject.fxWorldToLocal(simSpace, this);
    }

    @Override
    public Vector3f getSimSpaceScale() {
        if (config.getSimulationSpace() == ParticleConfig.Space.Local) {
            return new Vector3f(scalingFrame().scale);
        }
        var simSpace = resolveSimSpaceTransform();
        return simSpace == null ? new Vector3f(1) : simSpace.scale();
    }

    @Override
    public Quaternionf getSimSpaceRotation() {
        var simSpace = resolveSimSpaceTransform();
        return simSpace == null ? new Quaternionf() : simSpace.rotation();
    }

    /** Set from code; outlives {@link #reset()} and wins over the config value and its timeline track. */
    @Nullable
    private Vector3f scriptEmitterVelocity;

    /** Programmatically override the emitter velocity used when {@code emitterVelocityMode == Custom} (blocks/second). */
    public void setCustomEmitterVelocity(Vector3f blocksPerSecond) {
        scriptEmitterVelocity = new Vector3f(blocksPerSecond);
    }

    /** Programmatically override the emitter velocity used when {@code emitterVelocityMode == Custom} (blocks/second). */
    public void setCustomEmitterVelocity(float vx, float vy, float vz) {
        scriptEmitterVelocity = new Vector3f(vx, vy, vz);
    }

    /** Back to the configured custom velocity. */
    public void clearCustomEmitterVelocity() {
        scriptEmitterVelocity = null;
    }

    @Override
    protected void shiftFxSpace(float dx, float dy, float dz) {
        super.shiftFxSpace(dx, dy, dz);
        // in World space it is FX space's own origin, which stays at zero
        if (simOriginValid && !simulatesInWorldSpace()) simOrigin.add(dx, dy, dz);
        cachedSpawnFrame = null;
        cachedFrameEmitterToFx = null;
        cachedFrameSimToFx = null;
        for (var queue : particles.values()) {
            for (var particle : queue) {
                particle.shiftFxSpace(dx, dy, dz);
                // one that came in some other way: the effect goes back to the world origin at the next tick
                holdWorldOriginFor(particle);
            }
        }
        for (var particle : waitToAdded) particle.shiftFxSpace(dx, dy, dz);
    }

    @Override
    protected void onTickBegin() {
        super.onTickBegin();
        var velMode = runtime().getEmitterVelocityMode();
        if (velMode == ParticleConfig.EmitterVelocityMode.Custom) {
            var custom = scriptEmitterVelocity != null ? scriptEmitterVelocity : runtime().customEmitterVelocity.get();
            if (custom != null) {
                velocity.set(custom).mul(0.05f);
            } else {
                velocity.zero();
            }
        } else if (velMode == ParticleConfig.EmitterVelocityMode.Entity) {
            var executor = getEffectExecutor();
            var owner = executor == null ? null : executor.owner();
            if (owner != null) {
                // how far it really moved this tick: delta movement still carries gravity for an entity standing still
                float vx = (float) (owner.getX() - owner.xo);
                float vy = (float) (owner.getY() - owner.yo);
                float vz = (float) (owner.getZ() - owner.zo);
                float ts = simulationTimeScale();
                if (ts > 1e-6f) {
                    velocity.set(vx / ts, vy / ts, vz / ts);
                } else {
                    velocity.zero();
                }
            }
        }
        // Transform's lazy matrix caches are not synchronized; warm them on the game thread
        // before particles may update via parallelStream.
        transform().localToWorldMatrix();
        transform().worldToLocalMatrix();
        fxLocalToWorld();
        fxWorldToLocal();
        scalingFrame();
        var simSpace = resolveSimSpaceTransform();
        if (simSpace != null) {
            simSpace.localToWorldMatrix();
            simSpace.worldToLocalMatrix();
            FXObject.fxLocalToWorld(simSpace);
            FXObject.fxWorldToLocal(simSpace);
            simSpace.scale();
            simSpace.rotation();
        }
        warmCustomSpaces();
        var araConfig = config.trails.araConfig;
        if (araConfig.physicsSetting.gravitySpace == ValueSpace.Custom) {
            CustomSpace.warm(araConfig.physicsSetting.gravityCustomSpace, getScene());
        }
        if (araConfig.space == AraTrailConfig.TrailSpace.Custom) {
            CustomSpace.warm(araConfig.customSpace, getScene());
        }
        activeForceFields = gatherForceFields();
        collisionScene = buildCollisionScene();
        activeTriggerColliders = gatherTriggerColliders();
        runtime().noise.syncScrollOrigin();
        for (var queue : particles.values()) {
            for (var particle : queue) {
                particle.syncOrigin();
            }
        }
    }

    /** Immutable per-tick snapshot of the force fields affecting this emitter (read concurrently
     *  by parallel particle updates; see {@link #gatherForceFields}). */
    private List<ForceFieldObject> activeForceFields = List.of();

    /** Sub-emitter spawns from particle updates (possibly on workers), drained in particle order at the end of the tick. */
    private final Queue<Deferred> pendingSubEmitterSpawns = new ConcurrentLinkedQueue<>();

    private record Deferred(long order, @Nullable TileParticle birthOf, Runnable action) {
    }

    /** Sub-emitter effects this emitter started; they end with it instead of outliving it. */
    private final List<FXRuntime> spawnedRuntimes = new ArrayList<>();
    private int pruneSpawnedAt = 64;

    public void trackSpawnedRuntime(FXRuntime runtime) {
        if (hasEnded() && loopsForever(runtime)) {
            runtime.destroy(false);
        }
        if (spawnedRuntimes.size() >= pruneSpawnedAt) {
            spawnedRuntimes.removeIf(spawned -> !spawned.isValid());
            pruneSpawnedAt = Math.max(64, spawnedRuntimes.size() * 2);
        }
        spawnedRuntimes.add(runtime);
    }

    /** Runtimes this emitter's sub-emitters started and still holds, oldest first. */
    public List<FXRuntime> getSpawnedRuntimes() {
        return Collections.unmodifiableList(spawnedRuntimes);
    }

    /** Forced: drop them now. Otherwise only the ones that would never finish wind down; one-shots play out. */
    private void releaseSpawnedRuntimes(boolean force) {
        if (spawnedRuntimes.isEmpty()) return;
        for (var spawned : spawnedRuntimes) {
            if (force) {
                spawned.destroy(true);
            } else if (spawned.isValid() && loopsForever(spawned)) {
                spawned.destroy(false);
            }
        }
        spawnedRuntimes.clear();
    }

    private static boolean loopsForever(FXRuntime runtime) {
        for (var object : runtime.objects.values()) {
            if (object instanceof IParticleEmitter emitter && emitter.isLooping()) return true;
        }
        return false;
    }

    public void scheduleSubEmitterSpawn(Runnable spawn) {
        scheduleSubEmitterSpawn(Long.MAX_VALUE, spawn);
    }

    /** @param order a particle's {@code nextSpawnOrder()}: lower runs first */
    public void scheduleSubEmitterSpawn(long order, Runnable spawn) {
        scheduleSubEmitterSpawn(order, null, spawn);
    }

    /** @param birthOf the particle whose birth this spawn is for, kept through a prewarm while it lives */
    public void scheduleSubEmitterSpawn(long order, @Nullable TileParticle birthOf, Runnable spawn) {
        pendingSubEmitterSpawns.add(new Deferred(order, birthOf, spawn));
    }

    /** Spawns of the prewarm's unseen ticks: one-shot events are gone by now, births wait for their particle. */
    private void holdPrewarmSpawns() {
        for (Deferred deferred; (deferred = pendingSubEmitterSpawns.poll()) != null; ) {
            if (deferred.birthOf() != null) {
                if (prewarmBirths == null) prewarmBirths = new ArrayList<>();
                prewarmBirths.add(deferred);
            }
        }
    }

    private boolean deferredFailed;
    private boolean prewarmHidden;
    @Nullable
    private List<Deferred> prewarmBirths;
    /** Removed with force: what is still queued, even mid-drain, is dropped. */
    private boolean forceRemoved;

    private void drainInOrder(Queue<Deferred> queue) {
        if (queue.isEmpty()) return;
        var batch = new ArrayList<Deferred>(queue.size());
        for (Deferred deferred; (deferred = queue.poll()) != null; ) batch.add(deferred);
        batch.sort(Comparator.comparingLong(Deferred::order));
        for (var deferred : batch) {
            if (forceRemoved) return;
            // a listener or sub-emitter that throws must not take the game down with it
            try {
                deferred.action().run();
            } catch (RuntimeException e) {
                if (!deferredFailed) {
                    deferredFailed = true;
                    Photon.LOGGER.error("A collision listener or sub-emitter spawn of {} failed; later failures are not logged", getName(), e);
                }
            }
        }
    }

    public List<ForceFieldObject> getActiveForceFields() {
        return activeForceFields;
    }

    private List<ForceFieldObject> gatherForceFields() {
        if (!runtime().externalForces.isEnable() || !(getScene() instanceof FXRuntime fxRuntime)) {
            return List.of();
        }
        var setting = config.externalForces;
        List<ForceFieldObject> list = null;
        for (var object : fxRuntime.reachableObjects()) {
            if (object instanceof ForceFieldObject field && field.isActive() && !field.isRemoved()
                    && setting.isInfluencedBy(field)) {
                // warm the field's transform caches for the parallel particle updates
                field.transform().localToWorldMatrix();
                field.transform().worldToLocalMatrix();
                field.fxLocalToWorld();
                field.fxWorldToLocal();
                field.transform().rotation();
                if (list == null) {
                    list = new ArrayList<>();
                }
                list.add(field);
            }
        }
        return list == null ? List.of() : List.copyOf(list);
    }

    /** Everything this emitter's particles collide with this tick; null while collision is off. */
    @Nullable
    private CollisionScene collisionScene;
    @Nullable
    private CollisionWorld collisionWorld;
    private final CollisionScene.Stats collisionStats = new CollisionScene.Stats();
    private final List<CollisionListener> collisionListeners = new CopyOnWriteArrayList<>();
    private final List<TriggersSetting.TriggerListener> triggerListeners = new CopyOnWriteArrayList<>();
    private ColliderTarget[] activeTriggerColliders = CollisionScene.NO_COLLIDERS;
    private long[] triggerMatchScratch = new long[8];
    private int[] triggerIndexScratch = new int[8];
    private final Vector3f triggerFromScratch = new Vector3f();
    private final ContactMemory reportedTargets = new ContactMemory();
    /** This tick's de-duplication verdicts, so every consumer of one event (sub-emitters, listeners) agrees. */
    private final Map<CollisionEvent, Boolean> dedupeVerdicts = new IdentityHashMap<>();
    /** Per effect, the memories its emitters share by group name. */
    private static final Map<Object, Map<String, ContactMemory>> GROUP_MEMORY = Collections.synchronizedMap(new WeakHashMap<>());
    /** Entities that were around where the effect started; see {@code sourceExclusionRadius}. */
    @Nullable
    private IntOpenHashSet sourceEntities;
    /** Around the emitter, where the particles emitted this tick may already have got to. */
    private static final double NEW_PARTICLE_REACH = 8;
    private final Queue<Deferred> pendingCollisionReports = new ConcurrentLinkedQueue<>();
    private int particleSerial;
    private long collisionNanos;
    private boolean collisionParallel;
    private final Vector3f simOrigin = new Vector3f();
    private boolean simOriginValid;
    private double simMotionX, simMotionY, simMotionZ;
    private double targetMotionScale = 1;
    /** Last tick's stats for the editor: casts, box tests, contacts, depenetrations, misses. */
    private final long[] lastCollisionStats = new long[5];
    private double lastCollisionMillis;
    private boolean lastCollisionParallel;
    /** Recent contacts for the editor's collision view, position and normal each. */
    private static final int CONTACT_LOG = 256;
    @Nullable
    private float[] contactLog;
    private int contactLogSize;
    private int contactLogNext;

    /** Receives this emitter's particle collisions on the game thread, at the end of each tick. */
    @FunctionalInterface
    public interface CollisionListener {
        void onCollision(ParticleEmitter emitter, IParticle particle, CollisionEvent event);
    }

    public void addCollisionListener(CollisionListener listener) {
        collisionListeners.add(listener);
    }

    public void removeCollisionListener(CollisionListener listener) {
        collisionListeners.remove(listener);
    }

    /** Registers a game-thread listener for standalone {@link TriggersSetting} module events. */
    public void addTriggerListener(TriggersSetting.TriggerListener listener) {
        triggerListeners.add(listener);
    }

    public void removeTriggerListener(TriggersSetting.TriggerListener listener) {
        triggerListeners.remove(listener);
    }

    /** Whether the Triggers module has anything to do: an action, or a sub-emitter listening for its events. */
    private boolean triggersActive() {
        var triggers = runtime().triggers;
        if (!triggers.isEnable()) return false;
        if (triggers.hasActiveActions()) return true;
        if (!runtime().subEmitters.isEnable()) return false;
        for (var entry : runtime().subEmitters.emitters.get()) {
            if (entry.getEvent() != null && entry.getEvent().isTrigger()) return true;
        }
        return false;
    }

    /** Whether particles may carry trigger membership from an earlier evaluation. */
    private boolean triggerStateHeld;

    private ColliderTarget[] gatherTriggerColliders() {
        if (!triggersActive()) {
            return CollisionScene.NO_COLLIDERS;
        }
        var scene = getScene();
        if (scene == null) return CollisionScene.NO_COLLIDERS;
        var refs = runtime().triggers.getColliders();
        if (refs.isEmpty()) return CollisionScene.NO_COLLIDERS;
        List<ColliderTarget> targets = null;
        for (var ref : refs) {
            var id = ref.getTransformId();
            if (id == null) continue;
            var obj = scene.getSceneObject(id);
            if (!(obj instanceof ColliderObject collider) || !collider.isActive() || collider.isRemoved()) continue;
            var target = collider.target();
            if (target == null) continue;
            if (targets == null) {
                targets = new ArrayList<>(refs.size());
                targets.add(target);
            } else if (!containsColliderIndex(targets, target.index)) {
                targets.add(target);
            }
        }
        return targets == null ? CollisionScene.NO_COLLIDERS : targets.toArray(new ColliderTarget[0]);
    }

    private static boolean containsColliderIndex(List<ColliderTarget> targets, long index) {
        for (var t : targets) {
            if (t.index == index) return true;
        }
        return false;
    }

    private void evaluateTriggers() {
        var triggers = runtime().triggers;
        var primaryQueue = particles.get(config.particleRenderType);
        if (!triggersActive()) {
            // switched off: who was inside is forgotten, so switching back on starts with fresh enters
            if (triggerStateHeld && primaryQueue != null) {
                for (var p : primaryQueue) {
                    if (p instanceof TileParticle tile) {
                        tile.setModuleTriggers(triggerMatchScratch, 0);
                        tile.clearTriggerPrevWorld();
                    }
                }
            }
            triggerStateHeld = false;
            return;
        }
        triggerStateHeld = true;
        if (primaryQueue == null || primaryQueue.isEmpty()) return;

        var targets = activeTriggerColliders;
        var exitAct = triggers.getExit();
        var queryMode = triggers.getColliderQuery();
        // a seek replays ticks nobody sees: kills and sub-emitters still happen, callbacks do not
        boolean hasListeners = !triggerListeners.isEmpty() && !PhotonParticleManager.isFastSimulation();

        if (targets.length == 0) {
            var outsideAct = triggers.getOutside();
            List<TileParticle> exitParticles = null, outsideParticles = null;
            List<List<ColliderObject>> exitCols = null, outsideCols = null;
            for (var p : primaryQueue) {
                if (!(p instanceof TileParticle tile) || !tile.isAlive() || tile.getDelay() > 0f) continue;
                var current = tile.getFxPos(1f);
                tile.setTriggerPrevFx(current.x, current.y, current.z);
                boolean exited = tile.getModuleTriggerCount() > 0;
                if (exited) {
                    tile.setModuleTriggers(triggerMatchScratch, 0);
                    if (runtime().subEmitters.isEnable()) {
                        runtime().subEmitters.triggerEvent(tile, SubEmittersSetting.Event.TriggerExit);
                    }
                }
                if (hasListeners && exited && exitAct == TriggersSetting.Action.Callback) {
                    if (exitParticles == null) {
                        exitParticles = new ArrayList<>();
                        exitCols = queryMode == TriggersSetting.ColliderQuery.Disabled ? List.of() : new ArrayList<>();
                    }
                    exitParticles.add(tile);
                    if (queryMode != TriggersSetting.ColliderQuery.Disabled) {
                        exitCols.add(List.of());
                    }
                }
                if (hasListeners && outsideAct == TriggersSetting.Action.Callback) {
                    if (outsideParticles == null) {
                        outsideParticles = new ArrayList<>();
                        outsideCols = queryMode == TriggersSetting.ColliderQuery.Disabled ? List.of() : new ArrayList<>();
                    }
                    outsideParticles.add(tile);
                    if (queryMode != TriggersSetting.ColliderQuery.Disabled) {
                        outsideCols.add(List.of());
                    }
                }
                if ((exited && exitAct == TriggersSetting.Action.Kill) || outsideAct == TriggersSetting.Action.Kill) {
                    tile.setRemoved(true);
                    if (runtime().subEmitters.isEnable()) {
                        runtime().subEmitters.triggerEvent(tile, SubEmittersSetting.Event.Death);
                    }
                }
            }
            if (hasListeners) {
                dispatchTriggerEvent(TriggersSetting.EventType.Outside, outsideParticles, outsideCols);
                dispatchTriggerEvent(TriggersSetting.EventType.Exit, exitParticles, exitCols);
            }
            return;
        }

        var insideAct = triggers.getInside();
        var outsideAct = triggers.getOutside();
        var enterAct = triggers.getEnter();
        float radiusScale = triggers.getRadiusScale();
        double ox = fxOriginX(), oy = fxOriginY(), oz = fxOriginZ();

        List<TileParticle> insideParticles = null, outsideParticles = null, enterParticles = null, exitParticles = null;
        List<List<ColliderObject>> insideCols = null, outsideCols = null, enterCols = null, exitCols = null;

        if (triggerMatchScratch.length < targets.length) {
            triggerMatchScratch = new long[targets.length];
            triggerIndexScratch = new int[targets.length];
        }

        for (var p : primaryQueue) {
            if (!(p instanceof TileParticle tile) || !tile.isAlive() || tile.getDelay() > 0f) continue;

            var current = tile.getFxPos(1f);
            float fromX, fromY, fromZ;
            if (tile.hasTriggerPrevWorld()) {
                var from = tile.getTriggerPrevFx(triggerFromScratch);
                fromX = from.x;
                fromY = from.y;
                fromZ = from.z;
            } else {
                fromX = current.x;
                fromY = current.y;
                fromZ = current.z;
            }
            var size = tile.getRealSize(1f);
            var scale = tile.getSpaceScale();
            double particleRadius = Math.max(Math.abs(size.x * scale.x),
                    Math.max(Math.abs(size.y * scale.y), Math.abs(size.z * scale.z))) * 0.5 * radiusScale;

            double sweepFromX = toWorld(ox, fromX), sweepFromY = toWorld(oy, fromY), sweepFromZ = toWorld(oz, fromZ);
            double sweepToX = toWorld(ox, current.x), sweepToY = toWorld(oy, current.y), sweepToZ = toWorld(oz, current.z);
            int matchCount = 0;
            for (int c = 0; c < targets.length; c++) {
                var target = targets[c];
                if (target.intersectsSweep(sweepFromX, sweepFromY, sweepFromZ,
                        sweepToX, sweepToY, sweepToZ, particleRadius)) {
                    triggerMatchScratch[matchCount] = target.index;
                    triggerIndexScratch[matchCount] = c;
                    matchCount++;
                }
            }

            boolean isInside = matchCount > 0;
            boolean entered = false;
            for (int m = 0; m < matchCount; m++) {
                if (!tile.wasInsideModuleTrigger(triggerMatchScratch[m])) {
                    entered = true;
                    break;
                }
            }
            boolean exited = false;
            int prevCount = tile.getModuleTriggerCount();
            for (int pr = 0; pr < prevCount; pr++) {
                long prevId = tile.getModuleTrigger(pr);
                boolean stillInside = false;
                for (int m = 0; m < matchCount; m++) {
                    if (triggerMatchScratch[m] == prevId) {
                        stillInside = true;
                        break;
                    }
                }
                if (!stillInside) {
                    exited = true;
                    break;
                }
            }

            boolean kill = (isInside && insideAct == TriggersSetting.Action.Kill)
                    || (!isInside && outsideAct == TriggersSetting.Action.Kill)
                    || (entered && enterAct == TriggersSetting.Action.Kill)
                    || (exited && exitAct == TriggersSetting.Action.Kill);

            if (hasListeners) {
                if (isInside && insideAct == TriggersSetting.Action.Callback) {
                    if (insideParticles == null) {
                        insideParticles = new ArrayList<>();
                        insideCols = queryMode == TriggersSetting.ColliderQuery.Disabled ? List.of() : new ArrayList<>();
                    }
                    insideParticles.add(tile);
                    if (queryMode != TriggersSetting.ColliderQuery.Disabled) {
                        insideCols.add(collectMatchedColliders(targets, triggerIndexScratch, matchCount, queryMode, null, false));
                    }
                }
                if (!isInside && outsideAct == TriggersSetting.Action.Callback) {
                    if (outsideParticles == null) {
                        outsideParticles = new ArrayList<>();
                        outsideCols = queryMode == TriggersSetting.ColliderQuery.Disabled ? List.of() : new ArrayList<>();
                    }
                    outsideParticles.add(tile);
                    if (queryMode != TriggersSetting.ColliderQuery.Disabled) {
                        outsideCols.add(List.of());
                    }
                }
                if (entered && enterAct == TriggersSetting.Action.Callback) {
                    if (enterParticles == null) {
                        enterParticles = new ArrayList<>();
                        enterCols = queryMode == TriggersSetting.ColliderQuery.Disabled ? List.of() : new ArrayList<>();
                    }
                    enterParticles.add(tile);
                    if (queryMode != TriggersSetting.ColliderQuery.Disabled) {
                        enterCols.add(collectMatchedColliders(targets, triggerIndexScratch, matchCount, queryMode, tile, true));
                    }
                }
                if (exited && exitAct == TriggersSetting.Action.Callback) {
                    if (exitParticles == null) {
                        exitParticles = new ArrayList<>();
                        exitCols = queryMode == TriggersSetting.ColliderQuery.Disabled ? List.of() : new ArrayList<>();
                    }
                    exitParticles.add(tile);
                    if (queryMode != TriggersSetting.ColliderQuery.Disabled) {
                        exitCols.add(collectExitedColliders(targets, tile, triggerMatchScratch, matchCount, queryMode));
                    }
                }
            }

            tile.setModuleTriggers(triggerMatchScratch, matchCount);
            tile.setTriggerPrevFx(current.x, current.y, current.z);

            if (runtime().subEmitters.isEnable()) {
                if (entered) {
                    runtime().subEmitters.triggerEvent(tile, SubEmittersSetting.Event.TriggerEnter);
                }
                if (exited) {
                    runtime().subEmitters.triggerEvent(tile, SubEmittersSetting.Event.TriggerExit);
                }
            }

            if (kill) {
                tile.setRemoved(true);
                if (runtime().subEmitters.isEnable()) {
                    runtime().subEmitters.triggerEvent(tile, SubEmittersSetting.Event.Death);
                }
            }
        }

        if (hasListeners) {
            dispatchTriggerEvent(TriggersSetting.EventType.Enter, enterParticles, enterCols);
            dispatchTriggerEvent(TriggersSetting.EventType.Inside, insideParticles, insideCols);
            dispatchTriggerEvent(TriggersSetting.EventType.Outside, outsideParticles, outsideCols);
            dispatchTriggerEvent(TriggersSetting.EventType.Exit, exitParticles, exitCols);
        }
    }

    private static List<ColliderObject> collectMatchedColliders(ColliderTarget[] targets, int[] matchedIndices, int count,
                                                                TriggersSetting.ColliderQuery mode,
                                                                @Nullable TileParticle onlyNewlyEntered, boolean filterNew) {
        List<ColliderObject> list = null;
        for (int i = 0; i < count; i++) {
            var target = targets[matchedIndices[i]];
            if (filterNew && onlyNewlyEntered != null && onlyNewlyEntered.wasInsideModuleTrigger(target.index)) {
                continue;
            }
            if (target.source instanceof ColliderObject col) {
                if (mode == TriggersSetting.ColliderQuery.One) {
                    return List.of(col);
                }
                if (list == null) list = new ArrayList<>();
                list.add(col);
            }
        }
        return list == null ? List.of() : list;
    }

    private static List<ColliderObject> collectExitedColliders(ColliderTarget[] targets, TileParticle tile,
                                                               long[] currMatchedIds, int currCount,
                                                               TriggersSetting.ColliderQuery mode) {
        List<ColliderObject> list = null;
        int prevCount = tile.getModuleTriggerCount();
        for (int pr = 0; pr < prevCount; pr++) {
            long prevId = tile.getModuleTrigger(pr);
            boolean stillInside = false;
            for (int m = 0; m < currCount; m++) {
                if (currMatchedIds[m] == prevId) {
                    stillInside = true;
                    break;
                }
            }
            if (stillInside) continue;
            for (var target : targets) {
                if (target.index == prevId && target.source instanceof ColliderObject col) {
                    if (mode == TriggersSetting.ColliderQuery.One) {
                        return List.of(col);
                    }
                    if (list == null) list = new ArrayList<>();
                    list.add(col);
                    break;
                }
            }
        }
        return list == null ? List.of() : list;
    }

    private void dispatchTriggerEvent(TriggersSetting.EventType type,
                                      @Nullable List<TileParticle> eventParticles,
                                      @Nullable List<List<ColliderObject>> eventColliders) {
        if (eventParticles == null || eventParticles.isEmpty() || forceRemoved) return;
        var event = new TriggersSetting.TriggerEvent(type, eventParticles, eventColliders == null ? List.of() : eventColliders);
        for (var listener : triggerListeners) {
            if (forceRemoved) return;
            try {
                listener.onTrigger(this, event);
            } catch (RuntimeException e) {
                if (!deferredFailed) {
                    deferredFailed = true;
                    Photon.LOGGER.error("A trigger listener of {} failed; later failures are not logged", getName(), e);
                }
            }
        }
    }

    @Nullable
    public CollisionScene collisionScene() {
        return collisionScene;
    }

    /** Whether anything consumes collision events: listeners, or the editor's collision view. */
    public boolean wantsCollisionEvents() {
        return !collisionListeners.isEmpty() || (CollisionDebug.enabled && getLevel() instanceof DummyWorld);
    }

    /** Queues an event for delivery on the game thread at the end of this tick. Any thread. */
    public void reportCollision(TileParticle particle, CollisionEvent event) {
        if (wantsCollisionEvents()) {
            pendingCollisionReports.add(new Deferred(particle.nextSpawnOrder(), null, () -> deliver(particle, event)));
        }
    }

    private void deliver(TileParticle particle, CollisionEvent event) {
        if (CollisionDebug.enabled && event.type() != CollisionEvent.Type.TRIGGER_EXIT) {
            if (contactLog == null) contactLog = new float[CONTACT_LOG * 6];
            int base = contactLogNext * 6;
            var position = event.position();
            var normal = event.normal();
            contactLog[base] = position.x;
            contactLog[base + 1] = position.y;
            contactLog[base + 2] = position.z;
            contactLog[base + 3] = normal.x;
            contactLog[base + 4] = normal.y;
            contactLog[base + 5] = normal.z;
            contactLogNext = (contactLogNext + 1) % CONTACT_LOG;
            contactLogSize = Math.min(contactLogSize + 1, CONTACT_LOG);
        }
        if (!passesDedupe(particle, event)) return;
        for (var listener : collisionListeners) {
            listener.onCollision(this, particle, event);
        }
    }

    /** Whether de-duplication applies to the event: impacts and contact deaths, while it is on. Any thread. */
    public boolean dedupes(CollisionEvent event) {
        return runtime().physics.collision.config().events.getDedupe() != CollisionSetting.Dedupe.Off
                && (event.type() == CollisionEvent.Type.IMPACT || event.type() == CollisionEvent.Type.DEATH);
    }

    /**
     * Whether a collision event survives this emitter's de-duplication; the first of its consumers decides for all.
     * Game thread, while the tick's deferred effects drain.
     */
    public boolean passesDedupe(TileParticle particle, CollisionEvent event) {
        if (!dedupes(event)) return true;
        var events = runtime().physics.collision.config().events;
        var dedupe = events.getDedupe();
        var verdict = dedupeVerdicts.get(event);
        if (verdict != null) return verdict;
        var memory = switch (dedupe) {
            case PerParticle -> particle.reportedTargets();
            case PerGroup -> groupMemory(events.getGroup());
            default -> reportedTargets;
        };
        // a target's impacts and its contact deaths are remembered apart
        long key = event.identity() << 1 | (event.type() == CollisionEvent.Type.DEATH ? 1 : 0);
        boolean passes = memory.tryReport(key, effectTick(), events.getCooldown());
        dedupeVerdicts.put(event, passes);
        return passes;
    }

    private ContactMemory groupMemory(@Nullable String group) {
        var scene = getScene();
        if (group == null || group.isBlank() || scene == null) return reportedTargets;
        return GROUP_MEMORY.computeIfAbsent(scene, key -> new HashMap<>()).computeIfAbsent(group, key -> new ContactMemory());
    }

    /** The effect's clock, the same for all of its emitters: its root's ticks. */
    private long effectTick() {
        return getScene() instanceof FXRuntime fxRuntime && fxRuntime.root instanceof FXObject root ? root.getLastTick() : getLastTick();
    }

    private void drainCollisionReports() {
        drainInOrder(pendingCollisionReports);
    }

    @Nullable
    private CollisionScene buildCollisionScene() {
        lastCollisionStats[0] = collisionStats.casts.sumThenReset();
        lastCollisionStats[1] = collisionStats.boxTests.sumThenReset();
        lastCollisionStats[2] = collisionStats.contacts.sumThenReset();
        lastCollisionStats[3] = collisionStats.depenetrations.sumThenReset();
        lastCollisionStats[4] = collisionStats.misses.sumThenReset();
        lastCollisionMillis = collisionNanos / 1e6;
        lastCollisionParallel = collisionParallel;
        collisionNanos = 0;
        collisionParallel = false;
        var physics = runtime().physics;
        var level = getLevel();
        if (!physics.isEnable() || !physics.hasCollision() || level == null) {
            collisionWorld = null;
            simOriginValid = false;
            return null;
        }
        // targets move relative to the simulation space, which drags Local and Custom particles along
        var origin = getSimToFx().getTranslation(new Vector3f());
        simMotionX = simMotionY = simMotionZ = 0;
        if (simOriginValid && origin.distanceSquared(simOrigin) <= CollisionScene.MAX_TARGET_MOTION * CollisionScene.MAX_TARGET_MOTION) {
            simMotionX = origin.x - simOrigin.x;
            simMotionY = origin.y - simOrigin.y;
            simMotionZ = origin.z - simOrigin.z;
        }
        simOrigin.set(origin);
        simOriginValid = true;
        // motions are measured per game tick, and a tick's sub-steps simulate simulationTimeScale ticks
        float timeScale = simulationTimeScale();
        targetMotionScale = timeScale > 1e-6f ? 1 / timeScale : 0;
        var collision = physics.collision;
        collisionWorld = CollisionWorld.of(level);
        int mask = (collision.blocks.get() ? BlockBoxSource.BLOCKS : 0) | (collision.fluids.get() ? BlockBoxSource.FLUIDS : 0);
        var entities = collision.entities.get() ? gatherEntities(level, collision) : CollisionScene.NO_ENTITIES;
        var colliders = collision.colliders.get() ? gatherColliders(collision) : CollisionScene.NO_COLLIDERS;
        return new CollisionScene(mask == 0 ? null : collisionWorld, mask, mask == 0 ? null : collision.blockFilter(),
                entities, colliders, collisionStats);
    }

    private EntityTarget[] gatherEntities(Level level, CollisionSetting.Runtime collision) {
        var bounds = particleBounds();
        var filters = collision.config().filters;
        var executor = getEffectExecutor();
        var owner = filters.isIgnoreOwner() && executor != null ? executor.owner() : null;
        double radius = filters.getSourceExclusionRadius();
        if (radius > 0 && sourceEntities == null) sourceEntities = entitiesNearSource(level, radius);
        var excluded = radius > 0 ? sourceEntities : null;
        boolean trigger = filters.getEntityResponse() == CollisionSetting.EntityResponse.Trigger;
        var found = level.getEntities((Entity) null, bounds, entity -> entity != owner && entity.isAlive()
                && (excluded == null || !excluded.contains(entity.getId())) && collision.acceptsEntity(entity));
        if (found.isEmpty()) return CollisionScene.NO_ENTITIES;
        var targets = new EntityTarget[found.size()];
        for (int i = 0; i < targets.length; i++) {
            var entity = found.get(i);
            var box = entity.getBoundingBox();
            double mx = entity.getX() - entity.xo, my = entity.getY() - entity.yo, mz = entity.getZ() - entity.zo;
            if (mx * mx + my * my + mz * mz > CollisionScene.MAX_TARGET_MOTION * CollisionScene.MAX_TARGET_MOTION) {
                mx = my = mz = 0;
            }
            double k = targetMotionScale;
            targets[i] = new EntityTarget(entity, entity.getId(), box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ,
                    (mx - simMotionX) * k, (my - simMotionY) * k, (mz - simMotionZ) * k, trigger);
        }
        return targets;
    }

    /** The entities within {@code radius} of where the effect started, taken once per playback. */
    private IntOpenHashSet entitiesNearSource(Level level, double radius) {
        var source = getScene() instanceof FXRuntime fxRuntime ? fxRuntime.root : this;
        var origin = source instanceof FXObject object
                ? object.fxToWorld(object.fxPosition(), new Vector3d()) : new Vector3d(source.transform().position());
        var near = new IntOpenHashSet();
        for (var entity : level.getEntities((Entity) null, new AABB(origin.x - radius, origin.y - radius, origin.z - radius,
                origin.x + radius, origin.y + radius, origin.z + radius), entity -> true)) {
            var box = entity.getBoundingBox();
            double dx = Math.max(0, Math.max(box.minX - origin.x, origin.x - box.maxX));
            double dy = Math.max(0, Math.max(box.minY - origin.y, origin.y - box.maxY));
            double dz = Math.max(0, Math.max(box.minZ - origin.z, origin.z - box.maxZ));
            if (dx * dx + dy * dy + dz * dz <= radius * radius) near.add(entity.getId());
        }
        return near;
    }

    /**
     * Where this emitter's particles can get to this tick: where they are, grown by how far the fastest moves,
     * plus a margin around the emitter for the ones it is about to emit.
     */
    private AABB particleBounds() {
        var origin = fxPosition();
        double minX = origin.x - NEW_PARTICLE_REACH, minY = origin.y - NEW_PARTICLE_REACH, minZ = origin.z - NEW_PARTICLE_REACH;
        double maxX = origin.x + NEW_PARTICLE_REACH, maxY = origin.y + NEW_PARTICLE_REACH, maxZ = origin.z + NEW_PARTICLE_REACH;
        float steps = Math.max(1, simulationTimeScale());
        double reach = 1;
        for (var queue : particles.values()) {
            for (var particle : queue) {
                if (!(particle instanceof TileParticle tile) || !tile.isAlive()) continue;
                var pos = tile.getFxPos(1);
                minX = Math.min(minX, pos.x);
                minY = Math.min(minY, pos.y);
                minZ = Math.min(minZ, pos.z);
                maxX = Math.max(maxX, pos.x);
                maxY = Math.max(maxY, pos.y);
                maxZ = Math.max(maxZ, pos.z);
                var size = tile.getRealSize(1);
                reach = Math.max(reach, tile.getRealVelocity().length() * steps + Math.max(size.x, Math.max(size.y, size.z)));
            }
        }
        var bounds = new AABB(minX, minY, minZ, maxX, maxY, maxZ).inflate(reach + 1);
        return isFxOriginZero() ? bounds : bounds.move(fxOriginX(), fxOriginY(), fxOriginZ());
    }

    private ColliderTarget[] gatherColliders(CollisionSetting.Runtime collision) {
        if (!(getScene() instanceof FXRuntime fxRuntime)) return CollisionScene.NO_COLLIDERS;
        var filters = collision.config().filters;
        List<ColliderTarget> list = null;
        for (var object : fxRuntime.reachableObjects()) {
            if (object instanceof ColliderObject collider && collider.isActive() && !collider.isRemoved()
                    && filters.accepts(collider)) {
                var target = collider.target();
                if (target == null) continue;
                if (list == null) list = new ArrayList<>();
                list.add(target.relativeTo(simMotionX, simMotionY, simMotionZ, targetMotionScale));
            }
        }
        return list == null ? CollisionScene.NO_COLLIDERS : list.toArray(new ColliderTarget[0]);
    }

    private void drawCollisionDebug(RenderUtils.ImmediateDraw draw) {
        if (contactLogSize == 0 || contactLog == null) return;
        var lines = new ArrayList<Pair<Vector3f, Vector3f>>(contactLogSize * 4);
        for (int i = 0; i < contactLogSize; i++) {
            int base = i * 6;
            var point = new Vector3f(contactLog[base], contactLog[base + 1], contactLog[base + 2]);
            float s = 0.05f;
            lines.add(new Pair<>(new Vector3f(point).add(-s, 0, 0), new Vector3f(point).add(s, 0, 0)));
            lines.add(new Pair<>(new Vector3f(point).add(0, -s, 0), new Vector3f(point).add(0, s, 0)));
            lines.add(new Pair<>(new Vector3f(point).add(0, 0, -s), new Vector3f(point).add(0, 0, s)));
            lines.add(new Pair<>(point, new Vector3f(point).add(
                    contactLog[base + 3] * 0.3f, contactLog[base + 4] * 0.3f, contactLog[base + 5] * 0.3f)));
        }
        CollisionGizmos.draw(new PoseStack(), draw, lines, ColorPattern.ORANGE.color, 2);
    }

    @Override
    public void inspectSceneInformation(SceneView sceneView, UIElement container) {
        super.inspectSceneInformation(sceneView, container);
        var info = sceneView.fxObjectInfoView;
        container.addChildren(
                info.createInformation(Component.translatable("photon.gui.editor.fx_info.collision"),
                        () -> Component.literal(collisionScene == null ? "-"
                                : "%d casts, %d tests, %d contacts".formatted(lastCollisionStats[0], lastCollisionStats[1],
                                lastCollisionStats[2]))),
                info.createInformation(Component.translatable("photon.gui.editor.fx_info.collision_time"),
                        () -> Component.literal(collisionScene == null ? "-"
                                : "%.3f ms, %s".formatted(lastCollisionMillis, lastCollisionParallel ? "parallel" : "serial"))),
                info.createInformation(Component.translatable("photon.gui.editor.fx_info.collision_world"),
                        () -> Component.literal(collisionWorld == null ? "-"
                                : "%d sections, %d depenetrated, %d misses".formatted(collisionWorld.sectionCount(),
                                lastCollisionStats[3], lastCollisionStats[4]))));
    }

    private void ensurePlaybackInitialized() {
        if (playbackInitialized) return;
        playbackInitialized = true;
        if (!config.isAutoRandomSeed()) {
            random.setSeed(config.getRandomSeed());
        }
        if (runtime().playOnAwake.get()) {
            playbackState = PlaybackState.Playing;
            authoredEmissionActive = true;
        } else {
            playbackState = PlaybackState.Stopped;
            authoredEmissionActive = false;
        }
    }

    @Override
    public void update(float dt) {
        ensurePlaybackInitialized();
        if (playbackState == PlaybackState.Paused) {
            return;
        }
        if (playbackState == PlaybackState.Stopped) {
            stepParticles(dt, false);
            tickSubstepElapsed += dt;
            checkStopAction();
            return;
        }

        if (!emitterDelayInitialized) {
            emitterDelayInitialized = true;
            if (runtime().getDelayMode() == ParticleConfig.DelayMode.Emitter) {
                emitterDelayRemaining = Math.max(0f, runtime().startDelay.get().get(getRandomSource(), 0f).floatValue());
            } else {
                emitterDelayRemaining = 0f;
            }
        }
        if (emitterDelayRemaining > 0f) {
            if (dt <= emitterDelayRemaining) {
                emitterDelayRemaining -= dt;
                stepParticles(dt, false);
                tickSubstepElapsed += dt;
                return;
            }
            float delaySlice = emitterDelayRemaining;
            emitterDelayRemaining = 0f;
            if (delaySlice > 1e-6f) {
                stepParticles(delaySlice, false);
                tickSubstepElapsed += delaySlice;
            }
            dt -= delaySlice;
        }

        if (!hasFirstUpdate) {
            hasFirstUpdate = true;
            int prewarmTicks;
            if (isLooping() && runtime().autoPrewarm.get()) {
                prewarmTicks = computeAutoPrewarmTicks();
            } else {
                prewarmTicks = Math.max(0, runtime().prewarm.get());
                if (!isLooping()) {
                    // prewarm >= duration would age a non-looping emitter to death before its first visible frame
                    prewarmTicks = Math.clamp(getLifetime() - 1, 0, prewarmTicks);
                }
            }
            if (prewarmTicks > 0) {
                runPrewarm(prewarmTicks);
                if (removed) {
                    checkStopAction();
                    return;
                }
            }
        }
        emitParticle(dt);
        super.update(dt);
        tickSubstepElapsed += dt;
        checkStopAction();
    }

    private int computeAutoPrewarmTicks() {
        int dur = Math.max(1, getLifetime());
        var mode = config.getLifetimeMode();
        if (mode != null && mode.cyclic()) {
            return Math.min(dur, MAX_AUTO_PREWARM_TICKS);
        }
        float maxLife = estimateMaxNumberFunction(runtime().startLifetime.get());
        if (maxLife <= 0f) {
            return Math.min(dur, MAX_AUTO_PREWARM_TICKS);
        }
        int cycles = maxLife > dur ? (int) Math.ceil(maxLife / dur) : 1;
        long total = (long) dur * cycles;
        return (int) Math.min(total, MAX_AUTO_PREWARM_TICKS);
    }

    private static float estimateMaxNumberFunction(NumberFunction fn) {
        if (fn instanceof Constant c) {
            return Math.max(0f, c.getNumber().floatValue());
        }
        if (fn instanceof RandomConstant rc) {
            return Math.max(0f, Math.max(rc.getA().floatValue(), rc.getB().floatValue()));
        }
        if (fn instanceof Curve curve) {
            return Math.max(0f, Math.max(curve.getLower(), curve.getUpper()));
        }
        if (fn instanceof RandomCurve rc) {
            return Math.max(0f, Math.max(rc.getLower(), rc.getUpper()));
        }
        return Math.max(0f, fn.get(0f, () -> 1f).floatValue());
    }

    private void runPrewarm(int ticks) {
        // the history happened where the emitter is now: this tick's motion must not drive distance
        // emission or spawn interpolation for every prewarm tick
        var start = new Vector3f(tickStartPosition);
        float totalDt = tickTotalDt;
        float elapsed = tickSubstepElapsed;
        boolean wasFast = PhotonParticleManager.isFastSimulation();
        tickStartPosition.set(tickEndPosition);
        tickTotalDt = 1f;
        try {
            for (int i = 0; i < ticks; i++) {
                // nobody sees these ticks: only the last two recompute what is drawn
                PhotonParticleManager.setFastSimulation(wasFast || i < ticks - 2);
                prewarmHidden = i < ticks - 1;
                for (var queue : particles.values()) {
                    for (var particle : queue) {
                        particle.syncOrigin();
                    }
                }
                tickSubstepElapsed = 0f;
                emitParticle(1f); // prewarm always simulates whole ticks
                super.update(1f);
                if (removed) {
                    return;
                }
            }
        } finally {
            PhotonParticleManager.setFastSimulation(wasFast);
            tickStartPosition.set(start);
            tickTotalDt = totalDt;
            tickSubstepElapsed = elapsed;
            prewarmHidden = false;
            if (prewarmBirths != null) {
                for (var birth : prewarmBirths) {
                    if (!removed && birth.birthOf().isAlive()) pendingSubEmitterSpawns.add(birth);
                }
                prewarmBirths = null;
            }
        }
        for (var queue : particles.values()) {
            for (var particle : queue) {
                particle.syncOrigin();
            }
        }
        runtime().noise.syncScrollOrigin();
    }

    public void emitParticle(float dt) {
        stepParticles(dt, authoredEmissionActive && !removed);
    }

    private void stepParticles(float dt, boolean allowAuthoredEmission) {
        var noise = runtime().noise;
        noise.beginStep();
        try {
            stepParticlesNow(dt, allowAuthoredEmission);
        } finally {
            noise.endStep();
        }
    }

    private void stepParticlesNow(float dt, boolean allowAuthoredEmission) {
        updateLightRegistration();
        runtime().noise.advanceScroll(t, dt, getLifetime(), isLooping(), () -> getMemRandom("noise-scroll"));
        var maxParticles = effectiveMaxParticles(runtime().maxParticles.get());

        drainWaitToAdded(maxParticles);

        var parallelAllowed = useParallelUpdate();
        var trailScene = blockScene();
        var world = collisionScene != null ? collisionWorld : trailScene != null ? (CollisionWorld) trailScene.blocks : null;
        long updateStart = System.nanoTime();

        var primaryQueue = particles.get(config.particleRenderType);
        if (primaryQueue != null) {
            updateParticleQueue(primaryQueue, dt, parallelAllowed, world);
        }

        if (allowAuthoredEmission && runtime().emission.isEnable()) {
            float stepDistance = tickTotalDt > 1e-6f
                    ? tickStartPosition.distance(tickEndPosition) * (dt / tickTotalDt)
                    : 0f;
            accumulatedDistance += stepDistance;
            birthFractionScratch.clear();
            var ringMode = runtime().getRingBufferMode();
            boolean ringEnabled = ringMode != ParticleConfig.RingBufferMode.Disabled;
            int emissionCount = runtime().emission.collectBirthFractions(
                    this, getRandomSource(), dt, stepDistance, birthFractionScratch);
            int available;
            if (maxParticles <= 0) {
                available = 0;
            } else if (ringEnabled) {
                // a ring holds maxParticles at most: earlier births of a larger batch would be replaced at once
                available = Math.min(emissionCount, maxParticles);
            } else {
                available = Math.min(emissionCount, Math.max(0, maxParticles - getParticleAmount()));
            }
            int firstBirth = ringEnabled ? emissionCount - available : 0;
            if (available > 0) {
                if (primaryQueue == null) {
                    primaryQueue = particles.computeIfAbsent(config.particleRenderType,
                            type -> new ArrayDeque<>(Math.min(maxParticles, 256)));
                }
                if (ringEnabled) {
                    makeRingRoom(primaryQueue, available, maxParticles);
                }
                particleBatchCount = Math.max(1, available);
                particleBatchCursor = 0;
                boolean interpolatePath = config.getSimulationSpace() != ParticleConfig.Space.Local
                        && tickStartPosition.distanceSquared(tickEndPosition) > 1e-10f;
                Vector3f deltaFx = interpolatePath ? new Vector3f() : null;
                Vector3f deltaSim = interpolatePath ? new Vector3f() : null;
                Matrix4f fxToSim = interpolatePath ? getFxToSim() : null;

                int added = 0;
                for (int i = 0; i < available; i++) {
                    int birth = firstBirth + i;
                    float birthFrac = birth < birthFractionScratch.size() ? birthFractionScratch.getFloat(birth) : 1f;
                    var particle = createNewParticle();
                    if (particle.isRemoved()) continue;
                    if (holdWorldOriginFor(particle) && !isFxOriginZero()) {
                        waitToAdded.add(particle);
                        added++;
                        continue;
                    }
                    if (interpolatePath) {
                        float tickFrac = tickTotalDt > 1e-6f
                                ? Math.clamp((tickSubstepElapsed + birthFrac * dt) / tickTotalDt, 0f, 1f)
                                : 1f;
                        // current emitter transform sits at tickEndPosition; shift back to lerp(start, end, tickFrac)
                        float back = 1f - tickFrac;
                        if (back > 1e-6f) {
                            deltaFx.set(
                                    (tickStartPosition.x - tickEndPosition.x) * back,
                                    (tickStartPosition.y - tickEndPosition.y) * back,
                                    (tickStartPosition.z - tickEndPosition.z) * back);
                            fxToSim.transformDirection(deltaFx, deltaSim);
                            particle.applySubTickSpawnOffset(deltaSim.x, deltaSim.y, deltaSim.z);
                            if (particle.isRemoved()) continue;
                        }
                    }
                    primaryQueue.add(particle);
                    added++;
                    float remainingDt = (1f - birthFrac) * dt;
                    if (remainingDt > 1e-6f) {
                        particle.updateTick(remainingDt);
                    } else {
                        particle.triggerBirthIfReady();
                    }
                }
                SubEmitterCapacityPool.noteAdded(subEmitterTemplate, this, added);
                drainWaitToAdded(maxParticles);
            }
            if (birthFractionScratch.elements().length > 4096) {
                birthFractionScratch.clear();
                birthFractionScratch.trim(256);
            }
        } else {
            drainWaitToAdded(maxParticles);
        }

        for (var entry : particles.entrySet()) {
            if (entry.getKey() != config.particleRenderType) {
                updateParticleQueue(entry.getValue(), dt, parallelAllowed, world);
            }
        }
        if (parallelAllowed) {
            rebuildLightCache();
        }

        if (collisionScene != null) collisionNanos += System.nanoTime() - updateStart;

        evaluateTriggers();

        if (prewarmHidden) {
            holdPrewarmSpawns();
        } else {
            drainInOrder(pendingSubEmitterSpawns);
        }
        drainCollisionReports();
        dedupeVerdicts.clear();
        // a finished emitter must not keep the entities/colliders (and their level) of its last tick
        if (allQueuesEmpty()) {
            collisionScene = null;
            activeTriggerColliders = CollisionScene.NO_COLLIDERS;
        }
    }

    private boolean allQueuesEmpty() {
        for (var queue : particles.values()) {
            if (!queue.isEmpty()) return false;
        }
        return true;
    }

    private void drainWaitToAdded(int maxParticles) {
        if (waitToAdded.isEmpty()) return;
        Queue<IParticle> held = null;
        if (isFxOriginZero()) {
            for (var p : waitToAdded) {
                if (holdWorldOriginFor(p)) break;
            }
        } else {
            // one written for an older Photon waits for the effect to be back at the world origin
            for (var it = waitToAdded.iterator(); it.hasNext(); ) {
                var p = it.next();
                if (holdWorldOriginFor(p)) {
                    if (held == null) held = new ArrayDeque<>();
                    held.add(p);
                    it.remove();
                }
            }
        }
        drainQueue(maxParticles);
        if (held != null) waitToAdded.addAll(held);
    }

    private void drainQueue(int maxParticles) {
        if (waitToAdded.isEmpty()) return;
        int cap = Math.max(16, Math.min(maxParticles, 256));
        boolean ring = maxParticles > 0 && runtime().getRingBufferMode() != ParticleConfig.RingBufferMode.Disabled;
        List<TileParticle> ringAdmits = null;
        for (var p : waitToAdded) {
            if (ring && p instanceof TileParticle tile && p.getRenderType() == config.particleRenderType) {
                if (ringAdmits == null) ringAdmits = new ArrayList<>();
                ringAdmits.add(tile);
            } else {
                particles.computeIfAbsent(p.getRenderType(), type -> new ArrayDeque<>(cap)).add(p);
            }
        }
        waitToAdded.clear();
        if (ringAdmits == null) return;
        var queue = particles.computeIfAbsent(config.particleRenderType, type -> new ArrayDeque<>(cap));
        int step = Math.min(maxParticles, ringAdmits.size());
        for (int from = 0; from < ringAdmits.size(); from += step) {
            int to = Math.min(ringAdmits.size(), from + step);
            makeRingRoom(queue, to - from, maxParticles);
            for (int i = from; i < to; i++) {
                queue.add(ringAdmits.get(i));
            }
        }
    }

    /**
     * Ring buffer: frees room for {@code incoming} (at most maxParticles) particles about to join the primary queue, the
     * oldest giving way first, in one pass over the queue.
     */
    private void makeRingRoom(Queue<IParticle> queue, int incoming, int maxParticles) {
        var ringMode = runtime().getRingBufferMode();
        if (maxParticles <= 0 || incoming <= 0 || ringMode == ParticleConfig.RingBufferMode.Disabled) return;
        int alive = 0;
        int activeRing = 0;
        for (var p : queue) {
            if (!p.isAlive()) continue;
            alive++;
            if (p instanceof TileParticle tile && !tile.isRingDisplaced()) activeRing++;
        }
        if (ringMode == ParticleConfig.RingBufferMode.PauseUntilReplaced) {
            int evict = alive + incoming - maxParticles;
            var iter = queue.iterator();
            while (evict > 0 && iter.hasNext()) {
                var existing = iter.next();
                if (!existing.isAlive()) {
                    iter.remove();
                } else if (existing instanceof TileParticle tile) {
                    tile.markRingDisplaced(true);
                    iter.remove();
                    evict--;
                }
            }
            return;
        }
        // LoopUntilReplaced: the oldest leave the loop and play out; past twice the cap they are cut
        int displace = activeRing + incoming - maxParticles;
        if (displace > 0) {
            for (var p : queue) {
                if (displace <= 0) break;
                if (p instanceof TileParticle tile && tile.isAlive() && !tile.isRingDisplaced()) {
                    tile.markRingDisplaced(false);
                    displace--;
                }
            }
        }
        int hardCap = maxParticles > Integer.MAX_VALUE / 2 ? Integer.MAX_VALUE : maxParticles * 2;
        int evict = alive + incoming - hardCap;
        var iter = queue.iterator();
        while (evict > 0 && iter.hasNext()) {
            var existing = iter.next();
            if (!existing.isAlive()) {
                iter.remove();
            } else if (existing instanceof TileParticle tile && tile.isRingDisplaced()) {
                tile.markRingDisplaced(true);
                iter.remove();
                evict--;
            }
        }
    }

    public void play() {
        playbackInitialized = true;
        if (playbackState == PlaybackState.Paused) {
            playbackState = PlaybackState.Playing;
            return;
        }
        if (playbackState == PlaybackState.Playing && !removed && authoredEmissionActive) {
            return;
        }
        this.removed = false;
        this.forceRemoved = false;
        this.windingDown = false;
        this.ageF = 0f;
        this.age = 0;
        this.t = 0f;
        this.hasFirstUpdate = false;
        this.emitterDelayInitialized = false;
        this.emitterDelayRemaining = 0f;
        this.accumulatedDistance = 0f;
        this.distanceEmissionRemainder = 0f;
        this.emissionRateAccum = 0f;
        this.stopPending = false;
        this.stopActionFired = false;
        this.authoredEmissionActive = true;
        this.playbackState = PlaybackState.Playing;
        if (!config.isAutoRandomSeed()) {
            random.setSeed(config.getRandomSeed());
        } else if (effectExecutor != null) {
            random.setSeed(effectExecutor.getRandomSource().nextLong());
        }
    }

    public void pause() {
        ensurePlaybackInitialized();
        if (playbackState == PlaybackState.Playing) {
            playbackState = PlaybackState.Paused;
        }
    }

    public void stop() {
        stop(false);
    }

    public void stop(boolean clear) {
        playbackInitialized = true;
        playbackState = PlaybackState.Stopped;
        authoredEmissionActive = false;
        stopPending = true;
        if (clear) {
            releaseSpawnedRuntimes(true);
            particles.clear();
            waitToAdded.clear();
            pendingSubEmitterSpawns.clear();
            pendingCollisionReports.clear();
            activeTriggerColliders = CollisionScene.NO_COLLIDERS;
            if (ribbonTrailManager != null) ribbonTrailManager.clear();
        } else {
            // ring-buffered and infinite particles must still play out
            this.windingDown = true;
            releaseSpawnedRuntimes(false);
        }
        checkStopAction();
    }

    public boolean isPlaybackPlaying() {
        ensurePlaybackInitialized();
        return playbackState == PlaybackState.Playing && !removed;
    }

    public boolean isPlaybackPaused() {
        ensurePlaybackInitialized();
        return playbackState == PlaybackState.Paused;
    }

    public boolean isPlaybackStopped() {
        ensurePlaybackInitialized();
        return playbackState == PlaybackState.Stopped || removed;
    }

    public void simulate(float ticks) {
        simulate(ticks, false);
    }

    public void simulate(float ticks, boolean restart) {
        if (!Float.isFinite(ticks) || ticks < 0f) {
            throw new IllegalArgumentException("simulate ticks must be finite and >= 0: " + ticks);
        }
        if (restart) {
            reset();
            playbackState = PlaybackState.Playing;
            authoredEmissionActive = true;
        } else {
            ensurePlaybackInitialized();
            if (playbackState == PlaybackState.Paused) {
                playbackState = PlaybackState.Playing;
            }
        }
        if (ticks == 0f) {
            if (playbackState == PlaybackState.Playing) {
                playbackState = PlaybackState.Paused;
            }
            return;
        }
        float remaining = ticks;
        while (remaining > 1e-6f) {
            onTickBegin();
            float step = Math.min(remaining, 1f);
            updateTick(step);
            remaining -= step;
        }
        if (playbackState == PlaybackState.Playing) {
            playbackState = PlaybackState.Paused;
        }
    }

    public void emit(int count) {
        emit(null, count);
    }

    public void emit(@Nullable EmitParams params) {
        emit(params, 1);
    }

    public void emit(@Nullable EmitParams params, int count) {
        if (count <= 0) return;
        ensurePlaybackInitialized();
        int maxParticles = effectiveMaxParticles(runtime().maxParticles.get());
        if (maxParticles <= 0) return;
        var ringMode = runtime().getRingBufferMode();
        boolean ringEnabled = ringMode != ParticleConfig.RingBufferMode.Disabled;
        int toEmit = ringEnabled ? Math.min(count, maxParticles) : Math.min(count, Math.max(0, maxParticles - getParticleAmount()));
        if (toEmit <= 0) return;
        particleBatchCount = Math.max(1, toEmit);
        particleBatchCursor = 0;
        int added = 0;
        for (int i = 0; i < toEmit; i++) {
            var particle = createNewParticle(params);
            if (!particle.isRemoved()) {
                particle.triggerBirthIfReady();
                waitToAdded.add(particle);
                added++;
            }
        }
        SubEmitterCapacityPool.noteAdded(subEmitterTemplate, this, added);
    }

    public void triggerSubEmitter(int index) {
        if (!runtime().subEmitters.isEnable()) return;
        var primaryQueue = particles.get(config.particleRenderType);
        if (primaryQueue != null && !primaryQueue.isEmpty()) {
            for (var p : primaryQueue) {
                if (p instanceof TileParticle tile && tile.isAlive()) {
                    runtime().subEmitters.triggerManual(this, index, tile, null);
                }
            }
        } else {
            var position = fxPosition();
            runtime().subEmitters.triggerManual(this, index, null,
                    SubEmitterSnapshot.at(fxToWorldFloat(new Vector3f(position))), position);
        }
    }

    public void triggerSubEmitter(int index, TileParticle particle) {
        if (particle == null || !runtime().subEmitters.isEnable()) return;
        runtime().subEmitters.triggerManual(this, index, particle, null);
    }

    public void triggerSubEmitter(int index, SubEmitterSnapshot snapshot) {
        if (snapshot == null || !runtime().subEmitters.isEnable()) return;
        runtime().subEmitters.triggerManual(this, index, null, snapshot);
    }

    public void setOnStopped(@Nullable Runnable onStopped) {
        this.onStopped = onStopped;
    }

    public void addStopListener(Consumer<ParticleEmitter> listener) {
        stopListeners.add(listener);
    }

    public void removeStopListener(Consumer<ParticleEmitter> listener) {
        stopListeners.remove(listener);
    }

    private void checkStopAction() {
        if (stopActionFired) return;
        boolean finishedNaturally = removed && getParticleAmount() == 0;
        boolean finishedStopped = stopPending && getParticleAmount() == 0;
        if (!finishedNaturally && !finishedStopped) {
            return;
        }
        stopActionFired = true;
        stopPending = false;
        switch (runtime().getStopAction()) {
            case None -> {}
            case Disable -> setSelfActive(false);
            case Destroy -> destroySubtree(transform);
            case Callback -> {
                try {
                    if (onStopped != null) {
                        onStopped.run();
                    }
                    for (var listener : stopListeners) {
                        listener.accept(this);
                    }
                } catch (RuntimeException e) {
                    if (!deferredFailed) {
                        deferredFailed = true;
                        Photon.LOGGER.error("A stop listener of {} failed; later failures are not logged", getName(), e);
                    }
                }
            }
        }
    }

    private void destroySubtree(Transform root) {
        for (var child : root.children()) {
            destroySubtree(child);
        }
        if (root == this.transform) {
            remove(true);
        } else if (root.sceneObject() instanceof FXObject fxChild) {
            fxChild.remove(true);
        }
    }

    private void updateParticleQueue(Queue<IParticle> queue, float dt, boolean parallelAllowed, @Nullable CollisionWorld world) {
        if (parallelAllowed && queue.size() >= PARALLEL_UPDATE_MIN_PARTICLES) { // parallel stream for particles tick.
            queue.removeIf(p -> !p.isAlive());
            setParallelLightPhase(true);
            if (world != null) world.beginParallel();
            collisionParallel = true;
            try {
                queue.parallelStream().forEach(p -> p.updateTick(dt));
            } finally {
                if (world != null) world.endParallel();
                setParallelLightPhase(false);
            }
        } else {
            var iter = queue.iterator();
            while (iter.hasNext()) {
                var particle = iter.next();
                if (!particle.isAlive()) {
                    iter.remove();
                } else {
                    particle.updateTick(dt);
                }
            }
        }
    }

    @Override
    protected boolean needsBlockScene() {
        var trails = config.trails;
        return runtime().trails.isEnable() && trails.getTrailType() == TrailsSetting.TrailType.ARA_TRAIL
                && trails.araConfig.physicsSetting.isEnable() && trails.araConfig.physicsSetting.collideWithBlocks;
    }

    /** Parallel particle updates, when enabled; with collision only where {@link CollisionWorld#isParallelSafe} allows. */
    private boolean useParallelUpdate() {
        if (!runtime().parallelUpdate.get()) return false;
        var physics = runtime().physics;
        if ((!physics.isEnable() || !physics.hasCollision()) && !needsBlockScene()) return true;
        var level = getLevel();
        return PhotonConfig.INSTANCE.collisionParallel.get() && CollisionWorld.isParallelSafe(level);
    }

    @Override
    protected boolean clearsLightCacheOnTickBegin() {
        // parallel emitters keep the cache across the tick (reads are cache-only during the
        // parallel phase) and rebuild it at tick end instead
        return !useParallelUpdate();
    }

    @Override
    public boolean isLooping() {
        return runtime().looping.get();
    }

    public void emitParticle(IParticle particle) {
        // it can die while being set up (no ground to snap to)
        if (particle instanceof TileParticle tile && tile.isRemoved()) return;
        holdWorldOriginFor(particle);
        waitToAdded.add(particle);
    }

    // a particle written for an older Photon keeps world positions, and with them its effect at the world origin
    private boolean holdWorldOriginFor(IParticle particle) {
        if (particle.getClass() == TileParticle.class || FXObject.followsFxOrigin(particle.getClass())) return false;
        holdWorldOrigin();
        return true;
    }

    /** Emission order of the next particle; orders what particle updates defer. */
    public int nextParticleSerial() {
        return particleSerial++;
    }

    @Override
    public int getLifetime() {
        return runtime().duration.get();
    }

    @Override
    protected void updateOrigin() {
        super.updateOrigin();
        setLifetime(getLifetime());
    }

    @Override
    public void reset() {
        super.reset();
        if (runtime != null) {
            runtime.clear(); // drop timeline overrides; fall back to authored config
        }
        releaseSpawnedRuntimes(true);
        this.particles.clear();
        this.waitToAdded.clear();
        if (ribbonTrailManager != null) ribbonTrailManager.clear();
        this.pendingSubEmitterSpawns.clear();
        this.pendingCollisionReports.clear();
        this.collisionScene = null;
        this.activeTriggerColliders = CollisionScene.NO_COLLIDERS;
        this.cachedScalingFrame = null;
        this.cachedSpawnFrame = null;
        this.cachedFrameEmitterToFx = null;
        this.cachedFrameSimToFx = null;
        this.simOriginValid = false;
        this.reportedTargets.clear();
        this.dedupeVerdicts.clear();
        this.sourceEntities = null;
        var groups = getScene() == null ? null : GROUP_MEMORY.get(getScene());
        if (groups != null) groups.remove(config.physics.collision.events.getGroup());
        this.collisionStats.reset();
        this.contactLogSize = 0;
        this.contactLogNext = 0;
        this.forceRemoved = false;
        this.particleSerial = 0;
        this.hasFirstUpdate = false;
        this.playbackInitialized = true;
        this.emitterDelayInitialized = false;
        this.emitterDelayRemaining = 0f;
        this.stopPending = false;
        this.stopActionFired = false;
        this.particleBatchCount = 1;
        this.particleBatchCursor = 0;
        this.accumulatedDistance = 0;
        this.distanceEmissionRemainder = 0;
        this.emissionRateAccum = 0;
        if (!config.isAutoRandomSeed()) {
            random.setSeed(config.getRandomSeed());
        } else if (effectExecutor != null) {
            random.setSeed(effectExecutor.getRandomSource().nextLong());
        }
        if (runtime().playOnAwake.get()) {
            this.playbackState = PlaybackState.Playing;
            this.authoredEmissionActive = true;
        } else {
            this.playbackState = PlaybackState.Stopped;
            this.authoredEmissionActive = false;
        }
    }

    @Override
    public void setRandomSeed(long seed) {
        // a fixed seed outranks a control clip's seed, so every restart plays the same
        super.setRandomSeed(config.isAutoRandomSeed() ? seed : config.getRandomSeed());
    }

    /** The render pass this emitter draws through (per-instance override pass, or the shared singleton). */
    public PhotonFXRenderPass effectiveRenderPass() {
        return runtime().effectiveRenderPass();
    }

    /** Lazily built CPU renderers (were owned by the 1.21 RenderPasses): quads for the tiles, ribbon/
     *  triangle renderers for the embedded per-particle trails. Transient render-only state. */
    @Nullable
    private transient TileParticleRenderer extractRenderer;
    @Nullable
    private transient TrailParticleRenderer trailExtractRenderer;
    @Nullable
    private transient AraTrailParticleRenderer araTrailExtractRenderer;

    @Override
    public RendererSetting.Runtime rendererRuntime() {
        return runtime().renderer;
    }

    @Override
    protected void bakeBatches(PhotonViewSettings settings,
                               List<PhotonWorldRenderState.DrawJob> out,
                               Camera camera, float partialTicks) {
        // GPU-instanced tile quads when the config qualifies; CPU baking otherwise
        if (!(canInstanceTiles() && extractInstancedTiles(settings, out, camera, partialTicks))) {
            // the tile quads (CPU), carrying per-particle records for any material that reads particle data;
            // billboards may be baked on a worker, a model reads mesh caches built on first use
            bakeGroup(settings, out, camera, partialTicks, rendererRuntime(), geometryMode(), this::bakeGeometry,
                    new CpuRecordSource(config.additionalGPUDataSetting, records -> tileRenderer().setCpuRecords(records),
                            on -> tileRenderer().setLinedUp(on)),
                    runtime().renderer.getVertexSortingMode().ordersParticles(),
                    runtime().renderer.getRenderMode() != ParticleRendererSetting.Mode.Model);
        }
        // The embedded per-particle trails (TrailsSetting) are separate geometry groups: their own
        // sub-config renderer/materials and primitive mode, mirroring TrailEmitter/AraTrailEmitter.
        // Queues are homogeneous (keyed by the spawning config's render pass), so the head's type
        // identifies each queue's group.
        var trails = config.trails;
        // Ribbon mode: strips linking the live tiles, drawn as one more trail group alongside the
        // per-particle trails (1.21 piped them into the trail config's pass)
        var ribbons = ribbonStrips();
        if (hasParticlesOf(TrailParticle.class) || !ribbons.isEmpty()) {
            if (trailExtractRenderer == null) {
                trailExtractRenderer = new TrailParticleRenderer();
            }
            var s = trails.config.additionalGPUDataSetting;
            var instanced = trails.config.defaultRenderRuntime.isUseGPUInstance();
            if (instanced) {
                // capacity is PER TRAIL: each writes up to tails+1 segments and tails+3 points
                // (pushed head + 2 pads) — the 1.21 pre-scan bounds, over this frame's render tails
                var tails = TrailParticleRenderer.prepareAll(ribbons, partialTicks);
                var trailCount = ribbons.size();
                for (var queue : particles.values()) {
                    if (queue.peek() instanceof TrailParticle) {
                        tails += TrailParticleRenderer.prepareAll(queue, partialTicks);
                        trailCount += queue.size();
                    }
                }
                var offset = new Vector3f(PhotonCameraUtils.facingEye(camera))
                        .sub(PhotonCameraUtils.renderOrigin(camera));
                instanced = bakeInstancedGroup(settings, out, camera, trails.config.defaultRenderRuntime, s,
                        PhotonPipelines.InstancedVariant.TRAIL,
                        BaseMesh.quads(PhotonWorldRenderState.segmentQuad(), 6),
                        (tails + trailCount) * 4, (tails + 3 * trailCount) * 12, offset,
                        (instances, points, data, custom) -> {
                            var count = 0;
                            for (var queue : particles.values()) {
                                if (queue.peek() instanceof TrailParticle) {
                                    count += trailExtractRenderer.fillInstances(queue, camera, partialTicks,
                                            instances, points, s, data, custom);
                                }
                            }
                            if (!ribbons.isEmpty()) {
                                count += trailExtractRenderer.fillInstances(ribbons, camera, partialTicks,
                                        instances, points, s, data, custom);
                            }
                            return count;
                        });
            }
            if (!instanced) {
                bakeGroup(settings, out, camera, partialTicks, trails.config.defaultRenderRuntime,
                        PrimitiveTopology.TRIANGLE_STRIP, (geometry, cam, pt) -> {
                            renderQueuesOf(TrailParticle.class,
                                    queue -> trailExtractRenderer.renderQueue(geometry, queue, cam, pt));
                            if (!ribbons.isEmpty()) {
                                trailExtractRenderer.renderQueue(geometry, ribbons, cam, pt);
                            }
                        });
            }
        }
        if (hasParticlesOf(AraTrailParticle.class)) {
            if (araTrailExtractRenderer == null) {
                araTrailExtractRenderer = new AraTrailParticleRenderer(trails.araConfig);
            }
            var s = trails.araConfig.additionalGPUDataSetting;
            var araTube = trails.araConfig.section.isEnable();
            var instanced = trails.araConfig.defaultRenderRuntime.isUseGPUInstance()
                    && (araTube || !(trails.araConfig.highQualityCorners
                            && trails.araConfig.alignment != AraTrailConfig.TrailAlignment.Local));
            if (instanced) {
                var pointCapacity = 2;
                for (var queue : particles.values()) {
                    if (queue.peek() instanceof AraTrailParticle) {
                        pointCapacity += AraTrailParticleRenderer.prepareAll(queue, partialTicks);
                    }
                }
                var araMesh = araTube ? araTrailExtractRenderer.tubeMesh()
                        : BaseMesh.quads(PhotonWorldRenderState.araQuad(), 6);
                instanced = araMesh != null
                        && bakeInstancedGroup(settings, out, camera, trails.araConfig.defaultRenderRuntime, s,
                        araTube ? PhotonPipelines.InstancedVariant.ARA_TUBE : PhotonPipelines.InstancedVariant.ARA,
                        araMesh,
                        pointCapacity * (araTube ? 1 : 4), pointCapacity * 16, new Vector3f(),
                        (instances, points, data, custom) -> {
                            var count = 0;
                            for (var queue : particles.values()) {
                                if (queue.peek() instanceof AraTrailParticle) {
                                    count += araTrailExtractRenderer.fillInstances(queue, camera, partialTicks,
                                            araTube, instances, points, data, custom);
                                }
                            }
                            return count;
                        });
            }
            if (!instanced) {
                bakeGroup(settings, out, camera, partialTicks, trails.araConfig.defaultRenderRuntime,
                        PrimitiveTopology.TRIANGLES, (geometry, cam, pt) ->
                                renderQueuesOf(AraTrailParticle.class,
                                        queue -> araTrailExtractRenderer.renderQueue(geometry, queue, cam, pt)));
            }
        }
    }

    private boolean canInstanceTiles() {
        var renderer = runtime().renderer;
        return renderer.isUseGPUInstance()
                && renderer.getRenderMode() != ParticleRendererSetting.Mode.None;
    }

    /** The variant the tiles draw instanced as: the base mesh, the VAO layout and every material's pipeline follow it. */
    private static PhotonPipelines.InstancedVariant tileVariant(boolean model, boolean tangent, boolean vat) {
        if (!model) return PhotonPipelines.InstancedVariant.TILE;
        if (vat) {
            return tangent ? PhotonPipelines.InstancedVariant.MODEL_VAT_TANGENT : PhotonPipelines.InstancedVariant.MODEL_VAT;
        }
        return tangent ? PhotonPipelines.InstancedVariant.MODEL_TANGENT : PhotonPipelines.InstancedVariant.MODEL;
    }

    /** Extract the tiles as instanced draws (billboard quad or baked model mesh). */
    private boolean extractInstancedTiles(PhotonViewSettings settings,
                                          List<PhotonWorldRenderState.DrawJob> out,
                                          Camera camera, float partialTicks) {
        var tiles = tileRenderer();
        var renderer = runtime().renderer;
        var setting = config.additionalGPUDataSetting;
        var tileCount = 0;
        for (var queue : particles.values()) {
            if (queue.peek() instanceof TileParticle) {
                tileCount += queue.size();
            }
        }
        // a sort mode that orders particles is applied by the fill itself; plain distance is the record permutation
        var selfSorted = renderer.getVertexSortingMode().ordersParticles();
        if (renderer.getRenderMode() != ParticleRendererSetting.Mode.Model) {
            var uvMask = uvAnimMask(tiles, null);
            return bakeInstancedGroup(settings, out, camera, renderer, setting,
                    PhotonPipelines.InstancedVariant.TILE,
                    BaseMesh.quads(PhotonWorldRenderState.tileQuad(), 6),
                    tileCount * TileParticleRenderer.INSTANCE_FLOATS, 0, new Vector3f(),
                    (instances, points, data, custom) -> {
                        var count = 0;
                        for (var queue : particles.values()) {
                            if (queue.peek() instanceof TileParticle) {
                                count += tiles.fillInstances(queue, camera, partialTicks, instances, setting, data,
                                        custom);
                            }
                        }
                        return count;
                    },
                    new InstancedOptions(uvMask, 0L, selfSorted, false), true);
        }
        var source = renderer.getModelSource();
        if (source == null) {
            return false; // no model — the CPU path renders the fallback
        }
        // The user decides whether to upload tangent vertex data (renderer settings, Model mode only —
        // only a mesh has tangents). It selects the instanced VARIANT, so the base mesh, the VAO layout and
        // every material/sub-pass pipeline of this group are built from one decision and cannot disagree.
        var tangent = renderer.isTangent();
        var meshAttr = materialsUseMeshAttributes(renderer.getMaterials());
        var multi = source.asMultiMesh();
        if (multi != null && multi.meshCount() > 1) {
            return extractMultiMeshTiles(settings, out, camera, partialTicks, multi, tangent, meshAttr);
        }
        tiles.trimModelBuffers(1);
        var mesh = modelBaseMesh(tiles, 0, source, tangent, meshAttr);
        if (mesh == null) {
            return false; // no mesh — the CPU path renders the fallback
        }
        var uvMask = uvAnimMask(tiles, source);
        // A baked pose table puts every particle at its own frame of the animation, which the vertex stage
        // can only do from a table — so like the tangent it selects the VARIANT, not a bind-time flag.
        var vat = mesh.vat() != null;
        var customPhase = vat && TileParticleRenderer.vertexAnimationFor(source, source.getMesh()) instanceof
                VertexAnimation animation && animation.usesCustomPhase();
        return bakeInstancedGroup(settings, out, camera, renderer, setting,
                tileVariant(true, tangent, vat), mesh,
                tileCount * TileParticleRenderer.MODEL_INSTANCE_FLOATS, 0, new Vector3f(),
                (instances, points, data, custom) -> {
                    var count = 0;
                    for (var queue : particles.values()) {
                        if (queue.peek() instanceof TileParticle) {
                            count += tiles.fillInstancesModel(queue, camera, partialTicks, instances, setting, data,
                                    custom);
                        }
                    }
                    return count;
                },
                new InstancedOptions(uvMask, uvMask != 0 ? MODEL_UV_CHANNELS : 0L, selfSorted, customPhase));
    }

    /**
     * A multi-mesh model: every particle picks a sub-mesh, each sub-mesh uploads its particles once, and the group
     * draws them in order — one range per sub-mesh unsorted, one per run of same-mesh particles sorted. Every sort
     * mode is applied by the fill here, plain distance included, since a record permutation could only sort within
     * one sub-mesh.
     */
    private boolean extractMultiMeshTiles(PhotonViewSettings settings, List<PhotonWorldRenderState.DrawJob> out,
                                          Camera camera, float partialTicks, MultiMeshModelSource multi,
                                          boolean tangent, boolean meshAttr) {
        var tiles = tileRenderer();
        var renderer = runtime().renderer;
        var setting = config.additionalGPUDataSetting;
        var meshCount = multi.meshCount();
        tiles.trimModelBuffers(meshCount);
        var all = tileParticles();
        var counts = tiles.collectMultiOrder(multi, all, camera, partialTicks);
        try {
            var subMeshes = new SubMesh[meshCount];
            var uvMasks = new int[meshCount];
            var drawn = new boolean[meshCount];
            var unionMask = 0;
            var customPhase = false;
            for (int m = 0; m < meshCount; m++) {
                if (counts[m] == 0) continue;
                var sub = multi.meshAt(m);
                var mesh = modelBaseMesh(tiles, m, sub, tangent, meshAttr);
                if (mesh == null) continue; // an empty entry: its particles draw nothing, as on the CPU
                var vat = mesh.vat() != null;
                customPhase |= vat && TileParticleRenderer.vertexAnimationFor(sub, sub.getMesh()) instanceof
                        VertexAnimation animation && animation.usesCustomPhase();
                uvMasks[m] = tiles.uvAnimMask(all, sub);
                unionMask |= uvMasks[m];
                var index = m;
                subMeshes[m] = new SubMesh(tileVariant(true, tangent, vat), mesh,
                        counts[m] * TileParticleRenderer.MODEL_INSTANCE_FLOATS,
                        (instances, points, data, custom) -> tiles.fillSubMesh(index, sub, camera, partialTicks,
                                instances, setting, data, custom));
                drawn[m] = true;
            }
            var runs = tiles.multiRuns(counts, drawn);
            return bakeInstancedMultiMesh(settings, out, camera, renderer, setting, subMeshes, runs, uvMasks,
                    new InstancedOptions(0, unionMask != 0 ? MODEL_UV_CHANNELS : 0L, true, customPhase));
        } finally {
            tiles.releaseMultiOrder();
        }
    }

    /** Every live tile, across the tile queues — one queue is handed over as it is. */
    private Collection<IParticle> tileParticles() {
        Collection<IParticle> only = null;
        List<IParticle> merged = null;
        for (var queue : particles.values()) {
            if (!(queue.peek() instanceof TileParticle)) continue;
            if (only == null && merged == null) {
                only = queue;
            } else {
                if (merged == null) {
                    merged = new ArrayList<>(only);
                    only = null;
                }
                merged.addAll(queue);
            }
        }
        return merged != null ? merged : only != null ? only : List.of();
    }

    /** The texture-sheet channels across the tile queues; {@code model} strips UV0 over block-atlas UVs. */
    private int uvAnimMask(TileParticleRenderer tiles, @Nullable IModelSource model) {
        var mask = 0;
        for (var queue : particles.values()) {
            if (queue.peek() instanceof TileParticle) {
                mask |= tiles.uvAnimMask(queue, model);
            }
        }
        return mask;
    }

    /**
     * One model's instanced base mesh, from {@code slot} of the renderer's buffers: its geometry, its pose table when
     * it has a usable one, and its own vertex attributes when a material reads them. Null when there is no mesh.
     */
    @Nullable
    private static BaseMesh modelBaseMesh(TileParticleRenderer tiles, int slot, IModelSource source, boolean tangent,
                                          boolean meshAttr) {
        var buffers = tiles.modelBuffers(slot, source, tangent);
        if (buffers == null || buffers.vertices() == null || buffers.indices() == null || buffers.indexCount() == 0) {
            return null;
        }
        var mesh = new BaseMesh(buffers.vertices(), buffers.indexCount(), buffers.indices(), buffers.reversedIndices());
        var animation = TileParticleRenderer.vertexAnimationFor(source, source.getMesh());
        if (animation != null) {
            var table = animation.buffer();
            // the table could not be uploaded — draw the rest pose rather than nothing
            if (table != null) {
                mesh = mesh.withVat(table, PhotonVatUniforms.sliceFor(PhotonVatUniforms.Values.of(
                        animation.vertexCount(), animation.frames(), animation.phase())));
            }
        }
        if (meshAttr) {
            var attributes = buffers.meshAttributes(source.getMesh());
            mesh = mesh.withMeshAttr(attributes, buffers.hasMeshAttributes());
        }
        return mesh;
    }

    private static boolean materialsUseMeshAttributes(List<MaterialSetting> materials) {
        for (var materialSetting : materials) {
            if (materialSetting.getMaterial().usesMeshAttributes()) {
                return true;
            }
        }
        return false;
    }

    /** The sheet's frame a model's UV0 remap reads out of {@code PhotonData} — MIRRORED FROM particle.glsl. */
    private static final long MODEL_UV_CHANNELS = PhotonGpuChannels.maskOf(PhotonGpuChannels.Kind.TILE_MODEL,
            List.of("addition_gpu_data.uv_frame"));

    /**
     * The ribbon strips linking this emitter's live particles when the Trails module is in Ribbon mode, empty
     * otherwise. They are rebuilt from the particles for every bake and stay valid until the next one.
     */
    private List<IParticle> ribbonStrips() {
        var trails = runtime().trails;
        if (trails.isEnable() && trails.trailType.get() == TrailsSetting.TrailType.TRAIL
                && trails.getMode() == TrailsSetting.Mode.Ribbon) {
            return ribbonTrails().prepare(this, trails.getRibbonCount(), trails.isAttachRibbonsToTransform());
        }
        if (ribbonTrailManager != null) {
            ribbonTrailManager.clear();
        }
        return List.of();
    }

    private void warmCustomSpaces() {
        if (runtime().forceOverLifetime.getSimulationSpace() == ValueSpace.Custom) {
            CustomSpace.warm(config.forceOverLifetime.customSpace, getScene());
        }
        if (runtime().velocityOverLifetime.space.get() == ValueSpace.Custom) {
            CustomSpace.warm(config.velocityOverLifetime.customSpace, getScene());
        }
        if (runtime().limitVelocity.getSpace() == ValueSpace.Custom) {
            CustomSpace.warm(config.limitVelocity.customSpace, getScene());
        }
        if (runtime().rotationOverLifetime.space.get() == ValueSpace.Custom) {
            CustomSpace.warm(config.rotationOverLifetime.customSpace, getScene());
        }
    }

    /**
     * Also the renderer the tiles bake through, the custom spaces their orientation reads, and the space of every
     * emitter their particles come from.
     */
    @Override
    protected void prepareParallelBake() {
        super.prepareParallelBake();
        tileRenderer();
        warmCustomSpaces();
        IParticleEmitter last = this;
        for (var queue : particles.values()) {
            for (var particle : queue) {
                if (particle instanceof TileParticle tile && tile.getEmitter() != last) {
                    last = tile.getEmitter();
                    last.getSimToFx();
                    last.getFxToSim();
                    last.getSimSpaceScale();
                    last.getSimSpaceRotation();
                }
            }
        }
    }

    private boolean hasParticlesOf(Class<?> type) {
        for (var queue : particles.values()) {
            if (type.isInstance(queue.peek())) {
                return true;
            }
        }
        return false;
    }

    private void renderQueuesOf(Class<?> type, Consumer<Queue<IParticle>> render) {
        for (var queue : particles.values()) {
            if (type.isInstance(queue.peek())) {
                render.accept(queue);
            }
        }
    }

    private TileParticleRenderer tileRenderer() {
        if (extractRenderer == null) {
            extractRenderer = new TileParticleRenderer(runtime().renderer, config.additionalGPUDataSetting);
        }
        return extractRenderer;
    }

    @Override
    protected void bakeGeometry(VertexConsumer geometry, Camera camera, float partialTicks) {
        var extractRenderer = tileRenderer();
        for (var queue : this.particles.values()) {
            // tiles only — trail queues extract as their own groups (see extractBatches)
            if (queue.peek() instanceof TileParticle) {
                extractRenderer.renderQueue(geometry, queue, camera, partialTicks);
            }
        }
    }

    @Override
    public int getParticleAmount() {
        // plain loop: called every tick from isAlive/isPlaying — a Stream here is pure allocation churn
        var amount = waitToAdded.size();
        for (var queue : getParticles().values()) {
            amount += queue.size();
        }
        return amount;
    }

    @Override
    @Nullable
    public AABB getCullBox(float partialTicks) {
        // per-emitter cull (slot-or-config); not a batching concern, so it never forces an override pass
        var cull = runtime().renderer.getCull();
        return cull.isEnable() ? cull.getCullAABB(this, partialTicks) : null;
    }

    // one instance: the manager holds providers weakly and removes them by identity
    private final LightProvider lightProvider = this::submitParticleLights;
    @Nullable
    private Level lightLevel;

    private void updateLightRegistration() {
        registerLights(runtime().lightEmission.isEnable() ? getLevel() : null);
    }

    private void registerLights(@Nullable Level level) {
        if (level == lightLevel) return;
        if (lightLevel != null) DynamicLightManager.removeProvider(lightLevel, lightProvider);
        if (level != null) DynamicLightManager.addProvider(level, lightProvider);
        lightLevel = level;
    }

    private void submitParticleLights(LightSink sink, float partialTick) {
        if (!runtime().lightEmission.isEnable() || !isAlive() || !isVisible() || isDiscarded()) return;
        runtime().lightEmission.submit(particles.values(), sink, partialTick);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        releaseSpawnedRuntimes(true);
        registerLights(null);
        if (extractRenderer != null) {
            // its model buffers are this emitter's own, and a GL buffer outlives the object that dropped it
            extractRenderer.close();
            extractRenderer = null;
        }
        collisionScene = null;
        collisionWorld = null;
        activeTriggerColliders = CollisionScene.NO_COLLIDERS;
        cachedScalingFrame = null;
        cachedSpawnFrame = null;
        cachedFrameEmitterToFx = null;
        cachedFrameSimToFx = null;
        if (subEmitterTemplate != null) {
            SubEmitterCapacityPool.unregister(subEmitterTemplate, this);
            subEmitterTemplate = null;
        }
        subEmitterInheritance = null;
        if (ribbonTrailManager != null) {
            ribbonTrailManager.clear();
            ribbonTrailManager = null;
        }
        if (runtime != null) {
            runtime.clearRenderOverride();
        }
    }

    @Override
    public void remove(boolean force) {
        super.remove(force);
        releaseSpawnedRuntimes(force);
        if (force) {
            forceRemoved = true;
            registerLights(null);
            if (subEmitterTemplate != null) {
                SubEmitterCapacityPool.unregister(subEmitterTemplate, this);
                subEmitterTemplate = null;
            }
            subEmitterInheritance = null;
            if (ribbonTrailManager != null) {
                ribbonTrailManager.clear();
                ribbonTrailManager = null;
            }
            particles.clear();
            waitToAdded.clear();
            pendingSubEmitterSpawns.clear();
            pendingCollisionReports.clear();
            collisionScene = null;
            collisionWorld = null;
            activeTriggerColliders = CollisionScene.NO_COLLIDERS;
            cachedScalingFrame = null;
            cachedSpawnFrame = null;
            cachedFrameEmitterToFx = null;
            cachedFrameSimToFx = null;
            if (runtime != null) {
                runtime.clearRenderOverride(); // free the per-instance override pass's GL on force removal
            }
        }
    }

    @Override
    public void drawEditorAfterWorld(SceneView.ParticleSceneEditor scene, RenderUtils.ImmediateDraw draw, float partialTicks) {
        if(scene.sceneView().isShapeVisible()) {
            runtime().shape.drawGuideLines(draw, partialTicks, this);
        }
        if (CollisionDebug.enabled) {
            drawCollisionDebug(draw);
        }
    }

    public int nextParticleBatchIndex() {
        return particleBatchCursor++;
    }

    public int getParticleBatchCount() {
        return particleBatchCount;
    }
}
