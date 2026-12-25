package com.lowdragmc.photon.client.compat.iris.cut;

/**
 * Tells how closely to follow the pack's exposure while there is light of ours in the picture, and keeps that light out
 * for as long as it would come to a wrong one.
 *
 * <p>A picture that sets the exposure itself must not have it divided out again: each would push the other further. So
 * the pack is not followed while there is one, and it keeps the exposure it came to. If that was on the way to another,
 * as after a step out of a cave, it would never get there: such light has to wait until it has.
 */
public final class ExposureGuard {
    /** Some packs take their time, and some never rest. */
    private static final long LONGEST_WAIT_MS = 5000;
    /** An effect may miss a frame, or not be in every view there is of the world. */
    private static final long GAP_MS = 150;
    /** So much more or less light of ours may move the exposure as far as another scene does. */
    private static final float MUCH = CutLayer.SOME_GLOW;
    /** How fast less than that moves it, for all of 1. The pack that is the quickest to follow comes to 700. */
    private static final float SPEED = 900;

    /** What was put into the picture in one frame. How much that is, is only read back some frames later. */
    public static final class Light {
        /** The pack's exposure, to where it would be without this light. */
        private final boolean wasOnItsWay;
        private float glow;

        private Light(boolean wasOnItsWay, float glow) {
            this.wasOnItsWay = wasOnItsWay;
            this.glow = glow;
        }
    }

    private final ExposureWatch exposure = new ExposureWatch();
    private Light light = new Light(false, 0);
    private float attention = 1;
    /** When there last was as much light of ours as the attention is for. */
    private long mostAt;
    /** Of our light, when the exposure last was at rest. */
    private float glowAtRest;
    /** How much more or less of it there has been since. */
    private float change;
    private long waitingUntil;
    /** Since the exposure last was at rest. */
    private boolean waited;
    private boolean forgotten;

    /** Light of ours goes into the picture of this frame: tell how much with {@link #readBack}. */
    public Light putIn() {
        forgotten = false;
        return light = new Light(isOnItsWay(), Float.NaN);
    }

    public void putNothingIn(long now) {
        light = new Light(false, 0);
        if (isWaiting()) attention = 1;
        else follow(0, now);
    }

    /** Not because of our light, and not for longer than can be waited for. */
    private boolean isOnItsWay() {
        return !waited && change <= MUCH && exposure.isMovingBesides(change * SPEED);
    }

    /** @param glow see {@link CutLayer#glow} */
    public void readBack(Light light, float glow, long now) {
        light.glow = glow;
        // since then it was taken out
        if (isWaiting() || forgotten) return;
        // by now the exposure may move because of that light, and before it only have seemed to
        if (glow - glowAtRest > MUCH && light.wasOnItsWay && isOnItsWay()) {
            waitingUntil = now + LONGEST_WAIT_MS;
        } else {
            follow(glow, now);
        }
    }

    private void follow(float glow, long now) {
        change = Math.max(change, Math.abs(glow - glowAtRest));
        float left = CutLayer.exposureLeft(glow);
        if (left > attention && now - mostAt < GAP_MS) return;
        if (left <= attention) mostAt = now;
        attention = left;
    }

    /** @param light what was in the picture then */
    public void look(float[] greys, Light light, long at) {
        if (Float.isNaN(light.glow)) return;
        exposure.add(greys, light.glow, at);
        if (!exposure.isAtRest()) return;
        glowAtRest = light.glow;
        change = 0;
        waited = false;
    }

    /** The screen is black, or shows the greys somewhere else. */
    public void lookedInVain(long now) {
        exposure.forget();
        if (isWaiting()) waitingUntil = now + LONGEST_WAIT_MS;
    }

    /** The greys are shown in another place from now on, or beside more or less light of ours. */
    public void startOver() {
        exposure.startOver();
    }

    /** Once per frame. */
    public void update(long now) {
        if (!isWaiting() || exposure.isMoving() && now <= waitingUntil) return;
        waitingUntil = 0;
        waited = true;
    }

    public void forget() {
        exposure.forget();
        light = new Light(false, 0);
        attention = 1;
        glowAtRest = change = 0;
        waitingUntil = 0;
        waited = false;
        forgotten = true;
    }

    /** What is in the picture of this frame, for {@link #look}. */
    public Light light() {
        return light;
    }

    /** Nothing may go into the picture. */
    public boolean isWaiting() {
        return waitingUntil != 0;
    }

    /** How closely to follow the pack, 0 to 1. */
    public float attention() {
        return attention;
    }

    /** Before that nothing should go into the picture. */
    public boolean isKnown() {
        return exposure.isKnown();
    }

    /** The more often the better. */
    public boolean needsLooks() {
        return exposure.isNew();
    }

    @Override
    public String toString() {
        return "exposure %s%s, following %.0f%%".formatted(exposure, isWaiting() ? " and waited for" : "", attention * 100);
    }
}
