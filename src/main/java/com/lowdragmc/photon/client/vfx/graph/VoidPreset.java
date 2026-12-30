package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.math.vector.DotNode;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaFresnel;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaLayer;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaLink;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CameraNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import org.joml.Vector3f;

/** Dark magic that goes on until it is told to end: a dome that something boils in, and a whirlwind with arms. All of it is cut out of brush strokes. */
final class VoidPreset extends SpellPreset {
    private static final String RADIUS = "radius", HEIGHT = "height", FIRE = "fire", GLOW = "glow";
    private static final HDRColor HOT = new HDRColor(1, 1, 1, 1, 1.4f), LAVENDER = new HDRColor(0.68f, 0.62f, 1, 1, 1.9f);

    private VoidPreset(VFXGraph graph) {
        super(graph);
    }

    static void dome(VFXGraph graph) {
        var preset = new VoidPreset(graph);
        preset.dome();
        preset.boiling();
        preset.foot();
        graph.arrange();
    }

    static void whirlwind(VFXGraph graph) {
        var preset = new VoidPreset(graph);
        preset.wind();
        preset.arms();
        preset.spikes();
        graph.arrange();
    }

    // ---- what both are made of ---------------------------------------------------------------

    private VFXSystemBuilder stays(String name) {
        var system = graph.system().named(name).capacity(1).world().leaves(0.9f);
        system.spawn(SpawnBurstBlock.class).input("count", 1);
        return system;
    }

    private VFXSystemBuilder streams(String name, int capacity, float perSecond) {
        var system = graph.system().named(name).capacity(capacity).world();
        system.spawn(SpawnRateBlock.class).input("rate", perSecond);
        return system;
    }

    /** From 0 to 1 when it comes. */
    private Value there(float rise) {
        return smoothstep(0f, rise, effectTime()).called("Has grown");
    }

    /** From 1 to 0 once the effect is told to end. */
    private Value lasting() {
        return minus(1f, smoothstep(0f, 0.85f, value(EffectTimeNode.class, "stopped"))).called("Is to stay");
    }

    /** How much of it is eaten: {@code least}, and all of it once the effect is told to end. */
    private Value worn(float least) {
        return lerp(1.05f, least, lasting());
    }

    /** Sheets whose ends fray, gone where custom data 0 x says, with a bright edge as wide as its y. Filled with their own strands. */
    private static KilaMaterial sheets(float around, float up, float climbs, int... argb) {
        var material = ramp(picture("torn_sheets"), argb);
        material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        material.main.texture.tiling(around, up).skew(0, climbs).scroll(-0.03f, 0.02f);
        dissolves(material, "torn_sheets", around, up);
        var cut = material.dissolve;
        cut.texture.skew(0, climbs);
        cut.texture.offset.set(0.37f, 0.61f);
        cut.softness = 0.02f;
        cut.edge = KilaDissolve.Edge.REPLACE;
        cut.edgeGradient = true;
        fills(cut.edgeGradientColors, 0xFFFFFFFF, 0xFFFFFFFF, 0xE08C7CFF, 0x903020C0, 0x00100440);
        return material;
    }

    /** What stays where it is while the sheets run through it has them come and go. */
    private static KilaMaterial lasts(KilaMaterial material, String where, float around, float up, float weight) {
        var cut = material.dissolve;
        cut.direction = KilaDissolve.Direction.TEXTURE;
        cut.directionTexture.texture = MaterialLibrary.texture(where);
        cut.directionTexture.tiling(around, up);
        cut.directionTexture.wrap(KilaTexture.Wrap.REPEAT, up == 1 ? KilaTexture.Wrap.CLAMP : KilaTexture.Wrap.REPEAT);
        cut.directionWeight = weight;
        return material;
    }

    private static KilaMaterial apart(KilaMaterial material) {
        material.dissolve.offsetU.bind(KilaLink.Source.RANDOM, 7.3f);
        material.dissolve.offsetV.bind(KilaLink.Source.RANDOM, 3.1f);
        return material;
    }

    private static void fills(GradientColor gradient, int... argb) {
        var colors = new GradientColor(argb);
        gradient.getRgbP().clear();
        gradient.getRgbP().addAll(colors.getRgbP());
        gradient.getAP().clear();
        gradient.getAP().addAll(colors.getAP());
    }

    /** From whole to gone by custom data 0 x: grows out of nothing, stays, and is eaten away. */
    private Value eaten(Object least, float comes, float goes) {
        return lerp(least, 1.02f, most(minus(1f, smoothstep(0f, comes, lived())), smoothstep(goes, 1f, lived())));
    }

