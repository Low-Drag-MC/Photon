package com.lowdragmc.photon.client.gameobject.emitter.particle;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigSelector;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.NumberConfigurator;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.TransformRef;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.math.Range;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.FlexWrap;
import net.minecraft.network.chat.Component;
import java.util.concurrent.ThreadLocalRandom;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialContext;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.particle.ParticleLifetime;
import com.lowdragmc.photon.client.gameobject.emitter.data.*;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.*;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Color;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Gradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.RandomColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.RandomGradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.GradientRandomColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRConstantColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRRandomColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRGradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRRandomGradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRGradientRandomColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TileParticleRenderer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Vector3f;

import javax.annotation.Nonnull;
import javax.annotation.ParametersAreNonnullByDefault;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

import static org.lwjgl.opengl.GL30.glBindVertexArray;

/**
 * @author KilaBash
 * @date 2023/6/11
 * @implNote ParticleConfig
 */
public class ParticleConfig implements IConfigurable, IPersistedSerializable {
    /** Unity gravity acceleration in blocks/tick² ({@code 9.81 m/s² / 20²}). */
    public static final float GRAVITY_PER_TICK_SQ = 9.81f / 400f;

    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.duration", tips = "photon.emitter.config.duration")
    @ConfigNumber(range = {1, Integer.MAX_VALUE})
    protected int duration = 100;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.looping", tips = "photon.emitter.config.looping")
    protected boolean looping = true;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.autoPrewarm", tips = "photon.emitter.config.autoPrewarm")
    protected boolean autoPrewarm = false;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.prewarm", tips = "photon.emitter.config.prewarm")
    @ConfigNumber(range = {0, Integer.MAX_VALUE})
    protected int prewarm = 0;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.startDelay", tips = "photon.emitter.config.startDelay")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, min = 0, curveConfig = @CurveConfig(bound = {0, 100}, xAxis = "duration", yAxis = "delay"))
    protected NumberFunction startDelay = NumberFunction.constant(0);
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.delayMode", tips = "photon.emitter.config.delayMode")
    protected DelayMode delayMode = DelayMode.Emitter;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.startLifetime", tips = "photon.emitter.config.startLifetime")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, min = 0, defaultValue = 100, curveConfig = @CurveConfig(bound = {0, 200}, xAxis = "duration", yAxis = "life time"))
    protected NumberFunction startLifetime = NumberFunction.constant(100);
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.lifetimeMode", tips = "photon.emitter.config.lifetimeMode")
    protected ParticleLifetime.Mode lifetimeMode = ParticleLifetime.Mode.Once;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.startSpeed", tips = "photon.emitter.config.startSpeed")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, defaultValue = 1f, curveConfig = @CurveConfig(bound = {-2, 2}, xAxis = "duration", yAxis = "speed"))
    protected NumberFunction startSpeed = NumberFunction.constant(1);
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.startSize", tips = "photon.emitter.config.startSize")
    @NumberFunction3Config(common = @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, min = 0, defaultValue = 0.1f, curveConfig = @CurveConfig(bound = {0, 1}, xAxis = "duration", yAxis = "size")))
    protected NumberFunction3 startSize = new NumberFunction3(0.1, 0.1, 0.1);
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.startRotation", tips = "photon.emitter.config.startRotation")
    @NumberFunction3Config(affectX = false, affectY = false, common = @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, wheelDur = 10, curveConfig = @CurveConfig(bound = {0, 360}, xAxis = "duration", yAxis = "rotation")))
    protected NumberFunction3 startRotation = new NumberFunction3(0, 0, 0);
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.startColor", tips = "photon.emitter.config.startColor")
    @NumberFunctionConfig(types = {Color.class, RandomColor.class, Gradient.class, RandomGradient.class, GradientRandomColor.class,
            HDRConstantColor.class, HDRRandomColor.class, HDRGradient.class, HDRRandomGradient.class, HDRGradientRandomColor.class}, defaultValue = -1)
    protected NumberFunction startColor = NumberFunction.color(-1);
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.gravityModifier", tips = "photon.emitter.config.gravityModifier")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, curveConfig = @CurveConfig(bound = {0, 1}, xAxis = "duration", yAxis = "gravity"))
    protected NumberFunction gravityModifier = NumberFunction.constant(0);
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.gravityMode", tips = "photon.emitter.config.gravityMode")
    protected GravityMode gravityMode = GravityMode.Unity;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.simulationSpace", tips = "photon.emitter.config.simulationSpace")
    @ConfigSelector(subConfiguratorBuilder = "createSpaceConfigurator")
    protected Space simulationSpace = Space.Local;
    @Persisted
    public final TransformRef customSpace = new TransformRef();
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.simulationSpeed", tips = "photon.emitter.config.simulationSpeed")
    @ConfigNumber(range = {0, 16}, wheel = 0.1)
    protected float simulationSpeed = 1f;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.scalingMode", tips = "photon.emitter.config.scalingMode")
    protected ScalingMode scalingMode = ScalingMode.Hierarchy;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.emitterVelocityMode", tips = "photon.emitter.config.emitterVelocityMode")
    protected EmitterVelocityMode emitterVelocityMode = EmitterVelocityMode.Transform;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.customEmitterVelocity", tips = "photon.emitter.config.customEmitterVelocity")
    protected Vector3f customEmitterVelocity = new Vector3f();
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.maxParticles", tips = "photon.emitter.config.maxParticles")
    @ConfigNumber(range = {0, 100000}, wheel = 100)
    protected int maxParticles = 2000;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.playOnAwake", tips = "photon.emitter.config.playOnAwake")
    protected boolean playOnAwake = true;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.stopAction", tips = "photon.emitter.config.stopAction")
    protected StopAction stopAction = StopAction.None;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.ringBufferMode", tips = "photon.emitter.config.ringBufferMode")
    @ConfigSelector(subConfiguratorBuilder = "createRingBufferConfigurator")
    protected RingBufferMode ringBufferMode = RingBufferMode.Disabled;
    @Setter
    @Getter
    @Persisted
    protected Range ringBufferLoopRange = Range.of(0f, 1f);
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.autoRandomSeed", tips = "photon.emitter.config.autoRandomSeed")
    protected boolean autoRandomSeed = true;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.randomSeed", tips = "photon.emitter.config.randomSeed")
    @ConfigNumber(range = {0, 4294967295L}, wheel = 1, type = ConfigNumber.Type.LONG)
    protected long randomSeed = 0L;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.parallelUpdate", tips = {"photon.emitter.config.parallelUpdate.0",
            "photon.emitter.config.parallelUpdate.1"})
    protected boolean parallelUpdate = false;
    @Configurable(name = "ParticleConfig.emission", subConfigurable = true, tips = "photon.emitter.config.emission")
    public final EmissionSetting emission = new EmissionSetting();
    @Configurable(name = "ParticleConfig.shape", subConfigurable = true, tips = "photon.emitter.config.shape")
    public final ShapeSetting shape = new ShapeSetting();
    @Configurable(name = "ParticleConfig.renderer", subConfigurable = true, tips = "photon.emitter.config.renderer")
    public final ParticleRendererSetting renderer = new ParticleRendererSetting(this);
    @Configurable(name = "ParticleConfig.physics", subConfigurable = true, tips = "photon.emitter.config.physics")
    public final PhysicsSetting physics = new PhysicsSetting(this);
    @Configurable(name = "ParticleConfig.triggers", subConfigurable = true, tips = "photon.emitter.config.triggers")
    public final TriggersSetting triggers = new TriggersSetting();
    @Configurable(name = "ParticleConfig.fixedLight", subConfigurable = true, tips = "photon.emitter.config.lights")
    public final LightOverLifetimeSetting lights = new LightOverLifetimeSetting();
    @Configurable(name = "ParticleConfig.velocityOverLifetime", subConfigurable = true, tips = "photon.emitter.config.velocityOverLifetime")
    public final VelocityOverLifetimeSetting velocityOverLifetime = new VelocityOverLifetimeSetting();
    @Configurable(name = "ParticleConfig.limitVelocity", subConfigurable = true, tips = "photon.emitter.config.limitVelocity")
    public final LimitVelocitySetting limitVelocity = new LimitVelocitySetting();
    @Configurable(name = "ParticleConfig.inheritVelocity", subConfigurable = true, tips = "photon.emitter.config.inheritVelocity")
    public final InheritVelocitySetting inheritVelocity = new InheritVelocitySetting();
    @Configurable(name = "ParticleConfig.lifetimeByEmitterSpeed", subConfigurable = true, tips = "photon.emitter.config.lifetimeByEmitterSpeed")
    public final LifetimeByEmitterSpeedSetting lifetimeByEmitterSpeed = new LifetimeByEmitterSpeedSetting();
    @Configurable(name = "ParticleConfig.forceOverLifetime", subConfigurable = true, tips = "photon.emitter.config.forceOverLifetime")
    public final ForceOverLifetimeSetting forceOverLifetime = new ForceOverLifetimeSetting();
    @Configurable(name = "ParticleConfig.externalForces", subConfigurable = true, tips = "photon.emitter.config.externalForces")
    public final ExternalForcesSetting externalForces = new ExternalForcesSetting();
    @Configurable(name = "ParticleConfig.colorOverLifetime", subConfigurable = true, tips = "photon.emitter.config.colorOverLifetime")
    public final ColorOverLifetimeSetting colorOverLifetime = new ColorOverLifetimeSetting();
    @Configurable(name = "ParticleConfig.colorBySpeed", subConfigurable = true, tips = "photon.emitter.config.colorBySpeed")
    public final ColorBySpeedSetting colorBySpeed = new ColorBySpeedSetting();
    @Configurable(name = "ParticleConfig.sizeOverLifetime", subConfigurable = true, tips = "photon.emitter.config.sizeOverLifetime")
    public final SizeOverLifetimeSetting sizeOverLifetime = new SizeOverLifetimeSetting();
    @Configurable(name = "ParticleConfig.sizeBySpeed", subConfigurable = true, tips = "photon.emitter.config.sizeBySpeed")
    public final SizeBySpeedSetting sizeBySpeed = new SizeBySpeedSetting();
    @Configurable(name = "ParticleConfig.rotationOverLifetime", subConfigurable = true, tips = "photon.emitter.config.rotationOverLifetime")
    public final RotationOverLifetimeSetting rotationOverLifetime = new RotationOverLifetimeSetting();
    @Configurable(name = "ParticleConfig.rotationBySpeed", subConfigurable = true, tips = "photon.emitter.config.rotationBySpeed")
    public final RotationBySpeedSetting rotationBySpeed = new RotationBySpeedSetting();
    @Configurable(name = "ParticleConfig.noise", subConfigurable = true, tips = "photon.emitter.config.noise")
    public final NoiseSetting noise = new NoiseSetting();
    @Configurable(name = "ParticleConfig.uvAnimation", subConfigurable = true, tips = "photon.emitter.config.uvAnimation")
    public final UVAnimationSetting uvAnimation = new UVAnimationSetting();
    @Configurable(name = "ParticleConfig.lightEmission", subConfigurable = true, tips = "photon.emitter.config.lightEmission")
    public final LightEmissionSetting lightEmission = new LightEmissionSetting();
    @Configurable(name = "ParticleConfig.trails", subConfigurable = true, tips = "photon.emitter.config.trails")
    public final TrailsSetting trails = new TrailsSetting();
    @Configurable(name = "ParticleConfig.subEmitters", subConfigurable = true, tips = "photon.emitter.config.sub_emitters")
    public final SubEmittersSetting subEmitters = new SubEmittersSetting();
    @Configurable(name = "ParticleConfig.additionalGPUDataSetting", subConfigurable = true, tips = "photon.emitter.config.additional_gpu_data")
    public final ParticleAdditionalGPUDataSetting additionalGPUDataSetting = new ParticleAdditionalGPUDataSetting(this);

    // runtime
    /** Shared default render runtime (no overrides → reads config) that the shared pass draws with;
     *  per-emitter overriding runtimes come from {@code ParticleRuntime.renderer}. */
    public final ParticleRendererSetting.Runtime defaultRenderRuntime = renderer.createRuntime();
    public final RenderPass particleRenderType = createRenderPass(defaultRenderRuntime);

    /**
     * Build a tile render pass bound to {@code renderRuntime} (the slot-or-config render runtime): the
     * shared {@link #particleRenderType} uses {@link #defaultRenderRuntime}; a per-emitter override builds
     * another with that emitter's overriding runtime (see {@code ParticleRuntime.renderer}). Equal
     * effective values produce equal passes, so the pipeline still merges them into one draw.
     */
    public RenderPass createRenderPass(ParticleRendererSetting.Runtime renderRuntime) {
        return new RenderPass(renderRuntime);
    }

    public enum Space {
        Local,
        World,
        Custom
    }

    public enum DelayMode {
        Emitter,
        Particle
    }

    public enum GravityMode {
        Unity,
        Legacy
    }

    public enum RingBufferMode {
        Disabled,
        PauseUntilReplaced,
        LoopUntilReplaced
    }

    public enum StopAction {
        None,
        Disable,
        Destroy,
        Callback
    }

    public enum ScalingMode {
        Hierarchy,
        Local,
        Shape
    }

    public enum EmitterVelocityMode {
        Transform,
        Entity,
        Custom
    }

    public ParticleConfig() {
        renderer.getMaterials().add(new MaterialSetting());
        // route the shared renderer's structure-change teardown to the shared pass (a per-emitter
        // override copy routes to its own override pass instead — see ParticleRendererSetting.copy)
        renderer.setOwnerRenderPass(particleRenderType);
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        int startIndex = father.getConfigurators().size();
        IConfigurable.super.buildConfigurator(father);

        Configurator autoPrewarmRow = null;
        Configurator prewarmRow = null;
        Configurator customEmitterVelocityRow = null;
        NumberConfigurator randomSeedRow = null;
        var configurators = father.getConfigurators();
        for (int i = startIndex; i < configurators.size(); i++) {
            var row = configurators.get(i);
            var field = row.getSourceField();
            if (field == null) continue;
            switch (field.getName()) {
                case "autoPrewarm" -> autoPrewarmRow = row;
                case "prewarm" -> prewarmRow = row;
                case "customEmitterVelocity" -> customEmitterVelocityRow = row;
                case "randomSeed" -> {
                    if (row instanceof NumberConfigurator num) {
                        randomSeedRow = num;
                    }
                }
            }
        }

        if (randomSeedRow != null) {
            var seedField = randomSeedRow;
            seedField.inlineContainer.layout(layout -> {
                layout.flexDirection(FlexDirection.ROW);
                layout.gapAll(2);
            });
            seedField.textField.layout(layout -> layout.flex(1).minWidth(36));
            var reseedBtn = new Button()
                    .setText("ParticleConfig.reseed")
                    .setOnClick(e -> {
                        long current = getRandomSeed();
                        long next = Integer.toUnsignedLong(ThreadLocalRandom.current().nextInt());
                        if (next == current) next = (current + 1L) & 0xFFFF_FFFFL;
                        seedField.textField.setText(Long.toString(next), true);
                    });
            reseedBtn.layout(layout -> layout.height(14).paddingHorizontal(4).flexShrink(0));
            reseedBtn.style(style -> style.tooltips(Component.translatable("photon.emitter.config.reseed")));
            seedField.inlineContainer.addChild(reseedBtn);
        }

        var finalAutoPrewarm = autoPrewarmRow;
        var finalPrewarm = prewarmRow;
        var finalCustomVelocity = customEmitterVelocityRow;
        var finalRandomSeed = randomSeedRow;
        Runnable syncVisibility = () -> {
            if (finalAutoPrewarm != null) {
                finalAutoPrewarm.setDisplay(looping);
            }
            if (finalPrewarm != null) {
                finalPrewarm.setDisplay(!looping || !autoPrewarm);
            }
            if (finalCustomVelocity != null) {
                finalCustomVelocity.setDisplay(emitterVelocityMode == EmitterVelocityMode.Custom);
            }
            if (finalRandomSeed != null) {
                finalRandomSeed.setDisplay(!autoRandomSeed);
            }
        };
        syncVisibility.run();
        boolean[] lastFlags = {looping, autoPrewarm, autoRandomSeed};
        EmitterVelocityMode[] lastVelMode = {emitterVelocityMode};
        father.addEventListener(UIEvents.TICK, e -> {
            if (lastFlags[0] != looping || lastFlags[1] != autoPrewarm
                    || lastFlags[2] != autoRandomSeed || lastVelMode[0] != emitterVelocityMode) {
                lastFlags[0] = looping;
                lastFlags[1] = autoPrewarm;
                lastFlags[2] = autoRandomSeed;
                lastVelMode[0] = emitterVelocityMode;
                syncVisibility.run();
            }
        });
    }

    private void createSpaceConfigurator(Space space, ConfiguratorGroup group) {
        if (space == Space.Custom) {
            group.addConfigurator(CustomSpace.configurator("ParticleConfig.customSpace", customSpace,
                    "photon.emitter.config.customSpace.tips"));
        }
    }

    private void createRingBufferConfigurator(RingBufferMode mode, ConfiguratorGroup group) {
        if (mode == RingBufferMode.LoopUntilReplaced) {
            var configurator = new Configurator("ParticleConfig.ringBufferLoopRange");
            configurator.setTips("photon.emitter.config.ringBufferLoopRange");
            var min = new NumberConfigurator("min",
                    () -> ringBufferLoopRange.getMin(),
                    v -> setRingBufferLoopRange(Range.of(
                            Math.clamp(v.floatValue(), 0f, 1f),
                            Math.clamp(ringBufferLoopRange.getMax().floatValue(), 0f, 1f))),
                    0f, true);
            var max = new NumberConfigurator("max",
                    () -> ringBufferLoopRange.getMax(),
                    v -> setRingBufferLoopRange(Range.of(
                            Math.clamp(ringBufferLoopRange.getMin().floatValue(), 0f, 1f),
                            Math.clamp(v.floatValue(), 0f, 1f))),
                    1f, true);
            min.setRange(0f, 1f).setWheel(0.05f).setType(ConfigNumber.Type.FLOAT);
            max.setRange(0f, 1f).setWheel(0.05f).setType(ConfigNumber.Type.FLOAT);
            min.layout(layout -> layout.flex(1).minWidth(28).height(14));
            max.layout(layout -> layout.flex(1).minWidth(28).height(14));
            configurator.inlineContainer.addChildren(min, max).layout(layout -> {
                layout.gapAll(2);
                layout.marginLeft(2);
                layout.flexDirection(FlexDirection.ROW);
                layout.wrap(FlexWrap.WRAP);
            });
            try {
                configurator.setSourceField(ParticleConfig.class.getDeclaredField("ringBufferLoopRange"));
            } catch (NoSuchFieldException ignored) {
            }
            group.addConfigurator(configurator);
        }
    }

    @ParametersAreNonnullByDefault
    /** What the PHOTON_VAT variant fetches for its phase — MIRRORED FROM particle.glsl. */
    private static final long VAT_CHANNELS = com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels
            .maskOf(com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels.Kind.TILE_MODEL,
                    java.util.List.of("addition_gpu_data.random", "addition_gpu_data.t"));
    private static final long MODEL_UV_CHANNELS = com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels
            .maskOf(com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels.Kind.TILE_MODEL,
                    java.util.List.of("addition_gpu_data.uv_frame"));

    public class RenderPass extends PhotonFXRenderPass {
        // the slot-or-config render runtime this pass draws with (typed; the base `renderer` field holds
        // the same object). Not named "renderer" (would shadow ParticleConfig.renderer here).
        private final ParticleRendererSetting.Runtime renderRuntime;
        private final TileParticleRenderer tileParticleRenderer;

        public RenderPass(ParticleRendererSetting.Runtime renderRuntime) {
            super(renderRuntime, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            this.renderRuntime = renderRuntime;
            this.tileParticleRenderer = new TileParticleRenderer(ParticleConfig.this, renderRuntime);
        }

        /** Tear down the instanced GL resources (render mode / model / instance layout changed). */
        public void clearInstance() {
            tileParticleRenderer.dispose();
        }

        @Override
        protected void renderQueue(VertexConsumer buffer, Collection<IParticle> particles, Camera camera, float partialTicks) {
            tileParticleRenderer.renderQueue(buffer, particles, camera, partialTicks);
        }

        @Override
        protected boolean useInstancing() {
            return renderRuntime.isUseGPUInstance() && renderRuntime.getRenderMode() != ParticleRendererSetting.Mode.None;
        }

        /** Only DISTANCE is vanilla's sort; the renderer orders the other modes before the buffer is built. */
        @Override
        public VertexSorting getSorting() {
            return renderRuntime.getVertexSortingMode().getVertexSorting();
        }

        @Override
        protected boolean beginCpuRecords(List<MaterialSetting> materials, int particleCapacity) {
            if (renderRuntime.getRenderMode() == ParticleRendererSetting.Mode.None) return false;
            var mask = materialChannelMask(materials);
            var custom = materialsUseCustomData(materials);
            additionalGPUDataSetting.setMaterialMask(mask);
            additionalGPUDataSetting.setCustomDataMaterialUsed(custom);
            if (mask == 0 && !custom) return false;
            tileParticleRenderer.beginCpuRecords(particleCapacity);
            return true;
        }

        @Override
        protected void endCpuRecords() {
            tileParticleRenderer.endCpuRecords();
        }

        @Override
        protected void bindCpuRecords(ShaderInstance shader) {
            tileParticleRenderer.bindCpuRecords(shader);
        }

        @Override
        protected boolean supportsCpuRecords() {
            return renderRuntime.getRenderMode() != ParticleRendererSetting.Mode.None;
        }

        @Override
        protected MaterialContext instancedContext() {
            var mode = renderRuntime.getRenderMode();
            if (mode == ParticleRendererSetting.Mode.None) return null;
            if (mode != ParticleRendererSetting.Mode.Model) return MaterialContext.PARTICLE_INSTANCE;
            // The user decides whether to upload tangent vertex data (renderer settings, Model mode only —
            // only a mesh has tangents). Every material on the pass then compiles against that one layout.
            var tangent = renderRuntime.isTangent();
            return tileParticleRenderer.usesVertexAnimation()
                    ? (tangent ? MaterialContext.PARTICLE_MODEL_INSTANCE_VAT_TANGENT
                            : MaterialContext.PARTICLE_MODEL_INSTANCE_VAT)
                    : (tangent ? MaterialContext.PARTICLE_MODEL_INSTANCE_TANGENT
                            : MaterialContext.PARTICLE_MODEL_INSTANCE);
        }

        @Override
        public void preload(PreloadContext context, boolean bothPaths, boolean writesMask) {
            var mode = renderRuntime.getRenderMode();
            if (mode == ParticleRendererSetting.Mode.None) return;
            if (mode == ParticleRendererSetting.Mode.Model) {
                context.onRenderThread(() -> {
                    var source = renderRuntime.getModelSource();
                    var multi = source.asMultiMesh();
                    if (multi != null) {
                        for (int i = 0; i < multi.meshCount(); i++) {
                            var entrySource = multi.meshAt(i);
                            entrySource.getMesh();
                            entrySource.vertexAnimation();
                        }
                    } else {
                        source.getMesh();
                        source.vertexAnimation();
                    }
                });
            }
            super.preload(context, bothPaths, writesMask);
        }

        @Override
        protected boolean drawInstanced(List<MaterialSetting> materials, RenderPassPipeline pipeline, Collection<IParticle> particles, Camera camera, float partialTicks) {
            var baseChannelMask = materialChannelMask(materials);
            var baseCustomUsed = materialsUseCustomData(materials);
            boolean isModel = renderRuntime.getRenderMode() == ParticleRendererSetting.Mode.Model;
            int uvAnimMask = tileParticleRenderer.uvAnimMask(particles);
            if (isModel && uvAnimMask != 0) {
                baseChannelMask |= MODEL_UV_CHANNELS;
            }
            var context = Objects.requireNonNull(instancedContext());
            // toggling tangents changes the static mesh VBO, so the backend rebuilds (see uploadInstances)
            tileParticleRenderer.setWantsTangent(context.isTangent());
            tileParticleRenderer.setWantsMeshAttributes(materialsUseMeshAttributes(materials));

            var multi = isModel ? renderRuntime.getModelSource().asMultiMesh() : null;
            if (multi != null && multi.meshCount() > 1) {
                boolean drew = tileParticleRenderer.drawMultiInstanced(multi, materials, particles, camera, partialTicks,
                        baseChannelMask, VAT_CHANNELS, baseCustomUsed, uvAnimMask);
                glBindVertexArray(0);
                BufferUploader.invalidate();
                return drew;
            }

            var vat = context.isVat();
            // auto-enable whatever channels the shadergraph materials read; rebuild the layout on change.
            // ⚠️ A baked pose table reads the per-particle random and t out of the same record, so those
            // two have to be uploaded whether or not any material asked for them.
            additionalGPUDataSetting.setMaterialMask(baseChannelMask | (vat ? VAT_CHANNELS : 0L));
            additionalGPUDataSetting.setCustomDataMaterialUsed(
                    baseCustomUsed || (vat && tileParticleRenderer.usesCustomVatPhase()));
            if (additionalGPUDataSetting.attribRelayoutNeeded()) {
                clearInstance();
            }
            tileParticleRenderer.setUvAnimMask(uvAnimMask);

            var drew = false;
            // upload to vbo
            if (tileParticleRenderer.uploadInstances(particles, camera, partialTicks)) {
                for (MaterialSetting materialSetting : materials) {
                    for (int pass = 0, passes = materialSetting.passes(); pass < passes; pass++) {
                        materialSetting.pre(pass);
                        renderInstanceWithMaterial(materialSetting.getMaterial(), context);
                        materialSetting.post();
                    }
                }
                drew = true;
            }

            // invalidate cache
            glBindVertexArray(0);
            BufferUploader.invalidate();
            return drew;
        }

        protected void renderInstanceWithMaterial(IMaterial material, MaterialContext context) {
            var shader = material.begin(context);
            RenderSystem.setShader(() -> shader);
            tileParticleRenderer.drawInstanced(shader);
            material.end(context);
        }

        private ParticleAdditionalGPUDataSetting gpuData() {
            return additionalGPUDataSetting;
        }

        /**
         * One PhotonUvAnimMask covers a whole draw, so sheets driving different channels can't share one. A
         * sheet that is off uploads the identity frame and could share any; it takes the legacy mask so
         * pre-V9 passes still merge as they did.
         */
        private int sheetChannels() {
            boolean model = renderRuntime.getRenderMode() == ParticleRendererSetting.Mode.Model;
            return uvAnimation.isEnable()
                    ? uvAnimation.uvChannelMask(model)
                    : UVAnimationSetting.channelMask(true, false, false, false, false, model);
        }

        @Override
        public boolean equals(@Nonnull Object o) {
            return o instanceof RenderPass other && super.equals(o)
                    && additionalGPUDataSetting.sameAttribLayout(other.gpuData())
                    && sheetChannels() == other.sheetChannels();
        }
    }

}
