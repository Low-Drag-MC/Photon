package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.client.shader.LDLibRenderTypes;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.math.noise.PerlinNoise;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.*;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import lombok.Getter;
import lombok.Setter;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.minecraft.util.Mth;


/**
 * @author KilaBash
 * @date 2023/5/31
 * @implNote NoiseSetting
 */
@OnlyIn(Dist.CLIENT)
@Setter
@Getter
public class NoiseSetting extends ToggleGroup {
    public enum Quality {
        Noise1D,
        Noise2D,
        Noise3D
    }

    private final ThreadLocal<PerlinNoise> noise = ThreadLocal.withInitial(PerlinNoise::new);

    @Configurable(name = "NoiseSetting.frequency", tips = "photon.emitter.config.noise.frequency")
    @ConfigNumber(range = {-Float.MAX_VALUE, Float.MAX_VALUE})
    protected float frequency = 1;

    @Configurable(name = "NoiseSetting.quality", tips = "photon.emitter.config.noise.quality")
    protected Quality quality = Quality.Noise2D;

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

    /** Per-emitter runtime layer. Value slots (frequency/quality/position/rotation/size) override the
     *  config; the {@code remap} sub-config and the {@code noise} thread-local stay on the config. */
    public static class Runtime {
        private final NoiseSetting config;
        public final RuntimeValue<Boolean> enable;
        public final RuntimeValue<Float> frequency;
        public final RuntimeValue<Quality> quality; // slot only (enum → no timeline binding)
        public final RuntimeValue<NumberFunction3> position;
        public final RuntimeValue<NumberFunction> rotation;
        public final RuntimeValue<NumberFunction> size;

        public Runtime(NoiseSetting config) {
            this.config = config;
            this.enable = new RuntimeValue<>(config::isEnable);
            this.frequency = new RuntimeValue<>(() -> config.frequency);
            this.quality = new RuntimeValue<>(() -> config.quality);
            this.position = new RuntimeValue<>(() -> config.position);
            this.rotation = new RuntimeValue<>(() -> config.rotation);
            this.size = new RuntimeValue<>(() -> config.size);
        }

        public boolean isEnable() {
            return enable.get();
        }

        public float getNoise(float t) {
            var input = t * frequency.get();
            var q = quality.get();
            if (q == null) q = Quality.Noise2D;
            float value = (float) switch (q) {
                case Noise1D -> config.noise.get().noise(input);
                case Noise2D -> config.noise.get().noise(input, input);
                case Noise3D -> config.noise.get().noise(input, input, input);
            };
            if (config.remap.isEnable() && config.remap.remapCurve != null) {
                value = config.remap.remapCurve.get((value + 1) / 2, () -> 0f).floatValue();
            }
            return value;
        }

        public void setupSeed(IParticle particle) {
            var seed = particle.getMemRandom("noise-seed", randomSource -> (float) randomSource.nextGaussian()) * 255;
            var generator = config.noise.get(); // thread-local
            if (generator.getSeed() != seed) { // skip the redundant write for consecutive samples of one particle
                generator.setSeed(seed);
            }
        }

        public Vector3f getRotation(IParticle particle, float partialTicks) {
            setupSeed(particle);
            var t = particle.getT(partialTicks);
            var degree = rotation.get().get(t, () -> particle.getMemRandom("noise-rotation")).floatValue();
            if (degree != 0) {
                // Z is the roll axis (matching RotationOverLifetime/RotationBySpeed), so billboards spin properly
                return new Vector3f(0, 0, degree).mul(getNoise((t + 10 * particle.getMemRandom("noise-rotation-degree")) * 100) * Mth.TWO_PI / 360);
            }
            return new Vector3f(0, 0, 0);
        }

        public Vector3f getSize(IParticle particle, float partialTicks) {
            setupSeed(particle);
            var t = particle.getT(partialTicks);
            var scale = size.get().get(t, () -> particle.getMemRandom("noise-size")).floatValue();
            if (scale != 0) {
                return new Vector3f(scale, scale, scale).mul(getNoise((t + 10 * particle.getMemRandom("noise-size-scale")) * 100));
            }
            return new Vector3f(0, 0, 0);
        }

