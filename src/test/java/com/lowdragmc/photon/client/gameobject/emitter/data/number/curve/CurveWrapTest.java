package com.lowdragmc.photon.client.gameobject.emitter.data.number.curve;

import com.lowdragmc.lowdraglib2.registry.AutoRegistry;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

class CurveWrapTest {
    private static final float EPS = 1e-4f;

    @BeforeAll
    static void initNumberFunctionRegistry() {
        if (PhotonRegistries.NUMBER_FUNCTIONS == null) {
            PhotonRegistries.NUMBER_FUNCTIONS = AutoRegistry.LDLibRegisterClient.create(
                    ResourceLocation.fromNamespaceAndPath("photon", "number_function"),
                    NumberFunction.class, AutoRegistry::noArgsCreator);
        }
    }

    /** A straight line from (x0, y0) to (x1, y1), handles on the thirds. */
    private static ECBCurves line(float x0, float y0, float x1, float y1) {
        float dx = x1 - x0, dy = y1 - y0;
        return new ECBCurves(x0, y0, x0 + dx / 3f, y0 + dy / 3f, x0 + dx * 2f / 3f, y0 + dy * 2f / 3f, x1, y1);
    }

    @Test
    void wrapIsRelativeToTheFirstAndLastKey() {
        // keyed span [0.25, 0.75], length 0.5
        assertEquals(0.375f, CurveWrap.Loop.wrap(0.875f, 0.25f, 0.75f), EPS);
        assertEquals(0.25f, CurveWrap.Loop.wrap(1.25f, 0.25f, 0.75f), EPS);
        assertEquals(0.625f, CurveWrap.Loop.wrap(0.125f, 0.25f, 0.75f), EPS);
        assertEquals(0.625f, CurveWrap.PingPong.wrap(0.875f, 0.25f, 0.75f), EPS);
        assertEquals(0.25f, CurveWrap.PingPong.wrap(1.25f, 0.25f, 0.75f), EPS);
        assertEquals(0.375f, CurveWrap.PingPong.wrap(0.125f, 0.25f, 0.75f), EPS);
        assertEquals(0.75f, CurveWrap.PingPong.wrap(-0.25f, 0.25f, 0.75f), EPS);
        // a span that is not a binary fraction
        assertEquals(0.3f, CurveWrap.Loop.wrap(0.7f, 0.2f, 0.6f), EPS);
        assertEquals(0.5f, CurveWrap.PingPong.wrap(0.7f, 0.2f, 0.6f), EPS);
        assertEquals(1.7f, CurveWrap.Clamp.wrap(1.7f, 0.2f, 0.6f));
        assertEquals(-3f, CurveWrap.Clamp.wrap(-3f, 0.2f, 0.6f));
    }

    @Test
    void aCurveWithoutSegmentsSamplesTheFlatDefault() {
        var empty = new ECBCurves(new float[0]);
        assertEquals(0.5f, empty.getCurveY(0.3f), EPS);
        assertEquals(0.5f, empty.getCurveY(4f, CurveWrap.Loop, CurveWrap.PingPong), EPS);
    }

    @Test
    void anUnknownWrapModeClamps() {
        var curves = line(0.25f, 0.2f, 0.75f, 0.8f);
        assertEquals(0.2f, curves.getCurveY(0f, null, null), EPS);
        assertEquals(0.8f, curves.getCurveY(1f, null, null), EPS);

        var curve = new Curve(0, 1, 0, 1, 0.5f, "", "");
        curve.setPreWrap(null);
        curve.setPostWrap(null);
        curve.afterDeserialize();
        assertEquals(CurveWrap.Clamp, curve.getPreWrap());
        assertEquals(CurveWrap.Clamp, curve.getPostWrap());
        var random = new RandomCurve(0, 1, 0, 1, 0.5f, "", "");
        random.setPreWrap(null);
        random.afterDeserialize();
        assertEquals(CurveWrap.Clamp, random.getPreWrap());
    }

    @Test
    void wrapStaysInsideTheSpanFarFromIt() {
        for (float x = -50f; x <= 50f; x += 0.37f) {
            for (var mode : new CurveWrap[]{CurveWrap.Loop, CurveWrap.PingPong}) {
                float w = mode.wrap(x, 0.25f, 0.75f);
                assertTrue(w >= 0.25f && w <= 0.75f, mode + " at " + x + " gave " + w);
            }
        }
    }

    @Test
    void aSpanOfZeroLengthDoesNotWrap() {
        assertEquals(2f, CurveWrap.Loop.wrap(2f, 0.5f, 0.5f));
        assertEquals(-2f, CurveWrap.PingPong.wrap(-2f, 0.5f, 0.5f));
        assertTrue(Float.isNaN(CurveWrap.Loop.wrap(Float.NaN, 0f, 1f)));
    }

