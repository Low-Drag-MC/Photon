package com.lowdragmc.photon.client.compat.iris;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.TranslatableEnum;

import java.util.Locale;

/**
 * How Photon hands its finished FX image back to the shader pack.
 */
public enum IrisCompositeMode implements TranslatableEnum {
    /**
     * Let the resolver classify the pack. Only ever a <i>configured</i> value — resolution never
     * returns it.
     */
    AUTO,
    /**
     * FX are accumulated into a transparent-black HDR buffer and blended into the pack's
     * draw-buffer-0 target with {@code ONE / ONE_MINUS_SRC_ALPHA}, where the pack draws its own
     * particles. For packs whose particle program writes colour, into the scene's or into a separate
     * premultiplied translucent layer (colortex13 on Photon/SixthSurge), and only where
     * {@link #AFTER_PACK} has no place in the pack's picture for them: what others lay into that
     * picture later covers them, whatever is in front.
     */
    PREMULTIPLIED_ACCUM,
    /**
     * The FX layer is held back and goes into the pack's picture later, between its composite passes
     * ({@link PackScene}). It then has the pack's bloom, but not its fog.
     *
     * <p>Where the player has that turned off it is composited onto the finished frame, after all of the
     * pack's passes. So it is where that is not possible, if the pack's particle program writes
     * <b>encoded gbuffer data</b> — it declares {@code blend.<program> = off} for a target that is not
     * the scene colour, then decodes and shades it in a later pass (Kappa, KappaPT, iterationRP). There
     * is no way to express an arbitrary emissive VFX layer in that encoding.
     */
    AFTER_PACK,
    /**
     * Debug/opt-out override: composite onto the pack's scene-colour target
     * ({@code defaultFB(Alt)} attachment 0) instead of the program's own draw buffer 0.
     */
    SCENE_REPLACE,
    /**
     * The pack's layout could not be resolved into something we can safely write to — Photon skips
     * rendering rather than corrupting the frame.
     */
    DISABLED;

    /** Readable name in NeoForge's config screen, which otherwise prints the raw constant. */
    @Override
    public Component getTranslatedName() {
        return Component.translatable("photon.enum.iris_composite_mode." + name().toLowerCase(Locale.ROOT));
    }
}
