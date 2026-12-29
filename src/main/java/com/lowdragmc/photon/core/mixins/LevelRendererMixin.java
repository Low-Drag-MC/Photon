package com.lowdragmc.photon.core.mixins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.lowdragmc.photon.client.vfx.render.WorldHaze;
import net.minecraft.client.renderer.LevelRenderer;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Sun, moon, stars and the glow of a sunrise know no fog: haze hides them as rain does. */
@Mixin(LevelRenderer.class)
public class LevelRendererMixin {
    @ModifyExpressionValue(method = "renderSky", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
    private float photon$hideSun(float rain) {
        return Math.max(rain, WorldHaze.thickness());
    }

    @Nullable
    @ModifyExpressionValue(method = "renderSky", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;getSunriseColor(FF)[F"))
    private float[] photon$hideSunrise(@Nullable float[] color) {
        // it is filled anew for each call
        if (color != null) color[3] *= 1 - WorldHaze.thickness();
        return color;
    }
}
