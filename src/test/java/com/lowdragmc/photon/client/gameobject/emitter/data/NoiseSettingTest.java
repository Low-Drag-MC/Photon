package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.registry.AutoRegistry;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/** The field noise's outputs, units and defaults against Unity's Noise module. */
class NoiseSettingTest {

    @BeforeAll
    static void initNumberFunctionRegistry() {
        if (PhotonRegistries.NUMBER_FUNCTIONS == null) {
            PhotonRegistries.NUMBER_FUNCTIONS = AutoRegistry.LDLibRegisterClient.create(
                    Identifier.fromNamespaceAndPath("photon", "number_function"),
                    NumberFunction.class, AutoRegistry::noArgsCreator);
        }
    }

    private static Curve line(float from, float to) {
        return new Curve(Math.min(from, to), Math.max(from, to), from, to, "", "",
                new ECBCurves(0, 0, 1f / 3f, 1f / 3f, 2f / 3f, 2f / 3f, 1, 1));
    }

    @Test
    void defaultsAreUnitys() {
        var noise = new NoiseSetting();
        assertFalse(noise.isLegacy());
        assertEquals(0.5f, noise.getFrequency());
        assertTrue(noise.isDamping());
        assertEquals(1, noise.getOctaves());
        assertEquals(0.5f, noise.getOctaveMultiplier());
        assertEquals(2f, noise.getOctaveScale());
        assertEquals(NoiseSetting.Quality.Noise3D, noise.getQuality());
        assertEquals(new Vector3f(1), noise.getStrength().get(0.5f, () -> 0f));
        assertEquals(new Vector3f(1), noise.getPosition().get(0.5f, () -> 0f));
        assertEquals(0f, noise.getRotation().get(0.5f, () -> 0f).floatValue());
        assertEquals(0f, noise.getSize().get(0.5f, () -> 0f).floatValue());
        assertEquals(0f, noise.getScrollSpeed().get(0.5f, () -> 0f).floatValue());
        assertFalse(noise.getRemap().isEnable());
        assertFalse(noise.getRemap().isSeparateAxes());
    }

    /** Switching the remap on must not change the noise: Unity's default curve maps -1..1 onto itself. */
    @Test
    void theDefaultRemapIsTheIdentity() {
        var remap = new NoiseSetting().getRemap();
        for (int axis = 0; axis < 3; axis++) {
            var curve = remap.curve(axis);
            for (float u = 0f; u <= 1f; u += 0.125f) {
                assertEquals(2f * u - 1f, curve.get(u, () -> 0f).floatValue(), 1e-5f, "axis " + axis + " at " + u);
            }
        }
    }

    @Test
    void separateAxesGivesYAndZTheirOwnRemap() {
        var remap = new NoiseSetting().getRemap();
        var y = line(0.25f, 0.25f);
        var z = line(-0.5f, -0.5f);
        remap.setRemapCurveY(y);
        remap.setRemapCurveZ(z);
        assertSame(remap.getRemapCurve(), remap.curve(1), "one curve for every axis until the axes are separated");
        assertSame(remap.getRemapCurve(), remap.curve(2));
        remap.setSeparateAxes(true);
        assertSame(remap.getRemapCurve(), remap.curve(0));
        assertSame(y, remap.curve(1));
        assertSame(z, remap.curve(2));
    }

