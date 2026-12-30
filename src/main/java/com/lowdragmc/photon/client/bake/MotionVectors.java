package com.lowdragmc.photon.client.bake;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;
import lombok.Getter;
import net.minecraft.util.Mth;

/**
 * Where what a flipbook shows moves from each picture to the next, found by comparing them: with that a material can
 * blend two pictures without showing both. It looks at coarse copies first, so that long ways are found too.
 */
public final class MotionVectors {
    private static final int LARGEST = 128, SMALLEST = 10;
    /** With more pictures than this, half as fine will do. */
    private static final int MANY = 256;
    private static final int ROUNDS = 5;
    private static final int WINDOW = 3;
    /** The finest copy in which every way up to {@link #REACH} pixels is tried: small dots are lost in coarser ones. */
    private static final int SEARCHED = 64;
    private static final int REACH = 4;
    /** What is left of the difference has to be less than this share of it. */
    private static final float CLEARLY = 0.6f;
    /** Added to the squares of slopes, for what has none to stay where it is. */
    private static final float CALM = 1e-5f;
    /** Nothing goes farther than this from one picture to the next, as a share of a picture. */
    private static final float FARTHEST = 0.5f;

    /** A picture at one size, the first row at the top: how much it covers, and how bright it is. */
    private record Copy(int size, float[][] values) {
        Copy half() {
            int half = (size + 1) / 2;
            var halves = new float[values.length][half * half];
            for (int c = 0; c < values.length; c++) {
                for (int y = 0; y < half; y++) {
                    for (int x = 0; x < half; x++) {
                        int right = Math.min(2 * x + 1, size - 1), below = Math.min(2 * y + 1, size - 1);
                        halves[c][y * half + x] = (values[c][2 * y * size + 2 * x] + values[c][2 * y * size + right]
                                + values[c][below * size + 2 * x] + values[c][below * size + right]) / 4;
                    }
                }
            }
            return new Copy(half, halves);
        }
    }

    private record Way(float[] x, float[] y) {
        Way(int size) {
            this(new float[size * size], new float[size * size]);
        }
    }

    private final int columns, rows, size;
    /** Of each picture, the finest first. */
    private final List<List<Copy>> pictures = new ArrayList<>();
    private Way[] ways;
    /** What the vectors in the image are to be multiplied with. */
    @Getter
    private float strength;

    /** @param size how many pixels wide and high a picture is */
    public MotionVectors(int columns, int rows, int size) {
        this.columns = columns;
        this.rows = rows;
        this.size = Math.min(size, columns * rows > MANY ? LARGEST / 2 : LARGEST);
    }

    /** The next picture, the first row at the bottom, with colours that are not multiplied by {@code alphas} yet. */
    public void add(float[] colors, float[] alphas, int from) {
        var values = new float[2][size * size];
        for (int y = 0; y < size; y++) {
            int top = y * from / size, bottom = Math.max((y + 1) * from / size, top + 1);
            for (int x = 0; x < size; x++) {
                int left = x * from / size, right = Math.max((x + 1) * from / size, left + 1);
                float covers = 0, bright = 0;
                for (int row = top; row < bottom; row++) {
                    for (int at = (from - 1 - row) * from + left, end = at + right - left; at < end; at++) {
                        covers += alphas[at];
                        bright += alphas[at] * (colors[at * 3] * 0.3f + colors[at * 3 + 1] * 0.59f + colors[at * 3 + 2] * 0.11f);
                    }
                }
                int count = (bottom - top) * (right - left);
                values[0][y * size + x] = covers / count;
                values[1][y * size + x] = bright / count;
            }
        }
        var copies = new ArrayList<>(List.of(new Copy(size, values)));
        while (copies.getLast().size > SMALLEST * 2) copies.add(copies.getLast().half());
        pictures.add(copies);
    }

