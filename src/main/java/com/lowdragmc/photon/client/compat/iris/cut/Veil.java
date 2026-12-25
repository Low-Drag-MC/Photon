package com.lowdragmc.photon.client.compat.iris.cut;

import net.minecraft.util.Mth;

import static com.lowdragmc.photon.client.compat.iris.cut.LightAround.HEIGHT;
import static com.lowdragmc.photon.client.compat.iris.cut.LightAround.WIDTH;

/**
 * How much of what a pack shows in one place is only the light around it. Many mix the picture with its bloom, more of
 * it the farther away a thing is, and before the sky of a rainy night hardly anything else is left. The patches are too
 * small to light up what is around them: by them alone, everything would have to be many times as bright to show there.
 * But a thing that is larger is most of the light around itself.
 */
public final class Veil {
    /** Times the light that comes through. Up to the first it may be no more than bloom, which every pack adds. */
    private static final float BLOOM = 1.2f, ALL_VEIL = 2.4f;
    /** In stops: with more, too little comes through to measure anything. Less before there is anything again. */
    private static final float THICK = 5, THIN = 4;
    /** As much once it is known from light of ours, and the most that is told of it. */
    private static final float THICK_FOR_OURS = 9, MOST = 11;
    /**
     * So many milliseconds, longer than what flashes is gone for. Light of ours that was turned away from tells nothing
     * about where it no longer is.
     */
    private static final int KNOWN_FOR = 2000;

    /** What lies over the place, times the light that comes through; negative before the first look. */
    private float laidOver = -1;
    /** Until then that is known from what became of light of ours. */
    private long knownUntil;
    private float stops;
    private boolean thick;

    /**
     * @param around  the light in the picture then
     * @param x       of the place, 0 to 1, as is {@code y}
     * @param weight  how much of what was found before is replaced
     * @param changed whether there may be light of ours in the picture. How far it reaches is up to the pack's bloom, so
     *                there is no more to tell then than whether what was found before can still be. {@link #cameOut} can.
     * @param now     in milliseconds
     */
    public void look(ToneCurve curve, LightAround around, float x, float y, float weight, boolean changed, long now) {
        float least = Float.POSITIVE_INFINITY, most = 0;
        for (int reach = 1; reach < WIDTH; reach *= 2) {
            float light = around.mean((int) (x * WIDTH), (int) (y * HEIGHT), reach);
            least = Math.min(least, light);
            most = Math.max(most, light);
        }
        float atLeast = times(curve.laidOver(), most), atMost = times(curve.laidOver(), least);
        boolean isFirst = laidOver < 0, isKnown = isKnown(now);
        if (isFirst || !isKnown && !changed) laidOver = Mth.sqrt(atLeast * atMost);
        else if (!isKnown) laidOver = Mth.clamp(laidOver, atLeast, atMost);
        settle(isFirst ? 1 : weight);
        thick = stops > (isKnown ? THICK_FOR_OURS : thick ? THIN : THICK);
    }

    /**
     * With light of ours in the picture, which says more than all the light around it.
     *
     * @param brighter in stops, than patches of the same show; not a number if that cannot be told, and what is known
     *                 still holds
     * @param weight   as in {@link #look}, as is {@code now}
     */
    public void cameOut(float brighter, float weight, long now) {
        boolean tells = !Float.isNaN(brighter);
        if (tells || isKnown(now)) knownUntil = now + KNOWN_FOR;
        if (!tells) return;
        laidOver = (float) Math.pow(2, Math.clamp(brighter, 0, MOST)) - 1;
        settle(weight);
    }

    /** Until light of ours says something of this place, what it said of the one before is nearer to it than a guess. */
    public void comeFrom(Veil before, long now) {
        if (!before.isKnown(now) || before.knownUntil <= knownUntil) return;
        laidOver = before.laidOver;
        knownUntil = before.knownUntil;
        stops = before.stops;
    }

    /** Light of ours had to go: from here on it is a guess again. */
    public void hadToGo() {
        knownUntil = 0;
    }

    private void settle(float weight) {
        float now = log2(1 + laidOver) * (float) Mth.smoothstep(Mth.clamp((laidOver - BLOOM) / (ALL_VEIL - BLOOM), 0, 1));
        stops = Mth.lerp(weight, stops, now);
    }

    /** Bounded, so that nothing comes to be without a number. */
    private static float times(float laidOver, float light) {
        return laidOver == 0 ? 0 : Math.clamp(laidOver / Math.max(light, 1e-6f), 1e-3f, 1e3f);
    }

    private static float log2(float value) {
        return (float) (Math.log(value) / Math.log(2));
    }

    public void forget() {
        laidOver = -1;
        knownUntil = 0;
        stops = 0;
        thick = false;
    }

    /** So much less bright than a patch a larger thing already shows as the same. */
    public float stops() {
        return stops;
    }

    /** Not a guess: light of ours was seen to come out so much brighter. */
    public boolean isKnown(long now) {
        return now < knownUntil;
    }

    /** Nothing can be measured through it. */
    public boolean isThick() {
        return thick;
    }

    @Override
    public String toString() {
        return "veil %.2f, %.1f stops".formatted(laidOver, stops);
    }
}
