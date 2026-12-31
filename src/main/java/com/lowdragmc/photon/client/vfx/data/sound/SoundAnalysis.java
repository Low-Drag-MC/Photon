package com.lowdragmc.photon.client.vfx.data.sound;

import java.util.Arrays;

/** What a stretch of sound consists of: how loud each pitch is, and its wave. */
public final class SoundAnalysis {
    /** Samples a second of what is given to it. */
    public static final int RATE = 48_000;
    public static final int WINDOW = 2048;
    public static final int BANDS = 64, WAVE = 256;
    /** The pitches of the first and the last band, in hertz. In between each is as many times higher than the one before. */
    public static final float LOWEST = 40, HIGHEST = 16_000;

    /** How far below full volume nothing is left, in decibels. */
    private static final float RANGE = 60;
    /** Music has less of what is high, by about as much for each octave: without it the upper bands would hardly move. */
    private static final float PER_OCTAVE = 3, EVEN_AT = 1000;
    /** How much of the range is lost in a second once it gets quiet. */
    private static final float FALL = 2.5f;
    private static final int WAVE_STEP = 4;

    private static final float[] HANN = new float[WINDOW];
    private static final float[] COS = new float[WINDOW / 2], SIN = new float[WINDOW / 2];

    static {
        for (int i = 0; i < WINDOW; i++) HANN[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / WINDOW));
        for (int i = 0; i < WINDOW / 2; i++) {
            COS[i] = (float) Math.cos(2 * Math.PI * i / WINDOW);
            SIN[i] = (float) -Math.sin(2 * Math.PI * i / WINDOW);
        }
    }

    /**
     * @param bands    0 to 1 from the lowest pitch to the highest
     * @param wave     -1 to 1, the newest last
     * @param loudness 0 to 1 of all of it
     */
    public record Result(float[] bands, float[] wave, float loudness) {
        public static final Result SILENCE = new Result(new float[BANDS], new float[WAVE], 0);
    }

    private SoundAnalysis() {
    }

    public static float pitchOf(int band) {
        return (float) (LOWEST * Math.pow(HIGHEST / LOWEST, band / (BANDS - 1.0)));
    }

    /**
     * @param samples the last {@link #WINDOW} of them
     * @param before  what was heard {@code seconds} ago: levels rise at once and fall slowly
     */
    public static Result of(float[] samples, Result before, float seconds) {
        float fall = FALL * seconds;
        var amplitudes = amplitudes(samples);
        var bands = new float[BANDS];
        double half = Math.pow(HIGHEST / LOWEST, 0.5 / (BANDS - 1));
        for (int i = 0; i < BANDS; i++) {
            float pitch = pitchOf(i);
            float amplitude = strongest(amplitudes, pitch / half * WINDOW / RATE, pitch * half * WINDOW / RATE);
            float even = PER_OCTAVE * (float) (Math.log(pitch / EVEN_AT) / Math.log(2));
            bands[i] = Math.max(level(amplitude, even), before.bands[i] - fall);
        }
        double sum = 0;
        for (float sample : samples) sum += sample * sample;
        float loudness = level((float) Math.sqrt(2 * sum / samples.length), 0);
        return new Result(bands, wave(samples), Math.max(loudness, before.loudness - fall));
    }

    private static float level(float amplitude, float more) {
        if (amplitude <= 1e-6f) return 0;
        return Math.clamp(1 + (20 * (float) Math.log10(amplitude) + more) / RANGE, 0, 1);
    }

    /** Of what lies between two places in the spectrum, or in between of two of its entries. */
    private static float strongest(float[] amplitudes, double from, double to) {
        double middle = Math.min(Math.sqrt(from * to), amplitudes.length - 1.001);
        int below = (int) middle;
        float most = (float) (amplitudes[below] + (amplitudes[below + 1] - amplitudes[below]) * (middle - below));
        for (int i = (int) Math.ceil(from); i <= to && i < amplitudes.length; i++) most = Math.max(most, amplitudes[i]);
        return most;
    }

    /** Begins where it rises through zero, so that a steady tone stands still. */
    private static float[] wave(float[] samples) {
        int start = samples.length - WAVE * WAVE_STEP;
        for (int i = start; i > start - WAVE * 2 && i > 0; i--) {
            if (samples[i - 1] < 0 && samples[i] >= 0) {
                start = i;
                break;
            }
        }
        var wave = new float[WAVE];
        for (int i = 0; i < WAVE; i++) wave[i] = Math.clamp(samples[start + i * WAVE_STEP], -1, 1);
        return wave;
    }

    /** How strong each frequency is, a whole number of times {@link #RATE} / {@link #WINDOW}. 1 for a tone at full volume. */
    static float[] amplitudes(float[] samples) {
        var re = new float[WINDOW];
        var im = new float[WINDOW];
        int shift = 32 - Integer.numberOfTrailingZeros(WINDOW);
        for (int i = 0; i < WINDOW; i++) re[Integer.reverse(i) >>> shift] = samples[i] * HANN[i];
        for (int size = 2; size <= WINDOW; size *= 2) {
            int half = size / 2, step = WINDOW / size;
            for (int start = 0; start < WINDOW; start += size) {
                for (int i = 0; i < half; i++) {
                    int a = start + i, b = a + half;
                    float c = COS[i * step], s = SIN[i * step];
                    float x = re[b] * c - im[b] * s, y = re[b] * s + im[b] * c;
                    re[b] = re[a] - x;
                    im[b] = im[a] - y;
                    re[a] += x;
                    im[a] += y;
                }
            }
        }
        var amplitudes = new float[WINDOW / 2];
        // the window leaves half of a tone, and the other half of the spectrum mirrors this one
        for (int i = 0; i < amplitudes.length; i++) amplitudes[i] = (float) Math.sqrt(re[i] * re[i] + im[i] * im[i]) * 4 / WINDOW;
        Arrays.fill(amplitudes, 0, 1, 0);
        return amplitudes;
    }
}
