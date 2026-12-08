package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.lowdragmc.lowdraglib2.math.Interpolations;
import com.lowdragmc.lowdraglib2.math.curve.ExplicitCubicBezierCurve2;
import com.mojang.serialization.Dynamic;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class LegacyCurvesTest {

    /** ExplicitCubicBezierCurve2.getPoint before LDLib2 2.2.48.1. */
    private static float oldY(float[] v, float t) {
        if (v[2] == v[0]) return v[3] > v[1] ? v[1] : v[7];
        if (v[4] == v[6]) return v[5] > v[7] ? v[7] : v[1];
        return (float) Interpolations.CubicBezier(t, v[1], v[3], v[5], v[7]);
    }

    private static float newY(float[] v, float t) {
        return new ExplicitCubicBezierCurve2(new Vector2f(v[0], v[1]), new Vector2f(v[2], v[3]),
                new Vector2f(v[4], v[5]), new Vector2f(v[6], v[7])).getPoint(t).y;
    }

    private static float[] randomSegment(Random random) {
        float scale = switch (random.nextInt(4)) {
            case 0 -> 1f;
            case 1 -> 100f;
            case 2 -> 100000f;
            default -> 0.001f;
        };
        float p0x = random.nextInt(3) == 0 ? 0f : (random.nextFloat() - 0.5f) * scale;
        float dx = (0.01f + random.nextFloat()) * scale;
        float p1x = p0x + dx;
        float[] v = {p0x, y(random, scale), p0x + random.nextFloat() * dx, y(random, scale),
                p0x + random.nextFloat() * dx, y(random, scale), p1x, y(random, scale)};
        switch (random.nextInt(6)) {
            case 0 -> v[2] = v[0];
            case 1 -> {
                v[2] = v[0];
                v[3] = v[1];
            }
            case 2 -> v[4] = v[6];
            case 3 -> {
                v[4] = v[6];
                v[5] = v[7];
            }
            default -> {
            }
        }
        return v;
    }

    private static float y(Random random, float scale) {
        return random.nextInt(5) == 0 ? 0f : (random.nextFloat() - 0.5f) * scale;
    }

    @Test
    void normalizedSegmentsEvaluateAsTheOldCurveDid() {
        var random = new Random(42);
        for (int i = 0; i < 20000; i++) {
            float[] original = randomSegment(random);
            float[] fixed = original.clone();
            LegacyCurves.normalize(fixed);
            float magnitude = Math.max(1f, Math.max(Math.max(Math.abs(original[1]), Math.abs(original[3])),
                    Math.max(Math.abs(original[5]), Math.abs(original[7]))));
            for (int k = 0; k <= 16; k++) {
                float t = k / 16f;
                float expected = oldY(original, t);
                float actual = newY(fixed, t);
                assertEquals(expected, actual, magnitude * 1e-4f,
                        "segment " + java.util.Arrays.toString(original) + " at t=" + t);
            }
        }
    }

    @Test
    void stepNudgeSurvivesLargeValuesAndStaysANormalFloat() {
        float[] large = {0f, 100000f, 0f, 100000f, 0.5f, 3f, 1f, 7f};
        assertTrue(LegacyCurves.normalize(large));
        assertNotEquals(100000f, large[3]);
        assertEquals(7f, newY(large, 0.5f));

        float[] zero = {0f, 0f, 0f, 0f, 0.5f, 3f, 1f, 7f};
        assertTrue(LegacyCurves.normalize(zero));
        assertTrue(Math.abs(zero[3]) >= Float.MIN_NORMAL, "nudge must not be a denormal: " + zero[3]);
        assertEquals(7f, newY(zero, 0f));
    }

    @Test
    void normalizingTwiceChangesNothing() {
        var random = new Random(7);
        for (int i = 0; i < 2000; i++) {
            float[] v = randomSegment(random);
            LegacyCurves.normalize(v);
            float[] again = v.clone();
            assertFalse(LegacyCurves.normalize(again), java.util.Arrays.toString(v));
            assertArrayEquals(v, again);
        }
    }

    private static ListTag seg(float... v) {
        var list = new ListTag();
        for (float f : v) list.add(FloatTag.valueOf(f));
        return list;
    }

    private static CompoundTag curveData(ListTag... segments) {
        var curves = new ListTag();
        for (var s : segments) curves.add(s);
        var data = new CompoundTag();
        data.putFloat("min", 0);
        data.putFloat("max", 1);
        data.putFloat("lower", 0);
        data.putFloat("upper", 1);
        data.put("curves", curves);
        return data;
    }

    @Test
    void unwrappedCurveTextureCurvesAreNormalized() {
        var curveTexture = new ListTag();
        curveTexture.add(curveData(seg(0f, 0f, 0.05f, 1f, 0.95f, 0f, 1f, 1f)));
        var data = new CompoundTag();
        data.put("curveTexture", curveTexture);
        var material = new CompoundTag();
        material.putString("type", "custom_shader");
        material.put("data", data);

        var fixed = (CompoundTag) LegacyCurves.normalizeTree(new Dynamic<>(NbtOps.INSTANCE, material)).getValue();
        var segment = fixed.getCompoundOrEmpty("data").getListOrEmpty("curveTexture").getCompoundOrEmpty(0)
                .getListOrEmpty("curves").getListOrEmpty(0);
        assertEquals(1f / 3f, segment.getFloatOr(2, 0f), 1e-6f);
        assertEquals(2f / 3f, segment.getFloatOr(4, 0f), 1e-6f);
    }

    @Test
    void resourcesUpgradeOnceAndKeepNewCurvesAsAuthored() {
        var legacy = new CompoundTag();
        var curveTexture = new ListTag();
        curveTexture.add(curveData(seg(0f, 0f, 0.05f, 1f, 0.95f, 0f, 1f, 1f)));
        legacy.put("curveTexture", curveTexture);
        var upgraded = LegacyCurves.upgradeResource(legacy.copy());
        assertEquals(LegacyCurves.FORMAT, upgraded.getIntOr(LegacyCurves.FORMAT_KEY, 0));
        assertEquals(1f / 3f, upgraded.getListOrEmpty("curveTexture").getCompoundOrEmpty(0)
                .getListOrEmpty("curves").getListOrEmpty(0).getFloatOr(2, 0f), 1e-6f);

        var authored = legacy.copy();
        LegacyCurves.stampResource(authored);
        var kept = LegacyCurves.upgradeResource(authored.copy());
        assertEquals(0.05f, kept.getListOrEmpty("curveTexture").getCompoundOrEmpty(0)
                .getListOrEmpty("curves").getListOrEmpty(0).getFloatOr(2, 0f));
    }
}