    /**
     * Unity: velocity = 2 * field * strength * position amount * gain blocks per second, the speed modifier aside.
     * A field of (0.5, -0.25, 1) at strength (1, 2, 0.5), position amount (2, 1, 1), frequency 3: damped, then not.
     */
    @Test
    void positionMovesAtTwiceFieldTimesStrengthTimesAmount() {
        var noise = new NoiseSetting();
        noise.setEnable(true);
        noise.setFrequency(3f);
        noise.setStrength(new NumberFunction3(1f, 2f, 0.5f));
        noise.setPosition(new NumberFunction3(2f, 1f, 1f));
        var runtime = noise.createRuntime();
        var particle = new StubParticle(0.4f, 1L);
        var velocity = runtime.getVelocity(particle, 0.4f, 0.5f, -0.25f, 1f).mul(20f);
        assertEquals(2f * 0.5f * 1f * 2f, velocity.x, 1e-6f);
        assertEquals(2f * -0.25f * 2f * 1f, velocity.y, 1e-6f);
        assertEquals(2f * 1f * 0.5f * 1f, velocity.z, 1e-6f);

        noise.setDamping(false);
        // a config edit shows from the next epoch
        RuntimeValue.advance();
        var undamped = runtime.getVelocity(particle, 0.4f, 0.5f, -0.25f, 1f).mul(20f);
        assertEquals(3f * velocity.x, undamped.x, 1e-5f, "undamped, the frequency multiplies the output");
        assertEquals(3f * velocity.y, undamped.y, 1e-5f);
        assertEquals(3f * velocity.z, undamped.z, 1e-5f);
    }

    /** The strength and position curves are read at the given lifetime, which the particle passes as mid-step. */
    @Test
    void curvesAreSampledAtTheGivenLifetime() {
        var noise = new NoiseSetting();
        noise.setEnable(true);
        var ramp = line(0f, 1f);
        noise.setStrength(new NumberFunction3(ramp, ramp, ramp));
        var runtime = noise.createRuntime();
        var particle = new StubParticle(0.9f, 1L);
        assertEquals(2f * 0.25f, runtime.getVelocity(particle, 0.25f, 1f, 1f, 1f).x * 20f, 1e-5f);
        assertEquals(2f * 0.75f, runtime.getVelocity(particle, 0.75f, 1f, 1f, 1f).x * 20f, 1e-5f);
    }

    /** Unity scales rotation and size by the strength too, so a zero strength silences every output. */
    @Test
    void strengthScalesRotationAndSize() {
        var noise = new NoiseSetting();
        noise.setEnable(true);
        noise.setStrength(new NumberFunction3(0.5f, 7f, 3f));
        noise.setRotation(NumberFunction.constant(90f));
        noise.setSize(NumberFunction.constant(0.4f));
        var runtime = noise.createRuntime();
        var particle = new StubParticle(0.5f, 1L);
        assertEquals((float) Math.toRadians(90.0 * 3.0 * -0.5), runtime.getAngularVelocity(particle, 0.5f, -0.5f), 1e-5f,
                "roll in rad/s: field z * strength z * degrees per second");
        assertEquals(0.4f * 0.5f * 0.8f, runtime.getSizeAmount(particle, 0.8f), 1e-6f, "field x * strength x * amount");

        noise.setDamping(false);
        noise.setFrequency(2f);
        RuntimeValue.advance();
        assertEquals((float) Math.toRadians(2.0 * 90.0 * 3.0 * -0.5), runtime.getAngularVelocity(particle, 0.5f, -0.5f), 1e-5f);
        assertEquals(2f * 0.4f * 0.5f * 0.8f, runtime.getSizeAmount(particle, 0.8f), 1e-6f);

        noise.setStrength(new NumberFunction3(0f, 0f, 0f));
        RuntimeValue.advance();
        assertEquals(new Vector3f(), runtime.getVelocity(particle, 0.5f, 1f, 1f, 1f));
        assertEquals(0f, runtime.getAngularVelocity(particle, 0.5f, 1f));
        assertEquals(0f, runtime.getSizeAmount(particle, 1f));
    }

