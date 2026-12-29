package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.math.vector.CrossNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.IVFXReaction;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ComeToRestBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.Contact;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShadeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshInfoNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NoiseNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import org.joml.Vector3f;

/** A great sword that is charged and cuts, is set on fire for good, and spills ink with every blow after that. Whoever was hit leaves as sparks. */
final class GreatSwordPreset extends SpellPreset {
    private static final String SHOULDER = "shoulder", TARGET = "target", BODY = "body", GOLD = "gold", FIRE = "fire", RED = "red", INK = "ink";
    private static final float MEETS = 1, HEATS = 1.2f, RISES = 4.55f, STAMPS = 5.25f, THRUSTS = 6.6f, LAST = 9.3f, ENDS = 13.5f;
    /** Blocks from the shoulder to the hand, and from there to the tip. */
    private static final float ARM = 0.55f, REACH = 2.3f, FAR = ARM + REACH;

    private static final HDRColor GOLDEN = new HDRColor(1, 0.68f, 0.24f, 1, 1.7f), FIERY = new HDRColor(1, 0.36f, 0.1f, 1, 2), CRIMSON = new HDRColor(1, 0.2f, 0.06f, 1, 1.8f),
            INKY = new HDRColor(1, 1, 1, 1, 1);

    /** Degrees: 0 is towards the target, 90 straight up, 180 back. {@code tilt} is how far the plane of it leans away from upright. */
    private record Swing(String name, float at, float takes, float from, float to, float tilt) {
    }

    private static final Swing FIRST = new Swing("first cut", 2.45f, 0.13f, 212, -27, -16), SECOND = new Swing("second cut", 3.15f, 0.12f, -27, 128, 22),
            THIRD = new Swing("third cut", 3.95f, 0.1f, 128, -27, 0), FOURTH = new Swing("fourth cut", 7.55f, 0.12f, 208, -27, -30),
            FIFTH = new Swing("fifth cut", 8.15f, 0.12f, -27, 205, 24), FINAL = new Swing("last cut", LAST, 0.1f, 150, 4, 0);
    /** From 205 on: when it begins, how long it takes, and where it goes. */
    private static final float[][] PITCH = {{2.1f, 0.3f, FIRST.from}, cut(FIRST), cut(SECOND), cut(THIRD), {RISES, 0.4f, 92}, {6.1f, 0.35f, -2}, {7.05f, 0.35f, FOURTH.from}, cut(FOURTH), cut(FIFTH),
            {8.8f, 0.35f, FINAL.from}, cut(FINAL), {10.1f, 0.45f, 96}, {12, 0.5f, 208}};
    private static final float[][] TILT = {{2.75f, 0.35f, SECOND.tilt}, {3.45f, 0.35f, THIRD.tilt}, {7.05f, 0.35f, FOURTH.tilt}, {7.75f, 0.35f, FIFTH.tilt}, {8.6f, 0.4f, FINAL.tilt}};

    private final VFXSystemBuilder petals, sparks, smoke, chips, splashes, drops, stains;

    private GreatSwordPreset(VFXGraph graph) {
        super(graph);
        petals = answer("petals of fire", 192).inherit("position", "color", "size");
        sparks = answer("sparks", 512).inherit("position", "color", "size");
        smoke = answer("smoke", 96).inherit("position", "size");
        chips = answer("chips", 192).inherit("position", "direction");
        splashes = answer("ink", 96).inherit("position", "direction");
        drops = answer("drops of ink", 384).inherit("position", "direction");
        stains = answer("stains", 48).inherit("position", "direction");
    }

    static void build(VFXGraph graph) {
        var preset = new GreatSwordPreset(graph);
        preset.gathers();
        preset.sword();
        preset.cuts();
        preset.stamp();
        preset.spills();
        preset.burns();
        preset.looks();
        graph.arrange();
    }

    private static float[] cut(Swing swing) {
        return new float[]{swing.at, swing.takes, swing.to};
    }

    // ---- how the sword moves -----------------------------------------------------------------

    /** In the time of the effect from one to the next: when it sets out, how long it takes, and where to. */
    private Value moves(float from, float[]... to) {
        Value at = null;
        var now = effectTime();
        for (var each : to) at = lerp(at == null ? from : at, each[2], smoothstep(each[0], each[0] + each[1], now));
        return at;
    }

    private Value shoulder() {
        return place(SHOULDER, new Vector3f(0, 0.85f, 0.35f));
    }

    private Value target() {
        return place(TARGET, new Vector3f(-3.2f, 0.45f, 0));
    }

    private Value forward() {
        return unit(times(minus(target(), shoulder()), vec3(1f, 0f, 1f))).called("Towards the target");
    }

    private Value radians(Object degrees) {
        return times(degrees, Mth.DEG_TO_RAD);
    }

    /** Where it points, see {@link Swing}. */
    private Value way(Object pitch, Object tilt) {
        var forward = forward();
        var side = vec3(minus(0f, part(forward, "b")), 0f, part(forward, "r"));
        var up = sum(times(UP, cosine(radians(tilt))), times(side, sine(radians(tilt))));
        return sum(times(forward, cosine(radians(pitch))), times(up, sine(radians(pitch))));
    }

