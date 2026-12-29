package com.lowdragmc.photon.client.vfx.graph;

import com.google.common.base.CaseFormat;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import java.util.List;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** A sword that pulls water behind it: one cut around whoever holds it, one through two others, and one out of the sky that ends in a burst. */
final class WaterSlashPreset extends WaterPreset {
    private static final float CUTS = 1.35f, TURNS = 1.55f, FALLS = 2.95f, DASHES = 3.7f, LEAPS = 4.75f, LANDS = 5.2f, ENDS = 8.4f;
    private static final HDRColor BLADE = new HDRColor(0.35f, 0.65f, 1, 1, 3);
    private static final Vector3f HAND = new Vector3f(0.45f, 0.75f, 0.4f), RAISED = new Vector3f(0.5f, 1.9f, 0.1f);
    private static final Vector3f FIRST = new Vector3f(-0.8f, 0.6f, 1.2f), SECOND = new Vector3f(-3.2f, 0.6f, 1.6f), LANDING = new Vector3f(1.1f, 0, 1.4f);

    private WaterSlashPreset(VFXGraph graph) {
        super(graph, new HDRColor(0.5f, 0.68f, 0.7f, 1, 0.8f), new HDRColor(0.88f, 0.97f, 1, 1, 1));
    }

    static void build(VFXGraph graph) {
        var preset = new WaterSlashPreset(graph);
        preset.charge();
        preset.cuts();
        preset.stream();
        preset.dash();
        preset.leap();
        preset.lands();
        graph.arrange();
    }

    private static ListValue through(float... xyz) {
        var points = new java.util.ArrayList<Vector4f>();
        for (int i = 0; i < xyz.length; i += 3) points.add(new Vector4f(xyz[i], xyz[i + 1], xyz[i + 2], 1));
        return new ListValue(List.copyOf(points));
    }

    private VFXSystemBuilder.Context steely(VFXSystemBuilder.Context output) {
        tint(output, "blade", BLADE);
        return output;
    }

    // ---- what a cut is made of ---------------------------------------------------------------

    /**
     * Water along a way, drawn out in {@code takes} seconds and torn after {@code stays}.
     *
     * @param behind how much of the way it is long, or 0 for all that is behind the blade
     * @param facing which way its flat side looks
     */
    private VFXSystemBuilder sweep(String name, ListValue way, float from, float takes, float stays, float breaks, float behind, float wide, Vector3f facing) {
        var water = graph.system().named(name).strips(1, 72).world();
        water.spawn(SpawnBurstBlock.class).input("count", 1).input("time", from);
        lives(water, takes + stays + breaks);
        var head = behind > 0 ? times(over(get("age"), takes), 1 + behind) : easedOut(smoothstep(0f, takes, get("age")));
        var path = water.update(PathBlock.class).option(PathBlock.WAY, PathBlock.LIST);
        graph.expose(asVariable(name), VFXTypes.LIST, way, path.model(), "list");
        with(path, "end", least(head, 1f), "start", behind > 0 ? most(minus(head, behind), 0f) : 0f);

        var along = value(OnStripNode.class, "along");
        // thin where it began, and thin again where the blade is
        var form = times(sum(0.12f, times(smoothstep(0f, 0.45f, along), 0.88f)), sum(0.25f, times(smoothstep(0f, 0.2f, minus(1f, along)), 0.75f))).called("Thin at both ends");
        var gone = smoothstep(takes + stays, takes + stays + breaks, get("age"));
        for (int i = 0; i < 3; i++) {
            var material = i == 0 ? glass() : crest(i == 1 ? 1 : 1.6f, i == 1 ? 0 : 0.4f);
            var output = water.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(drawn(material, COVERS), COVERS)
                    .option(RibbonOutputContext.TEXTURE, RibbonOutputContext.BY_COORDINATE).option(RibbonOutputContext.FACING, RibbonOutputContext.AXIS)
                    .called(i == 0 ? "clear" : i == 1 ? "wave" : "wave across it").input("axis", facing);
            large(output, times(times(form, wide * (i == 0 ? 0.9f : i == 1 ? 1 : 0.7f)), sum(1f, times(gone, 0.35f))));
            if (i == 0) {
                wet(output);
                change(output, "alpha", Composition.MULTIPLY, times(0.55f, minus(1f, gone)));
            } else {
                foamy(output);
                data(output, lerp(-0.1f, 1.05f, gone), 0f);
            }
        }

        var drops = answer("drops of the " + name, 1024).inherit("position", "direction");
        water.trigger(TriggerBlock.OVER_TIME, drops).input("rate", behind > 0 ? 9 : 4.5f);
        flies(drops, sum(times(get("direction"), random(0.5f, 3f)), random(new Vector3f(-1.6f, -0.8f, -1.6f), new Vector3f(1.6f, 2.4f, 1.6f))));
        change(drops.starter(), SetAttributeBlock.Position.class, Composition.ADD, random(new Vector3f(-wide * 0.35f), new Vector3f(wide * 0.35f)));
        drops(drops, 0.35f, 0.9f, 0.07f);
        return water;
    }

