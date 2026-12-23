package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import com.google.gson.JsonParser;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** What a set of enabled modules compiles to: defines, the values it reads, shared samplers, the budget. */
class KilaLayoutTest {

    private static KilaLayout build(KilaModule... modules) {
        return KilaLayout.surface().build(List.of(modules));
    }

    private static List<String> names(KilaLayout layout) {
        var names = new ArrayList<String>();
        layout.uniforms.forEach(uniform -> names.add(uniform.name()));
        return names;
    }

    @Test
    void surfaceOnly() {
        var layout = build();
        assertTrue(layout.defines.contains(KilaLayout.BASE_DEFINE));
        assertTrue(layout.defines.contains("KILA_P0"), "alpha and intensity always travel in group 0");
        assertFalse(layout.defines.contains("KILA_P1"));
        assertEquals(List.of("Sampler2"), layout.samplers);
        var uniforms = names(layout);
        assertTrue(uniforms.containsAll(List.of("KilaTint", "KilaSurface", "KilaSurfaceModes")));
        assertTrue(layout.dropped.isEmpty());
    }

    /**
     * What a variant reads is what its modules declared, the drivable groups' values with them: kila.vsh reads
     * {@code KilaBase<g>}, {@code KilaScale<g>} and {@code KilaSrc<g>} under {@code KILA_P<g>}, and nothing of a group
     * the variant does not carry.
     */
    @Test
    void theBlockCarriesWhatTheModulesDeclared() {
        var plain = build();
        assertEquals(new HashSet<>(names(plain)), new HashSet<>(plain.block.fields().stream().map(KilaBlock.Field::name)
                .toList()));
        assertNotNull(plain.block.field("KilaBase0"), "alpha and intensity always travel in group 0");
        assertNull(plain.block.field("KilaBase1"));
        assertTrue(plain.defines.contains(plain.block.define()), "the members are part of the variant");

        var main = new KilaMainTexture();
        main.flipbook = true;
        var flipbook = build(main);
        assertTrue(flipbook.defines.contains("KILA_P1"));
        assertEquals(KilaBlock.Type.VEC4, flipbook.block.field("KilaBase1").type());
        assertEquals(KilaBlock.Type.VEC4, flipbook.block.field("KilaScale1").type());
        assertEquals(KilaBlock.Type.IVEC4, flipbook.block.field("KilaSrc1").type(), "the driver sources are codes");
        assertEquals(KilaBlock.Type.IVEC4, flipbook.block.field("KilaMainOpts").type());
        assertNull(flipbook.block.field("KilaDissolveParams"), "a module that is off declares nothing");
        assertNotEquals(plain.key, flipbook.key);
    }

    @Test
    void identicalTexturesShareOneSampler() {
        var dissolve = new KilaDissolve();
        dissolve.setEnable(true);
        var layer = new KilaLayer();
        layer.setEnable(true);
        layer.texture.texture = dissolve.texture.getTexture();
        layer.texture.wrapU = dissolve.texture.wrapU;
        layer.texture.wrapV = dissolve.texture.wrapV;
        var shared = build(layer, dissolve);
        assertEquals(1, shared.textures.size(), "same texture, same sampling: one sampler");
        assertTrue(shared.defines.contains("KILA_TEX_LAYER KilaTex0"));
        assertTrue(shared.defines.contains("KILA_TEX_DISSOLVE KilaTex0"));

        layer.texture.wrapU = KilaTexture.Wrap.MIRROR;
        var split = build(layer, dissolve);
        assertEquals(2, split.textures.size(), "a different wrap needs its own sampler");
        assertNotEquals(shared.key, split.key);
    }

    @Test
    void clipSharesWithClampButNotWithRepeat() {
        var a = new KilaTexture(KilaTextures.RING).wrap(KilaTexture.Wrap.CLIP, KilaTexture.Wrap.CLIP);
        var b = new KilaTexture(KilaTextures.RING).wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
        var c = new KilaTexture(KilaTextures.RING);
        assertTrue(a.sameSampler(b), "clip is clamp at the sampler, transparency is the shader's business");
        assertFalse(a.sameSampler(c));
        assertEquals(KilaTexture.FLAG_CLIP_U | KilaTexture.FLAG_CLIP_V, a.flags());
    }