    @Test
    void curveWithKeysAwayFromTheEnds() {
        var curves = line(0.25f, 0f, 0.75f, 1f);
        // clamp holds the end keys, as the curve always did
        assertEquals(0f, curves.getCurveY(0.1f, CurveWrap.Clamp, CurveWrap.Clamp), EPS);
        assertEquals(1f, curves.getCurveY(0.9f, CurveWrap.Clamp, CurveWrap.Clamp), EPS);

        assertEquals(0.3f, curves.getCurveY(0.9f, CurveWrap.Clamp, CurveWrap.Loop), EPS);
        assertEquals(0.7f, curves.getCurveY(0.9f, CurveWrap.Clamp, CurveWrap.PingPong), EPS);
        assertEquals(0.7f, curves.getCurveY(0.1f, CurveWrap.Loop, CurveWrap.Clamp), EPS);
        assertEquals(0.3f, curves.getCurveY(0.1f, CurveWrap.PingPong, CurveWrap.Clamp), EPS);

        // far outside on both sides
        assertEquals(0.5f, curves.getCurveY(-1f, CurveWrap.Loop, CurveWrap.Clamp), EPS);
        assertEquals(0.5f, curves.getCurveY(-1f, CurveWrap.PingPong, CurveWrap.Clamp), EPS);
        assertEquals(0.5f, curves.getCurveY(2f, CurveWrap.Clamp, CurveWrap.Loop), EPS);
        assertEquals(0.5f, curves.getCurveY(2f, CurveWrap.Clamp, CurveWrap.PingPong), EPS);

        // pre wrap only acts before the first key, post wrap only after the last
        assertEquals(1f, curves.getCurveY(0.9f, CurveWrap.Loop, CurveWrap.Clamp), EPS);
        assertEquals(0f, curves.getCurveY(0.1f, CurveWrap.Clamp, CurveWrap.Loop), EPS);
        assertEquals(0.5f, curves.getCurveY(0.5f, CurveWrap.PingPong, CurveWrap.Loop), EPS);
    }

    @Test
    void curveSamplesThroughItsWrapModes() {
        var curve = new Curve(0, 10, 0, 10, "t", "v", line(0.25f, 0f, 0.75f, 1f));
        assertEquals(10f, curve.get(1.25f, () -> 0f), EPS);
        curve.setPostWrap(CurveWrap.Loop);
        // 1.25 -> 0.25 + (1.0 mod 0.5)
        assertEquals(0f, curve.get(1.25f, () -> 0f), EPS);
        curve.setPostWrap(CurveWrap.PingPong);
        // 1.25 -> one span forward and one back
        assertEquals(0f, curve.get(1.25f, () -> 0f), EPS);
        // 1.1 -> 0.85 into the span: back from its end to 0.4
        assertEquals(3f, curve.get(1.1f, () -> 0f), EPS);

        var copy = curve.copy();
        assertEquals(CurveWrap.PingPong, copy.getPostWrap());
        assertEquals(CurveWrap.Clamp, copy.getPreWrap());
    }

    @Test
    void clampReproducesTheUnwrappedCurve() {
        var curves = new ECBCurves(0.1f, 0.2f, 0.2f, 0.9f, 0.4f, 0.1f, 0.6f, 0.7f,
                0.6f, 0.7f, 0.7f, 0.3f, 0.8f, 0.5f, 0.9f, 0.4f);
        var curve = new Curve(0, 1, 0, 1, "t", "v", curves);
        for (float t = -0.5f; t <= 1.5f; t += 0.01f) {
            assertEquals(curves.getCurveY(t), curve.get(t, () -> 0f), 0f, "t = " + t);
        }
    }

    @Test
    void randomCurveBlendsFromATowardB() {
        // A rises, B falls: they cross at 0.5
        var rc = new RandomCurve(0, 1, 0, 1, "t", "v", line(0, 0, 1, 1), line(0, 1, 1, 0));
        assertFalse(rc.isEnvelope(), "a new random curve blends as Unity does");
        // a particle with a low random value stays near its curve A on both sides of the crossing
        assertEquals(0.3f, rc.get(0.25f, () -> 0.1f), EPS);
        assertEquals(0.7f, rc.get(0.75f, () -> 0.1f), EPS);
        assertEquals(0.25f, rc.get(0.25f, () -> 0f), EPS);
        assertEquals(0.25f, rc.get(0.75f, () -> 1f), EPS);
    }

