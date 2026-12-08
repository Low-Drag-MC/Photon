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
import net.minecraft.util.RandomSource;
import org.joml.Vector2f;
import org.joml.Vector4f;

import java.util.function.Supplier;

/**
 * @author KilaBash
 * @date 2023/5/26
 * @implNote Gradient
 */
@LDLRegisterClient(name = "gradient", registry = "photon:number_function")
@EqualsAndHashCode(callSuper = false)
public class Gradient implements NumberFunction {

    @Getter
    @Persisted
    private final GradientColor gradientColor;
    @Getter
    @Persisted
    private GradientMode mode = GradientMode.Blend;

    public Gradient() {
        this.gradientColor = new GradientColor();
    }

    public Gradient(int color) {
        this.gradientColor = new GradientColor(color, color);
    }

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

    public Gradient(GradientColor gradientColor) {
        this.gradientColor = gradientColor;
    }

    public Gradient(GradientColor gradientColor, GradientMode mode) {
        this.gradientColor = gradientColor;
        setMode(mode);
    }

    public Gradient setMode(GradientMode mode) {
        this.mode = GradientMode.orBlend(mode);
        return this;
    }

    // Blend is never written, so a save from before the modes re-saves unchanged; a missing key is Blend
    @SkipPersistedValue(field = "mode")
    private boolean skipBlendMode(GradientMode mode) {
        return mode == GradientMode.Blend;
    }

    @Override
    public void beforeDeserialize() {
        mode = GradientMode.Blend;
    }

    @Override
    public Integer get(RandomSource randomSource, float t) {
        return mode.getColor(gradientColor, t);
    }

    @Override
    public Integer get(float t, Supplier<Float> lerp) {
        return mode.getColor(gradientColor, t);
    }

    @Override
    public NumberFunction copy() {
        return new Gradient(gradientColor.copy(), mode);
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