    @Test
    void flipbookAddsItsGroupAndBlend() {
        var main = new KilaMainTexture();
        assertFalse(build(main).defines.contains("KILA_FLIPBOOK"));
        main.flipbook = true;
        var layout = build(main);
        assertTrue(layout.defines.contains("KILA_FLIPBOOK"));
        assertTrue(layout.defines.contains("KILA_P1"), "the frame driver lives in group 1");
        assertFalse(layout.defines.contains("KILA_FLIPBOOK_BLEND"));
        main.frameBlend = true;
        assertTrue(build(main).defines.contains("KILA_FLIPBOOK_BLEND"));
    }

    @Test
    void directionTextureIsAnExtraSlot() {
        var dissolve = new KilaDissolve();
        dissolve.setEnable(true);
        assertEquals(1, build(dissolve).textures.size());
        dissolve.direction = KilaDissolve.Direction.TEXTURE;
        var layout = build(dissolve);
        assertTrue(layout.defines.contains("KILA_DISSOLVE_DIRTEX"));
        assertEquals(2, layout.textures.size());
    }

    @Test
    void overBudgetModulesAreLeftOutInOrder() {
        var modules = new ArrayList<KilaModule>();
        var main = new KilaMainTexture();
        modules.add(main);
        var layer = new KilaLayer();
        layer.texture.texture = KilaTextures.NOISE_PERLIN;
        modules.add(layer);
        var mask1 = new KilaMask(1);
        mask1.texture.texture = KilaTextures.RING;
        modules.add(mask1);
        var mask2 = new KilaMask(2);
        mask2.texture.texture = KilaTextures.SPARK;
        modules.add(mask2);
        var dissolve = new KilaDissolve();
        dissolve.texture.texture = KilaTextures.NOISE_CELLS;
        modules.add(dissolve);
        var distortion = new KilaDistortion();
        modules.add(distortion);
        var ramp = new KilaRamp();
        modules.add(ramp);
        var vertex = new KilaVertexOffset();
        vertex.texture.texture = KilaTextures.GRADIENT_LINEAR;
        modules.add(vertex);
        modules.add(new KilaDepth());
        var lit = new KilaSimpleModules.Lit();
        modules.add(lit);
        modules.forEach(m -> m.setEnable(true));

        var layout = KilaLayout.surface().build(modules);
        assertTrue(layout.samplers.size() <= KilaLayout.SAMPLER_BUDGET, "budget kept: " + layout.samplers);
        assertEquals(List.of(lit), layout.dropped, "the last module that does not fit is the one left out");
        assertFalse(layout.defines.contains("KILA_LIT"));
        assertTrue(layout.samplers.contains("SamplerSceneDepth"), "the depth module before it still fits");
        assertFalse(layout.samplers.contains("PhotonLightData"));

        modules.remove(vertex);
        modules.remove(ramp);
        var fits = KilaLayout.surface().build(modules);
        assertTrue(fits.dropped.isEmpty(), "with two textures less the lights fit: " + fits.samplers);
        assertEquals(KilaLayout.SAMPLER_BUDGET, fits.samplers.size());
        assertTrue(fits.defines.contains("KILA_LIT"));
    }

    @Test
    void aProceduralSlotTakesNoSampler() {
        var dissolve = new KilaDissolve();
        dissolve.setEnable(true);
        dissolve.texture.noise(KilaTexture.Noise.VORONOI, 6);
        var layout = build(dissolve);
        assertTrue(layout.textures.isEmpty(), "no texture: " + layout.textures);
        assertEquals(List.of("Sampler2"), layout.samplers);
        assertTrue(layout.defines.contains("KILA_DISSOLVE_NOISE"));
        var uniforms = names(layout);
        assertTrue(uniforms.contains("KilaDissolveNoise"));
        assertFalse(uniforms.contains("KilaDissolveChannel"), "the channel is a texture's");
        assertFalse(layout.defines.stream().anyMatch(d -> d.startsWith("KILA_TEX_DISSOLVE")));

        var distortion = new KilaDistortion();
        distortion.setEnable(true);
        distortion.texture.noise(KilaTexture.Noise.GRADIENT, 3);
        var flow = build(distortion);
        assertTrue(flow.defines.contains("KILA_DISTORT_NOISE"));
        assertFalse(names(flow).contains("KilaDistortChannel"), "distortion reads red and green, never a channel");
    }

