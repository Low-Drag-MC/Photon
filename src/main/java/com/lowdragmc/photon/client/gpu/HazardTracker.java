package com.lowdragmc.photon.client.gpu;

import java.util.ArrayList;
import java.util.List;

/**
 * Which buffer ranges commands since the last barrier read and wrote. A command needs a barrier in front of it when it
 * reads what one of them wrote, or writes what one of them read or wrote.
 */
public final class HazardTracker {
    private final List<GpuSlice> written = new ArrayList<>();
    private final List<GpuSlice> read = new ArrayList<>();

    /** Notes a command's accesses; true when it needs a barrier first, after which only its own are outstanding. */
    public boolean access(List<GpuSlice> reads, List<GpuSlice> writes) {
        boolean hazard = conflicts(reads, writes);
        if (hazard) reset();
        read.addAll(reads);
        written.addAll(writes);
        return hazard;
    }

    /** Whether a command with these accesses needs a barrier first. Notes nothing. */
    public boolean conflicts(List<GpuSlice> reads, List<GpuSlice> writes) {
        return overlaps(reads, written) || overlaps(writes, written) || overlaps(writes, read);
    }

    /** Forgets everything: a barrier was just issued. */
    public void reset() {
        written.clear();
        read.clear();
    }

    /** Whether anything written still has to be made visible to what comes after the list. */
    public boolean hasUnsynchronisedWrites() {
        return !written.isEmpty();
    }

    private static boolean overlaps(List<GpuSlice> a, List<GpuSlice> b) {
        for (var x : a) {
            for (var y : b) {
                if (x.overlaps(y)) return true;
            }
        }
        return false;
    }
}
