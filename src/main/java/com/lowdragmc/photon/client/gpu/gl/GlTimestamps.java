package com.lowdragmc.photon.client.gpu.gl;

import java.util.ArrayDeque;
import java.util.function.LongConsumer;

import static org.lwjgl.opengl.GL33C.*;

/** Moments the GPU got to, in nanoseconds of its own clock. */
final class GlTimestamps {
    private record Pending(int query, LongConsumer receiver) {
    }

    private final ArrayDeque<Pending> pending = new ArrayDeque<>();
    private final ArrayDeque<Integer> free = new ArrayDeque<>();

    void request(LongConsumer receiver) {
        int query = free.isEmpty() ? glGenQueries() : free.pop();
        glQueryCounter(query, GL_TIMESTAMP);
        pending.add(new Pending(query, receiver));
    }

    void poll() {
        while (!pending.isEmpty() && glGetQueryObjecti(pending.peek().query, GL_QUERY_RESULT_AVAILABLE) == GL_TRUE) {
            var next = pending.poll();
            long moment = glGetQueryObjecti64(next.query, GL_QUERY_RESULT);
            free.push(next.query);
            next.receiver.accept(moment);
        }
    }
}
