package com.lowdragmc.photon.client.gpu;

/**
 * A compiled compute kernel. Its GLSL names every resource with an explicit {@code binding} and has no loose uniforms,
 * so the same source builds on a backend without them.
 */
public interface ComputePipeline extends AutoCloseable {
    String label();

    /**
     * Waits until it is built. Who needs several starts them all before asking for the first: a driver can build them
     * side by side.
     */
    void require() throws ComputeCompileException;

    /** Whether {@link #require} would come back at once. */
    boolean isReady();

    @Override
    void close();
}
