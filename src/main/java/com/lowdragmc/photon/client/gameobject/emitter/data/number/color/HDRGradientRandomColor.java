package com.lowdragmc.photon.client.gameobject.emitter.data.number.color;

import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib2.syncdata.annotation.SkipPersistedValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunctionConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.configurator.NumberFunctionConfigurator;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import org.joml.Vector4f;

import java.util.function.Supplier;

/**
 * The HDR counterpart of {@link GradientRandomColor}; the gradient stops are premultiplied as in
 * {@link HDRGradient}.
 */
@LDLRegisterClient(name = "hdr_gradient_random_color", registry = "photon:number_function")
@EqualsAndHashCode(callSuper = false)
public class HDRGradientRandomColor implements HDRColorFunction {

    @Getter
    @Persisted
    private final GradientColor gradientColor;
    @Getter
    @Persisted
    private GradientMode mode = GradientMode.Blend;

    public HDRGradientRandomColor() {
        this(new GradientColor(0xffffffff, 0xffffffff));
    }

    public HDRGradientRandomColor(GradientColor gradientColor) {
        this.gradientColor = gradientColor;
    }

    public HDRGradientRandomColor(GradientColor gradientColor, GradientMode mode) {
        this.gradientColor = gradientColor;
        setMode(mode);
    }

    public HDRGradientRandomColor setMode(GradientMode mode) {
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
        GradientMode.copyStops(new GradientColor(color, color), gradientColor);
    }

    @Override
    public void sampleHDR(float t, Supplier<Float> lerp, Vector4f out) {
        mode.sample(gradientColor, GradientRandomColor.randomPosition(lerp), out);
    }

    @Override
    public NumberFunction copy() {
        return new HDRGradientRandomColor(gradientColor.copy(), mode);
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
