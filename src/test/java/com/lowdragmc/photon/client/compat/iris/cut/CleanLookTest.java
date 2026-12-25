package com.lowdragmc.photon.client.compat.iris.cut;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CleanLookTest {
    private static final Vec3 HERE = new Vec3(100, 64, -300);
    /** Milliseconds between two frames. */
    private static final int FRAME = 16;

    private final CleanLook look = new CleanLook();
    private long now = 1000;

    private static CleanLook.View towards(double degrees) {
        double angle = Math.toRadians(degrees);
        return new CleanLook.View(HERE, new Vector3f((float) Math.sin(angle), 0, (float) Math.cos(angle)));
    }

    /** With light of ours that tells nothing in every frame it may be in, how often it has to stay out. */
    private int looksFor(int millis, boolean isTurning, boolean findsSomething) {
        int looks = 0;
        long until = now + millis;
        for (int frame = 0; now < until; frame++, now += FRAME) {
            var view = towards(isTurning ? frame : 0);
            if (look.isAsked()) {
                assertTrue(look.take(view, 0));
                assertFalse(look.isAsked(), "for longer than a frame");
                assertEquals(findsSomething, look.hasFound(findsSomething ? 3 : 0));
                looks++;
            } else {
                look.ask(view, now);
            }
        }
        return looks;
    }

    @Test
    void whatMovesInTheSameViewIsNoReason() {
        look.take(towards(0), 0);
        assertEquals(0, looksFor(20_000, false, false));
    }

    @Test
    void anotherViewIs() {
        look.take(towards(0), 0);
        look.ask(towards(5), now);
        assertFalse(look.isAsked());
        look.ask(towards(30), now);
        assertTrue(look.isAsked());
    }

    @Test
    void soIsAnotherPlace() {
        look.take(new CleanLook.View(HERE, new Vector3f(0, 0, 1)), 0);
        look.ask(new CleanLook.View(HERE.add(2, 0, 2), new Vector3f(0, 0, 1)), now);
        assertFalse(look.isAsked());
        look.ask(new CleanLook.View(HERE.add(0, -20, 0), new Vector3f(0, 0, 1)), now);
        assertTrue(look.isAsked());
    }

    @Test
    void neverSeenWithoutIsReasonEnough() {
        look.ask(towards(0), now);
        assertTrue(look.isAsked());
    }

    @Test
    void itComesLessOftenTheLessItFinds() {
        look.take(towards(0), 0);
        assertTrue(looksFor(24_000, true, false) <= 6);
        // one that did wait is none the slower once there is something
        now += 8000;
        assertTrue(looksFor(10_000, true, true) >= 9);
    }

    @Test
    void aFrameWithoutLightOfOursByItselfIsNoLook() {
        assertFalse(look.take(towards(0), 0));
        assertFalse(look.hasFound(3));
    }

    @Test
    void nothingStaysOutForWhatWasForgotten() {
        look.ask(towards(0), now);
        look.forget();
        assertFalse(look.isAsked());
        assertFalse(look.take(towards(0), 0));
    }
}
