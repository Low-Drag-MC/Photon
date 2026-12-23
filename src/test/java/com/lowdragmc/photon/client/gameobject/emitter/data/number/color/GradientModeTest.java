package com.lowdragmc.photon.client.gameobject.emitter.data.number.color;

import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.registry.AutoRegistry;
import com.lowdragmc.lowdraglib2.syncdata.AccessorRegistries;
import com.lowdragmc.lowdraglib2.syncdata.accessor.direct.EnumAccessor;
import com.lowdragmc.lowdraglib2.syncdata.accessor.direct.PrimitiveAccessor;
import com.lowdragmc.lowdraglib2.syncdata.accessor.readonly.ValueIOSerializableReadOnlyAccessor;
import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import com.mojang.serialization.Codec;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.utils.ValueIONbt;
import com.lowdragmc.photon.client.fx.timeline.GradientClip;
import com.lowdragmc.photon.client.fx.timeline.property.ColorAnimatedProperty;
import com.lowdragmc.photon.client.fx.timeline.property.ColorPropertyType;
import com.lowdragmc.photon.client.gameobject.emitter.data.ColorOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaRamp;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.gui.editor.resource.GradientResource;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import org.joml.Vector2f;
import org.joml.Vector4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

class GradientModeTest {
    private static final float BYTE = 1 / 255f;
    private static final HolderLookup.Provider PROVIDER = RegistryAccess.EMPTY;

    @BeforeAll
    static void initNumberFunctionRegistry() {
        if (PhotonRegistries.NUMBER_FUNCTIONS == null) {
            PhotonRegistries.NUMBER_FUNCTIONS = AutoRegistry.LDLibRegisterClient.create(
                    Identifier.fromNamespaceAndPath("photon", "number_function"),
                    NumberFunction.class, AutoRegistry::noArgsCreator);
        }
    }

    private static GradientColor gradient(float[][] rgb, float[][] alpha) {
        var gc = new GradientColor();
        gc.getRgbP().clear();
        gc.getAP().clear();
        for (var k : rgb) gc.getRgbP().add(new Vector4f(k[0], k[1], k[2], k[3]));
        for (var k : alpha) gc.getAP().add(new Vector2f(k[0], k[1]));
        return gc;
    }

    private static GradientColor redGreenBlue() {
        return gradient(new float[][]{{0, 1, 0, 0}, {0.5f, 0, 1, 0}, {1, 0, 0, 1}},
                new float[][]{{0, 1}, {0.3f, 0.5f}, {1, 0}});
    }

    private static Vector4f sample(GradientMode mode, GradientColor gc, float t) {
        return mode.sample(gc, t, new Vector4f());
    }

    private static void assertRgb(float r, float g, float b, Vector4f actual, float tolerance, String message) {
        assertEquals(r, actual.x, tolerance, message + " r");
        assertEquals(g, actual.y, tolerance, message + " g");
        assertEquals(b, actual.z, tolerance, message + " b");
    }

    // ---- 8-bit packing ----

    @Test
    void aStretchBetweenKeysOfOneColourKeepsItsBytes() {
        for (int k = 0; k < 256; k++) {
            float v = k / 255f;
            var gc = gradient(new float[][]{{0, v, v, v}, {0.4f, v, v, v}, {1, v, v, v}}, new float[][]{{0, v}, {1, v}});
            int expected = ColorUtils.color(k, k, k, k);
            for (int i = 0; i <= 1000; i++) {
                float t = i / 1000f;
                for (var mode : GradientMode.VALUES) {
                    assertEquals(expected, mode.getColor(gc, t), mode + " colour " + k + " at " + t);
                }
            }
        }
    }

    @Test
    void blendPacksTheLegacyColourButForFloatNoise() {
        var random = new Random(5);
        int raised = 0;
        for (int g = 0; g < 300; g++) {
            int keys = 2 + random.nextInt(3);
            var rgb = new float[keys][];
            var alpha = new float[keys][];
            for (int k = 0; k < keys; k++) {
                float t = k / (keys - 1f);
                rgb[k] = new float[]{t, channel(random), channel(random), channel(random)};
                alpha[k] = new float[]{t, channel(random)};
            }
            var gc = gradient(rgb, alpha);
            for (int i = 0; i <= 200; i++) {
                float t = i / 200f;
                raised += assertLegacyColour(gc, t, GradientMode.Blend.getColor(gc, t), "at " + t);
            }
        }
        assertTrue(raised > 0, "the legacy packing does drop steps on keys of one colour");
    }

