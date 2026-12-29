package com.lowdragmc.photon.client.vfx.cache;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Column;
import com.lowdragmc.photon.client.vfx.cache.TrackWriter.Rows;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrackWriterTest {
    /** Four components that are not exact and four that are. */
    static final RowLayout LAYOUT = new RowLayout(List.of(
            new Column(SimulationCache.SINCE_BIRTH, GlslType.FLOAT, false),
            new Column("position", GlslType.VEC3, true),
            new Column("velocity", GlslType.VEC3, false),
            new Column("particleId", GlslType.INT, true)));

    static Rows random(Random random, long[] keys) {
        var slots = new int[keys.length];
        var values = new int[keys.length * LAYOUT.components()];
        for (int row = 0; row < keys.length; row++) {
            slots[row] = random.nextInt(1 << 20);
            for (int i = 0; i < LAYOUT.components(); i++) {
                values[row * LAYOUT.components() + i] = i == 7 ? random.nextInt() : Float.floatToRawIntBits(random.nextFloat() * 200 - 100);
            }
        }
        return new Rows(keys, slots, values);
    }

    static int linkOf(TrackWriter writer, int[] words, int frame, int start, int row) {
        return words[start + writer.layout().rangeWords() + row * writer.layout().rowWords() + 1];
    }

    @Test
    void theExactColumnsAreApartFromTheOthers() {
        assertEquals(4, LAYOUT.halves());
        assertEquals(4, LAYOUT.exacts());
        assertEquals(1, LAYOUT.offset(LAYOUT.column("velocity")));
        assertEquals(3, LAYOUT.offset(LAYOUT.column("particleId")));
        assertEquals(RowLayout.HEADER + 2 + 4, LAYOUT.rowWords());
        assertEquals(8 + 3 * 8, LAYOUT.frameWords(3));
    }

    @Test
    void whatIsNotExactIsOffByHalfAStepAtMost() {
        var random = new Random(1);
        var writer = new TrackWriter(LAYOUT);
        for (int frame = 0; frame < 20; frame++) {
            var rows = random(random, random.longs(random.nextInt(60)).toArray());
            assertTrue(writer.add(rows));
            var out = writer.read(frame);
            assertArrayEquals(rows.slots(), out.slots());
            for (int i = 0; i < rows.values().length; i++) {
                if (i % LAYOUT.components() >= LAYOUT.halves()) assertEquals(rows.values()[i], out.values()[i]);
                else assertEquals(Float.intBitsToFloat(rows.values()[i]), Float.intBitsToFloat(out.values()[i]), 200f / 65535 * 0.51f);
            }
        }
    }

    @Test
    void whatIsAllTheSameStaysThat() {
        var writer = new TrackWriter(LAYOUT);
        var rows = new Rows(new long[]{1, 2}, new int[]{0, 1}, new int[16]);
        for (int i = 0; i < 16; i++) rows.values()[i] = Float.floatToRawIntBits(0.1f);
        writer.add(rows);
        assertArrayEquals(rows.values(), writer.read(0).values());
    }

    @Test
    void whatIsNoNumberDoesNotSpoilTheOthers() {
        var writer = new TrackWriter(LAYOUT);
        var rows = new Rows(new long[]{1, 2, 3, 4}, new int[4], new int[32]);
        var velocities = new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 5};
        for (int row = 0; row < 4; row++) {
            rows.values()[row * 8 + 1] = Float.floatToRawIntBits(velocities[row]);
            rows.values()[row * 8 + 2] = Float.floatToRawIntBits(row == 0 ? Float.NaN : row);
        }
        writer.add(rows);
        var out = writer.read(0).values();
        for (int i = 0; i < 32; i++) {
            if (i % 8 < 4) assertTrue(Float.isFinite(Float.intBitsToFloat(out[i])));
        }
        assertEquals(0, Float.intBitsToFloat(out[2]));
        assertEquals(3, Float.intBitsToFloat(out[26]), 1e-4f);
    }

    @Test
    void everyRowKnowsWhereItsParticleIsNext() {
        var random = new Random(2);
        var writer = new TrackWriter(LAYOUT);
        var frames = List.of(new long[]{5, 6, 7}, new long[]{7, 9, 5}, new long[]{}, new long[]{5});
        frames.forEach(keys -> writer.add(random(random, keys)));
        writer.close(key -> key + 1);
        var track = writer.finish(new UUID(1, 2));
        var expected = List.of(new int[]{2, -1, 0}, new int[]{-1, -1, -1}, new int[]{}, new int[]{1});
        for (int frame = 0; frame < 4; frame++) {
            var place = track.frames().get(frame);
            assertEquals(frames.get(frame).length, place.rows());
            for (int row = 0; row < place.rows(); row++) {
                assertEquals(expected.get(frame)[row], linkOf(writer, track.words(), frame, place.start(), row), frame + ", " + row);
            }
        }
        assertEquals(3, track.most());
        assertEquals(LAYOUT.frameWords(3) * 2 + LAYOUT.frameWords(0) + LAYOUT.frameWords(1), track.words().length);
    }

    @Test
    void itKnowsTheLongestLife() {
        var writer = new TrackWriter(LAYOUT);
        for (float age : new float[]{0.5f, 3, 1}) {
            var rows = new Rows(new long[]{1, 2}, new int[2], new int[16]);
            rows.values()[8] = Float.floatToRawIntBits(age);
            writer.add(rows);
        }
        writer.add(new Rows(new long[0], new int[0], new int[0]));
        assertEquals(3, writer.finish(new UUID(1, 2)).longest(), 1e-4f);
    }
}