    @Test
    void extraDistortionTexturesAddTheirSlotsOnlyWhenOn() {
        var distortion = new KilaDistortion();
        distortion.setEnable(true);
        var single = build(distortion);
        long structure = distortion.structure();
        assertFalse(single.defines.stream().anyMatch(d -> d.startsWith("KILA_DISTORT2") || d.startsWith("KILA_DISTORT3")
                || d.startsWith("KILA_DISTORT_MASK")), single.defines.toString());
        assertFalse(names(single).contains("KilaDistort2Params"));

        distortion.second.enable = true;
        assertNotEquals(structure, distortion.structure(), "a second texture changes the program");
        var two = build(distortion);
        assertTrue(two.defines.contains("KILA_DISTORT2"));
        assertEquals(1, two.textures.size(), "the same noise sampled the same way shares one sampler: " + two.textures);
        assertTrue(two.defines.contains("KILA_TEX_DISTORT2 " + two.textures.getFirst().name()), two.defines.toString());
        assertTrue(names(two).containsAll(List.of("KilaDistort2ST", "KilaDistort2Anim", "KilaDistort2Polar",
                "KilaDistort2Opts", "KilaDistort2Params")));
        distortion.second.main = distortion.second.layer = distortion.second.dissolve = false;
        assertEquals(single.key, build(distortion).key, "a texture aimed at nothing is left out");
        distortion.second.main = distortion.second.layer = distortion.second.dissolve = true;

        distortion.third.enable = true;
        distortion.third.texture.noise(KilaTexture.Noise.VORONOI, 4);
        var three = build(distortion);
        assertTrue(three.defines.contains("KILA_DISTORT3"));
        assertTrue(three.defines.contains("KILA_DISTORT3_NOISE"));
        assertEquals(1, three.textures.size(), "a procedural third texture takes no sampler");
        assertTrue(names(three).contains("KilaDistort3Noise"));

        distortion.mask = KilaDistortion.Mask.TEXTURE;
        var masked = build(distortion);
        assertTrue(masked.defines.contains("KILA_DISTORT_MASK"));
        assertEquals(2, masked.textures.size(), "the fade texture is another image: " + masked.textures);
        assertTrue(names(masked).containsAll(List.of("KilaDistortMaskOpts", "KilaDistortMaskChannel")));
        var reported = new ArrayList<KilaTexture>();
        distortion.textures(reported::add);
        assertEquals(List.of(distortion.texture, distortion.second.texture, distortion.third.texture, distortion.maskTexture),
                reported);

        distortion.second.enable = false;
        distortion.third.enable = false;
        distortion.mask = KilaDistortion.Mask.RADIAL;
        assertEquals(single.key, build(distortion).key, "switched off again, it compiles what it did before");
    }

    @Test
    void theNoiseTypeIsAUniformButBeingProceduralIsNot() {
        var texture = new KilaTexture(KilaTextures.NOISE_CLOUD);
        int sampled = texture.structureHash();
        texture.noise(KilaTexture.Noise.SIMPLE, 4);
        int simple = texture.structureHash();
        assertNotEquals(sampled, simple);
        texture.noise(KilaTexture.Noise.VORONOI, 9);
        assertEquals(simple, texture.structureHash(), "switching noises only changes a uniform");
        texture.texture = KilaTextures.RING;
        assertEquals(simple, texture.structureHash(), "a procedural slot's texture is not read");
        texture.uvSource = KilaTexture.UvSource.WORLD_XZ;
        int world = texture.structureHash();
        assertNotEquals(simple, world, "world space adds the camera position");
        texture.uvSource = KilaTexture.UvSource.WORLD_ZY;
        assertEquals(world, texture.structureHash(), "which plane is a flag");
    }

    @Test
    void aWorldSlotDeclaresTheCameraOnce() {
        var main = new KilaMainTexture();
        assertFalse(build(main).world);
        main.texture.uvSource = KilaTexture.UvSource.WORLD_XZ;
        var mask = new KilaMask(1);
        mask.setEnable(true);
        mask.texture.uvSource = KilaTexture.UvSource.WORLD_XY;
        var layout = build(main, mask);
        assertTrue(layout.world);
        assertTrue(layout.defines.contains("KILA_WORLD_UV"));
        // the eye comes from the engine's block, which every variant reads anyway
        assertFalse(names(layout).contains("KilaCameraPos"));
        assertFalse(names(layout).contains("KilaCameraLow"));
        assertNull(layout.block.field("KilaCameraPos"));
        assertEquals((main.texture.flags() & KilaTexture.FLAG_WORLD_XZ), KilaTexture.FLAG_WORLD_XZ);
    }