    /**
     * {@code ours} is {@code legacy.getColor(t)} but for channels where float noise left the value a hair under a step,
     * which the legacy packing dropped to the step below; returns how many channels that was.
     */
    private static int assertLegacyColour(GradientColor legacy, float t, int ours, String message) {
        int packed = legacy.getColor(t);
        var rgb = legacy.getRGB(t);
        float[] values = {legacy.getAlpha(t), rgb.x, rgb.y, rgb.z};
        int raised = 0;
        for (int c = 0; c < 4; c++) {
            int shift = 24 - 8 * c;
            int l = packed >>> shift & 0xFF, o = ours >>> shift & 0xFF;
            if (o == l) continue;
            raised++;
            assertEquals(l + 1, o, message + ": only ever the step above");
            assertTrue(values[c] * 255f > o - 0x1p-9f, message + ": only where float noise put it under that step");
        }
        return raised;
    }

    /** Half the time a byte a colour picker gives, half the time any float. */
    private static float channel(Random random) {
        return random.nextBoolean() ? random.nextInt(256) / 255f : random.nextFloat();
    }

    // ---- Blend ----

    @Test
    void copyingAGradientOntoItselfKeepsItsStops() {
        var gradient = new GradientColor();
        int rgb = gradient.getRgbP().size(), alpha = gradient.getAP().size();
        GradientMode.copyStops(gradient, gradient);
        assertEquals(rgb, gradient.getRgbP().size());
        assertEquals(alpha, gradient.getAP().size());
        assertTrue(rgb > 0 && alpha > 0);
    }

    @Test
    void blendIsExactlyTheLegacyGradientColorSampling() {
        var gc = gradient(new float[][]{{0.1f, 0.2f, 0.9f, 0.4f}, {0.35f, 1, 0, 0.5f}, {0.6f, 0.05f, 0.6f, 1}, {0.9f, 0.7f, 0.3f, 0}},
                new float[][]{{0, 0.2f}, {0.5f, 1}, {0.8f, 0.4f}});
        for (int i = -10; i <= 110; i++) {
            float t = i / 100f;
            var s = sample(GradientMode.Blend, gc, t);
            var rgb = gc.getRGB(t);
            assertEquals(rgb.x, s.x, 0f);
            assertEquals(rgb.y, s.y, 0f);
            assertEquals(rgb.z, s.z, 0f);
            assertEquals(gc.getAlpha(t), s.w, 0f);
            assertLegacyColour(gc, t, GradientMode.Blend.getColor(gc, t), "packed colour at " + t);
        }
    }

    // ---- Fixed ----

    @Test
    void fixedTakesTheFirstKeyAtOrAfterT() {
        var gc = redGreenBlue();
        assertRgb(1, 0, 0, sample(GradientMode.Fixed, gc, -0.5f), 0, "before the first key");
        assertRgb(1, 0, 0, sample(GradientMode.Fixed, gc, 0f), 0, "on the first key");
        assertRgb(0, 1, 0, sample(GradientMode.Fixed, gc, 0.0001f), 0, "just past the first key");
        assertRgb(0, 1, 0, sample(GradientMode.Fixed, gc, 0.25f), 0, "inside the first span");
        assertRgb(0, 1, 0, sample(GradientMode.Fixed, gc, 0.5f), 0, "on the middle key");
        assertRgb(0, 0, 1, sample(GradientMode.Fixed, gc, 0.5001f), 0, "just past the middle key");
        assertRgb(0, 0, 1, sample(GradientMode.Fixed, gc, 1f), 0, "on the last key");
        assertRgb(0, 0, 1, sample(GradientMode.Fixed, gc, 7f), 0, "past the end");
    }

    @Test
    void fixedStepsAlphaIndependentlyOfColour() {
        var gc = redGreenBlue();
        assertEquals(1f, sample(GradientMode.Fixed, gc, 0f).w);
        assertEquals(0.5f, sample(GradientMode.Fixed, gc, 0.2f).w, "alpha key at 0.3 ends this span");
        assertEquals(0.5f, sample(GradientMode.Fixed, gc, 0.3f).w);
        assertEquals(0f, sample(GradientMode.Fixed, gc, 0.31f).w);
        // colour and alpha keys do not share positions: at 0.4 the colour is green, the alpha the last key's
        var s = sample(GradientMode.Fixed, gc, 0.4f);
        assertRgb(0, 1, 0, s, 0, "colour at 0.4");
        assertEquals(0f, s.w);
    }

