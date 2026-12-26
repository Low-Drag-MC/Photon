package com.lowdragmc.photon.client.compat.iris.cut;

/**
 * Whether layers of ours have taken the picture over. A pack that sets the exposure by its picture shows every picture
 * about as bright on the whole: the more of a bright one is ours, the further it stays from its own colours whatever is
 * handed in, and the scene goes dark with it. Then they go over the finished frame instead.
 */
public final class Takeover {
    /** From how much of the picture on, and what is clearly less, or a turn of the head at the edge goes to and fro. */
    static final float MUCH = 0.4f, LESS = 0.3f;
    /** By then the pack may show them much darker than they are over the frame. */
    static final int FADE_MILLIS = 400;

    private boolean complete;
    private float covered;
    private float share;
    private long sharedAt;

    public Takeover() {
        forget();
    }

    /** @param covered how much of the picture the layers cover, see {@link CutLayer#covered} */
    public void look(float covered) {
        boolean wasKnown = !Float.isNaN(this.covered);
        complete = covered >= (wasKnown && complete ? LESS : MUCH);
        this.covered = covered;
    }

    /** There are no layers this time. If they do not come back at once, those that come next are others, which fade from nowhere. */
    public void nothing(long now) {
        if (now - sharedAt < ExposureGuard.GAP_MS) return;
        complete = false;
        covered = share = 0;
    }

    /** How much they cover is not known: over the finished frame is where they were before the pack could take them. */
    public void forget() {
        complete = true;
        covered = Float.NaN;
        share = 1;
    }

    /** Some of them are over the finished frame, and the rest is in the pack's picture. */
    public boolean isFading() {
        return share > 0 && share < 1;
    }

    /**
     * Once per frame with layers in it.
     *
     * @return how much of them is to be over the finished frame, 1 for all; what is less has to be in the pack's picture
     */
    public float share(long now) {
        float step = (now - sharedAt) / (float) FADE_MILLIS;
        sharedAt = now;
        share = complete ? Math.min(share + step, 1) : Math.max(share - step, 0);
        return share;
    }

    @Override
    public String toString() {
        var how = Float.isNaN(covered) ? "not known how much is covered" : "%.0f%% covered".formatted(covered * 100);
        return share == 0 ? how : how + ", %.0f%% over the finished frame".formatted(share * 100);
    }
}