    @Test
    void flowMapScreenDispersionAndUvEffects() {
        var distortion = new KilaDistortion();
        distortion.setEnable(true);
        assertFalse(build(distortion).defines.contains("KILA_FLOWMAP"));
        distortion.mode = KilaDistortion.Mode.FLOW_MAP;
        var flow = build(distortion);
        assertTrue(flow.defines.contains("KILA_FLOWMAP"));
        assertTrue(names(flow).contains("KilaFlowMap"));

        var screen = new KilaScreenDistortion();
        screen.setEnable(true);
        var haze = build(screen);
        assertTrue(haze.defines.contains("KILA_SCREEN_DISTORT"));
        assertTrue(haze.samplers.contains("SamplerSceneColor"));
        assertTrue(haze.groups[KilaParam.SCREEN_STRENGTH.group]);
        assertEquals(List.of("SamplerSceneColor", "SamplerSceneDepth"), haze.sceneSamplers, "the drain binds both");

        var main = new KilaMainTexture();
        main.dispersion = true;
        var split = build(main);
        assertTrue(split.defines.contains("KILA_DISPERSION"));
        assertTrue(split.groups[KilaParam.DISPERSION_AMOUNT.group]);

        var uv = new KilaUvEffects();
        uv.setEnable(true);
        var bent = build(uv);
        assertTrue(bent.defines.contains("KILA_UV_EFFECTS"));
        assertTrue(names(bent).containsAll(List.of("KilaTwirl", "KilaShear", "KilaWave")));
        assertTrue(bent.groups[KilaParam.TWIRL_STRENGTH.group]);
    }

    @Test
    void depthDeclaresOnlyWhatItsContactUses() {
        var depth = new KilaDepth();
        depth.setEnable(true);
        var plain = build(depth);
        assertTrue(plain.defines.contains("KILA_DEPTH"));
        assertTrue(plain.groups[KilaParam.CONTACT_WIDTH.group], "the contact width and strength are drivable");
        assertTrue(plain.samplers.contains("SamplerSceneDepth"));
        assertTrue(plain.textures.isEmpty());
        assertFalse(plain.defines.contains("KILA_REL_POS"));
        assertFalse(names(plain).contains("KilaCameraPos"));

        depth.measure = KilaDepth.Measure.SURFACE;
        depth.contactGradient = true;
        depth.contactBreakup = 0.5f;
        var all = build(depth);
        assertTrue(all.defines.containsAll(List.of("KILA_REL_POS", "KILA_CONTACT_RAMP", "KILA_CONTACT_BREAKUP",
                "KILA_CONTACT_NOISE")));
        assertFalse(all.world, "the surface measure needs the position, not the camera");
        assertEquals(1, all.textures.size(), "the gradient bakes into a texture; the default breakup noise takes none");
        assertTrue(names(all).containsAll(List.of("KilaContactST", "KilaContactNoise")));

        depth.contactNoise.noise = KilaTexture.Noise.TEXTURE;
        var textured = build(depth);
        assertEquals(2, textured.textures.size());
        assertTrue(names(textured).contains("KilaContactChannel"));
    }

    @Test
    void edgeGradientRandomFlipbookAndForeground() {
        var dissolve = new KilaDissolve();
        dissolve.setEnable(true);
        assertFalse(build(dissolve).defines.contains("KILA_DISSOLVE_RAMP"));
        dissolve.edgeGradient = true;
        var burning = build(dissolve);
        assertTrue(burning.defines.contains("KILA_DISSOLVE_RAMP"));
        assertEquals(2, burning.textures.size());

        var main = new KilaMainTexture();
        main.randomRow = true;
        assertFalse(build(main).defines.contains("KILA_FLIPBOOK_RANDOM"), "nothing to pick a row of without a flipbook");
        main.flipbook = true;
        var random = build(main);
        assertTrue(random.defines.contains("KILA_FLIPBOOK_RANDOM"));
        assertTrue(random.groups[KilaParam.FLIPBOOK_SEED.group]);
        var seeds = new ArrayList<KilaDriver>();
        main.drivers((param, driver) -> {
            if (param == KilaParam.FLIPBOOK_SEED) seeds.add(driver);
        });
        assertEquals(1, seeds.size());
        assertEquals(KilaDriver.Source.RANDOM, seeds.getFirst().source, "the seed is the particle's random number");

        var screen = new KilaScreenDistortion();
        screen.setEnable(true);
        var masked = build(screen);
        assertTrue(masked.defines.contains("KILA_SCREEN_DEPTH"));
        assertTrue(masked.samplers.contains("SamplerSceneDepth"));
        screen.keepForeground = false;
        var bare = build(screen);
        assertFalse(bare.samplers.contains("SamplerSceneDepth"));
        assertFalse(names(bare).contains("U_InverseProjectionMatrix"));

        var depth = new KilaDepth();
        depth.setEnable(true);
        screen.keepForeground = true;
        var both = build(screen, depth);
        assertEquals(1, both.samplers.stream().filter("SamplerSceneDepth"::equals).count(), "one depth sampler for both");
    }

