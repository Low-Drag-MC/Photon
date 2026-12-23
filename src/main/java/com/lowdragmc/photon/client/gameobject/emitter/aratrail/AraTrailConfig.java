package com.lowdragmc.photon.client.gameobject.emitter.aratrail;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.*;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.NumberConfigurator;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.TransformRef;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.gameobject.emitter.data.CustomSpace;
import com.lowdragmc.photon.client.gameobject.emitter.data.InstancedRendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.ValueSpace;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunctionConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Color;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Gradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.RandomColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.RandomGradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.GradientRandomColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveConfig;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.particle.TrailSamplingMode;
import lombok.Getter;
import lombok.Setter;
import org.joml.Vector3f;



/**
 * @author KilaBash
 * @date 2023/6/11
 * @implNote TrailConfig
 */
public class AraTrailConfig implements IConfigurable, IPersistedSerializable {

    public enum TrailAlignment {
        View,
        Velocity,
        Local
    }

    public enum TrailSpace
    {
        World,
        Local,
        Custom
    }

    public enum TrailSorting {
        OlderOnTop,
        NewerOnTop
    }

    public enum Timescale {
        Normal,
        Unscaled
    }

    public enum TextureMode {
        Stretch,
        Tile,
        WorldTile
    }
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.duration", tips = "photon.emitter.config.duration")
    @ConfigNumber(range = {1, Integer.MAX_VALUE})
    protected int duration = 100;
    @Setter
    @Getter
    @Configurable(name = "ParticleConfig.looping", tips = "photon.emitter.config.looping")
    protected boolean looping = true;
    @Configurable(name = "AraTrails.section", subConfigurable = true, tips = "AraTrails.section.tips")
    public final TrailSection section = new TrailSection();
    @Configurable(name = "AraTrails.space", tips = "AraTrails.space.tips")
    @ConfigSelector(subConfiguratorBuilder = "createSpaceConfigurator")
    public TrailSpace space = TrailSpace.World;
    @Persisted
    public final TransformRef customSpace = new TransformRef();
    @Configurable(name = "AraTrails.alignment", tips = "AraTrails.alignment.tips")
    public TrailAlignment alignment = TrailAlignment.View;
    @Configurable(name = "AraTrails.sorting", tips = "AraTrails.sorting.tips")
    public TrailSorting sorting = TrailSorting.OlderOnTop;
    @Configurable(name = "AraTrails.thickness", tips = "AraTrails.thickness.tips")
    @ConfigNumber(range = {0, Float.MAX_VALUE})
    public float thickness = 0.2f;
    @Configurable(name = "AraTrails.smoothness", tips = "AraTrails.smoothness.tips")
    @ConfigNumber(range = {1, 8})
    public int smoothness = 1;
    @Configurable(name = "AraTrails.smoothingDistance")
    @ConfigNumber(range = {0, Float.MAX_VALUE})
    public float smoothingDistance = 0.05f;
    @Configurable(name = "AraTrails.highQualityCorners", tips = "AraTrails.highQualityCorners.tips")
    public boolean highQualityCorners = false;
    @Configurable(name = "AraTrails.cornerRoundness")
    @ConfigNumber(range = {0, 12})
    public int cornerRoundness = 5;
    @Configurable(name = "AraTrails.squashTextureInTurns", tips = "AraTrails.squashTextureInTurns.tips")
    public boolean squashTextureInTurns = false;

    @ConfigHeader("AraTrails.Length")
    @Configurable(name = "AraTrails.maxLength", tips = "AraTrails.maxLength.tips")
    @ConfigNumber(range = {0, Float.MAX_VALUE})
    public float maxLength = 0;
    @Configurable(name = "AraTrails.lengthFade", tips = "AraTrails.lengthFade.tips")
    @ConfigNumber(range = {0, 1})
    public float lengthFade = 0;
    @Configurable(name = "AraTrails.thicknessOverLength", tips = "AraTrails.thicknessOverLength.tips")
    @NumberFunctionConfig(types = {Constant.class, Curve.class}, min = 0, defaultValue = 1f, curveConfig = @CurveConfig(bound = {0, 1f}, xAxis = "trail length", yAxis = "thickness"))
    public NumberFunction thicknessOverLength = NumberFunction.constant(1f);    /**< maps trail length to thickness.*/
    @Configurable(name = "AraTrails.colorOverLength", tips = "AraTrails.colorOverLength.tips")
    @NumberFunctionConfig(types = {Color.class, RandomColor.class, Gradient.class, RandomGradient.class, GradientRandomColor.class}, defaultValue = -1)
    public NumberFunction colorOverLength = NumberFunction.color(-1);

