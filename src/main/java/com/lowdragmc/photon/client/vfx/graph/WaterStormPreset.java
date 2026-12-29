package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaFresnel;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaLayer;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.JaggedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import org.joml.Vector3f;

/** Bubbles lift three of them up and burst. Then the ground is a whirl with a wall of water around it, that runs together in the middle and is thrown out. */
final class WaterStormPreset extends WaterPreset {
    private static final String RADIUS = "radius", BUBBLE = "bubbleSize";
    private static final String[] VICTIMS = {"first", "second", "third"};
    private static final Vector3f[] PLACES = {new Vector3f(-4, 0, -4.5f), new Vector3f(0, 0, -6), new Vector3f(4, 0, -4.5f)};
    private static final float CATCHES = 0.1f, LIFTS = 0.45f, BURSTS = 1.7f, WHIRLS = 3, GATHERS = 5.9f, THROWS = 7.9f, ENDS = 10.5f;

    private VFXSystemBuilder bubbles;

    private WaterStormPreset(VFXGraph graph) {
        super(graph, new HDRColor(0.16f, 0.62f, 0.7f, 1, 1), new HDRColor(0.6f, 0.92f, 1, 1, 0.95f));
    }

    static void build(VFXGraph graph) {
        var preset = new WaterStormPreset(graph);
        preset.streams();
        preset.bubbles();
        preset.splashes();
        preset.whirl();
        preset.wall();
        preset.column();
        preset.strands();
        preset.thrown();
        preset.lights();
        graph.arrange();
    }

    private Value radius(float times) {
        return number(RADIUS, 8, times);
    }

    private static Vector3f ground(float above) {
        return new Vector3f(0, GROUND + above, 0);
    }

    /** One of the three, by its number. */
    private Value victim(Value number) {
        return either(isLess(number, 1f), place(VICTIMS[0], PLACES[0]), either(isLess(number, 2f), place(VICTIMS[1], PLACES[1]), place(VICTIMS[2], PLACES[2])));
    }

    // ---- bubbles -----------------------------------------------------------------------------

    /** Water that runs over to them. */
    private void streams() {
        var streams = graph.system().named("streams").strips(12, 28).world();
        for (var moment : new float[]{0, 1.05f}) streams.spawn(SpawnBurstBlock.class).input("count", 6).input("time", moment);
        lives(streams, 0.6f);
        var strip = value(OnStripNode.class, "strip");
        var path = streams.update(PathBlock.class).option(PathBlock.WAY, PathBlock.TWO_POINTS).option(PathBlock.BOW, PathBlock.ARC);
        var lifted = times(smoothstep(LIFTS, LIFTS + 0.5f, effectTime()), 2.4f);
        with(path, "from", new Vector3f(0, 0.9f, 0), "to", sum(victim(rest(strip, 3f)), vec3(0f, sum(0.5f, lifted), 0f)), "height", 0.5f, "end", smoothstep(0f, 0.3f, lived()), "start", smoothstep(0.45f, 1f, lived()));
        streams.update(JaggedBlock.class).option(JaggedBlock.CHANGES, JaggedBlock.SMOOTHLY).option(JaggedBlock.ROUNDED, true).input("amplitude", 0.35f).input("bends", 3f).input("octaves", 2).input("rate", 3f);
        for (int i = 0; i < 3; i++) {
            KilaMaterial material;
            if (i == 2) {
                material = foam(2.5f, 1, 0.9f, 0.1f);
            } else {
                material = picture("noise_value");
                material.main.texture.texture = KilaTextures.WHITE;
                material.fresnel.setEnable(true);
                material.fresnel.mode = KilaFresnel.Mode.FADE_CENTER;
                material.fresnel.power = i == 0 ? 0.8f : 3.5f;
            }
            var output = streams.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(drawn(material, i == 1 ? GLOWS : COVERS), i == 1 ? GLOWS : COVERS)
                    .option(RibbonOutputContext.SECTION, RibbonOutputContext.TUBE).option(RibbonOutputContext.SIDES, 10).called(i == 0 ? "clear" : i == 1 ? "rim" : "foam");
            large(output, times(0.3f, sum(0.15f, times(sine(times(value(OnStripNode.class, "along"), 3.1416f)), 0.85f))));
            if (i == 2) {
                foamy(output);
                data(output, 0.72f, 0f);
            } else {
                wet(output);
            }
            float alpha = i == 0 ? 0.6f : 0.85f;
            waxes(output, "alpha", 0, alpha, 0.6f, alpha, 1, 0);
        }
    }