    private Value onGround(Value place, float above) {
        return sum(times(place, vec3(1f, 0f, 1f)), vec3(0f, GROUND + above, 0f)).called("On the ground");
    }

    // ---- the blows ---------------------------------------------------------------------------

    /** Light for a moment, with fire, sparks and smoke out of it. Its size is how strong it is. */
    private VFXSystemBuilder hit(String name, Object place, float at, float strong, String color, HDRColor initial, Object thrown, IVFXReaction... reactions) {
        var hit = burst(name, 1, 1, at);
        lives(hit, 0.42f);
        stands(hit, place);
        large(hit.starter(), strong);
        change(hit.starter(), "direction", Composition.OVERWRITE, thrown);
        tint(hit.starter(), color, initial);
        hit.trigger(TriggerBlock.BIRTH, petals).input("count", Math.round(6 + strong * 5));
        hit.trigger(TriggerBlock.BIRTH, sparks).input("count", Math.round(14 + strong * 16));
        hit.trigger(TriggerBlock.BIRTH, smoke).input("count", Math.round(3 + strong * 2));
        for (var look : new String[]{"light:glow", "light:burst", "light:star", "light:lens_streak"}) {
            var output = quad(hit, look, GLOWS);
            var larger = look.endsWith("glow") ? 2.6f : look.endsWith("burst") ? 1.5f : look.endsWith("star") ? 1 : 3.4f;
            large(output, times(get("size"), larger));
            waxes(output, "size", 0, 0.6f, 0.15f, 1, 1, look.endsWith("streak") ? 0.7f : 0.45f);
            waxes(output, "alpha", 0, 1, 0.25f, look.endsWith("glow") ? 0.6f : 0.8f, 1, 0);
        }
        light(hit, times(get("size"), 4.5f), times(minus(1f, lived()), 14f));
        hit.tells(TriggerBlock.BIRTH, "On" + Character.toUpperCase(name.charAt(0)) + name.substring(1).replace(" ", ""), reactions);
        return hit;
    }

    private static IVFXReaction blurs(float strong, float seconds) {
        return with(flares("radial_blur", seconds, 64, 0, 1, 0.4f, 0.7f, 1, 0), "Strength", 0, strong, 1, 0.01f);
    }

    private static IVFXReaction parts(float amount, float seconds) {
        return with(flares("rgb_shift", seconds, 64, 0, 1, 1, 0), "Amount", 0, amount, 1, 0.0003f);
    }

    /** What the edge of the sword leaves in the air. */
    private void sweep(Swing swing, String color, HDRColor initial) {
        var arc = graph.system().named("arc of the " + swing.name).strips(1, 64).world();
        arc.spawn(SpawnBurstBlock.class).input("count", 1).input("time", swing.at);
        lives(arc, swing.takes + 0.55f);
        var along = value(OnStripNode.class, "along");
        var head = smoothstep(0f, swing.takes, get("age"));
        var wide = 1.7f;
        change(arc.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE,
                sum(shoulder(), times(way(lerp(swing.from, swing.to, times(head, along)), swing.tilt), FAR + 0.06f - wide / 2)));
        // the oldest of it goes first
        var gone = smoothstep(0f, 1f, minus(times(minus(get("age"), swing.takes), 1 / 0.55f), times(along, 0.35f))).called("Gone");
        var there = times(smoothstep(0f, 0.55f, along), minus(1f, times(gone, 1.4f)));
        for (int i = 0; i < 3; i++) {
            var material = i == 0 ? bent() : lines(i == 1 ? 1.3f : 0.9f, i == 1 ? 0.3f : 0);
            var blend = i == 2 ? GLOWS : COVERS;
            if (i == 1) ramp(material, 0x00100505, 0x90200A06, 0xD0281008, 0xE0401A0C);
            var output = arc.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(drawn(material, blend), blend)
                    .option(RibbonOutputContext.TEXTURE, RibbonOutputContext.BY_COORDINATE).option(RibbonOutputContext.FACING, RibbonOutputContext.AXIS)
                    .called(i == 0 ? "bent air" : i == 1 ? "dark" : "hot");
            put(output, "axis", swing.to > swing.from ? cross(way(90f, swing.tilt), forward()) : cross(forward(), way(90f, swing.tilt)));
            large(output, wide);
            if (i == 2) {
                tint(output, color, initial);
                brighten(output, times(sum(0.6f, times(smoothstep(0.55f, 1f, along), 1.6f)), minus(1f, smoothstep(0.1f, 0.6f, times(gone, 1.4f)))));
            }
            change(output, "alpha", Composition.MULTIPLY, there);
        }
    }

