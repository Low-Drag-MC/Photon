package com.lowdragmc.photon.client.bake;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MotionVectorsTest {
    private static final int SIZE = 96, PICTURES = 6;

    /** A lump of soft balls. It moves, turns and grows; {@code time} counts in pictures. */
    private static float[] lump(float time, float dx, float dy, float turn, float grow) {
        var random = new Random(5);
        var alphas = new float[SIZE * SIZE];
        float cos = (float) Math.cos(turn * time), sin = (float) Math.sin(turn * time), large = 1 + grow * time;
        for (int i = 0; i < 40; i++) {
            float x = random.nextFloat() - 0.5f, y = random.nextFloat() - 0.5f, radius = (0.03f + random.nextFloat() * 0.05f) * SIZE * large;
            float cx = (0.4f + dx * time + 0.4f * large * (cos * x - sin * y)) * SIZE, cy = (0.4f + dy * time + 0.4f * large * (sin * x + cos * y)) * SIZE;
            float strength = 0.2f + random.nextFloat() * 0.5f;
            for (int row = 0; row < SIZE; row++) {
                for (int column = 0; column < SIZE; column++) {
                    double away = (Math.pow(column + 0.5 - cx, 2) + Math.pow(row + 0.5 - cy, 2)) / (radius * radius);
                    int at = (SIZE - 1 - row) * SIZE + column;
                    alphas[at] += (1 - alphas[at]) * strength * (float) Math.exp(-away);
                }
            }
        }
        return alphas;
    }

    private static float[] white() {
        var colors = new float[SIZE * SIZE * 3];
        Arrays.fill(colors, 1);
        return colors;
    }

    private static MotionVectors solve(float dx, float dy, float turn, float grow) {
        var vectors = new MotionVectors(3, 2, SIZE);
        for (int i = 0; i < PICTURES; i++) vectors.add(white(), lump(i, dx, dy, turn, grow), SIZE);
        vectors.solve();
        return vectors;
    }

    @Test
    void findsAWay() {
        for (float[] way : new float[][]{{0.01f, 0}, {0.03f, 0.02f}, {-0.05f, 0.04f}, {0.004f, -0.003f}}) {
            var vectors = solve(way[0], way[1], 0, 0);
            for (int i = 0; i < PICTURES; i++) {
                var found = vectors.at(i, 0.4f + way[0] * i, 0.4f + way[1] * i);
                assertEquals(way[0], found[0], 0.004f, "x of " + i);
                assertEquals(way[1], found[1], 0.004f, "y of " + i);
            }
            assertTrue(vectors.getStrength() >= Math.max(Math.abs(way[0]), Math.abs(way[1])) - 1e-3f);
            assertTrue(vectors.getStrength() < 0.12f, "nothing far off: " + vectors.getStrength());
        }
    }

    /** Small ones in a column that is always there: seen from afar, it stands still. */
    @Test
    void followsDots() {
        var vectors = new MotionVectors(3, 2, SIZE);
        for (int i = 0; i < PICTURES; i++) {
            var random = new Random(3);
            var alphas = new float[SIZE * SIZE];
            for (int dot = 0; dot < 80; dot++) {
                float cx = (0.35f + random.nextFloat() * 0.3f) * SIZE, cy = (0.9f - (random.nextFloat() + 0.05f * i) % 1 * 0.8f) * SIZE;
                for (int row = 0; row < SIZE; row++) {
                    for (int column = 0; column < SIZE; column++) {
                        int at = (SIZE - 1 - row) * SIZE + column;
                        alphas[at] = Math.max(alphas[at], (float) Math.exp(-(Math.pow(column + 0.5 - cx, 2) + Math.pow(row + 0.5 - cy, 2)) / 5));
                    }
                }
            }
            vectors.add(white(), alphas, SIZE);
        }
        vectors.solve();
        for (int i = 0; i < PICTURES; i++) {
            float sum = 0;
            for (int y = 3; y < 7; y++) sum += vectors.at(i, 0.5f, y / 10f)[1] / 4;
            assertEquals(-0.04f, sum, 0.008f, "in " + i);
        }
    }

    @Test
    void standsStill() {
        var vectors = solve(0, 0, 0, 0);
        assertEquals(0.001f, vectors.getStrength(), 1e-6f);
    }

    /** What a material makes of two pictures half way between them, against what is really there then. */
    @Test
    void blendsWithoutShowingBoth() {
        for (float[] move : new float[][]{{0.04f, 0.02f, 0, 0}, {0, 0, 0.15f, 0}, {0.01f, 0.01f, 0.05f, 0.08f}}) {
            var vectors = solve(move[0], move[1], move[2], move[3]);
            double pushed = 0, faded = 0;
            for (int i = 1; i + 2 < PICTURES; i++) {
                float[] a = lump(i, move[0], move[1], move[2], move[3]), b = lump(i + 1, move[0], move[1], move[2], move[3]);
                float[] middle = lump(i + 0.5f, move[0], move[1], move[2], move[3]);
                for (int row = 0; row < SIZE; row++) {
                    for (int column = 0; column < SIZE; column++) {
                        float x = (column + 0.5f) / SIZE, y = (row + 0.5f) / SIZE, truth = read(middle, x, y);
                        float[] on = vectors.at(i, x, y), back = vectors.at(i + 1, x, y);
                        pushed += Math.abs((read(a, x - on[0] / 2, y - on[1] / 2) + read(b, x + back[0] / 2, y + back[1] / 2)) / 2 - truth);
                        faded += Math.abs((read(a, x, y) + read(b, x, y)) / 2 - truth);
                    }
                }
            }
            assertTrue(pushed < faded * 0.4, pushed + " instead of " + faded);
        }
    }

    private static float read(float[] values, float x, float y) {
        float column = Math.clamp(x * SIZE - 0.5f, 0, SIZE - 1.001f), row = Math.clamp(y * SIZE - 0.5f, 0, SIZE - 1.001f);
        int left = (int) column, top = (int) row;
        float right = column - left, below = row - top;
        return (at(values, left, top) * (1 - right) + at(values, left + 1, top) * right) * (1 - below)
                + (at(values, left, top + 1) * (1 - right) + at(values, left + 1, top + 1) * right) * below;
    }

    private static float at(float[] values, int column, int row) {
        return values[(SIZE - 1 - Math.min(row, SIZE - 1)) * SIZE + Math.min(column, SIZE - 1)];
    }
}
