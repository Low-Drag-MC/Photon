package com.lowdragmc.photon.client.gameobject.emitter.data;

/**
 * The noise of the pre-V7 noise module, bit for bit as Photon shipped it on LDLib2 2.2.45. That PerlinNoise offset x
 * by the seed twice and z not at all; LDLib2 2.2.48.1 fixed it, which would have changed every old effect. Only the
 * samples the module takes are offered: one value on x, on x and y, or on all three axes, the others 0.
 */
public final class LegacyPerlinNoise {
    private static final int[] P = new int[512];
    private static final double SIZE = 35;
    // grad(h, x, y, z) = ±u ± v, with u and v picked by 0/1 weights instead of branches: a fraction is never -0, so
    // x * 1 + y * 0 is exactly x and the sum matches the original to the bit
    private static final double[] UX = new double[16], UY = new double[16];
    private static final double[] VX = new double[16], VY = new double[16], VZ = new double[16];
    private static final double[] SU = new double[16], SV = new double[16];

    static {
        int[] permutation = {151, 160, 137, 91, 90, 15, 131, 13, 201,
                95, 96, 53, 194, 233, 7, 225, 140, 36, 103, 30, 69, 142, 8, 99,
                37, 240, 21, 10, 23, 190, 6, 148, 247, 120, 234, 75, 0, 26,
                197, 62, 94, 252, 219, 203, 117, 35, 11, 32, 57, 177, 33, 88,
                237, 149, 56, 87, 174, 20, 125, 136, 171, 168, 68, 175, 74,
                165, 71, 134, 139, 48, 27, 166, 77, 146, 158, 231, 83, 111,
                229, 122, 60, 211, 133, 230, 220, 105, 92, 41, 55, 46, 245, 40,
                244, 102, 143, 54, 65, 25, 63, 161, 1, 216, 80, 73, 209, 76,
                132, 187, 208, 89, 18, 169, 200, 196, 135, 130, 116, 188, 159,
                86, 164, 100, 109, 198, 173, 186, 3, 64, 52, 217, 226, 250,
                124, 123, 5, 202, 38, 147, 118, 126, 255, 82, 85, 212, 207,
                206, 59, 227, 47, 16, 58, 17, 182, 189, 28, 42, 223, 183, 170,
                213, 119, 248, 152, 2, 44, 154, 163, 70, 221, 153, 101, 155,
                167, 43, 172, 9, 129, 22, 39, 253, 19, 98, 108, 110, 79, 113,
                224, 232, 178, 185, 112, 104, 218, 246, 97, 228, 251, 34, 242,
                193, 238, 210, 144, 12, 191, 179, 162, 241, 81, 51, 145, 235,
                249, 14, 239, 107, 49, 192, 214, 31, 181, 199, 106, 157, 184,
                84, 204, 176, 115, 121, 50, 45, 127, 4, 150, 254, 138, 236,
                205, 93, 222, 114, 67, 29, 24, 72, 243, 141, 128, 195, 78, 66,
                215, 61, 156, 180};
        for (int i = 0; i < 256; i++) {
            P[256 + i] = P[i] = permutation[i];
        }
        for (int h = 0; h < 16; h++) {
            boolean uIsX = h < 8;
            int v = h < 4 ? 1 : h == 12 || h == 14 ? 0 : 2;
            UX[h] = uIsX ? 1 : 0;
            UY[h] = uIsX ? 0 : 1;
            VX[h] = v == 0 ? 1 : 0;
            VY[h] = v == 1 ? 1 : 0;
            VZ[h] = v == 2 ? 1 : 0;
            SU[h] = (h & 1) == 0 ? 1 : -1;
            SV[h] = (h & 2) == 0 ? 1 : -1;
        }
    }

    private LegacyPerlinNoise() {
    }

    /**
     * What {@code PerlinNoise.noise(input)}, {@code noise(input, input)} or {@code noise(input, input, input)} gave
     * for {@code dimensions} 1, 2 or 3, with that generator's seed set to {@code seed}.
     */
    public static double noise(int dimensions, double seed, double input) {
        double value = 0.0;
        double size = SIZE;
        while (size >= 1) {
            double s = input / size;
            value += smoothNoise(seed, s, dimensions >= 2 ? s : 0.0, dimensions == 3 ? s : 0.0) * size;
            size /= 2.0;
        }
        return value / SIZE;
    }

    private static double smoothNoise(double seed, double x, double y, double z) {
        x += seed;
        y += seed;
        x += seed;

        double floorX = Math.floor(x), floorY = Math.floor(y), floorZ = Math.floor(z);
        int X = (int) floorX & 255;
        int Y = (int) floorY & 255;
        int Z = (int) floorZ & 255;

        x -= floorX;
        y -= floorY;
        z -= floorZ;

        double u = fade(x);
        double v = fade(y);
        double w = fade(z);

        int A = P[X] + Y;
        int AA = P[A] + Z;
        int AB = P[A + 1] + Z;
        int B = P[X + 1] + Y;
        int BA = P[B] + Z;
        int BB = P[B + 1] + Z;

        double near = lerp(v, lerp(u, grad(P[AA], x, y, z), grad(P[BA], x - 1, y, z)),
                lerp(u, grad(P[AB], x, y - 1, z), grad(P[BB], x - 1, y - 1, z)));
        // z on a lattice plane (always, for one and two dimensions) weights the far layer by exactly 0
        if (w == 0.0 && near != 0.0) return near;
        double far = lerp(v, lerp(u, grad(P[AA + 1], x, y, z - 1), grad(P[BA + 1], x - 1, y, z - 1)),
                lerp(u, grad(P[AB + 1], x, y - 1, z - 1), grad(P[BB + 1], x - 1, y - 1, z - 1)));
        return lerp(w, near, far);
    }

    private static double fade(double t) {
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    private static double lerp(double t, double a, double b) {
        return a + t * (b - a);
    }

    private static double grad(int hash, double x, double y, double z) {
        int h = hash & 15;
        double u = UX[h] * x + UY[h] * y;
        double v = VX[h] * x + VY[h] * y + VZ[h] * z;
        return SU[h] * u + SV[h] * v;
    }
}
