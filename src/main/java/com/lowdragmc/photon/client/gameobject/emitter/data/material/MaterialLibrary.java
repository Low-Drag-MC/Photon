package com.lowdragmc.photon.client.gameobject.emitter.data.material;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinPath;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDriver;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaLayer;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMainTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMask;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaRamp;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The materials and textures there are to start from, by what they are for. A material is made when somebody asks for it.
 * What is up to the colour of a particle is white. The textures come from {@code scripts/gen_vfx_*.py}.
 */
@OnlyIn(Dist.CLIENT)
public final class MaterialLibrary {
    private static final Map<String, Map<String, Supplier<IMaterial>>> MATERIALS = new LinkedHashMap<>();
    private static final Map<String, List<String>> TEXTURES = new LinkedHashMap<>();
    private static final int[] FIRE = {0xFF3A0500, 0xFFC42600, 0xFFFF6A10, 0xFFFFB23C, 0xFFFFE9A8};

    static {
        TEXTURES.put("light", List.of("glow_soft", "glow_core", "spark_hard", "spark_streak", "ember", "flare_star", "flare_anamorphic", "flare_burst",
                "bokeh", "light_shaft", "rays", "beams"));
        TEXTURES.put("fire", List.of("flame", "fire", "explosion", "smoke", "smoke_puff", "dust_puff", "flame_strands", "flame_tongues"));
        TEXTURES.put("ground", List.of("shock_ring", "dust_ring", "scorch", "cracks", "cracks_web", "cracks_molten", "crater", "cracks_burst"));
        TEXTURES.put("water", List.of("drop", "splash", "bubble", "ripples", "caustics", "foam", "water_jets", "wave", "foam_flow", "water_strands", "splash_tongues",
                "water_whirl", "water_shreds", "foam_burst", "spray_jets", "spray_puff"));
        TEXTURES.put("nature", List.of("snowflakes", "leaves", "petals", "feather", "shards", "debris"));
        TEXTURES.put("magic", List.of("circle_arcane", "circle_celestial", "circle_seal", "circle_brushed", "runes", "slash", "swirl", "glitch", "ink_splash", "ink_spill"));
        TEXTURES.put("trail", List.of("trail_soft", "trail_streaks", "trail_electric", "trail_torn", "trail_blade", "beam_core"));
        TEXTURES.put("surface", List.of("noise_value", "noise_cells", "noise_cracks", "noise_wisps", "mist_strands", "torn_sheets", "noise_ends", "tendril", "strokes", "scales", "hexagons", "scanlines", "mask_round", "mask_box", "mask_up", "ice", "frost", "pane", "pane_edge", "prism_ball", "puff_folds"));
        TEXTURES.put("model", List.of("own", "fish", "cell", "page", "book_cover", "book_pages"));
        TEXTURES.put("brush", List.of("brush", "brush_taper", "brush_tip", "brush_spike", "brush_band", "brush_ring", "brush_fire"));

        light();
        fire();
        ground();
        water();
        nature();
        magic();
        trails();
        surfaces();
        decals();
    }

    private MaterialLibrary() {
    }

    public static Map<String, Map<String, Supplier<IMaterial>>> materials() {
        return Collections.unmodifiableMap(MATERIALS);
    }

    public static Map<String, List<String>> textures() {
        return Collections.unmodifiableMap(TEXTURES);
    }

    public static ResourceLocation texture(String name) {
        return Photon.id("textures/particle/vfx/" + name + ".png");
    }

    /** A link to one of them, {@code group:name}. */
    public static UIResourceMaterial get(String path) {
        int colon = path.indexOf(':');
        var group = MATERIALS.get(path.substring(0, Math.max(colon, 0)));
        if (group == null || !group.containsKey(path.substring(colon + 1))) throw new IllegalArgumentException("No material " + path);
        return new UIResourceMaterial(new BuiltinPath(path));
    }

    @SafeVarargs
    private static void add(String group, String name, String texture, Consumer<KilaMaterial>... looks) {
        MATERIALS.computeIfAbsent(group, any -> new LinkedHashMap<>()).put(name, () -> {
            var material = new KilaMaterial();
            material.main.texture.texture = texture(texture);
            material.main.texture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
            for (var look : looks) look.accept(material);
            return material;
        });
    }