    @Test
    void envelopeKeepsTheBandBetweenTheCurves() {
        var rc = new RandomCurve(0, 1, 0, 1, "t", "v", line(0, 0, 1, 1), line(0, 1, 1, 0));
        rc.setEnvelope(true);
        // the same random value keeps its place in the band, so it moves onto the other curve past the crossing
        assertEquals(0.3f, rc.get(0.25f, () -> 0.1f), EPS);
        assertEquals(0.3f, rc.get(0.75f, () -> 0.1f), EPS);
        var copy = (RandomCurve) rc.copy();
        assertTrue(copy.isEnvelope());
        assertEquals(0.3f, copy.get(0.75f, () -> 0.1f), EPS);
    }

    @Test
    void randomCurveScalesBetweenLowerAndUpper() {
        var rc = new RandomCurve(0, 10, 2, 6, "t", "v", line(0, 0, 1, 1), line(0, 1, 1, 0));
        // y = 0.75 + 0.5 * (0.25 - 0.75) = 0.5 -> 2 + 4 * 0.5
        assertEquals(4f, rc.get(0.75f, () -> 0.5f), EPS);
    }

    @Test
    void equalCurvesDrawNoRandomValue() {
        var draws = new AtomicInteger();
        for (boolean envelope : new boolean[]{false, true}) {
            var rc = new RandomCurve(0, 1, 0, 1, "t", "v", line(0, 0.4f, 1, 0.4f), line(0, 0.4f, 1, 0.4f));
            rc.setEnvelope(envelope);
            assertEquals(0.4f, rc.get(0.5f, () -> {
                draws.incrementAndGet();
                return 0.9f;
            }), EPS);
        }
        assertEquals(0, draws.get());
    }

    /** RandomCurve.get as Photon sampled it before random curves could blend across (843911e), verbatim. */
    private static float oldSample(RandomCurve rc, float t, Supplier<Float> lerp) {
        var a = rc.getCurves0().getCurveY(t);
        var b = rc.getCurves1().getCurveY(t);
        var randomY = a == b ? a : (Math.min(a, b) + lerp.get() * Math.abs(a - b));
        return rc.getLower() + (rc.getUpper() - rc.getLower()) * randomY;
    }

    private static List<RandomCurve> oldShapes() {
        var touching = new ECBCurves(0, 0.2f, 1f / 6f, 0.2f, 1f / 3f, 0.6f, 0.5f, 0.6f,
                0.5f, 0.6f, 2f / 3f, 0.6f, 5f / 6f, 0.9f, 1, 0.9f);
        return List.of(
                new RandomCurve(0, 1, 0, 1, "t", "v", line(0, 0, 1, 1), line(0, 1, 1, 0)),
                new RandomCurve(-5, 5, -2, 3, "t", "v", line(0, 0.9f, 1, 0.7f), line(0, 0.1f, 1, 0.3f)),
                new RandomCurve(0, 10, 1, 9, "t", "v", touching, line(0.25f, 0.6f, 0.75f, 0.6f)));
    }

    @Test
    void envelopeSamplesBitForBitAsBefore() {
        float[] randoms = {0f, 0.1f, 0.37f, 0.5f, 0.999f, 1f};
        for (var rc : oldShapes()) {
            rc.setEnvelope(true);
            for (float t = -0.5f; t <= 1.5f; t += 0.01f) {
                for (float r : randoms) {
                    var now = new AtomicInteger();
                    var before = new AtomicInteger();
                    float sampled = rc.get(t, () -> {
                        now.incrementAndGet();
                        return r;
                    });
                    float expected = oldSample(rc, t, () -> {
                        before.incrementAndGet();
                        return r;
                    });
                    assertEquals(0, Float.compare(expected, sampled), "t = " + t + ", r = " + r);
                    assertEquals(before.get(), now.get(), "random draws at t = " + t);
                }
            }
        }
    }

    @Test
    void clampIsTheOldCurveForEveryX() {
        var curves = line(0.25f, 0.1f, 0.75f, 0.9f);
        float[] xs = {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.MAX_VALUE, -Float.MAX_VALUE,
                -0f, 0f, 1f, 0.25f, 0.75f, Math.nextUp(0.75f), Math.nextDown(0.25f), 1e30f, -1e30f};
        for (float x : xs) {
            assertEquals(0, Float.compare(curves.getCurveY(x), curves.getCurveY(x, CurveWrap.Clamp, CurveWrap.Clamp)), "x = " + x);
        }
    }

