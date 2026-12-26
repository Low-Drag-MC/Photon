package com.lowdragmc.photon.client.compat.iris.cut;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.stream.IntStream;

/**
 * Where in its buffer the scene lies at the cut, and how its colours relate to the ones the pack's tone curve is
 * given later: found by laying a small overview of the one over the other.
 *
 * @param share     the part of the buffer the picture takes up, from the lower left; packs that render smaller
 *                  than the screen leave the rest unused
 * @param factor    times this, a colour at the cut is the colour the tone curve gets, for things that are near
 * @param likeness  correlation of the two overviews, 1 for the same picture
 * @param contrast  spread of the picture's brightness in stops; an even one is like everything
 * @param gain      unknown as well while there is no {@link DistanceFade}
 */
public record PicturePlacement(float share, float factor, float likeness, float contrast, Gain gain) {
    /** Where the pack gives what is far the light that its tone curve pass takes off again. */
    public enum Gain {UNKNOWN, BEFORE_CUT, AFTER_CUT}

    /** The two overviews, cell by cell, in stops, and what the tone curve pass takes off there. */
    private record Overviews(double[] shown, double[] taken, Gain known) {
    }

    static final int WIDTH = 64, HEIGHT = 36;
    /** The overview of the cut's buffer is finer, for the picture may be only a part of it. */
    static final int CUT_WIDTH = WIDTH * 2, CUT_HEIGHT = HEIGHT * 2;
    /** Where {@link TonePatches#gather} is to put a square of the picture as the pack shows it, for how dark it is. */
    public static final int PATCHES = (CUT_HEIGHT + HEIGHT) * CUT_WIDTH;
    /** Size of the target that takes both overviews and the patches. */
    public static final int REPORT_WIDTH = CUT_WIDTH,
            REPORT_HEIGHT = CUT_HEIGHT + HEIGHT + Math.ceilDiv(TonePatches.COUNT, CUT_WIDTH);
    /** Each way, of what an overview has a single pixel for. */
    private static final int TAPS = 4;

    private static final float LEAST_CONTRAST = 0.25f;
    /** By how much more alike a part of the buffer must be: at this size 99% of a picture look like all of it. */
    private static final float CLEARLY = 0.01f;
    private static final int SMALLEST_SHARE = 25;
    /** What upscalers divide by where their sizes are no whole percentages. */
    private static final float[] UPSCALER_SHARES = {1 / 1.3f, 1 / 1.5f, 1 / 1.7f};
    /** In stops, for one {@link Gain} rather than the other. */
    private static final double MORE_EVEN = 0.05;

    /** The buffer at the cut, all of it. */
    public static void drawCut(int texture, HDRTarget report) {
        overview(texture, null, null, report, 0, CUT_WIDTH, CUT_HEIGHT, TAPS);
    }

    /** The buffer the tone curve reads, which the picture fills. */
    public static void drawShown(int texture, DistanceFade fade, HDRTarget report) {
        overview(texture, null, fade, report, CUT_HEIGHT, WIDTH, HEIGHT, TAPS);
    }

    static void overview(int texture, HDRTarget report, int width, int height) {
        overview(texture, null, null, report, 0, width, height, TAPS);
    }

    /** With how much of the scene it covers in alpha. */
    static void drawLayer(PackScene.Layer layer, HDRTarget report, int y, int width, int height) {
        overview(layer.colorTexture(), layer.alpha(), null, report, y, width, height, TAPS);
    }

    /** Single texels of it, as many as the target has room for. */
    static void samples(int texture, HDRTarget report) {
        overview(texture, null, null, report, 0, report.width, report.height, 1);
    }

    private static void overview(int texture, PackScene.@Nullable LayerAlpha layer, @Nullable DistanceFade fade,
                                 HDRTarget report, int y, int width, int height, int taps) {
        var shader = PhotonShaders.getToneOverviewShader();
        if (shader == null) return;
        shader.setSampler("Source", texture);
        if (fade != null) fade.bind(shader);
        else DistanceFade.bindNone(shader);
        shader.safeGetUniform("Taps").set(taps);
        shader.safeGetUniform("Corner").set(0f, (float) y);
        shader.safeGetUniform("Size").set((float) width, (float) height);
        shader.safeGetUniform("IsLayer").set(layer != null ? 1 : 0);
        shader.safeGetUniform("SeenThrough").set(layer == PackScene.LayerAlpha.SEEN_THROUGH ? 1 : 0);
        TonePatches.draw(shader, report.frameBufferId, 0, y, width, height, false, true);
    }

    /** Whether the picture was too even to tell: before a wall or an empty sky anything lies anywhere. */
    public boolean isEven() {
        return contrast < LEAST_CONTRAST;
    }