    // ---- what several of them have in common ---------------------------------------------------------------------

    /** Adds its light to what is behind, day and night. */
    private static Consumer<KilaMaterial> glows(float intensity) {
        return m -> {
            m.blend = BlendMode.Preset.ADDITIVE;
            m.worldLight = false;
            m.color = new HDRColor(1, 1, 1, 1, intensity);
        };
    }

    /** Glows, and still shows against a bright sky. */
    private static Consumer<KilaMaterial> burns(float intensity, int... heat) {
        return m -> {
            m.blend = BlendMode.Preset.PREMULTIPLIED;
            m.additive = 0.45f;
            m.worldLight = false;
            m.color = new HDRColor(1, 1, 1, 1, intensity);
            if (heat.length > 0) ramp(m, heat);
        };
    }

    private static void ramp(KilaMaterial m, int... colors) {
        m.ramp.setEnable(true);
        m.ramp.gradient.getRgbP().clear();
        m.ramp.gradient.getRgbP().addAll(new GradientColor(colors).getRgbP());
    }

    private static Consumer<KilaMaterial> softly(float distance) {
        return m -> {
            m.depth.setEnable(true);
            m.depth.distance = distance;
        };
    }

    /** A sheet that takes the life of the particle. */
    private static Consumer<KilaMaterial> plays(int columns, int rows) {
        return m -> {
            sheet(m, columns, rows);
            m.main.frameSource = KilaMainTexture.FrameSource.DRIVER;
            m.main.frame.bind(KilaDriver.Source.LIFE, 1);
            m.main.frameBlend = true;
        };
    }

    private static Consumer<KilaMaterial> repeats(int columns, int rows, float perSecond, boolean blended) {
        return m -> {
            sheet(m, columns, rows);
            m.main.fps = perSecond;
            m.main.randomStart = true;
            m.main.frameBlend = blended;
        };
    }

    /** A sheet of several of the kind, one for each particle. */
    private static Consumer<KilaMaterial> oneOf(int columns, int rows) {
        return m -> {
            sheet(m, columns, rows);
            m.main.frameSource = KilaMainTexture.FrameSource.DRIVER;
            m.main.randomStart = true;
        };
    }

    private static void sheet(KilaMaterial m, int columns, int rows) {
        m.main.flipbook = true;
        m.main.columns = columns;
        m.main.rows = rows;
    }

    private static Consumer<KilaMaterial> color(float r, float g, float b) {
        return m -> m.color = new HDRColor(r, g, b, 1, 1);
    }

    /** Lies on something: a little nearer than that, and not gone where it touches. */
    private static void lies(KilaMaterial m) {
        m.doubleSided = true;
        m.cameraOffset = 0.06f;
    }

    /**
     * White and shaded by its own shape, for models and sheets in the color of their particles.
     *
     * @param ambient how light its dark side is
     * @param wrap    how far the light reaches round
     */
    public static KilaMaterial plain(float ambient, float wrap) {
        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = ambient;
        material.shading.wrap = wrap;
        return material;
    }

    /** Its parts hide each other in the right order. */
    private static void solid(KilaMaterial m) {
        m.doubleSided = true;
        m.alphaClip = 0.4f;
        m.depthWrite = true;
    }

    /** Painted onto whatever is below or around, over steps and slopes. */
    private static void painted(KilaMaterial m) {
        m.projection.setEnable(true);
        m.projection.depth = 2;
    }

    /** The same picture again and again, as bright as it covers. */
    private static void tiles(KilaMaterial m) {
        m.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        m.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
    }

    private static void fades(KilaMask mask, String texture) {
        mask.setEnable(true);
        mask.texture.texture = texture(texture);
    }

    private static void over(KilaLayer layer, String texture, KilaLayer.Blend blend, float strength) {
        layer.setEnable(true);
        layer.blend = blend;
        layer.texture.texture = texture(texture);
        layer.strength.value = strength;
    }

    // ---- the materials -------------------------------------------------------------------------------------------