    @Test
    void wrapAtWholeSpansFromTheKeys() {
        // span [0.25, 0.75]: one whole span past either end lands on a key
        assertEquals(0.25f, CurveWrap.Loop.wrap(1.25f, 0.25f, 0.75f));
        assertEquals(0.25f, CurveWrap.Loop.wrap(-0.25f, 0.25f, 0.75f));
        assertEquals(0.25f, CurveWrap.PingPong.wrap(1.25f, 0.25f, 0.75f));
        assertEquals(0.75f, CurveWrap.PingPong.wrap(-0.25f, 0.25f, 0.75f));
        var curves = line(0.25f, 0f, 0.75f, 1f);
        // the end keys themselves are inside the span: no wrap there
        assertEquals(1f, curves.getCurveY(0.75f, CurveWrap.Loop, CurveWrap.Loop), EPS);
        assertEquals(0f, curves.getCurveY(0.25f, CurveWrap.PingPong, CurveWrap.PingPong), EPS);
        // just past the last key a loop starts over, a ping-pong turns back
        assertEquals(0f, curves.getCurveY(Math.nextUp(0.75f), CurveWrap.Clamp, CurveWrap.Loop), EPS);
        assertEquals(1f, curves.getCurveY(Math.nextUp(0.75f), CurveWrap.Clamp, CurveWrap.PingPong), EPS);
    }

    @Test
    void wrapOfNonFiniteXHoldsTheEndKeys() {
        var curves = line(0.25f, 0.1f, 0.75f, 0.9f);
        for (var mode : new CurveWrap[]{CurveWrap.Loop, CurveWrap.PingPong}) {
            assertEquals(0.9f, curves.getCurveY(Float.POSITIVE_INFINITY, mode, mode), EPS, mode + " +inf");
            assertEquals(0.1f, curves.getCurveY(Float.NEGATIVE_INFINITY, mode, mode), EPS, mode + " -inf");
            assertEquals(0, Float.compare(curves.getCurveY(Float.NaN), curves.getCurveY(Float.NaN, mode, mode)), mode + " NaN");
        }
    }

    @Test
    void wrapOfHugeXStaysInsideTheSpan() {
        float[] xs = {1e6f + 0.3f, 1e9f, 1e20f, Float.MAX_VALUE, -1e20f, -Float.MAX_VALUE, Math.nextUp(1e7f)};
        for (var mode : new CurveWrap[]{CurveWrap.Loop, CurveWrap.PingPong}) {
            for (float x : xs) {
                float w = mode.wrap(x, 0.2f, 0.6f);
                assertTrue(w >= 0.2f && w <= 0.6f, mode + " at " + x + " gave " + w);
            }
        }
    }

    @Test
    void aSingleKeyHasNothingToRepeat() {
        // one zero-width segment: a step at 0.5
        var step = new ECBCurves(0.5f, 0.2f, 0.5f, 0.2f, 0.5f, 0.8f, 0.5f, 0.8f);
        for (float x : new float[]{-3f, 0f, 0.25f, 0.5f, 0.75f, 1f, 7f}) {
            assertEquals(0, Float.compare(step.getCurveY(x), step.getCurveY(x, CurveWrap.Loop, CurveWrap.PingPong)), "x = " + x);
        }
    }

    @Test
    void envelopeTakesPartInEquality() {
        var a = new RandomCurve(0, 1, 0, 1, "t", "v", line(0, 0, 1, 1), line(0, 1, 1, 0));
        var b = (RandomCurve) a.copy();
        assertEquals(a, b);
        b.setEnvelope(true);
        assertNotEquals(a, b);
        b.setEnvelope(false);
        b.setPostWrap(CurveWrap.Loop);
        assertNotEquals(a, b);
    }

    @Test
    void randomCurveWrapsBothCurves() {
        var rc = new RandomCurve(0, 1, 0, 1, "t", "v", line(0.25f, 0f, 0.75f, 1f), line(0.25f, 1f, 0.75f, 0f));
        rc.setPostWrap(CurveWrap.Loop);
        rc.setPreWrap(CurveWrap.PingPong);
        // 0.9 loops to 0.4: A = 0.3, B = 0.7
        assertEquals(0.3f, rc.sampleY0(0.9f), EPS);
        assertEquals(0.7f, rc.sampleY1(0.9f), EPS);
        assertEquals(0.3f, rc.get(0.9f, () -> 0f), EPS);
        // 0.1 ping-pongs to 0.4 as well
        assertEquals(0.7f, rc.get(0.1f, () -> 1f), EPS);
        var copy = (RandomCurve) rc.copy();
        assertEquals(CurveWrap.Loop, copy.getPostWrap());
        assertEquals(CurveWrap.PingPong, copy.getPreWrap());
    }
}
