package com.lowdragmc.photon.client.compat.iris.cut;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReadmissionTest {
    private final Readmission readmission = new Readmission();

    @Test
    void goesInRightAwayAfterItWasInForLong() {
        assertTrue(readmission.mayGoIn(100_000));
        readmission.wentIn(100_000);
        readmission.hadToGo(110_000);
        assertTrue(readmission.mayGoIn(110_000));
    }

    @Test
    void whatWouldComeAndGoDoesSoLessAndLess() {
        int times = 0;
        boolean in = false;
        for (long now = 100_000; now < 400_000; now += 16) {
            if (in) {
                readmission.hadToGo(now);
                in = false;
            } else if (readmission.mayGoIn(now)) {
                readmission.wentIn(now);
                in = true;
                times++;
            }
        }
        assertTrue(times <= 35, "went in " + times + " times");
    }

    @Test
    void waitsNoLongerOnceItStayed() {
        long now = 100_000;
        for (int i = 0; i < 5; i++) {
            readmission.wentIn(now);
            readmission.hadToGo(now + 100);
            now += 40_000;
        }
        readmission.wentIn(now);
        readmission.hadToGo(now + 6_000);
        assertTrue(readmission.mayGoIn(now + 6_000));
        readmission.wentIn(now + 6_000);
        readmission.hadToGo(now + 6_100);
        assertFalse(readmission.mayGoIn(now + 6_200));
        assertTrue(readmission.mayGoIn(now + 7_200));
    }
}