    private static void light() {
        add("light", "glow", "glow_soft", glows(1), softly(0.5f));
        add("light", "orb", "glow_core", glows(1.2f), softly(0.4f));
        add("light", "spark", "spark_hard", glows(1.4f));
        add("light", "streak", "spark_streak", glows(1.6f), m -> m.doubleSided = true);
        add("light", "ember", "ember", glows(2), oneOf(2, 2), m -> ramp(m, 0xFF240300, 0xFFB01C00, 0xFFFF6A10, 0xFFFFD890));
        add("light", "star", "flare_star", glows(1.4f), m -> m.cameraOffset = 0.15f);
        add("light", "lens_streak", "flare_anamorphic", glows(1.4f), m -> m.cameraOffset = 0.15f);
        add("light", "burst", "flare_burst", glows(1.2f), m -> m.cameraOffset = 0.15f);
        add("light", "bokeh", "bokeh", glows(0.5f), softly(0.4f));
        add("light", "light_shaft", "light_shaft", glows(0.8f), softly(1), m -> {
            m.doubleSided = true;
            over(m.layer, "noise_value", KilaLayer.Blend.MULTIPLY, 0.55f);
            m.layer.affectsColor = false;
            m.layer.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
            m.layer.texture.tiling(1.2f, 0.25f).scroll(0.03f, 0.01f);
        });
    }

    private static void fire() {
        add("fire", "flame", "flame", burns(1.7f, FIRE), plays(8, 8), softly(0.35f));
        add("fire", "flame_blue", "flame", burns(1.9f, 0xFF040A40, 0xFF0A34D0, 0xFF2A8CFF, 0xFF8AE0FF, 0xFFF0FFFF), plays(8, 8), softly(0.35f));
        add("fire", "fire", "fire", burns(1.7f, FIRE), repeats(8, 8, 32, true), softly(0.35f));
        add("fire", "explosion", "explosion", burns(1.35f), plays(8, 8), softly(0.8f), m -> m.additive = 0.15f);
        add("fire", "smoke", "smoke", color(0.8f, 0.8f, 0.82f), plays(8, 8), softly(0.8f), MaterialLibrary::lit);
        add("fire", "smoke_cloud", "smoke_puff", color(0.8f, 0.8f, 0.82f), oneOf(2, 2), softly(0.8f), MaterialLibrary::lit);
        add("fire", "dust", "dust_puff", color(0.78f, 0.7f, 0.58f), oneOf(2, 2), softly(0.7f), MaterialLibrary::lit);
        add("fire", "mist", "noise_value", softly(1.2f), MaterialLibrary::tiles, m -> {
            m.main.texture.tiling(0.6f, 0.6f).scroll(0.015f, 0.02f);
            over(m.layer, "noise_value", KilaLayer.Blend.MULTIPLY, 0.8f);
            m.layer.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
            m.layer.texture.tiling(1.1f, 1.1f).scroll(-0.025f, 0.012f);
            m.color = new HDRColor(0.85f, 0.88f, 0.92f, 1, 1.1f);
            fades(m.mask1, "mask_round");
            m.distortion.setEnable(true);
            m.distortion.strength.value = 0.05f;
        });
    }

    private static void lit(KilaMaterial m) {
        m.lit.setEnable(true);
    }

    private static void ground() {
        add("ground", "glow", "glow_soft", glows(1), MaterialLibrary::lies);
        add("ground", "shockwave", "shock_ring", glows(1.4f), MaterialLibrary::lies);
        add("ground", "shockwave_air", "shock_ring", MaterialLibrary::lies, m -> {
            m.worldLight = false;
            m.fog = false;
            m.color = new HDRColor(1, 1, 1, 1, 1.12f);
            m.screenDistortion.setEnable(true);
            m.screenDistortion.strength.value = 0.035f;
        });
        add("ground", "dust_ring", "dust_ring", color(0.78f, 0.7f, 0.58f), MaterialLibrary::lies, MaterialLibrary::lit);
        add("ground", "scorch", "scorch", MaterialLibrary::lies);
        add("ground", "cracks", "cracks", MaterialLibrary::lies);
        add("ground", "cracks_glowing", "cracks", MaterialLibrary::glowing, MaterialLibrary::lies);
        add("ground", "crater", "crater", color(0.62f, 0.53f, 0.44f), MaterialLibrary::lies);
    }