    @Test
    void shadingDeclaresWhatItsBumpAndModelRead() {
        var shading = new KilaShading();
        shading.setEnable(true);
        var plain = build(shading);
        assertTrue(plain.defines.contains("KILA_SHADING"));
        assertTrue(plain.textures.isEmpty(), "a sphere normal and a key light need no texture");
        assertTrue(names(plain).containsAll(List.of("KilaShadingOpts", "KilaShadingParams", "KilaKeyLight", "KilaKeyColor")));
        shading.bump = KilaShading.Bump.HEIGHT;
        var height = build(shading);
        assertTrue(height.defines.containsAll(List.of("KILA_BUMP", "KILA_BUMP_HEIGHT", "KILA_BUMP_NOISE")));
        assertTrue(height.textures.isEmpty(), "the default height is a procedural noise");
        shading.bump = KilaShading.Bump.NORMAL_MAP;
        shading.model = KilaShading.Model.SIX_WAY;
        var mapped = build(shading);
        assertFalse(mapped.defines.contains("KILA_BUMP_HEIGHT"));
        assertTrue(mapped.defines.containsAll(List.of("KILA_BUMP", "KILA_SIXWAY")));
        assertEquals(2, mapped.textures.size(), "the normal map and the negative lightmaps");
        assertFalse(names(mapped).contains("KilaBumpChannel"), "a normal map is read whole");
    }

    @Test
    void secondLayerMatcapVolumeAndDistortionSources() {
        var layer2 = new KilaLayer(2);
        layer2.setEnable(true);
        var second = build(layer2);
        assertTrue(second.defines.contains("KILA_LAYER2"));
        assertFalse(second.defines.contains("KILA_LAYER"));
        assertTrue(second.groups[KilaParam.LAYER2_STRENGTH.group]);
        assertTrue(names(second).contains("KilaLayer2ST"));
        assertEquals("layer2", layer2.id());

        var matcap = new KilaMatcap();
        matcap.setEnable(true);
        assertTrue(build(matcap).defines.contains("KILA_MATCAP"));

        var volume = new KilaVolume();
        volume.setEnable(true);
        var clipped = build(volume);
        assertTrue(clipped.defines.contains("KILA_VOLUME_CLIP"));
        assertTrue(clipped.samplers.contains("SamplerSceneDepth"));
        volume.clip = false;
        assertFalse(build(volume).samplers.contains("SamplerSceneDepth"));

        var screen = new KilaScreenDistortion();
        screen.setEnable(true);
        screen.source = KilaScreenDistortion.Source.NORMAL;
        screen.chromatic = 0.3f;
        var bent = build(screen);
        assertTrue(bent.defines.containsAll(List.of("KILA_SCREEN_NORMAL", "KILA_SCREEN_CHROMA")));
        assertTrue(bent.textures.isEmpty(), "bent by the normal, the noise texture is not read");
        assertFalse(names(bent).contains("KilaScreenST"));

        var main = new KilaMainTexture();
        main.flipbook = true;
        main.motionVectors = true;
        assertFalse(build(main).defines.contains("KILA_FLIPBOOK_MOTION"), "motion vectors push blended frames only");
        main.frameBlend = true;
        var moving = build(main);
        assertTrue(moving.defines.contains("KILA_FLIPBOOK_MOTION"));
        assertEquals(2, moving.textures.size());
    }

    @Test
    void aStackingDistortionWritesItsPushInsteadOfReadingTheScene() {
        var screen = new KilaScreenDistortion();
        screen.setEnable(true);
        screen.stack = true;
        assertFalse(build(screen).defines.contains("KILA_SCREEN_STACK"), "stacking is the pipeline's to allow, per draw");
        screen.stacking = true;
        var stacked = build(screen);
        assertTrue(stacked.defines.contains("KILA_SCREEN_STACK"));
        assertFalse(stacked.samplers.contains("SamplerSceneColor"), "the scene is read once, by the bend");
        assertFalse(stacked.samplers.contains("SamplerSceneDepth"), "so is the depth that masks the foreground");
        assertTrue(names(stacked).contains("KilaScreenParams"));
    }