    @Test
    void fixedPacksLikeGetColor() {
        var gc = redGreenBlue();
        assertEquals(0x7F00FF00, GradientMode.Fixed.getColor(gc, 0.25f), "green at half alpha");
    }

    @Test
    void fixedAndPerceptualSurviveSingleKeyGradients() {
        var gc = gradient(new float[][]{{0.4f, 0.2f, 0.3f, 0.4f}}, new float[][]{{0.7f, 0.6f}});
        for (var mode : GradientMode.values()) {
            for (float t : new float[]{-1, 0, 0.4f, 0.5f, 1, 2}) {
                var s = sample(mode, gc, t);
                assertRgb(0.2f, 0.3f, 0.4f, s, 0, mode + " at " + t);
                assertEquals(0.6f, s.w, 0, mode + " alpha at " + t);
            }
        }
    }

    // ---- PerceptualBlend ----

    @Test
    void perceptualRedToBlueMatchesUnity() {
        // Unity 2022.3, GradientMode.PerceptualBlend, red -> blue evaluated at 0.5: Color32 (140, 83, 162)
        var gc = new GradientColor(0xFFFF0000, 0xFF0000FF);
        var s = sample(GradientMode.PerceptualBlend, gc, 0.5f);
        assertRgb(140 / 255f, 83 / 255f, 162 / 255f, s, BYTE, "red -> blue midpoint");
        assertEquals(1f, s.w);
        int packed = GradientMode.PerceptualBlend.getColor(gc, 0.5f);
        assertEquals(140, packed >> 16 & 0xFF, 1);
        assertEquals(83, packed >> 8 & 0xFF, 1);
        assertEquals(162, packed & 0xFF, 1);
    }

    @Test
    void perceptualBlackToWhiteIsLighterThanLinearInLinearLight() {
        // Oklab L is the cube root of the luminance: the midpoint L = 0.5 is luminance 0.125, gamma ~0.38857
        var gc = new GradientColor(0xFF000000, 0xFFFFFFFF);
        var s = sample(GradientMode.PerceptualBlend, gc, 0.5f);
        assertRgb(0.38857f, 0.38857f, 0.38857f, s, 2e-4f, "black -> white midpoint");
        assertEquals(0.5f, sample(GradientMode.Blend, gc, 0.5f).x, 1e-6f);
    }

    @Test
    void perceptualReturnsStoredKeysExactly() {
        var gc = gradient(new float[][]{{0, 3f, 0.25f, 0}, {0.5f, 0.1f, 0.2f, 0.3f}, {1, 0, 0, 5f}},
                new float[][]{{0, 1}, {1, 1}});
        assertRgb(3f, 0.25f, 0f, sample(GradientMode.PerceptualBlend, gc, 0f), 0, "first key");
        assertRgb(0.1f, 0.2f, 0.3f, sample(GradientMode.PerceptualBlend, gc, 0.5f), 0, "middle key");
        assertRgb(0f, 0f, 5f, sample(GradientMode.PerceptualBlend, gc, 1f), 0, "last key");
        assertRgb(0f, 0f, 5f, sample(GradientMode.PerceptualBlend, gc, 3f), 0, "past the end");
        assertRgb(3f, 0.25f, 0f, sample(GradientMode.PerceptualBlend, gc, -3f), 0, "before the start");
    }

    @Test
    void perceptualKeepsHdrRange() {
        // (4,4,4) gamma -> 4^2.2 linear; L = cbrt(21.112) = 2.7639; mid L 1.38195 -> 2.6392 linear -> ^(1/2.2)
        var gc = gradient(new float[][]{{0, 4, 4, 4}, {1, 0, 0, 0}}, new float[][]{{0, 1}, {1, 1}});
        var s = sample(GradientMode.PerceptualBlend, gc, 0.5f);
        assertRgb(1.5545f, 1.5545f, 1.5545f, s, 2e-3f, "HDR white -> black midpoint");
        assertTrue(s.x > 1f, "HDR values stay above 1");
        assertEquals(0xFFFFFFFF, GradientMode.PerceptualBlend.getColor(gc, 0.05f), "packing clamps to 8 bits");
    }