    /** What is dark in the picture is what glows. */
    private static void glowing(KilaMaterial m) {
        m.blend = BlendMode.Preset.PREMULTIPLIED;
        m.additive = 0.25f;
        m.worldLight = false;
        m.color = new HDRColor(1, 1, 1, 1, 2);
        ramp(m, 0xFFFFC060, 0xFFFF6A18, 0xFF8A1C04, 0xFF1A0400, 0xFF080200);
        over(m.layer, "noise_value", KilaLayer.Blend.MULTIPLY, 0.55f);
        m.layer.texture.tiling(1.5f, 1.5f).scroll(0.04f, 0.07f);
    }

    private static void water() {
        add("water", "drop", "drop", color(0.86f, 0.95f, 1), m -> m.doubleSided = true);
        add("water", "splash", "splash", color(0.86f, 0.95f, 1), plays(4, 4), m -> m.doubleSided = true);
        add("water", "bubble", "bubble", softly(0.15f));
        add("water", "ripples", "ripples", color(0.9f, 0.97f, 1), MaterialLibrary::lies);
        add("water", "caustics", "caustics", glows(1.3f), MaterialLibrary::tiles, MaterialLibrary::lies, MaterialLibrary::caustics);
    }

    /** Two of them on their way through each other. */
    private static void caustics(KilaMaterial m) {
        m.color = new HDRColor(0.62f, 0.9f, 1, 1, 2.4f);
        m.main.texture.scroll(0.035f, 0.02f);
        over(m.layer, "caustics", KilaLayer.Blend.MULTIPLY, 0.55f);
        m.layer.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
        m.layer.texture.tiling(0.8f, 0.8f).scroll(-0.03f, 0.025f);
        m.distortion.setEnable(true);
        m.distortion.strength.value = 0.025f;
        fades(m.mask1, "mask_round");
    }

    private static void nature() {
        add("nature", "snowflake", "snowflakes", oneOf(2, 2), m -> m.doubleSided = true);
        add("nature", "leaf", "leaves", oneOf(2, 2), MaterialLibrary::solid, m -> ramp(m, 0xFF16300C, 0xFF3C7A1E, 0xFF7DB43C, 0xFFD3E48A));
        add("nature", "leaf_autumn", "leaves", oneOf(2, 2), MaterialLibrary::solid, m -> {
            ramp(m, 0xFF5E1408, 0xFFB43A0E, 0xFFE8881C, 0xFFF9D872);
            m.ramp.offset.value = -0.16f;
            m.ramp.offset.bind(KilaDriver.Source.RANDOM, 0.34f);
        });
        add("nature", "petal", "petals", oneOf(2, 2), MaterialLibrary::solid, m -> ramp(m, 0xFFB03468, 0xFFE67AA6, 0xFFFFBCD6, 0xFFFFF0F6));
        add("nature", "feather", "feather", MaterialLibrary::solid, m -> m.alphaClip = 0.2f);
        add("nature", "shard", "shards", color(0.86f, 0.95f, 1), oneOf(2, 2), m -> m.doubleSided = true);
        add("nature", "debris", "debris", oneOf(4, 4), MaterialLibrary::solid);
    }

    private static void magic() {
        for (var circle : List.of("arcane", "celestial", "seal")) {
            add("magic", "circle_" + circle, "circle_" + circle, MaterialLibrary::circle, MaterialLibrary::lies);
        }
        add("magic", "rune", "runes", glows(1.2f), oneOf(4, 4), m -> m.doubleSided = true);
        add("magic", "slash", "slash", glows(1.5f), m -> {
            m.doubleSided = true;
            m.dissolve.setEnable(true);
            m.dissolve.texture.texture = texture("noise_value");
            m.dissolve.texture.tiling(1.6f, 1.6f);
            m.dissolve.progress.value = -0.4f;
            m.dissolve.progress.bind(KilaDriver.Source.LIFE, 1.4f);
            m.dissolve.softness = 0.25f;
            m.dissolve.edgeWidth.value = 0;
        });
        add("magic", "swirl", "swirl", glows(1.2f), softly(0.4f), m -> {
            m.doubleSided = true;
            m.main.texture.rotationSpeed = -70;
            m.main.texture.wrap(KilaTexture.Wrap.CLIP, KilaTexture.Wrap.CLIP);
        });
        add("magic", "glitch", "glitch", glows(1.2f), repeats(4, 4, 14, false), m -> {
            m.doubleSided = true;
            m.main.texture.nearest = true;
            m.main.dispersion = true;
            m.main.dispersionAmount.value = 0.02f;
        });
    }