    /** Once all pictures are there. Takes a while, and any thread. */
    public void solve() {
        int count = pictures.size();
        var next = IntStream.range(0, count).parallel().mapToObj(i -> between(pictures.get(i), pictures.get((i + 1) % count))).toArray(Way[]::new);
        var before = IntStream.range(0, count).parallel().mapToObj(i -> between(pictures.get(i), pictures.get((i + count - 1) % count))).toArray(Way[]::new);
        // whether the first follows the last as any other does
        boolean loops = isUsual(IntStream.range(0, count).mapToDouble(i -> left(pictures.get(i).getFirst(), pictures.get((i + 1) % count).getFirst(), next[i])))
                && isUsual(IntStream.range(0, count).mapToDouble(i -> length(pictures.get(i).getFirst(), next[i])));
        ways = IntStream.range(0, count).mapToObj(i -> {
            // a picture is pushed on as well as back
            var on = i + 1 < count || loops ? next[i] : null;
            var back = i > 0 || loops ? before[i] : null;
            var way = new Way(size);
            for (int p = 0; p < size * size; p++) {
                float share = on != null && back != null ? 0.5f : 1;
                if (on != null) {
                    way.x[p] += on.x[p] * share;
                    way.y[p] += on.y[p] * share;
                }
                if (back != null) {
                    way.x[p] -= back.x[p] * share;
                    way.y[p] -= back.y[p] * share;
                }
            }
            return way;
        }).toArray(Way[]::new);
        // a few that found something else are not worth making all the others coarser
        var lengths = IntStream.range(0, count).boxed().flatMapToDouble(i -> {
            var covers = pictures.get(i).getFirst().values[0];
            return IntStream.range(0, size * size).filter(p -> covers[p] > 0.1f)
                    .mapToDouble(p -> Math.max(Math.abs(ways[i].x[p]), Math.abs(ways[i].y[p])));
        }).sorted().toArray();
        double most = lengths.length == 0 ? 0 : lengths[(int) (lengths.length * 0.99)];
        strength = Math.max((float) Math.ceil(most / size * 1000) / 1000, 0.001f);
    }

    /** The way what is at {@code x}, {@code y} of a picture goes until the next, as a share of a picture; x to the right, y down. */
    public float[] at(int picture, float x, float y) {
        var way = ways[picture];
        return new float[]{sample(way.x, size, x * size - 0.5f, y * size - 0.5f) / size, sample(way.y, size, x * size - 0.5f, y * size - 0.5f) / size};
    }

