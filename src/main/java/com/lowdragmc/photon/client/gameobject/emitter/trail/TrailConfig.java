package com.lowdragmc.photon.client.gameobject.emitter.trail;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigSelector;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.NumberConfigurator;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.gameobject.emitter.data.InstancedRendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.LightOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.UVAnimationSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialContext;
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
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailLifetimeMode;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailSamplingMode;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TrailParticleRenderer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.Camera;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.List;

import static org.lwjgl.opengl.GL30.glBindVertexArray;

/**
 * @author KilaBash
 * @date 2023/6/11
 * @implNote TrailConfig
 */
public class TrailConfig implements IConfigurable, IPersistedSerializable {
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
    @Configurable(name = "ParticleConfig.startDelay", tips = "photon.emitter.config.startDelay")
    @ConfigNumber(range = {0, Integer.MAX_VALUE})
    protected int startDelay = 0;
    @Setter
    @Getter
    @Configurable(name = "TrailConfig.time", tips = "photon.emitter.trail.config.time")
    @ConfigNumber(range = {0f, Integer.MAX_VALUE})
    protected int time = 20;
    @Setter
    @Getter
    @Configurable(name = "TrailConfig.lifetimeMode", tips = "photon.emitter.trail.config.lifetimeMode")
    protected TrailLifetimeMode lifetimeMode = TrailLifetimeMode.Window;
    @Setter
    @Configurable(name = "TrailConfig.samplingMode", tips = "photon.emitter.trail.config.samplingMode")
    @ConfigSelector(subConfiguratorBuilder = "createSamplingConfigurator")
    protected TrailSamplingMode samplingMode = TrailSamplingMode.Tick;
    @Setter
    @Getter
    @Persisted
    protected float sampleRate = 60;
    @Setter
    @Getter
    @Configurable(name = "TrailConfig.maxLength", tips = "photon.emitter.trail.config.maxLength")
    @ConfigNumber(range = {0f, Float.MAX_VALUE})
    protected float maxLength = 0f;
    @Setter
    @Getter
    @Configurable(name = "TrailConfig.lengthFade", tips = "photon.emitter.trail.config.lengthFade")
    @ConfigNumber(range = {0f, 1f})
    protected float lengthFade = 0f;
    @Setter
    @Getter
    @Configurable(name = "TrailConfig.minVertexDistance", tips = "photon.emitter.trail.config.minVertexDistance")
    @ConfigNumber(range = {0f, Float.MAX_VALUE})
    protected float minVertexDistance = 0.05f;
    @Getter
    @Configurable(name = "TrailConfig.smoothInterpolation", tips = {
            "photon.emitter.trail.config.smoothInterpolation.0",
            "photon.emitter.trail.config.smoothInterpolation.1",
    })
    protected boolean smoothInterpolation = false;
    @Getter
//    @Configurable(tips = {
//            "photon.emitter.trail.config.calculateSmoothByShader.0",
//            "photon.emitter.trail.config.calculateSmoothByShader.1",
//    })
    protected boolean calculateSmoothByShader = false;
    @Setter
    @Getter
    @Configurable(name = "TrailConfig.uvMode", tips = "photon.emitter.trail.config.uvMode")
    protected TrailParticle.UVMode uvMode = TrailParticle.UVMode.Stretch;
    @Setter
    @Getter
    @Configurable(name = "TrailConfig.squashTextureInTurns", tips = "photon.emitter.trail.config.squashTextureInTurns")
    protected boolean squashTextureInTurns = false;
    @Setter
    @Getter
    @Configurable(name = "TrailConfig.widthOverTrail", tips = "photon.emitter.trail.config.widthOverTrail")
    @NumberFunctionConfig(types = {Constant.class, Curve.class}, min = 0, defaultValue = 0.1f, curveConfig = @CurveConfig(bound = {0, 0.1f}, xAxis = "trail position", yAxis = "width"))
    protected NumberFunction widthOverTrail = NumberFunction.constant(0.2f);
    @Setter
    @Getter
    @Configurable(name = "TrailConfig.colorOverTrail", tips = "photon.emitter.trail.config.colorOverTrail")
    @NumberFunctionConfig(types = {Color.class, RandomColor.class, Gradient.class, RandomGradient.class, GradientRandomColor.class}, defaultValue = -1)
    protected NumberFunction colorOverTrail = new Gradient();
    @Getter
    @Configurable(name = "ParticleConfig.renderer", subConfigurable = true, tips = "photon.emitter.config.renderer")
    public final InstancedRendererSetting renderer = new InstancedRendererSetting();
    @Getter
    @Configurable(name = "ParticleConfig.fixedLight", subConfigurable = true, tips = "photon.emitter.config.lights")
    public final LightOverLifetimeSetting lights = new LightOverLifetimeSetting();
    @Getter
    @Configurable(name = "ParticleConfig.uvAnimation", subConfigurable = true, tips = "photon.emitter.config.uvAnimation")
    public final UVAnimationSetting uvAnimation = new UVAnimationSetting();
    @Configurable(name = "ParticleConfig.additionalGPUDataSetting", subConfigurable = true, tips = "photon.emitter.config.additional_gpu_data")
    public final TrailAdditionalGPUDataSetting additionalGPUDataSetting = new TrailAdditionalGPUDataSetting(this);