    private Value isTrue(Value condition) {
        return either(condition, 1f, 0f);
    }

    private static VFXSystemBuilder.Context order(VFXSystemBuilder.Context output, int order) {
        return output.look(look -> look.setOrderInLayer(order));
    }

    /** What a glossy floor shows of it: drawn under the floor, and through it. */
    private static KilaMaterial mirrored(KilaMaterial material, boolean fromMesh) {
        material.depthTest = false;
        material.fog = false;
        if (fromMesh) {
            material.mask1.setEnable(true);
            material.mask1.texture.texture = MaterialLibrary.texture("mask_up");
            material.mask1.texture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
            material.mask1.power = 1.5f;
        }
        return material;
    }

    /** Thin lines on the ground that run outwards and flicker. */
    private void veins(VFXSystemBuilder of, Object wide, float bright) {
        var material = picture("noise_cracks");
        material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        material.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
        material.main.texture.tiling(4, 4);
        dissolves(material, "noise_value", 5, 5);
        material.dissolve.texture.polar = true;
        material.dissolve.texture.tiling(2, 5).scroll(-0.7f, 0.05f);
        material.dissolve.softness = 0.2f;
        material.dissolve.direction = KilaDissolve.Direction.TEXTURE;
        material.dissolve.directionTexture.texture = MaterialLibrary.texture("dust_ring");
        material.dissolve.directionTexture.channel = KilaTexture.Channel.A;
        material.dissolve.directionTexture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
        material.dissolve.directionWeight = 0.5f;
        var lines = painted(of, material, GLOWS, 1.2f, wide).called("veins on the ground");
        tint(lines, FIRE, HOT);
        change(lines, SetAttributeBlock.Color.class, Composition.MULTIPLY, tone(color(1, 0.24f, 0.16f, bright)));
        data(lines, worn(0.55f), 0f);
    }

    private void glow(VFXSystemBuilder of, Object wide, float r, float g, float b) {
        var glow = painted(of, picture("mask_round"), GLOWS, 0.6f, wide).called("glow on the ground");
        change(glow, SetAttributeBlock.Color.class, Composition.OVERWRITE, tone(color(r, g, b, 1)));
        change(glow, "alpha", Composition.MULTIPLY, lasting());
    }

    // ---- the dome ----------------------------------------------------------------------------

    private Value radius(float times) {
        return number(RADIUS, 5, times);
    }