    private static void circle(KilaMaterial m) {
        glows(1.4f).accept(m);
        m.main.texture.rotationSpeed = 12;
        m.main.texture.wrap(KilaTexture.Wrap.CLIP, KilaTexture.Wrap.CLIP);
        over(m.layer, "noise_value", KilaLayer.Blend.MULTIPLY, 0.5f);
        m.layer.affectsAlpha = false;
        m.layer.texture.scroll(0.05f, 0.09f);
    }

    /** Along u to where the trail is now, across it v. What is on them stays behind. */
    private static void trails() {
        add("trail", "soft", "trail_soft", glows(1), MaterialLibrary::band);
        add("trail", "streaks", "trail_streaks", glows(1.2f), MaterialLibrary::band, m -> m.main.texture.scroll(0.5f, 0));
        add("trail", "electric", "trail_electric", glows(1.7f), MaterialLibrary::band, m -> {
            m.main.texture.tiling(2, 1).scroll(1.7f, 0);
            m.frameRate = 24;
            m.distortion.setEnable(true);
            m.distortion.amount.set(0, 1);
            m.distortion.strength.value = 0.16f;
            m.distortion.texture.scroll(2.3f, 1.1f);
        });
        add("trail", "torn", "trail_torn", MaterialLibrary::band, m -> m.main.texture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP));
        add("trail", "flame", "trail_streaks", burns(1.8f), MaterialLibrary::band, m -> {
            m.main.texture.scroll(0.9f, 0);
            ramp(m, FIRE);
            m.ramp.input = KilaRamp.Input.ALPHA;
            m.distortion.setEnable(true);
            m.distortion.strength.value = 0.1f;
            m.distortion.texture.scroll(0.8f, 0.1f);
        });
        add("trail", "smoke", "noise_value", color(0.8f, 0.8f, 0.82f), MaterialLibrary::tiles, MaterialLibrary::lit, m -> {
            m.doubleSided = true;
            m.main.texture.tiling(1, 0.4f).scroll(0.12f, 0.02f);
            over(m.layer, "noise_wisps", KilaLayer.Blend.ADD, 0.9f);
            m.layer.texture.tiling(0.7f, 0.5f).scroll(0.2f, 0);
            m.mask1.setEnable(true);
            m.mask1.texture.texture = texture("trail_soft");
            m.mask1.power = 0.5f;
            m.mask1.texture.channel = KilaTexture.Channel.A;
        });
        add("trail", "beam", "beam_core", glows(1.7f), MaterialLibrary::band, m -> m.main.texture.scroll(-1.4f, 0));
    }

    private static void band(KilaMaterial m) {
        m.doubleSided = true;
        m.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.CLAMP);
    }

    /** All over, for a mesh. */
    private static void surfaces() {
        add("surface", "shield", "hexagons", glows(1), MaterialLibrary::tiles, m -> {
            m.color = new HDRColor(0.3f, 0.68f, 1, 0.55f, 1.6f);
            m.main.texture.tiling(2, 2);
            over(m.layer, "noise_value", KilaLayer.Blend.MULTIPLY, 0.7f);
            m.layer.texture.scroll(0.04f, 0.12f);
            m.fresnel.setEnable(true);
            m.fresnel.power = 3;
            m.depth.setEnable(true);
            m.depth.distance = 0.25f;
            m.depth.contactWidth.value = 0.35f;
        });
        add("surface", "hologram", "scanlines", glows(1), MaterialLibrary::tiles, m -> {
            m.color = new HDRColor(0.35f, 0.9f, 1, 0.7f, 1.5f);
            m.doubleSided = true;
            m.main.texture.tiling(1, 1.5f).scroll(0, 0.12f);
            m.fresnel.setEnable(true);
            m.fresnel.power = 2.5f;
            m.fresnel.color = new HDRColor(0.5f, 0.95f, 1, 1, 1.8f);
        });
        add("surface", "energy", "noise_wisps", glows(1), MaterialLibrary::tiles, m -> {
            m.color = new HDRColor(0.6f, 0.35f, 1, 0.9f, 2.2f);
            m.main.texture.scroll(0.03f, 0.11f);
            over(m.layer, "noise_wisps", KilaLayer.Blend.ADD, 0.6f);
            m.layer.texture.tiling(1.7f, 1.7f).scroll(-0.05f, 0.07f);
            m.distortion.setEnable(true);
            m.fresnel.setEnable(true);
            m.fresnel.color = new HDRColor(0.75f, 0.5f, 1, 1, 2);
        });
        // an OwnTexture
        add("surface", "own", "own", MaterialLibrary::solid, m -> {
            m.main.texture.nearest = true;
            m.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        });
        // burns away as the alpha of a particle goes from 1 to 0
        add("surface", "dissolve", "own", MaterialLibrary::solid, m -> {
            m.main.texture.nearest = true;
            m.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
            m.alphaClip = 0.02f;
            m.dissolve.setEnable(true);
            m.dissolve.texture.texture = texture("noise_value");
            m.dissolve.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
            m.dissolve.texture.tiling(3, 3);
            m.dissolve.progress.value = 1.15f;
            m.dissolve.progress.bind(KilaDriver.Source.VERTEX_A, -1.2f);
            m.dissolve.softness = 0.02f;
            m.dissolve.edgeWidth.value = 0.1f;
            m.dissolve.edgeColor = new HDRColor(1, 0.42f, 0.1f, 1, 4);
        });
        add("surface", "lava", "noise_cracks", m -> {
            m.blend = BlendMode.Preset.OPAQUE;
            m.worldLight = false;
            m.depthWrite = true;
            m.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
            m.main.texture.scroll(0.01f, 0.015f);
            m.color = new HDRColor(1, 1, 1, 1, 1.8f);
            ramp(m, 0xFF160B08, 0xFF4A1206, 0xFFE04A08, 0xFFFFC04A, 0xFFFFF2B0);
            over(m.layer, "noise_value", KilaLayer.Blend.MULTIPLY, 0.5f);
            m.layer.texture.scroll(-0.02f, 0.03f);
            m.distortion.setEnable(true);
            m.distortion.strength.value = 0.02f;
        });
        add("surface", "ice", "noise_cracks", m -> {
            m.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
            ramp(m, 0xFF6FB4DC, 0xFF9CD4F0, 0xFFE4F8FF, 0xFFFFFFFF);
            m.color = new HDRColor(1, 1, 1, 0.8f, 1);
            over(m.layer, "noise_value", KilaLayer.Blend.SCREEN, 0.35f);
            m.fresnel.setEnable(true);
            m.fresnel.color = new HDRColor(0.8f, 0.95f, 1, 1, 1);
        });
    }

    private static void decals() {
        add("decal", "glow", "glow_soft", glows(1), MaterialLibrary::painted);
        add("decal", "scorch", "scorch", MaterialLibrary::painted);
        add("decal", "cracks", "cracks", MaterialLibrary::painted);
        add("decal", "cracks_glowing", "cracks", MaterialLibrary::glowing, MaterialLibrary::painted);
        add("decal", "crater", "crater", color(0.62f, 0.53f, 0.44f), MaterialLibrary::painted);
        add("decal", "ripples", "ripples", color(0.9f, 0.97f, 1), MaterialLibrary::painted);
        add("decal", "caustics", "caustics", glows(1.3f), MaterialLibrary::tiles, MaterialLibrary::caustics, MaterialLibrary::painted);
        for (var circle : List.of("arcane", "celestial", "seal")) {
            add("decal", "circle_" + circle, "circle_" + circle, MaterialLibrary::circle, MaterialLibrary::painted);
        }
    }
}
