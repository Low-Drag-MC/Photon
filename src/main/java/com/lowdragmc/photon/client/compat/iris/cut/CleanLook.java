package com.lowdragmc.photon.client.compat.iris.cut;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;

/**
 * Keeps light of ours out of the picture for one frame, to see what is there without it: where that light is so bright
 * that nothing can be told of it, this is the only way to find out what another view lays over it. It lacks the pack's
 * bloom in that frame, so the less such a look finds, the longer it is until the next one.
 */
public final class CleanLook {
    /** Milliseconds between two of them. */
    private static final int LEAST_WAIT = 1000, LONGEST_WAIT = 8000;
    /** In stops, for it to have found something. */
    private static final float MUCH = 0.5f;

    /** What the camera sees, {@code along} of length 1. */
    public record View(Vec3 from, Vector3fc along) {
        /** In blocks, and the cosine of the angle. */
        private static final double FAR = 8, ALIKE = 0.97;

        private boolean isAnother(View before) {
            return from.distanceToSqr(before.from) > FAR * FAR || along.dot(before.along) < ALIKE;
        }
    }

    private @Nullable View last;
    private boolean asked;
    private long next;
    private int wait = LEAST_WAIT;
    /** Of the veil, until the look is read back; not a number if there is none. */
    private float stopsBefore = Float.NaN;

    /** By the light in the picture this seems to be another view. What moves in the same one only makes it seem so. */
    public void ask(View view, long now) {
        if (now < next || last != null && !view.isAnother(last)) return;
        asked = true;
        next = now + wait;
    }

    /** Light of ours has to stay out of the next frame. */
    public boolean isAsked() {
        return asked;
    }

    /**
     * There is no light of ours in the picture of this frame.
     *
     * @param stops of the veil, by what was known before
     * @return whether that was asked for
     */
    public boolean take(View view, float stops) {
        last = view;
        if (!asked) return false;
        asked = false;
        stopsBefore = stops;
        return true;
    }

    /**
     * A picture without light of ours was read back.
     *
     * @param stops of the veil, by that
     * @return whether it was asked for and told something new
     */
    public boolean hasFound(float stops) {
        if (Float.isNaN(stopsBefore)) return false;
        boolean isNew = Math.abs(stops - stopsBefore) > MUCH;
        if (isNew) next -= wait - LEAST_WAIT;
        wait = isNew ? LEAST_WAIT : Math.min(wait * 2, LONGEST_WAIT);
        stopsBefore = Float.NaN;
        return isNew;
    }

    public void forget() {
        asked = false;
    }
}
