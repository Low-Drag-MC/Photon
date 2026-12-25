package com.lowdragmc.photon.client.compat.iris.cut;

import org.junit.jupiter.api.Test;

import java.util.function.LongPredicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReadmissionTest {
    private final Readmission readmission = new Readmission();

    /** How often it goes in within five minutes of looks, where it has to go again at the next one. */
    private int timesIn(LongPredicate isWell) {
        int times = 0;
        boolean in = false;
        for (long now = 100_000; now < 400_000; now += 48) {
            if (in) {
                readmission.hadToGo(now);
                in = false;
            } else if (readmission.mayGoIn(isWell.test(now), now)) {
                readmission.wentIn(now);
                in = true;
                times++;
            }
        }
        return times;
    }

    @Test
    void whatIsNewDoesNotWait() {
        assertFalse(readmission.mayGoIn(false, 100_000));
        assertTrue(readmission.mayGoIn(true, 100_048));
    }

    @Test
    void waitsForASecondOfNothingWrongOnceItHadToGo() {
        readmission.wentIn(100_000);
        readmission.hadToGo(110_000);
        assertFalse(readmission.mayGoIn(true, 110_900));
        assertFalse(readmission.mayGoIn(false, 110_950));
        assertFalse(readmission.mayGoIn(true, 111_900));
        assertTrue(readmission.mayGoIn(true, 111_950));
    }

    @Test
    void whatWouldComeAndGoDoesSoLessAndLess() {
        int times = timesIn(now -> true);
        assertTrue(times <= 35, "went in " + times + " times");
    }

    @Test
    void staysOutWhereEveryFewLooksFindSomethingWrong() {
        assertEquals(1, timesIn(now -> now % 768 >= 48));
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
        assertTrue(readmission.mayGoIn(true, now + 7_000));
        readmission.wentIn(now + 7_000);
        readmission.hadToGo(now + 7_100);
        assertFalse(readmission.mayGoIn(true, now + 9_000));
        assertTrue(readmission.mayGoIn(true, now + 9_100));
    }
}
