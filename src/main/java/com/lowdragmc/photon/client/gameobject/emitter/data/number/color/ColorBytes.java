package com.lowdragmc.photon.client.gameobject.emitter.data.number.color;

import com.lowdragmc.lowdraglib2.utils.ColorUtils;

/** Float colour channels to the 8-bit ones a vertex colour or a packed ARGB holds. */
public final class ColorBytes {
    /** About a thousandth of a step: far above the float noise on a channel, far below any difference a colour has. */
    private static final float NOISE = 0x1p-10f;

    private ColorBytes() {
    }

    /**
     * {@code value * 255} truncated, as vanilla's float {@code setColor} and {@link ColorUtils#color(float, float, float,
     * float)} do, except that a value float noise left a hair under a step (a constant colour put through an
     * interpolation) keeps that step instead of dropping to the one below.
     */
    public static int channel(float value) {
        float scaled = value * 255f;
        return scaled > 0 ? (int) (scaled + NOISE) : (int) scaled;
    }

    /** {@link #channel} clamped to 0..255, for a vertex colour. */
    public static int vertex(float value) {
        return value > 0 ? Math.min(channel(value), 255) : 0;
    }

    /** {@link ColorUtils#color(float, float, float, float)} with {@link #channel}. */
    public static int argb(float alpha, float red, float green, float blue) {
        return ColorUtils.color(channel(alpha), channel(red), channel(green), channel(blue));
    }
}
