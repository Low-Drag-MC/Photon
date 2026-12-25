package com.lowdragmc.photon.client.compat.iris.cut;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector2fc;

/**
 * How a pack shows a row of greys, read off patches of them: {@link #BLACKS} black ones, then evenly spaced
 * steps from {@code 2^}{@link #DARKEST} to {@code 2^}{@link #BRIGHTEST}. Arguments are RGBA pixels in patch order.
 *
 * @param haze       the strongest channel of what black shows as: light the pack adds from elsewhere, mostly bloom
 * @param laidOver   the grey that is as much light as that, or 0 if it may only be black that is not quite black
 * @param unevenness how far apart two greys show, among those told apart, that are next to each other in the row and
 *                   hence almost the same, but not on the screen: the edges of fog, shafts of light
 * @param top        the brightest the pack gets
 * @param darkest    log2 of the darkest grey that can be told from black
 * @param middle     log2 of the one that shows halfway between black and the brightest
 * @param brightest  log2 of the grey from which on nothing gets brighter any more
 */
public record ToneCurve(float haze, float laidOver, float unevenness, float top, float darkest, float middle, float brightest) {
    static final float DARKEST = -16f;
    /** Not to {@code 2^16}: the packed float formats end just below, and beyond is black in some. */
    public static final float BRIGHTEST = 15.5f;
    static final int BLACKS = 24;

    /** One patch may lie on a bright spot, so everything is judged by runs of this many. */
    private static final int RUN = BLACKS;
    private static final int GREY = TonePatches.COLUMNS;
    private static final float VISIBLE = 1f / 255f;
    /** What some packs show black as with nothing over it. */
    private static final float LIFTED_BLACK = 8f / 255f;

    /** The fewest a table goes over, and how many more than a new one would before it is measured anew. */
    private static final float LEAST_STOPS = 8;
    private static final float SPARE_STOPS = 2;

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
        float black = means[0], top = 0;
        for (float mean : means) top = Math.max(top, mean);
        if (top - black < 0.25f) return null;
        int b = last;
        while (b > 0 && means[b] >= black + (top - black) * 0.98f) b--;
        // from the bright end: among the darks, grain and uneven bloom look like differences too
        int m = b;
        while (m > 0 && means[m] >= (black + top) / 2) m--;
        int a = m;
        while (a > 0 && means[a] - black >= VISIBLE) a--;
        int from = a, to = b + RUN - 1;
        float apart = 0;
        for (int i = from; i < to; i++) apart += Math.abs(shown(pixels, firstPatch + i + 1) - shown(pixels, firstPatch + i));
        return new ToneCurve(haze(pixels, firstPatch), laidOver(means, top, b + 1), apart / (to - from), top,
                grey(from), grey(m + RUN / 2), grey(to));
    }

    /** By the strongest channel: the glow of something red is hardly bright, but reddens all that is measured in it. */
    private static float haze(float[] pixels, int firstPatch) {
        float strongest = 0;
        for (int c = 0; c < 3; c++) {
            float sum = 0;
            for (int i = 0; i < BLACKS; i++) sum += Math.min(pixels[(firstPatch + i) * 4 + c], 1);
            strongest = Math.max(strongest, sum / BLACKS);
        }
        return strongest;
    }

    /** Twice what has to be added for half as much light again. */
    private static float laidOver(float[] means, float top, int brightest) {
        double black = light(means[0], top);
        double over = 1 - light(LIFTED_BLACK, top) / black;
        if (!(over > 0)) return 0;
        // from the bright end, too
        int i = brightest;
        while (i > 1 && light(means[i - 1], top) >= black * 1.5) i--;
        return (float) (Math.pow(2, grey(i + RUN / 2)) * 2 * over);
    }

    /** About how much it takes to show that, if a pack comes ever closer to the brightest it gets. */
    private static double light(float shown, float top) {
        double share = Math.pow(shown / top, 2.2);
        return share / (1 - share);
    }

    /** Log2 of the darkest and the brightest colour to measure the pack over: a stop beyond what it tells apart. */
    public Vector2f range() {
        float to = Math.min(brightest + 1, BRIGHTEST);
        return new Vector2f(Math.min(darkest - 1, to - LEAST_STOPS), to);
    }

    /** Whether what was measured over that range still serves: it holds all the pack tells apart, and little else. */
    public boolean fits(Vector2fc range) {
        var wanted = range();
        return darkest >= range.x() && brightest <= range.y()
                && range.y() - range.x() < wanted.y - wanted.x + SPARE_STOPS;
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
        float[] means = greys(pixels, firstPatch);
        double mean = 0;
        for (float shown : means) mean += shown / means.length;
        double total = 0;
        for (int i = 0; i < TonePatches.COUNT; i++) total += Math.pow(shown(pixels, firstPatch + i) - mean, 2);
        if (!(total > 1e-4)) return 0;
        double explained = 0, up = 0, moves = 0;
        for (int b = 0; b < means.length; b++) {
            explained += GREY * Math.pow(means[b] - mean, 2);
            if (b == 0) continue;
            up += Math.max(0, means[b] - means[b - 1]);
            moves += Math.abs(means[b] - means[b - 1]);
        }
        return moves > 0 ? (float) (explained / total * up / moves) : 0;
    }

    /** What a few of the greys show as, from black on: each the mean of {@link #GREY} patches next to each other. */
    public static float[] greys(float[] pixels, int firstPatch) {
        float[] greys = new float[TonePatches.COUNT / GREY];
        for (int i = 0; i < TonePatches.COUNT; i++) greys[i / GREY] += shown(pixels, firstPatch + i) / GREY;
        return greys;
    }

    private static float shown(float[] pixels, int patch) {
        float luma = luma(pixels, patch * 4);
        return luma > 1 ? 1 : luma;
    }

    static float luma(float[] pixels, int at) {
        return 0.2126f * pixels[at] + 0.7152f * pixels[at + 1] + 0.0722f * pixels[at + 2];
    }
}
