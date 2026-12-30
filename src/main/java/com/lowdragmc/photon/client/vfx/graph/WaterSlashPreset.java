package com.lowdragmc.photon.client.vfx.graph;

import com.google.common.base.CaseFormat;
import com.lowdragmc.kilagraph.rendertype.nodes.math.vector.CrossNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.JaggedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CameraNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/** A sword that pulls water behind it: one cut around whoever holds it, two through others, and one out of the sky that ends in a fountain. */
final class WaterSlashPreset extends WaterPreset {
    private static final float DRAWS = 0.1f, RAISES = 1.45f, CUTS = 1.9f, RISES = 2.2f, FALLS = 3.55f, DASHES = 4.72f, WIDENS = 5.33f, HANGS = 6.15f, LEAPS = 6.87f, LANDS = 7.1f, ENDS = 11.6f;
    private static final HDRColor BLADE = new HDRColor(0.35f, 0.65f, 1, 1, 3), LAMP = new HDRColor(1, 0.94f, 0.86f, 1, 1);
    private static final Vector3f HAND = new Vector3f(0.35f, 0.9f, 0.45f), RAISED = new Vector3f(0.45f, 2.1f, 0.1f), ABOVE = new Vector3f(0.2f, 3.3f, 1);
    private static final Vector3f FIRST = new Vector3f(0.2f, 0.75f, 1.3f), SECOND = new Vector3f(-2.3f, 0.7f, 1.4f), LANDING = new Vector3f(1.1f, 0, 1);
    private static final Vector3f TO_THE_FRONT = new Vector3f(0, 0.55f, 0.85f);
    private static final int DEEP = 0xFF4B504E, GRAY = 0xFF8E908F, PALE = 0xFFC9C9C8, WHITE = 0xFFF7F4F1;

    private WaterSlashPreset(VFXGraph graph) {
        super(graph, new HDRColor(0.86f, 0.9f, 0.88f, 1, 1), new HDRColor(1, 0.985f, 0.97f, 1, 1));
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
        var points = new ArrayList<Vector4f>();
        for (int i = 0; i < xyz.length; i += 3) points.add(new Vector4f(xyz[i], xyz[i + 1], xyz[i + 2], 1));
        return new ListValue(List.copyOf(points));
    }

    private VFXSystemBuilder.Context steely(VFXSystemBuilder.Context output) {
        tint(output, "blade", BLADE);
        return output;
    }

    private static String asVariable(String name) {
        return CaseFormat.LOWER_UNDERSCORE.to(CaseFormat.LOWER_CAMEL, name.replace(' ', '_'));
    }

    private static Vector3f ground() {
        return new Vector3f(0, GROUND, 0);
    }

    // ---- what a cut is made of ---------------------------------------------------------------