    @Test
    void perceptualHasNoNaNForZeroOrNegativeStops() {
        var gc = gradient(new float[][]{{0, 0, 0, 0}, {0.3f, -0.5f, 0f, 2f}, {0.6f, -1f, -1f, -1f}, {1, 0f, 0f, 0f}},
                new float[][]{{0, 1}, {1, 0}});
        for (int i = 0; i <= 100; i++) {
            var s = sample(GradientMode.PerceptualBlend, gc, i / 100f);
            assertTrue(Float.isFinite(s.x) && Float.isFinite(s.y) && Float.isFinite(s.z) && Float.isFinite(s.w), "finite at " + i);
            if (i != 30 && i != 60) {
                assertTrue(s.x >= 0 && s.y >= 0 && s.z >= 0, "negative light comes back as 0 at " + i);
            }
        }
        var black = gradient(new float[][]{{0, 0, 0, 0}, {1, 0, 0, 0}}, new float[][]{{0, 1}});
        assertRgb(0, 0, 0, sample(GradientMode.PerceptualBlend, black, 0.5f), 0, "black stays black");
    }

    @Test
    void keysSharingATimeNeverSampleNaN() {
        // two stops dragged onto the same spot: GradientColor divides by their zero-width span
        var gc = gradient(new float[][]{{0, 1, 0, 0}, {0, 0, 1, 0}, {1, 0, 0, 1}},
                new float[][]{{0, 1}, {0, 0.5f}, {1, 1}});
        assertTrue(Float.isNaN(gc.getRGB(0).x), "the legacy sampling divides by zero here");
        for (var mode : GradientMode.values()) {
            for (float t : new float[]{-1, 0, 0.5f, 1, 2, Float.NaN}) {
                var s = sample(mode, gc, t);
                assertTrue(s.isFinite(), mode + " at " + t + ": " + s);
                assertEquals(mode.getColor(gc, t), ColorBytes.argb(s.w, s.x, s.y, s.z), mode + " packs what it samples at " + t);
            }
        }
        assertEquals(gc.getColor(0), GradientMode.Blend.getColor(gc, 0), "the packed LDR colour stays the legacy one");
        var hdr = new Vector4f();
        new HDRGradient(gc.copy()).sampleHDR(0, () -> 0f, hdr);
        assertTrue(hdr.isFinite(), "an HDR gradient never hands the GPU a NaN");
    }

    @Test
    void perceptualAlphaStaysLinear() {
        var gc = gradient(new float[][]{{0, 1, 0, 0}, {1, 0, 0, 1}}, new float[][]{{0, 0.2f}, {1, 1}});
        assertEquals(0.6f, sample(GradientMode.PerceptualBlend, gc, 0.5f).w, 1e-6f);
    }

    @Test
    void transferFunctionsRoundTrip() {
        for (double v : new double[]{0, 0.001, 0.04045, 0.2, 0.5, 0.999, 1, 1.5, 4, 16}) {
            assertEquals(v, GradientMode.toGamma(GradientMode.toLinear(v)), 1e-6 * Math.max(1, v), "gamma round trip " + v);
        }
        assertEquals(0, GradientMode.toLinear(-1));
        assertEquals(0, GradientMode.toGamma(-1));
    }

    @Test
    void byNameDefaultsToBlend() {
        assertEquals(GradientMode.Fixed, GradientMode.byName("Fixed"));
        assertEquals(GradientMode.PerceptualBlend, GradientMode.byName("PerceptualBlend"));
        assertEquals(GradientMode.Blend, GradientMode.byName(""));
        assertEquals(GradientMode.Blend, GradientMode.byName(null));
        assertEquals(GradientMode.Blend, GradientMode.byName("fixed"));
    }

    // ---- wrappers ----

    @Test
    void wrappersSampleWithTheirMode() {
        var gc = redGreenBlue();
        assertEquals(GradientMode.Fixed.getColor(gc, 0.25f), new Gradient(gc.copy(), GradientMode.Fixed).get(0.25f, () -> 0f).intValue());
        var hdr = new Vector4f();
        new HDRGradient(gc.copy(), GradientMode.Fixed).sampleHDR(0.25f, () -> 0f, hdr);
        assertRgb(0, 1, 0, hdr, 0, "HDR fixed");

        var random = new RandomGradient(gc.copy(), GradientMode.Fixed, gc.copy(), GradientMode.Blend);
        assertEquals(GradientMode.Fixed.getColor(gc, 0.25f), random.get(0.25f, () -> 0f).intValue(), "lerp 0 takes gradient 0");
        assertEquals(gc.getColor(0.25f), random.get(0.25f, () -> 1f).intValue(), "lerp 1 takes gradient 1");

        var hdrRandom = new HDRRandomGradient(gc.copy(), GradientMode.Blend, gc.copy(), GradientMode.Fixed);
        hdrRandom.sampleHDR(0.25f, () -> 1f, hdr);
        assertRgb(0, 1, 0, hdr, 0, "HDR random, gradient 1 fixed");
        assertEquals(0.5f, hdr.w, 0f);
    }