    private void bubbles() {
        bubbles = burst("bubbles", 8, 3, CATCHES);
        lives(bubbles, BURSTS - CATCHES);
        change(bubbles.starter(), "targetPosition", Composition.OVERWRITE, sum(victim(count()), new Vector3f(0, 0.45f, 0)));
        change(bubbles.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, get("targetPosition"));
        var up = times(smoothstep(LIFTS, LIFTS + 0.5f, effectTime()), 2.4f);
        change(bubbles.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(get("targetPosition"), vec3(0f, up, 0f)));
        var grown = times(easedOut(smoothstep(0f, 0.3f, get("age"))), sum(1f, times(smoothstep(0.93f, 1f, lived()), 0.18f)));

        var rim = picture("noise_value");
        rim.main.texture.texture = KilaTextures.WHITE;
        rim.fresnel.setEnable(true);
        rim.fresnel.mode = KilaFresnel.Mode.FADE_CENTER;
        rim.fresnel.power = 3.4f;
        var clear = picture("noise_value");
        clear.main.texture.texture = KilaTextures.WHITE;
        clear.fresnel.setEnable(true);
        clear.fresnel.mode = KilaFresnel.Mode.FADE_CENTER;
        clear.fresnel.power = 0.9f;
        clear.screenDistortion.setEnable(true);
        clear.screenDistortion.strength.value = 0.03f;
        var patches = foam(2.5f, 1.2f, 0.12f, 0.05f);
        patches.fresnel.setEnable(true);
        patches.fresnel.mode = KilaFresnel.Mode.FADE_CENTER;
        patches.fresnel.power = 1.5f;
        for (var look : new KilaMaterial[]{clear, rim, patches}) {
            look.vertexOffset.setEnable(true);
            look.vertexOffset.strength.value = 0.05f;
            look.vertexOffset.bidirectional = true;
            look.vertexOffset.edgeFade = 0.2f;
            look.vertexOffset.texture.tiling(2, 2).scroll(0.5f, 0.35f);
            var output = mesh(bubbles, "vfx/shell", look, look == rim ? GLOWS : COVERS).called(look == clear ? "clear" : look == rim ? "rim" : "patches");
            aims(output, UP);
            large(output, times(number(BUBBLE, 2.9f, 1), grown));
            if (look == patches) {
                foamy(output);
                data(output, lerp(0.62f, 0.3f, smoothstep(0.9f, 1f, lived())), 0f);
            } else if (look == rim) {
                wet(output);
                brighten(output, sum(1.6f, 0f));
            } else {
                output.block(SetAttributeBlock.Color.class).input("value", new HDRColor(0.8f, 0.97f, 1, 1, 1));
            }
        }

        var inside = answer("inside", 256).inherit("position");
        bubbles.trigger(TriggerBlock.OVER_TIME, inside).input("rate", 26);
        shaped(inside, VFXShapes.SPHERE, "radius", 1.2f).option(Composition.OPTION, Composition.ADD);
        flies(inside, random(new Vector3f(-0.2f, 0.3f, -0.2f), new Vector3f(0.2f, 1, 0.2f)));
        lives(inside, 0.3f, 0.8f);
        foamy(twinkles(inside, 0.03f, 0.09f));
    }