    private void domed(VFXSystemBuilder.Context output, float larger, Value there) {
        aims(output, new Vector3f(0, -1, 0));
        large(output, 1f);
        scaled(output, times(vec3(radius(2 * larger), radius(2 * larger), radius(larger)), there));
        change(output, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, times(radius(larger), there), 0f));
    }

    private static KilaMaterial fades(KilaMaterial material, KilaFresnel.Mode mode, float power) {
        material.fresnel.setEnable(true);
        material.fresnel.mode = mode;
        material.fresnel.power = power;
        return material;
    }

    private static KilaMaterial violet() {
        var material = lasts(sheets(0.4f, 2, 0, 0xFF120830, 0xFF2C1278, 0xFF5030C8, 0xFF8A66FF), "noise_value", 2, 2, 0.4f);
        material.main.texture.texture = MaterialLibrary.texture("noise_value");
        swept(material, 0.06f, 0.09f);
        material.dissolve.softness = 0.12f;
        material.doubleSided = false;
        return material;
    }

    /** The strands from the top down and to the side, not around it. */
    private static void swept(KilaMaterial material, float up, float around) {
        for (var texture : new KilaTexture[]{material.main.texture, material.dissolve.texture}) {
            texture.rotation = 90;
            texture.skew(-2, 0).scroll(up, around);
        }
    }

    private void dome() {
        var dome = stays("dome");
        stands(dome, new Vector3f(0, GROUND, 0));
        var there = there(0.7f);

        var skin = sheets(2, 1, 1, 0xFA080206, 0xFA0E030A, 0xFA180510, 0xFA280916);
        skin.main.texture.scroll(0.05f, 0.03f);
        skin.fresnel.setEnable(true);
        skin.fresnel.color = new HDRColor(0.2f, 0.025f, 0.05f, 1, 1);
        skin.fresnel.power = 11;
        domed(mesh(dome, "vfx/dome", skin, COVERS).called("skin"), 1, there);

        var side = fades(picture("noise_value"), KilaFresnel.Mode.FADE_CENTER, 2);
        side.main.texture.texture = KilaTextures.WHITE;
        side.doubleSided = false;
        side.mask1.setEnable(true);
        side.mask1.texture.texture = MaterialLibrary.texture("mask_up");
        side.mask1.texture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
        side.mask1.invert = true;
        side.mask1.power = 3;
        var warm = order(mesh(dome, "vfx/dome", side, GLOWS), 1).called("warm at its foot");
        domed(warm, 1.001f, there);
        change(warm, SetAttributeBlock.Color.class, Composition.OVERWRITE, tone(color(0.45f, 0.045f, 0.25f, 1)));
        change(warm, "alpha", Composition.MULTIPLY, lasting());

        var output = order(mesh(dome, "vfx/dome", fades(violet(), KilaFresnel.Mode.FADE_EDGES, 1.8f), COVERS), 2).called("violet");
        domed(output, 1.003f, there);
        data(output, worn(0.5f), 0f);

        var streaks = streams("streaks", 16, 5);
        stands(streaks, new Vector3f(0, GROUND, 0));
        lives(streaks, 0.4f, 1);
        var white = fades(apart(sheets(0.5f, 4, 0, 0xFFFFFFFF, 0xFFFFFFFF)), KilaFresnel.Mode.FADE_EDGES, 1.2f);
        fills(white.dissolve.edgeGradientColors, 0xFF5040C0, 0xE08A80FF, 0x00FFFFFF);
        swept(white, 0.1f, 0.2f);
        white.doubleSided = false;
        var shine = order(mesh(streaks, "vfx/dome", white, BURNS), 6).called("shining streaks");
        domed(shine, 1.006f, there);
        data(shine, eaten(random(0.95f, 0.98f), 0.3f, 0.4f), 0.03f);
        tint(shine, GLOW, LAVENDER);
        burns(shine, GLOW, LAVENDER);
    }

    private KilaMaterial fire(int part) {
        var material = part == 0 ? sheets(0.9f, 1.1f, 0, 0xFF240614, 0xFF4C0E26, 0xFF7C2240, 0xFFB04458)
                : sheets(0.8f, 1.2f, 0, 0xFF943044, 0xFFD05850, 0xFFEC7C5C, 0xFFFF9C74, 0xFFFFD0A4);
        if (part == 0) {
            material.mask1.setEnable(true);
            material.mask1.texture.texture = MaterialLibrary.texture("mask_round");
            material.mask1.power = 0.7f;
        }
        material.main.texture.texture = MaterialLibrary.texture("noise_value");
        material.main.texture.tiling(1.1f, 1).scroll(0.05f, 0.24f);
        // hottest at the bottom
        material.layer.setEnable(true);
        material.layer.blend = KilaLayer.Blend.SCREEN;
        material.layer.texture.texture = MaterialLibrary.texture("mask_up");
        material.layer.texture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
        material.layer.strength.value = 0.2f;
        material.dissolve.texture.rotation = -38;
        material.dissolve.texture.scroll(-0.07f, part == 0 ? 0.12f : 0.2f);
        material.dissolve.direction = KilaDissolve.Direction.RADIAL;
        material.dissolve.directionInvert = true;
        material.dissolve.directionWeight = 0.62f;
        material.dissolve.softness = part == 0 ? 0.25f : 0.1f;
        fills(material.dissolve.edgeGradientColors, 0xFFC03C48, 0xC0E86850, 0x00FFA070);
        material.distortion.setEnable(true);
        material.distortion.strength.value = 0.14f;
        material.distortion.texture.tiling(1.4f, 1.4f).scroll(0.09f, 0.3f);
        return material;
    }

    private void burning(VFXSystemBuilder.Context output, int part, Value there, boolean below) {
        faces(output, OrientBlock.AXIS);
        large(output, 1f);
        scaled(output, times(vec3(radius(part == 0 ? 1.55f : 1.5f), radius((part == 0 ? 1.1f : 1f) * (below ? -1 : 1)), 1f), there));
        change(output, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, radius(below ? -0.36f : 0.36f), 0f));
        tint(output, FIRE, HOT);
        data(output, worn(part == 0 ? 0.38f : 0.45f), part == 0 ? 0f : 0.03f);
        change(output, "customData1", Composition.OVERWRITE, tone(color(1, 1, 1, 1.2f)));
    }

    /** Stands in the middle and always faces whoever looks, so it is deep in the dome from everywhere. */
    private void boiling() {
        var fire = stays("what boils in it");
        stands(fire, new Vector3f(0, GROUND, 0));
        var there = there(1);
        var haze = order(quad(fire, "light:glow", GLOWS), 3).called("haze");
        faces(haze, OrientBlock.AXIS);
        large(haze, 1f);
        scaled(haze, times(vec3(radius(2.1f), radius(1.6f), 1f), there));
        change(haze, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, radius(0.36f), 0f));
        change(haze, SetAttributeBlock.Color.class, Composition.OVERWRITE, tone(color(0.46f, 0.05f, 0.18f, 1)));
        change(haze, "alpha", Composition.MULTIPLY, lasting());
        for (int i = 0; i < 2; i++) burning(order(quad(fire, fire(i), COVERS), 4 + i).called(i == 0 ? "embers" : "fire"), i, there, false);

        var seen = mirrored(fire(1), false);
        var below = order(quad(fire, seen, GLOWS), -1).called("fire in the floor");
        burning(below, 1, there, true);
        change(below, "alpha", Composition.MULTIPLY, number("mirror", 0.35f, 1));
        var around = violet();
        around.doubleSided = true;
        var dark = order(mesh(fire, "vfx/dome", mirrored(fades(around, KilaFresnel.Mode.FADE_EDGES, 1.8f), false), COVERS), -2).called("violet in the floor");
        aims(dark, UP);
        large(dark, 1f);
        scaled(dark, times(vec3(radius(2), radius(2), radius(1)), there));
        change(dark, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, times(radius(-1), there), 0f));
        data(dark, worn(0.5f), 0f);
        change(dark, "alpha", Composition.MULTIPLY, number("mirror", 0.35f, 1));
        glow(fire, times(radius(3.1f), there), 0.32f, 0.05f, 0.2f);

        var light = light(fire, radius(3), times(lasting(), times(there, 10f)));
        change(light, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, radius(0.7f), 0f));
        change(light, SetAttributeBlock.Color.class, Composition.OVERWRITE, tone(color(1, 0.3f, 0.26f, 1)));
        tint(light, FIRE, HOT);
        veins(fire, times(radius(2.9f), there), 3f);
    }

    private void foot() {
        var foot = stays("foot");
        stands(foot, new Vector3f(0, GROUND - 0.05f, 0));
        var there = there(0.8f);
        var material = sheets(0.5f, 9, 0, 0xFF04020C, 0xFF0A0424, 0xFF1C1064, 0xFF3C2AB0, 0xFF8070F0);
        upright(material, 0.3f, 0.25f);
        // or its far side would be seen through the dome
        material.doubleSided = false;
        var splash = order(mesh(foot, "vfx/crown", material, COVERS), 7).called("splash");
        aims(splash, UP);
        large(splash, 1f);
        scaled(splash, times(vec3(radius(2.02f), radius(2.02f), radius(0.2f)), there));
        data(splash, worn(0.46f), 0f);
        lumps("violet lumps", 95, random(0f, 6.283f), 0xFF080320, 0xFF140A50, 0xFF3A20B8, 0xFF6C50F4, 0xFFC4B4FF, 0xFFFFFFFF, 0xFFFFFFFF);
        lumps("hot lumps", 46, sum(random(-0.75f, 0.75f), either(chance(0.5f), 0f, 3.1416f)), 0xFF2A0824, 0xFF701840, 0xFFC8405C, 0xFFF47C74, 0xFFFFC0AC, 0xFFFFF0E8, 0xFFFFF0E8);

        for (int i = 0; i < 2; i++) {
            var bits = streams(i == 0 ? "violet bits" : "hot bits", 512, i == 0 ? 90 : 40);
            shaped(bits, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0f);
            change(bits.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("position"), random(0.5f, 1.3f)), vec3(random(-0.5f, 0.5f), random(0.1f, 0.9f), random(-0.5f, 0.5f)))));
            change(bits.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(1.02f)), new Vector3f(0, GROUND + 0.05f, 0)));
            lives(bits, 0.3f, 0.8f);
            tongues(bits, times(random(0.07f, 0.16f), radius(1)), times(random(0.1f, 0.25f), radius(1)), i == 0 ? new int[]{0xFF0C0628, 0xFF3420A0, 0xFF9080FF, 0xFFFFFFFF} : new int[]{0xFF70101C, 0xFFE84030, 0xFFFF9060, 0xFFFFF0D0}, 1.4f);
        }
        var sparks = streams("sparks", 512, 90);
        shaped(sparks, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.1f);
        flies(sparks, sum(times(get("position"), random(0.2f, 1.6f)), random(new Vector3f(-0.4f, 0.3f, -0.4f), new Vector3f(0.4f, 2.4f, 0.4f))));
        change(sparks.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(1.03f)), new Vector3f(0, GROUND + 0.1f, 0)));
        lives(sparks, 0.5f, 1.4f);
        var output = twinkles(sparks, 0.04f, 0.13f);
        change(output, SetAttributeBlock.Color.class, Composition.OVERWRITE, either(chance(0.65f), tone(color(0.5f, 0.4f, 1, 3)), tone(color(1, 0.36f, 0.2f, 3))));
    }

    /** Torn clouds around its foot, born and eaten all the time. */
    private void lumps(String name, float perSecond, Value turn, int... colors) {
        var lumps = streams(name, 256, perSecond);
        change(lumps.starter(), "direction", Composition.OVERWRITE, vec3(cosine(turn), 0f, sine(turn)));
        change(lumps.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("direction"), radius(1.04f)), vec3(0f, sum(GROUND, times(radius(0.045f), random(0.3f, 1.4f))), 0f)));
        lives(lumps, 0.45f, 1);
        flies(lumps, times(get("direction"), random(0.1f, 0.7f)));
        var material = apart(dissolves(ramp(picture("noise_value"), colors), "foam_flow", 0.5f, 0.4f));
        material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        material.main.texture.tiling(1.1f, 0.8f).scroll(0.1f, 0.3f);
        material.dissolve.texture.texture = MaterialLibrary.texture("noise_value");
        material.dissolve.texture.scroll(0.05f, 0.45f);
        material.dissolve.direction = KilaDissolve.Direction.RADIAL;
        material.dissolve.directionInvert = true;
        material.dissolve.directionWeight = 0.6f;
        material.dissolve.softness = 0.07f;
        var output = order(quad(lumps, material, COVERS), 8).called("lump");
        large(output, times(radius(1), random(0.16f, 0.4f)));
        scaled(output, vec3(random(1f, 1.7f), 0.8f, 1f));
        data(output, eaten(random(0.4f, 0.52f), 0.35f, 0.4f), 0f);
        change(output, "alpha", Composition.MULTIPLY, beforeIt());
    }

    /** 1 on the side of whoever looks, 0 behind the dome, which hides nothing by itself. */
    private Value beforeIt() {
        var eye = unit(times(value(CameraNode.class, "position"), new Vector3f(1, 0, 1)));
        return smoothstep(-0.12f, 0.1f, value(DotNode.class, "out", "a", get("direction"), "b", eye)).called("On this side");
    }

    /** The same strands as in the sheets, but from the ground up and leaning, the less of them the higher. */
    private static void upright(KilaMaterial material, float up, float around) {
        for (var texture : new KilaTexture[]{material.main.texture, material.dissolve.texture}) {
            texture.rotation = 90;
            texture.skew(2, 0).scroll(up, around);
        }
        material.dissolve.direction = KilaDissolve.Direction.V;
        material.dissolve.directionWeight = 0.66f;
    }

    /** Thrown out of where they are along {@code direction}, and torn at once. */
    private void tongues(VFXSystemBuilder system, Object wide, Object length, int[] colors, float bright) {
        var material = dissolves(ramp(oneOf(picture("splash_tongues"), 4, 1), colors), "torn_sheets", 0.5f, 0.6f);
        material.dissolve.texture.rotation = 90;
        material.dissolve.offsetU.bind(KilaLink.Source.RANDOM, 7.3f);
        material.dissolve.offsetV.bind(KilaLink.Source.RANDOM, 3.1f);
        material.dissolve.softness = 0.04f;
        var output = quad(system, material, COVERS).called("tongue");
        faces(output, OrientBlock.DIRECTION);
        var rest = minus(1f, lived());
        var grown = lerp(0.2f, 1f, minus(1f, times(times(rest, rest), rest)));
        large(output, 1f);
        scaled(output, vec3(wide, times(length, grown), 1f));
        change(output, SetAttributeBlock.Position.class, Composition.ADD, times(get("direction"), times(times(length, grown), sum(0.42f, times(lived(), 0.35f)))));
        brighten(output, sum(bright, 0f));
        data(output, lerp(0.15f, 1f, smoothstep(0.2f, 1f, lived())), 0f);
    }

    // ---- the whirlwind -----------------------------------------------------------------------

    private Value height(float times) {
        return number(HEIGHT, 8, times);
    }

    private Value inHeights(Object of) {
        return times(height(1), of);
    }

    private void wound(VFXSystemBuilder.Context output, Object wide, Object high) {
        large(output, 1f);
        scaled(output, times(vec3(wide, wide, high), height(1)));
    }

    private void wind() {
        var wind = stays("wind");
        stands(wind, new Vector3f(0, GROUND - 0.05f, 0));
        var there = there(1.1f);

        var inside = sheets(1, 1, 1, 0xFF100208, 0xFF3C0A1C, 0xFFB03038, 0xFFFF7850, 0xFFFFC890);
        lasts(inside, "noise_ends", 2, 1, 0.6f);
        inside.doubleSided = false;
        inside.main.texture.scroll(-0.5f, 0.25f);
        // hot at the foot, nearly dark at the top
        inside.layer.setEnable(true);
        inside.layer.texture.texture = MaterialLibrary.texture("mask_up");
        inside.layer.texture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
        inside.layer.strength.value = 0.85f;
        var glows = mesh(wind, "vfx/whirl", inside, COVERS).called("what glows in it");
        aims(glows, UP);
        large(glows, 1f);
        // inside out
        scaled(glows, times(times(vec3(-0.94f, 0.94f, 0.8f), height(1)), there));
        tint(glows, FIRE, HOT);
        data(glows, worn(0.3f), 0f);

        var core = lasts(sheets(1, 1, 1, 0xFF0A0408, 0xFF160712, 0xFF2C0E22, 0xFF501A38), "noise_ends", 2, 1, 0.6f);
        core.doubleSided = false;
        core.dissolve.texture.scroll(-0.35f, 0.2f);
        core.main.texture.scroll(-0.2f, 0.1f);
        // as if something burnt beside it
        core.fresnel.setEnable(true);
        core.fresnel.color = new HDRColor(0.2f, 0.07f, 0.04f, 1, 1);
        core.fresnel.power = 4;
        core.fresnel.offset.set(0.5f, 0, 0);
        fills(core.dissolve.edgeGradientColors, 0xFFB03060, 0xD0701850, 0x00401030);
        var body = order(mesh(wind, "vfx/whirl", core, COVERS), 1).called("body");
        aims(body, UP);
        change(body, "angle", Composition.OVERWRITE, vec3(0f, 0f, times(effectTime(), 210f)));
        wound(body, times(1f, there), there);
        data(body, worn(0.36f), 0.012f);
        burns(body, FIRE, HOT);

        var coals = lasts(sheets(3, 3, 0.333f, 0xFF501030, 0xFF9C2A46, 0xFFD85468, 0xFFFF9480), "noise_ends", 2, 1, 0.45f);
        coals.doubleSided = false;
        coals.dissolve.texture.texture = MaterialLibrary.texture("noise_value");
        coals.dissolve.texture.tiling(8, 4).skew(0, 0.25f).scroll(-1.8f, 0.4f);
        coals.main.texture.tiling(2, 1).skew(0, 1);
        var low = order(mesh(wind, "vfx/whirl", coals, COVERS), 4).called("coals");
        aims(low, UP);
        wound(low, times(1.1f, there), times(0.95f, there));
        data(low, worn(0.71f), 0f);
        tint(low, FIRE, HOT);

        var sheets = streams("sheets", 32, 2.8f);
        stands(sheets, new Vector3f(0, GROUND - 0.05f, 0));
        lives(sheets, 0.9f, 1.7f);
        var dark = lasts(apart(sheets(1, 1, 1, 0xFF020104, 0xFF050309, 0xFF0A0616, 0xFF170D3A, 0xFF2C1874)), "noise_ends", 2, 1, 0.4f);
        dark.dissolve.texture.scroll(-0.2f, 0.2f);
        var output = order(turning(sheets, dark, COVERS, random(1.03f, 1.2f), random(0.84f, 1f), 300, 460), 3).called("sheets");
        data(output, eaten(random(0.5f, 0.72f), 0.2f, 0.4f), times(isTrue(chance(0.2f)), random(0.01f, 0.03f)));
        burns(output, GLOW, LAVENDER);
        change(output, SetAttributeBlock.Color.class, Composition.MULTIPLY, either(chance(0.2f), tone(color(1, 0.36f, 0.6f, 1.8f)), tone(color(1, 1, 1, 1))));

        var fields = streams("fields of light", 32, 12);
        stands(fields, new Vector3f(0, GROUND - 0.05f, 0));
        lives(fields, 0.28f, 0.6f);
        var white = lasts(apart(sheets(1, 2, 0.5f, 0xFFFFFFFF, 0xFFFFFFFF)), "noise_value", 1, 2, 0.3f);
        fills(white.dissolve.edgeGradientColors, 0xFF2C1C90, 0xFF6450E8, 0xC0B0A8FF, 0x00FFFFFF);
        white.doubleSided = false;
        var shine = order(turning(fields, white, BURNS, random(1.06f, 1.2f), random(0.8f, 1f), 260, 420), 5).called("fields of light");
        data(shine, eaten(random(0.77f, 0.87f), 0.3f, 0.3f), 0.06f);
        tint(shine, GLOW, LAVENDER);
        burns(shine, GLOW, LAVENDER);

        var bits = lasts(sheets(6, 7, 0.4f, 0xFFD84060, 0xFF8C2450, 0xFF6C5CF0, 0xFFD8D4FF, 0xFF4030D0, 0xFF7CD8F0, 0xFFF07060), "noise_ends", 3, 1, 0.4f);
        bits.main.texture.texture = MaterialLibrary.texture("noise_value");
        bits.main.texture.tiling(6, 5).scroll(-1.2f, 0.2f);
        bits.dissolve.texture.texture = MaterialLibrary.texture("noise_value");
        bits.dissolve.texture.tiling(9, 7).skew(0, 0.333f).scroll(-2.2f, 0.5f);
        bits.doubleSided = false;
        var small = order(mesh(wind, "vfx/whirl", bits, COVERS), 9).called("bits of light");
        aims(small, UP);
        wound(small, times(1.16f, there), times(0.9f, there));
        data(small, worn(0.765f), 0f);
        change(small, SetAttributeBlock.Color.class, Composition.MULTIPLY, vec3(1.4f, 1.4f, 1.4f));

        var light = light(wind, height(1.2f), times(lasting(), times(there, 5f)));
        change(light, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, height(0.4f), 0f));
        tint(light, GLOW, LAVENDER);
        veins(wind, times(height(1.7f), there), 2.4f);
        glow(wind, times(height(1.6f), there), 0.34f, 0.05f, 0.1f);
    }

    /** The whole of the wind once for each particle, all turning at speeds of their own. */
    private VFXSystemBuilder.Context turning(VFXSystemBuilder system, KilaMaterial material, BlendMode.Preset blend, Object wide, Object high, float slowest, float fastest) {
        var output = mesh(system, "vfx/whirl", material, blend);
        aims(output, vec3(random(-0.07f, 0.07f), 1f, random(-0.07f, 0.07f)));
        change(output, "angle", Composition.OVERWRITE, vec3(0f, 0f, sum(random(0f, 360f), times(get("age"), random(slowest, fastest)))));
        var there = there(1.1f);
        wound(output, times(wide, there), times(high, there));
        return output;
    }

    private Value perStrip(float min, float max) {
        return new Value(with(graph.node(RandomNode.class).option(Per.OPTION, Per.STRIP), "min", min, "max", max), "value");
    }

    /** Torn out of the wind and swung around, a thin neck and a hand at its end, eaten away from the thin parts. */
    private void arms() {
        for (int kind = 0; kind < 2; kind++) {
            boolean loops = kind == 1;
            var arms = graph.system().named(loops ? "loops" : "arms").strips(16, 28).world();
            arms.spawn(SpawnRateBlock.class).input("rate", loops ? 3f : 4.5f);
            put(arms.start(SetAttributeBlock.Lifetime.class), "value", perStrip(loops ? 0.7f : 0.9f, loops ? 1.2f : 1.5f));
            var along = value(OnStripNode.class, "along");
            var gone = minus(1f, lived());
            var far = times(along, minus(1f, times(times(gone, gone), times(gone, gone)))).called("How far out");
            var turn = sum(perStrip(0, 6.283f), sum(times(get("age"), perStrip(-3.6f, -2.6f)), times(far, loops ? 1.1f : 1.5f)));
            var bow = sine(times(far, 3.1416f));
            var away = loops ? sum(0.2f, times(bow, perStrip(0.12f, 0.24f))) : sum(0.17f, times(times(far, far), perStrip(0.34f, 0.54f)));
            var wave = times(sine(sum(times(along, 6f), sum(times(get("age"), -8f), perStrip(0, 6)))), times(far, 0.03f));
            var up = sum(perStrip(loops ? 0.12f : 0.34f, loops ? 0.4f : 0.72f), sum(times(far, loops ? 0.34f : 0.12f), sum(times(times(far, far), loops ? 0f : 0.16f), wave)));
            change(arms.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE,
                    vec3(inHeights(times(cosine(turn), away)), sum(inHeights(up), GROUND), inHeights(times(sine(turn), away))));
            for (int i = 0; i < 2; i++) {
                var material = sheets(1, 0.4f, 0, i == 0 ? new int[]{0xFF020105, 0xFF06030E, 0xFF0F0924, 0xFF1E1258} : new int[]{0xFF2014A0, 0xFF4A38F0, 0xFFA8A0FF, 0xFFFFFFFF});
                lasts(material, "tendril", loops ? 0.66f : 1, 1, 0.66f);
                material.dissolve.offsetU.bind(KilaLink.Source.RANDOM, 7.3f);
                material.dissolve.texture.scroll(-0.7f, 0.1f);
                material.dissolve.softness = 0.03f;
                var output = order(arms.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(drawn(material, i == 0 ? COVERS : GLOWS), i == 0 ? COVERS : GLOWS), 7 + i)
                        .called(i == 0 ? "dark" : "its light");
                large(output, inHeights(perStrip(loops ? 0.07f : 0.13f, loops ? 0.12f : 0.2f)));
                var left = lerp(i == 0 ? 0.3f : 0.62f, 0.95f, most(minus(1f, smoothstep(0f, 0.15f, lived())), smoothstep(0.42f, 1f, lived())));
                data(output, left, i == 0 ? 0.03f : 0f);
                if (i == 1) change(output, "alpha", Composition.MULTIPLY, isTrue(isLess(perStrip(0, 1), 0.25f)));
                if (i == 0) change(output, "customData1", Composition.OVERWRITE, tone(color(0.16f, 0.12f, 0.9f, 0.6f)));
                else tint(output, GLOW, LAVENDER);
            }
        }
    }

    private void spikes() {
        var foot = stays("foot");
        stands(foot, new Vector3f(0, GROUND - 0.1f, 0));
        var there = there(0.8f);
        for (int i = 0; i < 3; i++) {
            var material = sheets(0.5f, 6, 0, 0xFF010103, 0xFF030207, 0xFF07040F, 0xFF100A26, 0xFF2C2078);
            upright(material, 0.35f + i * 0.2f, 0.5f - i * 0.12f);
            material.doubleSided = false;
            var output = order(mesh(foot, "vfx/crown", material, COVERS), 8).called("crown " + (i + 1));
            aims(output, UP);
            large(output, 1f);
            var wide = times(height(1.1f + i * 0.07f), there);
            scaled(output, vec3(wide, wide, times(height(0.32f - i * 0.06f), there)));
            data(output, worn(0.37f + i * 0.04f), 0f);
        }

        for (int i = 0; i < 2; i++) {
            var spikes = streams(i == 0 ? "spikes" : "spikes that shine", 512, i == 0 ? 130 : 26);
            shaped(spikes, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.2f);
            // leans the way it turns
            var around = vec3(part(get("position"), "b"), 0f, times(part(get("position"), "r"), -1f));
            change(spikes.starter(), "direction", Composition.OVERWRITE, unit(sum(sum(times(get("position"), random(0.1f, 0.8f)), times(around, random(0.2f, 1.1f))), vec3(0f, random(0.3f, 1.3f), 0f))));
            change(spikes.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), height(0.54f)), new Vector3f(0, GROUND, 0)));
            lives(spikes, 0.3f, 0.75f);
            tongues(spikes, inHeights(times(random(0.07f, 0.18f), i == 0 ? 1f : 0.45f)), inHeights(times(random(0.12f, 0.32f), i == 0 ? 1f : 0.45f)),
                    i == 0 ? new int[]{0xFF010103, 0xFF04030A, 0xFF0E0A22, 0xFF2A1E66} : new int[]{0xFF2A1880, 0xFF7060FF, 0xFFD8D0FF, 0xFFFFFFFF}, i == 0 ? 1 : 1.8f);
        }
        var drops = streams("drops", 1024, 150);
        shaped(drops, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.3f);
        var around = vec3(part(get("position"), "b"), 0f, times(part(get("position"), "r"), -1f));
        flies(drops, sum(sum(times(get("position"), random(0f, 2f)), times(around, random(0.5f, 3f))), vec3(0f, random(1f, 6f), 0f)));
        change(drops.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), height(0.45f)), new Vector3f(0, GROUND + 0.1f, 0)));
        lives(drops, 0.6f, 1.8f);
        drops.start(SetAttributeBlock.Size.class).onTheWay(0.03f, 0.1f);
        drops.update(GravityBlock.class).input("force", new Vector3f(0, -4, 0));
        drops.update(DragBlock.class).input("drag", 0.8f);
        drops.update(TurbulenceBlock.class).input("strength", 3f).input("frequency", 0.6f);
        var output = quad(drops, "light:orb", COVERS);
        faces(output, OrientBlock.VELOCITY);
        scaled(output, vec3(1f, sum(1f, times(length(get("velocity")), 0.2f)), 1f));
        change(output, SetAttributeBlock.Color.class, Composition.OVERWRITE, either(chance(0.45f), tone(color(0.55f, 0.6f, 1, 2.5f)), tone(color(0.015f, 0.008f, 0.03f, 1))));
        waxes(output, "alpha", 0, 1, 0.7f, 1, 1, 0);
    }
}