    /** @param pixels the report, read back */
    public static PicturePlacement of(float[] pixels) {
        var overviews = overviews(pixels, Gain.UNKNOWN);
        var whole = better(none(overviews), pixels, overviews, 1);
        if (whole.isEven()) return whole;
        var best = whole;
        for (int percent = SMALLEST_SHARE; percent < 100; percent++) {
            best = better(best, pixels, overviews, percent / 100f);
        }
        for (float share : UPSCALER_SHARES) best = better(best, pixels, overviews, share);
        return best.likeness > whole.likeness + CLEARLY ? best : whole;
    }

    /** The same for a share that is known, and a gain that is the known one unless the picture says otherwise. */
    public static PicturePlacement at(float share, Gain known, float[] pixels) {
        var overviews = overviews(pixels, known);
        return better(none(overviews), pixels, overviews, share);
    }

    private static Overviews overviews(float[] pixels, Gain known) {
        double[] shown = new double[WIDTH * HEIGHT], taken = new double[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                int at = ((CUT_HEIGHT + y) * CUT_WIDTH + x) * 4;
                shown[y * WIDTH + x] = stops(brightness(pixels, at));
                taken[y * WIDTH + x] = pixels[at + 3];
            }
        }
        return new Overviews(shown, taken, known);
    }

    private static PicturePlacement none(Overviews overviews) {
        return new PicturePlacement(1, 1, -1, (float) Math.sqrt(variance(overviews.shown)), Gain.UNKNOWN);
    }

    private static PicturePlacement better(PicturePlacement best, float[] pixels, Overviews overviews, float share) {
        double[] cut = new double[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) cut[y * WIDTH + x] = stops(mean(pixels, x, y, share));
        }
        // how far away things are is only known where the picture fills its buffer
        var gain = share == 1 ? gain(cut, overviews) : Gain.UNKNOWN;
        double[] shown = gain == Gain.AFTER_CUT ? less(overviews.shown, overviews.taken) : overviews.shown;
        double likeness = correlation(cut, shown);
        if (!(likeness > best.likeness)) return best;
        return new PicturePlacement(share, (float) Math.pow(2, apart(cut, shown)), (float) likeness, best.contrast, gain);
    }

    /** Of the brighter half: bloom and fog in between make much more of the darks, and are no factor. */
    private static double apart(double[] cut, double[] shown) {
        double middle = Arrays.stream(cut).sorted().toArray()[cut.length / 2];
        double[] apart = IntStream.range(0, cut.length).filter(i -> cut[i] >= middle).mapToDouble(i -> shown[i] - cut[i])
                .sorted().toArray();
        return apart[apart.length / 2];
    }

    private static Gain gain(double[] cut, Overviews overviews) {
        double[] near = less(overviews.shown, overviews.taken);
        // the right one of the two leaves the same factor for all of the picture
        double before = Math.sqrt(variance(less(overviews.shown, cut))), after = Math.sqrt(variance(less(near, cut)));
        if (Math.abs(before - after) < MORE_EVEN) {
            if (overviews.known != Gain.UNKNOWN) return overviews.known;
            // all of it is about as far away, and it is more likely that there is no factor
            before = Math.abs(apart(cut, overviews.shown));
            after = Math.abs(apart(cut, near));
            if (Math.abs(before - after) < MORE_EVEN) return Gain.UNKNOWN;
        }
        return before < after ? Gain.BEFORE_CUT : Gain.AFTER_CUT;
    }

    private static double[] less(double[] from, double[] stops) {
        return IntStream.range(0, from.length).mapToDouble(i -> from[i] - stops[i]).toArray();
    }

    /** One cell of the small overview, out of the fine one. */
    private static double mean(float[] pixels, int x, int y, float share) {
        double sum = 0;
        for (int j = 0; j < 2; j++) {
            for (int i = 0; i < 2; i++) {
                int px = (int) ((x + (i + 0.5f) / 2) * 2 * share);
                int py = (int) ((y + (j + 0.5f) / 2) * 2 * share);
                sum += brightness(pixels, (py * CUT_WIDTH + px) * 4);
            }
        }
        return sum / 4;
    }

    private static double brightness(float[] pixels, int at) {
        return (pixels[at] + pixels[at + 1] + pixels[at + 2]) / 3.0;
    }

    private static double stops(double brightness) {
        return Math.log(Math.max(brightness, 1e-6)) / Math.log(2);
    }

    private static double variance(double[] values) {
        double mean = 0, sum = 0;
        for (double value : values) mean += value / values.length;
        for (double value : values) sum += (value - mean) * (value - mean);
        return sum / values.length;
    }

    private static double correlation(double[] a, double[] b) {
        double meanA = 0, meanB = 0, ab = 0;
        for (int i = 0; i < a.length; i++) {
            meanA += a[i] / a.length;
            meanB += b[i] / b.length;
        }
        for (int i = 0; i < a.length; i++) ab += (a[i] - meanA) * (b[i] - meanB);
        return ab / a.length / Math.sqrt(variance(a) * variance(b) + 1e-12);
    }
}
