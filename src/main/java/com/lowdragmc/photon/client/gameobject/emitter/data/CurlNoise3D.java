package com.lowdragmc.photon.client.gameobject.emitter.data;

import org.joml.Vector3f;

/**
 * Allocation-free, thread-safe analytical Perlin curl noise (multi-octave fBM), the curl of three potentials
 * evaluated with their exact gradients, so every quality is divergence-free. Like Unity, the qualities differ in
 * what each potential depends on: 3D noise of the point, 2D noise of two axes, or 1D noise of one axis, so even the
 * cheapest field still varies along every axis.
 */
public final class CurlNoise3D {

    private static final int[] PERM = new int[512];
    private static final int[] PERM_MOD12 = new int[512];

    private static final double[][] GRAD3 = {
            {1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0},
            {1, 0, 1}, {-1, 0, 1}, {1, 0, -1}, {-1, 0, -1},
            {0, 1, 1}, {0, -1, 1}, {0, 1, -1}, {0, -1, -1}
    };

    private static final double OFF1_X = 31.4159265;
    private static final double OFF1_Y = -47.8539816;
    private static final double OFF1_Z = 12.7932385;
    private static final double OFF2_X = -23.1912047;
    private static final double OFF2_Y = 17.5371923;
    private static final double OFF2_Z = -38.6294171;

    static {
        int[] p = {
                151, 160, 137, 91, 90, 15, 131, 13, 201, 95, 96, 53, 194, 233, 7, 225,
                140, 36, 103, 30, 69, 142, 8, 99, 37, 240, 21, 10, 23, 190, 6, 148,
                247, 120, 234, 75, 0, 26, 197, 62, 94, 252, 219, 203, 117, 35, 11, 32,
                57, 177, 33, 88, 237, 149, 56, 87, 174, 20, 125, 136, 171, 168, 68, 175,
                74, 165, 71, 134, 139, 48, 27, 166, 77, 146, 158, 231, 83, 111, 229, 122,
                60, 211, 133, 230, 220, 105, 92, 41, 55, 46, 245, 40, 244, 102, 143, 54,
                65, 25, 63, 161, 1, 216, 80, 73, 209, 76, 132, 187, 208, 89, 18, 169,
                200, 196, 135, 130, 116, 188, 159, 86, 164, 100, 109, 198, 173, 186, 3, 64,
                52, 217, 226, 250, 124, 123, 5, 202, 38, 147, 118, 126, 255, 82, 85, 212,
                207, 206, 59, 227, 47, 16, 58, 17, 182, 189, 28, 42, 223, 183, 170, 213,
                119, 248, 152, 2, 44, 154, 163, 70, 221, 153, 101, 155, 167, 43, 172, 9,
                129, 22, 39, 253, 19, 98, 108, 110, 79, 113, 224, 232, 178, 185, 112, 104,
                218, 246, 97, 228, 251, 34, 242, 193, 238, 210, 144, 12, 191, 179, 162, 241,
                81, 51, 145, 235, 249, 14, 239, 107, 49, 192, 214, 31, 181, 199, 106, 157,
                184, 84, 204, 176, 115, 121, 50, 45, 127, 4, 150, 254, 138, 236, 205, 93,
                222, 114, 67, 29, 24, 72, 243, 141, 128, 195, 78, 66, 215, 61, 156, 180
        };
        for (int i = 0; i < 512; i++) {
            PERM[i] = p[i & 255];
            PERM_MOD12[i] = PERM[i] % 12;
        }
    }

    private static final ThreadLocal<double[]> SCRATCH = ThreadLocal.withInitial(() -> new double[4]);

    private CurlNoise3D() {
    }

