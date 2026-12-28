package com.lowdragmc.photon.client.gpu;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which buffer ranges commands since the last barrier read and wrote. A command needs a barrier in front of it when it
 * reads what one of them wrote, or writes what one of them read or wrote.
 */
public final class HazardTracker {
    // by buffer: the same stage of many effects goes side by side, each with buffers of its own
    private final Map<GpuBuffer, List<GpuSlice>> written = new IdentityHashMap<>();
    private final Map<GpuBuffer, List<GpuSlice>> read = new IdentityHashMap<>();

    /** Notes a command's accesses; true when it needs a barrier first, after which only its own are outstanding. */
    public boolean access(List<GpuSlice> reads, List<GpuSlice> writes) {
        boolean hazard = conflicts(reads, writes);
        if (hazard) reset();
        note(reads, read);
        note(writes, written);
        return hazard;
    }

    public boolean conflicts(List<GpuSlice> reads, List<GpuSlice> writes) {
        return overlaps(reads, written) || overlaps(writes, written) || overlaps(writes, read);
    }

    public void reset() {
        written.clear();
        read.clear();
    }

    public boolean hasUnsynchronisedWrites() {
        return !written.isEmpty();
    }

    private static void note(List<GpuSlice> slices, Map<GpuBuffer, List<GpuSlice>> among) {
        for (var slice : slices) among.computeIfAbsent(slice.buffer(), buffer -> new ArrayList<>(2)).add(slice);
    }

    private static boolean overlaps(List<GpuSlice> slices, Map<GpuBuffer, List<GpuSlice>> among) {
        for (var slice : slices) {
            for (var other : among.getOrDefault(slice.buffer(), List.of())) {
                if (slice.overlaps(other)) return true;
            }
        }
        return false;
    }
}