    private void splashes() {
        var jets = answer("jets", 256).inherit("position");
        bubbles.trigger(TriggerBlock.DEATH, jets).input("count", 34);
        bubbles.tells(TriggerBlock.DEATH, "OnBubbleBursts", shakes(0.8f, 0.35f, 32), sounds("entity.generic.splash", 1, 0.8f, 1.1f), sounds("block.bubble_column.bubble_pop", 1.6f, 0.5f, 0.8f));
        change(jets.starter(), "direction", Composition.OVERWRITE, unit(random(new Vector3f(-1, -0.7f, -1), new Vector3f(1, 1, 1))));
        lives(jets, 0.35f, 0.7f);
        jets(jets, random(0.5f, 1.4f), random(1.8f, 3.9f), 0.25f);

        var drops = answer("drops", 1024).inherit("position");
        bubbles.trigger(TriggerBlock.DEATH, drops).input("count", 110);
        flies(drops, random(new Vector3f(-5, -2, -5), new Vector3f(5, 6, 5)));
        drops(drops, 0.5f, 1.4f, 0.09f);

        var mist = answer("spray", 256).inherit("position");
        bubbles.trigger(TriggerBlock.DEATH, mist).input("count", 26);
        flies(mist, random(new Vector3f(-4.5f, -2.5f, -4.5f), new Vector3f(4.5f, 3, 4.5f)));
        lives(mist, 0.6f, 1.5f);
        spray(mist, 1.3f, 2.9f, 0.55f);
    }

    // ---- the whirl ---------------------------------------------------------------------------

    /** All of it at first, less and less of it once it runs together. */
    private Value spread() {
        return lerp(1f, 0.3f, smoothstep(GATHERS, THROWS, effectTime())).called("Runs together");
    }

    private Value spin(float times) {
        var fast = most(0f, minus(effectTime(), GATHERS));
        return times(sum(times(effectTime(), 34f), times(times(fast, fast), 62f)), times).called("Turns, faster and faster");
    }

