package com.lowdragmc.photon.client.compat.iris.cut;

/**
 * Keeps light of ours from going in and out of a picture over and over. Where that light is what leaves nothing to be
 * measured, all is well again as soon as it is out: so each time that comes soon after it went in, it stays out longer.
 */
public final class Readmission {
    private static final long SOON_MS = 5000, SHORTEST_MS = 1000, LONGEST_MS = 60_000;

    private long since;
    private long wait;
    private long until;

    public void wentIn(long now) {
        since = now;
    }

    public void hadToGo(long now) {
        wait = now - since < SOON_MS ? Math.clamp(wait * 2, SHORTEST_MS, LONGEST_MS) : 0;
        until = now + wait;
    }

    public boolean mayGoIn(long now) {
        return now >= until;
    }

    public void forget() {
        since = wait = until = 0;
    }
}
