package com.lowdragmc.photon.client.gpu;

public record GpuSlice(GpuBuffer buffer, long offset, long size) implements GpuRange {
    public GpuSlice {
        if (offset < 0 || size <= 0 || offset + size > buffer.size()) {
            throw new IllegalArgumentException("Slice " + offset + "+" + size + " outside of " + buffer.label()
                    + " (" + buffer.size() + " bytes)");
        }
    }

    @Override
    public Object resource() {
        return buffer;
    }

    @Override
    public boolean overlaps(GpuRange range) {
        return range instanceof GpuSlice other && buffer == other.buffer && offset < other.offset + other.size
                && other.offset < offset + size;
    }

    public GpuSlice slice(long offset, long size) {
        if (offset + size > this.size) throw new IllegalArgumentException("Slice outside of its parent");
        return new GpuSlice(buffer, this.offset + offset, size);
    }
}
