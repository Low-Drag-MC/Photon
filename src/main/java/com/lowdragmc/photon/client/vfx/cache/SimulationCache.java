package com.lowdragmc.photon.client.vfx.cache;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * The particles of a VFX emitter frame by frame, to be shown without simulating them. All of it counts from the
 * emitter, turned and scaled as that was.
 *
 * @param rate  frames per second
 * @param loops whether the last frame leads into the first
 * @param graph see {@link #fingerprint}
 */
public record SimulationCache(float rate, boolean loops, int frames, long graph, List<Track> tracks, List<Event> events) {
    /** 128 MB: what every driver takes as one buffer. */
    public static final int MOST_WORDS = 1 << 25;
    /** The first column of every track, which is no attribute: seconds since the particle was born. */
    public static final String SINCE_BIRTH = "";

    /** @param exact kept as it is; anything else goes by what of its range in a frame 16 bits can tell apart */
    public record Column(String attribute, GlslType type, boolean exact) {
        public int components() {
            return switch (type) {
                case VEC2 -> 2;
                case VEC3 -> 3;
                case VEC4 -> 4;
                default -> 1;
            };
        }
    }

    /** @param start the word its ranges begin at; the rows follow them */
    public record Frame(int start, int rows) {
    }

    /**
     * One particle system.
     *
     * @param words    see {@link RowLayout}
     * @param longest  seconds, of all its particles' lives
     */
    public record Track(UUID system, RowLayout layout, List<Frame> frames, int[] words, float longest) {
        public int most() {
            return frames.stream().mapToInt(Frame::rows).max().orElse(0);
        }
    }

    /** What an output event reported. */
    public record Event(float time, String name, Vector3f position, Map<String, float[]> values) {
    }

    /** Another one when the graph simulates something else. */
    public static long fingerprint(CompiledVFX compiled) {
        long hash = 7;
        for (var system : compiled.systems()) {
            var kernels = Stream.concat(Stream.of(system.spawn(), system.initialize()), system.passes().stream().map(CompiledVFX.Pass::kernel));
            for (var kernel : kernels.toList()) {
                for (int i = 0; i < kernel.glsl().length(); i++) hash = hash * 0x100000001B3L ^ kernel.glsl().charAt(i);
            }
        }
        return hash;
    }

    /** In seconds. */
    public float duration() {
        return (loops ? frames : Math.max(frames - 1, 0)) / rate;
    }

    public long bytes() {
        return tracks.stream().mapToLong(track -> track.words.length * 4L).sum();
    }

    /** By the system's node, or by its place where the graph has been given other nodes. */
    @Nullable
    public Track track(UUID system, int index) {
        for (var track : tracks) {
            if (track.system.equals(system)) return track;
        }
        return index < tracks.size() ? tracks.get(index) : null;
    }
}
