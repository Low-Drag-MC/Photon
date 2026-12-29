package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaFresnel;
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
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import org.joml.Vector3f;

/** Dark magic that goes on until it is told to end: a dome that something boils in, and a whirlwind with arms. All of it is cut out of brush strokes. */
final class VoidPreset extends SpellPreset {
    private static final String RADIUS = "radius", HEIGHT = "height", FIRE = "fire", GLOW = "glow";
    private static final HDRColor HOT = new HDRColor(1, 0.66f, 0.56f, 1, 1.15f), LAVENDER = new HDRColor(0.5f, 0.42f, 1, 1, 2.6f);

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

    /** From 0 to 1 when it comes, and back once the effect is told to end. */
    private Value there(float rise) {
        return times(smoothstep(0f, rise, get("age")), minus(1f, smoothstep(0f, 0.8f, value(EffectTimeNode.class, "stopped")))).called("Is there");
    }

    /** Patches with drawn edges, {@code left} of all the strokes. */
    private static KilaMaterial cut(float left, float across, float along, float climbs) {
        var material = picture("noise_value");
        material.main.texture.texture = KilaTextures.WHITE;
        var cut = material.dissolve;
        cut.setEnable(true);
        cut.texture.texture = MaterialLibrary.texture("strokes");
        cut.texture.tiling(across, along).skew(0, climbs);
        cut.progress.value = 1 - left;
        cut.softness = 0.015f;
        cut.edgeWidth.value = 0;
        return material;
    }

    private static KilaMaterial edged(KilaMaterial material, float width, HDRColor color) {
        material.dissolve.edgeWidth.value = width;
        material.dissolve.edgeColor = color;
        material.dissolve.edge = KilaDissolve.Edge.REPLACE;
        return material;
    }

    /** What the patches are filled with, from the dark to the light parts of another picture. */
    private static KilaMaterial filled(KilaMaterial material, String texture, float across, float along, float climbs, int... argb) {
        material.main.texture.texture = MaterialLibrary.texture(texture);
        material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        material.main.texture.tiling(across, along).skew(0, climbs);
        return ramp(material, argb);
    }

    private static KilaMaterial fades(KilaMaterial material, KilaFresnel.Mode mode, float power) {
        material.fresnel.setEnable(true);
        material.fresnel.mode = mode;
        material.fresnel.power = power;
        return material;
    }

    private static VFXSystemBuilder.Context order(VFXSystemBuilder.Context output, int order) {
        return output.look(look -> look.setOrderInLayer(order));
    }

    // ---- the dome ----------------------------------------------------------------------------

    private Value radius(float times) {
        return number(RADIUS, 3.4f, times);
    }

