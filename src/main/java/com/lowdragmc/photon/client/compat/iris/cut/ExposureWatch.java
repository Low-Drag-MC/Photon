package com.lowdragmc.photon.client.compat.iris.cut;

import java.util.ArrayList;
import java.util.List;

/**
 * Tells by what the same greys show as, one look after the other, whether the pack's exposure is on the move. By all of
 * them: on a screen that is far too bright the light ones all show as white, and what moves is only how dark black is.
 */
final class ExposureWatch {
    private static final long WINDOW_MS = 500, LEAST_MS = 150, LONGEST_GAP_MS = 2000;
    /**
     * In 255ths of the brightest there is, per second. A pack that rests stays below 6. One that has just come out of
     * the dark into the light may be at no more than 20, with all of the way still to go.
     */
    private static final float SLOW = 8, FAST = 12;
    private static final float UNKNOWN = Float.POSITIVE_INFINITY;
    /** With more light of ours in the picture its bloom lifts the greys, like an exposure on the move does. */
    private static final float SAME_GLOW = 0.005f;
    /** A light that flickers no more than that leaves the exposure at rest. */
    private static final float STEADY_GLOW = 0.03f;

    private record Look(float[] greys, float glow, long at) {
    }

    /** The first one is the last from before the window, once there is one. */
    private final List<Look> looks = new ArrayList<>();
    /** Of the grey that moved most, over the {@link #span}. */
    private float speed = UNKNOWN;
    /** What the last look was compared over, 0 if there was none to compare it with. */
    private long span;
    private boolean atRest;

    /** @param glow of the light of ours that was in the picture */
    void add(float[] greys, float glow, long now) {
        if (!looks.isEmpty() && now - looks.getLast().at > LONGEST_GAP_MS) forget();
        var same = looks.stream().filter(look -> Math.abs(look.glow - glow) < SAME_GLOW).toList();
        looks.add(new Look(greys, glow, now));
        while (looks.size() > 2 && looks.get(1).at <= now - WINDOW_MS) looks.removeFirst();
        span = same.isEmpty() || now - same.getFirst().at < LEAST_MS ? 0 : now - same.getFirst().at;
        // it may have gone and come back in the meantime
        atRest = span >= WINDOW_MS && looks.stream().allMatch(look -> Math.abs(look.glow - glow) < STEADY_GLOW)
                && same.stream().allMatch(look -> speed(greys, look) < SLOW);
        if (span > 0) speed = speed(greys, same.getFirst());
    }

    /** Over the {@link #span}. */
    private float speed(float[] greys, Look was) {
        float most = 0;
        for (int i = 0; i < greys.length; i++) most = Math.max(most, Math.abs(greys[i] - was.greys[i]));
        return most * 255 * 1000 / span;
    }

    /** From now on they are looked at in another place. What was found out holds until there is something newer. */
    void startOver() {
        looks.clear();
        span = 0;
        atRest = false;
    }

    void forget() {
        startOver();
        speed = UNKNOWN;
    }

    /** Whether it takes more looks before there is something newer. */
    boolean isNew() {
        return span == 0;
    }

    boolean isKnown() {
        return speed != UNKNOWN;
    }

    /** Or it is not known. */
    boolean isMoving() {
        return isMovingBesides(0);
    }

    /** @param byUs how fast it moves on account of us, at the most */
    boolean isMovingBesides(float byUs) {
        return speed > FAST + byUs;
    }

    /** For as long as is looked back, under a steady light of ours. */
    boolean isAtRest() {
        return atRest;
    }

    @Override
    public String toString() {
        return isKnown() ? "moving by %.0f a second".formatted(speed) : "unknown";
    }
}
