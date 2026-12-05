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

import java.util.function.Supplier;

/**
 * A colour picked at a random position of one gradient, Unity's "Random Color": the sample position is
 * the random value of the caller ({@code lerp}), the {@code t} argument is ignored.
 */
@LDLRegisterClient(name = "gradient_random_color", registry = "photon:number_function")
@EqualsAndHashCode(callSuper = false)
public class GradientRandomColor implements NumberFunction {

    @Getter
    @Persisted
    private final GradientColor gradientColor;
    @Getter
    @Persisted
    private GradientMode mode = GradientMode.Blend;

    public GradientRandomColor() {
        this(new GradientColor(0xffffffff, 0xffffffff));
    }

    public GradientRandomColor(GradientColor gradientColor) {
        this.gradientColor = gradientColor;
    }

    public GradientRandomColor(GradientColor gradientColor, GradientMode mode) {
        this.gradientColor = gradientColor;
        setMode(mode);
    }

    public GradientRandomColor setMode(GradientMode mode) {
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
    public Integer get(float t, Supplier<Float> lerp) {
        return mode.getColor(gradientColor, randomPosition(lerp));
    }

    static float randomPosition(Supplier<Float> lerp) {
        return Math.clamp(lerp.get(), 0f, 1f);
    }

    @Override
    public NumberFunction copy() {
        return new GradientRandomColor(gradientColor.copy(), mode);
    }

    @Override
    public void createConfigurator(NumberFunctionConfigurator configurator) {
        configurator.inlineContainer.addChildren(new GradientColorConfigurator("", gradientColor::copy, gradientColor -> {
            GradientMode.copyStops(gradientColor, this.gradientColor);
            configurator.updateValue(this);
        }, getGradientColor(), true, false, new GradientMode.Binding(this::getMode, mode -> {
            setMode(mode);
            configurator.updateValue(this);
        })));
    }
}