    @Test
    void copyAndEqualityCarryTheMode() {
        var gc = redGreenBlue();
        List<NumberFunction> functions = List.of(
                new Gradient(gc.copy(), GradientMode.Fixed),
                new HDRGradient(gc.copy(), GradientMode.PerceptualBlend),
                new RandomGradient(gc.copy(), GradientMode.Fixed, gc.copy(), GradientMode.PerceptualBlend),
                new HDRRandomGradient(gc.copy(), GradientMode.PerceptualBlend, gc.copy(), GradientMode.Fixed),
                new GradientRandomColor(gc.copy(), GradientMode.Fixed),
                new HDRGradientRandomColor(gc.copy(), GradientMode.PerceptualBlend));
        for (var function : functions) {
            var copy = function.copy();
            assertNotSame(function, copy);
            assertEquals(function, copy, function.getClass().getSimpleName());
        }
        assertNotEquals(new Gradient(gc.copy(), GradientMode.Fixed), new Gradient(gc.copy()));
        assertNotEquals(new RandomGradient(gc.copy(), GradientMode.Blend, gc.copy(), GradientMode.Fixed),
                new RandomGradient(gc.copy(), gc.copy()));
        assertEquals(GradientMode.Blend, new Gradient(gc.copy(), null).getMode(), "null mode reads as Blend");
    }

    @Test
    void serializationCarriesNonBlendModesAndOmitsBlend() {
        initAccessors();
        var gc = redGreenBlue();
        var fixed = new Gradient(gc.copy(), GradientMode.Fixed);
        var tag = ValueIONbt.toTag(fixed, PROVIDER);
        assertEquals("Fixed", tag.getStringOr("mode", ""));
        var read = new Gradient();
        ValueIONbt.fromTag(read, PROVIDER, tag);
        assertEquals(fixed, read);

        var blendTag = ValueIONbt.toTag(new Gradient(gc.copy()), PROVIDER);
        assertFalse(blendTag.contains("mode"), "Blend is left out, so a pre-mode save re-saves identically");
        assertEquals(GradientMode.Blend, deserialize(new Gradient(), blendTag).getMode());

        var random = new HDRRandomGradient(gc.copy(), GradientMode.Blend, gc.copy(), GradientMode.PerceptualBlend);
        var randomTag = ValueIONbt.toTag(random, PROVIDER);
        assertFalse(randomTag.contains("mode0"));
        assertEquals("PerceptualBlend", randomTag.getStringOr("mode1", ""));
        assertEquals(random, deserialize(new HDRRandomGradient(), randomTag));

        var pick = new HDRGradientRandomColor(gc.copy(), GradientMode.Fixed);
        assertEquals(pick, deserialize(new HDRGradientRandomColor(), ValueIONbt.toTag(pick, PROVIDER)));
        var ldrPick = new GradientRandomColor(gc.copy(), GradientMode.PerceptualBlend);
        assertEquals(ldrPick, deserialize(new GradientRandomColor(), ValueIONbt.toTag(ldrPick, PROVIDER)));
        var ldrRandom = new RandomGradient(gc.copy(), GradientMode.Fixed, gc.copy(), GradientMode.Blend);
        assertEquals(ldrRandom, deserialize(new RandomGradient(), ValueIONbt.toTag(ldrRandom, PROVIDER)));
        var hdr = new HDRGradient(gc.copy(), GradientMode.PerceptualBlend);
        assertEquals(hdr, deserialize(new HDRGradient(), ValueIONbt.toTag(hdr, PROVIDER)));
    }

