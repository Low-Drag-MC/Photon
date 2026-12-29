package com.lowdragmc.photon.client.gpu;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HazardTrackerTest {
    private record Block(String label, long size) implements GpuBuffer {
        @Override
        public boolean isClosed() {
            return false;
        }

        @Override
        public void close() {
        }
    }

    private record Grid(Format format, int width, int height, int depth) implements GpuVolume {
        @Override
        public GpuTexture sampled(boolean linear, boolean repeat) {
            return new GpuTexture(1, linear, repeat, true);
        }

        @Override
        public boolean isClosed() {
            return false;
        }

        @Override
        public void close() {
        }
    }

    // records are equal by their values: two buffers alike must still count as two
    private final GpuBuffer particles = new Block("same", 1024);
    private final GpuBuffer lists = new Block("same", 1024);
    private final HazardTracker tracker = new HazardTracker();

    @Test
    void readingWhatWasWrittenWaits() {
        assertFalse(tracker.access(List.of(), List.of(particles.all())));
        assertTrue(tracker.access(List.of(particles.all()), List.of()));
        assertFalse(tracker.access(List.of(particles.all()), List.of()), "the barrier before covers it");
    }

    @Test
    void writingWhatWasReadOrWrittenWaits() {
        tracker.access(List.of(particles.all()), List.of());
        assertTrue(tracker.access(List.of(), List.of(particles.all())));
        assertTrue(tracker.access(List.of(), List.of(particles.all())));
    }

    @Test
    void readersShare() {
        tracker.access(List.of(particles.all()), List.of());
        assertFalse(tracker.access(List.of(particles.all()), List.of()));
        assertFalse(tracker.hasUnsynchronisedWrites());
    }

    @Test
    void otherRangesAndBuffersDoNotMatter() {
        tracker.access(List.of(), List.of(particles.slice(0, 256)));
        assertFalse(tracker.access(List.of(particles.slice(256, 256)), List.of()), "touching is not overlapping");
        assertFalse(tracker.access(List.of(lists.slice(0, 256)), List.of()), "another buffer");
        assertTrue(tracker.access(List.of(particles.slice(255, 1)), List.of()));
    }

    @Test
    void volumesAreOneRangeEach() {
        var density = new Grid(GpuVolume.Format.RGBA16F, 8, 8, 8);
        var other = new Grid(GpuVolume.Format.RGBA16F, 8, 8, 8);
        assertFalse(tracker.access(List.of(particles.all()), List.of(density)));
        assertFalse(tracker.access(List.of(other), List.of()), "alike is not the same");
        assertTrue(tracker.access(List.of(density), List.of()));
        assertTrue(tracker.access(List.of(), List.of(density)));
    }

    @Test
    void askingNotesNothing() {
        tracker.access(List.of(), List.of(particles.all()));
        assertTrue(tracker.conflicts(List.of(particles.all()), List.of()));
        assertTrue(tracker.conflicts(List.of(particles.all()), List.of()));
        tracker.reset();
        assertFalse(tracker.conflicts(List.of(particles.all()), List.of()));
    }

    @Test
    void aSliceStaysInsideItsBuffer() {
        assertThrows(IllegalArgumentException.class, () -> particles.slice(1000, 100));
        assertThrows(IllegalArgumentException.class, () -> particles.slice(0, 0));
        assertThrows(IllegalArgumentException.class, () -> particles.slice(512, 256).slice(200, 100));
    }
}
