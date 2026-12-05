package com.lowdragmc.photon.client.gameobject.particle;

import org.junit.jupiter.api.Test;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class MemRandomTest {
    @Test
    void drawsEachKeyOnceAndMatchesKeysByEquals() {
        var memory = new MemRandom();
        var draws = new AtomicInteger();
        assertTrue(Float.isNaN(memory.get("size")));
        float first = memory.computeIfAbsent("size", key -> draws.incrementAndGet() * 0.25f);
        assertEquals(0.25f, first);
        assertEquals(0.25f, memory.computeIfAbsent("size", key -> draws.incrementAndGet() * 0.25f));
        // an equal but distinct key is the same entry, as it was in the hash map
        assertEquals(0.25f, memory.get(new String("size")));
        assertEquals(0.5f, memory.computeIfAbsent(7, key -> draws.incrementAndGet() * 0.25f));
        assertEquals(0.5f, memory.get(7));
        assertEquals(2, draws.get());
        assertEquals(2, memory.size());
        memory.clear();
        assertEquals(0, memory.size());
        assertTrue(Float.isNaN(memory.get("size")));
        assertThrows(NullPointerException.class, () -> memory.computeIfAbsent(null, key -> 1f));
    }

    @Test
    void keepsWhatAHashMapKeptForManyKeys() {
        var memory = new MemRandom();
        var map = new ConcurrentHashMap<Object, Float>();
        var random = new java.util.Random(3);
        for (int i = 0; i < 2000; i++) {
            Object key = random.nextBoolean() ? "k" + random.nextInt(40) : Integer.valueOf(random.nextInt(40));
            float drawn = random.nextFloat();
            float expected = map.computeIfAbsent(key, k -> drawn);
            assertEquals(expected, memory.computeIfAbsent(key, k -> drawn));
            assertEquals(expected, memory.get(key));
        }
        assertEquals(map.size(), memory.size());
    }

    @Test
    void racingReadersSeeOneDrawPerKey() throws Exception {
        var memory = new MemRandom();
        var draws = new AtomicInteger();
        var pool = Executors.newFixedThreadPool(8);
        var start = new CountDownLatch(1);
        var values = new ConcurrentHashMap<String, Float>();
        var failures = new AtomicInteger();
        for (int thread = 0; thread < 8; thread++) {
            pool.submit(() -> {
                start.await();
                for (int i = 0; i < 500; i++) {
                    var key = "key" + (i % 50);
                    float value = memory.get(key);
                    if (Float.isNaN(value)) value = memory.computeIfAbsent(key, k -> (float) draws.incrementAndGet());
                    var seen = values.putIfAbsent(key, value);
                    if (seen != null && seen != value) failures.incrementAndGet();
                }
                return null;
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));
        assertEquals(0, failures.get());
        assertEquals(50, draws.get());
        assertEquals(50, memory.size());
    }
}
