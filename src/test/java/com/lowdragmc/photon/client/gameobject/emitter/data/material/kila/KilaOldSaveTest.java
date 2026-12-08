package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.GradientMode;
import com.lowdragmc.photon.utils.ValueIONbt;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Materials saved by 843911e, the commit before the projection poses and the screen encoding: the module
 * matrix, every preset and the stacked-chromatic cases. {@code kila/old_saves_843911e.tsv.gz} holds, per
 * material, the saved NBT and what that build compiled from it, in {@link Golden}'s order, tab separated. A
 * failure here means an old save now compiles or draws differently.
 */
class KilaOldSaveTest {
    private static final RegistryAccess PROVIDER = RegistryAccess.EMPTY;

    record Golden(String name, String snbt, String plainKey, String plainJson, String stackedKey, String stackedJson,
                  long channelMask, boolean customData, String customChannels, String renderState) {
        @Override
        public String toString() {
            return name;
        }
    }

    @BeforeAll
    static void setUp() {
        KilaTestSupport.ensure();
    }

    static List<Golden> goldens() throws IOException {
        var stream = Objects.requireNonNull(KilaOldSaveTest.class.getResourceAsStream("/kila/old_saves_843911e.tsv.gz"));
        var rows = new ArrayList<Golden>();
        try (var reader = new BufferedReader(new InputStreamReader(new GZIPInputStream(stream), StandardCharsets.UTF_8))) {
            for (var line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.isEmpty()) continue;
                var f = line.split("\t", -1);
                rows.add(new Golden(f[0], f[1], f[2], f[3], f[4], f[5], Long.parseLong(f[6]), Boolean.parseBoolean(f[7]), f[8], f[9]));
            }
        }
        return rows;
    }

    private static CompoundTag tag(Golden golden) {
        try {
            return TagParser.parseCompoundFully(golden.snbt);
        } catch (CommandSyntaxException e) {
            throw new AssertionError(golden.name, e);
        }
    }

    /** What IMaterial.CODEC does with a saved material: a fresh instance takes the tag. */
    private static KilaMaterial load(CompoundTag tag) {
        var material = new KilaMaterial();
        ValueIONbt.fromTag(material, PROVIDER, tag);
        return material;
    }

    private static String renderState(KilaMaterial material) {
        var state = material.getPreferredRenderState();
        return state == null ? "null" : state.cull() + "," + state.depthTest() + "," + state.depthMask() + ","
                + state.backFacesFirst() + "," + material.blend;
    }

    @Test
    void theFixtureCoversWhatChanged() throws IOException {
        var names = goldens().stream().map(Golden::name).toList();
        assertTrue(names.containsAll(List.of("default", "all_modules", "screen_stack_chroma", "screen_normal_stack_chroma",
                "projection_and_screen", "projection_quad", "projection_ground_world_uv", "drivers")), names.toString());
        // presets added since have no old save
        var newer = List.of(KilaPresets.LAVA_CRACK);
        assertTrue(names.stream().filter(n -> n.startsWith("preset_")).count() >= KilaPresets.ALL.size() - newer.size(),
                "every preset");
    }

    @ParameterizedTest
    @MethodSource("goldens")
    void compilesTheSameProgram(Golden golden) {
        var material = load(tag(golden));
        assertEquals(golden.channelMask, material.getUsedChannelMask(), "channel mask");
        assertEquals(golden.customData, material.usesCustomData(), "custom data");
        assertEquals(golden.customChannels, Arrays.toString(material.requiredCustomChannels()), "custom channels");
        assertEquals(golden.renderState, renderState(material), "render state");

        // layout() settles stacking to what the frame allows, and nothing can stack here: set it, then read the variant
        material.screenDistortion.stacking = false;
        var plain = material.settledLayout();
        assertEquals(golden.plainKey, key121(plain), "layout key");
        assertEquals(program(golden.plainJson), program(plain), "program");

        material.screenDistortion.stacking = material.screenDistortion.isEnable() && material.screenDistortion.stack;
        var stacked = material.settledLayout();
        assertEquals(golden.stackedKey, key121(stacked), "stacked layout key");
        assertEquals(program(golden.stackedJson), program(stacked), "stacked program");
    }

    /**
     * The key as the golden's build wrote it. 26.1 adds defines that follow from what is compared elsewhere: the
     * variant's uniform-block layout (its values live in a block, not loose uniforms — {@link #program} compares them),
     * and whether it reads particle/custom data (the record buffers 26.1 must declare — the channel mask and the custom
     * flag are compared above).
     */
    private static String key121(KilaLayout layout) {
        return layout.defines.stream()
                .filter(define -> !define.startsWith(KilaBlock.MEMBERS_DEFINE + " ")
                        && !define.equals(KilaPipelines.DATA_DEFINE) && !define.equals(KilaPipelines.CUSTOM_DATA_DEFINE))
                .collect(Collectors.joining("|"));
    }

    /** What 1.21 declared per program and 26.1 takes from the engine's own blocks, which every variant reads. */
    private static final Set<String> ENGINE_UNIFORMS = Set.of("ModelViewMat", "ProjMat", "ColorModulator", "FogStart",
            "FogEnd", "FogColor", "FogShape", "ScreenSize", "GameTime", "U_InverseProjectionMatrix", "KilaCameraPos",
            // the light system's: 26.1 reads them from its own blocks, and Lit only adds its strength (KilaLit)
            "LitParticleParams", "PhotonClusterInfo", "PhotonClusterView", "PhotonVisibilityInfo", "PhotonViewInverse");
    /**
     * Values with no 1.21 uniform of their own: Lit's strength went into 1.21's LitParticleParams when bound, and 26.2
     * wraps the dissolve direction slot in the shader by that slot's own flags.
     */
    private static final Set<String> MEMBERS_26 = Set.of("KilaLit", "KilaDissolveDirOpts");

    /**
     * What the golden's program json declared, in the terms a 26.1 layout has (there is no program json on 26.1: the
     * pipeline is built from the key): its samplers, then every value with its defaults — less {@link #ENGINE_UNIFORMS}.
     */
    private static String program(String json) {
        var root = JsonParser.parseString(json).getAsJsonObject();
        var out = new StringBuilder("samplers");
        for (var sampler : root.getAsJsonArray("samplers")) out.append(' ').append(sampler.getAsJsonObject().get("name").getAsString());
        for (var element : root.getAsJsonArray("uniforms")) {
            var uniform = element.getAsJsonObject();
            var name = uniform.get("name").getAsString();
            if (ENGINE_UNIFORMS.contains(name)) continue;
            out.append('\n').append(name).append(" =");
            for (var value : uniform.getAsJsonArray("values")) out.append(' ').append(value.getAsFloat());
        }
        return out.toString();
    }

    private static String program(KilaLayout layout) {
        var out = new StringBuilder("samplers");
        for (var sampler : layout.samplers) out.append(' ').append(sampler);
        for (var uniform : layout.uniforms) {
            if (MEMBERS_26.contains(uniform.name())) continue;
            out.append('\n').append(uniform.name()).append(" =");
            for (var value : uniform.values()) out.append(' ').append(value);
        }
        return out.toString();
    }

    @ParameterizedTest
    @MethodSource("goldens")
    void aResaveKeepsEveryOldValue(Golden golden) {
        var old = tag(golden);
        var resaved = ValueIONbt.toTag(load(old), PROVIDER);
        assertContains("", old, resaved);
        assertFalse(resaved.getCompoundOrEmpty("screenDistortion").getBooleanOr("stackedFringe", false), "an old save had no fringe");
        var again = load(resaved);
        assertFalse(again.screenDistortion.stackedFringe, "a re-saved old material keeps its fringe off");
    }

    private static void assertContains(String path, CompoundTag old, CompoundTag now) {
        for (var key : old.keySet()) {
            var at = path + "/" + key;
            assertTrue(now.contains(key), at + " was dropped");
            if (old.get(key) instanceof CompoundTag oldChild && now.get(key) instanceof CompoundTag nowChild) {
                assertContains(at, oldChild, nowChild);
            } else {
                assertEquals(flatKeys(old.get(key)), flatKeys(now.get(key)), at);
            }
        }
    }

    /**
     * 26.1's LDLib2 GradientColor saves its keys as {@code [t, v]} pairs where 1.21 saved them as one flat list; it
     * reads both. The numbers are what a re-save must keep, so a list of number lists compares as its numbers.
     */
    static Tag flatKeys(Tag tag) {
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
    void oldStackedChromaticStaysWithoutTheFringe() throws IOException {
        for (var golden : goldens()) {
            var material = load(tag(golden));
            var screen = material.screenDistortion;
            if (!screen.stack || screen.chromatic == 0) continue;
            assertFalse(screen.stackedFringe, golden.name);
            assertEquals(0, screen.stackedChromatic(), golden.name);
        }
    }

    @Test
    void aNewMaterialKeepsItsFringeThroughASave() {
        var material = new KilaMaterial();
        assertTrue(material.screenDistortion.stackedFringe);
        var tag = ValueIONbt.toTag(material, PROVIDER);
        assertTrue(tag.getCompoundOrEmpty("screenDistortion").contains("stackedFringe"));
        assertTrue(load(tag).screenDistortion.stackedFringe);
    }

    @Test
    void theNewScreenFieldsSaveAndLoad() {
        var screen = new KilaScreenDistortion();
        screen.setEnable(true);
        screen.neutral = 0.25f;
        screen.gainX = -2;
        screen.gainY = 0.5f;
        screen.textureAlpha = true;
        screen.offsetU.value = 0.3f;
        screen.offsetV.bindCustom(1, 2, 0.75f);
        screen.vectorOnly = true;
        screen.stackedFringe = false;
        var tag = ValueIONbt.toTag(screen, PROVIDER);
        var read = new KilaScreenDistortion();
        ValueIONbt.fromTag(read, PROVIDER, tag);
        assertEquals(tag, ValueIONbt.toTag(read, PROVIDER));
        assertEquals(screen.structure(), read.structure());
        assertTrue(read.encoded() && read.offset() && read.vectorOnly && !read.stackedFringe);
    }

    @Test
    void anUnboundLinkSavesEmptyAndABoundOneRoundTrips() {
        var fresnel = new KilaFresnel();
        fresnel.powerLink.bindCustom(2, 3, 4);
        fresnel.colorLink.bind(KilaColorLink.Source.VERTEX_COLOR, KilaColorLink.Mode.REPLACE);
        var tag = ValueIONbt.toTag(fresnel, PROVIDER);
        assertTrue(tag.contains("scaleLink") && tag.getCompoundOrEmpty("scaleLink").isEmpty(), tag.toString());
        var read = new KilaFresnel();
        ValueIONbt.fromTag(read, PROVIDER, tag);
        assertEquals(tag, ValueIONbt.toTag(read, PROVIDER));
        assertEquals(KilaLink.Source.CUSTOM, read.powerLink.source);
        assertEquals(2, read.powerLink.stream);
        assertEquals(3, read.powerLink.channel);
        assertEquals(4, read.powerLink.scale);
        assertEquals(KilaColorLink.Mode.REPLACE, read.colorLink.mode);

        var bound = new KilaFresnel();
        bound.scaleLink.bind(KilaLink.Source.LIFE, 2);
        bound.colorLink.bindCustom(1, KilaColorLink.Mode.REPLACE);
        ValueIONbt.fromTag(bound, PROVIDER, ValueIONbt.toTag(new KilaFresnel(), PROVIDER));
        assertFalse(bound.scaleLink.isDriven(), "read over a bound link, an unbound one unbinds it");
        assertEquals(1, bound.scaleLink.scale);
        assertFalse(bound.colorLink.isLinked());

        var driver = ValueIONbt.toTag(new KilaDriver(0.5f), PROVIDER);
        assertTrue(driver.contains("value") && driver.contains("source") && driver.contains("scale"),
                "a driver saves in full, bound or not: " + driver);
    }

    @Test
    void theDistortionLayersSaveAndLoad() {
        var distortion = new KilaDistortion();
        distortion.setEnable(true);
        distortion.mask = KilaDistortion.Mask.TEXTURE;
        distortion.maskTexture.texture = KilaTextures.NOISE_CLOUD;
        distortion.second.enable = true;
        distortion.second.weight = -2;
        distortion.second.main = false;
        distortion.second.mask2 = true;
        distortion.second.texture.noise(KilaTexture.Noise.VORONOI, 3);
        distortion.third.enable = true;
        distortion.third.bidirectional = false;
        distortion.third.amount.set(0.5f, 2);
        var tag = ValueIONbt.toTag(distortion, PROVIDER);
        var read = new KilaDistortion();
        ValueIONbt.fromTag(read, PROVIDER, tag);
        assertEquals(tag, ValueIONbt.toTag(read, PROVIDER));
        assertEquals(distortion.structure(), read.structure());
        assertEquals(distortion.second.targets(), read.second.targets());
        assertEquals(-2, read.second.weight);
        assertTrue(read.second.texture.isProcedural());
        assertFalse(read.third.bidirectional);
        assertEquals(KilaTextures.NOISE_CLOUD, read.maskTexture.texture);
    }

    @ParameterizedTest
    @EnumSource(KilaProjection.Orientation.class)
    void everyOrientationSavesAndLoads(KilaProjection.Orientation orientation) {
        var projection = new KilaProjection();
        projection.setEnable(true);
        projection.orientation = orientation;
        var read = new KilaProjection();
        ValueIONbt.fromTag(read, PROVIDER, ValueIONbt.toTag(projection, PROVIDER));
        assertEquals(orientation, read.orientation);
        assertEquals(projection.structure(), read.structure());
    }

    @Test
    void applyingAPresetResetsGradientModes() {
        var material = new KilaMaterial();
        material.ramp.gradientMode = GradientMode.Fixed;
        material.dissolve.edgeGradientMode = GradientMode.PerceptualBlend;
        material.depth.contactGradientMode = GradientMode.Fixed;
        material.copyFrom(new KilaMaterial());
        assertEquals(GradientMode.Blend, material.ramp.gradientMode);
        assertEquals(GradientMode.Blend, material.dissolve.edgeGradientMode);
        assertEquals(GradientMode.Blend, material.depth.contactGradientMode);
    }
}
