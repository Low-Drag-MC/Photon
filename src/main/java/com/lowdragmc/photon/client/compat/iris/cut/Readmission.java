package com.lowdragmc.photon.client.compat.iris.cut;

/**
 * Keeps light of ours from going in and out of a picture over and over. Where that light is what leaves nothing to be
 * measured, all is well again as soon as it is out: so each time that comes soon after it went in, it stays out longer.
 * And where rain falls through what is measured, some looks find all well and the next one does not: what had to go once
 * waits until none of them finds anything wrong.
 */
public final class Readmission {
    /** No longer than can be waited for if it was something else after all, as water that bends the picture. */
    private static final long LONGEST_MS = 10_000;
    private static final long SOON_MS = 5000, STEADY_MS = 1000;

    private long since;
    private long wait;
    /** 0 as long as it never had to go. */
    private long until;

    public void wentIn(long now) {
        since = now;
    }

    public void hadToGo(long now) {
        wait = now - since < SOON_MS ? Math.clamp(wait * 2, STEADY_MS, LONGEST_MS) : STEADY_MS;
        until = now + wait;
    }

    /**
     * For every look there is while light of ours is out of the picture.
     *
     * @param isWell whether that look finds it could go in
     */
    public boolean mayGoIn(boolean isWell, long now) {
        if (!isWell && until > 0) until = Math.max(until, now + STEADY_MS);
        return isWell && now >= until;
    }

    public void forget() {
        since = wait = until = 0;
    }
}