        public Vector3f getPosition(IParticle particle, float partialTicks) {
            setupSeed(particle);
            var t = particle.getT(partialTicks);
            var offset = position.get().get(t, () -> particle.getMemRandom("noise-position"));
            if (!(offset.x == 0 && offset.y == 0 && offset.z == 0)) {
                offset.mul(
                        getNoise((t + 10 * particle.getMemRandom("noise-position-x")) * 100),
                        getNoise((t + 10 * particle.getMemRandom("noise-position-y")) * 100),
                        getNoise((t + 10 * particle.getMemRandom("noise-position-z")) * 100));
                return offset;
            }
            return new Vector3f(0, 0, 0);
        }

        public void clear() {
            enable.clear();
            frequency.clear();
            quality.clear();
            position.clear();
            rotation.clear();
            size.clear();
        }
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        new NoisePreview(LDLib2.RANDOM.nextGaussian() * 255).createPreview(father);
        super.buildConfigurator(father);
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

        private final double seed;
        private int cachedCols = -1;
        private int cachedRows = -1;
        private Quality cachedQuality;
        private float cachedFrequency = Float.NaN;
        private boolean cachedRemapEnable;
        private NumberFunction cachedRemapCurve;
        private float[] cachedValues = new float[0];

        public NoisePreview(double seed) {
            this.seed = seed;
        }

        private void ensureCache(int cols, int rows, Quality effectiveQuality) {
            boolean remapOn = remap.isEnable() && remap.remapCurve != null;
            var currentRemap = remapOn ? remap.remapCurve : null;
            if (cols == cachedCols && rows == cachedRows
                    && effectiveQuality == cachedQuality
                    && Float.compare(frequency, cachedFrequency) == 0
                    && remapOn == cachedRemapEnable
                    && java.util.Objects.equals(currentRemap, cachedRemapCurve)) {
                return;
            }
            cachedCols = cols;
            cachedRows = rows;
            cachedQuality = effectiveQuality;
            cachedFrequency = frequency;
            cachedRemapEnable = remapOn;
            cachedRemapCurve = currentRemap == null ? null : currentRemap.copy();

            int total = effectiveQuality == Quality.Noise1D ? cols : cols * rows;
            if (cachedValues.length < total) {
                cachedValues = new float[total];
            }
            var gen = noise.get();
            gen.setSeed(seed);
            if (effectiveQuality == Quality.Noise1D) {
                for (int i = 0; i < cols; i++) {
                    float value = ((float) gen.noise(i * frequency) + 1f) / 2f;
                    if (remapOn) {
                        value = (remap.remapCurve.get(value, () -> 0f).floatValue() + 1f) / 2f;
                    }
                    cachedValues[i] = Float.isFinite(value) ? Mth.clamp(value, 0f, 1f) : 0f;
                }
            } else {
                for (int i = 0; i < cols; i++) {
                    for (int j = 0; j < rows; j++) {
                        float value = effectiveQuality == Quality.Noise2D
                                ? ((float) gen.noise(i * frequency, j * frequency) + 1f) / 2f
                                : ((float) gen.noise(i * frequency, j * frequency, 1) + 1f) / 2f;
                        if (remapOn) {
                            value = (remap.remapCurve.get(value, () -> 0f).floatValue() + 1f) / 2f;
                        }
                        cachedValues[i * rows + j] = Float.isFinite(value) ? Mth.clamp(value, 0f, 1f) : 0f;
                    }
                }
            }
        }

        @Override
        @OnlyIn(Dist.CLIENT)
        public void draw(GuiGraphics graphics, float mouseX, float mouseY, float x, float y, float width, float height, float partialTicks) {
            if (width <= 0 || height <= 0) return;
            var effectiveQuality = quality == null ? Quality.Noise2D : quality;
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