    private void whirl() {
        var whirl = burst("whirl", 1, 1, WHIRLS);
        lives(whirl, THROWS - WHIRLS + 0.05f);
        stands(whirl, ground(0));
        var there = times(easedOut(smoothstep(0f, 0.6f, get("age"))), spread());
        whirl.tells(TriggerBlock.BIRTH, "OnWhirl", shakes(1, 0.8f, 48), sounds("item.trident.riptide_3", 1.4f, 0.5f, 0.6f), sounds("block.conduit.activate", 2, 0.6f, 0.7f));
        for (int i = 0; i < 3; i++) {
            KilaMaterial material;
            if (i == 0) {
                material = ramp(surface("noise_value", 1.6f, 3), 0xD8262626, 0xD84D4D4D, 0xD09C9C9C, 0xC8F5F5F5);
                material.main.texture.polar = true;
                material.main.texture.scroll(-0.05f, 0.02f);
                material.main.texture.colorMode = KilaTexture.ColorMode.RGBA;
                material.distortion.setEnable(true);
                material.distortion.strength.value = 0.08f;
                // wisps drawn long by the turning
                material.layer.setEnable(true);
                material.layer.blend = KilaLayer.Blend.ADD;
                material.layer.texture.texture = MaterialLibrary.texture("noise_wisps");
                material.layer.texture.polar = true;
                material.layer.texture.tiling(4, 2).scroll(-0.08f, 0.04f);
                material.layer.strength.value = 0.4f;
            } else {
                material = i == 1 ? foam(4.5f, 4, -0.09f, 0.03f) : foam(2.2f, 2, -0.12f, 0.05f);
                material.dissolve.texture.polar = true;
                material.dissolve.direction = KilaDissolve.Direction.RADIAL;
                material.dissolve.directionWeight = i == 1 ? 0.36f : 0.22f;
            }
            material.mask1.setEnable(true);
            material.mask1.texture.texture = MaterialLibrary.texture("mask_round");
            material.mask1.power = i == 0 ? 0.5f : 0.35f;
            material.uvEffects.setEnable(true);
            material.uvEffects.twirl.value = 1.6f + i * 0.7f;
            var output = painted(whirl, material, i == 0 ? COVERS : BURNS, 1.2f, times(radius(2.1f), there)).called(i == 0 ? "water" : i == 1 ? "foam" : "waves");
            change(output, "angle", Composition.OVERWRITE, vec3(0f, spin(i == 2 ? 1.5f : 1), 0f));
            if (i == 0) {
                wet(output, 1.2f);
            } else {
                foamy(output);
                data(output, i == 1 ? 0.66f : 0.74f, 0f);
            }
            change(output, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.5f, 0.1f), i == 2 ? 0.6f : 0.85f));
        }

        // what is carried around with it
        var carried = flow("carried around", 1024, 200, WHIRLS, THROWS - WHIRLS);
        shaped(carried, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.5f);
        change(carried.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), times(radius(0.98f), spread())), vec3(0f, random(GROUND + 0.05f, GROUND + 0.7f), 0f)));
        flies(carried, sum(times(vec3(part(get("position"), "b"), 0f, times(part(get("position"), "r"), -1f)), 0.75f), random(new Vector3f(-0.4f, 0.1f, -0.4f), new Vector3f(0.4f, 1.6f, 0.4f))));
        lives(carried, 0.5f, 1.5f);
        foamy(twinkles(carried, 0.03f, 0.12f));

        var mist = flow("mist", 128, 20, WHIRLS, GATHERS - WHIRLS);
        shaped(mist, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.1f);
        change(mist.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(1)), ground(0.6f)));
        flies(mist, sum(times(vec3(part(get("position"), "b"), 0f, times(part(get("position"), "r"), -1f)), 0.4f), random(new Vector3f(-0.2f, 0.1f, -0.2f), new Vector3f(0.2f, 0.7f, 0.2f))));
        lives(mist, 1.4f, 2.6f);
        spray(mist, 2, 4, 0.22f);
    }

    /** Stands around it and turns the same way, torn into foam at the top. */
    private void wall() {
        var wall = burst("wall", 1, 1, WHIRLS + 0.1f);
        lives(wall, THROWS - WHIRLS + 0.25f);
        stands(wall, ground(-0.1f));
        var up = times(easedOut(smoothstep(0f, 0.8f, get("age"))), minus(1f, times(smoothstep(GATHERS + 0.6f, THROWS, effectTime()), 0.55f)));
        var wide = sum(lerp(1f, 0.42f, smoothstep(GATHERS, THROWS, effectTime())), times(smoothstep(THROWS, THROWS + 0.35f, effectTime()), 1.1f));
        for (int i = 0; i < 3; i++) {
            KilaMaterial material;
            if (i == 0) {
                material = ramp(surface("noise_value", 5, 0.8f), 0xB03D3D3D, 0xB0757575, 0xA8CCCCCC, 0xB0FFFFFF);
                material.main.texture.colorMode = KilaTexture.ColorMode.RGBA;
                material.main.texture.scroll(0.22f, -0.03f);
                dissolves(material, "foam", 6, 0.7f);
                material.dissolve.texture.scroll(0.2f, 0);
            } else {
                material = foam(i == 1 ? 9 : 6, i == 1 ? 1.1f : 0.6f, i == 1 ? 0.26f : 0.36f, 0);
            }
            material.dissolve.direction = KilaDissolve.Direction.V;
            material.dissolve.directionInvert = i > 0;
            material.dissolve.directionWeight = i == 0 ? 0.55f : 0.4f;
            material.vertexOffset.setEnable(true);
            material.vertexOffset.strength.value = 0.35f;
            material.vertexOffset.bidirectional = true;
            material.vertexOffset.texture.tiling(3, 0.6f).scroll(0.25f, 0);
            material.backFacesFirst = i == 0;
            var output = mesh(wall, "vfx/tube", material, i == 0 ? COVERS : BURNS).called(i == 0 ? "water" : i == 1 ? "foam" : "waves");
            aims(output, UP);
            large(output, 1f);
            scaled(output, vec3(times(radius(2.04f), wide), times(radius(2.04f), wide), times(random(2.2f, 2.2f), up)));
            if (i > 0) foamy(output);
            else wet(output, 1.4f);
            data(output, i == 0 ? 0.4f : i == 1 ? 0.66f : 0.74f, 0f);
            change(output, "alpha", Composition.MULTIPLY, comesAndGoes(0.3f, 0.3f));
        }
    }

    // ---- in the middle -----------------------------------------------------------------------

    private void column() {
        var column = burst("column", 1, 1, WHIRLS);
        lives(column, THROWS - WHIRLS + 0.6f);
        stands(column, ground(0));
        var thin = times(easedOut(smoothstep(0f, 0.25f, get("age"))), lerp(1f, 0.06f, smoothstep(GATHERS - 0.4f, THROWS - 0.3f, effectTime())));
        var wide = sum(thin, times(during(THROWS - 0.05f, 0.05f, THROWS + 0.1f, 0.4f), 1.9f)).called("How wide");
        var streaks = surface("brush", 1, 2);
        streaks.main.texture.rotation = 90;
        streaks.main.texture.scroll(0.9f, 0);
        streaks.fresnel.setEnable(true);
        streaks.fresnel.mode = KilaFresnel.Mode.FADE_EDGES;
        streaks.fresnel.power = 0.8f;
        var tube = foamy(mesh(column, "vfx/tube", streaks, GLOWS));
        aims(tube, UP);
        large(tube, 1f);
        scaled(tube, vec3(times(wide, 1.7f), times(wide, 1.7f), 24f));
        change(tube, "alpha", Composition.MULTIPLY, 0.5f);
        for (int i = 0; i < 2; i++) {
            var core = quad(column, "light:glow", GLOWS).called(i == 0 ? "core" : "around it");
            faces(core, OrientBlock.AXIS);
            large(core, 1f);
            scaled(core, vec3(times(wide, i == 0 ? 1.5f : 4.2f), 44f, 1f));
            if (i == 0) foamy(core);
            else wet(core);
            change(core, "alpha", Composition.MULTIPLY, i == 0 ? 0.55f : 0.45f);
        }
        var pool = foamy(painted(column, picture("glow_soft"), GLOWS, 1.2f, times(radius(0.95f), lerp(0.55f, 1f, thin))));
        change(pool, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.15f, 0.5f), 0.6f));

        // around whoever casts it
        var ring = burst("ring around the caster", 1, 1, WHIRLS + 0.1f);
        lives(ring, THROWS - WHIRLS - 0.5f);
        stands(ring, new Vector3f(0, 1.6f, 0));
        for (int i = 0; i < 2; i++) {
            var material = i == 0 ? water(surface("noise_value", 3, 0.4f)) : foam(4, 0.5f, 0.6f, 0);
            if (i == 0) {
                material.main.texture.colorMode = KilaTexture.ColorMode.RGBA;
                material.main.texture.scroll(0.6f, 0);
            }
            var output = mesh(ring, "vfx/tube", material, BURNS).called(i == 0 ? "water" : "foam");
            var tilt = times(effectTime(), 2.2f);
            aims(output, unit(vec3(times(sine(tilt), 0.12f), 1f, times(cosine(tilt), 0.12f))));
            large(output, times(easedOut(smoothstep(0f, 0.4f, get("age"))), i == 0 ? 2.7f : 2.8f));
            scaled(output, new Vector3f(1, 1, 0.13f));
            if (i == 0) {
                wet(output, 1.4f);
            } else {
                foamy(output);
                data(output, 0.64f, 0f);
            }
            change(output, "alpha", Composition.MULTIPLY, comesAndGoes(0.2f, 0.4f));
        }
    }

    /** Water that falls out of the sky in threads. */
    private void strands() {
        var falling = flow("strands", 64, 6.5f, WHIRLS + 0.4f, GATHERS - WHIRLS);
        shaped(falling, VFXShapes.CIRCLE, "radius", 1f);
        change(falling.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.76f)), ground(0)));
        change(falling.starter(), "targetPosition", Composition.OVERWRITE, get("position"));
        lives(falling, 0.45f);
        change(falling.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(get("targetPosition"), vec3(0f, times(minus(1f, times(lived(), lived())), 13f), 0f)));
        strand(falling, 1f);
        var tip = foamy(quad(falling, "light:orb", GLOWS));
        large(tip, 0.7f);

        var hanging = answer("strands that hang", 64).inherit("position");
        falling.trigger(TriggerBlock.DEATH, hanging).input("count", 1);
        change(hanging.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, vec3(part(get("position"), "r"), GROUND, part(get("position"), "b")));
        lives(hanging, 0.8f, 1.3f);
        strand(hanging, minus(1f, times(lived(), 0.6f)));
        var land = foamy(quad(hanging, "light:star", GLOWS));
        large(land, 1.5f);
        waxes(land, "alpha", 0, 1, 0.4f, 0, 1, 0);
        var rings = foamy(painted(hanging, picture("ripples"), BURNS, 0.8f, times(easedOut(lived()), 2.6f)));
        waxes(rings, "alpha", 0, 0.9f, 0.5f, 0.6f, 1, 0);

        var drops = answer("drops where they land", 512).inherit("position");
        falling.trigger(TriggerBlock.DEATH, drops).input("count", 9);
        change(drops.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, vec3(part(get("position"), "r"), GROUND + 0.1f, part(get("position"), "b")));
        flies(drops, random(new Vector3f(-1.6f, 1.5f, -1.6f), new Vector3f(1.6f, 4, 1.6f)));
        drops(drops, 0.4f, 0.9f, 0.07f);
    }

    /** From where the particle is up into the sky. */
    private void strand(VFXSystemBuilder of, Object alpha) {
        var material = ramp(surface("brush", 0.7f, 0.35f), 0x00404040, 0x609A9A9A, 0xD0E0E0E0, 0xFFFFFFFF);
        material.main.texture.rotation = 90;
        material.main.texture.scroll(1.6f, 0);
        material.mask1.setEnable(true);
        material.mask1.texture.texture = MaterialLibrary.texture("brush_tip");
        material.mask1.texture.tiling(1, 0.62f);
        material.distortion.setEnable(true);
        material.distortion.texture.tiling(0.3f, 0.8f).scroll(0, 0.5f);
        material.distortion.strength.value = 0.22f;
        material.distortion.mask1 = true;
        var output = wet(quad(of, material, BURNS).called("strand"), 1.5f);
        faces(output, OrientBlock.AXIS);
        large(output, 1f);
        scaled(output, vec3(times(random(0.3f, 0.75f), alpha), 13f, 1f));
        change(output, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 6.5f, 0));
        change(output, "alpha", Composition.MULTIPLY, times(alpha, either(isLess(get("lifetime"), 0.5f), 1f, minus(1f, smoothstep(0.35f, 1f, lived())))));
    }

    // ---- the end -----------------------------------------------------------------------------

    private void thrown() {
        var jets = burst("thrown out", 128, 84, THROWS);
        shaped(jets, VFXShapes.CIRCLE, "radius", 1f);
        change(jets.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("position"), vec3(1f, 0f, 1f)), times(UP, random(0.12f, 1.2f)))));
        change(jets.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.12f)), ground(0.05f)));
        lives(jets, 0.5f, 1.05f);
        jets(jets, random(1.2f, 3.6f), random(3.2f, 9f), 0.2f);

        var flash = burst("flash", 1, 1, THROWS);
        lives(flash, 0.45f);
        flash.tells(TriggerBlock.BIRTH, "OnThrow", shakes(3.6f, 0.9f, 64), with(flares("radial_blur", 0.4f, 64, 0, 1, 1, 0), "Strength", 0, 0.16f, 1, 0.02f), sounds("entity.generic.splash", 2, 0.4f, 0.5f),
                sounds("entity.player.splash.high_speed", 2, 0.5f, 0.6f), sounds("entity.generic.explode", 0.8f, 0.7f, 0.8f));
        stands(flash, ground(0.8f));
        for (var name : new String[]{"light:glow", "light:burst"}) {
            var output = foamy(quad(flash, name, GLOWS));
            large(output, radius(1.1f));
            waxes(output, "alpha", 0, 1, 0.3f, 0.7f, 1, 0);
        }

        // it runs out over the ground, and breaks up from the middle
        var sheet = burst("sheet", 1, 1, THROWS);
        lives(sheet, ENDS - THROWS);
        stands(sheet, ground(0));
        turned(sheet, new Vector3f(), new Vector3f(0, 360, 0));
        for (int i = 0; i < 2; i++) {
            var material = i == 0 ? foam(2.2f, 2.2f, 0, 0) : foam(3.2f, 3.2f, 0, 0);
            if (i == 0) {
                material.additive = 0;
                ramp(material, 0xFF7C7C7C, 0xFF7C7C7C);
            }
            material.dissolve.direction = KilaDissolve.Direction.RADIAL;
            material.dissolve.directionWeight = i == 0 ? 0.3f : 0.5f;
            material.mask1.setEnable(true);
            material.mask1.texture.texture = MaterialLibrary.texture("mask_round");
            material.mask1.power = 0.3f;
            var output = painted(sheet, material, i == 0 ? COVERS : BURNS, 1.2f, times(radius(2.7f), lerp(0.12f, 1f, easedOut(smoothstep(0f, 0.7f, get("age")))))).called(i == 0 ? "water" : "foam");
            if (i == 0) change(wet(output), "alpha", Composition.MULTIPLY, times(0.8f, minus(1f, smoothstep(0.5f, 1f, lived()))));
            else foamy(output);
            data(output, i == 0 ? lerp(-0.1f, 0.75f, lived()) : lerp(0.12f, 0.98f, easedOut(lived())), 0f);
        }

        var drops = burst("drops of it", 2048, 1100, THROWS);
        shaped(drops, VFXShapes.CIRCLE, "radius", 1f);
        flies(drops, sum(times(get("position"), random(2f, 13f)), random(new Vector3f(-1, 3, -1), new Vector3f(1, 13, 1))));
        change(drops.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.16f)), ground(0.2f)));
        drops(drops, 0.9f, 2.4f, 0.12f);

        var mist = burst("spray of it", 128, 80, THROWS);
        shaped(mist, VFXShapes.CIRCLE, "radius", 1f);
        flies(mist, sum(times(get("position"), random(3f, 14f)), random(new Vector3f(-0.5f, 0.3f, -0.5f), new Vector3f(0.5f, 5, 0.5f))));
        change(mist.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.2f)), ground(0.5f)));
        lives(mist, 0.9f, 2.3f);
        spray(mist, 2, 4.6f, 0.4f);
    }

    private void lights() {
        var glow = burst("light", 1, 1, WHIRLS);
        lives(glow, THROWS - WHIRLS + 1.2f);
        stands(glow, new Vector3f(0, 2.2f, 0));
        wet(light(glow, radius(2), sum(times(during(WHIRLS, 0.3f, THROWS, 0.3f), 22f), times(during(THROWS, 0.03f, THROWS + 0.1f, 0.9f), 70f))));
        var bursting = answer("light of the bubbles", 8).inherit("position");
        bubbles.trigger(TriggerBlock.DEATH, bursting).input("count", 1);
        lives(bursting, 0.5f);
        wet(light(bursting, 6f, times(minus(1f, lived()), 22f)));
    }
}