    @ConfigHeader("AraTrails.Time")
    @Configurable(name = "AraTrails.thicknessOverTime", tips = "AraTrails.thicknessOverTime.tips")
    @NumberFunctionConfig(types = {Constant.class, Curve.class}, min = 0, defaultValue = 1f, curveConfig = @CurveConfig(bound = {0, 1f}, xAxis = "trail length", yAxis = "thickness"))
    public NumberFunction thicknessOverTime = NumberFunction.constant(1f);  /**< maps trail lifetime to thickness.*/
    @Configurable(name = "AraTrails.thicknessOverSegmentTime", tips = "AraTrails.thicknessOverSegmentTime.tips")
    @NumberFunctionConfig(types = {Constant.class, Curve.class}, min = 0, defaultValue = 1f, curveConfig = @CurveConfig(bound = {0, 1f}, xAxis = "trail length", yAxis = "thickness"))
    public NumberFunction thicknessOverSegmentTime = NumberFunction.constant(1f);  /**< maps segment lifetime to thickness.*/
    @Configurable(name = "AraTrails.colorOverTime", tips = "AraTrails.colorOverTime.tips")
    @NumberFunctionConfig(types = {Color.class, RandomColor.class, Gradient.class, RandomGradient.class, GradientRandomColor.class}, defaultValue = -1)
    public NumberFunction colorOverTime = NumberFunction.color(-1);
    @Configurable(name = "AraTrails.colorOverSegmentTime", tips = "AraTrails.colorOverSegmentTime.tips")
    @NumberFunctionConfig(types = {Color.class, RandomColor.class, Gradient.class, RandomGradient.class, GradientRandomColor.class}, defaultValue = -1)
    public NumberFunction colorOverSegmentTime = NumberFunction.color(-1);


    @ConfigHeader("AraTrails.Emission")
    @Configurable(name = "AraTrails.emit")
    public boolean emit = true;
    @Configurable(name = "AraTrails.initialThickness", tips = "AraTrails.initialThickness.tips")
    @ConfigNumber(range = {0, Float.MAX_VALUE})
    public float initialThickness = 1;
    @Configurable(name = "AraTrails.initialColor", tips = "AraTrails.initialColor.tips")
    @ConfigColor
    public int initialColor = -1;
    @Configurable(name = "AraTrails.initialVelocity", tips = "AraTrails.initialVelocity.tips")
    public Vector3f initialVelocity = new Vector3f(0, 0, 0);
    @Configurable(name = "AraTrails.samplingMode", tips = "AraTrails.samplingMode.tips")
    @ConfigSelector(subConfiguratorBuilder = "createSamplingConfigurator")
    public TrailSamplingMode samplingMode = TrailSamplingMode.Tick;
    @Persisted
    public float sampleRate = 60;
    @Configurable(name = "AraTrails.minSpawnTime", tips = "AraTrails.minSpawnTime.tips")
    @ConfigNumber(range = {0, Float.MAX_VALUE})
    public float timeInterval = 0.05f;
    @Configurable(name = "AraTrails.minDistance", tips = "AraTrails.minDistance.tips")
    @ConfigNumber(range = {0, Float.MAX_VALUE})
    public float minDistance = 0.025f;
    @Configurable(name = "AraTrails.time", tips = "AraTrails.time.tips")
    @ConfigNumber(range = {0, Float.MAX_VALUE})
    public float time = 1f;