    @Test
    void aDefaultScreenDistortionCompilesAsBefore() {
        var screen = new KilaScreenDistortion();
        screen.setEnable(true);
        assertFalse(screen.encoded());
        assertFalse(screen.offset());
        assertEquals(1, screen.structure(), "keep foreground alone, as before the encoding existed");
        var plain = build(screen);
        for (var added : List.of("KILA_SCREEN_ENCODE", "KILA_SCREEN_UV_OFFSET", "KILA_P7", "KILA_SCREEN_STACK_CHROMA")) {
            assertFalse(plain.defines.contains(added), added);
        }
        assertFalse(names(plain).contains("KilaScreenEncode"));
        screen.stack = true;
        screen.stacking = true;
        screen.chromatic = 0;
        assertEquals(8, screen.structure());
        var stacked = build(screen);
        assertTrue(stacked.defines.contains("KILA_SCREEN_STACK"));
        for (var added : Set.of("KILA_SCREEN_ENCODE", "KILA_SCREEN_UV_OFFSET", "KILA_P7", "KILA_SCREEN_STACK_CHROMA")) {
            assertFalse(stacked.defines.contains(added), added);
        }
    }

    @Test
    void theEncodingIsAVariantOnlyWhileItChangesSomething() {
        var screen = new KilaScreenDistortion();
        screen.setEnable(true);
        screen.texture.texture = KilaTextures.NOISE_FLOW;
        long plain = screen.structure();
        screen.neutral = 0.4f;
        assertTrue(build(screen).defines.contains("KILA_SCREEN_ENCODE"));
        assertTrue(names(build(screen)).contains("KilaScreenEncode"));
        screen.neutral = 0.5f;
        screen.textureAlpha = true;
        assertTrue(screen.encoded());
        screen.textureAlpha = false;
        screen.gainX = 0;
        assertTrue(screen.encoded());
        screen.gainX = 1;
        assertEquals(plain, screen.structure());
        screen.offsetV.value = 0.1f;
        var shifted = build(screen);
        assertTrue(shifted.defines.contains("KILA_SCREEN_UV_OFFSET"));
        assertTrue(shifted.groups[KilaParam.SCREEN_OFFSET_V.group]);
        var drivers = new ArrayList<KilaParam>();
        screen.drivers((param, driver) -> drivers.add(param));
        assertEquals(List.of(KilaParam.SCREEN_STRENGTH, KilaParam.SCREEN_OFFSET_U, KilaParam.SCREEN_OFFSET_V), drivers);
        screen.offsetV.value = 0;
        screen.offsetU.bind(KilaDriver.Source.RANDOM, 1);
        assertTrue(build(screen).defines.contains("KILA_P7"), "a driven offset travels per particle");
        screen.offsetU.bind(KilaDriver.Source.CONSTANT, 1);

        // the normal has no texture: only the gains apply to it
        screen.source = KilaScreenDistortion.Source.NORMAL;
        screen.neutral = 0.2f;
        screen.textureAlpha = true;
        screen.offsetU.value = 3;
        assertFalse(screen.encoded());
        assertFalse(screen.offset());
        screen.gainY = 2;
        assertTrue(build(screen).defines.contains("KILA_SCREEN_ENCODE"));
    }

    @Test
    void aStackedFringeIsAVariantOfTheStackedProgramAndBendOnlyIsNot() {
        var screen = new KilaScreenDistortion();
        screen.setEnable(true);
        screen.chromatic = 0.4f;
        screen.vectorOnly = true;
        var unstacked = build(screen);
        assertTrue(unstacked.defines.contains("KILA_SCREEN_CHROMA"));
        assertFalse(unstacked.defines.contains("KILA_SCREEN_STACK_CHROMA"));
        screen.stack = true;
        screen.stacking = true;
        var stacked = build(screen);
        assertTrue(stacked.defines.contains("KILA_SCREEN_STACK_CHROMA"));
        long bendOnly = screen.structure();
        screen.vectorOnly = false;
        assertEquals(bendOnly, screen.structure(), "bend only is a uniform: the colour path must stay live for the layout");
        assertFalse(stacked.defines.contains("KILA_SCREEN_CHROMA"), "the bend applies the fringe, not the particle");
        assertFalse(stacked.samplers.contains("SamplerSceneColor"));
    }

