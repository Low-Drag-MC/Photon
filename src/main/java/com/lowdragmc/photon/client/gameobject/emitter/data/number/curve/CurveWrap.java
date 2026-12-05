package com.lowdragmc.photon.client.gameobject.emitter.data.number.curve;

/**
 * What a curve does before its first key and after its last one, as Unity's AnimationCurve pre/post wrap.
 * Wrapping is relative to the first and last key, not to 0 and 1.
 */
public enum CurveWrap {
    /** Hold the end key's value (Photon's behaviour before wrap modes existed). */
    Clamp,
    /** Repeat the keyed span. */
    Loop,
    /** Repeat the keyed span, mirrored every other time. */
    PingPong;

    /** The x inside {@code [first, last]} that {@code x} samples; Clamp returns x as is. */
    public float wrap(float x, float first, float last) {
        double length = (double) last - first;
        if (this == Clamp || !(length > 0) || !Float.isFinite(x)) return x;
        double t = (double) x - first;
        if (this == Loop) {
            return (float) (first + Math.clamp(t - Math.floor(t / length) * length, 0, length));
        }
        double period = length * 2;
        double r = t - Math.floor(t / period) * period;
        return (float) (first + Math.clamp(length - Math.abs(r - length), 0, length));
    }
}