    @ConfigHeader("AraTrails.Physics")
    @Configurable(name = "AraTrails.physicsSetting", subConfigurable = true, tips = "AraTrails.physicsSetting.tips")
    public final AraPhysicsSetting physicsSetting = new AraPhysicsSetting();

    @ConfigHeader("AraTrails.Rendering")
    @Configurable(name = "AraTrails.textureMode", tips = "AraTrails.textureMode.tips")
    public TextureMode textureMode = TextureMode.Stretch;
    @Configurable(name = "AraTrails.uvFactor", tips = "AraTrails.uvFactor.tips")
    public float uvFactor = 1;
    @Configurable(name = "AraTrails.uvWidthFactor", tips = "AraTrails.uvWidthFactor.tips")
    public float uvWidthFactor = 1;
    @Configurable(name = "AraTrails.tileAnchor", tips = "AraTrails.tileAnchor.tips")
    @ConfigNumber(range = {0, 1})
    public float tileAnchor = 1;
    @Getter
    @Configurable(name = "ParticleConfig.renderer", subConfigurable = true, tips = "photon.emitter.config.renderer")
    public final InstancedRendererSetting renderer = new InstancedRendererSetting();
    @Configurable(name = "ParticleConfig.additionalGPUDataSetting", subConfigurable = true, tips = "photon.emitter.config.additional_gpu_data")
    public final AraTrailAdditionalGPUDataSetting additionalGPUDataSetting = new AraTrailAdditionalGPUDataSetting(this);

    // runtime
    public final InstancedRendererSetting.Runtime defaultRenderRuntime = renderer.createRuntime();
    public final PhotonFXRenderPass particleRenderType = createRenderPass(defaultRenderRuntime);

    /**
     * Build an ara-trail render pass bound to {@code renderRuntime} (slot-or-config): the shared pass uses
     * {@link #defaultRenderRuntime}; a per-emitter override uses that emitter's runtime (see
     * {@code AraTrailRuntime.renderer}). Equal effective values produce equal passes → one draw.
     */
    public PhotonFXRenderPass createRenderPass(InstancedRendererSetting.Runtime renderRuntime) {
        return new RenderPass(renderRuntime);
    }

    public AraTrailConfig() {
        renderer.getMaterials().add(new MaterialSetting());
    }

    // Pre-gravitySpace files applied gravity in trail space: null it before the field pass, derive it after if the key
    // was absent. Hooks, not a deserialize() override: PersistedParser.deserializeNBT (TrailsSetting) skips overrides.
    @Override
    public void beforeDeserialize() {
        physicsSetting.gravitySpace = null;
    }

    @Override
    public void afterDeserialize() {
        if (physicsSetting.gravitySpace == null) {
            physicsSetting.gravitySpace = space == TrailSpace.Local ? ValueSpace.Local
                    : space == TrailSpace.Custom ? ValueSpace.Custom : ValueSpace.World;
            if (space == TrailSpace.Custom) {
                physicsSetting.gravityCustomSpace.setTransformId(customSpace.getTransformId());
            }
        }
    }

    private class RenderPass extends PhotonFXRenderPass {
        // TODO(M1/M2): 1.21 body = CPU renderQueue + GPU-instanced draw with materials (pre/post,
        // begin/end, instancing backend). Rebuilt as Photon render-state batches per the plan.
        public RenderPass(InstancedRendererSetting.Runtime renderRuntime) {
        }
    }

    private void createSamplingConfigurator(TrailSamplingMode mode, ConfiguratorGroup group) {
        if (mode == TrailSamplingMode.FixedRate) {
            group.addConfigurator(new NumberConfigurator("AraTrails.sampleRate", () -> sampleRate,
                    value -> sampleRate = value.floatValue(), 60, true)
                    .setRange(1, 1000).setWheel(1).setTips("AraTrails.sampleRate.tips"));
        }
    }

    private void createSpaceConfigurator(TrailSpace space, ConfiguratorGroup group) {
        if (space == TrailSpace.Custom) {
            group.addConfigurator(CustomSpace.configurator("AraTrails.customSpace", customSpace, "AraTrails.customSpace.tips"));
        }
    }
}