    /**
     * Evaluate multi-octave analytical curl field at spatial coordinate {@code (x, y, z)} and write
     * the normalized result (roughly in {@code [-1, 1]}) into {@code out}. Damping is not applied here: Unity remaps
     * this signal first and scales by {@link #frequencyGain} after.
     */
    public static Vector3f sample(NoiseSetting.Quality quality, double x, double y, double z,
                                  float frequency, int octaves, float octaveMultiplier, float octaveScale,
                                  Vector3f out) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            return out.zero();
        }
        double baseFreq = effectiveFrequency(frequency);
        int clampedOctaves = Math.clamp(octaves, 1, 4);
        double mult = Double.isFinite(octaveMultiplier) ? Math.clamp(octaveMultiplier, 0.0, 1.0) : 0.5;
        double scale = Double.isFinite(octaveScale) ? Math.clamp(octaveScale, 1.0, 4.0) : 2.0;

        double[] g = SCRATCH.get();
        double sumX = 0.0, sumY = 0.0, sumZ = 0.0;
        double weight = 1.0;
        double totalWeight = 0.0;
        double freq = baseFreq;

        for (int oct = 0; oct < clampedOctaves && weight > 1e-6; oct++) {
            double sx = x * freq;
            double sy = y * freq;
            double sz = z * freq;
            switch (quality) {
                case Noise1D -> sample1DOctave(sx, sy, sz, out, g);
                case Noise2D -> sample2DOctave(sx, sy, sz, out, g);
                case Noise3D -> sample3DOctave(sx, sy, sz, out, g);
            }
            sumX += out.x * weight;
            sumY += out.y * weight;
            sumZ += out.z * weight;
            totalWeight += weight;
            weight *= mult;
            freq *= scale;
        }

        double invWeight = totalWeight > 0.0 ? 1.0 / totalWeight : 0.0;
        return out.set((float) (sumX * invWeight), (float) (sumY * invWeight), (float) (sumZ * invWeight));
    }

    /**
     * What Unity multiplies the (remapped) field by: 1 with damping, else the frequency, since each octave is
     * differentiated in its own scaled coordinates and the true spatial derivative grows with the frequency.
     */
    public static float frequencyGain(boolean damping, float frequency) {
        return damping ? 1f : (float) effectiveFrequency(frequency);
    }

    private static double effectiveFrequency(float frequency) {
        return Math.max(0.0001, Math.abs(Float.isFinite(frequency) ? frequency : 1f));
    }

    public static void sample3DOctave(double x, double y, double z, Vector3f out) {
        sample3DOctave(x, y, z, out, new double[4]);
    }

    /** Potentials {@code N(p)}, {@code N(p + OFF1)}, {@code N(p + OFF2)}. */
    static void sample3DOctave(double x, double y, double z, Vector3f out, double[] g) {
        evalGrad3D(x, y, z, g);
        double d0y = g[1], d0z = g[2];
        evalGrad3D(x + OFF1_X, y + OFF1_Y, z + OFF1_Z, g);
        double d1x = g[0], d1z = g[2];
        evalGrad3D(x + OFF2_X, y + OFF2_Y, z + OFF2_Z, g);
        double d2x = g[0], d2y = g[1];
        curl(d0y, d0z, d1x, d1z, d2x, d2y, out);
    }

    public static void sample2DOctave(double x, double y, double z, Vector3f out) {
        sample2DOctave(x, y, z, out, new double[4]);
    }

    /** Potentials {@code N(y, z)}, {@code N(z, x)}, {@code N(x, y)}: each axis of the field depends on all three. */
    static void sample2DOctave(double x, double y, double z, Vector3f out, double[] g) {
        evalGrad2D(y, z, g);
        double d0y = g[0], d0z = g[1];
        evalGrad2D(z + OFF1_Z, x + OFF1_X, g);
        double d1z = g[0], d1x = g[1];
        evalGrad2D(x + OFF2_X, y + OFF2_Y, g);
        double d2x = g[0], d2y = g[1];
        curl(d0y, d0z, d1x, d1z, d2x, d2y, out);
    }

    public static void sample1DOctave(double x, double y, double z, Vector3f out) {
        sample1DOctave(x, y, z, out, new double[4]);
    }

    /** Potentials {@code N(y)}, {@code N(z)}, {@code N(x)}: the field's x varies along z, y along x, z along y. */
    static void sample1DOctave(double x, double y, double z, Vector3f out, double[] g) {
        evalGrad1D(y, g);
        double d0y = g[0];
        evalGrad1D(z + OFF1_Z, g);
        double d1z = g[0];
        evalGrad1D(x + OFF2_X, g);
        double d2x = g[0];
        curl(d0y, 0, 0, d1z, d2x, 0, out);
    }

    /** Half the curl of the potentials, so the amplitude stays near [-1, 1]. */
    private static void curl(double d0y, double d0z, double d1x, double d1z, double d2x, double d2y, Vector3f out) {
        out.set((float) (0.5 * (d2y - d1z)), (float) (0.5 * (d0z - d2x)), (float) (0.5 * (d1x - d0y)));
    }

    /**
     * Evaluates improved 3D Perlin noise and its exact analytical gradient at {@code (x, y, z)}.
     * Writes {@code [df/dx, df/dy, df/dz, f]} into {@code out}.
     */
    static void evalGrad3D(double x, double y, double z, double[] out) {
        double xi = Math.floor(x);
        double yi = Math.floor(y);
        double zi = Math.floor(z);
        double xf = x - xi;
        double yf = y - yi;
        double zf = z - zi;
        int X = wrap256(xi);
        int Y = wrap256(yi);
        int Z = wrap256(zi);

        double u = fade(xf), v = fade(yf), w = fade(zf);
        double du = fadeDeriv(xf), dv = fadeDeriv(yf), dw = fadeDeriv(zf);

        int a = PERM[X] + Y;
        int aa = PERM[a] + Z;
        int ab = PERM[a + 1] + Z;
        int b = PERM[X + 1] + Y;
        int ba = PERM[b] + Z;
        int bb = PERM[b + 1] + Z;

        double[] g000 = GRAD3[PERM_MOD12[aa]];
        double[] g100 = GRAD3[PERM_MOD12[ba]];
        double[] g010 = GRAD3[PERM_MOD12[ab]];
        double[] g110 = GRAD3[PERM_MOD12[bb]];
        double[] g001 = GRAD3[PERM_MOD12[aa + 1]];
        double[] g101 = GRAD3[PERM_MOD12[ba + 1]];
        double[] g011 = GRAD3[PERM_MOD12[ab + 1]];
        double[] g111 = GRAD3[PERM_MOD12[bb + 1]];

        double xf1 = xf - 1.0, yf1 = yf - 1.0, zf1 = zf - 1.0;

        double n000 = g000[0] * xf + g000[1] * yf + g000[2] * zf;
        double n100 = g100[0] * xf1 + g100[1] * yf + g100[2] * zf;
        double n010 = g010[0] * xf + g010[1] * yf1 + g010[2] * zf;
        double n110 = g110[0] * xf1 + g110[1] * yf1 + g110[2] * zf;
        double n001 = g001[0] * xf + g001[1] * yf + g001[2] * zf1;
        double n101 = g101[0] * xf1 + g101[1] * yf + g101[2] * zf1;
        double n011 = g011[0] * xf + g011[1] * yf1 + g011[2] * zf1;
        double n111 = g111[0] * xf1 + g111[1] * yf1 + g111[2] * zf1;

        double x00 = n000 + u * (n100 - n000);
        double x10 = n010 + u * (n110 - n010);
        double x01 = n001 + u * (n101 - n001);
        double x11 = n011 + u * (n111 - n011);
        double y0 = x00 + v * (x10 - x00);
        double y1 = x01 + v * (x11 - x01);
        double val = y0 + w * (y1 - y0);

        double gx00 = g000[0] + u * (g100[0] - g000[0]);
        double gx10 = g010[0] + u * (g110[0] - g010[0]);
        double gx01 = g001[0] + u * (g101[0] - g001[0]);
        double gx11 = g011[0] + u * (g111[0] - g011[0]);
        double gx = (gx00 + v * (gx10 - gx00)) + w * ((gx01 + v * (gx11 - gx01)) - (gx00 + v * (gx10 - gx00)));

        double gy00 = g000[1] + u * (g100[1] - g000[1]);
        double gy10 = g010[1] + u * (g110[1] - g010[1]);
        double gy01 = g001[1] + u * (g101[1] - g001[1]);
        double gy11 = g011[1] + u * (g111[1] - g011[1]);
        double gy = (gy00 + v * (gy10 - gy00)) + w * ((gy01 + v * (gy11 - gy01)) - (gy00 + v * (gy10 - gy00)));

        double gz00 = g000[2] + u * (g100[2] - g000[2]);
        double gz10 = g010[2] + u * (g110[2] - g010[2]);
        double gz01 = g001[2] + u * (g101[2] - g001[2]);
        double gz11 = g011[2] + u * (g111[2] - g011[2]);
        double gz = (gz00 + v * (gz10 - gz00)) + w * ((gz01 + v * (gz11 - gz01)) - (gz00 + v * (gz10 - gz00)));

        double dnx0 = (n100 - n000) + v * ((n110 - n010) - (n100 - n000));
        double dnx1 = (n101 - n001) + v * ((n111 - n011) - (n101 - n001));
        double dfdx = gx + du * (dnx0 + w * (dnx1 - dnx0));
        double dfdy = gy + dv * ((x10 - x00) + w * ((x11 - x01) - (x10 - x00)));
        double dfdz = gz + dw * (y1 - y0);

        out[0] = dfdx;
        out[1] = dfdy;
        out[2] = dfdz;
        out[3] = val;
    }

    /** The 3D noise on the plane z = 0 and its exact analytical gradient {@code [df/dx, df/dy, 0, f]}. */
    static void evalGrad2D(double x, double y, double[] out) {
        double xi = Math.floor(x);
        double yi = Math.floor(y);
        double xf = x - xi;
        double yf = y - yi;
        int X = wrap256(xi);
        int Y = wrap256(yi);

        double u = fade(xf), v = fade(yf);
        double du = fadeDeriv(xf), dv = fadeDeriv(yf);

        int a = PERM[X] + Y;
        int b = PERM[X + 1] + Y;

        double[] g00 = GRAD3[PERM_MOD12[PERM[a]]];
        double[] g10 = GRAD3[PERM_MOD12[PERM[b]]];
        double[] g01 = GRAD3[PERM_MOD12[PERM[a + 1]]];
        double[] g11 = GRAD3[PERM_MOD12[PERM[b + 1]]];

        double xf1 = xf - 1.0, yf1 = yf - 1.0;
        double n00 = g00[0] * xf + g00[1] * yf;
        double n10 = g10[0] * xf1 + g10[1] * yf;
        double n01 = g01[0] * xf + g01[1] * yf1;
        double n11 = g11[0] * xf1 + g11[1] * yf1;

        double x0 = n00 + u * (n10 - n00);
        double x1 = n01 + u * (n11 - n01);
        double val = x0 + v * (x1 - x0);

        double gx0 = g00[0] + u * (g10[0] - g00[0]);
        double gx1 = g01[0] + u * (g11[0] - g01[0]);
        double gy0 = g00[1] + u * (g10[1] - g00[1]);
        double gy1 = g01[1] + u * (g11[1] - g01[1]);

        out[0] = (gx0 + v * (gx1 - gx0)) + du * ((n10 - n00) + v * ((n11 - n01) - (n10 - n00)));
        out[1] = (gy0 + v * (gy1 - gy0)) + dv * (x1 - x0);
        out[2] = 0.0;
        out[3] = val;
    }

    /**
     * The 3D noise on the line y = z = 0 and its exact analytical derivative {@code [df/dx, 0, 0, f]}. Sharing the
     * 3D hash and gradients (a third of them flat along the line) keeps the 1D amplitude close to the 2D and 3D one.
     */
    static void evalGrad1D(double x, double[] out) {
        double xi = Math.floor(x);
        double xf = x - xi;
        int X = wrap256(xi);

        double u = fade(xf);
        double du = fadeDeriv(xf);

        double g0 = GRAD3[PERM_MOD12[PERM[PERM[X]]]][0];
        double g1 = GRAD3[PERM_MOD12[PERM[PERM[X + 1]]]][0];
        double n0 = g0 * xf;
        double n1 = g1 * (xf - 1.0);

        out[0] = (g0 + u * (g1 - g0)) + du * (n1 - n0);
        out[1] = 0.0;
        out[2] = 0.0;
        out[3] = n0 + u * (n1 - n0);
    }

    // Wrap lattice index mod 256 in double so large world coords * high freq never overflow int.
    private static int wrap256(double floored) {
        return ((int) (floored - Math.floor(floored * (1.0 / 256.0)) * 256.0)) & 255;
    }

    private static double fade(double t) {
        return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
    }

    private static double fadeDeriv(double t) {
        return 30.0 * t * t * (t * (t - 2.0) + 1.0);
    }
}