    @Test
    void aPosedProjectionReadsThePose() {
        var projection = new KilaProjection();
        projection.setEnable(true);
        var ground = build(projection);
        assertEquals(0, projection.structure());
        assertEquals(0L, projection.channelMask());
        assertFalse(ground.defines.contains("KILA_PROJECTION_BOX"), "a ground projection is not posed");
        projection.orientation = KilaProjection.Orientation.QUAD;
        assertEquals(0, projection.structure(), "ground and quad share one program, told apart by a uniform");
        assertEquals(ground.key, build(projection).key);

        long position = bit("addition_gpu_data.camera_relative_position");
        long size = bit("addition_gpu_data.size");
        long rotation = bit("addition_gpu_data.rotation");
        long emitterRotation = bit("addition_gpu_data.emitter_rotation");
        projection.orientation = KilaProjection.Orientation.EMITTER;
        var emitter = build(projection);
        // the centre comes eye-relative from the particle, and the eye is never a uniform of its own on 26.1
        assertFalse(names(emitter).contains("KilaCameraPos"));
        assertTrue(emitter.defines.contains("KILA_PROJECTION_BOX"));
        assertFalse(emitter.defines.contains("KILA_WORLD_UV"));
        assertEquals(position | size | emitterRotation, projection.channelMask());
        projection.orientation = KilaProjection.Orientation.PARTICLE;
        assertEquals(position | size | rotation, projection.channelMask());
        assertTrue(build(projection).defines.contains("KILA_PROJECTION_PARTICLE"));
        assertNotEquals(projection.structure(), 0);

        KilaTestSupport.ensure();
        var material = new KilaMaterial();
        material.projection.setEnable(true);
        assertEquals(0L, material.getUsedChannelMask(), "a ground decal needs no particle data");
        material.projection.orientation = KilaProjection.Orientation.PARTICLE;
        assertEquals(position | size | rotation, material.getUsedChannelMask(), "so the pass uploads the records");
        material.projection.setEnable(false);
        assertEquals(0L, material.getUsedChannelMask());
    }

    private static long bit(String id) {
        return Objects.requireNonNull(PhotonGpuChannels.byId(id), id).bit();
    }

