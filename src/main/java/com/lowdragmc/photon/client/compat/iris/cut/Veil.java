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
    /** The same of light of ours, which was seen to come out so. Only whose light it is that lies over it is a guess. */
    private static final float BLOOM_OF_OURS = 0.4f, ALL_OVER_OURS = 1.2f;
    /** In stops: with more, too little comes through to measure anything. Less before there is anything again. */
    private static final float THICK = 5, THIN = 4;
    /** As much once it is known from light of ours, and the most that is told of it. */
    private static final float THICK_FOR_OURS = 9, MOST = 11;
    /** So many milliseconds after light of ours last told, longer than what flashes is gone for. */
    private static final int KNOWN_FOR = 2000;
    /** In stops: with more between two guesses, they are of different views. */
    private static final float ELSEWHERE = 1;
    /** In stops, and by how much more it is off than a step of that can make it be once the camera has turned. */
    private static final float LEAST_STEP = 0.03f, TURNED = 2;

    /** What lies over the place, times the light that comes through; negative before the first look. */
    private float laidOver = -1;
    /** Until then that is known from what became of light of ours. */
    private long knownUntil;
    /** So are the {@link #stops}, for as long as no guess has taken their place. */
    private boolean isTold;
    /** In stops, since light of ours came or went. */
    private float firstGuess;
    private boolean wasChanged;
    private boolean outdated;
    private float stops;
    private boolean thick;
    /** No further than this at once to what is told of light of ours, in stops, and how far off it was the last time. */
    private float step;
    private float wasOff;
    private boolean wentThatWay;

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
        float guess = Mth.sqrt(atLeast * atMost);
        boolean isFirst = laidOver < 0, hasTurned = false;
        if (isFirst || changed != wasChanged) firstGuess = log2(1 + guess);
        else hasTurned = Math.abs(log2(1 + guess) - firstGuess) > ELSEWHERE;
        wasChanged = changed;
        if (hasTurned && !changed) knownUntil = 0;
        boolean isKnown = isKnown(now), wasOutdated = outdated;
        outdated = changed && (outdated || hasTurned || isFirst);
        if (isFirst || !isKnown && !changed) laidOver = guess;
        else if (!isKnown) laidOver = Mth.clamp(laidOver, atLeast, atMost);
        float by = isFirst || wasOutdated && !changed ? 1 : weight;
        if (!isKnown && by > 0) {
            stops = Mth.lerp(by, stops, wanted(BLOOM, ALL_VEIL));
            isTold = false;
        }
        thick = stops > (isTold ? THICK_FOR_OURS : thick ? THIN : THICK);
    }

    /** What was found is of another view, and with light of ours in the picture that does not tell there is no other. */
    public boolean needsALookWithout(long now) {
        return outdated && !isKnown(now);
    }

    /**
     * With light of ours in the picture, which says more than all the light around it. In some packs the brighter that
     * is, the more of it is laid over it, many times so: then it says too much while it is too bright and too little
     * once it is not, and only by smaller and smaller steps does it end up in between.
     *
     * @param brighter in stops, than patches of the same show; not a number if that cannot be told
     * @param given    the {@link #stops} it was drawn with
     * @param weight   as in {@link #look}, as is {@code now}
     */
    public void cameOut(float brighter, float given, float weight, long now) {
        if (Float.isNaN(brighter)) return;
        if (!isKnown(now)) startOver();
        knownUntil = now + KNOWN_FOR;
        isTold = true;
        // it is of before the last step, and nothing is known of that yet
        if (given != stops) return;
        laidOver = (float) Math.pow(2, Math.clamp(brighter, 0, MOST)) - 1;
        float off = wanted(BLOOM_OF_OURS, ALL_OVER_OURS) - stops;
        if (step <= LEAST_STEP && Math.abs(off - wasOff) > TURNED) {
            startOver();
        } else if (off * wasOff < 0) {
            step /= 2;
            wentThatWay = false;
        } else {
            if (wentThatWay) step *= 2;
            wentThatWay = true;
        }
        float by = Mth.clamp(off * weight, -step, step);
        step = Math.max(Math.abs(by), LEAST_STEP);
        wasOff = off;
        stops += by;
    }

    private void startOver() {
        step = MOST;
        wasOff = 0;
        wentThatWay = false;
    }

    /**
     * The patches are there from now on, and light of ours in the picture is to stay as bright as it is.
     *
     * @param more light it takes there for a patch to show as the same, in stops
     */
    public void comeFrom(Veil before, float more) {
        if (!before.isTold) return;
        stops = Math.max(0, before.stops + more);
        laidOver = (float) Math.pow(2, stops) - 1;
        knownUntil = before.knownUntil;
        isTold = true;
        step = before.step;
        wasOff = before.wasOff;
        wentThatWay = before.wentThatWay;
    }

    /** Light of ours had to go: from here on it is a guess again. */
    public void hadToGo() {
        knownUntil = 0;
        isTold = false;
    }

    /** The {@link #stops} for what lies over the place. */
    private float wanted(float bloom, float all) {
        return log2(1 + laidOver) * (float) Mth.smoothstep(Mth.clamp((laidOver - bloom) / (all - bloom), 0, 1));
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
        thick = outdated = isTold = false;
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