    @Test
    void randomStrengthIsDrawnOncePerParticle() {
        var noise = new NoiseSetting();
        noise.setEnable(true);
        var random = new RandomConstant(1f, 3f);
        noise.setStrength(new NumberFunction3(random, random, random));
        noise.setSize(NumberFunction.constant(0.5f));
        var runtime = noise.createRuntime();
        var particle = new StubParticle(0.5f, 99L);
        var first = runtime.getVelocity(particle, 0.1f, 1f, 1f, 1f);
        assertEquals(first, runtime.getVelocity(particle, 0.9f, 1f, 1f, 1f));
        assertEquals(first.x, first.y);
        assertEquals(first.x, first.z);
        float strength = first.x * 20f / 2f;
        assertTrue(strength >= 1f && strength <= 3f, "within the random range: " + strength);
        assertEquals(0.5f * strength, runtime.getSizeAmount(particle, 1f), 1e-5f, "the size reads the same draw");
    }

    /**
     * Unity splits a step longer than 0.03 s and samples the scroll speed at the end of each piece, over the
     * emitter's duration. A speed of 2t over a 120-tick duration, stepped 1.25 ticks: three pieces of 1/240 s
     * ending at t = 1/288, 2/288 and 3/288 add (2/288 + 4/288 + 6/288) / 48 = 0.000868 blocks.
     */
    @Test
    void scrollIntegratesUnitysSubstepsAlongTheDuration() {
        var noise = new NoiseSetting();
        noise.setEnable(true);
        noise.setScrollSpeed(line(0f, 2f));
        var runtime = noise.createRuntime();
        runtime.advanceScroll(0f, 1.25f, 120f, false, () -> 0f);
        assertEquals(12f / 288f / 48f, runtime.getScrollOffset(1f), 1e-8f);

        runtime.clear();
        runtime.advanceScroll(15f / 120f, 1.25f, 120f, false, () -> 0f);
        float t0 = 15f / 120f, piece = 1.25f / 3f / 120f;
        float expected = (2f * (t0 + piece) + 2f * (t0 + 2 * piece) + 2f * (t0 + 3 * piece)) * (1.25f / 3f / 20f);
        assertEquals(expected, runtime.getScrollOffset(1f), 1e-7f);
    }

    @Test
    void scrollWrapsALoopingDurationAndHoldsTheEndOfAOneShot() {
        var noise = new NoiseSetting();
        noise.setEnable(true);
        noise.setScrollSpeed(line(0f, 2f));
        var looping = noise.createRuntime();
        // one tick is two pieces of 0.025 s: ending at t = 0.875 and at 1, which wraps to 0
        looping.advanceScroll(0.75f, 1f, 4f, true, () -> 0f);
        assertEquals(2f * 0.875f * 0.025f, looping.getScrollOffset(1f), 1e-7f);
        var once = noise.createRuntime();
        once.advanceScroll(0.75f, 1f, 4f, false, () -> 0f);
        assertEquals(2f * 0.875f * 0.025f + 2f * 0.025f, once.getScrollOffset(1f), 1e-7f);

        noise.setScrollSpeed(NumberFunction.constant(2f));
        var constant = noise.createRuntime();
        for (int i = 0; i < 20; i++) constant.advanceScroll(i / 40f, 1f, 40f, true, () -> 0f);
        assertEquals(2f, constant.getScrollOffset(1f), 1e-5f, "2 blocks per second for one second");
    }

    private static final class StubParticle implements IParticle {
        private final float t;
        private final RandomSource rng;
        private final Map<Object, Float> mem = new HashMap<>();

        StubParticle(float t, long seed) {
            this.t = t;
            this.rng = RandomSource.create(seed);
        }

        @Override
        public PhotonFXRenderPass getRenderType() {
            return null;
        }

        @Override
        public RandomSource getRandomSource() {
            return rng;
        }

        @Override
        public boolean isRemoved() {
            return false;
        }

        @Override
        public float getT() {
            return t;
        }

        @Override
        public float getT(float partialTicks) {
            return t;
        }

        @Override
        public float getMemRandom(Object object) {
            return getMemRandom(object, RandomSource::nextFloat);
        }

        @Override
        public float getMemRandom(Object object, Function<RandomSource, Float> randomFunc) {
            return mem.computeIfAbsent(object, k -> randomFunc.apply(rng));
        }

        @Override
        public void updateTick(float dt) {
        }
    }
}