    private static KilaMaterial lines(float along, float on) {
        var material = picture("trail_blade");
        material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.CLAMP);
        material.main.texture.tiling(along, 1);
        material.main.texture.offset.set(on, 0);
        return material;
    }

    private static KilaMaterial bent() {
        var material = lines(1, 0);
        material.screenDistortion.setEnable(true);
        material.screenDistortion.strength.value = 0.03f;
        return material;
    }

    /** Cracks whose edges are not lit by anything. */
    private static KilaMaterial dark(KilaMaterial material) {
        return ramp(material, 0xFF040303, 0xFF4A4542);
    }

    private Value cross(Object a, Object b) {
        return value(CrossNode.class, "out", "a", a, "b", b);
    }

    private void cuts() {
        sweep(FIRST, FIRE, FIERY);
        sweep(SECOND, FIRE, FIERY);
        sweep(THIRD, FIRE, FIERY);
        sweep(FOURTH, RED, CRIMSON);
        sweep(FIFTH, RED, CRIMSON);
        sweep(FINAL, RED, CRIMSON);

        hit("first hit", target(), FIRST.at + 0.09f, 1.5f, FIRE, FIERY, forward(), shakes(1.2f, 0.3f, 32), parts(0.003f, 0.25f), sounds("entity.player.attack.sweep", 1.4f, 0.5f, 0.6f),
                sounds("entity.blaze.shoot", 0.7f, 0.7f, 0.8f));
        hit("second hit", sum(target(), new Vector3f(0.5f, 0.3f, 0)), SECOND.at + 0.05f, 1.7f, FIRE, FIERY, forward(), shakes(1.4f, 0.3f, 32), parts(0.003f, 0.25f),
                sounds("entity.player.attack.sweep", 1.4f, 0.6f, 0.7f), sounds("entity.blaze.shoot", 0.7f, 0.9f, 1));
        hit("third hit", target(), THIRD.at + 0.06f, 3, FIRE, FIERY, forward(), shakes(4, 0.7f, 48), blurs(0.18f, 0.35f), parts(0.007f, 0.4f), sounds("entity.generic.explode", 1, 0.7f, 0.8f),
                sounds("entity.player.attack.crit", 1.6f, 0.5f, 0.6f));
        gash("first gash", FIRST);
        gash("second gash", THIRD);
    }

    /** Where the tip goes into the ground. */
    private void gash(String name, Swing swing) {
        var gash = burst(name, 1, 1, swing.at + swing.takes * 0.9f);
        lives(gash, 4.5f);
        stands(gash, onGround(sum(shoulder(), times(way(-8f, swing.tilt), FAR * 0.86f)), 0));
        change(gash.starter(), "direction", Composition.OVERWRITE, forward());
        gash.trigger(TriggerBlock.BIRTH, chips).input("count", 42);
        for (int i = 0; i < 2; i++) {
            var output = painted(gash, i == 0 ? dark(picture("cracks")) : picture("cracks"), i == 0 ? COVERS : GLOWS, 0.9f, 2.6f).called(i == 0 ? "torn ground" : "still hot");
            aims(output, get("direction"));
            scaled(output, new Vector3f(0.42f, 0.7f, 1));
            if (i == 0) {
                change(output, "alpha", Composition.MULTIPLY, comesAndGoes(0.04f, 1.2f));
            } else {
                tint(output, FIRE, FIERY);
                change(output, "alpha", Composition.MULTIPLY, minus(1f, smoothstep(0.1f, 2.2f, get("age"))));
            }
        }
    }

    // ---- before the first cut ----------------------------------------------------------------

    /** Lights come flying from all around and meet over the other hand. */
    private void gathers() {
        var lights = graph.system().named("lights that gather").strips(5, 22).world();
        lights.spawn(SpawnBurstBlock.class).input("count", 5);
        lives(lights, MEETS + 0.35f);
        var number = value(OnStripNode.class, "strip");
        var arrives = sum(MEETS - 0.45f, times(number, 0.1f)).called("Arrives");
        var along = value(OnStripNode.class, "along");
        var time = over(minus(effectTime(), minus(arrives, 0.75f)), 0.75f);
        var gone = most(0f, least(1f, minus(time, times(minus(1f, along), 0.42f)))).called("How far on its way");
        var left = minus(1f, times(gone, sum(0.35f, times(gone, 0.65f)))).called("What is left of it");
        var turn = sum(times(number, 2.45f), times(left, 1.9f));
        var above = place("gathers", new Vector3f(0.05f, 1.75f, -0.35f));
        var off = vec3(times(cosine(turn), times(left, 4.6f)), times(left, sum(-0.8f, times(rest(times(number, 0.37f), 1f), 3.4f))), times(sine(turn), times(left, 3.4f)));
        change(lights.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(above, off));
        var there = times(smoothstep(0f, 0.12f, time), minus(1f, smoothstep(MEETS, MEETS + 0.2f, effectTime())));

        var tail = lights.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(drawn(picture("trail_streaks"), GLOWS), GLOWS).called("tail");
        large(tail, sum(0.06f, times(along, 0.3f)));
        tint(tail, GOLD, GOLDEN);
        brighten(tail, times(1f, 1.6f));
        change(tail, "alpha", Composition.MULTIPLY, times(along, there));
        for (var look : new String[]{"light:star", "light:glow"}) {
            var star = quad(lights, look, GLOWS);
            large(star, either(isLess(0.99f, along), look.endsWith("star") ? 1.15f : 1.7f, 0f));
            tint(star, GOLD, GOLDEN);
            change(star, "alpha", Composition.MULTIPLY, times(there, look.endsWith("star") ? 1 : 0.35f));
        }

        var embers = answer("embers of the lights", 512).inherit("position");
        put(lights.trigger(TriggerBlock.OVER_TIME, embers).input("rate", 9), VFXBlock.ONLY_WHEN, both(isLess(0.05f, gone), isLess(gone, 0.95f)));
        change(embers.starter(), SetAttributeBlock.Velocity.class, Composition.OVERWRITE, random(new Vector3f(-0.5f, -0.6f, -0.5f), new Vector3f(0.5f, 0.4f, 0.5f)));
        lives(embers, 0.3f, 1);
        tint(twinkles(embers, 0.025f, 0.09f), FIRE, FIERY);

        hit("lights meet", above, MEETS, 3.4f, GOLD, GOLDEN, UP, shakes(1.6f, 0.4f, 32), blurs(0.16f, 0.4f), sounds("block.beacon.power_select", 1.2f, 1.1f, 1.2f), sounds("entity.blaze.shoot", 1, 0.5f, 0.6f));
    }

    // ---- the sword ---------------------------------------------------------------------------

    private void sword() {
        var sword = burst("great sword", 1, 1, 0);
        lives(sword, ENDS);
        var lunges = moves(0, new float[]{THRUSTS, 0.07f, 1.5f}, new float[]{THRUSTS + 0.45f, 0.35f, 0}).called("Lunges");
        change(sword.updater(), "direction", Composition.OVERWRITE, way(moves(205, PITCH).called("Pitch"), moves(FIRST.tilt, TILT).called("Tilt")));
        change(sword.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(sum(shoulder(), times(forward(), lunges)), times(get("direction"), ARM)));

        var steel = lit(0.55f, 0.35f);
        steel.main.texture.texture = MaterialLibrary.texture("strokes");
        steel.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        steel.main.texture.tiling(1, 1.6f);
        steel.main.texture.rotation = 90;
        ramp(steel, 0xFF16161A, 0xFF24252B, 0xFF34363E, 0xFF5A5E68);
        steel.fresnel.setEnable(true);
        steel.fresnel.power = 3;
        steel.fresnel.color = new HDRColor(0.5f, 0.55f, 0.65f, 1, 0.5f);
        var body = bladed(mesh(sword, "vfx/great_sword", steel, SOLID).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).called("steel"));
        waxes(body, "size", 0, 1, 0.97f, 1, 1, 0);

        // fire runs from the guard to the tip, and later all of it glows
        var embered = times(during(HEATS, 0.9f, STAMPS, 0.4f), 1.15f);
        var red = during(STAMPS, 0.35f, LAST + 0.9f, 1.8f).called("Red-hot");
        for (int i = 0; i < 2; i++) {
            var material = i == 0 ? surface("noise_cracks", 0.55f, 2.6f) : surface("noise_value", 0.7f, 0.9f);
            material.doubleSided = false;
            dissolves(material, "noise_value", 1.3f, 2.5f);
            material.dissolve.direction = KilaDissolve.Direction.V;
            material.dissolve.directionInvert = true;
            material.dissolve.directionWeight = 0.75f;
            material.dissolve.softness = 0.15f;
            if (i == 1) {
                material.main.texture.colorMode = KilaTexture.ColorMode.RGBA;
                ramp(material, 0xFFC41C08, 0xFFE83810, 0xFFFF5C20, 0xFFFF9448);
                material.main.texture.scroll(0, -0.12f);
                material.fresnel.setEnable(true);
                material.fresnel.power = 1.6f;
                material.fresnel.color = new HDRColor(1, 0.34f, 0.12f, 1, 1.4f);
            }
            var output = bladed(mesh(sword, "vfx/great_sword", material, GLOWS).called(i == 0 ? "veins of fire" : "red-hot"));
            data(output, minus(1.02f, times(i == 0 ? embered : red, 1.05f)), 0f);
            if (i == 0) tint(output, FIRE, FIERY);
            brighten(output, i == 0 ? sum(1.6f, times(shakingLight(), 0.8f)) : times(red, 0.8f));
        }
        light(sword, 5f, times(sum(times(embered, 0.35f), red), 7f)).block(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.3f, 0.12f, 1, 1));

        var embers = answer("embers of the sword", 1024).inherit("position", "direction");
        var rate = sum(times(during(HEATS, 0.6f, THIRD.at, 0.8f), 55f), times(during(STAMPS, 0.1f, LAST, 1.6f), 170f)).called("Embers per second");
        put(sword.trigger(TriggerBlock.OVER_TIME, embers), "rate", rate);
        change(embers.starter(), SetAttributeBlock.Position.class, Composition.ADD, sum(times(get("direction"), random(0.35f, REACH)), random(new Vector3f(-0.14f), new Vector3f(0.14f))));
        flies(embers, random(new Vector3f(-0.5f, 0.1f, -0.5f), new Vector3f(0.5f, 1.5f, 0.5f)));
        lives(embers, 0.3f, 1.1f);
        var glow = twinkles(embers, 0.025f, 0.1f);
        glow.block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "color").option(Composition.OPTION, Composition.MULTIPLY)
                .input("gradient", gradient(0xFFFFE0A0, 0xFFFF8030, 0xFFE02008, 0xFF600400));
        brighten(glow, times(1f, 2.2f));
    }

    private Value shakingLight() {
        return sine(times(effectTime(), 17f));
    }

    private VFXSystemBuilder.Context bladed(VFXSystemBuilder.Context output) {
        with(output.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", get("direction"), "up", cross(forward(), UP));
        large(output, REACH);
        return output;
    }

    // ---- set on fire -------------------------------------------------------------------------

    private void stamp() {
        var place = onGround(shoulder(), 0);
        hit("stamp", sum(shoulder(), new Vector3f(0, 0.1f, 0)), STAMPS, 2.6f, GOLD, GOLDEN, UP, shakes(4.5f, 0.9f, 48), blurs(0.2f, 0.5f), sounds("entity.generic.explode", 1.2f, 0.5f, 0.6f), sounds("item.firecharge.use", 1.4f, 0.5f, 0.6f),
                with(flares("edge_glow", 1.9f, 24, 0, 0, 0.08f, 0.6f, 0.55f, 0.45f, 1, 0), "Reach", 0, 0.7f, 0.2f, 0.45f, 1, 0.2f));

        var ground = burst("fire along the ground", 96, 54, STAMPS);
        shaped(ground, VFXShapes.CIRCLE, "radius", 1f);
        change(ground.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("position"), vec3(1f, 0f, 1f)), times(UP, random(0.02f, 0.22f)))));
        stands(ground, sum(times(get("direction"), random(0.2f, 0.9f)), sum(place, new Vector3f(0, 0.06f, 0))));
        lives(ground, 0.2f, 0.55f);
        tint(ray(ground, random(0.3f, 0.8f), random(1.2f, 3.6f).called("Long"), false), GOLD, GOLDEN);

        var broken = burst("burning cracks", 1, 1, STAMPS);
        lives(broken, ENDS - STAMPS);
        stands(broken, place);
        broken.trigger(TriggerBlock.BIRTH, chips).input("count", 46);
        change(broken.starter(), "direction", Composition.OVERWRITE, new Vector3f(0, 0, 0));
        turned(broken, new Vector3f(), new Vector3f(0, 360, 0));
        for (int i = 0; i < 3; i++) {
            var material = i == 0 ? picture("cracks") : dissolves(picture(i == 1 ? "cracks_web" : "glow_soft"), "noise_value", 2, 2);
            if (i == 0) dark(material);
            var output = painted(broken, material, i == 0 ? COVERS : GLOWS, 0.9f, i == 0 ? 3.2f : i == 1 ? 2.1f : 2.6f).called(i == 0 ? "cracks" : i == 1 ? "embers in them" : "glow");
            if (i > 0) tint(output, RED, CRIMSON);
            if (i > 0) data(output, i == 1 ? lerp(0.05f, 0.75f, smoothstep(0.5f, 5, get("age"))) : value(NoiseNode.class, "value", "position", vec3(0f, times(get("age"), 1.7f), 0f)), 0f);
            change(output, "alpha", Composition.MULTIPLY, i == 0 ? comesAndGoes(0.05f, 1) : times(minus(1f, smoothstep(2, 6, get("age"))), i == 1 ? 1 : 0.4f));
        }
    }

    // ---- ink ---------------------------------------------------------------------------------

    private void spills() {
        var lance = burst("lance of light", 1, 1, THRUSTS + 0.03f);
        lives(lance, 0.3f);
        stands(lance, sum(target(), times(forward(), -0.6f)));
        change(lance.starter(), "direction", Composition.OVERWRITE, forward());
        var beam = quad(lance, picture("spark_streak"), GLOWS);
        faces(beam, OrientBlock.DIRECTION);
        large(beam, 1f);
        scaled(beam, vec3(times(minus(1f, lived()), 0.6f), lerp(7f, 10f, lived()), 1f));
        tint(beam, RED, CRIMSON);
        brighten(beam, times(1f, 2f));

        ink(hit("thrust", target(), THRUSTS + 0.05f, 2.1f, FIRE, FIERY, forward(), shakes(2.4f, 0.4f, 40), parts(0.005f, 0.3f), sounds("entity.player.attack.crit", 1.6f, 0.6f, 0.7f),
                sounds("entity.warden.attack_impact", 1.2f, 0.9f, 1)), 14);
        ink(hit("fourth hit", target(), FOURTH.at + 0.09f, 1.9f, RED, CRIMSON, unit(sum(way(0f, 0f), way(-90f, -75f))), shakes(1.8f, 0.35f, 40), parts(0.004f, 0.3f), sounds("entity.player.attack.sweep", 1.4f, 0.4f, 0.5f),
                sounds("entity.warden.attack_impact", 1, 1, 1.1f)), 11);
        ink(hit("fifth hit", sum(target(), new Vector3f(0.4f, 0.2f, 0)), FIFTH.at + 0.05f, 1.9f, RED, CRIMSON, unit(sum(times(forward(), -0.35f), way(90f, 80f))), shakes(1.8f, 0.35f, 40), parts(0.004f, 0.3f),
                sounds("entity.player.attack.sweep", 1.4f, 0.5f, 0.6f), sounds("entity.warden.attack_impact", 1, 1.1f, 1.2f)), 11);
        ink(hit("last hit", target(), LAST + 0.08f, 2.8f, RED, CRIMSON, forward(), shakes(5, 0.9f, 48), blurs(0.16f, 0.4f), parts(0.008f, 0.5f), sounds("entity.generic.explode", 1.2f, 0.6f, 0.7f),
                sounds("entity.warden.sonic_boom", 0.7f, 1.3f, 1.4f)), 12);
    }

    private void ink(VFXSystemBuilder hit, int count) {
        hit.trigger(TriggerBlock.BIRTH, splashes).input("count", count);
        hit.trigger(TriggerBlock.BIRTH, drops).input("count", count * 5);
        hit.trigger(TriggerBlock.BIRTH, stains).input("count", Math.round(count * 0.6f));
    }

    private static KilaMaterial wet(KilaMaterial material) {
        return ramp(material, 0xFF040001, 0xFF0C0102, 0xFF1C0306, 0xFF4A0A10, 0xFFC8504A);
    }

    private void splashes() {
        lives(splashes, 0.45f, 1);
        change(splashes.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("direction"), random(0f, 1.1f)), random(new Vector3f(-0.75f, -0.35f, -0.75f), new Vector3f(0.75f, 0.95f, 0.75f)))));
        change(splashes.starter(), SetAttributeBlock.Position.class, Composition.ADD, times(get("direction"), 0.12f));
        change(splashes.starter(), "targetPosition", Composition.OVERWRITE, vec3(random(0.9f, 1.7f), random(1.4f, 3f), 0f));
        var wide = part(get("targetPosition"), "r");
        var long_ = times(part(get("targetPosition"), "g"), lerp(0.35f, 1f, minus(1f, times(minus(1f, lived()), times(minus(1f, lived()), minus(1f, lived()))))));
        for (int i = 0; i < 2; i++) {
            var material = dissolves(oneOf(picture("ink_splash"), 4, 1), "noise_value", 1.2f, 1.2f);
            if (i == 0) wet(material);
            var output = quad(splashes, material, i == 0 ? COVERS : GLOWS).called(i == 0 ? "ink" : "hot rim");
            faces(output, OrientBlock.DIRECTION);
            large(output, 1f);
            scaled(output, vec3(wide, long_, 1f));
            change(output, SetAttributeBlock.Position.class, Composition.ADD, times(get("direction"), times(long_, 0.5f)));
            data(output, times(smoothstep(0.35f, 1f, lived()), 1.05f), 0f);
            if (i == 1) {
                tint(output, RED, CRIMSON);
                brighten(output, times(minus(1f, smoothstep(0f, 0.55f, lived())), 1.3f));
            } else {
                tint(output, INK, INKY);
            }
        }
    }

    private void drops() {
        lives(drops, 0.5f, 1);
        flies(drops, sum(times(get("direction"), random(0.5f, 5f)), random(new Vector3f(-2.6f, -0.4f, -2.6f), new Vector3f(2.6f, 3.8f, 2.6f))));
        mostly(drops.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, 0.05f, 0.16f);
        drops.update(GravityBlock.class);
        drops.update(DragBlock.class).input("drag", 0.6f);
        var output = quad(drops, wet(picture("drop")), COVERS).called("drops");
        faces(output, OrientBlock.VELOCITY);
        tint(output, INK, INKY);
        waxes(output, "size", 0, 1, 0.7f, 1, 1, 0);
    }

    /** What lies on the ground in the end, all of it thrown one way. */
    private void stains() {
        put(stains.start(SetAttributeBlock.Lifetime.class), "value", minus(ENDS - 0.2f, effectTime()));
        var way = unit(times(get("direction"), vec3(1f, 0f, 1f))).called("The way it was thrown");
        var far = times(random(-0.15f, 1f), random(1, 4.6f));
        change(stains.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE,
                onGround(sum(get("position"), sum(times(way, far), times(cross(way, UP), random(-1.1f, 1.1f)))), 0));
        change(stains.starter(), "direction", Composition.OVERWRITE, unit(sum(way, random(new Vector3f(-0.45f, 0, -0.45f), new Vector3f(0.45f, 0, 0.45f)))));
        mostly(stains.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, 1.6f, 4.2f);
        change(own(stains.starter()), times(far, 0.07f));
        var since = minus(get("age"), get("delay", "Float"));
        var left = minus(1f, smoothstep(ENDS - 1.6f, ENDS - 0.3f, effectTime()));
        for (int i = 0; i < 2; i++) {
            var material = oneOf(picture("ink_spill"), 2, 2);
            if (i == 0) {
                wet(material);
            } else {
                ramp(material, 0xFFFFFFFF, 0xFFFFFFFF);
                dissolves(material, "noise_wisps", 2.2f, 2.2f);
            }
            var output = painted(stains, material, i == 0 ? COVERS : GLOWS, 0.8f, times(get("size"), lerp(0.55f, 1f, smoothstep(0f, 0.18f, since)))).called(i == 0 ? "ink" : "embers in it");
            aims(output, cross(get("direction"), UP));
            if (i == 0) {
                tint(output, INK, INKY);
                change(output, "alpha", Composition.MULTIPLY, times(smoothstep(0f, 0.05f, since), left));
            } else {
                data(output, lerp(0.66f, 0.99f, smoothstep(0.1f, 3.4f, since)), 0.06f);
                tint(output, FIRE, FIERY);
                tint(set(output.block(SetAttributeBlock.Any.class), "customData1", Composition.OVERWRITE), "value", RED, CRIMSON);
                change(output, "alpha", Composition.MULTIPLY, times(smoothstep(0f, 0.05f, since), minus(1f, smoothstep(2.4f, 3.6f, since))));
                output.look(look -> look.setOrderInLayer(0));
            }
        }

        var embers = answer("embers of the ink", 256).inherit("position");
        put(stains.trigger(TriggerBlock.OVER_TIME, embers), "rate", times(minus(1f, smoothstep(0.6f, 2.4f, since)), 7f));
        change(embers.starter(), SetAttributeBlock.Position.class, Composition.ADD, random(new Vector3f(-0.8f, 0, -0.8f), new Vector3f(0.8f, 0.1f, 0.8f)));
        flies(embers, random(new Vector3f(-0.2f, 0.2f, -0.2f), new Vector3f(0.2f, 1, 0.2f)));
        lives(embers, 0.5f, 1.4f);
        tint(twinkles(embers, 0.02f, 0.07f), FIRE, FIERY);
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Context context) {
        return custom(context.block(SetAttributeBlock.Any.class), "delay", "Float");
    }

    private void change(VFXSystemBuilder.Node block, Value value) {
        put(block, "value", value);
    }

    // ---- the end of the target -----------------------------------------------------------------

    /** Every texel of whoever it is glows sooner or later, and flies away as a spark. */
    private void burns() {
        var whom = new EntityModelSource(EntityModelSource.Whose.Living, 8, EntityType.ZOMBIE).setHides(true).setHidesAfter(LAST + 0.1f);
        var body = graph.system().named("body").capacity(12_288).world();
        var texels = graph.node(MeshInfoNode.class);
        graph.expose(BODY, VFXTypes.MESH, new MeshValue(whom), texels.model(), "mesh");
        with(body.spawn(SpawnBurstBlock.class), "count", new Value(texels, "texels"), "time", LAST + 0.08f);
        var place = body.start(PositionMeshBlock.class).option(PositionMeshBlock.PLACE, MeshSurfaceData.TEXEL).option(Sampling.OPTION, Sampling.SEQUENCE)
                .option(PositionMeshBlock.LIE, true).option(PositionMeshBlock.COLOR, true);
        graph.read(BODY, place.model(), "mesh");
        var spots = graph.node(NoiseNode.class).input("frequency", 2.6f);
        put(spots, "position", get("position"));
        change(own(body.starter()), sum(0.7f, sum(times(smoothstep(0.2f, 0.8f, sum(0.5f, times(new Value(spots, "value"), 0.5f))), 1.7f), random(0f, 0.35f))));
        var leaves = get("delay", "Float");
        put(body.start(SetAttributeBlock.Lifetime.class), "value", sum(leaves, random(0.3f, 2)));

        var loose = isLess(leaves, get("age")).called("Has come off");
        put(body.update(TurbulenceBlock.class).input("strength", 7f).input("frequency", 0.9f), VFXBlock.ONLY_WHEN, loose);
        put(body.update(ForceBlock.class).input("force", new Vector3f(-0.4f, 3.4f, 0)), VFXBlock.ONLY_WHEN, loose);
        body.update(DragBlock.class).input("drag", 1.4f);

        var skin = body.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(new TextureMaterial(KilaTextures.WHITE), SOLID).called("skin");
        skin.block(ShadeBlock.class);
        put(change(skin, SetAttributeBlock.Color.class, Composition.BLEND, new HDRColor(0.05f, 0.02f, 0.02f, 1, 1)), "blend", times(smoothstep(0f, 0.7f, get("age")), 0.85f));
        change(skin, SetAttributeBlock.Size.class, Composition.MULTIPLY, either(loose, 0f, 1f));

        var hot = smoothstep(minus(leaves, 0.75f), leaves, get("age")).called("Glows");
        var sparks = quad(body, new TextureMaterial(KilaTextures.WHITE), GLOWS).called("sparks");
        change(sparks, SetAttributeBlock.Color.class, Composition.OVERWRITE, lerp(vec3(0.5f, 0.02f, 0.01f), vec3(3.4f, 0.8f, 0.22f), hot));
        change(sparks, "alpha", Composition.OVERWRITE, times(hot, minus(1f, smoothstep(leaves, get("lifetime"), get("age")))));
        change(sparks, SetAttributeBlock.Size.class, Composition.MULTIPLY, either(loose, lerp(0.75f, 0.3f, smoothstep(leaves, get("lifetime"), get("age"))), 1.02f));

        var glow = burst("light of the body", 1, 1, LAST + 0.1f);
        lives(glow, 3.6f);
        stands(glow, target());
        light(glow, 5f, times(comesAndGoes(0.3f, 1.6f), 9f)).block(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.25f, 0.1f, 1, 1));
        glow.tells(TriggerBlock.BIRTH, "OnBurning", sounds("block.fire.ambient", 2, 0.6f, 0.7f), sounds("entity.generic.burn", 0.8f, 0.5f, 0.6f));
    }

    // ---- what the blows throw --------------------------------------------------------------------

    private void looks() {
        change(petals.starter(), "direction", Composition.OVERWRITE, unit(random(new Vector3f(-1, -0.4f, -1), new Vector3f(1, 1, 1))));
        change(petals.starter(), "targetPosition", Composition.OVERWRITE, times(vec3(random(0.22f, 0.55f), random(0.6f, 1.5f), 0f), get("size")));
        lives(petals, 0.14f, 0.42f);
        var fire = ray(petals, part(get("targetPosition"), "r"), part(get("targetPosition"), "g"), false);
        cools(fire, 0xFFFFFFFF, 0xFFFFC890, 0xFFD06030, 0xFF401008);

        flies(sparks, times(unit(random(new Vector3f(-1, -0.3f, -1), new Vector3f(1, 1, 1))), times(sum(1f, times(get("size"), 0.4f)), random(1.2f, 5.5f))));
        sprays(sparks, 0.35f, 1.1f, 0.028f);

        change(smoke.starter(), SetAttributeBlock.Position.class, Composition.ADD, times(random(new Vector3f(-0.3f), new Vector3f(0.3f)), get("size")));
        flies(smoke, random(new Vector3f(-0.7f, 0.1f, -0.7f), new Vector3f(0.7f, 1, 0.7f)));
        change(smoke.starter(), SetAttributeBlock.Size.class, Composition.MULTIPLY, random(0.45f, 0.85f));
        lives(smoke, 0.6f, 1.7f);
        turned(smoke, new Vector3f(), new Vector3f(0, 0, 360));
        smoke.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.09f, 0.07f, 0.07f, 1, 1));
        smoke.update(DragBlock.class).input("drag", 1.6f);
        var puffs = quad(smoke, "fire:smoke_cloud", COVERS).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        overLife(puffs, "size", 0.5f, 1.2f).input("curve", slowing());
        waxes(puffs, "alpha", 0, 0, 0.12f, 0.42f, 0.45f, 0.2f, 1, 0);

        change(chips.starter(), SetAttributeBlock.Position.class, Composition.ADD, sum(times(get("direction"), random(-1.25f, 1.25f)), random(new Vector3f(-0.22f, 0.08f, -0.22f), new Vector3f(0.22f, 0.2f, 0.22f))));
        flies(chips, sum(random(new Vector3f(-1.3f, 0.6f, -1.3f), new Vector3f(1.3f, 4.6f, 1.3f)), times(get("direction"), random(-1f, 1.4f))));
        lives(chips, 3, 5.5f);
        mostly(chips.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, 0.05f, 0.2f);
        chips.start(SetAttributeBlock.Scale.class).between(new Vector3f(0.6f, 0.35f, 0.6f), new Vector3f(1.3f, 0.6f, 1.3f));
        chips.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        chips.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.16f, 0.15f, 0.15f, 1, 1), new HDRColor(0.34f, 0.32f, 0.31f, 1, 1));
        chips.update(GravityBlock.class);
        chips.update(CollideBlocksBlock.class).option(Contact.RADIUS, Contact.THIN).input("bounce", 0.3f).input("friction", 0.45f);
        chips.update(SpinBlock.class).input("min", 150f).input("max", 800f);
        chips.update(ComeToRestBlock.class);
        var stone = mesh(chips, "pebble", lit(0.35f, 0.3f), SOLID).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).called("stone");
        waxes(stone, "size", 0, 1, 0.8f, 1, 1, 0);
        var glowing = mesh(chips, "pebble", plain(), GLOWS).called("still hot");
        tint(set(glowing.block(SetAttributeBlock.Any.class), "color", Composition.OVERWRITE), "value", FIRE, FIERY);
        brighten(glowing, times(minus(1f, smoothstep(0f, random(0.5f, 1.8f), get("age"))), random(0.2f, 1f)));
        waxes(glowing, "size", 0, 1, 0.8f, 1, 1, 0);

        splashes();
        drops();
        stains();
    }

    private static KilaMaterial plain() {
        var material = picture("noise_value");
        material.main.texture.texture = KilaTextures.WHITE;
        return material;
    }
}
