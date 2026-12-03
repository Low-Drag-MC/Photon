package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.client.shader.LDLibRenderTypes;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.*;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.mojang.blaze3d.systems.RenderSystem;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Objects;
import java.util.function.Supplier;

/** Spatial analytical curl-noise turbulence module (1D/2D/3D, multi-octave fBM, scroll, damping, remap). */
@OnlyIn(Dist.CLIENT)
@Setter
@Getter
public class NoiseSetting extends ToggleGroup {
    public enum Quality {
        Noise1D,
        Noise2D,
        Noise3D
    }

    @Configurable(name = "NoiseSetting.frequency", tips = "photon.emitter.config.noise.frequency")
    @ConfigNumber(range = {0.0001f, 100f}, wheel = 0.05)
    protected float frequency = 1f;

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
    @NumberFunction3Config(common = @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, curveConfig = @CurveConfig(bound = {0, 1}, xAxis = "lifetime", yAxis = "strength")))
    protected NumberFunction3 position = new NumberFunction3(0.1, 0.1, 0.1);

    @Configurable(name = "NoiseSetting.rotation", tips = "photon.emitter.config.noise.rotation")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, wheelDur = 10, curveConfig = @CurveConfig(bound = {0, 180}, xAxis = "lifetime", yAxis = "rotation amount"))
    protected NumberFunction rotation = NumberFunction.constant(0);

    @Configurable(name = "NoiseSetting.size", tips = "photon.emitter.config.noise.size")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, curveConfig = @CurveConfig(bound = {-1, 1}, xAxis = "lifetime", yAxis = "size amount"))
    protected NumberFunction size = NumberFunction.constant(0);

    public Runtime createRuntime() {
        return new Runtime(this);
    }

    /** Per-emitter runtime layer holding animatable slots and integrated scroll state. */
    public static class Runtime {
        private final NoiseSetting config;
        public final RuntimeValue<Boolean> enable;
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

        public Runtime(NoiseSetting config) {
            this.config = config;
            this.enable = new RuntimeValue<>(config::isEnable);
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

        public void syncScrollOrigin() {
            this.scrollOffsetO = this.scrollOffset;
        }

        public void advanceScroll(float emitterT, float dt) {
            advanceScroll(emitterT, dt, () -> 0f);
        }

        public void advanceScroll(float emitterT, float dt, Supplier<Float> random) {
            if (!isEnable() || !(dt > 0f)) return;
            float speed = scrollSpeed.get().get(emitterT, random).floatValue();
            if (Float.isFinite(speed) && speed != 0f) {
                this.scrollOffset += speed * (dt * 0.05f);
            }
        }

        public float getScrollOffset(float partialTicks) {
            return Mth.lerp(partialTicks, scrollOffsetO, scrollOffset);
        }

        public Vector3f sampleField(IParticle particle, float partialTicks, Vector3f out) {
            var q = quality.get();
            if (q == null) q = Quality.Noise3D;
            float scroll = getScrollOffset(partialTicks);
            double x, y, z;
            if (particle instanceof TileParticle tile) {
                var pos = tile.getSimPosWithoutNoise(partialTicks);
                x = pos.x + scroll;
                y = pos.y + scroll;
                z = pos.z + scroll;
            } else {
                float t = particle.getT(partialTicks);
                float seedOffset = particle.getMemRandom("noise-seed") * 10f;
                x = t * 10.0 + seedOffset + scroll;
                y = t * 10.0 + scroll;
                z = seedOffset + scroll;
            }
            CurlNoise3D.sample(q, x, y, z,
                    frequency.get(), octaves.get(), octaveMultiplier.get(), octaveScale.get(),
                    damping.get(), out);
            if (config.remap.isEnable() && config.remap.remapCurve != null) {
                out.x = applyRemap(out.x);
                out.y = applyRemap(out.y);
                out.z = applyRemap(out.z);
            }
            return out;
        }

        private float applyRemap(float raw) {
            float u = Mth.clamp((raw + 1f) * 0.5f, 0f, 1f);
            float mapped = config.remap.remapCurve.get(u, () -> 0f).floatValue();
            return Float.isFinite(mapped) ? mapped : 0f;
        }

        public Vector3f getRotation(IParticle particle, float partialTicks) {
            var t = particle.getT(partialTicks);
            var degree = rotation.get().get(t, () -> particle.getMemRandom("noise-rotation")).floatValue();
            if (degree != 0f) {
                var field = sampleField(particle, partialTicks, new Vector3f());
                // Z is the roll axis (matching RotationOverLifetime/RotationBySpeed), so billboards spin properly
                return new Vector3f(0f, 0f, degree * field.z * (Mth.TWO_PI / 360f));
            }
            return new Vector3f(0, 0, 0);
        }

        public Vector3f getSize(IParticle particle, float partialTicks) {
            var t = particle.getT(partialTicks);
            var scale = size.get().get(t, () -> particle.getMemRandom("noise-size")).floatValue();
            if (scale != 0f) {
                var field = sampleField(particle, partialTicks, new Vector3f());
                float v = scale * field.x;
                return new Vector3f(v, v, v);
            }
            return new Vector3f(0, 0, 0);
        }

        public Vector3f getPosition(IParticle particle, float partialTicks) {
            var t = particle.getT(partialTicks);
            var offset = position.get().get(t, () -> particle.getMemRandom("noise-position"));
            if (!(offset.x == 0f && offset.y == 0f && offset.z == 0f)) {
                var field = sampleField(particle, partialTicks, new Vector3f());
                return offset.mul(field);
            }
            return new Vector3f(0, 0, 0);
        }

        public void clear() {
            enable.clear();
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
        var configurators = father.getConfigurators();
        for (int i = startIndex; i < configurators.size(); i++) {
            var row = configurators.get(i);
            var field = row.getSourceField();
            if (field == null) continue;
            switch (field.getName()) {
                case "octaveMultiplier" -> multRow = row;
                case "octaveScale" -> scaleRow = row;
            }
        }

        var finalMult = multRow;
        var finalScale = scaleRow;
        Runnable syncVisibility = () -> {
            boolean multi = octaves > 1;
            if (finalMult != null) finalMult.setDisplay(multi);
            if (finalScale != null) finalScale.setDisplay(multi);
        };
        syncVisibility.run();
        int[] lastOctaves = {octaves};
        father.addEventListener(UIEvents.TICK, e -> {
            if (lastOctaves[0] != octaves) {
                lastOctaves[0] = octaves;
                syncVisibility.run();
            }
        });
    }

    public static class Remap extends ToggleGroup {
        @Setter
        @Getter
        @Configurable
        @NumberFunctionConfig(types = {Curve.class}, defaultValue = 1f, curveConfig = @CurveConfig(bound = {-1, 1}, xAxis = "base noise", yAxis = "remap result"))
        protected NumberFunction remapCurve = new Curve(Integer.MIN_VALUE, Integer.MAX_VALUE, -1, 1, 1f, "base noise", "remap result");
    }

    private class NoisePreview implements IGuiTexture {
        private static final int MAX_PREVIEW_EDGE = 64;
        private static final double PREVIEW_SPAN = 4.0;

        private int cachedCols = -1;
        private int cachedRows = -1;
        private Quality cachedQuality;
        private float cachedFrequency = Float.NaN;
        private int cachedOctaves = -1;
        private float cachedOctaveMult = Float.NaN;
        private float cachedOctaveScale = Float.NaN;
        private boolean cachedDamping;
        private boolean cachedRemapEnable;
        private NumberFunction cachedRemapCurve;
        private float[] cachedValues = new float[0];
        private final Vector3f scratch = new Vector3f();

        private void ensureCache(int cols, int rows, Quality effectiveQuality) {
            boolean remapOn = remap.isEnable() && remap.remapCurve != null;
            var currentRemap = remapOn ? remap.remapCurve : null;
            if (cols == cachedCols && rows == cachedRows
                    && effectiveQuality == cachedQuality
                    && Float.compare(frequency, cachedFrequency) == 0
                    && octaves == cachedOctaves
                    && Float.compare(octaveMultiplier, cachedOctaveMult) == 0
                    && Float.compare(octaveScale, cachedOctaveScale) == 0
                    && damping == cachedDamping
                    && remapOn == cachedRemapEnable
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
            cachedDamping = damping;
            cachedRemapEnable = remapOn;
            cachedRemapCurve = currentRemap == null ? null : currentRemap.copy();

            int total = effectiveQuality == Quality.Noise1D ? cols : cols * rows;
            if (cachedValues.length < total) {
                cachedValues = new float[total];
            }
            if (effectiveQuality == Quality.Noise1D) {
                for (int i = 0; i < cols; i++) {
                    double sx = (i + 0.5) / cols * PREVIEW_SPAN;
                    CurlNoise3D.sample(effectiveQuality, sx, 0.0, 0.0,
                            frequency, octaves, octaveMultiplier, octaveScale, damping, scratch);
                    float raw = scratch.x;
                    float value = remapOn
                            ? (remap.remapCurve.get(Mth.clamp((raw + 1f) * 0.5f, 0f, 1f), () -> 0f).floatValue() + 1f) * 0.5f
                            : (raw + 1f) * 0.5f;
                    cachedValues[i] = Float.isFinite(value) ? Mth.clamp(value, 0f, 1f) : 0f;
                }
            } else {
                for (int i = 0; i < cols; i++) {
                    double sx = (i + 0.5) / cols * PREVIEW_SPAN;
                    for (int j = 0; j < rows; j++) {
                        double sy = (j + 0.5) / rows * PREVIEW_SPAN;
                        CurlNoise3D.sample(effectiveQuality, sx, sy, 0.5,
                                frequency, octaves, octaveMultiplier, octaveScale, damping, scratch);
                        float raw = scratch.x;
                        float value = remapOn
                                ? (remap.remapCurve.get(Mth.clamp((raw + 1f) * 0.5f, 0f, 1f), () -> 0f).floatValue() + 1f) * 0.5f
                                : (raw + 1f) * 0.5f;
                        cachedValues[i * rows + j] = Float.isFinite(value) ? Mth.clamp(value, 0f, 1f) : 0f;
                    }
                }
            }
        }

        @Override
        @OnlyIn(Dist.CLIENT)
        public void draw(GuiGraphics graphics, float mouseX, float mouseY, float x, float y, float width, float height, float partialTicks) {
            if (width <= 0 || height <= 0) return;
            var effectiveQuality = quality == null ? Quality.Noise3D : quality;
            int cols = Math.clamp((int) Math.ceil(width), 1, MAX_PREVIEW_EDGE);
            int rows = effectiveQuality == Quality.Noise1D ? 1 : Math.clamp((int) Math.ceil(height), 1, MAX_PREVIEW_EDGE);
            ensureCache(cols, rows, effectiveQuality);

            Matrix4f mat = graphics.pose().last().pose();
            var buffer = graphics.bufferSource().getBuffer(LDLibRenderTypes.guiOverlay());
            RenderSystem.disableDepthTest();

            float cellW = width / cols;
            if (effectiveQuality == Quality.Noise1D) {
                for (int i = 0; i < cols; i++) {
                    float value = cachedValues[i];
                    float x0 = x + i * cellW;
                    float x1 = x + (i + 1) * cellW;
                    buffer.addVertex(mat, x1, y, 0).setColor(value, value, value, 1);
                    buffer.addVertex(mat, x0, y, 0).setColor(value, value, value, 1);
                    buffer.addVertex(mat, x0, y + height, 0).setColor(value, value, value, 1);
                    buffer.addVertex(mat, x1, y + height, 0).setColor(value, value, value, 1);
                }
            } else {
                float cellH = height / rows;
                for (int i = 0; i < cols; i++) {
                    float x0 = x + i * cellW;
                    float x1 = x + (i + 1) * cellW;
                    int base = i * rows;
                    for (int j = 0; j < rows; j++) {
                        float value = cachedValues[base + j];
                        float y0 = y + j * cellH;
                        float y1 = y + (j + 1) * cellH;
                        buffer.addVertex(mat, x1, y0, 0).setColor(value, value, value, 1);
                        buffer.addVertex(mat, x0, y0, 0).setColor(value, value, value, 1);
                        buffer.addVertex(mat, x0, y1, 0).setColor(value, value, value, 1);
                        buffer.addVertex(mat, x1, y1, 0).setColor(value, value, value, 1);
                    }
                }
            }
        }
    }
}
