package com.lowdragmc.photon.client.compat.iris;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a shader pack's composite chain does with its buffers, as far as that can be told without running it.
 * Buffers are colortex numbers. {@link SceneCutFinder} reads the pack's intentions out of this.
 *
 * @param passes  the composite passes in execution order, then the final pass
 * @param formats by buffer; a buffer that is missing is {@link Format#OTHER}
 * @param drawn   buffers some {@code gbuffers} program draws into
 * @param lit     buffers written this frame by the begin, prepare or deferred passes
 * @param kept    buffers the pack does not clear between frames
 */
public record PackChain(List<Pass> passes, Map<Integer, Format> formats, Set<Integer> drawn, Set<Integer> lit,
                        Set<Integer> kept) {

    public enum Format {
        /** Three float channels or more: can hold the scene as light. */
        FLOAT,
        /** 16-bit normalised: can hold it too, but only bent by some curve. */
        UNORM16,
        /** A finished picture at best. */
        LDR,
        /** One or two channels, integers, or no such buffer. */
        OTHER;

        public boolean hdr() {
            return this == FLOAT || this == UNORM16;
        }

        public boolean colour() {
            return this != OTHER;
        }

        public static Format of(int internalFormat) {
            return switch (internalFormat) {
                case GL30.GL_RGBA16F, GL30.GL_RGB16F, GL30.GL_R11F_G11F_B10F, GL30.GL_RGBA32F, GL30.GL_RGB32F,
                     GL30.GL_RGB9_E5 -> FLOAT;
                case GL11.GL_RGBA16, GL11.GL_RGB16 -> UNORM16;
                case GL11.GL_RGBA, GL11.GL_RGBA8, GL11.GL_RGB8, GL11.GL_RGB10_A2, GL11.GL_RGB5_A1, GL11.GL_RGB,
                     GL21.GL_SRGB8, GL21.GL_SRGB8_ALPHA8, GL12.GL_RGB10, GL11.GL_RGB5 -> LDR;
                default -> OTHER;
            };
        }
    }

    /**
     * @param readsFromAlt buffers whose alt half the pass reads; it draws into the half it does not read
     * @param draws        buffers its fragment program draws into, none for the final pass and compute-only slots
     * @param whole        whether what it draws replaces all there was: it is not blended, and not into a part only
     * @param programs     the fragment program, if any, and the computes that run before it
     */
    public record Pass(String name, Set<Integer> readsFromAlt, Set<Integer> draws, boolean whole, List<Program> programs) {
        public Set<Integer> reads() {
            Set<Integer> all = new HashSet<>();
            for (var program : programs) all.addAll(program.reads());
            return all;
        }

        public Set<Integer> stores() {
            Set<Integer> all = new HashSet<>();
            for (var program : programs) all.addAll(program.stores());
            return all;
        }

        public boolean shadowMaps() {
            return programs.stream().anyMatch(Program::shadowMaps);
        }
    }

    /**
     * @param compute    false for the program that draws the pass
     * @param reads      buffers it samples or loads as images, without those a pack texture stands in for
     * @param stores     buffers it writes as images
     * @param shadowMaps whether it reads the shadow maps
     * @param storage    what it does to the shader storage buffers
     * @param functions  the functions its code can reach
     */
    public record Program(boolean compute, Set<Integer> reads, Set<Integer> stores, boolean shadowMaps,
                          GlslReach.Storage storage, Set<String> functions) {
    }

    public Format format(int buffer) {
        return formats.getOrDefault(buffer, Format.OTHER);
    }

    /**
     * What the pass at {@code index} reads from the alt halves, by what Iris recorded for each. A compute-only slot has
     * none recorded, but it cannot flip anything either, so it reads what the next drawing pass reads; past the last
     * one, what the final pass reads.
     */
    public static <S> @Nullable S readsFromAltAt(List<? extends @Nullable S> recorded, int index,
                                                 @Nullable S finalReads) {
        for (int i = index; i < recorded.size(); i++) {
            S reads = recorded.get(i);
            if (reads != null) return reads;
        }
        return finalReads;
    }
}
