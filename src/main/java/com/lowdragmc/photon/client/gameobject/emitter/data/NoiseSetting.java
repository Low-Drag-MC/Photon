package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.rendering.RegisteredGuiTextureRenderer;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.*;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/** Spatial analytical curl-noise turbulence module (1D/2D/3D, multi-octave fBM, scroll, damping, remap). */
@Setter
@Getter
public class NoiseSetting extends ToggleGroup {
    public enum Quality {
        Noise1D,
        Noise2D,
        Noise3D
    }

    /** Stamped on every pre-V7 save: each particle is offset along its own noise over time instead of the field. */
    @Configurable(name = "NoiseSetting.legacy", tips = "photon.emitter.config.noise.legacy")
    protected boolean legacy = false;

    @Configurable(name = "NoiseSetting.strength", tips = "photon.emitter.config.noise.strength")
    @NumberFunction3Config(common = @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, defaultValue = 1f, curveConfig = @CurveConfig(bound = {0, 1}, xAxis = "lifetime", yAxis = "strength")))
    protected NumberFunction3 strength = new NumberFunction3(1, 1, 1);

    @Configurable(name = "NoiseSetting.frequency", tips = "photon.emitter.config.noise.frequency")
    @ConfigNumber(range = {0.0001f, 100f}, wheel = 0.05)
    protected float frequency = 0.5f;

    @Configurable(name = "NoiseSetting.scrollSpeed", tips = "photon.emitter.config.noise.scrollSpeed")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class},
            wheelDur = 0.1f, defaultValue = 0f,
            curveConfig = @CurveConfig(bound = {-5, 5}, xAxis = "duration", yAxis = "scroll speed"))
    protected NumberFunction scrollSpeed = NumberFunction.constant(0f);

    @Configurable(name = "NoiseSetting.damping", tips = "photon.emitter.config.noise.damping")
    protected boolean damping = true;

    @Configurable(name = "NoiseSetting.octaves", tips = "photon.emitter.config.noise.octaves")
    @ConfigNumber(range = {1, 4}, wheel = 1)
    protected int octaves = 1;

    @Configurable(name = "NoiseSetting.octaveMultiplier", tips = "photon.emitter.config.noise.octaveMultiplier")
    @ConfigNumber(range = {0, 1}, wheel = 0.05)
    protected float octaveMultiplier = 0.5f;

    @Configurable(name = "NoiseSetting.octaveScale", tips = "photon.emitter.config.noise.octaveScale")
    @ConfigNumber(range = {1, 4}, wheel = 0.1)
    protected float octaveScale = 2.0f;

    @Configurable(name = "NoiseSetting.quality", tips = "photon.emitter.config.noise.quality")
    protected Quality quality = Quality.Noise3D;

    @Configurable(name = "NoiseSetting.remap", subConfigurable = true, tips = "photon.emitter.config.noise.remap")
    protected final Remap remap = new Remap();

    @Configurable(name = "NoiseSetting.position", tips = "photon.emitter.config.noise.position")
    @NumberFunction3Config(common = @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, curveConfig = @CurveConfig(bound = {0, 1}, xAxis = "lifetime", yAxis = "position amount")))
    protected NumberFunction3 position = new NumberFunction3(1, 1, 1);

    @Configurable(name = "NoiseSetting.rotation", tips = "photon.emitter.config.noise.rotation")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, wheelDur = 10, curveConfig = @CurveConfig(bound = {0, 180}, xAxis = "lifetime", yAxis = "rotation amount"))
    protected NumberFunction rotation = NumberFunction.constant(0);

    @Configurable(name = "NoiseSetting.size", tips = "photon.emitter.config.noise.size")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, curveConfig = @CurveConfig(bound = {-1, 1}, xAxis = "lifetime", yAxis = "size amount"))
    protected NumberFunction size = NumberFunction.constant(0);

    /** Kept across a disabled save: the pre-V7 stamp has to survive until a timeline track or an override enables it. */
    @Override
    public boolean skipDisableSerialize() {
        return false;
    }

    public Runtime createRuntime() {
        return new Runtime(this);
    }

    /** Per-emitter runtime layer holding animatable slots and integrated scroll state. */
    public static class Runtime {
        /** Unity's longest particle simulation step (Time > Maximum Particle Timestep), which the scroll integrates by. */
        private static final float MAX_SUBSTEP_SECONDS = 0.03f;

        private final NoiseSetting config;
        public final RuntimeValue<Boolean> enable;
        public final RuntimeValue<NumberFunction3> strength;
        public final RuntimeValue<Float> frequency;
        public final RuntimeValue<NumberFunction> scrollSpeed;
        public final RuntimeValue<Boolean> damping;
        public final RuntimeValue<Integer> octaves;
        public final RuntimeValue<Float> octaveMultiplier;
        public final RuntimeValue<Float> octaveScale;
        public final RuntimeValue<Quality> quality; // slot only (enum → no timeline binding)
        public final RuntimeValue<NumberFunction3> position;
        public final RuntimeValue<NumberFunction> rotation;
        public final RuntimeValue<NumberFunction> size;

        private float scrollOffset = 0f;
        private float scrollOffsetO = 0f;
        /** The slots as a simulation step began, so its particles read them without a dozen lookups each. */
        @Nullable
        private Step step;

        private record Step(boolean field, Quality quality, float frequency, int octaves, float octaveMultiplier,
                            float octaveScale, float gain, @Nullable NumberFunction remapX,
                            @Nullable NumberFunction remapY, @Nullable NumberFunction remapZ, NumberFunction3 position,
                            NumberFunction3 strength, boolean unitStrength, NumberFunction rotation,
                            NumberFunction size) {
        }

        public Runtime(NoiseSetting config) {
            this.config = config;
            this.enable = new RuntimeValue<>(config::isEnable);
            this.strength = new RuntimeValue<>(() -> config.strength);
            this.frequency = new RuntimeValue<>(() -> config.frequency);
            this.scrollSpeed = new RuntimeValue<>(config::getScrollSpeed);
            this.damping = new RuntimeValue<>(config::isDamping);
            this.octaves = new RuntimeValue<>(config::getOctaves);
            this.octaveMultiplier = new RuntimeValue<>(config::getOctaveMultiplier);
            this.octaveScale = new RuntimeValue<>(config::getOctaveScale);
            this.quality = new RuntimeValue<>(() -> config.quality);
            this.position = new RuntimeValue<>(() -> config.position);
            this.rotation = new RuntimeValue<>(() -> config.rotation);
            this.size = new RuntimeValue<>(() -> config.size);
        }

        public boolean isEnable() {
            return enable.get();
        }

        /** Enabled, moving particles through the noise field. */
        public boolean isField() {
            var s = step;
            return s != null ? s.field : isEnable() && !config.legacy;
        }

        /** Holds the slots for the particles of one simulation step, until {@link #endStep}. */
        public void beginStep() {
            step = capture();
        }

        public void endStep() {
            step = null;
        }

        private Step settings() {
            var s = step;
            return s != null ? s : capture();
        }

        private Step capture() {
            var q = quality.get();
            var remap = config.remap;
            boolean remapOn = remap.isEnable() && remap.remapCurve != null;
            var strength = this.strength.get();
            return new Step(isEnable() && !config.legacy, q == null ? Quality.Noise3D : q, frequency.get(),
                    octaves.get(), octaveMultiplier.get(), octaveScale.get(), gain(),
                    remapOn ? remap.remapCurve : null, remapOn ? remap.curve(1) : null, remapOn ? remap.curve(2) : null,
                    position.get(), strength, isUnit(strength.x) && isUnit(strength.y) && isUnit(strength.z),
                    rotation.get(), size.get());
        }

        /** A constant 1, which multiplying by leaves every value as it was. */
        private static boolean isUnit(NumberFunction function) {
            return function instanceof Constant constant && constant.getNumber().floatValue() == 1f;
        }

        /** Enabled with the pre-V7 noise. */
        public boolean isLegacy() {
            return isEnable() && config.legacy;
        }

        /** The pre-V7 stamp alone, for a caller that has already read {@link #isEnable}. */
        public boolean isLegacyStamped() {
            return config.legacy;
        }

        public void syncScrollOrigin() {
            this.scrollOffsetO = this.scrollOffset;
        }

        public void advanceScroll(float emitterT, float dt) {
            advanceScroll(emitterT, dt, 0f, false, () -> 0f);
        }

        /**
         * Scrolls the field by this step. Like Unity, a step longer than its maximum particle timestep is split, and
         * the speed is sampled at the end of each piece along the emitter's duration ({@code durationTicks}).
         */
        public void advanceScroll(float emitterT, float dt, float durationTicks, boolean looping, Supplier<Float> random) {
            if (!isEnable() || !(dt > 0f)) return;
            var speed = scrollSpeed.get();
            int steps = Math.max(1, (int) Math.ceil(dt * 0.05f / MAX_SUBSTEP_SECONDS));
            float substep = dt / steps;
            double delta = 0;
            for (int i = 1; i <= steps; i++) {
                float t = durationTicks > 0f ? emitterT + i * substep / durationTicks : emitterT;
                t = looping ? t - Mth.floor(t) : Math.min(t, 1f);
                float value = speed.get(t, random).floatValue();
                if (Float.isFinite(value)) delta += value * (substep * 0.05);
            }
            this.scrollOffset += (float) delta;
        }

        public float getScrollOffset(float partialTicks) {
            return Mth.lerp(partialTicks, scrollOffsetO, scrollOffset);
        }

        /** What every output multiplies the field by: 1 with damping, else the frequency. */
        public float gain() {
            return CurlNoise3D.frequencyGain(damping.get(), frequency.get());
        }

        /** The remapped field where the particle is now, about [-1, 1] per axis, before {@link #gain} and the strength. */
        public Vector3f sampleField(TileParticle particle, Vector3f out) {
            var s = settings();
            var pos = particle.getRawSimPosWithoutNoise(1f);
            var emitter = particle.getEmitter();
            if (emitter.isFxOriginZero() || !particle.storesFxPositions()) {
                CurlNoise3D.sample(s.quality, pos.x + scrollOffset, pos.y + scrollOffset, pos.z + scrollOffset,
                        s.frequency, s.octaves, s.octaveMultiplier, s.octaveScale, out);
            } else {
                // World space far from the world origin: the world field, where the particle is in the world
                CurlNoise3D.sample(s.quality, emitter.fxOriginX() + (pos.x + scrollOffset),
                        emitter.fxOriginY() + (pos.y + scrollOffset), emitter.fxOriginZ() + (pos.z + scrollOffset),
                        s.frequency, s.octaves, s.octaveMultiplier, s.octaveScale, out);
            }
            if (s.remapX != null) {
                out.x = applyRemap(s.remapX, out.x);
                out.y = applyRemap(s.remapY, out.y);
                out.z = applyRemap(s.remapZ, out.z);
            }
            return out;
        }

        /** The curve {@link #sampleField} maps the field's x through, or null when it doesn't remap. */
        @Nullable
        public NumberFunction activeRemapCurve() {
            return config.remap.isEnable() ? config.remap.remapCurve : null;
        }

        private static float applyRemap(NumberFunction curve, float raw) {
            float u = Mth.clamp((raw + 1f) * 0.5f, 0f, 1f);
            float mapped = curve.get(u, () -> 0f).floatValue();
            return Float.isFinite(mapped) ? mapped : 0f;
        }

        /**
         * The velocity the field adds at lifetime {@code t}, in blocks per tick and simulation space; it moves, never
         * persists. Unity moves a particle at twice field × strength × position amount blocks per second.
         */
        public Vector3f getVelocity(IParticle particle, float t, float fieldX, float fieldY, float fieldZ) {
            var s = settings();
            var amount = s.position.get(t, () -> particle.getMemRandom("noise-position"));
            if (!s.unitStrength) amount.mul(s.strength.get(t, () -> particle.getMemRandom("noise-strength")));
            return amount.mul(fieldX, fieldY, fieldZ).mul(2f * s.gain * 0.05f);
        }

        /** Roll speed in radians per second at lifetime {@code t}: field × strength × rotation amount degrees per second. */
        public float getAngularVelocity(IParticle particle, float t, float fieldZ) {
            var s = settings();
            var degree = s.rotation.getFloat(t, () -> particle.getMemRandom("noise-rotation"));
            if (degree == 0f || fieldZ == 0f) return 0f;
            var scale = s.unitStrength ? 1f : s.strength.z.getFloat(t, () -> particle.getMemRandom("noise-strength"));
            return degree * scale * fieldZ * s.gain * Mth.DEG_TO_RAD;
        }

        /** Added to the size multiplier: field × strength × size amount. */
        public float getSizeAmount(IParticle particle, float fieldX) {
            var s = settings();
            var t = particle.getT();
            var amount = s.size.getFloat(t, () -> particle.getMemRandom("noise-size"));
            if (amount == 0f || fieldX == 0f) return 0f;
            var scale = s.unitStrength ? 1f : s.strength.x.getFloat(t, () -> particle.getMemRandom("noise-strength"));
            return amount * scale * fieldX * s.gain;
        }

        private static float legacyNoise(double seed, int dimensions, float frequency, @Nullable NumberFunction remap,
                                         float t, float phase) {
            double input = (t + 10 * phase) * 100 * frequency;
            float value = (float) LegacyPerlinNoise.noise(dimensions, seed, input);
            return remap == null ? value : remap.get((value + 1) / 2, () -> 0f).floatValue();
        }

        private static double legacySeed(IParticle particle) {
            return particle.getMemRandom("noise-seed", random -> (float) random.nextGaussian()) * 255;
        }

        private int legacyDimensions() {
            var q = quality.get();
            return switch (q == null ? Quality.Noise2D : q) {
                case Noise1D -> 1;
                case Noise2D -> 2;
                case Noise3D -> 3;
            };
        }

        @Nullable
        private NumberFunction legacyRemap() {
            return config.remap.isEnable() ? config.remap.remapCurve : null;
        }

        /** Pre-V7: the offset from the stored position, in simulation space. */
        public Vector3f getLegacyOffset(IParticle particle, float partialTicks) {
            var t = particle.getT(partialTicks);
            var offset = position.get().get(t, () -> particle.getMemRandom("noise-position"));
            if (offset.x == 0 && offset.y == 0 && offset.z == 0) return offset;
            double seed = legacySeed(particle);
            int dimensions = legacyDimensions();
            float frequency = this.frequency.get();
            var remap = legacyRemap();
            return offset.mul(legacyNoise(seed, dimensions, frequency, remap, t, particle.getMemRandom("noise-position-x")),
                    legacyNoise(seed, dimensions, frequency, remap, t, particle.getMemRandom("noise-position-y")),
                    legacyNoise(seed, dimensions, frequency, remap, t, particle.getMemRandom("noise-position-z")));
        }

        /** Pre-V7: added to the start size, before the size modules multiply it. */
        public float getLegacySize(IParticle particle, float partialTicks) {
            var t = particle.getT(partialTicks);
            var scale = size.get().getFloat(t, () -> particle.getMemRandom("noise-size"));
            return scale == 0 ? 0 : scale * legacyNoise(legacySeed(particle), legacyDimensions(), frequency.get(),
                    legacyRemap(), t, particle.getMemRandom("noise-size-scale"));
        }

        /** Pre-V7: radians added to the X rotation. */
        public float getLegacyRotation(IParticle particle, float partialTicks) {
            var t = particle.getT(partialTicks);
            var degree = rotation.get().getFloat(t, () -> particle.getMemRandom("noise-rotation"));
            return degree == 0 ? 0 : degree * legacyNoise(legacySeed(particle), legacyDimensions(), frequency.get(),
                    legacyRemap(), t, particle.getMemRandom("noise-rotation-degree")) * Mth.DEG_TO_RAD;
        }

        public void clear() {
            enable.clear();
            strength.clear();
            frequency.clear();
            scrollSpeed.clear();
            damping.clear();
            octaves.clear();
            octaveMultiplier.clear();
            octaveScale.clear();
            quality.clear();
            position.clear();
            rotation.clear();
            size.clear();
            scrollOffset = 0f;
            scrollOffsetO = 0f;
        }
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        new NoisePreview().createPreview(father);
        int startIndex = father.getConfigurators().size();
        super.buildConfigurator(father);

        Configurator multRow = null;
        Configurator scaleRow = null;
        List<Configurator> fieldOnlyRows = new ArrayList<>();
        Configurator remapAxesRow = null;
        List<Configurator> remapYZRows = new ArrayList<>();
        var configurators = father.getConfigurators();
        for (int i = startIndex; i < configurators.size(); i++) {
            var row = configurators.get(i);
            var field = row.getSourceField();
            if (field == null) continue;
            switch (field.getName()) {
                case "octaveMultiplier" -> multRow = row;
                case "octaveScale" -> scaleRow = row;
                case "strength", "scrollSpeed", "damping", "octaves" -> fieldOnlyRows.add(row);
                case "remap" -> {
                    if (row instanceof ConfiguratorGroup group) {
                        for (var remapRow : group.getConfigurators()) {
                            var remapField = remapRow.getSourceField();
                            if (remapField == null) continue;
                            switch (remapField.getName()) {
                                case "separateAxes" -> remapAxesRow = remapRow;
                                case "remapCurveY", "remapCurveZ" -> remapYZRows.add(remapRow);
                            }
                        }
                    }
                }
            }
        }

        var finalMult = multRow;
        var finalScale = scaleRow;
        var finalRemapAxes = remapAxesRow;
        Runnable syncVisibility = () -> {
            boolean multi = octaves > 1 && !legacy;
            if (finalMult != null) finalMult.setDisplay(multi);
            if (finalScale != null) finalScale.setDisplay(multi);
            fieldOnlyRows.forEach(row -> row.setDisplay(!legacy));
            if (finalRemapAxes != null) finalRemapAxes.setDisplay(!legacy);
            remapYZRows.forEach(row -> row.setDisplay(!legacy && remap.separateAxes));
        };
        syncVisibility.run();
        int[] lastOctaves = {octaves};
        boolean[] lastLegacy = {legacy};
        boolean[] lastRemapAxes = {remap.separateAxes};
        father.addEventListener(UIEvents.TICK, e -> {
            if (lastOctaves[0] != octaves || lastLegacy[0] != legacy || lastRemapAxes[0] != remap.separateAxes) {
                lastOctaves[0] = octaves;
                lastLegacy[0] = legacy;
                lastRemapAxes[0] = remap.separateAxes;
                syncVisibility.run();
            }
        });
    }

    @Setter
    @Getter
    public static class Remap extends ToggleGroup {
        /** Unity's Separate Axes: y and z get their own curves (the field noise only; the legacy noise has one value). */
        @Configurable(name = "NoiseSetting.remap.separateAxes", tips = "photon.emitter.config.noise.remap.separateAxes")
        protected boolean separateAxes = false;

        @Configurable(name = "NoiseSetting.remap.curve")
        @NumberFunctionConfig(types = {Curve.class}, min = -1, max = 1, curveConfig = @CurveConfig(bound = {-1, 1}, xAxis = "base noise", yAxis = "remap result"))
        protected NumberFunction remapCurve = identity();

        @Configurable(name = "NoiseSetting.remap.curveY")
        @NumberFunctionConfig(types = {Curve.class}, min = -1, max = 1, curveConfig = @CurveConfig(bound = {-1, 1}, xAxis = "base noise", yAxis = "remap result"))
        protected NumberFunction remapCurveY = identity();

        @Configurable(name = "NoiseSetting.remap.curveZ")
        @NumberFunctionConfig(types = {Curve.class}, min = -1, max = 1, curveConfig = @CurveConfig(bound = {-1, 1}, xAxis = "base noise", yAxis = "remap result"))
        protected NumberFunction remapCurveZ = identity();

        /** Unity's default remap: the field passes through unchanged. */
        public static Curve identity() {
            return new Curve(-1, 1, -1, 1, "base noise", "remap result",
                    new ECBCurves(0, 0, 1f / 3f, 1f / 3f, 2f / 3f, 2f / 3f, 1, 1));
        }

        /** The curve remapping {@code axis} (0 x, 1 y, 2 z) of the field noise. */
        public NumberFunction curve(int axis) {
            var curve = !separateAxes || axis == 0 ? remapCurve : axis == 1 ? remapCurveY : remapCurveZ;
            return curve == null ? remapCurve : curve;
        }
    }

    public class NoisePreview implements IGuiTexture {
        private static final int MAX_PREVIEW_EDGE = 64;
        private static final double PREVIEW_SPAN = 4.0;

        private int cachedCols = -1;
        private int cachedRows = -1;
        private Quality cachedQuality;
        private float cachedFrequency = Float.NaN;
        private int cachedOctaves = -1;
        private float cachedOctaveMult = Float.NaN;
        private float cachedOctaveScale = Float.NaN;
        private float cachedGain = Float.NaN;
        private NumberFunction cachedRemapCurve;
        private float[] cachedValues = new float[0];
        private final Vector3f scratch = new Vector3f();

        private void ensureCache(int cols, int rows, Quality effectiveQuality) {
            // the 1D field's x varies along z only; its y varies along x, the axis this strip shows
            int axis = effectiveQuality == Quality.Noise1D ? 1 : 0;
            var currentRemap = remap.isEnable() && remap.remapCurve != null ? remap.curve(axis) : null;
            var strengthAxis = axis == 0 ? strength.x : strength.y;
            float gain = CurlNoise3D.frequencyGain(damping, frequency)
                    * (strengthAxis == null ? 1f : strengthAxis.get(0.5f, () -> 0.5f).floatValue());
            if (cols == cachedCols && rows == cachedRows
                    && effectiveQuality == cachedQuality
                    && Float.compare(frequency, cachedFrequency) == 0
                    && octaves == cachedOctaves
                    && Float.compare(octaveMultiplier, cachedOctaveMult) == 0
                    && Float.compare(octaveScale, cachedOctaveScale) == 0
                    && Float.compare(gain, cachedGain) == 0
                    && Objects.equals(currentRemap, cachedRemapCurve)) {
                return;
            }
            cachedCols = cols;
            cachedRows = rows;
            cachedQuality = effectiveQuality;
            cachedFrequency = frequency;
            cachedOctaves = octaves;
            cachedOctaveMult = octaveMultiplier;
            cachedOctaveScale = octaveScale;
            cachedGain = gain;
            cachedRemapCurve = currentRemap == null ? null : currentRemap.copy();

            int total = effectiveQuality == Quality.Noise1D ? cols : cols * rows;
            if (cachedValues.length < total) {
                cachedValues = new float[total];
            }
            int sampledRows = effectiveQuality == Quality.Noise1D ? 1 : rows;
            for (int i = 0; i < cols; i++) {
                double sx = (i + 0.5) / cols * PREVIEW_SPAN;
                for (int j = 0; j < sampledRows; j++) {
                    double sy = effectiveQuality == Quality.Noise1D ? 0.0 : (j + 0.5) / rows * PREVIEW_SPAN;
                    CurlNoise3D.sample(effectiveQuality, sx, sy, 0.5,
                            frequency, octaves, octaveMultiplier, octaveScale, scratch);
                    float raw = axis == 0 ? scratch.x : scratch.y;
                    float field = currentRemap == null ? raw
                            : currentRemap.get(Mth.clamp((raw + 1f) * 0.5f, 0f, 1f), () -> 0f).floatValue();
                    float value = (Mth.clamp(field * gain, -1f, 1f) + 1f) * 0.5f;
                    cachedValues[i * sampledRows + j] = Float.isFinite(value) ? value : 0.5f;
                }
            }
        }

        void drawInternal(GUIContext graphics, float x, float y, float width, float height) {
            if (width <= 0 || height <= 0) return;
            var effectiveQuality = quality == null ? Quality.Noise3D : quality;
            int cols = Math.clamp((int) Math.ceil(width), 1, MAX_PREVIEW_EDGE);
            int rows = effectiveQuality == Quality.Noise1D ? 1 : Math.clamp((int) Math.ceil(height), 1, MAX_PREVIEW_EDGE);
            ensureCache(cols, rows, effectiveQuality);

            float cellW = width / cols;
            if (effectiveQuality == Quality.Noise1D) {
                for (int i = 0; i < cols; i++) {
                    int c = grayscale(cachedValues[i]);
                    graphics.fill(RenderPipelines.GUI, x + i * cellW, y, x + (i + 1) * cellW, y + height, c, c, c, c);
                }
            } else {
                float cellH = height / rows;
                for (int i = 0; i < cols; i++) {
                    float x0 = x + i * cellW;
                    float x1 = x + (i + 1) * cellW;
                    int base = i * rows;
                    for (int j = 0; j < rows; j++) {
                        int c = grayscale(cachedValues[base + j]);
                        graphics.fill(RenderPipelines.GUI, x0, y + j * cellH, x1, y + (j + 1) * cellH, c, c, c, c);
                    }
                }
            }
        }

        private static int grayscale(float value) {
            int v = Math.min(255, Math.max(0, (int) (value * 255)));
            return 0xFF000000 | (v << 16) | (v << 8) | v;
        }
    }

    /**
     * The noise preview strip/field. Same root cause as the curve/gradient previews: LDLib2 26.1 draws
     * {@link IGuiTexture}s through {@code GuiTextureRendererRegistry} rather than a method on the
     * interface, so the 1.21-shaped {@code draw} override was never called.
     */
    @LDLRegisterClient(
            name = "photon_noise_preview", registry = "ldlib2:gui_texture_renderer")
    public static final class Renderer implements
            RegisteredGuiTextureRenderer<NoisePreview, Renderer> {
        @Override
        public Class<NoisePreview> type() {
            return NoisePreview.class;
        }

        @Override
        public void draw(NoisePreview texture, GUIContext context, float x, float y, float width, float height) {
            texture.drawInternal(context, x, y, width, height);
        }
    }
}
