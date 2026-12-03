package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.math.Range;
import com.lowdragmc.lowdraglib2.registry.AutoRegistry;
import com.lowdragmc.lowdraglib2.registry.LDLRegistry;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunctionConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests covering native bug fixes in Photon data settings (A8, B1, B3, B4, B5, C2).
 */
class NativeBugFixesTest {

    @BeforeAll
    static void initNumberFunctionRegistry() {
        if (PhotonRegistries.NUMBER_FUNCTIONS == null) {
            PhotonRegistries.NUMBER_FUNCTIONS = AutoRegistry.LDLibRegisterClient.create(
                    ResourceLocation.fromNamespaceAndPath("photon", "number_function"),
                    NumberFunction.class, AutoRegistry::noArgsCreator);
        }
        if (PhotonRegistries.FX_OBJECTS == null) {
            PhotonRegistries.FX_OBJECTS = new LDLRegistry.String<>(
                    ResourceLocation.fromNamespaceAndPath("photon", "fx_object"));
        }
    }

    @Test
    void curveAndRandomCurveCopyPreserveLockControlPoint() {
        var curve = new Curve(0, 1, 0, 1, 0.5f, "t", "v");
        curve.setLockControlPoint(false);
        var curveCopy = curve.copy();
        assertFalse(curveCopy.isLockControlPoint());

        var randomCurve = new RandomCurve(0, 1, 0, 1, 0.5f, "t", "v");
        randomCurve.setLockControlPoint(false);
        var randomCurveCopy = (RandomCurve) randomCurve.copy();
        assertFalse(randomCurveCopy.isLockControlPoint());
    }

    @Test
    void forceOverLifetimeDefaultsToAccelerationAndNullGuardsRuntimeMode() {
        var setting = new ForceOverLifetimeSetting();
        assertEquals(ForceOverLifetimeSetting.Mode.Acceleration, setting.getMode());

        var runtime = setting.createRuntime();
        assertEquals(ForceOverLifetimeSetting.Mode.Acceleration, runtime.getMode());

        setting.setMode(ForceOverLifetimeSetting.Mode.Velocity);
        assertEquals(ForceOverLifetimeSetting.Mode.Velocity, runtime.getMode());

        setting.setMode(null);
        assertEquals(ForceOverLifetimeSetting.Mode.Acceleration, runtime.getMode());
    }

    @Test
    void inheritVelocitySamplesParticleLifetimeAndPerParticleRandom() {
        var setting = new InheritVelocitySetting();
        setting.setEnable(true);
        // Linear curve from 0 at t=0 to 2 at t=1
        setting.setMultiply(new Curve(0, 2, 0, 2, "lifetime", "mul",
                new ECBCurves(0, 0, 1f / 3f, 1f / 3f, 2f / 3f, 2f / 3f, 1, 1)));
        var runtime = setting.createRuntime();

        var emitter = stubEmitter(new Vector3f(1, 0, 0), 0.1f);
        var pEarly = new StubParticle(0.25f, 1L);
        var pLate = new StubParticle(0.75f, 2L);

        // Must sample particle.getT() (0.25 -> 0.5, 0.75 -> 1.5), NOT emitter.getT() (0.1 -> 0.2)
        assertEquals(0.5f, runtime.getVelocity(pEarly, emitter).x, 1e-5f);
        assertEquals(1.5f, runtime.getVelocity(pLate, emitter).x, 1e-5f);

        // Per-particle memRandom: two particles with different seeds sample distinct multipliers
        setting.setMultiply(new RandomConstant(0f, 10f));
        float v1 = runtime.getVelocity(pEarly, emitter).x;
        float v2 = runtime.getVelocity(pLate, emitter).x;
        assertNotEquals(v1, v2, 1e-4f);
        // Same particle keeps its memoized random
        assertEquals(v1, runtime.getVelocity(pEarly, emitter).x, 1e-6f);
    }

    @Test
    void lifetimeByEmitterSpeedAvoidsDoubleTruncation() {
        var setting = new LifetimeByEmitterSpeedSetting();
        setting.setEnable(true);
        setting.setSpeedRange(Range.of(0f, 20f));
        setting.setMultiplier(NumberFunction.constant(2.0f));
        var runtime = setting.createRuntime();

        var emitter = stubEmitter(new Vector3f(0.5f, 0, 0), 0f);
        var particle = new StubParticle(0f, 1L);
        // 1.8f * 2.0f = 3.6f preserved exactly as float (no int truncation)
        assertEquals(3.6f, runtime.getLifetime(particle, emitter, 1.8f), 1e-5f);
        // Infinite (<= 0) stays infinite
        assertEquals(0f, runtime.getLifetime(particle, emitter, 0f), 1e-5f);
    }

    @Test
    void physicsSettingCurvesUseLifetimeXAxis() throws Exception {
        for (var fieldName : new String[]{"friction", "collidedFriction", "bounceChance", "bounceRate", "bounceSpreadRate"}) {
            var field = PhysicsSetting.class.getDeclaredField(fieldName);
            var cfg = field.getAnnotation(NumberFunctionConfig.class);
            assertNotNull(cfg, "missing @NumberFunctionConfig on " + fieldName);
            assertEquals("lifetime", cfg.curveConfig().xAxis(), fieldName + " xAxis should match particle.getT()");
        }
        var gravityField = ParticleConfig.class.getDeclaredField("gravityModifier");
        var gravityCfg = gravityField.getAnnotation(NumberFunctionConfig.class);
        assertNotNull(gravityCfg, "missing @NumberFunctionConfig on ParticleConfig.gravityModifier");
        assertEquals("duration", gravityCfg.curveConfig().xAxis());
        assertTrue(new PhysicsSetting().skipDisableSerialize());
    }

    @Test
    void noiseRotationAppliesToZRollAxisNotX() {
        var setting = new NoiseSetting();
        setting.setEnable(true);
        setting.setFrequency(2.5f);
        setting.setRotation(NumberFunction.constant(90f));
        var runtime = setting.createRuntime();

        var stub = new StubParticle(0.37f, 12345L);
        var rot = runtime.getRotation(stub, 0f);
        assertEquals(0f, rot.x, 1e-6f);
        assertEquals(0f, rot.y, 1e-6f);
        assertNotEquals(0f, rot.z, "Z roll rotation should be non-zero for active noise");
    }

    @Test
    void ecbCurvesRespectControlPointXIn2DEvaluation() {
        var earlyRise = new ECBCurves(0, 0, 0.05f, 1f, 0.05f, 1f, 1, 1);
        var lateRise = new ECBCurves(0, 0, 0.95f, 0f, 0.95f, 0f, 1, 1);
        float yEarly = earlyRise.getCurveY(0.5f);
        float yLate = lateRise.getCurveY(0.5f);
        assertTrue(yEarly > 0.75f, "early-X handles should bend curve upward at x=0.5, got " + yEarly);
        assertTrue(yLate < 0.25f, "late-X handles should bend curve downward at x=0.5, got " + yLate);
    }

    private static IParticleEmitter stubEmitter(Vector3f velocity, float emitterT) {
        return (IParticleEmitter) Proxy.newProxyInstance(
                IParticleEmitter.class.getClassLoader(),
                new Class<?>[]{IParticleEmitter.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getVelocity" -> new Vector3f(velocity);
                    case "getT" -> emitterT;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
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
