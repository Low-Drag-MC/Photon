package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigSelector;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import com.lowdragmc.lowdraglib2.utils.PersistedParser;
import com.lowdragmc.lowdraglib2.utils.Vector3fHelper;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunctionConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Color;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Gradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.RandomColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.RandomGradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.GradientRandomColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailConfig;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailLifetimeMode;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ExtraCodecs;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;


/**
 * @author KilaBash
 * @date 2023/6/1
 * @implNote TrailsSetting
 */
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
    @Configurable(name = "TrailsSetting.lifetimeMode", tips = "photon.emitter.config.trails.lifetimeMode")
    protected TrailLifetimeMode lifetimeMode = TrailLifetimeMode.Window;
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
    @NumberFunctionConfig(types = {Color.class, RandomColor.class, Gradient.class, RandomGradient.class, GradientRandomColor.class}, defaultValue = -1)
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

    public TrailLifetimeMode getLifetimeMode() {
        return lifetimeMode == null ? TrailLifetimeMode.Window : lifetimeMode;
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
        public final RuntimeValue<TrailLifetimeMode> lifetimeMode; // slot only (enum → no timeline binding)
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
            this.lifetimeMode = new RuntimeValue<>(setting::getLifetimeMode);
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
                // drawn now, on the tick, rather than by the first ribbon frame (the Particles-mode key)
                particle.getMemRandom("trails-color");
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
                    trail.setHeadFxPositionSupplier(particle::getFxPos);
                    if (!isWorldSpace() && emitter.config.getSimulationSpace() != ParticleConfig.Space.World) {
                        trail.setLocalSpaceFx(true, particle::getRawSimPos, particle::getSpaceToFx);
                    }
                    trail.setDieWhenAllTailsRemoved(!dieWithParticles);
                    trail.setLifetimeModeSupplier(lifetimeMode::get);
                    trail.setOnUpdate(() -> {
                        if (particle.isRemoved()) {
                            trail.setRemoved(true);
                        }
                    });
                    trail.setLifetimeSupplier(() -> {
                        var time = lifetime.get().getFloat(particle.getT(), () -> particle.getMemRandom("trails-lifetime")) * particle.getLifetime();
                        if (sizeAffectsLifetime) {
                            time *= Vector3fHelper.max(particle.getRealSize(0));
                        }
                        return time;
                    });
                    var boundKey = new RetentionKey();
                    float[] retention = {0f};
                    trail.setMaxRetentionSupplier(() -> {
                        var fn = lifetime.get();
                        if (boundKey.changed(fn, sizeAffectsLifetime ? particle : null)) {
                            float bound = upperBound(fn) * particle.getLifetime();
                            if (sizeAffectsLifetime) {
                                bound *= sizeUpperBound(particle);
                            }
                            // never shrinks: a timeline writes a new function every tick
                            retention[0] = Math.max(retention[0], bound);
                        }
                        return retention[0];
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
                    trail.setFxPositionSupplier(particle::getFxPos);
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
                        var time = lifetime.get().getFloat(particle.getT(), () -> particle.getMemRandom("trails-lifetime")) * particle.getLifetime();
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

        /** A value {@code fn} never exceeds, for any t and random (a curve stays inside its control points). */
        public static float upperBound(@Nullable NumberFunction fn) {
            float bound;
            if (fn == null) {
                bound = 1f;
            } else if (fn instanceof Constant c) {
                bound = c.getNumber().floatValue();
            } else if (fn instanceof RandomConstant rc) {
                bound = Math.max(rc.getA().floatValue(), rc.getB().floatValue());
            } else if (fn instanceof Curve curve) {
                bound = curveBound(curve.getLower(), curve.getUpper(), curve.getCurves(), Float.NEGATIVE_INFINITY);
            } else if (fn instanceof RandomCurve rc) {
                bound = curveBound(rc.getLower(), rc.getUpper(), rc.getCurves1(),
                        curveBound(rc.getLower(), rc.getUpper(), rc.getCurves0(), Float.NEGATIVE_INFINITY));
            } else {
                bound = fn.get(0f, () -> 1f).floatValue();
            }
            return Float.isFinite(bound) ? Math.max(0f, bound) : 0f;
        }

        private static float curveBound(float lower, float upper, ECBCurves curves, float max) {
            float range = upper - lower;
            for (var segment : curves.getSegments()) {
                max = Math.max(max, lower + range * segment.p0.y());
                max = Math.max(max, lower + range * segment.c0.y());
                max = Math.max(max, lower + range * segment.c1.y());
                max = Math.max(max, lower + range * segment.p1.y());
            }
            return max;
        }

        // |f| over t and random; a curve's minimum is its maximum with lower/upper negated
        private static float absUpperBound(@Nullable NumberFunction fn) {
            if (fn instanceof Constant c) return Math.abs(c.getNumber().floatValue());
            if (fn instanceof RandomConstant rc) return Math.max(Math.abs(rc.getA().floatValue()), Math.abs(rc.getB().floatValue()));
            if (fn instanceof Curve curve) {
                return Math.max(curveBound(curve.getLower(), curve.getUpper(), curve.getCurves(), 0f),
                        curveBound(-curve.getLower(), -curve.getUpper(), curve.getCurves(), 0f));
            }
            if (fn instanceof RandomCurve rc) {
                float max = curveBound(rc.getLower(), rc.getUpper(), rc.getCurves0(), 0f);
                max = curveBound(rc.getLower(), rc.getUpper(), rc.getCurves1(), max);
                max = curveBound(-rc.getLower(), -rc.getUpper(), rc.getCurves0(), max);
                return curveBound(-rc.getLower(), -rc.getUpper(), rc.getCurves1(), max);
            }
            return fn == null ? 1f : Math.abs(fn.get(0f, () -> 1f).floatValue());
        }

        private static float absUpperBound(NumberFunction3 fn) {
            return Math.max(absUpperBound(fn.x), Math.max(absUpperBound(fn.y), absUpperBound(fn.z)));
        }

        /**
         * The largest component {@code particle.getRealSize} can reach over its life: the start size times the
         * size modules' bounds. Noise is not bounded analytically, so the current size stays a floor.
         */
        public static float sizeUpperBound(TileParticle particle) {
            var runtime = particle.getRuntime();
            var start = particle.getInitialSize();
            float bound = start == null ? 1f : Math.max(Math.abs(start.x), Math.max(Math.abs(start.y), Math.abs(start.z)));
            if (runtime.noise.isLegacy()) {
                // added before the size modules; the old noise sums octaves reaching about twice its amount
                var remap = runtime.noise.activeRemapCurve();
                bound += (remap != null ? absUpperBound(remap) : 2f) * absUpperBound(runtime.noise.size.get());
            }
            if (runtime.sizeOverLifetime.isEnable()) {
                bound *= absUpperBound(runtime.sizeOverLifetime.size.get());
            }
            if (runtime.sizeBySpeed.isEnable()) {
                bound *= absUpperBound(runtime.sizeBySpeed.size.get());
            }
            if (runtime.noise.isField()) {
                var noise = runtime.noise;
                bound *= noiseSizeFactor(noise.size.get(), noise.strength.get().x, noise.damping.get(),
                        noise.frequency.get(), noise.activeRemapCurve());
            }
            return Math.max(bound, Vector3fHelper.max(particle.getRealSize(0)));
        }

        /** The most the noise module multiplies a size by: {@code 1 + |field| * gain * |strength| * |size amount|}. */
        static float noiseSizeFactor(@Nullable NumberFunction size, @Nullable NumberFunction strength, boolean damping,
                                     float frequency, @Nullable NumberFunction remap) {
            // the raw field peaks a little past 1 (see CurlNoise3D); a remap replaces it with its own value
            float field = remap != null ? absUpperBound(remap) : 2f;
            return 1f + field * CurlNoise3D.frequencyGain(damping, frequency) * absUpperBound(strength) * absUpperBound(size);
        }

        /**
         * What a trail's retention bound was computed from. A timeline replaces a function rather than editing it,
         * so comparing identities catches every change without evaluating anything.
         */
        private static final class RetentionKey {
            @Nullable
            private Object lifetime, size, speed, noise, noiseStrength, remap;
            private float noiseGain = Float.NaN;

            boolean changed(NumberFunction lifetime, @Nullable TileParticle particle) {
                Object size = null, speed = null, noise = null, noiseStrength = null, remap = null;
                float noiseGain = 0f;
                if (particle != null) {
                    var runtime = particle.getRuntime();
                    if (runtime.sizeOverLifetime.isEnable()) size = runtime.sizeOverLifetime.size.get();
                    if (runtime.sizeBySpeed.isEnable()) speed = runtime.sizeBySpeed.size.get();
                    if (runtime.noise.isEnable()) {
                        noise = runtime.noise.size.get();
                        remap = runtime.noise.activeRemapCurve();
                        noiseGain = runtime.noise.isLegacy() ? -1f : runtime.noise.gain();
                        if (!runtime.noise.isLegacy()) noiseStrength = runtime.noise.strength.get();
                    }
                }
                if (lifetime == this.lifetime && size == this.size && speed == this.speed && noise == this.noise
                        && noiseStrength == this.noiseStrength && remap == this.remap
                        && Float.compare(noiseGain, this.noiseGain) == 0) {
                    return false;
                }
                this.lifetime = lifetime;
                this.size = size;
                this.speed = speed;
                this.noise = noise;
                this.noiseStrength = noiseStrength;
                this.remap = remap;
                this.noiseGain = noiseGain;
                return true;
            }
        }

        public void clear() {
            enable.clear();
            mode.clear();
            ratio.clear();
            lifetime.clear();
            lifetimeMode.clear();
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
        Configurator lifetimeModeRow = null;
        Configurator ribbonCountRow = null;
        Configurator attachRow = null;
        Configurator worldSpaceRow = null;
        Configurator dieWithParticlesRow = null;
        Configurator sizeAffectsLifetimeRow = null;
        Configurator trailTypeRow = null;
        var configurators = father.getConfigurators();
        for (int i = startIndex; i < configurators.size(); i++) {
            var row = configurators.get(i);
            var field = row.getSourceField();
            if (field == null) continue;
            switch (field.getName()) {
                case "mode" -> modeRow = row;
                case "ratio" -> ratioRow = row;
                case "lifetime" -> lifetimeRow = row;
                case "lifetimeMode" -> lifetimeModeRow = row;
                case "ribbonCount" -> ribbonCountRow = row;
                case "attachRibbonsToTransform" -> attachRow = row;
                case "worldSpace" -> worldSpaceRow = row;
                case "dieWithParticles" -> dieWithParticlesRow = row;
                case "sizeAffectsLifetime" -> sizeAffectsLifetimeRow = row;
                case "trailType" -> trailTypeRow = row;
            }
        }

        var fMode = modeRow;
        var fRatio = ratioRow;
        var fLife = lifetimeRow;
        var fLifeMode = lifetimeModeRow;
        var fRibbon = ribbonCountRow;
        var fAttach = attachRow;
        var fWorld = worldSpaceRow;
        var fDie = dieWithParticlesRow;
        var fSizeLife = sizeAffectsLifetimeRow;
        var fType = trailTypeRow;
        Runnable sync = () -> {
            boolean isTrail = trailType == TrailType.TRAIL;
            boolean isRibbon = isTrail && getMode() == Mode.Ribbon;
            if (fMode != null) fMode.setDisplay(isTrail);
            if (fRibbon != null) fRibbon.setDisplay(isRibbon);
            if (fAttach != null) fAttach.setDisplay(isRibbon);
            if (fWorld != null) fWorld.setDisplay(isTrail && !isRibbon);
            if (fRatio != null) fRatio.setDisplay(!isRibbon);
            if (fLife != null) fLife.setDisplay(!isRibbon);
            if (fLifeMode != null) fLifeMode.setDisplay(isTrail && !isRibbon);
            if (fDie != null) fDie.setDisplay(!isRibbon);
            if (fSizeLife != null) fSizeLife.setDisplay(!isRibbon);
            if (fType != null) showLengthRows(fType, !isRibbon);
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

    // a disabled module keeps its fields: a timeline can enable it, and the datafixer stamps keys into it
    @Override
    public boolean skipDisableSerialize() {
        return false;
    }

    // 26.1: same top-level "config"/"araConfig" keys as the 1.21 serializeNBT override, expressed on
    // the ValueIO seam (configs go through PersistedParser, matching their old parser-driven layout).
    @Override
    public void serialize(net.minecraft.world.level.storage.@NotNull ValueOutput output) {
        super.serialize(output);
        output.store("config", ExtraCodecs.NBT,
                PersistedParser.serializeNBT(config, Platform.getFrozenRegistry()));
        output.store("araConfig", ExtraCodecs.NBT,
                PersistedParser.serializeNBT(araConfig, Platform.getFrozenRegistry()));
    }

    @Override
    public void deserialize(net.minecraft.world.level.storage.@NotNull ValueInput input) {
        super.deserialize(input);
        if (input.read("config", ExtraCodecs.NBT).orElse(null) instanceof CompoundTag tag) {
            PersistedParser.deserializeNBT(tag, config, Platform.getFrozenRegistry());
        }
        if (input.read("araConfig", ExtraCodecs.NBT).orElse(null) instanceof CompoundTag tag) {
            PersistedParser.deserializeNBT(tag, araConfig, Platform.getFrozenRegistry());
        }
        // older files wrote nothing but _enable for a disabled module; a missing key means the default
        if (!input.getBooleanOr("worldSpace", false)) this.worldSpace = false;
        if (input.getString("lifetimeMode").isEmpty()) this.lifetimeMode = TrailLifetimeMode.Window;
    }

    private static void showLengthRows(UIElement element, boolean show) {
        if (element instanceof Configurator row && row.getSourceField() != null && row.getSourceField().getDeclaringClass() == TrailConfig.class) {
            var name = row.getSourceField().getName();
            if (name.equals("maxLength") || name.equals("lengthFade") || name.equals("samplingMode")) row.setDisplay(show);
        }
        for (var child : element.getChildren()) {
            showLengthRows(child, show);
        }
    }

    private void createTrailTypeConfigurator(TrailType value, ConfiguratorGroup group) {
        switch (value) {
            case TRAIL -> {
                config.buildConfigurator(group);
                // time and lifetimeMode come from this module, not from the trail config
                for (var key : new String[]{"TrailConfig.time", "TrailConfig.lifetimeMode"}) {
                    for (var configurator : group.getConfigurators()) {
                        if (configurator.label.getText().equals(Component.translatable(key))) {
                            group.removeConfigurator(configurator);
                            break;
                        }
                    }
                }
                // ribbons join live particles rather than a recorded path, so there is nothing to cut or sample
                showLengthRows(group, getMode() != Mode.Ribbon);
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
