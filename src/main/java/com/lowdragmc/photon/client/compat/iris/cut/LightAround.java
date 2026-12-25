package com.lowdragmc.photon.client.compat.iris.cut;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;

/** The light in a small overview of a picture, to be asked for how much of it there is around a place. */
public final class LightAround {
    public static final int WIDTH = 32, HEIGHT = 18;

    /** Of all that is before a column and a row. */
    private final double[] sums = new double[(WIDTH + 1) * (HEIGHT + 1)];

    LightAround(float[] light) {
        for (int y = 0; y < HEIGHT; y++) {
            double row = 0;
            for (int x = 0; x < WIDTH; x++) {
                row += light[y * WIDTH + x];
                sums[at(x + 1, y + 1)] = sums[at(x + 1, y)] + row;
            }
        }
    }

    /** The picture the pack is about to add its bloom to. */
    public static void draw(int picture, HDRTarget report) {
        PicturePlacement.overview(picture, report, 0, WIDTH, HEIGHT, false);
    }

    /** @param pixels the read back report */
    public static LightAround of(float[] pixels) {
        float[] light = new float[WIDTH * HEIGHT];
        for (int i = 0; i < light.length; i++) light[i] = ToneCurve.luma(pixels, i * 4);
        return new LightAround(light);
    }

    /** Of everything up to so many pixels away, each way. */
    float mean(int x, int y, int reach) {
        int left = Math.max(0, x - reach), right = Math.min(WIDTH, x + reach + 1);
        int low = Math.max(0, y - reach), high = Math.min(HEIGHT, y + reach + 1);
        double sum = sums[at(right, high)] - sums[at(left, high)] - sums[at(right, low)] + sums[at(left, low)];
        return (float) Math.max(0, sum / ((right - left) * (high - low)));
    }

    /** What bloom is made of: blurs, each twice as wide as the one before. Not a number that means anything by itself. */
    float bloom(int x, int y) {
        float sum = 0;
        for (int reach = 1; reach < WIDTH; reach *= 2) sum += mean(x, y, reach);
        return sum;
    }

    private static int at(int x, int y) {
        return y * (WIDTH + 1) + x;
    }
}
