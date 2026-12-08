package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import com.lowdragmc.photon.client.gameobject.emitter.data.AdditionalGPUDataSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.render.PhotonPipelines;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Every number the Kila shaders and the Java side must agree on, read out of the shipped GLSL — a drift
 * compiles and renders, just wrongly, so nothing else would notice.
 */
class KilaLockstepTest {

    private static String shader(String path) throws IOException {
        try (InputStream in = Objects.requireNonNull(
                KilaLockstepTest.class.getResourceAsStream("/assets/photon/shaders/" + path), path + " missing")) {
            // the checks below match "\n": a CRLF checkout must not fail them
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }

    @Test
    void parameterSlotsMatchTheFragmentMacros() throws IOException {
        var fsh = shader("core/kila.fsh");
        var macro = Pattern.compile("#define KILA_([A-Z0-9_]+) kilaP(\\d)\\.([xyzw]{1,2})");
        var slots = new HashMap<String, int[]>();
        var matcher = macro.matcher(fsh);
        while (matcher.find()) {
            var name = matcher.group(1);
            int group = Integer.parseInt(matcher.group(2));
            var swizzle = matcher.group(3);
            if (swizzle.length() == 1) {
                slots.put(name, new int[]{group, "xyzw".indexOf(swizzle.charAt(0))});
            } else {
                // a two-component macro carries an _U / _V pair
                slots.put(name + "_U", new int[]{group, "xyzw".indexOf(swizzle.charAt(0))});
                slots.put(name + "_V", new int[]{group, "xyzw".indexOf(swizzle.charAt(1))});
            }
        }
        for (var param : KilaParam.values()) {
            if (param == KilaParam.VERTEX_OFFSET_STRENGTH) continue; // read in the vertex stage only
            var slot = slots.get(param.name());
            assertNotNull(slot, "kila.fsh has no KILA_" + param.name() + " macro");
            assertEquals(param.group, slot[0], param + " group");
            assertEquals(param.component, slot[1], param + " component");
        }
        var vsh = shader("core/kila.vsh");
        assertTrue(vsh.contains("position += direction * push * kilaP4.w;"),
                "the vertex offset strength is read from kilaP4.w in kila.vsh");
        assertEquals(4, KilaParam.VERTEX_OFFSET_STRENGTH.group);
        assertEquals(3, KilaParam.VERTEX_OFFSET_STRENGTH.component);
        for (int group = 0; group < KilaParam.GROUPS; group++) {
            assertTrue(vsh.contains("out vec4 kilaP" + group + ";"), "kila.vsh writes kilaP" + group);
            assertTrue(fsh.contains("in vec4 kilaP" + group + ";"), "kila.fsh reads kilaP" + group);
        }
    }

    /**
     * A macro the shader defines must not share a name with a switch the layout passes in: the shader's own
     * {@code #define} would turn the {@code #ifdef} on for every variant, and redefine it for the ones that set it.
     */
    @Test
    void noShaderMacroShadowsAFeatureSwitch() throws IOException {
        var defined = new HashSet<String>();
        var tested = new HashSet<String>();
        var define = Pattern.compile("(?m)^\\s*#define\\s+(\\w+)");
        var test = Pattern.compile("#ifn?def\\s+(\\w+)|defined\\((\\w+)\\)");
        // "#ifndef X / #define X <default>" is a default for a value the layout may pass: tested by its guard only
        var fallback = Pattern.compile("#ifndef\\s+(\\w+)\\s*\\R\\s*#define\\s+\\1\\s");
        var fallbacks = new HashSet<String>();
        for (var path : List.of("core/kila.fsh", "core/kila.vsh", "include/kila_lib.glsl")) {
            var source = shader(path);
            var m = fallback.matcher(source);
            while (m.find()) fallbacks.add(m.group(1));
            m = define.matcher(source);
            while (m.find()) defined.add(m.group(1));
            m = test.matcher(source);
            while (m.find()) {
                var name = m.group(1) != null ? m.group(1) : m.group(2);
                if (fallbacks.contains(name) && m.group().startsWith("#ifndef")) continue;
                tested.add(name);
            }
            // an include's guard (#ifndef X_GLSL / #define X_GLSL) is the one macro both defined and tested on purpose
            defined.removeIf(name -> name.endsWith("_GLSL"));
            tested.removeIf(name -> name.endsWith("_GLSL"));
        }
        // every switch on, each in a layout of its own so none is left out for the samplers
        var main = new KilaMainTexture();
        main.flipbook = true;
        main.frameBlend = true;
        main.dispersion = true;
        main.texture.uvSource = KilaTexture.UvSource.WORLD_XZ;
        var dissolve = new KilaDissolve();
        dissolve.direction = KilaDissolve.Direction.TEXTURE;
        var distortion = new KilaDistortion();
        distortion.mode = KilaDistortion.Mode.FLOW_MAP;
        var mask = new KilaMask(1);
        mask.texture.noise(KilaTexture.Noise.GRADIENT, 4);
        var noisyDissolve = new KilaDissolve();
        noisyDissolve.texture.noise(KilaTexture.Noise.SIMPLE, 4);
        var noisyDistortion = new KilaDistortion();
        noisyDistortion.texture.noise(KilaTexture.Noise.SIMPLE, 4);
        var layeredDistortion = new KilaDistortion();
        layeredDistortion.second.enable = true;
        layeredDistortion.third.enable = true;
        layeredDistortion.third.texture.noise(KilaTexture.Noise.GRADIENT, 5);
        layeredDistortion.mask = KilaDistortion.Mask.TEXTURE;
        var swappedDistortion = new KilaDistortion();
        swappedDistortion.second.enable = true;
        swappedDistortion.second.texture.noise(KilaTexture.Noise.SIMPLE, 3);
        swappedDistortion.third.enable = true;
        swappedDistortion.third.texture.texture = KilaTextures.NOISE_CLOUD;
        var noisyMaskDistortion = new KilaDistortion();
        noisyMaskDistortion.mask = KilaDistortion.Mask.TEXTURE;
        noisyMaskDistortion.maskTexture.noise(KilaTexture.Noise.SIMPLE, 2);
        noisyMaskDistortion.mode = KilaDistortion.Mode.FLOW_MAP;
        var screen = new KilaScreenDistortion();
        screen.texture.noise(KilaTexture.Noise.SIMPLE, 4);
        var vertex = new KilaVertexOffset();
        vertex.texture.noise(KilaTexture.Noise.SIMPLE, 4);
        main.randomRow = true;
        dissolve.edgeGradient = true;
        var depth = new KilaDepth();
        depth.measure = KilaDepth.Measure.SURFACE;
        depth.contactGradient = true;
        depth.contactBreakup = 1;
        var texturedDepth = new KilaDepth();
        texturedDepth.contactBreakup = 1;
        texturedDepth.contactNoise.noise = KilaTexture.Noise.TEXTURE;
        main.motionVectors = true;
        var heightShading = new KilaShading();
        heightShading.bump = KilaShading.Bump.HEIGHT;
        var texturedHeight = new KilaShading();
        texturedHeight.bump = KilaShading.Bump.HEIGHT;
        texturedHeight.height.noise = KilaTexture.Noise.TEXTURE;
        var mappedShading = new KilaShading();
        mappedShading.bump = KilaShading.Bump.NORMAL_MAP;
        mappedShading.model = KilaShading.Model.SIX_WAY;
        var normalScreen = new KilaScreenDistortion();
        normalScreen.source = KilaScreenDistortion.Source.NORMAL;
        normalScreen.chromatic = 0.5f;
        var emitterBox = new KilaProjection();
        emitterBox.orientation = KilaProjection.Orientation.EMITTER;
        var particleBox = new KilaProjection();
        particleBox.orientation = KilaProjection.Orientation.PARTICLE;
        var encodedScreen = new KilaScreenDistortion();
        encodedScreen.gainY = -1;
        encodedScreen.offsetU.value = 0.25f;
        var fringedStack = new KilaScreenDistortion();
        fringedStack.stack = true;
        fringedStack.stacking = true;
        fringedStack.chromatic = 0.5f;
        fringedStack.vectorOnly = true;
        var noisyParallax = new KilaParallax();
        noisyParallax.height.noise(KilaTexture.Noise.GRADIENT, 4);
        var linkedMask = new KilaMask(1);
        linkedMask.strengthLink.bind(KilaLink.Source.LIFE, 1);
        linkedMask.powerLink.bindCustom(1, 2, 1);
        var linkedFresnel = new KilaFresnel();
        linkedFresnel.colorLink.bindCustom(2, KilaColorLink.Mode.MULTIPLY);
        var passed = new HashSet<String>();
        for (var module : List.of(main, new KilaLayer(), mask, new KilaMask(2), dissolve, noisyDissolve, distortion,
                noisyDistortion, layeredDistortion, swappedDistortion, noisyMaskDistortion, new KilaUvEffects(), new KilaProjection(), screen, new KilaScreenDistortion(), new KilaRamp(), new KilaFresnel(),
                vertex, new KilaVertexOffset(), new KilaDepth(), depth, texturedDepth, new KilaLayer(2), heightShading,
                texturedHeight, mappedShading, normalScreen, new KilaMatcap(), new KilaVolume(), new KilaSimpleModules.CameraFade(),
                new KilaSimpleModules.ColorAdjust(), new KilaSimpleModules.Pixelate(), new KilaSimpleModules.Lit(),
                emitterBox, particleBox, encodedScreen, fringedStack, new KilaParallax(), noisyParallax, linkedMask,
                linkedFresnel)) {
            module.setEnable(true);
            for (var name : KilaLayout.surface().build(List.of(module)).defines) passed.add(name.split(" ")[0]);
        }
        assertTrue(passed.containsAll(List.of("KILA_DISPERSION", "KILA_FLOWMAP", "KILA_MASK1_NOISE", "KILA_SCREEN_NOISE",
                "KILA_WORLD_UV", "KILA_TEX_MAIN", "KILA_P5", "KILA_P6", "KILA_FLIPBOOK_RANDOM", "KILA_DISSOLVE_RAMP",
                "KILA_REL_POS", "KILA_CONTACT_RAMP", "KILA_CONTACT_BREAKUP", "KILA_CONTACT_NOISE", "KILA_TEX_CONTACT",
                "KILA_SCREEN_DEPTH", "KILA_LAYER2", "KILA_SHADING", "KILA_BUMP", "KILA_BUMP_HEIGHT", "KILA_BUMP_NOISE",
                "KILA_SIXWAY", "KILA_TEX_SIXWAY", "KILA_TEX_BUMP", "KILA_SCREEN_NORMAL", "KILA_SCREEN_CHROMA", "KILA_MATCAP",
                "KILA_VOLUME", "KILA_VOLUME_CLIP", "KILA_FLIPBOOK_MOTION", "KILA_TEX_MOTION", "KILA_PROJECTION_BOX",
                "KILA_PROJECTION_PARTICLE", "KILA_SCREEN_ENCODE", "KILA_SCREEN_UV_OFFSET", "KILA_P7", "KILA_SCREEN_STACK_CHROMA",
                "KILA_PARALLAX", "KILA_PARALLAX_NOISE", "KILA_TEX_PARALLAX", "KILA_DISTORT2", "KILA_DISTORT3",
                "KILA_DISTORT3_NOISE", "KILA_TEX_DISTORT2", "KILA_DISTORT_MASK", "KILA_TEX_DISTORT_MASK",
                "KILA_DISTORT_MASK_NOISE", "KILA_LINKS0", "KILA_LINK_MASK1_STRENGTH", "KILA_LINK_MASK1_POWER",
                "KILA_COLOR_LINKS", "KILA_CUSTOM2", "KILA_CLINK_FRESNEL")),
                passed.toString());
        for (var name : defined) {
            assertFalse(tested.contains(name), name + " is #defined in the shader and also tested with #ifdef");
            if (fallbacks.contains(name)) continue;
            assertFalse(passed.contains(name), name + " is #defined in the shader and also passed in by the layout");
        }
    }

    @Test
    void linkSlotsMatchTheShaders() throws IOException {
        var fsh = shader("core/kila.fsh");
        var vsh = shader("core/kila.vsh");
        assertTrue(KilaLink.Slot.values().length <= KilaLink.Slot.GROUPS * 4, "every slot fits a kilaLink varying");
        for (int group = 0; group < KilaLink.Slot.GROUPS; group++) {
            assertTrue(vsh.contains("out vec4 kilaLink" + group + ";"), "kila.vsh writes kilaLink" + group);
            assertTrue(vsh.contains("kilaLink" + group + " = kila_drive(vec4(0.0), KilaLinkScale" + group + ", KilaLinkSrc"
                    + group + ", data);"), "kila.vsh resolves kilaLink" + group);
            assertTrue(fsh.contains("in vec4 kilaLink" + group + ";"), "kila.fsh reads kilaLink" + group);
        }
        for (var slot : KilaLink.Slot.values()) {
            var name = "KILA_LINK_" + slot.name();
            var fallback = Pattern.compile("#ifndef " + name + "\\R#define " + name + " 0\\.0\\R");
            assertTrue(fallback.matcher(fsh).find(), "kila.fsh has a 0.0 default for " + name);
            var uses = Pattern.compile("\\b" + name + "\\b").matcher(fsh).results().count();
            assertTrue(uses >= 3, name + " is never added to the number it links");
        }
        for (int stream = 0; stream < 4; stream++) {
            assertTrue(vsh.contains("kilaCustom" + stream + " = photon_custom_data(" + stream + ");"));
            assertTrue(fsh.contains("in vec4 kilaCustom" + stream + ";"));
        }
        assertEquals(1, KilaColorLink.Mode.MULTIPLY.ordinal() + 1);
        assertEquals(2, KilaColorLink.Mode.REPLACE.ordinal() + 1);
        assertTrue(fsh.contains("return mode > 1.5 ? linked : mode > 0.5 ? base * linked : base;"));
        for (var slot : KilaColorLink.Slot.values()) {
            var use = Pattern.compile("#ifdef KILA_CLINK_" + slot.name() + "\\R#define (\\w+) kila_link_color\\((\\w+), KILA_CLINK_"
                    + slot.name() + ", KilaColorLink(\\d)\\.([xyzw])\\)\\R#else\\R#define \\1 \\2\\R").matcher(fsh);
            assertTrue(use.find(), "kila.fsh resolves the " + slot + " colour link");
            assertEquals(slot.group, Integer.parseInt(use.group(3)), slot + " group");
            assertEquals(slot.component, "xyzw".indexOf(use.group(4)), slot + " component");
            var macro = use.group(1);
            assertTrue(Pattern.compile("\\b" + macro + "\\.rgb").matcher(fsh).find()
                    || Pattern.compile("\\b" + macro + " \\*").matcher(fsh).find(), macro + " is never read");
            var unlinked = Pattern.compile("(?m)^#define " + macro + " .*$").matcher(fsh).replaceAll("");
            assertFalse(Pattern.compile("\\b" + use.group(2) + "(\\.rgb| \\*)").matcher(unlinked).find(),
                    use.group(2) + " is still read past its link");
        }
    }

    @Test
    void driverSourceCodesMatchTheVertexShader() throws IOException {
        var vsh = shader("core/kila.vsh");
        assertTrue(vsh.contains("if (code == 0) return 0.0;"));
        assertEquals(0, KilaDriver.Source.CONSTANT.code);
        assertTrue(vsh.contains("if (code <= 4) return data.Color[code - 1];"));
        assertEquals(1, KilaDriver.Source.VERTEX_R.code);
        assertEquals(4, KilaDriver.Source.VERTEX_A.code);
        Map<KilaDriver.Source, String> calls = Map.of(
                KilaDriver.Source.LIFE, "photon_data_t()",
                KilaDriver.Source.RANDOM, "photon_data_random()",
                KilaDriver.Source.POINT_LIFE, "photon_data_point_life()",
                KilaDriver.Source.POINT_T, "photon_data_point_t()");
        calls.forEach((source, call) -> assertTrue(vsh.contains("if (code == " + source.code + ") return " + call + ";"),
                source + " is code " + source.code + " -> " + call));
        assertTrue(vsh.contains("int c = code - " + KilaDriver.Source.CUSTOM.code + ";"));
        var custom = new KilaDriver().bindCustom(3, 2, 1);
        assertEquals(KilaDriver.Source.CUSTOM.code + 3 * 4 + 2, custom.code());
        assertTrue(vsh.contains("return photon_custom_data(c / 4)[c % 4];"));
    }

    @Test
    void uvFlagsMatchTheLibrary() throws IOException {
        var lib = shader("include/kila_lib.glsl");
        assertTrue(lib.contains("#define KILA_UV_POLAR " + KilaTexture.FLAG_POLAR));
        assertTrue(lib.contains("#define KILA_UV_SCREEN " + KilaTexture.FLAG_SCREEN));
        assertTrue(lib.contains("#define KILA_UV_CLIP_U " + KilaTexture.FLAG_CLIP_U));
        assertTrue(lib.contains("#define KILA_UV_CLIP_V " + KilaTexture.FLAG_CLIP_V));
        assertTrue(lib.contains("#define KILA_UV_WORLD_XZ " + KilaTexture.FLAG_WORLD_XZ));
        assertTrue(lib.contains("#define KILA_UV_WORLD_XY " + KilaTexture.FLAG_WORLD_XY));
        assertTrue(lib.contains("#define KILA_UV_WORLD_ZY " + KilaTexture.FLAG_WORLD_ZY));
        assertTrue(lib.contains("if ((flags & KILA_UV_WORLD_XZ) != 0) return world.xz;"));
        assertTrue(lib.contains("if ((flags & KILA_UV_WORLD_XY) != 0) return world.xy;"));
        assertTrue(lib.contains("if ((flags & KILA_UV_WORLD_ZY) != 0) return world.zy;"));
        int all = 0;
        for (var source : KilaTexture.UvSource.values()) {
            assertEquals(0, all & source.flag, source + " shares a bit");
            all |= source.flag;
        }
        assertEquals(0, all & (KilaTexture.FLAG_POLAR | KilaTexture.FLAG_CLIP_U | KilaTexture.FLAG_CLIP_V),
                "uv sources overlap the other flags");
        for (int i = 0; i < KilaLayout.MAX_TEXTURES; i++) {
            assertTrue(lib.contains("#ifdef KILA_TEX" + i + "\nuniform sampler2D KilaTex" + i + ";")
                            || lib.contains("#ifdef KILA_TEX" + i + "\r\nuniform sampler2D KilaTex" + i + ";"),
                    "kila_lib.glsl declares KilaTex" + i);
        }
        assertFalse(lib.contains("KilaTex" + KilaLayout.MAX_TEXTURES + ";"), "more samplers declared than MAX_TEXTURES");
    }

    @Test
    void noiseTypesMatchTheLibrary() throws IOException {
        var lib = shader("include/kila_lib.glsl");
        assertEquals(0, KilaTexture.Noise.TEXTURE.ordinal(), "0 is a texture slot, never handed to kila_noise");
        assertTrue(lib.contains("if (type == " + KilaTexture.Noise.SIMPLE.ordinal() + ") {"));
        assertTrue(lib.contains("if (type == " + KilaTexture.Noise.GRADIENT.ordinal() + ") return kila_gradient_noise("));
        assertEquals(KilaTexture.Noise.values().length - 1, KilaTexture.Noise.VORONOI.ordinal(),
                "voronoi is kila_noise's fall-through");
        assertTrue(lib.contains("return kila_voronoi(uv, 2.0 + kila_time() * noise.z, noise.y);"));
    }

    @Test
    void debugViewsMatchTheFragmentShader() throws IOException {
        var fsh = shader("core/kila.fsh");
        assertEquals(0, KilaMaterial.DebugView.OFF.ordinal());
        assertTrue(fsh.contains("if (view != " + KilaMaterial.DebugView.OFF.ordinal() + ") {"));
        assertTrue(fsh.contains("view == " + KilaMaterial.DebugView.MAIN.ordinal() + " ? debugMain.rgb * debugMain.a"));
        assertTrue(fsh.contains("view == " + KilaMaterial.DebugView.ALPHA.ordinal() + " ? vec3(c.a)"));
        assertTrue(fsh.contains("view == " + KilaMaterial.DebugView.MASK.ordinal() + " ? vec3(debugMask)"));
        assertTrue(fsh.contains("view == " + KilaMaterial.DebugView.DISSOLVE.ordinal() + " ? vec3(debugNoise)"));
        assertTrue(fsh.contains("view == " + KilaMaterial.DebugView.DISTORTION.ordinal() + " ? vec3(debugFlow"));
        assertTrue(fsh.contains("view == " + KilaMaterial.DebugView.NORMAL.ordinal() + " ? kilaNormal * 0.5 + 0.5"));
        assertEquals(KilaMaterial.DebugView.values().length - 1, KilaMaterial.DebugView.UV.ordinal(),
                "uv is the views' fall-through");
        assertTrue(fsh.contains(": vec3(fract(kilaMeshUv), 0.0);"));
    }

    /** The inspector's slot thumbnail reads the slot the way the material does. */
    @Test
    void slotPreviewMatchesTheTextureKinds() throws IOException {
        var fsh = shader("core/kila_preview.fsh");
        assertTrue(fsh.contains("if (reads == " + KilaUI.TextureKind.COLOR.ordinal() + ") {"));
        assertTrue(fsh.contains("} else if (reads == " + KilaUI.TextureKind.SCALAR.ordinal() + ") {"));
        assertEquals(KilaUI.TextureKind.values().length - 1, KilaUI.TextureKind.VECTOR.ordinal(),
                "red and green is the preview's fall-through");
        assertTrue(fsh.contains("#include <photon:kila_lib.glsl>"), "the same uv chain and noise as the material");
        assertTrue(fsh.contains("kila_noise(uv, KilaPreviewNoise)") && fsh.contains("kila_noise2(uv, KilaPreviewNoise)"));
    }

    @Test
    void colorModesMatchTheLibrary() throws IOException {
        var lib = shader("include/kila_lib.glsl");
        assertTrue(lib.contains("if (mode == " + KilaTexture.ColorMode.RED_AS_ALPHA.ordinal() + ") return vec4(t.rgb, t.r);"));
        assertTrue(lib.contains("if (mode == " + KilaTexture.ColorMode.ALPHA_ONLY.ordinal() + ") return vec4(1.0, 1.0, 1.0, t.a);"));
        assertTrue(lib.contains("if (mode == " + KilaTexture.ColorMode.LUMINANCE_AS_ALPHA.ordinal() + ") return vec4(t.rgb, kila_luma(t.rgb));"));
    }

    @Test
    void outputAndVertexColorModesMatchTheFragmentShader() throws IOException {
        var fsh = shader("core/kila.fsh");
        assertTrue(fsh.contains("if (preset == " + BlendMode.Preset.PREMULTIPLIED.ordinal() + ") {"));
        assertEquals(0, BlendMode.Preset.ALPHA.ordinal(), "a slot-state material outputs straight colour as ALPHA");
        assertTrue(fsh.contains("} else if (preset == " + BlendMode.Preset.MULTIPLY.ordinal() + ") {"));
        assertTrue(fsh.contains("} else if (preset == " + BlendMode.Preset.OPAQUE.ordinal() + ") {"));
        assertTrue(fsh.contains("if (vertexMode == " + KilaMaterial.VertexColor.MULTIPLY.ordinal() + ") {"));
        assertTrue(fsh.contains("} else if (vertexMode == " + KilaMaterial.VertexColor.ALPHA_ONLY.ordinal() + ") {"));
        assertTrue(fsh.contains("} else if (vertexMode == " + KilaMaterial.VertexColor.RGB_ONLY.ordinal() + ") {"));
    }

    @Test
    void depthOptionsMatchTheFragmentShader() throws IOException {
        var fsh = shader("core/kila.fsh");
        assertEquals(1, KilaDepth.Measure.SURFACE.ordinal());
        assertTrue(fsh.contains("if (KilaDepthOpts.y == " + KilaDepth.Measure.SURFACE.ordinal() + ") {"));
        assertEquals(1, KilaDepth.ContactMode.REPLACE.ordinal());
        assertTrue(fsh.contains("vec3 over = KilaDepthOpts.z == " + KilaDepth.ContactMode.REPLACE.ordinal()
                + " ? color * glow + under * (1.0 - glow) : under + color * glow;"));
        assertEquals(KilaDepth.ContactMode.values().length - 1, KilaDepth.ContactMode.REPLACE.ordinal(),
                "anything else adds");
    }

    @Test
    void projectionOrientationMatchesTheFragmentShader() throws IOException {
        var fsh = shader("core/kila.fsh");
        assertEquals(0, KilaProjection.Orientation.GROUND.ordinal());
        assertEquals(1, KilaProjection.Orientation.QUAD.ordinal(), "saved and mirrored ordinals only ever grow");
        int quad = fsh.indexOf("if (KilaProjectionShape.x > 0.5) {");
        assertTrue(quad >= 0 && fsh.indexOf("up = n / area;", quad) - quad < 60, "QUAD is the quad's own plane");
        // the posed modes are variants of their own, never the uniform branch above
        for (var orientation : KilaProjection.Orientation.values()) {
            var projection = new KilaProjection();
            projection.setEnable(true);
            projection.orientation = orientation;
            var defines = KilaLayout.surface().build(List.of(projection)).defines;
            assertEquals(orientation.posed(), defines.contains("KILA_PROJECTION_BOX"), orientation.name());
            assertEquals(orientation == KilaProjection.Orientation.PARTICLE, defines.contains("KILA_PROJECTION_PARTICLE"),
                    orientation.name());
        }
        var vsh = shader("core/kila.vsh");
        int box = vsh.indexOf("#ifdef KILA_PROJECTION_PARTICLE");
        assertTrue(box >= 0 && vsh.indexOf("kilaBoxRotation = photon_data_rotation();", box) > box);
        assertTrue(vsh.indexOf("kilaBoxRotation = photon_data_emitter_rotation();", box) > box);
        assertTrue(vsh.contains("kilaBoxCentre = photon_data_world_position() - KilaCameraPos;"));
        assertTrue(vsh.contains("kilaBoxSize = photon_data_size();"));
    }

    /**
     * The fringe a stacked distortion adds up is summed apart from its push. 1.21 wrote it as a second colour output;
     * a 26.1 render pass has one colour attachment, so StackedDistortion draws the distortion again as
     * {@code KILA_SCREEN_STACK_FRINGE} into a target of its own, which the bend reads as {@code FringeSampler}.
     */
    @Test
    void stackedFringeIsItsOwnDraw() throws IOException {
        var fsh = shader("core/kila.fsh");
        int fringe = fsh.indexOf("#ifdef " + KilaScreenDistortion.STACK_FRINGE_DEFINE);
        assertTrue(fringe > fsh.indexOf("#ifdef KILA_SCREEN_STACK"), "the fringe draw is a variant of the stacked one");
        assertTrue(fsh.indexOf("photon_write(vec4(outPush * KilaScreenParams.z, 0.0, 0.0));", fringe) > fringe);
        assertFalse(fsh.contains("layout(location = 1) out"), "one colour attachment per pass");
        var stack = shader("core/kila_stack.fsh");
        int read = stack.indexOf("#ifdef KILA_STACK_FRINGE");
        assertTrue(read >= 0 && stack.indexOf("uniform sampler2D FringeSampler;", read) > read);
    }

    @Test
    void shadingMatcapAndLayersMatchTheFragmentShader() throws IOException {
        var fsh = shader("core/kila.fsh");
        assertEquals(1, KilaShading.Normal.SPHERE.ordinal());
        assertTrue(fsh.contains("if (KilaShadingOpts.x == " + KilaShading.Normal.SPHERE.ordinal() + ") {"));
        assertTrue(fsh.contains("int capBlend = int(KilaMatcap.y + 0.5);"));
        assertTrue(fsh.contains("capBlend == " + KilaMatcap.Blend.ADD.ordinal() + " ? c.rgb + cap * capStrength : capBlend == "
                + KilaMatcap.Blend.MULTIPLY.ordinal() + " ? "));
        assertEquals(KilaMatcap.Blend.values().length - 1, KilaMatcap.Blend.REPLACE.ordinal(), "replace is the fall-through");
        assertTrue(fsh.contains("if (mode == " + KilaLayer.Blend.MULTIPLY.ordinal() + ") {"));
        assertTrue(fsh.contains("} else if (mode == " + KilaLayer.Blend.ADD.ordinal() + ") {"));
        assertTrue(fsh.contains("} else if (mode == " + KilaLayer.Blend.LERP.ordinal() + ") {"));
        assertEquals(KilaLayer.Blend.values().length - 1, KilaLayer.Blend.SCREEN.ordinal(), "screen is the fall-through");
    }

    @Test
    void distortionTargetsMatchTheFragmentShader() throws IOException {
        var fsh = shader("core/kila.fsh");
        for (var target : KilaDistortion.Target.values()) {
            assertTrue(fsh.contains("#define KILA_FLOW_" + target.name() + " " + target.bit), target.name());
        }
        assertTrue(fsh.contains("return mask == " + KilaDistortion.Mask.U.ordinal() + " ? kilaMeshUv.x : mask == "
                + KilaDistortion.Mask.V.ordinal() + " ? kilaMeshUv.y"));
        assertTrue(fsh.contains(": mask == " + KilaDistortion.Mask.RADIAL.ordinal()
                + " ? 1.0 - clamp(length(kilaMeshUv - 0.5) * 2.0, 0.0, 1.0) : 1.0;"));
    }

    @Test
    void blendPresetsRoundTrip() {
        for (var preset : BlendMode.Preset.values()) {
            assertEquals(preset, BlendMode.Preset.of(preset.create()), preset.name());
        }
        assertFalse(BlendMode.Preset.OPAQUE.create().isEnableBlend());
    }

    /** Where the branch opening at {@code start} ends: the next #elif/#else/#endif at its own depth. */
    private static int branchEnd(String glsl, int start) {
        int depth = 0;
        int at = glsl.indexOf('\n', start) + 1;
        while (at > 0 && at < glsl.length()) {
            int next = glsl.indexOf('\n', at);
            var line = glsl.substring(at, next < 0 ? glsl.length() : next).trim();
            if (line.startsWith("#if")) {
                depth++;
            } else if (line.startsWith("#endif")) {
                if (depth == 0) return at;
                depth--;
            } else if ((line.startsWith("#elif") || line.startsWith("#else")) && depth == 0) {
                return at;
            }
            at = next + 1;
        }
        return glsl.length();
    }

    /**
     * The CPU path's records use the tile layout, and every instanced kind carries custom data. The buffers are
     * declared only under the define a pipeline sets when it binds them: a declaration must be bound on Vulkan.
     */
    @Test
    void particleDataLayoutsMatchParticleGlsl() throws IOException {
        var glsl = shader("include/particle.glsl");
        assertEquals("PHOTON_CPU_DATA", PhotonPipelines.CPU_DATA_DEFINE);
        int cpu = glsl.indexOf("#ifdef PHOTON_CPU_DATA");
        assertTrue(cpu >= 0, "particle.glsl has a PHOTON_CPU_DATA block");
        var cpuBlock = glsl.substring(cpu, glsl.indexOf("#endif", cpu));
        var tile = PhotonGpuChannels.Kind.TILE;
        assertEquals(PhotonGpuChannels.declaredSlotCount(tile), PhotonGpuChannels.declaredSlotCount(PhotonGpuChannels.Kind.TILE_MODEL),
                "CPU records are written with whichever tile kind the emitter is; both must pack alike");
        // the record stride is the emitter's used slots, set per draw (CpuParticleRecords) — on 26.1 a member of the
        // draw's PhotonCpuData block (PhotonWorldRenderState.writeCpuDataBlock), not a loose uniform
        int cpuData = cpuBlock.indexOf("layout(std140) uniform " + PhotonPipelines.CPU_DATA_BLOCK + " {");
        assertTrue(cpuData >= 0 && cpuBlock.indexOf("int PhotonDataTexels;", cpuData) > cpuData, cpuBlock);
        assertTrue(cpuBlock.contains("#define PHOTON_DATA_TEXELS PhotonDataTexels"), cpuBlock);
        assertTrue(cpuBlock.contains("#define PHOTON_CUSTOM_TEXELS " + AdditionalGPUDataSetting.MAX_CUSTOM_DATA), cpuBlock);
        assertTrue(cpuBlock.contains("uniform " + PhotonPipelines.CPU_DATA_BLOCK), cpuBlock);
        assertFalse(cpuBlock.contains("uniform samplerBuffer"), "the records follow PHOTON_DATA / PHOTON_CUSTOM_DATA");
        assertTrue(glsl.contains("#ifdef " + PhotonPipelines.DATA_DEFINE + "\nuniform samplerBuffer PhotonData;"));
        assertTrue(glsl.contains("#ifdef " + PhotonPipelines.CUSTOM_DATA_DEFINE + "\nuniform samplerBuffer PhotonCustomData;"));
        assertTrue(glsl.contains("#define PHOTON_RECORD_INDEX ((gl_VertexIndex - PhotonRecordBase) / max(PhotonVertsPerParticle, 1))"));
        assertTrue(glsl.contains("texelFetch(PhotonData, PHOTON_RECORD_INDEX * PHOTON_DATA_TEXELS + (slot))"));

        for (var variant : List.of("PARTICLE_INSTANCE", "PARTICLE_MODEL_INSTANCE", "TRAIL_INSTANCE",
                "ARA_TRAIL_INSTANCE", "ARA_TRAIL_TUBE_INSTANCE", "BEAM_INSTANCE")) {
            // the branch that declares the variant's inputs: the only one testing it alone
            int start = glsl.indexOf("#if defined(" + variant + ")\n");
            if (start < 0) start = glsl.indexOf("#elif defined(" + variant + ")\n");
            assertTrue(start >= 0, variant + " declaration block");
            var block = glsl.substring(start, branchEnd(glsl, start));
            assertTrue(block.contains("#define PHOTON_CUSTOM_TEXELS " + AdditionalGPUDataSetting.MAX_CUSTOM_DATA), variant);
        }
        for (var variant : PhotonPipelines.InstancedVariant.values()) {
            assertTrue(variant.usesCustomData, variant + " carries custom data — the Java side uploads it");
        }
        int accessor = glsl.indexOf("vec4 photon_custom_data(int i) {");
        var guard = glsl.substring(glsl.lastIndexOf("#if", accessor), accessor).trim();
        assertEquals("#ifdef " + PhotonPipelines.CUSTOM_DATA_DEFINE, guard,
                "photon_custom_data() reads the buffer wherever the pipeline declares it");
    }

    @Test
    void theVertexStageKeepsTheRecordsItReadsOnItsOwn() {
        var none = Set.<String>of();
        var both = Set.of(KilaPipelines.DATA_DEFINE, KilaPipelines.CUSTOM_DATA_DEFINE);
        var model = KilaPipelines.recordsRead(none, uploaded(PhotonPipelines.InstancedVariant.MODEL, true));
        assertTrue(model.data(), "a model's texture-sheet frame");
        assertFalse(model.customData());
        var vat = KilaPipelines.recordsRead(none, uploaded(PhotonPipelines.InstancedVariant.MODEL_VAT_TANGENT, true));
        assertTrue(vat.data() && vat.customData(), "a VAT phase, and the custom stream that may drive it");
        var tile = KilaPipelines.recordsRead(none, uploaded(PhotonPipelines.InstancedVariant.TILE, true));
        assertFalse(tile.data() || tile.customData(), "a quad reads only what its material does");
        var read = KilaPipelines.recordsRead(both, uploaded(PhotonPipelines.InstancedVariant.TILE, true));
        assertTrue(read.data() && read.customData());
        var missing = KilaPipelines.recordsRead(both, uploaded(PhotonPipelines.InstancedVariant.MODEL_VAT, false));
        assertFalse(missing.data() || missing.customData(), "never a record the pass did not upload");
    }

    private static PhotonPipelines.InstancedGeometryKey uploaded(PhotonPipelines.InstancedVariant variant,
                                                                 boolean records) {
        return new PhotonPipelines.InstancedGeometryKey(variant, variant.layout, records, records);
    }
}
