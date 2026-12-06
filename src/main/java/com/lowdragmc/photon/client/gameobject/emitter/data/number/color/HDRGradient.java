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
import org.joml.Vector2f;
import org.joml.Vector4f;

import java.util.function.Supplier;

/**
 * The HDR counterpart of {@link Gradient}. Storage is the very same {@link GradientColor} — its rgb
 * stops are already unclamped floats — the difference is that here they hold <b>premultiplied</b>
 * values that may exceed 1, and the editor splits each stop back into a base colour + intensity (see
 * {@link GradientColorSelector}).
 *
 * <p>Sampling goes through {@link GradientMode#sample} rather than {@code getColor}, which would
 * clamp the result back into 8-bit ARGB.
 */
@LDLRegisterClient(name = "hdr_gradient", registry = "photon:number_function")
@EqualsAndHashCode(callSuper = false)
public class HDRGradient implements HDRColorFunction {

    @Getter
    @Persisted
    private final GradientColor gradientColor;
    @Getter
    @Persisted
    private GradientMode mode = GradientMode.Blend;

    public HDRGradient() {
        this.gradientColor = new GradientColor();
    }

    public HDRGradient(int color) {
        this.gradientColor = new GradientColor(color, color);
    }

    public HDRGradient(GradientColor gradientColor) {
        this.gradientColor = gradientColor;
    }

    public HDRGradient(GradientColor gradientColor, GradientMode mode) {
        this.gradientColor = gradientColor;
        setMode(mode);
    }

    public HDRGradient setMode(GradientMode mode) {
        this.mode = GradientMode.orBlend(mode);
        return this;
    }

    @SkipPersistedValue(field = "mode")
    private boolean skipBlendMode(GradientMode mode) {
        return mode == GradientMode.Blend;
    }

    @Override
    public void beforeDeserialize() {
        mode = GradientMode.Blend;
    }

    @Override
    public void loadConfig(NumberFunctionConfig config) {
        var color = (int) config.defaultValue();
        gradientColor.getAP().clear();
        gradientColor.getRgbP().clear();
        var colors = new int[]{color, color};
        for (int i = 0; i < colors.length; i++) {
            var t = i / (colors.length - 1f);
            gradientColor.getAP().add(new Vector2f(t, ColorUtils.alpha(colors[i])));
            gradientColor.getRgbP().add(new Vector4f(t, ColorUtils.red(colors[i]), ColorUtils.green(colors[i]), ColorUtils.blue(colors[i])));
        }
    }

    @Override
    public void sampleHDR(float t, Supplier<Float> lerp, Vector4f out) {
        mode.sample(gradientColor, t, out);
    }

    @Override
    public NumberFunction copy() {
        return new HDRGradient(gradientColor.copy(), mode);
    }

    @Override
    public void createConfigurator(NumberFunctionConfigurator configurator) {
        configurator.inlineContainer.addChildren(new GradientColorConfigurator("", gradientColor::copy, gradientColor -> {
            GradientMode.copyStops(gradientColor, this.gradientColor);
            configurator.updateValue(this);
        }, getGradientColor(), true, true, new GradientMode.Binding(this::getMode, mode -> {
            setMode(mode);
            configurator.updateValue(this);
        })));
    }

}
