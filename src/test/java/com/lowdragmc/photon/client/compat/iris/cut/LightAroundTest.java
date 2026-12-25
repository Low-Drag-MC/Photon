package com.lowdragmc.photon.client.compat.iris.cut;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static com.lowdragmc.photon.client.compat.iris.cut.LightAround.HEIGHT;
import static com.lowdragmc.photon.client.compat.iris.cut.LightAround.WIDTH;
import static org.junit.jupiter.api.Assertions.assertEquals;

class LightAroundTest {

    @Test
    void aMeanIsOfWhatThereIsOfThePicture() {
        float[] light = new float[WIDTH * HEIGHT];
        var random = new Random(7);
        for (int i = 0; i < light.length; i++) light[i] = random.nextFloat();
        var around = new LightAround(light);
        for (int reach : new int[]{0, 1, 4, 16, 40}) {
            for (int[] at : new int[][]{{0, 0}, {WIDTH - 1, HEIGHT - 1}, {5, 9}}) {
                double sum = 0;
                int count = 0;
                for (int y = Math.max(0, at[1] - reach); y <= Math.min(HEIGHT - 1, at[1] + reach); y++) {
                    for (int x = Math.max(0, at[0] - reach); x <= Math.min(WIDTH - 1, at[0] + reach); x++) {
                        sum += light[y * WIDTH + x];
                        count++;
                    }
                }
                assertEquals(sum / count, around.mean(at[0], at[1], reach), 1e-5);
            }
        }
    }

    @Test
    void aLampLightsUpWhatIsNearMoreThanWhatIsFar() {
        float[] light = new float[WIDTH * HEIGHT];
        light[9 * WIDTH + 4] = 1000;
        var around = new LightAround(light);
        float last = Float.POSITIVE_INFINITY;
        for (int x : new int[]{4, 7, 12, 25}) {
            float here = around.bloom(x, 9);
            assertEquals(true, here < last, "at " + x);
            last = here;
        }
        assertEquals(0, new LightAround(new float[WIDTH * HEIGHT]).bloom(3, 3));
    }
}
