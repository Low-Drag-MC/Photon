package com.lowdragmc.photon.client.compat.iris.cut;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import net.minecraft.util.Mth;

/**
 * How much of what a pack shows in one place is only the light around it. Many mix the picture with its bloom, more of
 * it the farther away a thing is, and before the sky of a rainy night hardly anything else is left. The patches are too
 * small to light up what is around them: by them alone, everything would have to be many times as bright to show there.
 * But a thing that is larger is most of the light around itself.
 */
public final class Veil {
    /** Of the small picture that tells how much light there is around a place. */
    public static final int WIDTH = 32, HEIGHT = 18;

    /** Times the light that comes through. Up to the first it may be no more than bloom, which every pack adds. */
    private static final float BLOOM = 1.2f, ALL_VEIL = 2.4f;
    /** In stops: with more, too little comes through to measure anything. Less before there is anything again. */
    private static final float THICK = 5, THIN = 4;

    /** What lies over the place, times the light that comes through; negative before the first look. */
    private float laidOver = -1;
    private float stops;
    private boolean thick;

    /** The picture the pack is about to add its bloom to. */
    public static void drawAround(int picture, HDRTarget report) {
        PicturePlacement.overview(picture, report, 0, WIDTH, HEIGHT, false);
    }

    /**
     * @param around  the read back report
     * @param x       of the place, 0 to 1, as is {@code y}
     * @param weight  how much of what was found before is replaced
     * @param changed whether there may be light of ours in the picture. How far it reaches is up to the pack's bloom, so
     *                there is no more to tell then than whether what was found before can still be.
     */
    public void look(ToneCurve curve, float[] around, float x, float y, float weight, boolean changed) {
        float least = Float.POSITIVE_INFINITY, most = 0;
        for (int reach = 1; reach < WIDTH; reach *= 2) {
            float light = mean(around, (int) (x * WIDTH), (int) (y * HEIGHT), reach);
            least = Math.min(least, light);
            most = Math.max(most, light);
        }
        float atLeast = times(curve.laidOver(), most), atMost = times(curve.laidOver(), least);
        boolean isFirst = laidOver < 0;
        laidOver = isFirst || !changed ? Mth.sqrt(atLeast * atMost) : Mth.clamp(laidOver, atLeast, atMost);
        float now = log2(1 + laidOver) * (float) Mth.smoothstep(Mth.clamp((laidOver - BLOOM) / (ALL_VEIL - BLOOM), 0, 1));
        stops = isFirst ? now : Mth.lerp(weight, stops, now);
        thick = stops > (thick ? THIN : THICK);
    }

    /** Bounded, so that nothing comes to be without a number. */
    private static float times(float laidOver, float light) {
        return laidOver == 0 ? 0 : Math.clamp(laidOver / Math.max(light, 1e-6f), 1e-3f, 1e3f);
    }

    private static float mean(float[] around, int x, int y, int reach) {
        float sum = 0;
        int count = 0;
        for (int j = Math.max(0, y - reach); j <= Math.min(HEIGHT - 1, y + reach); j++) {
            for (int i = Math.max(0, x - reach); i <= Math.min(WIDTH - 1, x + reach); i++) {
                sum += ToneCurve.luma(around, (j * WIDTH + i) * 4);
                count++;
            }
        }
        return sum / count;
    }

    private static float log2(float value) {
        return (float) (Math.log(value) / Math.log(2));
    }

    public void forget() {
        laidOver = -1;
        stops = 0;
        thick = false;
    }

    /** So much less bright than a patch a larger thing already shows as the same. */
    public float stops() {
        return stops;
    }

    /** Nothing can be measured through it. */
    public boolean isThick() {
        return thick;
    }

    @Override
    public String toString() {
        return "veil %.2f, %.1f stops".formatted(laidOver, stops);
    }
}
