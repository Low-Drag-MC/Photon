package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunctionConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Gradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.RandomGradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.GradientRandomColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRColorFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRConstantColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRRandomColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRGradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRRandomGradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRGradientRandomColor;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import lombok.Getter;
import lombok.Setter;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector4f;

/**
 * Pure-data color-over-lifetime config; value-use behaviour lives on the co-located {@link Runtime}.
 *
 * @author KilaBash
 * @date 2023/5/30
 */
@OnlyIn(Dist.CLIENT)
@Setter
@Getter
public class ColorOverLifetimeSetting extends ToggleGroup {


    @Configurable(name = "color", tips = "photon.emitter.config.colorOverLifetime.color")
    @NumberFunctionConfig(types = {Gradient.class, RandomGradient.class, GradientRandomColor.class,
            HDRConstantColor.class, HDRRandomColor.class, HDRGradient.class, HDRRandomGradient.class, HDRGradientRandomColor.class}, defaultValue = -1)
    protected NumberFunction color = new Gradient();

    public Runtime createRuntime() {
        return new Runtime(this);
    }

    public static class Runtime {
        private final ColorOverLifetimeSetting config;
        public final RuntimeValue<Boolean> enable;
        public final RuntimeValue<NumberFunction> color;

        public Runtime(ColorOverLifetimeSetting config) {
            this.config = config;
            this.enable = new RuntimeValue<>(config::isEnable);
            this.color = new RuntimeValue<>(() -> config.color);
        }

        public boolean isEnable() {
            return enable.get();
        }

        public Vector4f getColor(IParticle particle, float partialTicks) {
            var out = new Vector4f();
            HDRColorFunction.sample(color.get(), particle.getT(partialTicks), () -> particle.getMemRandom("colorOverLifetime"), out);
            return out;
        }

        public void clear() {
            enable.clear();
            color.clear();
        }
    }

}
