package com.lowdragmc.photon.client.gameobject.particle.aratrail;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class AraTrailSmoothingTest {

    private static float polynomial(float p0, float p1, float p2, float p3, float t) {
        float t2 = t * t;
        return 0.5f * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t2 * t);
    }

    @Test
    void equalPointsSmoothToExactlyThemselves() {
        var random = new Random(3);
        for (int k = 0; k < 256; k++) {
            float value = k / 255f;
            for (int smoothness = 1; smoothness <= 16; smoothness++) {
                float step = 1f / smoothness;
                for (int j = 0; j < smoothness; j++) {
                    float t = j * step;
                    assertEquals(value, AraTrailParticle.Point.catmullRom(value, value, value, value, t),
                            "colour " + k + " at " + j + "/" + smoothness);
                }
            }
            for (int i = 0; i < 64; i++) {
                float t = random.nextFloat();
                assertEquals(value, AraTrailParticle.Point.catmullRom(value, value, value, value, t), "colour " + k + " at " + t);
            }
        }
        float far = 3.0e7f + 0.5f;
        assertEquals(far, AraTrailParticle.Point.catmullRom(far, far, far, far, 0.75f), "a far coordinate held still");
    }

    @Test
    void theCurveIsTheSameCatmullRom() {
        var random = new Random(11);
        for (int i = 0; i < 200_000; i++) {
            float p0 = random.nextFloat() * 20 - 10, p1 = random.nextFloat() * 20 - 10;
            float p2 = random.nextFloat() * 20 - 10, p3 = random.nextFloat() * 20 - 10;
            float t = random.nextFloat();
            float expected = polynomial(p0, p1, p2, p3, t);
            assertEquals(expected, AraTrailParticle.Point.catmullRom(p0, p1, p2, p3, t), 1e-4f, "at " + t);
        }
        assertEquals(2f, AraTrailParticle.Point.catmullRom(1, 2, 3, 4, 0f), "passes through p1");
        assertEquals(3f, AraTrailParticle.Point.catmullRom(1, 2, 3, 4, 1f), 1e-6f, "reaches p2");
    }
}
