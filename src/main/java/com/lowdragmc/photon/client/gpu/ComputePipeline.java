package com.lowdragmc.photon.client.gpu;

/**
 * A compiled compute kernel. Its GLSL names every resource with an explicit {@code binding} and has no loose uniforms,
 * so the same source builds on a backend without them.
 */
public interface ComputePipeline extends AutoCloseable {
    String label();

    @Override
    void close();
}