    /** All of them, laid out as the pictures are. Red and green are half for standing still. */
    public NativeImage image() {
        var image = new NativeImage(columns * size, rows * size, false);
        for (int i = 0; i < columns * rows; i++) {
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int p = y * size + x;
                    image.setPixelRGBA(i % columns * size + x, i / columns * size + y,
                            0xFF000000 | encode(ways[i].y[p]) << 8 | encode(ways[i].x[p]));
                }
            }
        }
        return image;
    }

    private int encode(float way) {
        return Mth.clamp(Math.round((way / size / strength * 0.5f + 0.5f) * 255), 0, 255);
    }

    /** Whether the last value is about what the others are. */
    private static boolean isUsual(DoubleStream values) {
        var all = values.toArray();
        return all[all.length - 1] * (all.length - 1) <= 1.5 * Arrays.stream(all, 0, all.length - 1).sum();
    }

    /** Of the ways of all it shows. */
    private static double length(Copy picture, Way way) {
        double sum = 0;
        for (int p = 0; p < way.x.length; p++) sum += picture.values[0][p] * (Math.abs(way.x[p]) + Math.abs(way.y[p]));
        return sum;
    }

    /** How much the two still differ when everything went its way. */
    private static double left(Copy from, Copy to, Way way) {
        double sum = 0;
        for (int p = 0; p < way.x.length; p++) {
            sum += Math.abs(sample(to.values[0], from.size, p % from.size + way.x[p], (float) (p / from.size) + way.y[p]) - from.values[0][p]);
        }
        return sum;
    }

    // ---- comparing two -----------------------------------------------------------------------

    private static Way between(List<Copy> from, List<Copy> to) {
        Way way = null;
        for (int i = from.size() - 1; i >= 0; i--) {
            var copy = from.get(i);
            way = way == null ? new Way(copy.size) : enlarged(way, from.get(i + 1).size, copy.size);
            if (copy.size <= SEARCHED && (i == 0 || from.get(i - 1).size > SEARCHED)) search(copy, to.get(i), way);
            refine(copy, to.get(i), way);
        }
        doubt(from.getFirst(), to.getFirst(), way);
        return way;
    }

    /** Takes back what does not explain how the two differ: something came or went there. */
    private static void doubt(Copy from, Copy to, Way way) {
        int size = from.size, all = size * size;
        float[] still = new float[all], moved = new float[all], space = new float[all];
        for (int c = 0; c < from.values.length; c++) {
            for (int p = 0; p < all; p++) {
                float before = to.values[c][p] - from.values[c][p];
                float after = sample(to.values[c], size, p % size + way.x[p], (float) (p / size) + way.y[p]) - from.values[c][p];
                still[p] += before * before;
                moved[p] += after * after;
            }
        }
        blur(still, space, size);
        blur(moved, space, size);
        for (int p = 0; p < all; p++) {
            float trust = Mth.clamp(2 - 2 * moved[p] / (still[p] + 1e-4f), 0, 1);
            way.x[p] *= trust;
            way.y[p] *= trust;
        }
    }

    private static Way enlarged(Way way, int from, int to) {
        var large = new Way(to);
        for (int y = 0; y < to; y++) {
            for (int x = 0; x < to; x++) {
                large.x[y * to + x] = 2 * sample(way.x, from, x / 2f - 0.25f, y / 2f - 0.25f);
                large.y[y * to + x] = 2 * sample(way.y, from, x / 2f - 0.25f, y / 2f - 0.25f);
            }
        }
        return large;
    }

    /** Moves each pixel on by whole ones to where what is around it fits best. */
    private static void search(Copy from, Copy to, Way way) {
        int size = from.size, all = size * size;
        float[] cost = new float[all], space = new float[all], least = new float[all], here = new float[all];
        var best = new Way(size);
        Arrays.fill(least, Float.MAX_VALUE);
        for (int dy = -REACH; dy <= REACH; dy++) {
            for (int dx = -REACH; dx <= REACH; dx++) {
                for (int y = 0; y < size; y++) {
                    for (int x = 0; x < size; x++) {
                        int p = y * size + x;
                        cost[p] = 0;
                        for (int c = 0; c < from.values.length; c++) {
                            float differs = sample(to.values[c], size, x + way.x[p] + dx, y + way.y[p] + dy) - from.values[c][p];
                            cost[p] += differs * differs;
                        }
                    }
                }
                blur(cost, space, size);
                if (dx == 0 && dy == 0) System.arraycopy(cost, 0, here, 0, all);
                // of two that fit alike, the shorter one
                float detour = CALM * (dx * dx + dy * dy);
                for (int p = 0; p < all; p++) {
                    if (cost[p] + detour >= least[p]) continue;
                    least[p] = cost[p] + detour;
                    best.x[p] = dx;
                    best.y[p] = dy;
                }
            }
        }
        for (int p = 0; p < all; p++) {
            if (least[p] > here[p] * CLEARLY) continue;
            way.x[p] += best.x[p];
            way.y[p] += best.y[p];
        }
    }

    /** Lucas and Kanade: for the pixels around each one, the way that makes up best for how they differ. */
    private static void refine(Copy from, Copy to, Way way) {
        int size = from.size, all = size * size, channels = from.values.length;
        var slopes = new Way[channels];
        float[] xx = new float[all], xy = new float[all], yy = new float[all], xt = new float[all], yt = new float[all], space = new float[all];
        for (int c = 0; c < channels; c++) {
            slopes[c] = new Way(size);
            var values = from.values[c];
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int p = y * size + x;
                    float dx = (values[y * size + Math.min(x + 1, size - 1)] - values[y * size + Math.max(x - 1, 0)]) / 2;
                    float dy = (values[Math.min(y + 1, size - 1) * size + x] - values[Math.max(y - 1, 0) * size + x]) / 2;
                    slopes[c].x[p] = dx;
                    slopes[c].y[p] = dy;
                    xx[p] += dx * dx;
                    xy[p] += dx * dy;
                    yy[p] += dy * dy;
                }
            }
        }
        for (var each : new float[][]{xx, xy, yy}) blur(each, space, size);
        var trust = new float[all];
        var around = new float[all];
        for (int p = 0; p < all; p++) around[p] = trust[p] = xx[p] + yy[p];
        blur(around, space, size);
        float farthest = size * FARTHEST;
        for (int round = 0; round < ROUNDS; round++) {
            Arrays.fill(xt, 0);
            Arrays.fill(yt, 0);
            for (int c = 0; c < channels; c++) {
                for (int y = 0; y < size; y++) {
                    for (int x = 0; x < size; x++) {
                        int p = y * size + x;
                        float differs = sample(to.values[c], size, x + way.x[p], y + way.y[p]) - from.values[c][p];
                        xt[p] += slopes[c].x[p] * differs;
                        yt[p] += slopes[c].y[p] * differs;
                    }
                }
            }
            blur(xt, space, size);
            blur(yt, space, size);
            for (int p = 0; p < all; p++) {
                float a = xx[p] + CALM, b = xy[p], d = yy[p] + CALM, whole = a * d - b * b;
                float x = way.x[p] - Mth.clamp((d * xt[p] - b * yt[p]) / whole, -1.5f, 1.5f);
                float y = way.y[p] - Mth.clamp((a * yt[p] - b * xt[p]) / whole, -1.5f, 1.5f);
                way.x[p] = Mth.clamp(x, -farthest, farthest) * trust[p];
                way.y[p] = Mth.clamp(y, -farthest, farthest) * trust[p];
            }
            // where there is nothing to go by, it goes with what is next to it
            blur(way.x, space, size);
            blur(way.y, space, size);
            for (int p = 0; p < all; p++) {
                way.x[p] /= around[p] + 1e-9f;
                way.y[p] /= around[p] + 1e-9f;
            }
        }
    }

    /** The average of what is around, twice; nothing is beyond the edges. */
    private static void blur(float[] values, float[] space, int size) {
        for (int round = 0; round < 2; round++) {
            along(values, space, size, 1, size);
            along(space, values, size, size, 1);
        }
    }

    private static void along(float[] from, float[] to, int size, int step, int line) {
        for (int i = 0; i < size; i++) {
            int start = i * line;
            float sum = 0;
            for (int at = 0; at < Math.min(WINDOW, size); at++) sum += from[start + at * step];
            for (int at = 0; at < size; at++) {
                if (at + WINDOW < size) sum += from[start + (at + WINDOW) * step];
                to[start + at * step] = sum / (2 * WINDOW + 1);
                if (at - WINDOW >= 0) sum -= from[start + (at - WINDOW) * step];
            }
        }
    }

    private static float sample(float[] values, int size, float x, float y) {
        x = Mth.clamp(x, 0, size - 1);
        y = Mth.clamp(y, 0, size - 1);
        int left = Math.min((int) x, size - 2), top = Math.min((int) y, size - 2);
        float right = x - left, below = y - top;
        int p = top * size + left;
        return (values[p] * (1 - right) + values[p + 1] * right) * (1 - below) + (values[p + size] * (1 - right) + values[p + size + 1] * right) * below;
    }
}
