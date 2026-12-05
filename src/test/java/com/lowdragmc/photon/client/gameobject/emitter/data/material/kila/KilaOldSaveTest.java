package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.GradientMode;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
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
            return TagParser.parseTag(golden.snbt);
        } catch (CommandSyntaxException e) {
            throw new AssertionError(golden.name, e);
        }
    }

    /** What IMaterial.CODEC does with a saved material: a fresh instance takes the tag. */
    private static KilaMaterial load(CompoundTag tag) {
        var material = new KilaMaterial();
        material.deserializeNBT(PROVIDER, tag);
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

        material.screenDistortion.stacking = false;
        var plain = material.layout();
        assertEquals(golden.plainKey, plain.key, "layout key");
        assertEquals(golden.plainJson, plain.json(), "program json");

        material.screenDistortion.stacking = material.screenDistortion.isEnable() && material.screenDistortion.stack;
        var stacked = material.layout();
        assertEquals(golden.stackedKey, stacked.key, "stacked layout key");
        assertEquals(golden.stackedJson, stacked.json(), "stacked program json");
    }

    @ParameterizedTest
    @MethodSource("goldens")
    void aResaveKeepsEveryOldValue(Golden golden) {
        var old = tag(golden);
        var resaved = load(old).serializeNBT(PROVIDER);
        assertContains("", old, resaved);
        assertFalse(resaved.getCompound("screenDistortion").getBoolean("stackedFringe"), "an old save had no fringe");
        var again = load(resaved);
        assertFalse(again.screenDistortion.stackedFringe, "a re-saved old material keeps its fringe off");
    }

    private static void assertContains(String path, CompoundTag old, CompoundTag now) {
        for (var key : old.getAllKeys()) {
            var at = path + "/" + key;
            assertTrue(now.contains(key), at + " was dropped");
            if (old.get(key) instanceof CompoundTag oldChild && now.get(key) instanceof CompoundTag nowChild) {
                assertContains(at, oldChild, nowChild);
            } else {
                assertEquals(old.get(key), now.get(key), at);
            }
        }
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
        var tag = material.serializeNBT(PROVIDER);
        assertTrue(tag.getCompound("screenDistortion").contains("stackedFringe"));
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
        var tag = screen.serializeNBT(PROVIDER);
        var read = new KilaScreenDistortion();
        read.deserializeNBT(PROVIDER, tag);
        assertEquals(tag, read.serializeNBT(PROVIDER));
        assertEquals(screen.structure(), read.structure());
        assertTrue(read.encoded() && read.offset() && read.vectorOnly && !read.stackedFringe);
    }

    @ParameterizedTest
    @EnumSource(KilaProjection.Orientation.class)
    void everyOrientationSavesAndLoads(KilaProjection.Orientation orientation) {
        var projection = new KilaProjection();
        projection.setEnable(true);
        projection.orientation = orientation;
        var read = new KilaProjection();
        read.deserializeNBT(PROVIDER, projection.serializeNBT(PROVIDER));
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
