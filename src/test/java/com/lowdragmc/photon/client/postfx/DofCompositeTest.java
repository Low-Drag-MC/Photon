package com.lowdragmc.photon.client.postfx;

import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** dof_composite.fsh on the CPU: each helper is the GLSL it names, and the lockstep test keeps them in step. */
class DofCompositeTest {
    private static final float NEAR = 0.05f;
    private static final float FAR = 768f;

    private static String shader() throws IOException {
        try (InputStream in = Objects.requireNonNull(DofCompositeTest.class.getResourceAsStream(
                "/assets/photon/shaders/core/postfx/dof_composite.fsh"), "dof_composite.fsh missing")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** linearize */
    private static float linearize(float depth) {
        return (NEAR * FAR) / (NEAR + depth * (FAR - NEAR));
    }

    /** main's circle of confusion, the depths already linear */
    private static float coc(float z, float focusDistance, float autofocus, float focusRange, boolean lens) {
        float focus = focusDistance >= 0f ? focusDistance : autofocus;
        float off = Math.abs(z - focus);
        if (lens) off /= Math.max(z, 0.01f);
        return Math.clamp(off / Math.max(focusRange, 0.0001f), 0f, 1f);
    }

    @Test
    void theHelpersAreWhatTheShaderSays() throws IOException {
        var fsh = shader();
        for (var line : List.of(
                "return (Near * Far) / (Near + depth * (Far - Near));",
                "float focus = FocusDistance >= 0.0 ? FocusDistance : linearize(texture(DepthSampler, Center).r);",
                "float off = abs(z - focus);",
                "if (Lens > 0.5) {",
                "off /= max(z, 0.01);",
                "float coc = clamp(off / max(FocusRange, 0.0001), 0.0, 1.0);")) {
            assertTrue(fsh.contains(line), line);
        }
    }

    /** What a reverse-Z depth buffer stores for a point {@code distance} straight ahead, in the device's clip range. */
    private static float stored(float distance, boolean zeroToOne) {
        var projection = new Matrix4f().setPerspective((float) Math.toRadians(70), 16 / 9f, FAR, NEAR, zeroToOne);
        var clip = projection.transform(new Vector4f(0, 0, -distance, 1));
        float ndcZ = clip.z / clip.w;
        return zeroToOne ? ndcZ : ndcZ * 0.5f + 0.5f;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void linearizeUndoesTheReversedDepth(boolean zeroToOne) {
        assertEquals(NEAR, linearize(1f), 1e-6f, "depth 1 is the near plane");
        assertEquals(FAR, linearize(0f), 1e-2f, "depth 0 is the far plane");
        for (float distance : new float[]{0.05f, 0.5f, 3f, 16f, 64f, 200f, 700f}) {
            float found = linearize(stored(distance, zeroToOne));
            assertEquals(distance, found, distance * 1e-3f, "at " + distance);
        }
    }

    @Test
    void aSetFocusDistanceOverridesTheAutofocus() {
        assertEquals(0f, coc(12f, 12f, 3f, 8f, false), 0f);
        assertEquals(1f, coc(3f, 12f, 3f, 8f, false), 0f);
        // below 0 the depth under Center is the focus
        assertEquals(0f, coc(3f, -1f, 3f, 8f, false), 0f);
        assertEquals(0.5f, coc(7f, -1f, 3f, 8f, false), 1e-6f);
    }

    @Test
    void theLensMeasuresTheOffsetAsAShareOfTheDepth() {
        // the same 4 blocks off the focus blur less the further out they are
        float close = coc(6f, 2f, 0f, 1f, true);
        float far = coc(104f, 100f, 0f, 1f, true);
        assertEquals(4f / 6f, close, 1e-6f);
        assertEquals(4f / 104f, far, 1e-6f);
        assertTrue(far < close);
        // without it both are the full 4 blocks
        assertEquals(coc(6f, 2f, 0f, 8f, false), coc(104f, 100f, 0f, 8f, false), 0f);
        // a zero range still divides
        assertEquals(1f, coc(5f, 4f, 0f, 0f, true), 0f);
    }
}
