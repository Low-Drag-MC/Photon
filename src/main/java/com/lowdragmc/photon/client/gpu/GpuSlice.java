package com.lowdragmc.photon.client.gpu;

/** A byte range of a {@link GpuBuffer}. */
public record GpuSlice(GpuBuffer buffer, long offset, long size) {
    public GpuSlice {
        if (offset < 0 || size <= 0 || offset + size > buffer.size()) {
            throw new IllegalArgumentException("Slice " + offset + "+" + size + " outside of " + buffer.label()
                    + " (" + buffer.size() + " bytes)");
        }
    }

    public boolean overlaps(GpuSlice other) {
        return buffer == other.buffer && offset < other.offset + other.size && other.offset < offset + size;
    }

    /** A range inside this one. */
    public GpuSlice slice(long offset, long size) {
        if (offset + size > this.size) throw new IllegalArgumentException("Slice outside of its parent");
        return new GpuSlice(buffer, this.offset + offset, size);
    }
}