    @Test
    void aSaveWithoutModesLoadsAsBlendEvenIntoALiveFunction() {
        initAccessors();
        var gc = redGreenBlue();
        assertLoadsAsSaved(new Gradient(gc.copy(), GradientMode.Fixed), new Gradient(gc.copy()));
        assertLoadsAsSaved(new HDRGradient(gc.copy(), GradientMode.PerceptualBlend), new HDRGradient(gc.copy()));
        assertLoadsAsSaved(new RandomGradient(gc.copy(), GradientMode.Fixed, gc.copy(), GradientMode.PerceptualBlend),
                new RandomGradient(gc.copy(), gc.copy()));
        assertLoadsAsSaved(new HDRRandomGradient(gc.copy(), GradientMode.PerceptualBlend, gc.copy(), GradientMode.Fixed),
                new HDRRandomGradient(gc.copy(), gc.copy()));
        assertLoadsAsSaved(new GradientRandomColor(gc.copy(), GradientMode.Fixed), new GradientRandomColor(gc.copy()));
        assertLoadsAsSaved(new HDRGradientRandomColor(gc.copy(), GradientMode.Fixed), new HDRGradientRandomColor(gc.copy()));
    }

    private static void assertLoadsAsSaved(NumberFunction live, NumberFunction saved) {
        ValueIONbt.fromTag(live, PROVIDER, ValueIONbt.toTag(saved, PROVIDER));
        assertEquals(saved, live, live.getClass().getSimpleName() + " takes the saved Blend, not the mode it had");
    }

    @Test
    void kilaRampLoadingABlendSaveDropsItsMode() {
        initAccessors();
        var saved = new KilaRamp();
        saved.setEnable(true);
        var tag = ValueIONbt.toTag(saved, PROVIDER);
        assertFalse(tag.contains("gradientMode"), "a Blend ramp saves as before the modes");
        var live = new KilaRamp();
        live.setEnable(true);
        live.gradientMode = GradientMode.Fixed;
        ValueIONbt.fromTag(live, PROVIDER, tag);
        assertEquals(GradientMode.Blend, live.gradientMode, "an undo or a preset over a Fixed ramp brings Blend back");

        saved.gradientMode = GradientMode.PerceptualBlend;
        ValueIONbt.fromTag(live, PROVIDER, ValueIONbt.toTag(saved, PROVIDER));
        assertEquals(GradientMode.PerceptualBlend, live.gradientMode);
    }

