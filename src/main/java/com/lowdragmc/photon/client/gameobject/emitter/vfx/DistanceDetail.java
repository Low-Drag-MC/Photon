package com.lowdragmc.photon.client.gameobject.emitter.vfx;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.photon.client.gameobject.emitter.data.ToggleGroup;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.util.Mth;

/** What an effect saves when the camera is far from it. */
@Getter
@Setter
public class DistanceDetail extends ToggleGroup {
    @Configurable(name = "VFXConfig.detail.near", tips = "photon.vfx.config.detail.near")
    @ConfigNumber(range = {0, Float.MAX_VALUE}, wheel = 1)
    protected float near = 32;
    @Configurable(name = "VFXConfig.detail.far", tips = "photon.vfx.config.detail.far")
    @ConfigNumber(range = {0, Float.MAX_VALUE}, wheel = 1)
    protected float far = 96;
    @Configurable(name = "VFXConfig.detail.births", tips = "photon.vfx.config.detail.births")
    @ConfigNumber(range = {0, 1}, wheel = 0.05)
    protected float farBirths = 0.25f;
    @Configurable(name = "VFXConfig.detail.hide", tips = "photon.vfx.config.detail.hide")
    protected boolean hideBeyond = false;

    /** The share of its births an effect gets at that distance. */
    public float births(double distance) {
        if (!enable || distance <= near) return 1;
        return distance >= far ? farBirths : Mth.lerp((float) ((distance - near) / (far - near)), 1, farBirths);
    }

    public boolean hides(double distance) {
        return enable && hideBeyond && distance > Math.max(near, far);
    }
}