    @Test
    void linksPackIntoVaryingsOnlyWhileBound() {
        KilaTestSupport.ensure();
        var material = new KilaMaterial();
        material.mask1.setEnable(true);
        material.colorAdjust.setEnable(true);
        var plain = material.layout();
        assertTrue(plain.defines.stream().noneMatch(d -> d.startsWith("KILA_LINK") || d.startsWith("KILA_CLINK")
                || d.startsWith("KILA_CUSTOM") || d.equals("KILA_COLOR_LINKS")), plain.defines.toString());
        assertEquals(0, plain.linkGroups);

        material.mask1.strengthLink.bindCustom(1, 2, 0.5f);
        material.colorAdjust.hueLink.bind(KilaLink.Source.LIFE, 90);
        var linked = material.layout();
        assertNotEquals(plain.key, linked.key);
        // the mask comes first in the layout, so it takes the first component
        assertTrue(linked.defines.contains("KILA_LINK_MASK1_STRENGTH kilaLink0.x"), linked.defines.toString());
        assertTrue(linked.defines.contains("KILA_LINK_HUE kilaLink0.y"), linked.defines.toString());
        assertTrue(linked.defines.contains("KILA_LINKS0"));
        assertFalse(linked.defines.contains("KILA_LINKS1"));
        assertEquals(1, linked.linkGroups);
        assertEquals(0, linked.linkIndex[KilaLink.Slot.MASK1_STRENGTH.ordinal()]);
        assertEquals(-1, linked.linkIndex[KilaLink.Slot.MASK1_POWER.ordinal()]);
        assertTrue(names(linked).containsAll(List.of("KilaLinkScale0", "KilaLinkSrc0")));
        assertArrayEquals(new int[]{0, 3, 0, 0}, material.requiredCustomChannels());
        assertTrue(material.usesCustomData());
        assertEquals(bit("addition_gpu_data.t"), material.getUsedChannelMask());

        material.colorAdjust.hueLink.bind(KilaLink.Source.RANDOM, 30);
        assertEquals(linked.key, material.layout().key, "which particle value it reads is a uniform");

        material.alphaClipLink.bind(KilaLink.Source.VERTEX_A, 1);
        material.colorAdjust.saturationLink.bind(KilaLink.Source.LIFE, 1);
        material.colorAdjust.contrastLink.bind(KilaLink.Source.LIFE, 1);
        var five = material.layout();
        assertEquals(2, five.linkGroups);
        assertTrue(five.defines.contains("KILA_LINK_ALPHA_CLIP kilaLink0.x"), "the surface comes before the modules");
        assertTrue(five.defines.contains("KILA_LINK_CONTRAST kilaLink1.x"), five.defines.toString());

        material.mask1.setEnable(false);
        assertEquals(-1, material.layout().linkIndex[KilaLink.Slot.MASK1_STRENGTH.ordinal()],
                "a module that is off links nothing");
        assertArrayEquals(new int[]{0, 0, 0, 0}, material.requiredCustomChannels());
        material.mask1.setEnable(true);

        material.colorLink.bind(KilaColorLink.Source.VERTEX_COLOR, KilaColorLink.Mode.MULTIPLY);
        var tinted = material.layout();
        assertTrue(tinted.defines.contains("KILA_CLINK_TINT vertexColor"), tinted.defines.toString());
        assertTrue(tinted.defines.contains("KILA_COLOR_LINKS"));
        assertTrue(tinted.colorLinks);
        assertTrue(names(tinted).contains("KilaColorLink0"));
        assertFalse(names(tinted).contains("KilaColorLink1"), "the key light's group is not read");
        // KILA_CUSTOM<stream> is a stream a colour reads; 26.1's KILA_CUSTOM_DATA (the record buffer) is the mask's link
        assertFalse(tinted.defines.stream().anyMatch(d -> d.startsWith("KILA_CUSTOM")
                && !d.equals(KilaPipelines.CUSTOM_DATA_DEFINE)), "vertex colour is already there");
        material.colorLink.mode = KilaColorLink.Mode.REPLACE;
        assertEquals(tinted.key, material.layout().key, "multiply or replace is a uniform");
        material.emissionLink.bindCustom(2, KilaColorLink.Mode.MULTIPLY);
        var glowing = material.layout();
        assertTrue(glowing.defines.contains("KILA_CLINK_EMISSION kilaCustom2"), glowing.defines.toString());
        assertTrue(glowing.defines.contains("KILA_CUSTOM2"));
        assertEquals(4, material.requiredCustomChannels()[2], "a colour reads the whole stream");

        material.mask1.strengthLink.bind(KilaLink.Source.CONSTANT, 1);
        material.colorAdjust.hueLink.bind(KilaLink.Source.CONSTANT, 1);
        material.colorAdjust.saturationLink.bind(KilaLink.Source.CONSTANT, 1);
        material.colorAdjust.contrastLink.bind(KilaLink.Source.CONSTANT, 1);
        material.alphaClipLink.bind(KilaLink.Source.CONSTANT, 1);
        material.colorLink.source = KilaColorLink.Source.NONE;
        material.emissionLink.source = KilaColorLink.Source.NONE;
        assertEquals(plain.key, material.layout().key, "unbound again, it compiles what it did before");
        // 26.1 has no program json: what it compiled is the key above, the values it reads and its samplers
        assertEquals(names(plain), names(material.layout()));
        assertEquals(plain.samplers, material.layout().samplers);
    }

    @Test
    void layoutKeyIsTheSortedDefines() {
        var main = new KilaMainTexture();
        var dissolve = new KilaDissolve();
        dissolve.setEnable(true);
        var a = build(main, dissolve);
        var b = build(main, dissolve);
        assertEquals(a.key, b.key);
        assertEquals(String.join("|", a.defines), a.key);
    }

    @Test
    void driverBitsFollowTheSource() {
        var driver = new KilaDriver(0.5f);
        assertEquals(0L, driver.channelMask());
        assertFalse(driver.isDriven());
        driver.bind(KilaDriver.Source.LIFE, 1);
        assertNotEquals(0L, driver.channelMask());
        assertFalse(driver.readsCustomData());
        driver.bindCustom(1, 3, 2);
        assertTrue(driver.readsCustomData());
        assertEquals(0L, driver.channelMask(), "custom data has its own buffer, no additional-data channel");
        assertTrue(driver.source.isParticleData());
        driver.bind(KilaDriver.Source.VERTEX_A, -1);
        assertFalse(driver.source.isParticleData(), "vertex colour is on every path");
    }
}
