package com.lowdragmc.photon.client.compat.iris.cut;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;

/**
 * What the pack shows ever more light as where nothing lies over it, by channel. With it {@code tone_gather.fsh} takes
 * the light that lies over the patches off what they show as: packs add it before their tone curve, which makes less of
 * the same light the more there is already, so that what is left of a colour under a red glow would be far too little
 * red, and a layer would get twice as much of it. The pack's exposure does not matter, as it is looked up both ways.
 */
public final class ToneScale implements AutoCloseable {
    /** Black, and evenly spaced steps over the greys of {@link ToneCurve}. */
    static final int STEPS = 128;
    /** So many patches to each side are part of a step, for there is noise and grain. */
    private static final int REACH = 8;
    private static final double DISPLAY = 2.2;
    /** Greys with more over them make it worse than no curve at all. */
    private static final float MOST_DISTURBED = 80f / 255f;
    /** The look before may be this much better for every second since: at night some packs show colours in another way. */
    private static final float WORSE_PER_SECOND = 1f / 255f;

    /** RGBA; what a pack without a tone curve shows, until there was a look. */
    private float[] shown = displayed();
    private float disturbance = Float.POSITIVE_INFINITY;
    private long lookedAt;
    private @Nullable HDRTarget texture;
    private boolean outdated = true;

    /**
     * @param pixels      patches as {@link ToneCurve#of} takes them
     * @param disturbance of that curve
     * @param now         in milliseconds
     */
    public void look(float[] pixels, int firstPatch, float disturbance, long now) {
        float worse = ((now - lookedAt) / 1000f - 1) * WORSE_PER_SECOND;
        if (disturbance > Math.min(MOST_DISTURBED, this.disturbance + worse)) return;
        this.disturbance = disturbance;
        lookedAt = now;
        shown = of(pixels, firstPatch);
        outdated = true;
    }

    private static float light(int step) {
        return step == 0 ? 0 : (float) Math.pow(2, ToneCurve.DARKEST + (ToneCurve.BRIGHTEST - ToneCurve.DARKEST) * share(step));
    }

    private static float share(int step) {
        return (step - 1f) / (STEPS - 2);
    }

    private static float[] displayed() {
        float[] shown = new float[STEPS * 4];
        for (int i = 0; i < shown.length; i++) shown[i] = (float) Math.pow(Math.min(light(i / 4), 1), 1 / DISPLAY);
        return shown;
    }

    static float[] of(float[] pixels, int firstPatch) {
        float[] shown = new float[STEPS * 4];
        for (int c = 0; c < 3; c++) {
            // what is little enough to be taken off like this
            double haze = Math.pow(mean(pixels, firstPatch, 0, ToneCurve.BLACKS - 1, c), DISPLAY);
            for (int step = 1; step < STEPS; step++) {
                int patch = Math.round((TonePatches.COUNT - 1) * share(step));
                float mean = mean(pixels, firstPatch, Math.max(patch - REACH, ToneCurve.BLACKS),
                        Math.min(Math.max(patch, ToneCurve.BLACKS) + REACH, TonePatches.COUNT - 1), c);
                shown[step * 4 + c] = (float) Math.pow(Math.max(Math.pow(mean, DISPLAY) - haze, 0), 1 / DISPLAY);
            }
            neverDown(shown, c);
        }
        return shown;
    }

    private static float mean(float[] pixels, int firstPatch, int from, int to, int channel) {
        float sum = 0;
        for (int i = from; i <= to; i++) {
            float value = pixels[(firstPatch + i) * 4 + channel];
            sum += value > 0 ? Math.min(value, 1) : 0; // NaN is none
        }
        return sum / (to - from + 1);
    }

    /** Halfway between the highest so far and the lowest from here on. */
    private static void neverDown(float[] shown, int channel) {
        float[] highest = new float[STEPS];
        for (int i = 1; i < STEPS; i++) highest[i] = Math.max(highest[i - 1], shown[i * 4 + channel]);
        float lowest = Float.POSITIVE_INFINITY;
        for (int i = STEPS - 1; i > 0; i--) {
            lowest = Math.min(lowest, shown[i * 4 + channel]);
            shown[i * 4 + channel] = (highest[i] + lowest) / 2;
        }
    }

    float shown(int step, int channel) {
        return shown[step * 4 + channel];
    }

    int texture() {
        if (texture == null) texture = new HDRTarget(STEPS, 1, GL11.GL_NEAREST, false);
        if (outdated) {
            outdated = false;
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
            GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GlStateManager._bindTexture(texture.getColorTextureId());
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, STEPS, 1, GL11.GL_RGBA, GL11.GL_FLOAT, shown);
        }
        return texture.getColorTextureId();
    }

    @Override
    public String toString() {
        return disturbance == Float.POSITIVE_INFINITY ? "no scale" : "scale under %.0f".formatted(disturbance * 255);
    }

    @Override
    public void close() {
        if (texture != null) texture.destroyBuffers();
        texture = null;
        outdated = true;
    }
}
