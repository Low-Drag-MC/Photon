package com.lowdragmc.photon.client.gameobject.emitter.data.number.color;

import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib2.syncdata.annotation.SkipPersistedValue;
import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunctionConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.configurator.NumberFunctionConfigurator;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import net.minecraft.util.Mth;
import org.apache.commons.lang3.tuple.Pair;
import org.joml.Vector2f;
import org.joml.Vector4f;

import java.util.function.Supplier;

/**
 * The HDR counterpart of {@link RandomGradient}: a random blend between two HDR gradients. Both the
 * gradient sampling and the blend stay in float space (no ARGB round-trip), so values above 1 survive.
 * See {@link HDRGradient} for the premultiplied-storage convention.
 */
@LDLRegisterClient(name = "hdr_random_gradient", registry = "photon:number_function")
@EqualsAndHashCode(callSuper = false)
public class HDRRandomGradient implements HDRColorFunction {

    @Getter
    @Persisted
    private final GradientColor gradientColor0, gradientColor1;
    @Getter
    @Persisted
    private GradientMode mode0 = GradientMode.Blend, mode1 = GradientMode.Blend;

    public HDRRandomGradient() {
        this.gradientColor0 = new GradientColor();
        this.gradientColor1 = new GradientColor();
    }

    public HDRRandomGradient(int color) {
        this.gradientColor0 = new GradientColor(color, color);
        this.gradientColor1 = new GradientColor(color, color);
    }

    public HDRRandomGradient(GradientColor a, GradientColor b) {
        this.gradientColor0 = a;
        this.gradientColor1 = b;
    }

    public HDRRandomGradient(GradientColor a, GradientMode modeA, GradientColor b, GradientMode modeB) {
        this(a, b);
        setMode0(modeA);
        setMode1(modeB);
    }

    public HDRRandomGradient setMode0(GradientMode mode) {
        this.mode0 = GradientMode.orBlend(mode);
        return this;
    }

    public HDRRandomGradient setMode1(GradientMode mode) {
        this.mode1 = GradientMode.orBlend(mode);
        return this;
    }

    @SkipPersistedValue(field = "mode0")
    private boolean skipBlendMode0(GradientMode mode) {
        return mode == GradientMode.Blend;
    }

    @SkipPersistedValue(field = "mode1")
    private boolean skipBlendMode1(GradientMode mode) {
        return mode == GradientMode.Blend;
    }

    @Override
    public void beforeDeserialize() {
        mode0 = GradientMode.Blend;
        mode1 = GradientMode.Blend;
    }

    @Override
    public void loadConfig(NumberFunctionConfig config) {
        var color = (int) config.defaultValue();
        gradientColor0.getAP().clear();
        gradientColor0.getRgbP().clear();
        gradientColor1.getAP().clear();
        gradientColor1.getRgbP().clear();
        var colors = new int[]{color, color};
        for (int i = 0; i < colors.length; i++) {
            var t = i / (colors.length - 1f);
            gradientColor0.getAP().add(new Vector2f(t, ColorUtils.alpha(colors[i])));
            gradientColor0.getRgbP().add(new Vector4f(t, ColorUtils.red(colors[i]), ColorUtils.green(colors[i]), ColorUtils.blue(colors[i])));
            gradientColor1.getAP().add(new Vector2f(t, ColorUtils.alpha(colors[i])));
            gradientColor1.getRgbP().add(new Vector4f(t, ColorUtils.red(colors[i]), ColorUtils.green(colors[i]), ColorUtils.blue(colors[i])));
        }
    }

    @Override
    public void sampleHDR(float t, Supplier<Float> lerp, Vector4f out) {
        var c0 = mode0.sample(gradientColor0, t, new Vector4f());
        var c1 = mode1.sample(gradientColor1, t, new Vector4f());
        var blend = lerp.get();
        out.set(Mth.lerp(blend, c0.x, c1.x),
                Mth.lerp(blend, c0.y, c1.y),
                Mth.lerp(blend, c0.z, c1.z),
                Mth.lerp(blend, c0.w, c1.w));
    }

    @Override
    public NumberFunction copy() {
        return new HDRRandomGradient(gradientColor0.copy(), mode0, gradientColor1.copy(), mode1);
    }

    @Override
    public void createConfigurator(NumberFunctionConfigurator configurator) {
        configurator.inlineContainer.addChildren(new RandomGradientColorConfigurator("",
                () -> Pair.of(gradientColor0.copy(), gradientColor1.copy()), gradientColors -> {
            GradientMode.copyStops(gradientColors.getLeft(), this.gradientColor0);
            GradientMode.copyStops(gradientColors.getRight(), this.gradientColor1);
            configurator.updateValue(this);
        }, Pair.of(gradientColor0.copy(), gradientColor1.copy()), true, true,
                new GradientMode.Binding(this::getMode0, mode -> {
                    setMode0(mode);
                    configurator.updateValue(this);
                }),
                new GradientMode.Binding(this::getMode1, mode -> {
                    setMode1(mode);
                    configurator.updateValue(this);
                })));
    }

}
