package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigSelector;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import com.lowdragmc.lowdraglib2.utils.Vector3fHelper;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunctionConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Color;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Gradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.RandomColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.RandomGradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailConfig;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector4f;

import java.util.HashMap;

/**
 * @author KilaBash
 * @date 2023/6/1
 * @implNote TrailsSetting
 */
@OnlyIn(Dist.CLIENT)
public class TrailsSetting extends ToggleGroup {
    public enum TrailType {
        TRAIL,
        ARA_TRAIL;
    }

    public enum Mode {
        Particles,
        Ribbon
    }

    @Setter
    @Configurable(name = "TrailsSetting.mode", tips = "photon.emitter.config.trails.mode")
    protected Mode mode = Mode.Particles;
    @Setter
    @Getter
    @Configurable(name = "TrailsSetting.ratio", tips = "photon.emitter.config.trails.ratio")
    @ConfigNumber(range = {0f, 1f})
    protected float ratio = 1f;
    @Setter
    @Getter
    @Configurable(name = "TrailsSetting.lifetime", tips = "photon.emitter.config.trails.lifetime")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, min = 0, max = 1, defaultValue = 1, curveConfig = @CurveConfig(xAxis = "lifetime", yAxis = "trail length"))
    protected NumberFunction lifetime = NumberFunction.constant(1f);
    @Setter
    @Getter
    @Configurable(name = "TrailsSetting.ribbonCount", tips = "photon.emitter.config.trails.ribbonCount")
    @ConfigNumber(range = {1, 1000})
    protected int ribbonCount = 1;
    @Setter
    @Getter
    @Configurable(name = "TrailsSetting.attachRibbonsToTransform", tips = "photon.emitter.config.trails.attachRibbonsToTransform")
    protected boolean attachRibbonsToTransform = false;
    @Setter
    @Getter
    @Configurable(name = "TrailsSetting.worldSpace", tips = "photon.emitter.config.trails.worldSpace")
    protected boolean worldSpace = false;
    @Setter
    @Getter
    @Configurable(name = "TrailsSetting.dieWithParticles", tips = "photon.emitter.config.trails.dieWithParticles")
    protected boolean dieWithParticles = false;
    @Setter
    @Getter
    @Configurable(name = "TrailsSetting.sizeAffectsWidth", tips = "photon.emitter.config.trails.sizeAffectsWidth")
    protected boolean sizeAffectsWidth = true;
    @Setter
    @Getter
    @Configurable(name = "TrailsSetting.sizeAffectsLifetime", tips = "photon.emitter.config.trails.sizeAffectsLifetime")
    protected boolean sizeAffectsLifetime = false;
    @Setter
    @Getter
    @Configurable(name = "TrailsSetting.inheritParticleColor", tips = "photon.emitter.config.trails.inheritParticleColor")
    protected boolean inheritParticleColor = true;
    @Setter
    @Getter
    @Configurable(name = "TrailsSetting.colorOverLifetime", tips = "photon.emitter.config.trails.colorOverLifetime")
    @NumberFunctionConfig(types = {Color.class, RandomColor.class, Gradient.class, RandomGradient.class}, defaultValue = -1)
    protected NumberFunction colorOverLifetime = new Gradient();
    @Setter
    @Getter
    @Configurable(name = "TrailsSetting.trailType")
    @ConfigSelector(subConfiguratorBuilder = "createTrailTypeConfigurator")
    protected TrailType trailType = TrailType.TRAIL;

    public final TrailConfig config = new TrailConfig();
    public final AraTrailConfig araConfig = new AraTrailConfig();

    public TrailsSetting() {
        config.setWidthOverTrail(NumberFunction.constant(0.5f));
        araConfig.thickness = 0.5f;
        araConfig.minDistance = 0.05f;
    }

    public Mode getMode() {
        return mode == null ? Mode.Particles : mode;
    }

    public Runtime createRuntime() {
        return new Runtime(this);
    }

    /** Per-emitter runtime layer: value slots + the (moved) trail-spawning behaviour. The {@code config}
     *  (TrailConfig) and {@code araConfig} sub-configs stay on the setting, reached via {@code setting.*}. */
    public static class Runtime {
        private final TrailsSetting setting;
        public final RuntimeValue<Boolean> enable;
        public final RuntimeValue<Mode> mode;
        public final RuntimeValue<Float> ratio;
        public final RuntimeValue<NumberFunction> lifetime;
        public final RuntimeValue<Integer> ribbonCount;
        public final RuntimeValue<Boolean> attachRibbonsToTransform;
        public final RuntimeValue<Boolean> worldSpace;
        public final RuntimeValue<Boolean> dieWithParticles;
        public final RuntimeValue<Boolean> sizeAffectsWidth;
        public final RuntimeValue<Boolean> sizeAffectsLifetime;
        public final RuntimeValue<Boolean> inheritParticleColor;
        public final RuntimeValue<NumberFunction> colorOverLifetime;
        public final RuntimeValue<TrailType> trailType; // slot only (enum → no timeline binding)

        public Runtime(TrailsSetting setting) {
            this.setting = setting;
            this.enable = new RuntimeValue<>(setting::isEnable);
            this.mode = new RuntimeValue<>(setting::getMode);
            this.ratio = new RuntimeValue<>(setting::getRatio);
            this.lifetime = new RuntimeValue<>(setting::getLifetime);
            this.ribbonCount = new RuntimeValue<>(setting::getRibbonCount);
            this.attachRibbonsToTransform = new RuntimeValue<>(setting::isAttachRibbonsToTransform);
            this.worldSpace = new RuntimeValue<>(setting::isWorldSpace);
            this.dieWithParticles = new RuntimeValue<>(setting::isDieWithParticles);
            this.sizeAffectsWidth = new RuntimeValue<>(setting::isSizeAffectsWidth);
            this.sizeAffectsLifetime = new RuntimeValue<>(setting::isSizeAffectsLifetime);
            this.inheritParticleColor = new RuntimeValue<>(setting::isInheritParticleColor);
            this.colorOverLifetime = new RuntimeValue<>(setting::getColorOverLifetime);
            this.trailType = new RuntimeValue<>(setting::getTrailType);
        }

        public boolean isEnable() {
            return enable.get();
        }

        public Mode getMode() {
            var m = mode.get();
            return m == null ? Mode.Particles : m;
        }

        public int getRibbonCount() {
            return Math.max(1, ribbonCount.get());
        }

        public boolean isAttachRibbonsToTransform() {
            return attachRibbonsToTransform.get();
        }

        public boolean isWorldSpace() {
            return worldSpace.get();
        }

        public void setup(ParticleEmitter emitter, TileParticle particle) {
            if (trailType.get() == TrailType.TRAIL && getMode() == Mode.Ribbon) {
                return;
            }
            var random = emitter.getRandomSource();
            var dieWithParticles = this.dieWithParticles.get();
            var sizeAffectsWidth = this.sizeAffectsWidth.get();
            var sizeAffectsLifetime = this.sizeAffectsLifetime.get();
            var inheritParticleColor = this.inheritParticleColor.get();
            if (random.nextFloat() < ratio.get()) { // has tail
                if (trailType.get() == TrailType.TRAIL) {
                    var trail = new TrailParticle(emitter, setting.config);
                    trail.setDelay(particle.getDelay() + trail.getDelay());
                    trail.setHeadPositionSupplier(particle::getWorldPos);
                    if (!isWorldSpace() && emitter.config.getSimulationSpace() != ParticleConfig.Space.World) {
                        trail.setLocalSpace(true, particle::getSimPos, particle::getSpaceTransform);
                    }
                    trail.setDieWhenAllTailsRemoved(!dieWithParticles);
                    trail.setOnUpdate(() -> {
                        if (particle.isRemoved()) {
                            trail.setRemoved(true);
                        }
                    });
                    NumberFunction[] cachedFn = {null};
                    float[] cachedMaxFactor = {1f};
                    float[] maxSizeSeen = {1f};
                    trail.setLifetimeSupplier(() -> {
                        var time = lifetime.get().get(particle.getT(), () -> particle.getMemRandom("trails-lifetime")).floatValue() * particle.getLifetime();
                        if (sizeAffectsLifetime) {
                            float s = Vector3fHelper.max(particle.getRealSize(0));
                            if (s > maxSizeSeen[0]) maxSizeSeen[0] = s;
                            time *= s;
                        }
                        return time;
                    });
                    trail.setMaxRetentionSupplier(() -> {
                        var fn = lifetime.get();
                        if (fn != cachedFn[0]) {
                            cachedFn[0] = fn;
                            cachedMaxFactor[0] = estimateCurveMax(fn, particle);
                        }
                        float maxTicks = cachedMaxFactor[0] * particle.getLifetime();
                        if (sizeAffectsLifetime) {
                            float s = Vector3fHelper.max(particle.getRealSize(0));
                            if (s > maxSizeSeen[0]) maxSizeSeen[0] = s;
                            maxTicks *= maxSizeSeen[0];
                        }
                        return Math.max(0f, maxTicks);
                    });
                    trail.setWidthMultiplier(() -> {
                        if (sizeAffectsWidth) {
                            return Vector3fHelper.max(particle.getRealSize(0));
                        }
                        return 1f;
                    });
                    trail.setColorMultiplier(t -> {
                        var color = new Vector4f(1);
                        if (inheritParticleColor) {
                            color.mul(particle.getRealColor(t));
                        }
                        var col = colorOverLifetime.get();
                        if (col != null) {
                            var c = col.get(particle.getT(t), () -> particle.getMemRandom("trails-color")).intValue();
                            color.mul(ColorUtils.red(c), ColorUtils.green(c), ColorUtils.blue(c), ColorUtils.alpha(c));
                        }
                        return color;
                    });

                    emitter.emitParticle(trail);
                } else if (trailType.get() == TrailType.ARA_TRAIL) {
                    var trail = new AraTrailParticle(emitter, setting.araConfig);
//                trail.setDelay(particle.getDelay() + trail.getDelay());
                    trail.setWorldPositionSupplier(particle::getWorldPos);
                    trail.setWorldUpSupplier(particle::getWorldUp);
                    trail.setWorldForwardSupplier(particle::getWorldForward);
                    trail.setWorldRightSupplier(particle::getWorldRight);
                    trail.setDieWhenAllTailsRemoved(!dieWithParticles);
                    trail.setOnUpdate(() -> {
                        if (particle.isRemoved()) {
                            trail.setRemoved(true);
                        }
                    });
                    trail.setLifetimeSupplier(() -> {
                        var time = lifetime.get().get(particle.getT(), () -> particle.getMemRandom("trails-lifetime")).floatValue() * particle.getLifetime();
                        if (sizeAffectsLifetime) {
                            time *= Vector3fHelper.max(particle.getRealSize(0));
                        }
                        return time / 20; // convert to second
                    });
                    trail.setThicknessMultiplierSupplier(t -> {
                        if (sizeAffectsWidth) {
                            return Vector3fHelper.max(particle.getRealSize(t));
                        }
                        return 1f;
                    });
                    trail.setColorMultiplierSupplier(t -> {
                        var color = new Vector4f(1);
                        if (inheritParticleColor) {
                            color.mul(particle.getRealColor(t));
                        }
                        var col = colorOverLifetime.get();
                        if (col != null) {
                            var c = col.get(particle.getT(t), () -> particle.getMemRandom("trails-color")).intValue();
                            color.mul(ColorUtils.red(c), ColorUtils.green(c), ColorUtils.blue(c), ColorUtils.alpha(c));
                        }
                        return color;
                    });

                    emitter.emitParticle(trail);
                }
            }
        }

        private static float estimateCurveMax(NumberFunction fn, TileParticle particle) {
            if (fn == null) return 1f;
            float max = 0f;
            for (int i = 0; i <= 16; i++) {
                float v = fn.get(i / 16f, () -> particle.getMemRandom("trails-lifetime")).floatValue();
                if (Float.isFinite(v) && v > max) {
                    max = v;
                }
            }
            return max;
        }

        public void clear() {
            enable.clear();
            mode.clear();
            ratio.clear();
            lifetime.clear();
            ribbonCount.clear();
            attachRibbonsToTransform.clear();
            worldSpace.clear();
            dieWithParticles.clear();
            sizeAffectsWidth.clear();
            sizeAffectsLifetime.clear();
            inheritParticleColor.clear();
            colorOverLifetime.clear();
            trailType.clear();
        }
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        int startIndex = father.getConfigurators().size();
        super.buildConfigurator(father);

        Configurator modeRow = null;
        Configurator ratioRow = null;
        Configurator lifetimeRow = null;
        Configurator ribbonCountRow = null;
        Configurator attachRow = null;
        Configurator worldSpaceRow = null;
        Configurator dieWithParticlesRow = null;
        Configurator sizeAffectsLifetimeRow = null;
        var configurators = father.getConfigurators();
        for (int i = startIndex; i < configurators.size(); i++) {
            var row = configurators.get(i);
            var field = row.getSourceField();
            if (field == null) continue;
            switch (field.getName()) {
                case "mode" -> modeRow = row;
                case "ratio" -> ratioRow = row;
                case "lifetime" -> lifetimeRow = row;
                case "ribbonCount" -> ribbonCountRow = row;
                case "attachRibbonsToTransform" -> attachRow = row;
                case "worldSpace" -> worldSpaceRow = row;
                case "dieWithParticles" -> dieWithParticlesRow = row;
                case "sizeAffectsLifetime" -> sizeAffectsLifetimeRow = row;
            }
        }

        var fMode = modeRow;
        var fRatio = ratioRow;
        var fLife = lifetimeRow;
        var fRibbon = ribbonCountRow;
        var fAttach = attachRow;
        var fWorld = worldSpaceRow;
        var fDie = dieWithParticlesRow;
        var fSizeLife = sizeAffectsLifetimeRow;
        Runnable sync = () -> {
            boolean isTrail = trailType == TrailType.TRAIL;
            boolean isRibbon = isTrail && getMode() == Mode.Ribbon;
            if (fMode != null) fMode.setDisplay(isTrail);
            if (fRibbon != null) fRibbon.setDisplay(isRibbon);
            if (fAttach != null) fAttach.setDisplay(isRibbon);
            if (fWorld != null) fWorld.setDisplay(isTrail && !isRibbon);
            if (fRatio != null) fRatio.setDisplay(!isRibbon);
            if (fLife != null) fLife.setDisplay(!isRibbon);
            if (fDie != null) fDie.setDisplay(!isRibbon);
            if (fSizeLife != null) fSizeLife.setDisplay(!isRibbon);
        };
        sync.run();
        TrailType[] lastType = {trailType};
        Mode[] lastMode = {getMode()};
        father.addEventListener(UIEvents.TICK, e -> {
            var curMode = getMode();
            if (lastType[0] != trailType || lastMode[0] != curMode) {
                lastType[0] = trailType;
                lastMode[0] = curMode;
                sync.run();
            }
        });
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.@NotNull Provider provider) {
        var data = super.serializeNBT(provider);
        if (!isEnable() && worldSpace) {
            data.putBoolean("worldSpace", true);
        }
        data.put("config", config.serializeNBT(provider));
        data.put("araConfig", araConfig.serializeNBT(provider));
        return data;
    }

    @Override
    public void deserializeNBT(HolderLookup.@NotNull Provider provider, @NotNull CompoundTag tag) {
        super.deserializeNBT(provider, tag);
        if (!isEnable()) {
            this.worldSpace = tag.contains("worldSpace") && tag.getBoolean("worldSpace");
        }
        config.deserializeNBT(provider, tag.getCompound("config"));
        araConfig.deserializeNBT(provider, tag.getCompound("araConfig"));
    }

    private void createTrailTypeConfigurator(TrailType value, ConfiguratorGroup group) {
        switch (value) {
            case TRAIL -> {
                config.buildConfigurator(group);
                // remove time configurator from trail config
                for (var configurator : group.getConfigurators()) {
                    if (configurator.label.getText().equals(Component.translatable("TrailConfig.time"))) {
                        group.removeConfigurator(configurator);
                        break;
                    }
                }
                MaterialRequirements.addRow(group, config.renderer::getMaterials, config.additionalGPUDataSetting, false,
                        config.renderer::isUseGPUInstance, config.renderer::setUseGPUInstance);
            }
            case ARA_TRAIL -> {
                araConfig.buildConfigurator(group);
                MaterialRequirements.addRow(group, araConfig.renderer::getMaterials, araConfig.additionalGPUDataSetting,
                        false, araConfig.renderer::isUseGPUInstance, araConfig.renderer::setUseGPUInstance);
            }
        }
    }
}
