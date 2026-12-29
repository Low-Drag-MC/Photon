package com.lowdragmc.photon.client.vfx.cache;

import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Event;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Track;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CacheFileTest {
    private static SimulationCache cache() {
        var random = new Random(3);
        var tracks = new ArrayList<Track>();
        for (int i = 0; i < 2; i++) {
            var writer = new TrackWriter(TrackWriterTest.LAYOUT);
            for (int frame = 0; frame < 6; frame++) writer.add(TrackWriterTest.random(random, random.longs(frame * 3, 0, 20).toArray()));
            writer.close(key -> key);
            tracks.add(writer.finish(new UUID(i, 7)));
        }
        return new SimulationCache(30, true, 6, 1234567890123L, tracks,
                List.of(new Event(0.5f, "hit", new Vector3f(1, 2, 3), Map.of("velocity", new float[]{4, 5, 6}, "size", new float[]{7}))));
    }

    private static byte[] written(SimulationCache cache) throws IOException {
        var out = new ByteArrayOutputStream();
        CacheFile.write(cache, out);
        return out.toByteArray();
    }

    private static SimulationCache read(byte[] bytes) throws IOException {
        return CacheFile.read(new ByteArrayInputStream(bytes));
    }

    private static byte[] packed(byte[] plain) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var zip = new GZIPOutputStream(out)) {
            zip.write(plain);
        }
        return out.toByteArray();
    }

    @Test
    void itComesBackAsItWas() throws IOException {
        var cache = cache();
        var read = read(written(cache));
        assertEquals(cache.rate(), read.rate());
        assertEquals(cache.loops(), read.loops());
        assertEquals(cache.frames(), read.frames());
        assertEquals(cache.graph(), read.graph());
        assertEquals(0.2f, read.duration());
        assertEquals(cache.bytes(), read.bytes());
        assertEquals(2, read.tracks().size());
        for (int i = 0; i < 2; i++) {
            var before = cache.tracks().get(i);
            var after = read.tracks().get(i);
            assertEquals(before.system(), after.system());
            assertEquals(before.layout().columns(), after.layout().columns());
            assertEquals(before.frames(), after.frames());
            assertArrayEquals(before.words(), after.words());
            assertEquals(before.longest(), after.longest());
        }
        var event = read.events().getFirst();
        assertEquals(0.5f, event.time());
        assertEquals("hit", event.name());
        assertEquals(new Vector3f(1, 2, 3), event.position());
        assertEquals(2, event.values().size());
        assertArrayEquals(new float[]{4, 5, 6}, event.values().get("velocity"));
    }

    @Test
    void aTrackIsFoundByItsSystemOrItsPlace() {
        var cache = cache();
        assertEquals(cache.tracks().get(1), cache.track(new UUID(1, 7), 0));
        assertEquals(cache.tracks().get(0), cache.track(new UUID(9, 9), 0));
        assertEquals(null, cache.track(new UUID(9, 9), 2));
    }

    @Test
    void whatIsNoCacheIsRefused() throws IOException {
        var bytes = written(cache());
        assertThrows(IOException.class, () -> read(new byte[0]));
        assertThrows(IOException.class, () -> read("some text that is none".getBytes()));
        assertThrows(IOException.class, () -> read(packed(new byte[100])));
        var plain = new GZIPInputStream(new ByteArrayInputStream(bytes)).readAllBytes();
        plain[7]++;
        assertTrue(assertThrows(IOException.class, () -> read(packed(plain))).getMessage().contains("version 2"));
    }

    @Test
    void whatIsCutShortIsRefused() throws IOException {
        var plain = new GZIPInputStream(new ByteArrayInputStream(written(cache()))).readAllBytes();
        for (int length = 0; length < plain.length; length += 7) {
            var part = packed(java.util.Arrays.copyOf(plain, length));
            assertThrows(IOException.class, () -> read(part), "after " + length);
        }
    }

    /** Whatever is in it, it is either read or refused, and what is read leads nowhere outside of it. */
    @Test
    void damageIsNeverMoreThanThat() throws IOException {
        var random = new Random(4);
        var plain = new GZIPInputStream(new ByteArrayInputStream(written(cache()))).readAllBytes();
        int refused = 0;
        for (int i = 0; i < 2000; i++) {
            var damaged = plain.clone();
            for (int n = random.nextInt(3); n >= 0; n--) damaged[random.nextInt(i % 2 == 0 ? 200 : damaged.length)] = (byte) random.nextInt();
            try {
                var read = read(packed(damaged));
                for (var track : read.tracks()) {
                    assertEquals(read.frames(), track.frames().size());
                    for (int f = 0; f < track.frames().size(); f++) {
                        var frame = track.frames().get(f);
                        int after = track.frames().get((f + 1) % track.frames().size()).rows();
                        assertTrue(frame.start() + track.layout().frameWords(frame.rows()) <= track.words().length);
                        for (int row = 0; row < frame.rows(); row++) {
                            int link = track.words()[frame.start() + track.layout().rangeWords() + row * track.layout().rowWords() + 1];
                            assertTrue(link >= RowLayout.NONE && link < after);
                        }
                    }
                }
            } catch (IOException e) {
                refused++;
            }
        }
        assertTrue(refused > 200, "refused " + refused);
    }
}
