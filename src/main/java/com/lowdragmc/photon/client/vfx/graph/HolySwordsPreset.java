package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ComeToRestBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.Contact;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import org.joml.Vector3f;

/** A seal lights up, a wall of light stands around it, swords rain into it and each sends a wave along the ground. At last a large one, and the ground breaks. */
final class HolySwordsPreset extends SpellPreset {
    private static final String RADIUS = "radius", GOLD = "gold", LIGHT = "light", SWORDS = "swordsPerSecond";
    private static final float LIFTS = 0.6f, OPENS = 1.95f, RAINS = 2.4f, WINGS = 4.55f, FALLS = 5.2f, HITS = 5.65f, HEALS = 9.2f;

    private static final HDRColor WARM = new HDRColor(1, 0.8f, 0.46f, 1, 1.05f), WHITE = new HDRColor(1, 0.88f, 0.62f, 1, 1.5f);

    private HolySwordsPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new HolySwordsPreset(graph);
        preset.seal();
        preset.runner();
        preset.pillar();
        preset.opening();
        preset.wall();
        preset.swords();
        preset.wings();
        preset.lastSword();
        preset.flash();
        preset.burstOfRays();
        preset.brokenGround();
        preset.flying();
        preset.lights();
        graph.arrange();
    }

    private Value radius(float times) {
        return number(RADIUS, 6, times);
    }

    private void gold(VFXSystemBuilder.Context output) {
        tint(output, GOLD, WARM);
    }

    private void bright(VFXSystemBuilder.Context output) {
        tint(output, LIGHT, WHITE);
    }

    /** The rim of what is dissolving. */
    private void edge(VFXSystemBuilder.Context output) {
        tint(set(output.block(SetAttributeBlock.Any.class), "customData1", Composition.OVERWRITE), "value", LIGHT, WHITE);
    }

    private static Vector3f ground(float above) {
        return new Vector3f(0, GROUND + above, 0);
    }

    // ---- on the ground -----------------------------------------------------------------------

    private void seal() {
        var seal = burst("seal", 1, 1, 0);
        lives(seal, FALLS + 0.3f);
        stands(seal, ground(0));
        change(seal.updater(), "angle", Composition.OVERWRITE, vec3(0f, times(effectTime(), 9f), 0f));
        var material = dissolves(picture("circle_celestial"), "noise_value", 2, 2);
        material.dissolve.direction = KilaDissolve.Direction.RADIAL;
        material.dissolve.directionInvert = true;
        material.dissolve.directionWeight = 0.8f;
        var output = painted(seal, material, GLOWS, 1.5f, radius(2));
        gold(output);
        edge(output);
        data(output, lerp(1.05f, -0.1f, smoothstep(0f, 1.1f, get("age"))), 0.12f);
        change(output, "alpha", Composition.MULTIPLY, times(lerp(0.75f, 0.3f, smoothstep(OPENS, RAINS, effectTime())), comesAndGoes(0.2f, 0.5f)));
    }

    /** A wall that stands on the ground, torn at the top: custom data 0 says how much of it is gone. */
    private static KilaMaterial torn(float around, float along, float weight) {
        var material = surface("noise_value", around, along);
        material.additive = 0.5f;
        material.backFacesFirst = true;
        material.main.texture.scroll(0.05f, -0.14f);
        ramp(material, 0x40FFD48C, 0x90FFE2AC, 0xE8FFF4D4);
        dissolves(material, "noise_value", around, 0.45f);
        material.dissolve.texture.scroll(0.03f, -0.05f);
        material.dissolve.direction = KilaDissolve.Direction.V;
        material.dissolve.directionWeight = weight;
        material.dissolve.softness = 0.04f;
        material.distortion.setEnable(true);
        material.distortion.strength.value = 0.05f;
        return material;
    }

    /** Light that runs around the rim before anything else happens. */
    private void runner() {
        var runner = burst("runner", 1, 1, 0);
        lives(runner, OPENS + 0.1f);
        stands(runner, ground(0));
        var material = torn(6, 0.3f, 0.6f);
        material.mask1.setEnable(true);
        material.mask1.texture.texture = MaterialLibrary.texture("brush_taper");
        material.mask1.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.CLAMP);
        material.mask1.texture.tiling(1, 0.3f).scroll(0.75f, 0);
        material.mask1.texture.offset.set(0, 0.35f);
        material.mask1.power = 3;
        var output = mesh(runner, "vfx/tube", material, BURNS);
        aims(output, UP);
        large(output, 1f);
        scaled(output, vec3(radius(2.12f), radius(2.12f), 1.3f));
        bright(output);
        edge(output);
        data(output, 0.6f, 0.1f);
        change(output, "alpha", Composition.MULTIPLY, comesAndGoes(0.1f, 0.4f));
    }

    private void wall() {
        var wall = burst("wall of light", 1, 1, OPENS + 0.1f);
        lives(wall, FALLS - OPENS);
        wall.tells(TriggerBlock.BIRTH, "OnOpening", shakes(1.6f, 0.7f, 48), with(flares("radial_blur", 0.45f, 64, 0, 1, 0.6f, 0.7f, 1, 0), "Strength", 0, 0.24f, 1, 0.04f),
                sounds("block.beacon.power_select", 1.2f, 0.7f, 0.8f), sounds("item.trident.return", 1.4f, 0.5f, 0.6f));
        stands(wall, ground(-0.05f));
        var gone = lerp(1.02f, 0.46f, smoothstep(0f, 0.6f, get("age")));
        for (int i = 0; i < 2; i++) {
            var output = mesh(wall, "vfx/tube", torn(i == 0 ? 3 : 2, i == 0 ? 0.35f : 0.25f, i == 0 ? 0.5f : 0.42f), BURNS).called(i == 0 ? "near" : "far");
            aims(output, UP);
            large(output, 1f);
            scaled(output, vec3(radius(i == 0 ? 1.94f : 2.06f), radius(i == 0 ? 1.94f : 2.06f), i == 0 ? 2.6f : 3.6f));
            gold(output);
            edge(output);
            data(output, sum(gone, times(smoothstep(minus(get("lifetime"), 0.6f), get("lifetime"), get("age")), 0.6f)), i == 0 ? 0.045f : 0.03f);
            change(output, "alpha", Composition.MULTIPLY, i == 0 ? 0.85f : 0.5f);
        }
    }

    // ---- rays --------------------------------------------------------------------------------

    private VFXSystemBuilder.Context rays(VFXSystemBuilder system, Object wide, Value length, boolean upright, float alpha) {
        var output = ray(system, wide, length, upright);
        bright(output);
        waxes(output, "alpha", 0, 0, 0.12f, alpha, 0.4f, alpha * 0.8f, 1, 0);
        return output;
    }

    private void pillar() {
        var pillar = flow("pillar", 128, 46, LIFTS, 1.2f);
        shaped(pillar, VFXShapes.CIRCLE, "radius", 0.75f).input("center", ground(0));
        lives(pillar, 0.35f, 0.7f);
        rays(pillar, random(0.9f, 2f), random(3f, 7f), true, 0.5f);

        var shaft = burst("shaft", 1, 1, 0.2f);
        lives(shaft, OPENS);
        stands(shaft, ground(5));
        var output = quad(shaft, "light:glow", GLOWS);
        faces(output, OrientBlock.AXIS);
        large(output, 1f);
        scaled(output, new Vector3f(4.5f, 13, 1));
        gold(output);
        change(output, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.5f, 0.5f), 0.8f));

        var motes = flow("motes", 512, 70, 0.3f, FALLS);
        shaped(motes, VFXShapes.CIRCLE, "radius", 1f).input("center", ground(0.1f));
        change(motes.starter(), SetAttributeBlock.Position.class, Composition.MULTIPLY, vec3(radius(0.95f), 1f, radius(0.95f)));
        lives(motes, 0.8f, 2);
        flies(motes, random(new Vector3f(-0.2f, 0.6f, -0.2f), new Vector3f(0.2f, 2.4f, 0.2f)));
        glitters(motes, 0.03f, 0.1f);
    }

    private void glitters(VFXSystemBuilder system, float smallest, float largest) {
        bright(twinkles(system, smallest, largest));
    }

    /** All at once, outwards from the rim and past whoever looks. */
    private void opening() {
        var rays = burst("opening", 96, 64, OPENS);
        shaped(rays, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0f);
        change(rays.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("position"), vec3(1f, 0f, 1f)), times(UP, random(0.1f, 1.4f)))));
        change(rays.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.97f)), ground(0)));
        lives(rays, 0.28f, 0.55f);
        change(rays(rays, random(2f, 4.5f), random(9f, 19f), false, 0.42f), SetAttributeBlock.Color.class, Composition.MULTIPLY, vec3(0.85f, 0.82f, 0.65f));
    }

    // ---- swords ------------------------------------------------------------------------------

    private void swords() {
        var falling = graph.system().named("falling swords").capacity(64).world();
        var spawner = falling.spawner().option(SpawnContext.RUNS, SpawnContext.ONCE);
        with(spawner, SpawnContext.DELAY_BEFORE, RAINS, SpawnContext.DURATION, WINGS - RAINS + 0.2f);
        put(falling.spawn(SpawnRateBlock.class), "rate", number(SWORDS, 15, 1));
        shaped(falling, VFXShapes.CIRCLE, "radius", 1f);
        change(falling.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.84f)), new Vector3f(0, 11, 0)));
        flies(falling, new Vector3f(0, -36, 0));
        lives(falling, 1.2f);
        falling.start(SetAttributeBlock.Size.class).onTheWay(1.7f, 2.5f);
        falling.update(CollideBlocksBlock.class).option(Contact.RADIUS, "Nothing").input("bounce", 0f).input("lifetimeLoss", 1f);
        var blade = mesh(falling, "vfx/sword", blade(), BURNS);
        hangs(blade);
        bright(blade);
        data(blade, 0f, 0f);
        var tail = quad(falling, oneOf(picture("rays"), 4, 1), GLOWS).called("tail");
        faces(tail, OrientBlock.AXIS);
        large(tail, 1f);
        scaled(tail, new Vector3f(0.5f, 6, 1));
        change(tail, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 3.3f, 0));
        gold(tail);
        change(tail, "alpha", Composition.MULTIPLY, 0.8f);

        var standing = answer("swords", 64).inherit("position", "size");
        falling.trigger(TriggerBlock.COLLISION, standing).input("count", 1);
        falling.tells(TriggerBlock.COLLISION, "OnSword", shakes(0.35f, 0.2f, 24), sounds("block.amethyst_block.hit", 0.9f, 1.3f, 1.9f), sounds("item.trident.hit_ground", 0.5f, 1.2f, 1.6f));
        lives(standing, 0.55f, 0.85f);
        var stuck = mesh(standing, "vfx/sword", blade(), BURNS);
        hangs(stuck);
        change(stuck, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, -0.22f, 0));
        bright(stuck);
        edge(stuck);
        data(stuck, times(smoothstep(0.4f, 1f, lived()), 1.05f), times(smoothstep(0.35f, 0.5f, lived()), 0.16f));
        var shine = quad(standing, "light:glow", GLOWS);
        faces(shine, OrientBlock.AXIS);
        large(shine, 1f);
        scaled(shine, new Vector3f(1.3f, 4.6f, 1));
        change(shine, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 0.9f, 0));
        gold(shine);
        waxes(shine, "alpha", 0, 0.5f, 0.4f, 0.2f, 1, 0);

        var wave = answer("waves", 64).inherit("position");
        falling.trigger(TriggerBlock.COLLISION, wave).input("count", 1);
        lives(wave, 0.4f, 0.6f);
        turned(wave, new Vector3f(), new Vector3f(0, 360, 0));
        var material = dissolves(picture("shock_ring"), "noise_value", 1.3f, 1.3f);
        material.dissolve.softness = 0.12f;
        var ring = painted(wave, material, GLOWS, 0.8f, times(random(2.2f, 3.4f), lerp(0.15f, 1f, minus(1f, times(minus(1f, lived()), minus(1f, lived()))))));
        bright(ring);
        data(ring, lerp(0.22f, 0.9f, times(lived(), lived())), 0f);

        var sparks = answer("sparks", 1024).inherit("position");
        falling.trigger(TriggerBlock.COLLISION, sparks).input("count", 9);
        flies(sparks, random(new Vector3f(-3.6f, 1, -3.6f), new Vector3f(3.6f, 5.5f, 3.6f)));
        streaks(sparks, 0.25f, 0.6f, 0.05f);

        var glow = answer("lights of the swords", 32).inherit("position");
        falling.trigger(TriggerBlock.COLLISION, glow).input("count", 1);
        change(glow.starter(), SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 0.5f, 0));
        lives(glow, 0.35f);
        gold(light(glow, 4f, times(minus(1f, lived()), 1.6f)));
    }

    /** The tip down, each turned another way. */
    private void hangs(VFXSystemBuilder.Context sword) {
        with(sword.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", UP, "up", random(new Vector3f(-1, 0, -1), new Vector3f(1, 0, 1)));
    }

    private static KilaMaterial blade() {
        var material = picture("noise_value");
        material.additive = 0.4f;
        material.main.texture.texture = KilaTextures.WHITE;
        material.fresnel.setEnable(true);
        material.fresnel.power = 1.6f;
        material.fresnel.color = new HDRColor(1, 0.86f, 0.6f, 1, 1.2f);
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = 0.55f;
        material.shading.wrap = 0.2f;
        dissolves(material, "noise_value", 1, 2.5f);
        material.dissolve.direction = KilaDissolve.Direction.V;
        material.dissolve.directionInvert = true;
        material.dissolve.directionWeight = 0.6f;
        return material;
    }

    private void streaks(VFXSystemBuilder system, float shortest, float longest, float wide) {
        bright(sprays(system, shortest, longest, wide));
    }

    // ---- wings -------------------------------------------------------------------------------

    /** Spread around whoever casts it, a little before the end. */
    private void wings() {
        var wings = burst("wings", 64, 26, WINGS);
        shaped(wings, VFXShapes.SPHERE, "radius", 1f, "thickness", 0f);
        change(wings.starter(), "direction", Composition.OVERWRITE, unit(times(get("position"), vec3(1f, 0.75f, 1f))));
        stands(wings, sum(new Vector3f(0, 4.1f, 0), times(get("direction"), 0.5f)));
        lives(wings, 0.55f, 0.75f);
        var material = picture("noise_value");
        material.main.texture.texture = KilaTextures.WHITE;
        dissolves(material, "brush", 0.4f, 0.4f);
        material.dissolve.texture.rotation = 90;
        material.dissolve.direction = KilaDissolve.Direction.TEXTURE;
        material.dissolve.directionTexture.texture = MaterialLibrary.texture("brush_spike");
        material.dissolve.directionTexture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
        material.dissolve.directionWeight = 0.8f;
        var output = quad(wings, material, GLOWS);
        faces(output, OrientBlock.DIRECTION);
        var length = random(3.8f, 7.5f);
        var grown = minus(1f, times(minus(1f, lived()), minus(1f, lived())));
        large(output, 1f);
        scaled(output, vec3(random(1.3f, 2.6f), times(length, grown), 1f));
        change(output, SetAttributeBlock.Position.class, Composition.ADD, times(get("direction"), times(times(length, grown), 0.42f)));
        gold(output);
        change(output, SetAttributeBlock.Color.class, Composition.MULTIPLY, vec3(0.22f, 0.22f, 0.22f).called("Only its edge is bright"));
        edge(output);
        data(output, lerp(0.42f, 1.02f, smoothstep(0.45f, 1f, lived())), 0.1f);
    }

    private void lastSword() {
        var sword = burst("last sword", 1, 1, FALLS);
        lives(sword, HITS - FALLS + 0.7f);
        var way = smoothstep(0f, 1f, over(minus(effectTime(), FALLS), (HITS - FALLS) * 2));
        change(sword.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, vec3(0f, lerp(22f, GROUND - 1.2f, least(1f, times(way, 2f))), 0f));
        var output = mesh(sword, "vfx/sword", blade(), BURNS);
        aims(output, UP);
        large(output, 9f);
        bright(output);
        edge(output);
        data(output, times(smoothstep(HITS + 0.2f, HITS + 0.65f, effectTime()), 1.05f), 0.1f);
        var tail = quad(sword, oneOf(picture("rays"), 4, 1), GLOWS).called("tail");
        faces(tail, OrientBlock.AXIS);
        large(tail, 1f);
        scaled(tail, new Vector3f(1.7f, 22, 1));
        change(tail, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 11, 0));
        gold(tail);
        change(tail, "alpha", Composition.MULTIPLY, minus(1f, smoothstep(HITS, HITS + 0.3f, effectTime())));
    }

    // ---- the last blow -----------------------------------------------------------------------

    private void flash() {
        var flash = burst("flash", 1, 1, HITS);
        lives(flash, 0.4f);
        flash.tells(TriggerBlock.BIRTH, "OnLastBlow", shakes(5, 1.1f, 64), with(flares("radial_blur", 0.55f, 80, 0, 1, 0.5f, 0.8f, 1, 0), "Strength", 0, 0.28f, 1, 0.05f),
                sounds("entity.generic.explode", 1.4f, 0.6f, 0.7f), sounds("entity.lightning_bolt.impact", 1.2f, 0.7f, 0.8f), sounds("block.amethyst_block.resonate", 2, 0.5f, 0.6f));
        stands(flash, ground(1));
        for (var name : new String[]{"light:glow", "light:burst", "light:star"}) {
            var output = quad(flash, name, GLOWS);
            large(output, name.endsWith("glow") ? radius(2.4f) : radius(2.8f));
            bright(output);
            waxes(output, "size", 0, 0.5f, 0.2f, 1, 1, 0.4f);
            waxes(output, "alpha", 0, 1, 0.2f, 0.7f, 1, 0);
        }

        var heart = burst("white heart", 1, 1, HITS);
        lives(heart, 2);
        stands(heart, ground(0));
        for (int i = 0; i < 2; i++) {
            var output = painted(heart, picture("glow_soft"), GLOWS, 1.5f, radius(i == 0 ? 2.2f : 1.2f)).called(i == 0 ? "wide" : "white");
            if (i == 0) gold(output);
            else bright(output);
            waxes(output, "alpha", 0, 1, 0.55f, 1, 0.8f, 0.4f, 1, 0);
        }
        var above = quad(heart, "light:glow", GLOWS).called("above");
        change(above, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 0.7f, 0));
        large(above, radius(1.5f));
        bright(above);
        waxes(above, "alpha", 0, 0.8f, 0.3f, 0.6f, 0.8f, 0.15f, 1, 0);

        var ring = burst("last wave", 2, 1, HITS);
        lives(ring, 0.7f);
        stands(ring, ground(0));
        var wave = painted(ring, picture("shock_ring"), GLOWS, 2, times(radius(4.4f), lerp(0.1f, 1f, minus(1f, times(minus(1f, lived()), minus(1f, lived()))))));
        bright(wave);
        waxes(wave, "alpha", 0, 1, 0.5f, 0.5f, 1, 0);
    }

    private void burstOfRays() {
        for (int i = 0; i < 2; i++) {
            var rays = burst(i == 0 ? "rays up" : "rays along the ground", 128, i == 0 ? 54 : 40, HITS);
            shaped(rays, VFXShapes.CIRCLE, "radius", 1f);
            var out = times(get("position"), vec3(1f, 0f, 1f));
            change(rays.starter(), "direction", Composition.OVERWRITE, i == 0 ? unit(sum(UP, times(out, 0.5f))) : unit(sum(out, times(UP, random(0.03f, 0.3f)))));
            change(rays.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(i == 0 ? 0.55f : 0.3f)), ground(0)));
            lives(rays, 0.3f, i == 0 ? 0.75f : 0.55f);
            rays(rays, i == 0 ? random(1.8f, 4.6f) : random(0.5f, 1.4f), i == 0 ? random(8f, 17f) : random(3f, 7f), false, i == 0 ? 0.6f : 0.5f);
        }
    }

    private void brokenGround() {
        var cracks = burst("cracks", 1, 1, HITS);
        lives(cracks, HEALS - HITS);
        stands(cracks, ground(0));
        turned(cracks, new Vector3f(), new Vector3f(0, 360, 0));
        var shown = lerp(1.02f, -0.05f, smoothstep(0f, 0.28f, get("age"))).called("Out from the middle");
        for (int i = 0; i < 2; i++) {
            var material = dissolves(picture("cracks_web"), "noise_value", 3, 3);
            material.dissolve.direction = KilaDissolve.Direction.RADIAL;
            material.dissolve.directionInvert = true;
            material.dissolve.directionWeight = 0.85f;
            material.dissolve.edge = KilaDissolve.Edge.REPLACE;
            var output = painted(cracks, material, i == 0 ? COVERS : GLOWS, 1.2f, radius(2.1f)).called(i == 0 ? "broken" : "glowing");
            data(output, shown, 0f);
            if (i == 0) {
                output.block(SetAttributeBlock.Color.class).input("value", new HDRColor(0.05f, 0.04f, 0.03f, 0.92f, 1));
                change(output, "alpha", Composition.MULTIPLY, minus(1f, smoothstep(HEALS - HITS - 1.1f, HEALS - HITS, get("age"))));
            } else {
                bright(output);
                cools(output, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFE8B0, 0xFF7C6428, 0xFF000000, 0xFF000000, 0xFF000000);
                output.look(look -> look.setOrderInLayer(0));
            }
        }
    }

    private void flying() {
        var stones = burst("stones", 128, 80, HITS);
        shaped(stones, VFXShapes.CIRCLE, "radius", 1f);
        change(stones.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.85f)), ground(0.15f)));
        flies(stones, sum(times(get("position"), random(0.3f, 1f)), random(new Vector3f(-1, 3, -1), new Vector3f(1, 10, 1))));
        lives(stones, 2, 3.4f);
        mostly(stones.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, 0.08f, 0.34f);
        stones.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        stones.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.34f, 0.31f, 0.27f, 1, 1), new HDRColor(0.62f, 0.57f, 0.49f, 1, 1));
        stones.update(GravityBlock.class);
        stones.update(CollideBlocksBlock.class).option(Contact.RADIUS, Contact.THIN).input("bounce", 0.3f).input("friction", 0.4f);
        stones.update(SpinBlock.class).input("min", 150f).input("max", 700f);
        stones.update(ComeToRestBlock.class);
        var output = mesh(stones, "pebble", lit(0.35f, 0.3f), SOLID).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        waxes(output, "size", 0, 1, 0.75f, 1, 1, 0);

        var shreds = burst("shreds of light", 256, 130, HITS);
        shaped(shreds, VFXShapes.CIRCLE, "radius", 1f);
        change(shreds.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.8f)), ground(0.2f)));
        flies(shreds, sum(times(get("position"), random(0.4f, 1.1f)), random(new Vector3f(-1.5f, 1, -1.5f), new Vector3f(1.5f, 8, 1.5f))));
        lives(shreds, 0.6f, 1.9f);
        shreds.start(SetAttributeBlock.Size.class).onTheWay(0.12f, 0.42f);
        shreds.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        shreds.update(DragBlock.class).input("drag", 1.7f);
        shreds.update(TurbulenceBlock.class).input("strength", 5f).input("frequency", 0.5f);
        shreds.update(SpinBlock.class).input("min", 150f).input("max", 600f);
        var shred = quad(shreds, oneOf(picture("shards"), 2, 2), GLOWS);
        bright(shred);
        waxes(shred, "size", 0, 1, 0.5f, 1, 1, 0);

        var embers = flow("embers", 512, 170, HITS, 1.6f);
        shaped(embers, VFXShapes.CIRCLE, "radius", 1f);
        change(embers.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.95f)), ground(0.1f)));
        flies(embers, random(new Vector3f(-0.5f, 0.8f, -0.5f), new Vector3f(0.5f, 4.5f, 0.5f)));
        lives(embers, 0.8f, 2);
        glitters(embers, 0.03f, 0.12f);

        var dust = burst("dust", 64, 40, HITS);
        shaped(dust, VFXShapes.CIRCLE, "radius", 1f);
        change(dust.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.7f)), ground(0.4f)));
        flies(dust, sum(times(get("position"), random(0.4f, 1.3f)), random(new Vector3f(0, 0.2f, 0), new Vector3f(0, 1.4f, 0))));
        lives(dust, 1.4f, 3);
        dust.start(SetAttributeBlock.Size.class).onTheWay(1.5f, 3.4f);
        turned(dust, new Vector3f(), new Vector3f(0, 0, 360));
        dust.update(DragBlock.class).input("drag", 1.6f);
        var puff = quad(dust, "fire:dust", COVERS).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        overLife(puff, "size", 0.4f, 1).input("curve", slowing());
        waxes(puff, "alpha", 0, 0, 0.1f, 0.3f, 0.5f, 0.16f, 1, 0);
    }

    private void lights() {
        var seal = burst("light of the seal", 1, 1, 0);
        lives(seal, HITS);
        stands(seal, new Vector3f(0, 1.6f, 0));
        gold(light(seal, radius(2.2f), times(lerp(0.5f, 1.3f, smoothstep(OPENS - 0.1f, OPENS + 0.1f, effectTime())), comesAndGoes(0.6f, 0.4f))));

        var blow = burst("light of the blow", 1, 1, HITS);
        lives(blow, 2.2f);
        stands(blow, new Vector3f(0, 2.4f, 0));
        bright(light(blow, radius(4), times(times(minus(1f, lived()), minus(1f, lived())), 6f)));
    }
}
