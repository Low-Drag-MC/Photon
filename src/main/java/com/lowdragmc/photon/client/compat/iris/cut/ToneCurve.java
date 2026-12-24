package com.lowdragmc.photon.client.compat.iris.cut;

import org.jetbrains.annotations.Nullable;

/**
 * How a pack shows a row of greys, read off patches of them: {@link #BLACKS} black ones, then evenly spaced
 * steps from {@code 2^}{@link #DARKEST} to {@code 2^}{@link #BRIGHTEST}. Arguments are RGBA pixels in patch order.
 *
 * @param haze       what black shows as: light the pack adds from elsewhere, mostly bloom
 * @param unevenness how far apart two greys show, among those told apart, that are next to each other in the row and
 *                   hence almost the same, but not on the screen: the edges of fog, shafts of light
 * @param top        the brightest the pack gets
 * @param darkest    log2 of the darkest grey that can be told from black
 * @param brightest  log2 of the grey from which on nothing gets brighter any more
 */
public record ToneCurve(float haze, float unevenness, float top, float darkest, float brightest) {
    static final float DARKEST = -16f;
    /** Not to {@code 2^16}: the packed float formats end just below, and beyond is black in some. */
    static final float BRIGHTEST = 15.5f;
    static final int BLACKS = 24;

    /** One patch may lie on a bright spot, so everything is judged by runs of this many. */
    private static final int RUN = BLACKS;
    private static final float VISIBLE = 1f / 255f;

    static float grey(int patch) {
        return DARKEST + (BRIGHTEST - DARKEST) * patch / (TonePatches.COUNT - 1);
    }

    /** Null when the greys hardly show, as when the screen is faded to black. */
    public static @Nullable ToneCurve of(float[] pixels, int firstPatch) {
        int last = TonePatches.COUNT - RUN;
        float[] means = new float[last + 1];
        float sum = 0;
        for (int i = 0; i < TonePatches.COUNT; i++) {
            sum += shown(pixels, firstPatch + i);
            if (i >= RUN) sum -= shown(pixels, firstPatch + i - RUN);
            if (i >= RUN - 1) means[i - RUN + 1] = sum / RUN;
        }
        float haze = means[0], top = 0;
        for (float mean : means) top = Math.max(top, mean);
        if (top - haze < 0.25f) return null;
        int b = last;
        while (b > 0 && means[b] >= haze + (top - haze) * 0.98f) b--;
        // from the bright end: among the darks, grain and uneven bloom look like differences too
        int a = b;
        while (a > 0 && means[a] - haze >= VISIBLE) a--;
        int from = a, to = b + RUN - 1;
        float apart = 0;
        for (int i = from; i < to; i++) apart += Math.abs(shown(pixels, firstPatch + i + 1) - shown(pixels, firstPatch + i));
        return new ToneCurve(haze, apart / (to - from), top, grey(from), grey(to));
    }

    /** How little a place is worth measuring at. */
    public float disturbance() {
        return haze + unevenness;
    }

    /**
     * How far a picture follows the order of the greys, 0 to 1: the share of its variation their order explains,
     * less where it goes down again. The one input a pack shows scores high, everything else close to 0.
     */
    public static float response(float[] pixels, int firstPatch) {
        int bins = TonePatches.COLUMNS, size = TonePatches.COUNT / bins;
        double mean = 0;
        double[] means = new double[bins];
        for (int i = 0; i < TonePatches.COUNT; i++) {
            float shown = shown(pixels, firstPatch + i);
            mean += shown / TonePatches.COUNT;
            means[i / size] += shown / size;
        }
        double total = 0;
        for (int i = 0; i < TonePatches.COUNT; i++) total += Math.pow(shown(pixels, firstPatch + i) - mean, 2);
        if (!(total > 1e-4)) return 0;
        double explained = 0, up = 0, moves = 0;
        for (int b = 0; b < bins; b++) {
            explained += size * Math.pow(means[b] - mean, 2);
            if (b == 0) continue;
            up += Math.max(0, means[b] - means[b - 1]);
            moves += Math.abs(means[b] - means[b - 1]);
        }
        return moves > 0 ? (float) (explained / total * up / moves) : 0;
    }

    private static float shown(float[] pixels, int patch) {
        float luma = luma(pixels, patch * 4);
        return luma > 1 ? 1 : luma;
    }

    static float luma(float[] pixels, int at) {
        return 0.2126f * pixels[at] + 0.7152f * pixels[at + 1] + 0.0722f * pixels[at + 2];
    }
}
