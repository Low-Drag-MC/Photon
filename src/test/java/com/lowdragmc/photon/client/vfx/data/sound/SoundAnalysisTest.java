package com.lowdragmc.photon.client.vfx.data.sound;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lowdragmc.photon.client.vfx.data.sound.SoundAnalysis.Result;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.sound.sampled.AudioFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SoundAnalysisTest {
    private static float[] tone(double pitch, double amplitude, double phase) {
        var samples = new float[SoundAnalysis.WINDOW];
        for (int i = 0; i < samples.length; i++) samples[i] = (float) (amplitude * Math.sin(2 * Math.PI * pitch * i / SoundAnalysis.RATE + phase));
        return samples;
    }

    private static int loudest(Result result) {
        int best = 0;
        for (int i = 0; i < SoundAnalysis.BANDS; i++) if (result.bands()[i] > result.bands()[best]) best = i;
        return best;
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 16, 24, 34, 45, 55, 62})
    void aToneIsWhereItsPitchIs(int band) {
        var result = SoundAnalysis.of(tone(SoundAnalysis.pitchOf(band), 0.25, 1), Result.SILENCE, 0.02f);
        assertEquals(band, loudest(result), band < 20 ? 3 : 1);
        for (int i = 0; i < SoundAnalysis.BANDS; i++) if (Math.abs(i - band) > (band < 30 ? 22 : 8)) assertTrue(result.bands()[i] < 0.35f, i + ": " + result.bands()[i]);
    }

    @Test
    void levelsAreDecibels() {
        // in the middle of one of the frequencies it measures, where nothing is lost
        double pitch = 43 * (double) SoundAnalysis.RATE / SoundAnalysis.WINDOW;
        var loud = SoundAnalysis.of(tone(pitch, 1, 0), Result.SILENCE, 0);
        var half = SoundAnalysis.of(tone(pitch, 0.5, 0), Result.SILENCE, 0);
        assertEquals(1, loud.loudness(), 0.01);
        assertEquals(1 - 6.02 / 60, half.loudness(), 0.01);
        assertEquals(1 - 6.02 / 60, half.bands()[loudest(half)], 0.02);
    }

    @Test
    void itRisesAtOnceAndFallsSlowly() {
        var loud = SoundAnalysis.of(tone(1000, 1, 0), Result.SILENCE, 0.02f);
        var quiet = SoundAnalysis.of(new float[SoundAnalysis.WINDOW], loud, 0.1f);
        assertEquals(loud.loudness() - 0.25f, quiet.loudness(), 1e-4);
        assertEquals(0, SoundAnalysis.of(new float[SoundAnalysis.WINDOW], loud, 1).loudness());
    }

    @Test
    void aSteadyWaveStandsStill() {
        var a = SoundAnalysis.of(tone(440, 0.5, 0.3), Result.SILENCE, 0).wave();
        var b = SoundAnalysis.of(tone(440, 0.5, 2.9), Result.SILENCE, 0).wave();
        for (int i = 0; i < a.length; i++) assertEquals(a[i], b[i], 0.04);
        assertTrue(a[0] >= 0 && a[0] < 0.04);
    }

    private static Pcm pcm(int channels, int... samples) {
        var data = ByteBuffer.allocateDirect(samples.length * 2 + 6).order(ByteOrder.nativeOrder());
        data.position(4);
        for (int sample : samples) data.putShort((short) sample);
        data.flip().position(4);
        return Pcm.of(data, new AudioFormat(48_000, 16, channels, true, false));
    }

    @Test
    void channelsAreMixed() {
        var stereo = pcm(2, 16384, 0, -32768, -32768);
        assertEquals(2, stereo.length());
        assertEquals(0.25f, stereo.at(0));
        assertEquals(-1, stereo.at(1));
    }

    @Test
    void aStreamIsReadAcrossItsPieces() {
        var stream = new StreamedPcm();
        stream.add(pcm(1, 1, 2, 3));
        stream.add(pcm(1, 4, 5, 6));
        stream.add(pcm(1, 7, 8, 9));
        assertArrayEquals(scaled(0, 0, 1, 2, 3, 4), read(stream, -2, 6));
        stream.remove(1);
        assertArrayEquals(scaled(0, 1, 2, 3, 4, 5, 6, 7), read(stream, -4, 8));
        assertArrayEquals(scaled(8, 9, 0, 0), read(stream, 4, 4));
        stream.remove(9);
        assertArrayEquals(scaled(8, 9, 0), read(stream, -2, 3));
    }

    private static float[] read(StreamedPcm stream, int first, int count) {
        var into = new float[count];
        stream.read(first, into);
        return into;
    }

    private static float[] scaled(int... samples) {
        var out = new float[samples.length];
        for (int i = 0; i < out.length; i++) out[i] = samples[i] / 32768f;
        return out;
    }
}