    /**
     * Water along a way, drawn out in {@code takes} seconds. It stands for {@code stays} and is then torn and falls, what is oldest of it first.
     *
     * @param length of the way, in blocks
     * @param rim    1 or -1: the side of it that is torn, which is the outer one of a curve
     * @param facing which way its flat side looks
     */
    private void sweep(String name, ListValue way, float from, float takes, float stays, float breaks, float length, float wide, float rim, Vector3f facing) {
        var water = graph.system().named(name).strips(1, 96).world();
        water.spawn(SpawnBurstBlock.class).input("count", 1).input("time", from);
        lives(water, takes + stays + breaks * 1.6f);
        var along = value(OnStripNode.class, "along");
        var path = water.update(PathBlock.class).option(PathBlock.WAY, PathBlock.LIST);
        graph.expose(asVariable(name), VFXTypes.LIST, way, path.model(), "list");
        with(path, "end", easedOut(smoothstep(0f, takes, get("age"))));
        var gone = smoothstep(takes + stays, takes + stays + breaks, minus(get("age"), times(along, breaks * 0.6f))).called("How torn it is");
        change(water.updater(), SetAttributeBlock.Position.class, Composition.ADD, sum(times(UP, times(times(gone, gone), -0.55f)), times(across(facing, rim), times(gone, wide * 0.3f))));
        water.update(JaggedBlock.class).option(JaggedBlock.CHANGES, JaggedBlock.SMOOTHLY).option(JaggedBlock.ROUNDED, true).input("amplitude", 0.12f).input("bends", 6f).input("octaves", 2).input("rate", 2f);

        var form = times(sum(0.4f, times(smoothstep(0f, 0.25f, along), 0.6f)), sum(0.3f, times(smoothstep(0f, 0.08f, minus(1f, along)), 0.7f))).called("Thin at both ends");
        var frayed = times(minus(1f, smoothstep(0f, 0.25f, along)), 0.75f).called("Frayed where it began");
        for (int i = 0; i < 4; i++) {
            var material = i == 0 ? glass() : i == 1 ? sheet(length / 2.4f, rim > 0) : i == 2 ? froth(length / 1.5f, rim > 0) : shades(strands(0.5f, length / 3.2f, -0.5f), DEEP, GRAY, PALE, WHITE);
            var output = ribbon(water, material, COVERS).option(RibbonOutputContext.TEXTURE, RibbonOutputContext.BY_COORDINATE).option(RibbonOutputContext.FACING, RibbonOutputContext.AXIS)
                    .called(new String[]{"clear", "sheet", "froth", "strands"}[i]).input("axis", facing);
            large(output, times(times(form, wide * (i == 0 ? 0.8f : i == 3 ? 0.85f : i == 1 ? 1 : 1.1f)), sum(1f, times(gone, 0.5f))));
            if (i == 0) change(output, "alpha", Composition.MULTIPLY, minus(1f, gone));
            else {
                shaded(output, 1);
                data(output, lerp(sum(frayed, i == 1 ? -0.1f : i == 2 ? 0.1f : 0.2f), 1.05f, gone), 0f);
            }
        }

        // torn off its rim
        var drops = answer("drops of the " + name, 1024).inherit("position", "direction");
        water.trigger(TriggerBlock.OVER_TIME, drops).input("rate", 11f);
        change(drops.starter(), SetAttributeBlock.Position.class, Composition.ADD, times(across(facing, rim), random(-wide * 0.2f, wide * 0.65f)));
        flies(drops, sum(times(get("direction"), random(0, 3.5f)), sum(times(across(facing, rim), random(0, 2.6f)), random(new Vector3f(-0.7f, -0.6f, -0.7f), new Vector3f(0.7f, 1.4f, 0.7f)))));
        fineDrops(drops, 0.25f, 0.7f, 0.055f, 9);
        var pieces = answer("pieces of the " + name, 128).inherit("position", "direction");
        water.trigger(TriggerBlock.OVER_TIME, pieces).input("rate", 1.6f);
        change(pieces.starter(), SetAttributeBlock.Position.class, Composition.ADD, times(across(facing, rim), random(0, wide * 0.45f)));
        change(pieces.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("direction"), random(0.3f, 1.6f)), sum(across(facing, rim), random(new Vector3f(-0.3f), new Vector3f(0.3f))))));
        lives(pieces, 0.25f, 0.5f);
        shaded(torn(pieces, shades(oneOf(picture("water_shreds"), 4, 1), DEEP, GRAY, PALE, WHITE), random(0.25f, 0.5f), random(0.35f, 0.9f), 0.25f, 0.8f), 1);
    }

    private Value across(Vector3f facing, float rim) {
        return times(unit(value(CrossNode.class, "out", "a", facing, "b", get("direction"))), rim);
    }

    /** Clear water with a torn, white rim at one side of the ribbon. */
    private KilaMaterial sheet(float repeats, boolean first) {
        var material = dissolves(shades(picture("foam_burst"), 0x38202423, 0x40303634, 0x606A6F6D, 0xE0C9C9C8, WHITE), "water_strands", 1.6f, repeats * 1.2f);
        material.main.texture.wrap(KilaTexture.Wrap.CLIP, KilaTexture.Wrap.REPEAT);
        material.main.texture.rotation = 90;
        material.main.texture.tiling(first ? 0.85f : -0.85f, repeats).scroll(0, -0.4f);
        material.main.texture.offset.set(first ? 0.05f : 0.9f, 0);
        material.dissolve.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        material.dissolve.texture.rotation = 90;
        material.dissolve.softness = 0.25f;
        material.mask1.setEnable(true);
        material.mask1.texture.texture = MaterialLibrary.texture("brush_band");
        material.mask1.power = 0.7f;
        return material;
    }

    /** White curls on it, more of them towards its rim. */
    private KilaMaterial froth(float repeats, boolean first) {
        var material = dissolves(shades(picture("foam_flow"), DEEP, GRAY, PALE, WHITE, WHITE), "noise_value", 1.2f, repeats);
        for (var texture : new KilaTexture[]{material.main.texture, material.dissolve.texture}) {
            texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
            texture.rotation = 90;
        }
        material.main.texture.tiling(0.6f, repeats).scroll(0, -0.5f);
        material.dissolve.softness = 0.3f;
        material.mask1.setEnable(true);
        material.mask1.texture.texture = MaterialLibrary.texture("mask_up");
        if (first) material.mask1.texture.tiling(1, -1).offset.set(0, 1);
        material.mask1.power = 1.3f;
        material.mask2.setEnable(true);
        material.mask2.texture.texture = MaterialLibrary.texture("brush_band");
        material.mask2.power = 0.6f;
        return material;
    }

    private static KilaMaterial glass() {
        var material = picture("trail_soft");
        material.screenDistortion.setEnable(true);
        material.screenDistortion.strength.value = 0.05f;
        return material;
    }

    /** A star where the blade meets something, and all that it lights up. */
    private VFXSystemBuilder star(String name, Vector3f place, float at, float seconds, float large, Value shines) {
        var star = burst(name, 1, 1, at);
        lives(star, seconds);
        stands(star, place(name, place));
        for (var look : new String[]{"glow_soft", "flare_anamorphic", "flare_star"}) {
            var material = picture(look);
            material.alphaClip = 0;
            var output = steely(quad(star, material, GLOWS)).called(look.substring(look.indexOf('_') + 1)).look(each -> each.setOrderInLayer(5));
            large(output, 1f);
            boolean streak = look.equals("flare_anamorphic"), glow = look.equals("glow_soft");
            scaled(output, streak ? vec3(large * 2.6f, large * 1.1f, 1f) : vec3(large * (glow ? 0.9f : 0.8f), large * (glow ? 0.9f : 0.8f), 1f));
            brighten(output, times(shines, glow ? 0.3f : streak ? 0.7f : 1));
        }
        var below = steely(painted(star, lit(), GLOWS, 1.5f, large * 1.5f)).called("on the ground");
        change(below, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, minus(GROUND, part(get("position"), "g")), 0f));
        brighten(below, times(shines, 0.08f));
        steely(light(star, large * 1.9f, times(shines, 3.2f)));
        return star;
    }

    /** There at once, and slowly gone. */
    private Value flash() {
        return times(smoothstep(0f, 0.08f, lived()), times(minus(1f, lived()), minus(1f, lived())));
    }

    // ---- water on the ground -----------------------------------------------------------------

    /** Foam that runs out over the ground until only its torn rim is left. The ground stays dark and wet and shines towards whoever looks. */
    private void puddle(String name, Object place, float at, float radius, float lasts, float dries) {
        var foam = burst(name, 1, 1, at);
        lives(foam, lasts);
        stands(foam, place);
        turned(foam, new Vector3f(), new Vector3f(0, 360, 0));
        var grown = lerp(0.25f, 1f, easedOut(smoothstep(0f, 0.65f, get("age")))).called("Runs out");
        for (int i = 0; i < 2; i++) {
            KilaMaterial material;
            if (i == 0) {
                material = dissolves(shades(picture("foam_burst"), 0x18202423, 0x24303634, 0x48707271, PALE, WHITE), "foam_flow", 2.6f, 2.6f);
                material.main.texture.wrap(KilaTexture.Wrap.CLIP, KilaTexture.Wrap.REPEAT);
                material.main.texture.polar = true;
                material.main.texture.tiling(1, 2);
            } else {
                material = dissolves(shades(picture("foam_flow"), 0, 0x304B504E, GRAY, PALE, WHITE), "noise_value", 2.2f, 2.2f);
                material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
                material.main.texture.tiling(radius, radius);
                material.mask1.setEnable(true);
                material.mask1.texture.texture = MaterialLibrary.texture("mask_round");
                material.mask1.power = 0.3f;
            }
            material.dissolve.direction = KilaDissolve.Direction.RADIAL;
            material.dissolve.directionWeight = i == 0 ? 0.75f : 0.5f;
            material.dissolve.softness = 0.22f;
            var output = shaded(painted(foam, material, COVERS, 0.6f, times(grown, 2 * radius * (i == 0 ? 1.45f : 1.05f))), i == 0 ? 1 : 0.9f).called(i == 0 ? "foam" : "lace");
            data(output, i == 0 ? sum(-0.1f, sum(times(smoothstep(0.2f, 0.85f, get("age")), 0.76f), times(smoothstep(0.5f, 1f, lived()), 0.38f))) : lerp(0.5f, 1.02f, smoothstep(0.1f, 1f, lived())), 0f);
        }

        var wet = burst(name + ", wet", 1, 1, at + 0.05f);
        lives(wet, dries);
        stands(wet, place);
        turned(wet, new Vector3f(), new Vector3f(0, 360, 0));
        var dark = dissolves(picture("mask_round"), "noise_value", 1.4f, 1.4f);
        dark.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
        ramp(dark, 0xFF0C0A08, 0xFF0C0A08);
        dark.dissolve.direction = KilaDissolve.Direction.RADIAL;
        dark.dissolve.directionInvert = true;
        dark.dissolve.directionWeight = 0.7f;
        dark.dissolve.softness = 0.35f;
        var spread = lerp(0.25f, 1f, easedOut(smoothstep(0f, 0.6f, get("age"))));
        var output = painted(wet, dark, COVERS, 0.6f, times(spread, radius * 2.5f)).called("dark").look(look -> look.setOrderInLayer(-3));
        data(output, lerp(0.1f, 0.85f, smoothstep(0.3f, 1f, lived())), 0f);
        change(output, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.2f, dries * 0.35f), 0.72f));

        // what is bright behind it, as whoever looks sees it in the water
        var camera = graph.node(CameraNode.class);
        var towards = unit(times(minus(new Value(camera, "position"), get("position")), vec3(1f, 0f, 1f))).called("To whoever looks");
        for (int i = 0; i < 2; i++) {
            // drawn wide, as all that is seen in water from low down
            var material = picture(i == 0 ? "glow_soft" : "foam_flow");
            material.alphaClip = 0;
            if (i == 1) {
                material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
                material.main.texture.tiling(radius * 0.6f, radius * 2).scroll(0.01f, 0.03f);
                material.mask1.setEnable(true);
                material.mask1.texture.texture = MaterialLibrary.texture("mask_round");
                material.mask1.power = 1.2f;
            }
            material.layer.setEnable(true);
            material.layer.texture.texture = MaterialLibrary.texture("noise_value");
            material.layer.texture.tiling(radius * 1.5f, radius * 1.5f).scroll(0.11f, 0.07f);
            var shine = painted(wet, material, GLOWS, 0.6f, radius * (i == 0 ? 1.5f : 2)).called(i == 0 ? "shine" : "glitter").look(look -> look.setOrderInLayer(-2));
            tint(shine, "lamp", LAMP);
            change(shine, "angle", Composition.OVERWRITE, new Vector3f());
            with(shine.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", towards, "up", UP);
            change(shine, SetAttributeBlock.Position.class, Composition.ADD, times(towards, radius * (i == 0 ? 0.85f : 0.6f)));
            brighten(shine, times(comesAndGoes(0.4f, dries * 0.5f), i == 0 ? 0.14f : 0.5f));
        }
    }

    /** A crown of water that is thrown up around a place. */
    private void splash(String name, Object place, float at, int count, float far, float high) {
        var wall = burst(name, 1, 1, at);
        lives(wall, 0.5f);
        stands(wall, place);
        turned(wall, new Vector3f(), new Vector3f(0, 360, 0));
        var glassy = dissolves(shades(picture("foam_burst"), 0x30252B28, 0x704A5A55, 0xB08A918D, 0xE8C4C7C3, WHITE), "water_strands", 1, 4);
        glassy.main.texture.wrap(KilaTexture.Wrap.CLIP, KilaTexture.Wrap.REPEAT);
        glassy.main.texture.tiling(0.92f, 2);
        glassy.dissolve.direction = KilaDissolve.Direction.U;
        glassy.dissolve.directionWeight = 0.5f;
        glassy.dissolve.softness = 0.3f;
        var sheet = shaded(mesh(wall, "vfx/ring", glassy, COVERS), 1).called("wall").look(look -> look.setOrderInLayer(-1));
        aims(sheet, UP);
        large(sheet, 1f);
        var out = times(lerp(0.5f, 1.25f, easedOut(lived())), far * 2);
        scaled(sheet, vec3(out, out, times(sine(times(least(sum(times(lived(), 1.1f), 0.2f), 1f), 3.1416f)), high)));
        data(sheet, lerp(-0.1f, 1.02f, smoothstep(0.3f, 1f, lived())), 0f);

        for (int i = 0; i < 2; i++) {
            var pieces = burst(i == 0 ? "jets of the " + name : "pieces of the " + name, 128, i == 0 ? count : count * 0.5f, at);
            shaped(pieces, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.6f);
            change(pieces.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("position"), vec3(1f, 0f, 1f)), times(UP, i == 0 ? random(1.2f, 3f) : random(0.3f, 1.6f)))));
            change(pieces.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), far * 0.55f), place));
            lives(pieces, 0.3f, 0.6f);
            var material = shades(oneOf(picture(i == 0 ? "spray_jets" : "water_shreds"), 4, 1), DEEP, GRAY, PALE, WHITE);
            shaded(torn(pieces, material, i == 0 ? random(far * 0.35f, far * 0.6f) : random(far * 0.2f, far * 0.4f), i == 0 ? random(high * 0.5f, high * 1.1f) : random(high * 0.5f, high), i == 0 ? 0.2f : 0.35f, 1.1f), i == 0 ? 0.85f : 1).called(i == 0 ? "jet" : "piece");
        }

        var drops = burst("drops of the " + name, 512, count * 8, at);
        shaped(drops, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.6f);
        flies(drops, sum(times(get("position"), random(far * 0.8f, far * 3)), random(new Vector3f(-0.6f, 1, -0.6f), new Vector3f(0.6f, 2 + high * 3, 0.6f))));
        change(drops.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), far * 0.5f), place));
        fineDrops(drops, 0.35f, 0.9f, 0.06f, 9.8f);

        var clouds = burst("clouds of the " + name, 32, count * 0.3f, at);
        shaped(clouds, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.8f);
        flies(clouds, sum(times(get("position"), random(far, far * 2.5f)), random(new Vector3f(-0.2f, 0.5f, -0.2f), new Vector3f(0.2f, high * 2, 0.2f))));
        change(clouds.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), far * 0.5f), place));
        lives(clouds, 0.3f, 0.6f);
        clouds(clouds, far * 0.7f, far * 1.3f, 0.7f, DEEP, GRAY, PALE, WHITE);
    }

    /** Gray mist that rolls out and drifts away. */
    private void mist(String name, Object place, float at, int count, float wide, Object drifts, float smallest, float largest, float alpha, float seconds) {
        var mist = burst(name, 64, count, at);
        shaped(mist, VFXShapes.SPHERE, "radius", wide);
        change(mist.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), vec3(1f, 0.5f, 1f)), place));
        flies(mist, drifts);
        lives(mist, seconds * 0.7f, seconds * 1.2f);
        mist.start(SetAttributeBlock.Size.class).onTheWay(smallest, largest);
        turned(mist, new Vector3f(), new Vector3f(0, 0, 360));
        mist.update(DragBlock.class).input("drag", 1.6f);
        mist.update(TurbulenceBlock.class).input("strength", 0.5f).input("frequency", 0.5f);
        var material = dissolves(ramp(soft(oneOf(picture("smoke_puff"), 2, 2), 0.25f), 0xFF5A5755, 0xFF8A8683, 0xFFB5B0AC), "noise_value", 1, 1);
        material.dissolve.softness = 0.7f;
        material.alphaClip = 0;
        var output = foamy(quad(mist, material, COVERS));
        waxes(output, "alpha", 0, 0, 0.07f, alpha, 0.5f, alpha * 0.7f, 1, 0);
        overLife(output, "size", 0.5f, 1.2f).input("curve", slowing());
        data(output, lerp(-0.7f, 0.6f, lived()), 0f);
    }

    // ---- one after the other -----------------------------------------------------------------

    private void charge() {
        star("draws", HAND, DRAWS, 1.35f, 3, times(times(smoothstep(0f, 0.18f, lived()), minus(1f, smoothstep(0.3f, 1f, lived()))), flickers(0.7f, 1.1f, 14)));
        var drawn = flow("runs to the blade", 256, 130, DRAWS, 0.9f);
        shaped(drawn, VFXShapes.SPHERE, "radius", 1.2f, "thickness", 0.4f);
        change(drawn.starter(), "targetPosition", Composition.OVERWRITE, get("position"));
        lives(drawn, 0.3f, 0.6f);
        change(drawn.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("targetPosition"), minus(1f, times(lived(), lived()))), place("draws", HAND)));
        steely(twinkles(drawn, 0.02f, 0.06f));

        star("raises", RAISED, RAISES, 0.35f, 2, flash());
        torn(burst("water at the raised blade", 32, 14, RAISES), "raises", RAISED, 0.3f, 0.7f);
    }

    /** Water that is flung out all around a place. */
    private void torn(VFXSystemBuilder pieces, String place, Vector3f initial, float shortest, float longest) {
        stands(pieces, sum(place(place, initial), random(new Vector3f(shortest * -0.5f), new Vector3f(shortest * 0.5f))));
        change(pieces.starter(), "direction", Composition.OVERWRITE, unit(random(new Vector3f(-1), new Vector3f(1))));
        lives(pieces, 0.2f, 0.45f);
        shaded(torn(pieces, shades(oneOf(picture("water_shreds"), 4, 1), DEEP, GRAY, PALE, WHITE), random(shortest * 0.6f, longest * 0.55f), random(shortest, longest), 0.4f, 0.8f), 1);
    }

    private void cuts() {
        sweep("first cut", through(0.95f, 0.15f, 0.7f, 0.3f, 0.05f, 1, -0.4f, 0.15f, 0.95f, -1, 0.6f, 0.7f, -1.3f, 1.25f, 0.4f, -1.15f, 1.95f, 0.1f, -0.65f, 2.4f, -0.1f, 0, 2.5f, -0.2f, 0.4f, 2.35f, -0.2f),
                CUTS, 0.12f, 0.04f, 0.26f, 5.6f, 0.75f, 1, TO_THE_FRONT);
        var glow = burst("light of the cut", 1, 1, CUTS + 0.04f);
        lives(glow, 0.45f);
        stands(glow, new Vector3f(0, 0.35f, 0.9f));
        steely(light(glow, 4.5f, times(minus(1f, lived()), 3.2f)));
        var ground = steely(painted(glow, lit(), GLOWS, 1, 2.6f)).called("on the ground");
        change(ground, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, -0.3f, 0.7f));
        brighten(ground, times(minus(1f, lived()), 0.07f));
        var inside = steely(quad(glow, soft(lit(), 0.5f), GLOWS)).called("in the water").look(look -> look.setOrderInLayer(3));
        large(inside, 2f);
        brighten(inside, times(minus(1f, lived()), 0.16f));
        glow.tells(TriggerBlock.BIRTH, "OnCut", shakes(0.9f, 0.3f, 24), sounds("entity.player.attack.sweep", 1.2f, 0.6f, 0.8f), sounds("entity.player.splash.high_speed", 0.9f, 1, 1.2f));
        splash("splash", sum(ground(), new Vector3f(-0.1f, 0, 0.35f)), CUTS + 0.06f, 56, 1.25f, 1.1f);
        puddle("ring", ground(), CUTS + 0.1f, 1.6f, 2.6f, 3.2f);
    }

    /** What is left of the first cut goes over the head once more and falls. */
    private void stream() {
        float takes = FALLS - RISES;
        var water = graph.system().named("stream").strips(1, 72).world();
        water.spawn(SpawnBurstBlock.class).input("count", 1).input("time", RISES);
        lives(water, takes + 0.35f);
        var along = value(OnStripNode.class, "along");
        var path = water.update(PathBlock.class).option(PathBlock.WAY, PathBlock.LIST);
        graph.expose("stream", VFXTypes.LIST, through(-1, 0, 0.7f, -1.05f, 1.1f, 0.5f, -0.75f, 2.1f, 0.3f, 0, 2.6f, 0, 0.8f, 2.5f, 0.1f, 1.5f, 2.35f, 0.3f, 1.8f, 1.95f, 0.5f, 1.5f, 1, 0.8f, 1.05f, 0, 1.15f), path.model(), "list");
        var head = over(get("age"), takes);
        with(path, "end", least(head, 1f), "start", least(most(minus(head, 0.3f), 0f), 1f));
        water.update(JaggedBlock.class).option(JaggedBlock.CHANGES, JaggedBlock.SMOOTHLY).option(JaggedBlock.ROUNDED, true).input("amplitude", 0.14f).input("bends", 5f).input("octaves", 2).input("rate", 3f);
        var form = times(times(along, along), sum(0.15f, times(smoothstep(0f, 0.12f, minus(1f, along)), 0.85f))).called("Thick where it goes");
        for (int i = 0; i < 2; i++) {
            var output = shaded(ribbon(water, shades(strands(i == 0 ? 0.45f : 0.8f, i == 0 ? 0.9f : 1.6f, -0.9f - i * 0.5f), DEEP, GRAY, PALE, WHITE), COVERS), 1).called(i == 0 ? "strands" : "finer strands");
            large(output, sum(0.07f, times(form, i == 0 ? 0.62f : 0.46f)));
            data(output, lerp(0.75f, -0.1f, smoothstep(0f, 0.7f, along)), 0f);
        }
        var torn = answer("torn off the stream", 128).inherit("position", "direction");
        put(water.trigger(TriggerBlock.OVER_TIME, torn).input("rate", 9f), VFXBlock.ONLY_WHEN, isLess(0.86f, along));
        change(torn.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("direction"), 1.2f), random(new Vector3f(-0.7f), new Vector3f(0.7f)))));
        lives(torn, 0.15f, 0.35f);
        shaded(torn(torn, shades(oneOf(picture("water_shreds"), 4, 1), GRAY, PALE, WHITE), random(0.15f, 0.35f), random(0.25f, 0.6f), 0.6f, 0.4f), 1);
        var drops = answer("drops of the stream", 512).inherit("position", "direction");
        put(water.trigger(TriggerBlock.OVER_TIME, drops).input("rate", 8f), VFXBlock.ONLY_WHEN, isLess(0.4f, along));
        change(drops.starter(), SetAttributeBlock.Position.class, Composition.ADD, random(new Vector3f(-0.13f), new Vector3f(0.13f)));
        flies(drops, sum(times(get("direction"), random(0.5f, 2.6f)), random(new Vector3f(-0.6f), new Vector3f(0.6f))));
        fineDrops(drops, 0.25f, 0.6f, 0.05f, 7);

        var where = new Vector3f(1.05f, GROUND, 1.15f);
        splash("splash of the stream", where, FALLS - 0.02f, 18, 0.45f, 0.75f);
        puddle("ring of the stream", where, FALLS, 0.75f, 0.9f, 1.6f);
    }

    private void dash() {
        sweep("dash", through(-0.1f, 2.5f, -0.5f, 0.45f, 2.55f, -0.4f, 1, 2.05f, -0.1f, 1.3f, 1.4f, 0.4f, 0.9f, 0.85f, 1, 0, 0.65f, 1.4f, -1.2f, 0.6f, 1.5f, -2.5f, 0.75f, 1.45f),
                DASHES, 0.35f, 0.12f, 0.35f, 5.6f, 0.62f, 1, new Vector3f(0, 0.75f, 0.7f));
        star("first", FIRST, DASHES + 0.2f, 0.4f, 3, flash()).tells(TriggerBlock.BIRTH, "OnFirst", shakes(1, 0.3f, 24), sounds("entity.player.attack.sweep", 1.2f, 0.9f, 1.1f), sounds("item.trident.riptide_1", 0.8f, 1.1f, 1.3f));
        sweep("wide cut", through(-2.3f, 2.5f, 0, -3.1f, 2.1f, 0.4f, -3.3f, 1.5f, 0.9f, -2.8f, 0.95f, 1.5f, -1.8f, 0.65f, 1.9f, -0.6f, 0.6f, 2, 0.6f, 0.75f, 1.8f, 1.4f, 1, 1.4f),
                WIDENS, 0.15f, 0.05f, 0.32f, 6.4f, 1, -1, new Vector3f(0, 0.75f, 0.7f));
        star("second", SECOND, WIDENS + 0.02f, 0.45f, 3, flash()).tells(TriggerBlock.BIRTH, "OnSecond", shakes(1.4f, 0.4f, 24), sounds("entity.player.attack.sweep", 1.2f, 0.7f, 0.9f), sounds("entity.player.splash.high_speed", 0.8f, 1.1f, 1.3f));
        mist("mist of the dash", new Vector3f(1.5f, 1.2f, 0.3f), DASHES + 0.12f, 6, 0.2f, random(new Vector3f(0.2f, 0.1f, -0.4f), new Vector3f(1.2f, 0.5f, 0.2f)), 0.5f, 0.9f, 0.3f, 0.9f);
        mist("mist of the wide cut", new Vector3f(-1, 0.5f, 1.9f), WIDENS + 0.1f, 9, 1.4f, random(new Vector3f(-0.6f, 0, 0), new Vector3f(1, 0.4f, 0.8f)), 0.7f, 1.4f, 0.22f, 1.3f);
    }

    private void leap() {
        // light in pieces around whoever hangs there
        var petals = burst("petals of light", 32, 12, HANGS);
        stands(petals, sum(place("above", ABOVE), random(new Vector3f(-0.35f), new Vector3f(0.35f))));
        turned(petals, new Vector3f(-50, -50, 0), new Vector3f(50, 50, 360));
        lives(petals, 0.2f, 0.42f);
        var petal = steely(quad(petals, picture("slash"), GLOWS));
        large(petal, random(0.8f, 1.9f));
        waxes(petal, "alpha", 0, 0, 0.15f, 0.55f, 0.5f, 0.3f, 1, 0);
        overLife(petal, "size", 0.6f, 1.15f).input("curve", slowing());
        torn(burst("water around it", 32, 16, HANGS), "above", ABOVE, 0.6f, 1.4f);
        star("above", ABOVE, HANGS + 0.2f, 0.4f, 3.6f, flash());

        sweep("leap", through(-0.9f, 6.4f, -1.4f, 0, 5.3f, -1.1f, 0.35f, 4.3f, -0.7f, 0, 3.55f, -0.3f, -0.7f, 3, 0.1f, -1.25f, 2.5f, 0.5f, -1.15f, 2.05f, 0.8f, -0.65f, 2.05f, 0.8f, -0.1f, 2.45f, 0.5f, 0.5f, 2.65f, 0.3f, 1.1f, 2.4f, 0.3f, 1.6f, 1.7f, 0.6f, 1.5f, 0.9f, 0.9f, 1.15f, 0.05f, 1.1f),
                LEAPS, 0.24f, 0.08f, 0.42f, 9.5f, 0.85f, 1, TO_THE_FRONT);
        sweep("other side of the leap", through(1, 0.05f, 1.35f, 0.1f, 0.15f, 1.5f, -0.65f, 0.5f, 1.35f, -1.1f, 1.1f, 1.1f, -1.1f, 1.75f, 0.8f, -0.75f, 2.25f, 0.6f),
                LANDS + 0.02f, 0.14f, 0.1f, 0.42f, 3.6f, 0.6f, 1, TO_THE_FRONT);
    }

    private void lands() {
        var place = sum(place("lands", LANDING), ground());
        star("strikes", new Vector3f(1.1f, 0.35f, 1.1f), LANDS - 0.02f, 0.7f, 3.2f, times(flash(), 0.6f)).tells(TriggerBlock.BIRTH, "OnLanding", shakes(3, 0.7f, 40),
                sounds("entity.generic.splash", 1.6f, 0.5f, 0.6f), sounds("entity.generic.explode", 0.6f, 1, 1.2f));
        mist("dust of the landing", sum(place, new Vector3f(0, 0.35f, 0)), LANDS, 30, 0.7f, times(unit(random(new Vector3f(-1, -0.02f, -1), new Vector3f(1, 0.2f, 1))), random(2.5f, 6f)), 1, 2, 0.75f, 1.1f);

        var spikes = burst("fountain", 64, 50, LANDS + 0.18f);
        shaped(spikes, VFXShapes.CIRCLE, "radius", 1f, "thickness", 1f);
        var off = length(get("position"));
        change(spikes.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("position"), 0.33f), UP)));
        change(spikes.starter(), "targetPosition", Composition.OVERWRITE, vec3(times(lerp(3.7f, 1.4f, off), random(0.7f, 1.1f)), 0f, 0f).called("Highest in the middle"));
        change(spikes.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(sum(times(get("position"), 0.9f), place), new Vector3f(0, -0.2f, 0)));
        lives(spikes, 0.8f, 1.05f);
        fountain(spikes, part(get("targetPosition"), "r"));
        var foot = burst("foot of the fountain", 32, 26, LANDS + 0.2f);
        shaped(foot, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.4f);
        change(foot.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(sum(times(get("position"), 0.95f), place), new Vector3f(0, 0.2f, 0)));
        flies(foot, random(new Vector3f(-0.5f, 0, -0.5f), new Vector3f(0.5f, 0.7f, 0.5f)));
        lives(foot, 0.6f, 0.95f);
        clouds(foot, 0.8f, 1.5f, 0.9f, GRAY, 0xFFB4B0AD, 0xFFDAD6D3, WHITE);

        splash("burst", place, LANDS + 0.17f, 60, 1.4f, 1);
        puddle("wide ring", place, LANDS + 0.2f, 2.4f, 3, ENDS - LANDS - 0.2f);
        mist("mist of the fountain", sum(place, new Vector3f(0.1f, 1.1f, 0)), LANDS + 0.75f, 26, 1.1f, random(new Vector3f(-0.2f, 0.2f, -0.8f), new Vector3f(1.6f, 1.3f, 0)), 1.2f, 2.6f, 0.2f, 1.5f);
        var falls = burst("spray of the fountain", 64, 30, LANDS + 0.75f);
        shaped(falls, VFXShapes.SPHERE, "radius", 1.1f);
        change(falls.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(sum(times(get("position"), vec3(1f, 1.2f, 1f)), place), new Vector3f(0, 1, 0)));
        flies(falls, random(new Vector3f(-0.6f, -1.4f, -0.6f), new Vector3f(1, 0.6f, 0.4f)));
        lives(falls, 0.45f, 0.95f);
        clouds(falls, 0.8f, 1.6f, 0.38f, 0xFF5C5A58, GRAY, PALE, WHITE);
    }

    /** White spikes of spray that shoot up, stand and come apart. */
    private void fountain(VFXSystemBuilder spikes, Value tall) {
        var material = dissolves(shades(soft(oneOf(picture("spray_jets"), 4, 1), 0.35f), 0xFF6E6A66, 0xFFA8A3A0, 0xFFD6D2CE, 0xFFF4F1EE), "noise_value", 1, 1);
        material.dissolve.softness = 0.4f;
        var output = shaded(quad(spikes, material, BURNS), 1);
        faces(output, OrientBlock.DIRECTION);
        var up = lerp(0.15f, 1f, easedOut(smoothstep(0f, 0.36f, get("age")))).called("Shoots up");
        large(output, 1f);
        scaled(output, vec3(random(0.7f, 1.2f), times(tall, up), 1f));
        change(output, SetAttributeBlock.Position.class, Composition.ADD, sum(times(get("direction"), times(times(tall, up), 0.5f)), times(UP, times(times(lived(), lived()), -0.5f))));
        data(output, lerp(-0.45f, 1.02f, smoothstep(0.66f, 1f, lived())), 0f);
    }
}