    private static KilaMaterial crest(float times, float on) {
        var material = dissolves(ramp(picture("wave"), 0xFF1C3C40, 0xFF4A8084, 0xFFA8D0CE, 0xFFFFFFFF), "foam", 1.5f, 0.6f);
        material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.CLAMP);
        material.main.texture.tiling(times, 1).scroll(-0.35f, 0);
        material.main.texture.offset.set(on, 0);
        material.distortion.setEnable(true);
        material.distortion.strength.value = 0.03f;
        material.distortion.texture.tiling(2, 0.6f).scroll(-0.5f, 0.2f);
        return material;
    }

    private static KilaMaterial glass() {
        var material = picture("trail_soft");
        material.screenDistortion.setEnable(true);
        material.screenDistortion.strength.value = 0.035f;
        return material;
    }

    private static String asVariable(String name) {
        return CaseFormat.LOWER_UNDERSCORE.to(CaseFormat.LOWER_CAMEL, name.replace(' ', '_'));
    }

    /** A star where the blade meets something, and what it lights up. */
    private VFXSystemBuilder star(String name, Vector3f place, float at, float seconds, float large) {
        var star = burst(name, 1, 1, at);
        lives(star, seconds);
        stands(star, place(name, place));
        var shines = times(smoothstep(0f, 0.12f, lived()), minus(1f, smoothstep(0.35f, 1f, lived())));
        for (var look : new String[]{"light:glow", "light:star", "light:lens_streak"}) {
            var output = steely(quad(star, look, GLOWS));
            large(output, look.endsWith("glow") ? large * 0.8f : look.endsWith("star") ? large * 0.7f : large * 1.5f);
            change(output, "alpha", Composition.MULTIPLY, times(shines, look.endsWith("glow") ? 0.35f : 0.8f));
        }
        steely(light(star, large * 2.4f, times(shines, 9f)));
        return star;
    }

    /** Foam runs out over the ground, is torn to lace from the middle, and leaves the ground wet. */
    private void runsOut(String name, Object place, float at, float radius, float dries) {
        var ring = burst(name, 1, 1, at);
        lives(ring, 2.1f);
        stands(ring, place);
        turned(ring, new Vector3f(), new Vector3f(0, 360, 0));
        for (int i = 0; i < 2; i++) {
            var lace = foam(i == 0 ? 1.3f : 2, i == 0 ? 3 : 5, -0.05f, 0.02f);
            lace.dissolve.texture.polar = true;
            lace.dissolve.direction = KilaDissolve.Direction.RADIAL;
            lace.dissolve.directionWeight = 0.42f;
            lace.mask1.setEnable(true);
            lace.mask1.texture.texture = MaterialLibrary.texture("mask_round");
            lace.mask1.power = 0.3f;
            lace.distortion.setEnable(true);
            lace.distortion.strength.value = 0.11f;
            lace.distortion.texture.tiling(1.2f, 1.2f).scroll(0, 0);
            lace.distortion.mask1 = true;
            var output = foamy(painted(ring, lace, COVERS, 1, times(2 * radius, lerp(0.15f, 1f, easedOut(smoothstep(0f, 0.9f, get("age"))))))).called(i == 0 ? "lace" : "fine lace");
            data(output, lerp(i == 0 ? 0.6f : 0.66f, 1.02f, lived()), 0f);
            change(output, "alpha", Composition.MULTIPLY, i == 0 ? 0.9f : 0.6f);
        }

        var wet = burst(name + ", wet", 1, 1, at + 0.1f);
        lives(wet, dries);
        stands(wet, place);
        turned(wet, new Vector3f(), new Vector3f(0, 360, 0));
        for (int i = 0; i < 2; i++) {
            KilaMaterial material;
            if (i == 0) {
                material = dissolves(picture("mask_round"), "noise_value", 1.2f, 1.2f);
                material.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
                ramp(material, 0xFF0A0706, 0xFF0A0706);
                material.dissolve.direction = KilaDissolve.Direction.RADIAL;
                material.dissolve.directionInvert = true;
                material.dissolve.directionWeight = 0.5f;
            } else {
                // what shines on it
                material = foam(2.6f, 2.6f, 0.02f, 0.03f);
                material.distortion.setEnable(true);
                material.distortion.strength.value = 0.1f;
                material.distortion.texture.scroll(0.1f, 0.15f);
                material.mask1.setEnable(true);
                material.mask1.texture.texture = MaterialLibrary.texture("noise_value");
                material.mask1.texture.tiling(1.3f, 1.3f);
                material.mask1.power = 2.4f;
                material.mask2.setEnable(true);
                material.mask2.texture.texture = MaterialLibrary.texture("mask_round");
            }
            var output = painted(wet, material, i == 0 ? COVERS : GLOWS, 1, times(2 * radius * (i == 0 ? 1.08f : 1), lerp(0.2f, 1f, easedOut(smoothstep(0f, 0.8f, get("age")))))).called(i == 0 ? "dark" : "shine");
            data(output, i == 0 ? lerp(0.15f, 1.05f, smoothstep(0.45f, 1f, lived())) : lerp(0.88f, 0.96f, lived()), 0f);
            change(output, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.25f, dries * 0.4f), i == 0 ? 0.6f : 0.7f));
        }
    }

    /** Low jets out from a place, with drops and spray. */
    private void splash(String name, Object place, float at, int count, float far, float high) {
        var jets = burst(name, 128, count, at);
        shaped(jets, VFXShapes.CIRCLE, "radius", 1f);
        change(jets.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("position"), vec3(1f, 0f, 1f)), times(UP, random(high * 0.4f, high)))));
        change(jets.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), far * 0.16f), place));
        lives(jets, 0.3f, 0.65f);
        jets(jets, random(far * 0.22f, far * 0.6f), random(far * 0.45f, far * 1.15f), 0.2f);

        var drops = burst("drops of the " + name, 512, count * 7, at);
        shaped(drops, VFXShapes.CIRCLE, "radius", 1f);
        flies(drops, sum(times(get("position"), random(far, far * 3.2f)), random(new Vector3f(-0.6f, 1, -0.6f), new Vector3f(0.6f, 3 + high * 2.2f, 0.6f))));
        change(drops.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), far * 0.2f), place));
        drops(drops, 0.5f, 1.3f, 0.07f);

        var mist = burst("spray of the " + name, 64, count * 0.5f, at);
        shaped(mist, VFXShapes.CIRCLE, "radius", 1f);
        flies(mist, sum(times(get("position"), random(far * 0.6f, far * 2.4f)), random(new Vector3f(-0.3f, 0.2f, -0.3f), new Vector3f(0.3f, 1 + high, 0.3f))));
        change(mist.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(sum(times(get("position"), far * 0.2f), place), new Vector3f(0, 0.2f, 0)));
        lives(mist, 0.6f, 1.6f);
        spray(mist, far * 0.35f, far * 0.9f, 0.2f);
    }

    // ---- one after the other -----------------------------------------------------------------

    private void charge() {
        star("draws", HAND, 0.1f, 1.05f, 2.4f);
        var drawn = flow("runs to the blade", 256, 130, 0.05f, 0.9f);
        shaped(drawn, VFXShapes.SPHERE, "radius", 1.5f, "thickness", 0.4f);
        change(drawn.starter(), "targetPosition", Composition.OVERWRITE, get("position"));
        lives(drawn, 0.3f, 0.6f);
        change(drawn.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("targetPosition"), minus(1f, times(lived(), lived()))), place("draws", HAND)));
        steely(twinkles(drawn, 0.03f, 0.09f));
        star("raises", RAISED, CUTS - 0.3f, 0.4f, 3);
    }

    private void cuts() {
        sweep("first cut", through(1.5f, -0.3f, 0.5f, 0.3f, -0.42f, 1.15f, -1.3f, 0, 1, -2.15f, 1.1f, 0.45f, -1.85f, 2.3f, 0, -0.8f, 2.85f, -0.25f),
                CUTS, 0.16f, 0.22f, 0.35f, 0, 2.5f, new Vector3f(0.1f, 0.3f, 1));
        splash("splash", ground(), CUTS + 0.1f, 46, 2, 1.1f);
        runsOut("ring", ground(), CUTS + 0.12f, 2.7f, 3.6f);
        var glow = burst("light of the cut", 1, 1, CUTS);
        lives(glow, 0.5f);
        stands(glow, new Vector3f(-0.4f, 0.4f, 0.8f));
        steely(light(glow, 6f, times(minus(1f, lived()), 14f)));
        glow.tells(TriggerBlock.BIRTH, "OnCut", shakes(0.9f, 0.3f, 24), sounds("entity.player.attack.sweep", 1.2f, 0.6f, 0.8f), sounds("entity.player.splash.high_speed", 0.9f, 1, 1.2f));
    }

    private static Vector3f ground() {
        return new Vector3f(0, GROUND, 0);
    }

    /** What is left of the first cut goes over the head once more and falls. */
    private void stream() {
        sweep("stream", through(-1.6f, -0.4f, 0.9f, -1.9f, 0.9f, 0.6f, -1.5f, 2.1f, 0.1f, 0, 2.5f, -0.2f, 1.6f, 2.2f, 0.3f, 2.5f, 1.2f, 1, 2.5f, -0.45f, 1.5f),
                TURNS, FALLS - TURNS + 0.15f, 0, 0.1f, 0.42f, 1, new Vector3f(0, 0.5f, 1));
        var where = new Vector3f(2.5f, GROUND, 1.5f);
        splash("splash of the stream", where, FALLS, 20, 1.1f, 1.3f);
        runsOut("ring of the stream", where, FALLS + 0.03f, 1.2f, 2.4f);
    }

    private void dash() {
        sweep("dash", through(0.2f, 2.7f, -1.2f, 1.3f, 2.5f, -1, 1.8f, 1.6f, -0.1f, 0.8f, 0.75f, 0.8f, -1.2f, 0.45f, 1.4f, -3.4f, 0.6f, 1.6f, -4.9f, 1.4f, 1),
                DASHES, 0.3f, 0.3f, 0.45f, 0, 2f, new Vector3f(0, 0.8f, 0.7f));
        star("first", FIRST, DASHES + 0.12f, 0.4f, 3.2f).tells(TriggerBlock.BIRTH, "OnFirst", sounds("entity.player.attack.sweep", 1.2f, 0.9f, 1.1f), sounds("item.trident.riptide_1", 0.8f, 1.1f, 1.3f));
        star("second", SECOND, DASHES + 0.24f, 0.45f, 3.2f).tells(TriggerBlock.BIRTH, "OnSecond", sounds("entity.player.attack.sweep", 1.2f, 0.7f, 0.9f));
        for (int i = 0; i < 2; i++) {
            splash(i == 0 ? "first is hit" : "second is hit", place(i == 0 ? "first" : "second", i == 0 ? FIRST : SECOND), DASHES + 0.12f + i * 0.12f, 16, 1, 1.4f);
        }
    }

    private void leap() {
        star("above", new Vector3f(0, 4.2f, 0), LEAPS - 0.5f, 0.55f, 3.4f);
        sweep("leap", through(-1, 7.6f, -1, 0.4f, 6.4f, -0.8f, 0.8f, 5.2f, -0.5f, -0.2f, 4.1f, -0.2f, -1.4f, 3, 0.1f, -1.8f, 1.6f, 0.5f, -1.1f, 0.3f, 1, 0.1f, -0.3f, 1.4f, 1.1f, -0.4f, 1.5f),
                LEAPS, LANDS - LEAPS, 0.2f, 0.45f, 0, 2.3f, new Vector3f(0, 0.2f, 1));
        sweep("other side of the leap", through(-0.4f, 4.3f, -0.2f, 0.8f, 3.9f, 0.2f, 2.2f, 3, 0.6f, 2.9f, 1.6f, 1, 2.4f, 0.3f, 1.3f, 1.2f, -0.4f, 1.5f),
                LEAPS + 0.2f, LANDS - LEAPS - 0.15f, 0.2f, 0.45f, 0, 2.1f, new Vector3f(0, 0.2f, 1));
    }

    private void lands() {
        var place = sum(place("lands", LANDING), ground());
        star("strikes", new Vector3f(1.1f, 0.4f, 1.6f), LANDS - 0.02f, 0.4f, 4).tells(TriggerBlock.BIRTH, "OnLanding", shakes(3, 0.7f, 40),
                with(flares("radial_blur", 0.3f, 48, 0, 1, 1, 0), "Strength", 0, 0.1f, 1, 0.01f), sounds("entity.generic.splash", 1.6f, 0.5f, 0.6f), sounds("entity.generic.explode", 0.6f, 1, 1.2f));
        // a crown of water, straight up in the middle
        var crown = burst("crown", 128, 100, LANDS);
        shaped(crown, VFXShapes.CIRCLE, "radius", 1f);
        change(crown.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("position"), 0.85f), UP)));
        var tall = lerp(4.8f, 2f, length(get("position"))).called("Highest in the middle");
        change(crown.starter(), "targetPosition", Composition.OVERWRITE, vec3(times(tall, random(0.7f, 1.1f)), 0f, 0f));
        change(crown.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), 0.55f), place));
        lives(crown, 0.45f, 0.85f);
        jets(crown, random(0.8f, 1.9f), part(get("targetPosition"), "r"), 0.35f);
        splash("burst", place, LANDS, 60, 2.6f, 0.9f);
        runsOut("wide ring", place, LANDS + 0.03f, 3.3f, ENDS - LANDS);
    }
}