    // runtime
    public final InstancedRendererSetting.Runtime defaultRenderRuntime = renderer.createRuntime();
    public final PhotonFXRenderPass particleRenderType = createRenderPass(defaultRenderRuntime);

    /**
     * Build a trail render pass bound to {@code renderRuntime} (slot-or-config): the shared pass uses
     * {@link #defaultRenderRuntime}; a per-emitter override uses that emitter's runtime (see
     * {@code TrailRuntime.renderer}). Equal effective values produce equal passes → one draw.
     */
    public PhotonFXRenderPass createRenderPass(InstancedRendererSetting.Runtime renderRuntime) {
        return new RenderPass(renderRuntime);
    }

    public TrailConfig() {
        renderer.getMaterials().add(new MaterialSetting());
    }

    public TrailSamplingMode getSamplingMode() {
        return samplingMode == null ? TrailSamplingMode.Tick : samplingMode;
    }

    private void createSamplingConfigurator(TrailSamplingMode mode, ConfiguratorGroup group) {
        if (mode == TrailSamplingMode.FixedRate) {
            group.addConfigurator(new NumberConfigurator("TrailConfig.sampleRate", () -> sampleRate,
                    value -> sampleRate = value.floatValue(), 60, true)
                    .setRange(1, 1000).setWheel(1).setTips("photon.emitter.trail.config.sampleRate"));
        }
    }

    private class RenderPass extends PhotonFXRenderPass {
        private final InstancedRendererSetting.Runtime renderRuntime;
        private final TrailParticleRenderer trailParticleRenderer;

        public RenderPass(InstancedRendererSetting.Runtime renderRuntime) {
            super(renderRuntime, VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.BLOCK);
            this.renderRuntime = renderRuntime;
            this.trailParticleRenderer = new TrailParticleRenderer(TrailConfig.this);
        }

        @Override
        public void clearInstance() {
            trailParticleRenderer.dispose();
        }

        @Override
        protected void renderQueue(VertexConsumer buffer, Collection<IParticle> particles, Camera camera, float partialTicks) {
            trailParticleRenderer.renderQueue(buffer, particles, camera, partialTicks);
        }

        @Override
        protected boolean useInstancing() {
            return renderRuntime.isUseGPUInstance();
        }

        @Override
        protected MaterialContext instancedContext() {
            return MaterialContext.TRAIL_INSTANCE;
        }

        @Override
        protected boolean drawInstanced(List<MaterialSetting> materials, RenderPassPipeline pipeline, Collection<IParticle> particles, Camera camera, float partialTicks) {
            // auto-enable whatever channels the shadergraph materials read; rebuild the layout on change
            additionalGPUDataSetting.setMaterialMask(materialChannelMask(materials));
            additionalGPUDataSetting.setCustomDataMaterialUsed(materialsUseCustomData(materials));
            if (additionalGPUDataSetting.attribRelayoutNeeded()) {
                clearInstance();
            }

            var drew = false;
            // upload to vbo
            if (trailParticleRenderer.uploadInstances(particles, camera, partialTicks)) {
                for (MaterialSetting materialSetting : materials) {
                    for (int pass = 0, passes = materialSetting.passes(); pass < passes; pass++) {
                        materialSetting.pre(pass);
                        renderInstanceWithMaterial(materialSetting.getMaterial(), instancedContext());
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

        private void renderInstanceWithMaterial(IMaterial material, MaterialContext context) {
            var shader = material.begin(context);
            RenderSystem.setShader(() -> shader);
            trailParticleRenderer.drawInstanced(shader);
            material.end(context);
        }

        @Override
        public boolean equals(@Nonnull Object o) {
            return o instanceof RenderPass && super.equals(o);
        }
    }
}
