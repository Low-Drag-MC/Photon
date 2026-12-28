package com.lowdragmc.photon.client.gpu;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * What memory commands since the last barrier read and wrote. A command needs a barrier in front of it when it
 * reads what one of them wrote, or writes what one of them read or wrote.
 */
public final class HazardTracker {
    // by resource: the same stage of many effects goes side by side, each with resources of its own
    private final Map<Object, List<GpuRange>> written = new IdentityHashMap<>();
    private final Map<Object, List<GpuRange>> read = new IdentityHashMap<>();

    /** Notes a command's accesses; true when it needs a barrier first, after which only its own are outstanding. */
    public boolean access(List<? extends GpuRange> reads, List<? extends GpuRange> writes) {
        boolean hazard = conflicts(reads, writes);
        if (hazard) reset();
        note(reads, read);
        note(writes, written);
        return hazard;
    }

    public boolean conflicts(List<? extends GpuRange> reads, List<? extends GpuRange> writes) {
        return overlaps(reads, written) || overlaps(writes, written) || overlaps(writes, read);
    }

    public void reset() {
        written.clear();
        read.clear();
    }

    public boolean hasUnsynchronisedWrites() {
        return !written.isEmpty();
    }

    private static void note(List<? extends GpuRange> ranges, Map<Object, List<GpuRange>> among) {
        for (var range : ranges) among.computeIfAbsent(range.resource(), resource -> new ArrayList<>(2)).add(range);
    }

    private static boolean overlaps(List<? extends GpuRange> ranges, Map<Object, List<GpuRange>> among) {
        for (var range : ranges) {
            for (var other : among.getOrDefault(range.resource(), List.of())) {
                if (range.overlaps(other)) return true;
            }
        }
        return false;
    }
}