    /**
     * 26.1's LDLib2 GradientColor saves its keys as [t, v] pairs where 1.21 saved them as one flat list; it reads both.
     * The numbers (and that no key is added or dropped) are what a re-save must keep.
     */
    private static Tag flatKeys(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            var out = new CompoundTag();
            for (var key : compound.keySet()) out.put(key, flatKeys(compound.get(key)));
            return out;
        }
        if (tag instanceof ListTag list) {
            var out = new ListTag();
            for (var element : list) {
                if (element instanceof ListTag inner && !inner.isEmpty() && inner.stream().allMatch(NumericTag.class::isInstance)) {
                    out.addAll(inner.copy());
                } else {
                    out.add(flatKeys(element));
                }
            }
            return out;
        }
        return tag;
    }

    @Test
    void presetFilesFromBeforeTheModesLoadAndResaveUnchanged() throws Exception {
        var single = TagParser.parseCompoundFully("{a:{a:[0.0f,1.0f,1.0f,0.25f],rgb:[0.0f,1.0f,0.0f,0.0f,0.5f,0.0f,1.0f,0.0f,1.0f,0.0f,0.0f,1.0f]}}");
        var random = TagParser.parseCompoundFully("{a:{a:[0.0f,1.0f,1.0f,1.0f],rgb:[0.0f,1.0f,1.0f,1.0f,1.0f,1.0f,1.0f,1.0f]},"
                + "b:{a:[0.0f,1.0f,1.0f,0.5f],rgb:[0.0f,0.0f,0.0f,0.0f,1.0f,0.2f,0.4f,0.6f]}}");
        var hdr = TagParser.parseCompoundFully("{a:{a:[0.0f,1.0f,1.0f,1.0f],rgb:[0.0f,3.0f,1.5f,0.0f,1.0f,0.0f,0.0f,2.0f]},hdr:1b}");
        for (var tag : List.of(single, random, hdr)) {
            var read = GradientResource.INSTANCE.deserializeResource(tag, PROVIDER);
            assertEquals(GradientMode.Blend, read.mode0, "mode_a absent: " + tag);
            assertEquals(GradientMode.Blend, read.mode1, "mode_b absent: " + tag);
            assertEquals(flatKeys(tag), flatKeys(GradientResource.INSTANCE.serializeResource(read, PROVIDER)),
                    "re-saves unchanged: " + tag);
        }
        assertFalse(GradientResource.INSTANCE.deserializeResource(single, PROVIDER).isRandomGradient());
        var readRandom = GradientResource.INSTANCE.deserializeResource(random, PROVIDER);
        assertTrue(readRandom.isRandomGradient(), "a saved random gradient keeps its second gradient");
        assertEquals(new Vector4f(1, 0.2f, 0.4f, 0.6f), readRandom.gradient1.getRgbP().getLast());
        var readHdr = GradientResource.INSTANCE.deserializeResource(hdr, PROVIDER);
        assertTrue(readHdr.hdr);
        assertEquals(new Vector4f(0, 3, 1.5f, 0), readHdr.gradient0.getRgbP().getFirst());
    }

    @Test
    void timelineClipsFromBeforeTheModesLoadAsBlendAndResaveUnchanged() throws Exception {
        var tag = TagParser.parseCompoundFully("{type:\"config\",path:\"startColor\",valueType:\"COLOR\",label:\"ParticleConfig.startColor\","
                + "stops:[{tick:0.0f,argb:-1}],gradientClips:[{start:5.0d,duration:10.0d,gradient:{a:[0.0f,1.0f,1.0f,0.5f],"
                + "rgb:[0.0f,1.0f,0.0f,0.0f,0.5f,0.0f,1.0f,0.0f,1.0f,0.0f,0.0f,1.0f]}}]}");
        var type = new ColorPropertyType("startColor", "ParticleConfig.startColor");
        var property = (ColorAnimatedProperty) type.deserialize(PROVIDER, tag);
        assertEquals(GradientMode.Blend, property.gradientClips().getFirst().mode());
        assertEquals(flatKeys(tag), flatKeys(type.serialize(PROVIDER, property)), "re-saves unchanged");
        var legacy = new GradientColor();
        ValueIONbt.fromTag(legacy, PROVIDER, tag.getListOrEmpty("gradientClips").getCompoundOrEmpty(0).getCompoundOrEmpty("gradient"));
        var function = property.sampleFunction(8);
        for (int i = 0; i <= 40; i++) {
            float t = i / 40f;
            assertLegacyColour(legacy, t, function.get(t, () -> 0f).intValue(), "clip colour at " + t);
        }
    }

    private static boolean accessorsReady;

    private static synchronized void initAccessors() {
        if (accessorsReady) return;
        // the full AccessorRegistries.init() needs a bootstrapped game; a Gradient only needs these
        AccessorRegistries.registerAccessor(PrimitiveAccessor.of(Codec.FLOAT, ByteBufCodecs.FLOAT, float.class, Float.class), -1);
        AccessorRegistries.registerAccessor(PrimitiveAccessor.of(Codec.INT, ByteBufCodecs.VAR_INT, int.class, Integer.class), -1);
        AccessorRegistries.registerAccessor(PrimitiveAccessor.of(Codec.STRING, ByteBufCodecs.STRING_UTF8, String.class), -1);
        AccessorRegistries.registerAccessor(new EnumAccessor(), -1);
        AccessorRegistries.registerAccessor(new ValueIOSerializableReadOnlyAccessor(), 2000);
        accessorsReady = true;
    }

    private static <T extends NumberFunction> T deserialize(T into, net.minecraft.nbt.CompoundTag tag) {
        ValueIONbt.fromTag(into, PROVIDER, tag);
        return into;
    }

    // ---- random colour from a gradient ----

    @Test
    void randomColorIgnoresTAndDrawsOnce() {
        var gc = new GradientColor(0xFFFF0000, 0xFF0000FF);
        var function = new GradientRandomColor(gc, GradientMode.Blend);
        var calls = new AtomicInteger();
        Supplier<Float> lerp = () -> {
            calls.incrementAndGet();
            return 0.25f;
        };
        int early = function.get(0.1f, lerp).intValue();
        int late = function.get(0.9f, lerp).intValue();
        assertEquals(2, calls.get(), "one draw per sample");
        assertEquals(early, late, "the lifetime t does not move the pick");
        assertEquals(gc.getColor(0.25f), early);
        assertEquals(gc.getColor(1f), function.get(0, () -> 7f).intValue(), "the draw is clamped to the gradient");
        assertEquals(gc.getColor(0f), function.get(0, () -> -1f).intValue());
    }

    @Test
    void randomColorSpreadsUniformlyOverTheGradient() {
        var gc = new GradientColor(0xFF000000, 0xFFFFFFFF);
        var function = new HDRGradientRandomColor(gc, GradientMode.Blend);
        var random = new Random(1234);
        int[] bins = new int[10];
        int n = 20000;
        var out = new Vector4f();
        for (int i = 0; i < n; i++) {
            function.sampleHDR(0.5f, random::nextFloat, out);
            bins[Math.min(9, (int) (out.x * 10))]++;
        }
        for (int bin : bins) {
            assertEquals(n / 10f, bin, n / 10f * 0.1f, "bin count");
        }
    }

    @Test
    void hdrRandomColorKeepsRange() {
        var gc = gradient(new float[][]{{0, 0, 0, 0}, {1, 4, 2, 1}}, new float[][]{{0, 1}, {1, 1}});
        var out = new Vector4f();
        new HDRGradientRandomColor(gc, GradientMode.Blend).sampleHDR(0, () -> 0.5f, out);
        assertRgb(2f, 1f, 0.5f, out, 1e-6f, "HDR pick");
        new HDRGradientRandomColor(gc, GradientMode.Fixed).sampleHDR(0, () -> 0.5f, out);
        assertRgb(4f, 2f, 1f, out, 0, "HDR fixed pick");
    }

    // ---- consumers ----

    @Test
    void colorOverLifetimeKeepsHdrAndLdrIsUnchanged() {
        var setting = new ColorOverLifetimeSetting();
        var particle = new StubParticle(0.5f, 7);
        var hdr = gradient(new float[][]{{0, 0, 0, 0}, {1, 6, 3, 0}}, new float[][]{{0, 1}, {1, 1}});
        setting.setColor(new HDRGradient(hdr));
        var color = setting.createRuntime().getColor(particle, 0);
        assertRgb(3f, 1.5f, 0f, color, 1e-6f, "HDR colour over lifetime");

        var ldr = new GradientColor(0xFF336699, 0x80FFFFFF);
        setting.setColor(new Gradient(ldr));
        color = setting.createRuntime().getColor(particle, 0);
        int c = ldr.getColor(0.5f);
        assertEquals((c >> 16 & 0xff) / 255f, color.x, 0f);
        assertEquals((c >> 8 & 0xff) / 255f, color.y, 0f);
        assertEquals((c & 0xff) / 255f, color.z, 0f);
        assertEquals((c >> 24 & 0xff) / 255f, color.w, 0f);
    }

    @Test
    void timelineGradientClipCarriesTheMode() {
        var gc = redGreenBlue();
        var clip = new GradientClip(0, 10, gc, GradientMode.Fixed);
        assertEquals(GradientMode.Fixed, clip.copy().mode());
        var property = new ColorAnimatedProperty(null);
        property.gradientClips().add(clip);
        var function = property.sampleFunction(5);
        assertInstanceOf(Gradient.class, function);
        assertEquals(GradientMode.Fixed, ((Gradient) function).getMode());
        property.setHDR(true);
        assertEquals(GradientMode.Fixed, ((HDRGradient) property.sampleFunction(5)).getMode());
        assertEquals(GradientMode.Fixed, property.snapshotGradientClips().getFirst().mode());
    }

    @Test
    void savedGradientPresetsCarryTheirModes() {
        var gc = redGreenBlue();
        var single = new GradientResource.Gradients(gc.copy()).setModes(GradientMode.Fixed, GradientMode.Blend);
        var tag = single.serializeNBT(PROVIDER);
        assertEquals("Fixed", tag.getStringOr("mode_a", ""));
        assertFalse(tag.contains("mode_b"), "a single gradient has no second mode");
        var read = new GradientResource.Gradients();
        read.deserializeNBT(PROVIDER, tag);
        assertEquals(GradientMode.Fixed, read.mode0);

        var plain = new GradientResource.Gradients(gc.copy()).serializeNBT(PROVIDER);
        assertFalse(plain.contains("mode_a"), "Blend presets save as before");

        var random = new GradientResource.Gradients(gc.copy(), gc.copy()).setModes(GradientMode.Blend, GradientMode.PerceptualBlend);
        var randomRead = new GradientResource.Gradients(new GradientColor(), new GradientColor());
        randomRead.deserializeNBT(PROVIDER, random.serializeNBT(PROVIDER));
        assertEquals(GradientMode.Blend, randomRead.mode0);
        assertEquals(GradientMode.PerceptualBlend, randomRead.mode1);
        assertEquals(gc, randomRead.gradient1);
    }

    private static final class StubParticle implements IParticle {
        private final float t;
        private final RandomSource rng;
        private final java.util.Map<Object, Float> mem = new java.util.HashMap<>();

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
