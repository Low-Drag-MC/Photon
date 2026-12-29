package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.channel.CombineNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.SqrtNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaFresnel;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * A ball of light around whoever casts it: a circle on the ground, a wall that grows out of it and closes over them, half full of water, with
 * small serpents around it. It stays until it is told to end, and then opens at the top and sinks back.
 */
final class WardPreset extends SpellPreset {
    private static final String RADIUS = "radius", TEAL = "colour", AQUA = "light";
    /** Seconds: when the wall begins to grow, when it has closed, and how long the end takes. */
    private static final float GROWS = 1.35f, CLOSED = 1.75f, ENDS = 0.9f;
    /** How high its middle and its water are, for a radius of 1. */
    private static final float MIDDLE = 0.38f, WATER = 0.24f;

    private static final HDRColor DEEP = new HDRColor(0.06f, 0.72f, 0.5f, 1, 1), PALE = new HDRColor(0.4f, 1, 0.78f, 1, 1.15f);

    private WardPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new WardPreset(graph);
        preset.ground();
        preset.tendrils();
        preset.ball();
        preset.water();
        preset.closing();
        preset.serpents();
        preset.air();
        graph.arrange();
    }

    private Value radius(float times) {
        return number(RADIUS, 3.2f, times);
    }

    private Value stopped() {
        return value(EffectTimeNode.class, "stopped");
    }

    /** From this moment on until the effect ends, and gone within the first so many seconds of that. */
    private Value from(float moment, float rise, float fall) {
        return times(smoothstep(moment, moment + rise, effectTime()), minus(1f, smoothstep(0f, fall, stopped())));
    }

    private VFXSystemBuilder stays(String name) {
        var system = graph.system().named(name).capacity(1).world().ends(ENDS);
        system.spawn(SpawnBurstBlock.class).input("count", 1);
        return system;
    }

    private static VFXSystemBuilder.Context order(VFXSystemBuilder.Context output, int order) {
        return output.look(look -> look.setOrderInLayer(order));
    }

    // ---- the ground --------------------------------------------------------------------------

    private void ground() {
        var circle = stays("circle");
        stands(circle, new Vector3f(0, GROUND, 0));
        var flares = sum(during(0, 0.12f, 0.12f, 0.5f), during(0.95f, 0.15f, 1.15f, 0.5f)).called("Flares up");
        for (int i = 0; i < 3; i++) {
            var material = picture(i == 0 ? "circle_brushed" : i == 1 ? "swirl" : "glow_soft");
            if (i == 1) material.main.texture.rotationSpeed = 40;
            var grown = lerp(i == 2 ? 1f : 0.35f, 1f, smoothstep(0f, 0.35f, effectTime()));
            var output = painted(circle, material, GLOWS, 1, times(radius(i == 0 ? 2.02f : i == 1 ? 1.9f : 4.4f), grown)).called(i == 0 ? "rings" : i == 1 ? "whirling light" : "glow");
            if (i == 0) change(output, "angle", Composition.OVERWRITE, vec3(0f, times(effectTime(), -22f), 0f));
            tint(output, i == 0 ? AQUA : TEAL, i == 0 ? PALE : DEEP);
            var strong = i == 0 ? sum(0.3f, times(flares, 0.5f)) : i == 1 ? sum(0.08f, times(flares, 0.22f)) : sum(0.14f, times(flares, 0.16f));
            change(output, "alpha", Composition.MULTIPLY, times(from(0, 0.2f, ENDS), strong));
        }
        var light = light(circle, radius(3.6f), times(from(0, 0.2f, ENDS), sum(8f, times(flares, 12f))));
        change(light, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, radius(0.5f), 0f));
        tint(light, TEAL, DEEP);
    }

    /** From the ring up to whoever is lifted. */
    private void tendrils() {
        var tendrils = graph.system().named("tendrils").strips(6, 26).world();
        tendrils.spawn(SpawnBurstBlock.class).input("count", 6).input("time", 0.55f);
        lives(tendrils, 1.15f);
        var strip = value(OnStripNode.class, "strip");
        var along = value(OnStripNode.class, "along");
        var angle = sum(times(strip, Mth.TWO_PI / 6), times(get("age"), 1.5f));
        var foot = vec3(times(cosine(angle), radius(0.36f)), GROUND, times(sine(angle), radius(0.36f)));
        var bend = vec3(times(cosine(sum(angle, 0.9f)), radius(0.2f)), radius(0.28f), times(sine(sum(angle, 0.9f)), radius(0.2f)));
        var top = vec3(times(cosine(sum(angle, 2f)), 0.22f), radius(0.44f), times(sine(sum(angle, 2f)), 0.22f));
        var path = tendrils.update(PathBlock.class).option(PathBlock.BOW, PathBlock.CONTROL);
        with(path, "from", foot, "control", bend, "to", top, "end", smoothstep(0f, 0.3f, get("age")), "start", smoothstep(0.75f, 1.15f, get("age")));
        for (int i = 0; i < 2; i++) {
            var material = picture(i == 0 ? "trail_torn" : "trail_soft");
            if (i == 0) {
                material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.CLAMP);
                material.main.texture.tiling(1.5f, 1).scroll(-1.5f, 0);
            }
            var output = tendrils.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(drawn(material, GLOWS), GLOWS).called(i == 0 ? "strands" : "glow");
            large(output, times(times(lerp(1f, 0.35f, along), smoothstep(-0.05f, 0.25f, along)), i == 0 ? 0.34f : 0.7f));
            tint(output, i == 0 ? AQUA : TEAL, i == 0 ? PALE : DEEP);
            if (i == 1) change(output, "alpha", Composition.MULTIPLY, 0.35f);
        }
    }

    // ---- the ball ----------------------------------------------------------------------------

    /** How much of it there is, from the ground up. */
    private Value closes() {
        return times(smoothstep(GROWS, CLOSED, effectTime()), minus(1f, smoothstep(0.12f, ENDS, stopped()))).called("How far it has closed");
    }

    /** Bright in the moment it closes, and in the one it opens. */
    private Value flashes() {
        return sum(during(GROWS, 0.3f, CLOSED + 0.02f, 0.45f), times(smoothstep(0f, 0.12f, stopped()), minus(1f, smoothstep(0.2f, ENDS, stopped())))).called("Flashes");
    }

    /** Grows from the ground up, its upper edge burning. */
    private static KilaMaterial growing(KilaMaterial material) {
        dissolves(material, "noise_wisps", 4, 1);
        material.dissolve.direction = KilaDissolve.Direction.V;
        material.dissolve.directionWeight = 0.94f;
        material.dissolve.edge = KilaDissolve.Edge.REPLACE;
        material.dissolve.softness = 0.01f;
        return material;
    }

    private void balls(VFXSystemBuilder.Context output, float larger, float edge) {
        large(output, radius(2 * larger));
        change(output, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, radius(MIDDLE), 0f));
        data(output, minus(1f, closes()), times(edge, minus(1f, smoothstep(0.93f, 1f, closes()))));
        if (edge > 0) burns(output, AQUA, PALE);
    }

    private void ball() {
        var ball = stays("ball");
        stands(ball, new Vector3f(0, GROUND, 0));

        // what one sees through it, its far side first
        var skin = growing(ramp(picture("noise_value"), 0xFF06403C, 0xFF0E6A62, 0xFF1C9C8E, 0xFF44CCBA));
        skin.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        skin.main.texture.tiling(5, 1.2f).scroll(0.05f, 0.03f);
        skin.backFacesFirst = true;
        var film = order(mesh(ball, "vfx/ball", skin, COVERS), 1).called("film");
        balls(film, 1, 0.045f);
        change(film, "alpha", Composition.MULTIPLY, sum(0.3f, times(flashes(), 0.4f)));

        // the water in it is seen through the glass
        var below = growing(ramp(picture("noise_value"), 0xFF08505A, 0xFF12747A, 0xFF22A49A, 0xFF58D8C4));
        below.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        below.main.texture.tiling(4, 3).scroll(0.09f, -0.02f);
        below.doubleSided = false;
        var filled = order(mesh(ball, "vfx/ball", below, COVERS), 3).called("water");
        balls(filled, 0.99f, 0);
        data(filled, minus(1f, least(closes(), 0.442f)), 0f);
        change(filled, "alpha", Composition.MULTIPLY, 0.34f);

        // nothing but the edge that climbs
        var burns = growing(picture("noise_value"));
        burns.main.texture.texture = KilaTextures.WHITE;
        burns.color = new HDRColor(0, 0, 0, 1, 1);
        var climbs = order(mesh(ball, "vfx/ball", burns, GLOWS), 5).called("burning edge");
        balls(climbs, 1.003f, 0.09f);
        brighten(climbs, sum(1.6f, 0f));

        var rim = growing(picture("noise_value"));
        rim.main.texture.texture = KilaTextures.WHITE;
        rim.fresnel.setEnable(true);
        rim.fresnel.mode = KilaFresnel.Mode.FADE_CENTER;
        rim.fresnel.power = 4.5f;
        rim.doubleSided = false;
        var edge = order(mesh(ball, "vfx/ball", rim, GLOWS), 4).called("rim");
        balls(edge, 1.004f, 0.05f);
        tint(edge, AQUA, PALE);
        change(edge, "alpha", Composition.MULTIPLY, sum(0.75f, times(flashes(), 0.7f)));

        // runs down from its top
        var streaks = growing(picture("noise_value"));
        streaks.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
        streaks.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        streaks.main.texture.tiling(14, 0.5f).scroll(0.02f, 0.1f);
        streaks.alphaSharpen = 2.4f;
        streaks.mask1.setEnable(true);
        streaks.mask1.texture.texture = KilaTextures.GRADIENT_LINEAR;
        streaks.mask1.texture.rotation = 90;
        streaks.mask1.power = 3.2f;
        streaks.backFacesFirst = true;
        var shine = order(mesh(ball, "vfx/ball", streaks, GLOWS), 3).called("light from its top");
        balls(shine, 0.996f, 0);
        tint(shine, AQUA, PALE);
        change(shine, "alpha", Composition.MULTIPLY, 0.5f);

        var full = quad(ball, "light:orb", GLOWS).called("full of light");
        large(full, radius(3.4f));
        change(full, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, radius(MIDDLE), 0f));
        tint(full, TEAL, DEEP);
        change(full, "alpha", Composition.MULTIPLY, sum(times(closes(), 0.07f), times(flashes(), 0.4f)));
        var light = light(ball, radius(4), times(flashes(), 34f));
        change(light, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, radius(MIDDLE), 0f));
        tint(light, TEAL, DEEP);
    }

    private void water() {
        var water = stays("water in it");
        stands(water, new Vector3f(0, GROUND, 0));
        var there = closes();
        for (int i = 0; i < 2; i++) {
            var material = picture(i == 0 ? "strokes" : "foam");
            material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
            material.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
            if (i == 0) ramp(material, 0x50083C38, 0x70106058, 0x90208C80, 0xB050C8B8);
            else material.alphaSharpen = 1.6f;
            material.main.texture.tiling(i == 0 ? 1.4f : 1.8f, i == 0 ? 2.2f : 1.8f).scroll(0.05f, i == 0 ? 0.03f : -0.04f);
            material.main.texture.rotationSpeed = 14;
            material.distortion.setEnable(true);
            material.distortion.strength.value = 0.05f;
            material.mask1.setEnable(true);
            material.mask1.texture.texture = MaterialLibrary.texture("mask_round");
            var output = order(quad(water, material, i == 0 ? COVERS : GLOWS), 2).called(i == 0 ? "surface" : "foam on it");
            faces(output, OrientBlock.GROUND);
            large(output, times(radius(2 * Mth.sqrt(1 - (MIDDLE - WATER) * (MIDDLE - WATER))), there));
            change(output, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, radius(WATER + i * 0.003f), 0f));
            if (i == 1) tint(output, AQUA, PALE);
            change(output, "alpha", Composition.MULTIPLY, times(there, i == 0 ? 0.8f : 0.16f));
        }

        // runs around where the water meets the ball, never quite level
        var crest = graph.system().named("crest of the water").strips(3, 80).world().ends(ENDS);
        crest.spawn(SpawnBurstBlock.class).input("count", 3);
        var strip = value(OnStripNode.class, "strip");
        var along = value(OnStripNode.class, "along");
        var angle = sum(sum(times(along, 5.2f), times(strip, 2.1f)), times(effectTime(), sum(2.6f, times(strip, 0.7f))));
        var up = sum(radius(WATER), times(sine(sum(times(angle, 2f), times(effectTime(), sum(1.7f, strip)))), radius(0.035f)));
        var far = times(radius(1.02f), sum(1f, times(sine(sum(times(angle, 3f), times(strip, 2f))), 0.02f)));
        change(crest.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, vec3(times(cosine(angle), far), sum(up, GROUND), times(sine(angle), far)));
        for (int i = 0; i < 2; i++) {
            var material = picture(i == 0 ? "trail_torn" : "trail_streaks");
            material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.CLAMP);
            material.main.texture.tiling(2, 1).scroll(-0.7f, 0);
            var output = order(crest.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(drawn(material, GLOWS), GLOWS), 5).called(i == 0 ? "foam" : "shine");
            large(output, times(times(radius(i == 0 ? 0.13f : 0.07f), smoothstep(0f, 0.35f, along)), times(there, smoothstep(0f, 0.35f, minus(1f, along)))));
            tint(output, AQUA, PALE);
            change(output, "alpha", Composition.MULTIPLY, i == 0 ? 0.3f : 0.4f);
        }
    }

    // ---- the moment it closes ----------------------------------------------------------------

    private void closing() {
        var jets = burst("splash", 64, 46, CLOSED - 0.12f);
        var angle = random(0f, Mth.TWO_PI);
        change(jets.starter(), "direction", Composition.OVERWRITE, unit(vec3(cosine(angle), random(-0.02f, 0.3f), sine(angle))));
        stands(jets, sum(times(vec3(cosine(angle), 0f, sine(angle)), radius(0.98f)), vec3(0f, sum(radius(WATER), GROUND), 0f)));
        lives(jets, 0.28f, 0.6f);
        var material = dissolves(oneOf(picture("water_jets"), 4, 1), "noise_value", 0.8f, 2);
        var output = quad(jets, material, GLOWS).called("jet");
        faces(output, OrientBlock.DIRECTION);
        var grown = minus(1f, times(minus(1f, lived()), minus(1f, lived())));
        var size = random(0.7f, 1.9f);
        large(output, 1f);
        scaled(output, vec3(times(size, 0.75f), times(size, lerp(0.3f, 1f, grown)), 1f));
        change(output, SetAttributeBlock.Position.class, Composition.ADD, times(get("direction"), times(times(size, grown), 0.6f)));
        tint(output, AQUA, PALE);
        change(output, "alpha", Composition.MULTIPLY, 0.7f);
        data(output, lerp(-0.05f, 1.05f, smoothstep(0.35f, 1f, lived())), 0f);

        var drops = burst("drops", 256, 170, CLOSED - 0.1f);
        var where = random(0f, Mth.TWO_PI);
        stands(drops, sum(times(vec3(cosine(where), 0f, sine(where)), radius(1)), vec3(0f, sum(radius(WATER), GROUND), 0f)));
        flies(drops, sum(times(vec3(cosine(where), 0f, sine(where)), random(1.5f, 7f)), random(new Vector3f(-1, 0.5f, -1), new Vector3f(1, 4.5f, 1))));
        tint(sprays(drops, 0.4f, 1f, 0.035f), AQUA, PALE);

        var wave = burst("mist over the ground", 128, 110, CLOSED - 0.05f);
        var way = random(0f, Mth.TWO_PI);
        stands(wave, sum(times(vec3(cosine(way), 0f, sine(way)), radius(1.02f)), new Vector3f(0, GROUND + 0.2f, 0)));
        flies(wave, sum(times(vec3(cosine(way), 0f, sine(way)), random(3.4f, 6.2f)), vec3(0f, random(0f, 0.3f), 0f)));
        wave.update(DragBlock.class).input("drag", 1.7f);
        lives(wave, 1.1f, 2.1f);
        wave.start(SetAttributeBlock.Size.class).onTheWay(0.9f, 1.8f);
        turned(wave, new Vector3f(0, 0, -180), new Vector3f(0, 0, 180));
        var puff = quad(wave, soft(oneOf(picture("smoke_puff"), 2, 2), 0.7f), COVERS).called("puff");
        waxes(puff, "size", 0, 0.5f, 1, 1.3f);
        waxes(puff, "alpha", 0, 0, 0.15f, 0.22f, 1, 0);
        cools(puff, 0xFF6FD8C8, 0xFF347F78, 0xFF16403C);

        var ring = burst("ring over the ground", 1, 1, CLOSED - 0.05f);
        stands(ring, new Vector3f(0, GROUND, 0));
        lives(ring, 0.8f);
        var shock = painted(ring, picture("shock_ring"), GLOWS, 0.8f, times(radius(2), lerp(1f, 2.1f, minus(1f, times(minus(1f, lived()), minus(1f, lived()))))));
        tint(shock, TEAL, DEEP);
        waxes(shock, "alpha", 0, 0.8f, 1, 0);
        ring.tells(TriggerBlock.BIRTH, "OnClosed", shakes(0.9f, 0.45f, 32), sounds("block.beacon.activate", 1.4f, 1.3f, 1.4f), sounds("entity.generic.splash", 1, 0.7f, 0.8f));
    }

    // ---- what swims around it ----------------------------------------------------------------

    /** Where on its round one of them is, {@code behind} its head. */
    private Value round(Value which, Object behind) {
        var angle = sum(minus(times(effectTime(), sum(3.3f, times(which, 0.35f))), behind), times(which, 2.2f));
        var up = sum(radius(MIDDLE + 0.12f), times(sine(sum(angle, times(which, 1.9f))), radius(0.46f)));
        var height = sum(up, GROUND);
        // farther from the axis where the ball is wide
        var level = over(minus(up, radius(MIDDLE)), radius(1));
        var far = times(radius(1.13f), value(SqrtNode.class, "out", "a", most(minus(1f, times(level, level)), 0.05f)));
        return vec3(times(cosine(angle), far), height, times(sine(angle), far));
    }

    private void serpents() {
        var serpents = graph.system().named("small serpents").strips(3, 40).world().ends(ENDS);
        serpents.spawn(SpawnBurstBlock.class).input("count", 3);
        var along = value(OnStripNode.class, "along");
        change(serpents.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, round(value(OnStripNode.class, "strip"), times(along, 1.75f)));
        var there = from(CLOSED + 0.1f, 0.4f, 0.4f);
        for (int i = 0; i < 2; i++) {
            KilaMaterial material;
            if (i == 0) {
                material = ramp(picture("scales"), 0xFF05302C, 0xFF0E6E62, 0xFF30B8A2, 0xFFA8FFF0);
                material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
                material.main.texture.tiling(8, 1);
                material.fresnel.setEnable(true);
                material.fresnel.color = new HDRColor(0.4f, 1, 0.86f, 1, 1.4f);
                material.fresnel.power = 1.8f;
            } else material = picture("trail_streaks");
            var blend = i == 0 ? COVERS : GLOWS;
            var output = order(serpents.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(drawn(material, blend), blend), 6).called(i == 0 ? "body" : "trail of light");
            if (i == 0) output.option(RibbonOutputContext.SECTION, RibbonOutputContext.TUBE).option(RibbonOutputContext.SIDES, 10).option(RibbonOutputContext.FACING, RibbonOutputContext.LEAST_TWIST);
            large(output, times(times(minus(1f, times(along, along)), i == 0 ? 0.2f : 0.55f), there));
            if (i == 1) tint(output, AQUA, PALE);
            change(output, "alpha", Composition.MULTIPLY, i == 0 ? 0.85f : 0.4f);
        }

        var heads = graph.system().named("their heads").capacity(3).world().ends(ENDS);
        heads.spawn(SpawnBurstBlock.class).input("count", 3);
        change(heads.starter(), "customData1", Composition.OVERWRITE, value(CombineNode.class, "rgba", "r", count()));
        var which = part(get("customData1"), "r");
        change(heads.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, round(which, 0f));
        change(heads.updater(), "direction", Composition.OVERWRITE, unit(minus(round(which, -0.05f), round(which, 0.05f))));
        var look = ramp(picture("scales"), 0xFF0A4A42, 0xFF20907E, 0xFF70E4D0, 0xFFD0FFF8);
        look.fresnel.setEnable(true);
        look.fresnel.color = new HDRColor(0.5f, 1, 0.9f, 1, 1.8f);
        look.fresnel.power = 1.4f;
        var head = order(mesh(heads, "vfx/serpent_head", look, COVERS), 6).called("head");
        aims(head, get("direction"));
        large(head, times(there, 0.27f));
    }

    private void air() {
        var motes = graph.system().named("motes").capacity(256).world();
        motes.spawner().input(SpawnContext.DELAY_BEFORE, 0.1f);
        motes.spawn(SpawnRateBlock.class).input("rate", 90);
        var where = random(0f, Mth.TWO_PI);
        stands(motes, sum(times(vec3(cosine(where), 0f, sine(where)), times(radius(1.05f), random(0.3f, 1f))), new Vector3f(0, GROUND + 0.05f, 0)));
        flies(motes, random(new Vector3f(-0.3f, 0.5f, -0.3f), new Vector3f(0.3f, 2.6f, 0.3f)));
        lives(motes, 0.6f, 1.6f);
        tint(twinkles(motes, 0.04f, 0.13f), AQUA, PALE);
    }
}