    private void domed(VFXSystemBuilder.Context output, float larger, Value there) {
        aims(output, new Vector3f(0, -1, 0));
        large(output, 1f);
        scaled(output, vec3(times(radius(2 * larger), there), times(radius(2 * larger), there), times(radius(larger), there)));
        change(output, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, times(radius(larger), there), 0f));
    }

    private void dome() {
        var dome = stays("dome");
        stands(dome, new Vector3f(0, GROUND, 0));
        var there = there(0.7f);

        var skin = filled(picture("strokes"), "strokes", 2, 1, 2, 0xF0070205, 0xF0100309, 0xF01C050E, 0xF02E0812);
        skin.main.texture.scroll(0.04f, 0.03f);
        skin.fresnel.setEnable(true);
        skin.fresnel.color = new HDRColor(0.55f, 0.04f, 0.09f, 1, 1);
        skin.fresnel.power = 5;
        domed(mesh(dome, "vfx/dome", skin, COVERS).called("skin"), 1, there);

        var violet = filled(cut(0.34f, 2, 1, 2), "noise_value", 4, 1, 0, 0xFF241050, 0xFF3A1E78, 0xFF5E3AAE, 0xFF7C54D0);
        violet.dissolve.texture.scroll(0.05f, 0.05f);
        violet.doubleSided = false;
        fades(violet, KilaFresnel.Mode.FADE_EDGES, 1.6f);
        domed(order(mesh(dome, "vfx/dome", violet, COVERS), 1).called("violet"), 1.003f, there);

        var streaks = cut(0.028f, 3, 1, 2);
        streaks.dissolve.texture.scroll(0.1f, 0.07f);
        streaks.doubleSided = false;
        fades(streaks, KilaFresnel.Mode.FADE_EDGES, 0.8f);
        var shine = order(mesh(dome, "vfx/dome", streaks, GLOWS), 3).called("shining streaks");
        domed(shine, 1.006f, there);
        tint(shine, GLOW, LAVENDER);
        change(shine, "alpha", Composition.MULTIPLY, 0.6f);
    }

    /** Stands in the middle and always faces whoever looks, so it is deep in the dome from everywhere. */
    private void boiling() {
        var fire = stays("what boils in it");
        stands(fire, new Vector3f(0, GROUND, 0));
        var there = there(1);
        for (int i = 0; i < 2; i++) {
            var material = i == 0 ? filled(cut(0.5f, 0.9f, 0.8f, 0.35f), "noise_value", 1, 0.7f, 0, 0xFF3A0410, 0xFF6A0E1C, 0xFFA02430, 0xFFC84038)
                    : filled(cut(0.5f, 1.2f, 0.9f, 0.35f), "noise_value", 1.6f, 1.2f, 0, 0xFFC83020, 0xFFF06848, 0xFFFF9C78, 0xFFFFC0A0);
            if (i == 1) material.dissolve.texture.texture = MaterialLibrary.texture("noise_value");
            material.main.texture.scroll(0.05f, -0.2f);
            material.dissolve.texture.scroll(0.04f, i == 0 ? -0.1f : -0.16f);
            material.dissolve.direction = KilaDissolve.Direction.RADIAL;
            material.dissolve.directionInvert = true;
            material.dissolve.directionWeight = 0.55f;
            material.distortion.setEnable(true);
            material.distortion.strength.value = 0.12f;
            material.distortion.texture.scroll(0.05f, -0.25f);
            if (i == 1) edged(material, 0.05f, new HDRColor(1, 0.2f, 0.08f, 1, 1.2f));
            var output = order(quad(fire, material, COVERS), 2).called(i == 0 ? "embers" : "fire");
            faces(output, OrientBlock.AXIS);
            large(output, 1f);
            scaled(output, vec3(times(radius(i == 0 ? 1.7f : 1.35f), there), times(radius(i == 0 ? 1.2f : 0.95f), there), 1f));
            change(output, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, radius(0.36f), 0f));
            if (i == 1) {
                tint(output, FIRE, HOT);
                change(output, "alpha", Composition.MULTIPLY, 1f);
            }
        }
        var glow = order(quad(fire, "light:glow", GLOWS), 2);
        large(glow, times(radius(1.7f), there));
        change(glow, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, radius(0.3f), 0f));
        tint(glow, FIRE, HOT);
        change(glow, "alpha", Composition.MULTIPLY, 0.22f);
        var light = light(fire, radius(3.2f), times(there, 34f));
        change(light, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, radius(0.4f), 0f));
        tint(light, FIRE, HOT);
        var ground = painted(fire, picture("glow_soft"), GLOWS, 1.2f, times(radius(3.6f), there));
        tint(ground, FIRE, HOT);
        change(ground, "alpha", Composition.MULTIPLY, 0.3f);
    }

    private void foot() {
        var foot = stays("foot");
        stands(foot, new Vector3f(0, GROUND - 0.05f, 0));
        var there = there(0.8f);
        for (int i = 0; i < 2; i++) {
            var material = i == 0 ? filled(cut(0.42f, 9, 0.5f, 0), "strokes", 7, 0.7f, 0, 0xFF0C0618, 0xFF1C0E40, 0xFF3C2090, 0xFF8468E8) : cut(0.09f, 13, 0.8f, 0);
            material.dissolve.texture.scroll(i == 0 ? 0.22f : -0.3f, -0.12f);
            material.dissolve.direction = KilaDissolve.Direction.V;
            material.dissolve.directionInvert = true;
            material.dissolve.directionWeight = 0.45f;
            material.vertexOffset.setEnable(true);
            // or its far side would be seen through the dome
            material.doubleSided = false;
            material.vertexOffset.strength.value = 0.7f;
            material.vertexOffset.texture.tiling(9, 0.6f).scroll(0.3f, -0.2f);
            var output = order(mesh(foot, "vfx/tube", material, i == 0 ? COVERS : GLOWS), 4).called(i == 0 ? "splash" : "its light");
            aims(output, UP);
            large(output, 1f);
            scaled(output, vec3(times(radius(2.08f), there), times(radius(2.08f), there), 0.6f));
            if (i == 1) tint(output, GLOW, LAVENDER);
        }

        for (int i = 0; i < 2; i++) {
            var bits = streams(i == 0 ? "violet bits" : "hot bits", 512, i == 0 ? 210 : 70);
            shaped(bits, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0f);
            change(bits.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("position"), random(0.5f, 1.3f)), vec3(0f, random(0.1f, 1.1f), 0f))));
            change(bits.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(1.02f)), new Vector3f(0, GROUND + 0.05f, 0)));
            lives(bits, 0.35f, 0.9f);
            tongues(bits, random(0.4f, 1f), random(0.4f, 1f), i == 0 ? new int[]{0xFF140A30, 0xFF4A2AA8, 0xFFB49CFF, 0xFFFFFFFF} : new int[]{0xFF600A18, 0xFFE03A28, 0xFFFFA070, 0xFFFFFFFF}, 1.6f);
        }
        var sparks = streams("sparks", 512, 120);
        shaped(sparks, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.1f);
        flies(sparks, sum(times(get("position"), random(0.2f, 1.6f)), random(new Vector3f(-0.4f, 0.3f, -0.4f), new Vector3f(0.4f, 2.4f, 0.4f))));
        change(sparks.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(1.03f)), new Vector3f(0, GROUND + 0.1f, 0)));
        lives(sparks, 0.5f, 1.4f);
        var output = twinkles(sparks, 0.05f, 0.18f);
        change(output, SetAttributeBlock.Color.class, Composition.OVERWRITE, either(chance(0.65f), tone(color(0.5f, 0.4f, 1, 3)), tone(color(1, 0.36f, 0.2f, 3))));
    }

    /** Thrown out of where they are along {@code direction}, and torn at once. */
    private void tongues(VFXSystemBuilder system, Object wide, Object length, int[] colors, float bright) {
        var material = dissolves(ramp(oneOf(picture("ink_splash"), 4, 1), colors), "strokes", 0.8f, 2);
        var output = quad(system, material, COVERS).called("tongue");
        material.dissolve.texture.texture = MaterialLibrary.texture("noise_value");
        faces(output, OrientBlock.DIRECTION);
        var grown = lerp(0.2f, 1f, minus(1f, times(minus(1f, lived()), minus(1f, lived()))));
        large(output, 1f);
        scaled(output, vec3(wide, times(length, grown), 1f));
        change(output, SetAttributeBlock.Position.class, Composition.ADD, times(get("direction"), times(times(length, grown), sum(0.45f, times(lived(), 0.3f)))));
        brighten(output, sum(bright, 0f));
        data(output, lerp(-0.1f, 1.05f, smoothstep(0.3f, 1f, lived())), 0f);
    }

    // ---- the whirlwind -----------------------------------------------------------------------

    private Value height(float times) {
        return number(HEIGHT, 8, times);
    }

    private void wound(VFXSystemBuilder.Context output, float wide, float high, Value there) {
        aims(output, UP);
        large(output, 1f);
        scaled(output, vec3(times(height(0.86f * wide), there), times(height(0.86f * wide), there), times(height(high), there)));
    }

    private static void torn(KilaMaterial material, float weight) {
        material.dissolve.direction = KilaDissolve.Direction.V;
        material.dissolve.directionInvert = true;
        material.dissolve.directionWeight = weight;
        material.vertexOffset.setEnable(true);
        material.vertexOffset.strength.value = 0.45f;
        material.vertexOffset.bidirectional = true;
        material.vertexOffset.texture.tiling(2, 1.4f).scroll(0.35f, -0.3f);
    }

    private void wind() {
        var wind = stays("wind");
        stands(wind, new Vector3f(0, GROUND - 0.05f, 0));
        var there = there(1.1f);

        var core = filled(cut(0.9f, 1, 2, 0.5f), "strokes", 1, 2, 0.5f, 0xFF07030C, 0xFF10061A, 0xFF2A0C24, 0xFF5C1834, 0xFF8C2C4A);
        core.main.texture.scroll(0.42f, -0.1f);
        core.dissolve.texture.scroll(0.5f, -0.1f);
        torn(core, 0.3f);
        wound(mesh(wind, "vfx/whirl", core, COVERS).called("core"), 0.86f, 0.96f, there);

        var hot = cut(0.035f, 1, 2, 0.5f);
        hot.dissolve.texture.scroll(0.45f, -0.1f);
        fades(hot, KilaFresnel.Mode.FADE_EDGES, 1);
        var embers = order(mesh(wind, "vfx/whirl", hot, GLOWS), 1).called("what glows in it");
        wound(embers, 0.88f, 0.8f, there);
        tint(embers, FIRE, HOT);

        for (int i = 0; i < 3; i++) {
            // the farther out the less of it is left, down to a few bands
            var dark = edged(filled(cut(0.38f - i * 0.1f, 1, 2, 0.5f), "strokes", 1, 2, 0.5f, 0xFF030107, 0xFF060310, 0xFF0C061E, 0xFF1C1040), 0.004f, color(0.3f, 0.24f, 0.9f, 1));
            dark.main.texture.scroll(0.7f, 0);
            dark.dissolve.texture.scroll(0.62f + i * 0.16f, -0.12f);
            torn(dark, 0.2f + i * 0.14f);
            dark.backFacesFirst = i > 0;
            wound(order(mesh(wind, "vfx/whirl", dark, COVERS), 2 + i * 2).called(new String[]{"dark", "dark around it", "dark bands"}[i]), 1.02f + i * 0.26f, 0.92f - i * 0.12f, there);

            var bright = cut(0.034f - i * 0.007f, 1, 2, 0.5f);
            bright.dissolve.texture.scroll(0.75f + i * 0.2f, -0.1f);
            torn(bright, 0.06f);
            var shine = order(mesh(wind, "vfx/whirl", bright, GLOWS), 3 + i * 2).called("shining streaks");
            wound(shine, 1.04f + i * 0.26f, 0.9f - i * 0.12f, there);
            tint(shine, GLOW, LAVENDER);
        }
        var light = light(wind, height(1.1f), times(there, 20f));
        change(light, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, height(0.3f), 0f));
        tint(light, GLOW, LAVENDER);
        var ground = painted(wind, picture("glow_soft"), GLOWS, 1.2f, times(height(1.5f), there));
        tint(ground, FIRE, HOT);
        change(ground, "alpha", Composition.MULTIPLY, 0.22f);
    }

    /** Torn out of the wind and swung around, thick at their ends. */
    private void arms() {
        var arms = graph.system().named("arms").strips(12, 26).world();
        arms.spawn(SpawnRateBlock.class).input("rate", 4.5f);
        lives(arms, 1.9f);
        var along = value(OnStripNode.class, "along");
        var strip = value(OnStripNode.class, "strip");
        var reach = smoothstep(0f, 0.45f, lived());
        var far = times(along, reach);
        var turn = sum(sum(times(strip, 2.4f), times(effectTime(), 2.6f)), times(far, -2.1f));
        var away = times(height(1), sum(0.17f, times(times(far, far), 0.42f)));
        var wave = times(sine(sum(times(along, 7f), times(get("age"), -7f))), times(far, 0.045f));
        var up = times(height(1), sum(sum(lerp(0.2f, 0.62f, rest(times(strip, 0.38f), 1f)), times(far, 0.3f)), wave));
        change(arms.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, vec3(times(cosine(turn), away), sum(up, GROUND), times(sine(turn), away)));
        for (int i = 0; i < 2; i++) {
            var material = i == 0 ? edged(filled(cut(0.8f, 1.6f, 0.4f, 0), "noise_value", 3, 0.6f, 0, 0xFF030106, 0xFF080414, 0xFF120A48), 0.02f, color(0.16f, 0.14f, 0.9f, 1)) : cut(0.07f, 3, 0.3f, 0);
            material.dissolve.texture.scroll(-0.8f, 0);
            var output = order(arms.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(drawn(material, i == 0 ? COVERS : GLOWS), i == 0 ? COVERS : GLOWS), 8 + i)
                    .called(i == 0 ? "arm" : "its light");
            var leaf = sum(0.028f, sum(times(minus(1f, smoothstep(0f, 0.3f, along)), 0.03f), times(times(smoothstep(0.7f, 0.86f, along), minus(1f, smoothstep(0.88f, 1f, along))), 0.05f)));
            large(output, times(times(height(1), leaf), times(minus(1f, smoothstep(0.72f, 1f, lived())), times(there(0.01f), smoothstep(0f, 0.1f, minus(1f, along))))));
            if (i == 1) tint(output, GLOW, LAVENDER);
        }
    }

    private void spikes() {
        for (int i = 0; i < 2; i++) {
            var spikes = streams(i == 0 ? "spikes" : "spikes that shine", 512, i == 0 ? 210 : 70);
            shaped(spikes, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.25f);
            // leans the way it turns
            var around = vec3(times(part(get("position"), "b"), -1f), 0f, part(get("position"), "r"));
            change(spikes.starter(), "direction", Composition.OVERWRITE, unit(sum(sum(times(get("position"), random(0.1f, 0.9f)), times(around, random(0f, 0.9f))), vec3(0f, random(0.3f, 1.4f), 0f))));
            change(spikes.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), height(0.42f)), new Vector3f(0, GROUND, 0)));
            lives(spikes, 0.3f, 0.8f);
            tongues(spikes, times(random(0.9f, 2f), i == 0 ? 1f : 0.45f), times(random(0.9f, 2.1f), i == 0 ? 1f : 0.45f), i == 0 ? new int[]{0xFF020104, 0xFF070410, 0xFF120A26, 0xFF24164C} : new int[]{0xFF1A1048, 0xFF5A48E0, 0xFFC8BCFF, 0xFFFFFFFF}, i == 0 ? 1 : 1.5f);
        }
        var drops = streams("drops", 1024, 170);
        shaped(drops, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.3f);
        var around = vec3(times(part(get("position"), "b"), -1f), 0f, part(get("position"), "r"));
        flies(drops, sum(sum(times(get("position"), random(0f, 2f)), times(around, random(0.5f, 3f))), vec3(0f, random(1f, 5f), 0f)));
        change(drops.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), height(0.4f)), new Vector3f(0, GROUND + 0.1f, 0)));
        lives(drops, 0.6f, 1.6f);
        drops.start(SetAttributeBlock.Size.class).onTheWay(0.04f, 0.15f);
        drops.update(GravityBlock.class).input("force", new Vector3f(0, -5, 0));
        drops.update(DragBlock.class).input("drag", 0.8f);
        drops.update(TurbulenceBlock.class).input("strength", 2f).input("frequency", 0.6f);
        var output = quad(drops, "light:orb", COVERS);
        faces(output, OrientBlock.VELOCITY);
        scaled(output, vec3(1f, sum(1f, times(length(get("velocity")), 0.3f)), 1f));
        change(output, SetAttributeBlock.Color.class, Composition.OVERWRITE, either(chance(0.25f), tone(color(0.5f, 0.42f, 1, 2.5f)), tone(color(0.015f, 0.008f, 0.03f, 1))));
        waxes(output, "alpha", 0, 1, 0.7f, 1, 1, 0);
    }
}
