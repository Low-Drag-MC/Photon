package com.lowdragmc.photon.client.gameobject.emitter.data.number.curve;

import com.lowdragmc.lowdraglib2.registry.AutoRegistry;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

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
