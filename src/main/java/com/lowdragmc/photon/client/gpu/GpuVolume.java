package com.lowdragmc.photon.client.gpu;

/** A three-dimensional texture. */
public non-sealed interface GpuVolume extends GpuRange, AutoCloseable {

    enum Format {
        R8("r8", 1), R16F("r16f", 2), RG16F("rg16f", 4), R32F("r32f", 4), RGBA16F("rgba16f", 8);

        /** The qualifier of an image of it. */
        public final String layout;
        public final int bytes;

        Format(String layout, int bytes) {
            this.layout = layout;
            this.bytes = bytes;
        }
    }

    Format format();

    int width();

    int height();

    int depth();

    GpuTexture sampled(boolean linear, boolean repeat);

    boolean isClosed();

    @Override
    default Object resource() {
        return this;
    }

    @Override
    default boolean overlaps(GpuRange other) {
        return other == this;
    }

    @Override
    void close();
}
