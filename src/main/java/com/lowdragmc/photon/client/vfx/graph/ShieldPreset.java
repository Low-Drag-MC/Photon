package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaFresnel;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaLink;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaScreenDistortion;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BrokenModelSource;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ComeToRestBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.Contact;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.HoldTogetherBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionPieceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RotationNode;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import org.joml.Vector3f;

/** A shield of fire that turns to ice where it is struck, three times. The third blow stays in it, and then it breaks. */
final class ShieldPreset extends SpellPreset {
    private static final String RADIUS = "radius", FIRE = "fire", ICE = "ice", FROM = "struckFrom", HEART = "heart";
    private static final float FLARES = 0.75f, OPENS = 1.5f, FIRST = 3.2f, SECOND = 4.4f, THIRD = 6.3f, BREAKS = 7.8f, ENDS = 11.5f, FLIGHT = 0.3f;
    private static final HDRColor HOT = new HDRColor(1, 0.66f, 0.41f, 1, 1.55f), COLD = new HDRColor(0.6f, 0.76f, 1, 1, 1.15f);
    private static final Vector3f STRIKER = new Vector3f(4.2f, 3.8f, 8);

    private ShieldPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new ShieldPreset(graph);
        preset.ring();
        preset.charge();
        preset.wheel();
        preset.fire();
        preset.ice();
        preset.glass();
        preset.blows();
        preset.curls();
        preset.spear();
        preset.rubble();
        preset.breaks();
        preset.lights();
        graph.arrange();
    }

    private Value radius(float times) {
        return number(RADIUS, 4.5f, times);
    }

    private static Vector3f ground(float above) {
        return new Vector3f(0, GROUND + above, 0);
    }

    private Value wayToBlow() {
        return unit(place(FROM, STRIKER));
    }

    private Value blow() {
        return sum(times(wayToBlow(), radius(1)), ground(0));
    }

    private VFXSystemBuilder.Context hot(VFXSystemBuilder.Context output) {
        tint(output, FIRE, HOT);
        return output;
    }

    private VFXSystemBuilder.Context cold(VFXSystemBuilder.Context output) {
        tint(output, ICE, COLD);
        return output;
    }

    /** 0 while it burns, 1 while it is ice. */
    private Value frozen() {
        return most(during(FIRST, 0.05f, FIRST + 0.3f, 0.9f), most(during(SECOND, 0.05f, SECOND + 0.3f, 0.9f), during(THIRD, 0.05f, BREAKS + 9, 1))).called("Frozen");
    }

    /** The first moments after a blow. */
    private Value struck() {
        return most(during(FIRST, 0.03f, FIRST + 0.05f, 0.4f), most(during(SECOND, 0.03f, SECOND + 0.05f, 0.4f), during(THIRD, 0.03f, THIRD + 0.08f, 0.5f))).called("Just struck");
    }

    private Value unless(Value share) {
        return minus(1f, share);
    }

    /** To be multiplied with a size: what nobody sees is not to be drawn either. */
    private Value shown(Value share) {
        return smoothstep(0f, 0.01f, share).called("Is there anything of it");
    }

    /** Since the last blow, or since it broke. */
    private Value since() {
        var now = effectTime();
        var last = either(isLess(now, SECOND), FIRST, either(isLess(now, THIRD), SECOND, either(isLess(now, BREAKS), THIRD, BREAKS)));
        return minus(now, last).called("Since the last blow");
    }

    /** Eaten in streaks that run around the middle. */
    private static KilaMaterial around(KilaMaterial material, int turns) {
        var texture = material.dissolve.texture;
        texture.channel = KilaTexture.Channel.A;
        texture.polar = true;
        texture.tiling(4, turns).scroll(0.1f, 0.4f);
        material.dissolve.softness = 0.3f;
        return material;
    }

    private Value heart() {
        return vec3(0f, number(HEART, 2.2f, 1), 0f).called("Whoever casts it");
    }

    /** Fast at first. */
    private Value settles(Value share) {
        var rest = minus(1f, share);
        return minus(1f, times(times(rest, rest), rest));
    }

    /** The line of light that a lens draws. */
    private void thin(VFXSystemBuilder.Context streak) {
        scaled(streak, new Vector3f(1, 0.3f, 1));
    }

    private static KilaMaterial plain() {
        var material = picture("noise_value");
        material.main.texture.texture = KilaTextures.WHITE;
        return material;
    }

    // ---- before it opens ---------------------------------------------------------------------

    /** Burnt into the ground, along where the shield is to stand. */
    private void ring() {
        var ring = burst("ring", 1, 1, 0);
        lives(ring, ENDS);
        stands(ring, ground(0));
        var open = smoothstep(0f, 0.7f, effectTime());
        for (int i = 0; i < 2; i++) {
            var material = picture("noise_value");
            material.main.texture.texture = KilaTextures.WHITE;
            dissolves(material, "noise_value", 9, 9);
            material.dissolve.direction = KilaDissolve.Direction.TEXTURE;
            material.dissolve.directionTexture.texture = MaterialLibrary.texture("brush_ring");
            material.dissolve.directionTexture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
            material.dissolve.directionWeight = 0.94f;
            material.dissolve.softness = 0.03f;
            var output = painted(ring, material, i == 0 ? COVERS : GLOWS, 1.2f, radius(2.84f)).called(i == 0 ? "burnt" : "burning");
            data(output, lerp(1.02f, i == 0 ? 0.925f : 0.935f, open), 0f);
            if (i == 0) {
                output.block(SetAttributeBlock.Color.class).input("value", new HDRColor(0.02f, 0.018f, 0.018f, 0.95f, 1));
                change(output, "alpha", Composition.MULTIPLY, comesAndGoes(0.2f, 1.5f));
            } else {
                hot(output);
                change(output, "alpha", Composition.MULTIPLY, times(times(unless(frozen()), 0.65f), during(0, 0.2f, OPENS + 2, 3)));
            }
        }
    }

    private void charge() {
        var sweep = burst("sweep", 2, 2, 0.05f);
        lives(sweep, 0.6f, 0.8f);
        stands(sweep, ground(0.12f));
        change(sweep.starter(), "angle", Composition.OVERWRITE, vec3(0f, 0f, times(count(), 180f)));
        change(sweep.updater(), "angle", Composition.OVERWRITE, vec3(0f, 0f, sum(times(count(), 180f), times(times(lived(), minus(2f, lived())), -290f))));
        var arc = around(dissolves(picture("slash"), "mist_strands", 6, 0.5f), 3);
        var slash = quad(sweep, arc, GLOWS).called("sweep");
        faces(slash, OrientBlock.GROUND);
        large(slash, radius(2.25f));
        hot(slash);
        data(slash, lerp(0.35f, 1.05f, smoothstep(0.15f, 1f, lived())), 0f);
        waxes(slash, "alpha", 0, 0, 0.12f, 0.9f, 1, 0.9f);

        var sparks = flow("sparks of the ring", 512, 260, 0.05f, 0.6f);
        shaped(sparks, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0f);
        change(sparks.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(1)), ground(0.1f)));
        flies(sparks, sum(times(vec3(part(get("position"), "b"), 0f, times(part(get("position"), "r"), -1f)), 0.8f), random(new Vector3f(-1.2f, 0.4f, -1.2f), new Vector3f(1.2f, 3, 1.2f))));
        hot(sprays(sparks, 0.3f, 0.9f, 0.04f));

        // it gathers around whoever casts it, and flares up
        var gathers = flow("gathers", 512, 220, FLARES - 0.2f, OPENS - FLARES);
        shaped(gathers, VFXShapes.CIRCLE, "radius", 1f);
        change(gathers.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.95f)), ground(0.1f)));
        flies(gathers, sum(times(minus(get("position"), ground(0)), -1.4f), random(new Vector3f(-0.3f, 0.3f, -0.3f), new Vector3f(0.3f, 3.4f, 0.3f))));
        lives(gathers, 0.4f, 0.9f);
        hot(twinkles(gathers, 0.04f, 0.14f));

        var flare = burst("flare", 1, 1, FLARES);
        lives(flare, OPENS - FLARES + 0.1f);
        stands(flare, ground(0));
        var rays = painted(flare, oneOf(picture("flare_burst"), 1, 1), GLOWS, 1, radius(1.5f)).called("rays");
        hot(rays);
        waxes(rays, "alpha", 0, 0, 0.1f, 1, 0.5f, 0.3f, 1, 0.6f);
        waxes(rays, "size", 0, 0.5f, 0.3f, 1, 1, 0.7f);
        var glow = quad(flare, "light:glow", GLOWS);
        change(glow, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 0.9f, 0));
        large(glow, radius(0.7f));
        hot(glow);
        waxes(glow, "alpha", 0, 0, 0.1f, 1, 0.4f, 0.25f, 0.85f, 0.4f, 1, 1);

        var opens = burst("opens", 1, 1, OPENS);
        lives(opens, 0.5f);
        opens.tells(TriggerBlock.BIRTH, "OnOpening", shakes(1.5f, 0.5f, 40), sounds("item.firecharge.use", 1.6f, 0.6f, 0.7f), sounds("entity.blaze.shoot", 1, 0.5f, 0.6f));
        stands(opens, new Vector3f(0, 0.8f, 0));
        for (var name : new String[]{"light:glow", "light:lens_streak"}) {
            var output = quad(opens, name, GLOWS);
            large(output, radius(name.endsWith("glow") ? 3.6f : 5));
            hot(output);
            if (name.endsWith("streak")) thin(output);
            waxes(output, "alpha", 0, name.endsWith("glow") ? 0.3f : 0.7f, 0.25f, name.endsWith("glow") ? 0.12f : 0.4f, 1, 0);
        }
    }

    // ---- the shield ---------------------------------------------------------------------------

    private static KilaMaterial rim(float power) {
        var material = plain();
        material.fresnel.setEnable(true);
        material.fresnel.mode = KilaFresnel.Mode.FADE_CENTER;
        material.fresnel.power = power;
        return material;
    }

    /** Soft tongues that rise from the foot of the wall. */
    private static KilaMaterial flames(int part) {
        var material = picture("mist_strands");
        material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        material.main.texture.tiling(part == 1 ? 7 : 5, part == 0 ? 0.6f : 0.9f).scroll(0.02f, part == 0 ? 0.25f : 0.8f);
        dissolves(material, "mist_strands", part == 1 ? 6 : 4, 0.6f);
        material.dissolve.texture.channel = KilaTexture.Channel.A;
        material.dissolve.texture.scroll(-0.03f, part == 0 ? 0.3f : 0.75f);
        material.dissolve.direction = KilaDissolve.Direction.V;
        material.dissolve.directionInvert = true;
        material.dissolve.directionWeight = 0.8f;
        material.dissolve.softness = 0.5f;
        material.distortion.setEnable(true);
        material.distortion.texture.tiling(4, 1).scroll(0, 0.5f);
        material.distortion.strength.value = 0.04f;
        return material;
    }

    private void domed(VFXSystemBuilder.Context output, Object grown) {
        aims(output, new Vector3f(0, -1, 0));
        large(output, 1f);
        change(output, SetAttributeBlock.Position.class, Composition.ADD, times(UP, times(radius(1), grown)));
        scaled(output, times(vec3(radius(2), radius(2), radius(1)), grown));
    }

    private static VFXSystemBuilder.Context order(VFXSystemBuilder.Context output, int order) {
        return output.look(look -> look.setOrderInLayer(order));
    }

    private void fire() {
        var fire = burst("fire", 1, 1, OPENS);
        lives(fire, BREAKS - OPENS);
        stands(fire, ground(0));
        var age = get("age");
        var burns = unless(frozen());
        var grown = times(lerp(0.6f, 1f, settles(smoothstep(0f, 0.3f, age))), shown(burns)).called("Grows");
        var fresh = minus(1f, settles(smoothstep(0f, 1.3f, age))).called("Fresh");

        var smoke = order(mesh(fire, "vfx/dome", flames(0), COVERS), 0).called("smoke");
        domed(smoke, grown);
        change(smoke, SetAttributeBlock.Color.class, Composition.OVERWRITE, tone(color(0.05f, 0.03f, 0.02f, 1)));
        change(smoke, "alpha", Composition.MULTIPLY, times(burns, 0.55f));
        data(smoke, 0.35f, 0f);

        for (int i = 1; i < 3; i++) {
            var flames = order(mesh(fire, "vfx/dome", flames(i), GLOWS), i).called(i == 1 ? "flames" : "hot at their foot");
            domed(flames, grown);
            hot(flames);
            if (i == 2) change(flames, SetAttributeBlock.Color.class, Composition.MULTIPLY, tone(color(1, 1.2f, 1.5f, 1.2f)));
            data(flames, lerp(i == 1 ? 0.72f : 0.81f, i == 1 ? 0.46f : 0.66f, fresh), 0f);
            change(flames, "alpha", Composition.MULTIPLY, burns);
            brighten(flames, lerp(0.75f, 0.85f, fresh));
        }
        for (int i = 0; i < 2; i++) {
            var edge = order(mesh(fire, "vfx/shell", rim(i == 0 ? 14 : 3.5f), GLOWS), 3).called(i == 0 ? "rim" : "glow of the rim");
            large(edge, times(radius(2), grown));
            hot(edge);
            change(edge, "alpha", Composition.MULTIPLY, times(burns, lerp(i == 0 ? 0.65f : 0.05f, 1, fresh)));
        }
        foot(fire, true, times(burns, lerp(0.6f, 1, fresh)));
    }

    /** The line where the wall stands on the ground. */
    private void foot(VFXSystemBuilder of, boolean hot, Value strength) {
        var material = dissolves(plain(), "noise_value", 7, 7);
        material.dissolve.direction = KilaDissolve.Direction.TEXTURE;
        material.dissolve.directionTexture.texture = MaterialLibrary.texture("brush_ring");
        material.dissolve.directionTexture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
        material.dissolve.directionWeight = 0.97f;
        material.dissolve.softness = 0.05f;
        var line = painted(of, material, GLOWS, 0.8f, radius(2.8f)).called("line at its foot");
        if (hot) hot(line);
        else cold(line);

        data(line, 0.945f, 0f);
        change(line, "alpha", Composition.MULTIPLY, strength);
    }

    /** Thin arcs that turn around whoever casts it. */
    private void wheel() {
        var wheel = burst("wheel", 2, 2, OPENS + 0.15f);
        lives(wheel, BREAKS - OPENS - 0.15f);
        stands(wheel, heart());
        var output = quad(wheel, picture("circle_brushed"), GLOWS).called("arcs");
        faces(output, OrientBlock.CAMERA_PLANE);
        large(output, times(lerp(2.7f, 1.9f, count()), settles(smoothstep(0f, 0.5f, get("age")))));
        change(output, "angle", Composition.OVERWRITE, vec3(0f, 0f, times(get("age"), lerp(70f, -110f, count()))));
        hot(output);
        change(output, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.3f, 0.2f), lerp(0.26f, 0.04f, frozen())));

        var ground = burst("circles on the ground", 1, 1, OPENS);
        lives(ground, BREAKS - OPENS);
        stands(ground, ground(0));
        change(ground.updater(), "angle", Composition.OVERWRITE, vec3(0f, times(get("age"), 14f), 0f));
        var arcs = painted(ground, picture("circle_brushed"), GLOWS, 0.6f, radius(1.75f)).called("circles");
        hot(arcs);
        change(arcs, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.5f, 0.1f), lerp(0.035f, 0.02f, frozen())));
    }

    // ---- as ice -------------------------------------------------------------------------------

    /** Brushed out of where it was struck, over the whole ball, and eaten away. */
    private static KilaMaterial strokes(int around, float outwards) {
        var material = picture("mist_strands");
        var texture = material.main.texture;
        texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        dissolves(material, "mist_strands", around, 0.7f);
        material.dissolve.texture.channel = KilaTexture.Channel.A;
        for (var each : new KilaTexture[]{texture, material.dissolve.texture}) {
            each.polar = true;
            each.rotation = 90;
            each.tiling(around, each == texture ? 0.9f : 0.6f).scroll(0, outwards);
        }
        material.dissolve.texture.offset.set(0.43f, 0.21f);
        material.dissolve.softness = 0.3f;
        material.dissolve.direction = KilaDissolve.Direction.RADIAL;
        material.dissolve.directionWeight = 0.6f;
        material.distortion.setEnable(true);
        material.distortion.texture.tiling(2, 2).scroll(0.05f, 0.05f);
        material.distortion.strength.value = 0.05f;
        return material;
    }

    private void ice() {
        var ice = burst("ice", 1, 1, FIRST);
        lives(ice, BREAKS + 0.75f - FIRST);
        stands(ice, ground(0));
        var since = since();
        var goes = minus(1f, smoothstep(BREAKS + 0.1f, BREAKS + 0.7f, effectTime())).called("Until it has broken");
        // all over it at once, then less and less
        var eaten = lerp(1.05f, lerp(0.27f, 0.9f, settles(smoothstep(0.04f, 1.7f, since))), smoothstep(0f, 0.05f, since)).called("How much is eaten");

        var wide = times(radius(2), shown(times(frozen(), goes)));

        var film = plain();
        film.color = new HDRColor(0, 0, 0, 1, 1);
        film.matcap.setEnable(true);
        film.matcap.texture.texture = MaterialLibrary.texture("prism_ball");
        film.doubleSided = false;
        var shine = order(mesh(ice, "vfx/shell", film, GLOWS), 4).called("glass");
        large(shine, wide);
        change(shine, "alpha", Composition.MULTIPLY, times(times(frozen(), goes), lerp(0.8f, 1f, struck())));

        for (int i = 0; i < 2; i++) {
            var output = order(mesh(ice, "vfx/shell", strokes(i == 0 ? 3 : 4, -0.25f), GLOWS), 5 + i).called(i == 0 ? "deep strokes" : "light strokes");
            aims(output, wayToBlow());
            large(output, times(wide, i == 0 ? 1 : 0.9975f));
            change(output, SetAttributeBlock.Color.class, Composition.MULTIPLY, tone(i == 0 ? color(0.14f, 0.2f, 0.34f, 1) : color(0.5f, 0.62f, 0.8f, 1)));
            brighten(output, lerp(1f, i == 0 ? 1.2f : 1.1f, struck()));
            data(output, i == 0 ? times(eaten, 0.76f) : sum(eaten, 0.12f), 0f);
            change(output, "alpha", Composition.MULTIPLY, times(frozen(), goes));
        }
        for (int i = 0; i < 2; i++) {
            var output = order(mesh(ice, "vfx/shell", rim(i == 0 ? 22 : 3), GLOWS), 7).called(i == 0 ? "rim" : "glow of the rim");
            large(output, wide);
            cold(output);
            change(output, "alpha", Composition.MULTIPLY, times(times(frozen(), goes), i == 0 ? lerp(0.3f, 0.7f, struck()) : lerp(0.05f, 0.2f, struck())));
        }
        fringe(ice, radius(2.01f), times(times(struck(), goes), 0.45f), 9);
        foot(ice, false, times(times(frozen(), goes), lerp(0.45f, 0.9f, struck())));

        // stays for a while when all is over
        var frost = burst("frost on the ground", 1, 1, FIRST);
        lives(frost, BREAKS + 3.6f - FIRST);
        stands(frost, ground(0));
        var white = dissolves(picture("mask_round"), "mist_strands", 1.5f, 1.5f);
        white.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
        white.dissolve.texture.channel = KilaTexture.Channel.A;
        white.dissolve.softness = 0.8f;
        var lit = painted(frost, white, GLOWS, 0.6f, radius(2.5f)).called("frost");
        change(lit, SetAttributeBlock.Color.class, Composition.OVERWRITE, tone(color(0.38f, 0.45f, 0.58f, 1)));
        data(lit, 0.1f, 0f);
        var after = minus(1f, smoothstep(BREAKS, BREAKS + 3.5f, effectTime()));
        change(lit, "alpha", Composition.MULTIPLY, times(times(frozen(), after), lerp(0.25f, 0.4f, most(struck(), during(BREAKS, 0.03f, BREAKS + 0.05f, 0.5f)))));
    }

    /** Three balls, one for each colour, not quite as large: a rim with a coloured edge. */
    private void fringe(VFXSystemBuilder of, Value wide, Value strength, float power) {
        for (int i = 0; i < 3; i++) {
            var output = order(mesh(of, "vfx/shell", rim(power), GLOWS), 8).called(new String[]{"red fringe", "green fringe", "blue fringe"}[i]);
            large(output, times(times(wide, shown(strength)), 0.985f + 0.017f * i));
            change(output, SetAttributeBlock.Color.class, Composition.OVERWRITE, tone(i == 0 ? color(1, 0.16f, 0.1f, 0.8f) : i == 1 ? color(0.1f, 0.8f, 0.4f, 0.7f) : color(0.1f, 0.3f, 1, 1.3f)));
            change(output, "alpha", Composition.MULTIPLY, strength);
        }
    }

    /** What the shield is once the third blow has cracked it, piece by piece. */
    private void glass() {
        var shell = new BrokenModelSource(model("vfx/shell"), 230).setSeed(5).setUneven(0.55f).setGathered(0.4f, new Vector3f(0, 0, 0.5f)).setInside(BrokenModelSource.Inside.Hollow, 1);
        var glass = burst("glass", 256, 256, THIRD);
        put(glass.start(PositionPieceBlock.class).input("mesh", new MeshValue(shell)), "size", times(vec3(1f, 1f, 1f), radius(2)));
        var look = graph.node(RotationNode.class).option(RotationNode.FROM, RotationNode.LOOK);
        turnsAbout(glass, 0f, new Value(with(look, "forward", wayToBlow(), "up", UP), "rotation"));
        change(glass.starter(), SetAttributeBlock.Position.class, Composition.ADD, ground(0));
        put(glass.start(KillBlock.class), "condition", isLess(part(get("position"), "g"), GROUND - 0.25f));
        // counted from when it comes loose
        lives(glass, either(chance(0.18f), random(1.2f, 2.2f), random(0.25f, 0.8f)));
        glass.update(GravityBlock.class).input("force", new Vector3f(0, -2.2f, 0));
        glass.update(DragBlock.class).input("drag", 3.6f);
        glass.update(SpinBlock.class).input("min", 20f).input("max", 190f);
        var out = unit(minus(get("position"), times(blow(), 0.5f)));
        var away = over(length(minus(get("position"), blow())), radius(1)).called("How far from the blow");
        with(glass.update(HoldTogetherBlock.class).option(HoldTogetherBlock.STANDS, HoldTogetherBlock.NOTHING), "loosen", isLess(sum(BREAKS + 0.1f, times(away, 0.16f)), effectTime()), "velocity",
                sum(times(out, random(1.5f, 10f)), random(new Vector3f(-1.5f, 0, -1.5f), new Vector3f(1.5f, 4, 1.5f))));

        var loose = smoothstep(0f, 0.06f, get("age"));
        var near = minus(1f, smoothstep(0.1f, 1, away));
        var eaten = smoothstep(minus(get("lifetime"), 0.7f), get("lifetime"), get("age"));
        for (int i = 0; i < 2; i++) {
            var material = dissolves(i == 0 ? plain() : picture("pane"), "noise_value", 2.5f, 2.5f);
            material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
            if (i == 1) material.main.texture.tiling(3, 3);
            if (i == 0) {
                material.matcap.setEnable(true);
                material.matcap.texture.texture = MaterialLibrary.texture("prism_ball");
                material.matcap.strength = 0.65f;
                material.screenDistortion.setEnable(true);
                material.screenDistortion.source = KilaScreenDistortion.Source.NORMAL;
                material.screenDistortion.strength.value = 0.05f;
                material.screenDistortion.chromatic = 0.15f;
            }
            var output = order(mesh(glass, shell, material, i == 0 ? COVERS : GLOWS), 9 + i).option(MeshOutputContext.MESH_BY, MeshOutputContext.PIECE).called(i == 0 ? "clear" : "throws the light back");
            change(output, SetAttributeBlock.Color.class, Composition.OVERWRITE, i == 0 ? lerp(tone(color(0.8f, 0.9f, 1, 1.35f)), tone(color(0.9f, 0.85f, 1, 1.35f)), random(0f, 1f)) : tone(color(0.75f, 0.85f, 1, 1.2f)));
            change(output, "alpha", Composition.MULTIPLY, i == 0 ? times(loose, random(0.2f, 0.65f))
                    : lerp(times(near, random(0f, 0.2f)), either(chance(0.22f), random(0.2f, 0.6f), random(0.02f, 0.1f)), loose));
            if (i == 0) change(output, "size", Composition.MULTIPLY, shown(loose));
            data(output, eaten, 0f);
        }
    }

    // ---- what strikes it ----------------------------------------------------------------------

    private static KilaMaterial crystal() {
        var material = picture("noise_value");
        material.additive = 0.6f;
        material.color = new HDRColor(0.35f, 0.4f, 0.5f, 1, 1);
        material.fresnel.setEnable(true);
        material.fresnel.power = 1.4f;
        material.fresnel.color = new HDRColor(0.7f, 0.85f, 1, 1, 1.4f);
        return material;
    }

    private void blows() {
        var flying = graph.system().named("blows").capacity(8).world();
        for (var moment : new float[]{FIRST, SECOND, THIRD}) flying.spawn(SpawnBurstBlock.class).input("count", 1).input("time", moment - FLIGHT);
        lives(flying, FLIGHT);
        var from = place(FROM, STRIKER);
        var begins = times(vec3(part(from, "r"), 0f, part(from, "b")), 1f);
        change(flying.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(lerp(sum(begins, new Vector3f(0, 0.6f, 0)), blow(), lived()), times(UP, times(times(lived(), minus(1f, lived())), 2.4f))));
        change(flying.starter(), "direction", Composition.OVERWRITE, times(wayToBlow(), -1f));
        for (int i = 0; i < 2; i++) {
            var feather = dissolves(oneOf(picture("splash_tongues"), 4, 1), "torn_sheets", 0.5f, 0.6f);
            feather.dissolve.texture.rotation = 90;
            feather.dissolve.texture.scroll(1.5f, 0);
            feather.dissolve.offsetU.bind(KilaLink.Source.RANDOM, 5.3f);
            var tongue = cold(quad(flying, feather, GLOWS)).called(i == 0 ? "feather" : "its core");
            faces(tongue, OrientBlock.DIRECTION);
            large(tongue, 1f);
            scaled(tongue, i == 0 ? new Vector3f(1.5f, 3.4f, 1) : new Vector3f(0.6f, 1.9f, 1));
            if (i == 0) change(tongue, SetAttributeBlock.Color.class, Composition.MULTIPLY, tone(color(0.42f, 0.55f, 0.85f, 0.8f)));
            data(tongue, 0.4f, 0f);
        }
        cold(quad(flying, "light:glow", GLOWS)).block(SetAttributeBlock.Size.class).input("value", 1.1f);

        var tail = answer("cold behind them", 256).inherit("position");
        flying.trigger(TriggerBlock.OVER_TIME, tail).input("rate", 190f);
        flies(tail, random(new Vector3f(-1.6f), new Vector3f(1.6f)));
        lives(tail, 0.3f, 1.1f);
        cold(twinkles(tail, 0.05f, 0.2f));
        mist(flying, "mist of the blows", 60, 0.5f, 1.5f, 0.3f);

        var hit = answer("impact", 4);
        flying.trigger(TriggerBlock.DEATH, hit).input("count", 1);
        flying.tells(TriggerBlock.DEATH, "OnBlow", shakes(1.7f, 0.4f, 40), sounds("block.glass.break", 1.4f, 0.5f, 0.7f), sounds("entity.player.hurt_freeze", 1.4f, 0.6f, 0.8f),
                with(flares("radial_blur", 0.3f, 48, 0, 1, 1, 0), "Strength", 0.1f));
        stands(hit, times(blow(), 1.02f));
        lives(hit, 0.6f);
        for (var name : new String[]{"light:glow", "light:star", "light:lens_streak"}) {
            var output = cold(quad(hit, name, GLOWS));
            large(output, radius(name.endsWith("glow") ? 2 : name.endsWith("lens_streak") ? 4.6f : 0.5f));
            if (name.endsWith("streak")) thin(output);
            waxes(output, "alpha", 0, name.endsWith("glow") ? 0.2f : 0.7f, 0.12f, name.endsWith("glow") ? 0.03f : 0.25f, 1, 0);
            waxes(output, "size", 0, 0.7f, 0.1f, 1, 1, 0.6f);
        }

        // needles in the glass, around where it hit
        var needles = answer("needles", 16);
        flying.trigger(TriggerBlock.DEATH, needles).input("count", 2);
        stands(needles, times(blow(), 1.01f));
        lives(needles, 0.9f, 1.3f);
        turned(needles, new Vector3f(), new Vector3f(0, 0, 360));
        var torn = dissolves(picture("cracks_burst"), "noise_value", 1.5f, 1.5f);
        torn.dissolve.direction = KilaDissolve.Direction.RADIAL;
        torn.dissolve.directionInvert = true;
        torn.dissolve.directionWeight = 0.5f;
        torn.dissolve.softness = 0.25f;
        var flower = cold(quad(needles, torn, GLOWS).called("needles"));
        with(flower.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", unit(sum(wayToBlow(), random(new Vector3f(-0.35f), new Vector3f(0.35f)))));
        large(flower, times(radius(1), random(0.75f, 1.35f)));
        waxes(flower, "size", 0, 0.35f, 0.06f, 0.92f, 0.25f, 1, 1, 1.04f);
        change(flower, "alpha", Composition.MULTIPLY, 0.1f);
        data(flower, lerp(0.05f, 1.05f, smoothstep(0.12f, 0.95f, lived())), 0f);

        // ice shoots out of where it hit, as a flower
        var crystals = answer("crystals", 256);
        flying.trigger(TriggerBlock.DEATH, crystals).input("count", 40);
        stands(crystals, blow());
        shaped(crystals, VFXShapes.SPHERE, "radius", 1f, "thickness", 0f);
        change(crystals.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("direction"), 1f), times(wayToBlow(), random(0f, 0.8f)))));
        // nothing in the middle, where all of them together would be white
        stands(crystals, sum(blow(), times(get("direction"), random(0.35f, 0.9f))));
        lives(crystals, 0.35f, 1);
        crystals.start(SetAttributeBlock.Size.class).onTheWay(0.3f, 1.3f);
        with(crystals.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", get("direction"), "up", random(new Vector3f(-1), new Vector3f(1)));
        var spikes = cold(mesh(crystals, "vfx/ice_spike", crystal(), BURNS));
        var shot = envelope(EnvelopeNode.LIFE, 0f, 0.12f, 1f, 0.55f);
        scaled(spikes, times(vec3(0.06f, 0.06f, 1f), shot));
        change(spikes, "alpha", Composition.MULTIPLY, times(shot, 0.12f));

        var splinters = answer("splinters", 1024).inherit("position");
        flying.trigger(TriggerBlock.DEATH, splinters).input("count", 130);
        stands(splinters, blow());
        flies(splinters, sum(times(wayToBlow(), random(0.5f, 5f)), random(new Vector3f(-3.5f, -2, -3.5f), new Vector3f(3.5f, 4.5f, 3.5f))));
        lives(splinters, 0.7f, 2.4f);
        splinters.update(GravityBlock.class).input("force", new Vector3f(0, -5, 0));
        splinters.update(CollideBlocksBlock.class).input("bounce", 0.25f);
        splinters.update(DragBlock.class).input("drag", 1.4f);
        cold(twinkles(splinters, 0.03f, 0.13f));
    }

    private void mist(VFXSystemBuilder of, String name, float perSecond, float smallest, float largest, float alpha) {
        var mist = answer(name, 256).inherit("position");
        of.trigger(TriggerBlock.OVER_TIME, mist).input("rate", perSecond);
        flies(mist, random(new Vector3f(-0.5f), new Vector3f(0.5f)));
        lives(mist, 0.6f, 1.5f);
        cloud(mist, smallest, largest, alpha);
    }

    /** Cold air, with a little light in it. */
    private void cloud(VFXSystemBuilder mist, float smallest, float largest, float alpha) {
        mist.start(SetAttributeBlock.Size.class).onTheWay(smallest, largest);
        turned(mist, new Vector3f(), new Vector3f(0, 0, 360));
        mist.update(DragBlock.class).input("drag", 1.6f);
        mist.update(TurbulenceBlock.class).input("strength", 0.7f).input("frequency", 0.6f);
        var output = cold(quad(mist, soft(oneOf(picture("smoke_puff"), 2, 2), 0.8f), GLOWS));
        brighten(output, lerp(0.8f, 0.3f, lived()));
        waxes(output, "alpha", 0, 0, 0.1f, alpha, 0.5f, alpha * 0.5f, 1, 0);
        overLife(output, "size", 0.4f, 1).input("curve", slowing());
    }

    /** Thin arcs of cold that the second one leaves, turning around where it hit. */
    private void curls() {
        var curls = burst("curls", 8, 4, SECOND);
        stands(curls, times(blow(), 1.03f));
        lives(curls, 0.55f, 0.85f);

        var arcs = cold(quad(curls, around(dissolves(picture("shock_ring"), "mist_strands", 4, 2), 1), GLOWS)).called("arcs");
        with(arcs.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", unit(sum(UP, random(new Vector3f(-0.5f), new Vector3f(0.5f)))));
        change(arcs, "angle", Composition.OVERWRITE, vec3(0f, 0f, sum(random(0f, 360f), times(get("age"), 430f))));
        large(arcs, times(radius(1), times(random(0.55f, 1.1f), lerp(0.4f, 1f, settles(lived())))));
        data(arcs, lerp(0.45f, 1.05f, smoothstep(0.2f, 1f, lived())), 0f);
    }

    /** The third stays where it hit and shines out of there until everything breaks. Slowly, or it would only add to the flash. */
    private void spear() {
        var beams = burst("beams", 16, 8, THIRD);
        stands(beams, blow());
        var main = isLess(count(), 0.5f);
        change(beams.starter(), "direction", Composition.OVERWRITE, unit(either(main, vec3(1f, 0.3f, -0.15f), sum(vec3(1f, 0.2f, -0.2f), random(new Vector3f(-0.35f, -0.4f, -0.4f), new Vector3f(0.35f, 0.6f, 0.4f))))));
        lives(beams, BREAKS - THIRD);
        var output = cold(ray(beams, "beams", either(main, 2.4f, random(0.8f, 2f)), either(main, 9f, random(3f, 9f)), false));
        change(output, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.7f, 0.1f), either(main, 0.6f, random(0.1f, 0.33f))));

        var heart = burst("heart of it", 1, 1, THIRD);
        stands(heart, times(blow(), 1.01f));
        lives(heart, BREAKS - THIRD);
        for (var name : new String[]{"light:star", "cracks_burst", "light:lens_streak"}) {
            var shines = cold(name.startsWith("light") ? quad(heart, name, GLOWS) : quad(heart, picture(name), GLOWS));
            large(shines, radius(name.endsWith("lens_streak") ? 3 : name.endsWith("star") ? 0.36f : 0.5f));
            if (name.endsWith("streak")) thin(shines);
            change(shines, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.9f, 0.05f), name.endsWith("star") ? 0.28f : 0.13f));
        }
        var cracks = dissolves(picture("cracks_burst"), "noise_value", 3, 3);
        cracks.main.texture.tiling(1.6f, 1.6f);
        cracks.main.texture.offset.set(-0.3f, -0.3f);
        cracks.main.texture.wrap(KilaTexture.Wrap.CLIP, KilaTexture.Wrap.CLIP);
        cracks.dissolve.direction = KilaDissolve.Direction.RADIAL;
        cracks.dissolve.directionInvert = true;
        cracks.dissolve.directionWeight = 0.8f;
        var web = cold(mesh(heart, "vfx/shell", cracks, GLOWS).called("cracks"));
        aims(web, wayToBlow());
        change(web, SetAttributeBlock.Position.class, Composition.OVERWRITE, ground(0));
        large(web, radius(2.005f));
        data(web, lerp(0.8f, 0f, settles(smoothstep(0f, 0.5f, lived()))), 0f);
        change(web, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.9f, 0.05f), 0.18f));
    }

    // ---- stones -------------------------------------------------------------------------------

    /** Slabs of the ground, thrown up along the rim. */
    private void slabs(String name, int count, float moment, float strength) {
        var slabs = burst(name, 256, count, moment);
        shaped(slabs, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0f);
        var out = times(get("position"), vec3(1f, 0f, 1f));
        flies(slabs, sum(times(out, random(0.4f * strength, 3.2f * strength)), random(new Vector3f(-0.4f, 0.8f * strength, -0.4f), new Vector3f(0.4f, 3.4f * strength, 0.4f))));
        change(slabs.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), times(radius(1), random(0.99f, 1.07f))), ground(0.12f)));
        change(slabs.starter(), SetAttributeBlock.Lifetime.class, Composition.OVERWRITE, minus(ENDS + 0.5f - moment, random(0f, 1.4f)));
        mostly(slabs.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, 0.14f, 0.7f);
        slabs.start(SetAttributeBlock.Scale.class).between(new Vector3f(1, 0.1f, 0.22f), new Vector3f(1, 0.2f, 0.7f));
        slabs.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        slabs.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.09f, 0.09f, 0.095f, 1, 1), new HDRColor(0.24f, 0.24f, 0.25f, 1, 1));
        slabs.update(GravityBlock.class);
        slabs.update(CollideBlocksBlock.class).option(Contact.RADIUS, Contact.BOX).input("bounce", 0.2f).input("friction", 0.5f);
        slabs.update(SpinBlock.class).input("min", 120f).input("max", 620f);
        slabs.update(ComeToRestBlock.class);
        var output = mesh(slabs, "cube", lit(0.4f, 0.3f), SOLID).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        waxes(output, "size", 0, 1, 0.92f, 1, 1, 0);
    }

    private void rubble() {
        slabs("rim", 110, 0.15f, 0.25f);
        slabs("slabs", 130, OPENS, 1);
        slabs("more slabs", 60, BREAKS, 1.3f);
    }

    // ---- the end ------------------------------------------------------------------------------

    private void breaks() {
        var flash = burst("flash", 1, 1, BREAKS);
        lives(flash, 0.55f);
        flash.tells(TriggerBlock.BIRTH, "OnBreaking", shakes(4, 0.9f, 56), sounds("block.glass.break", 2, 0.4f, 0.5f), sounds("item.shield.break", 1.6f, 0.5f, 0.6f), sounds("entity.generic.explode", 0.9f, 1.1f, 1.3f),
                with(flares("radial_blur", 0.45f, 64, 0, 1, 0.4f, 0.7f, 1, 0), "Strength", 0, 0.2f, 1, 0.03f), with(flares("rgb_shift", 0.5f, 64, 0, 1, 1, 0), "Amount", 0, 0.006f, 1, 0.0005f));
        stands(flash, times(blow(), 0.7f));
        for (var name : new String[]{"light:glow", "light:star", "light:lens_streak"}) {
            var output = cold(quad(flash, name, GLOWS));
            large(output, radius(name.endsWith("lens_streak") ? 8 : name.endsWith("glow") ? 5 : 2));
            if (name.endsWith("streak")) thin(output);
            waxes(output, "alpha", 0, name.endsWith("glow") ? 0.4f : 1, 0.12f, name.endsWith("glow") ? 0.1f : 0.6f, 0.35f, 0.03f, 1, 0);
        }

        // long ones, out of where it was struck
        var shards = burst("long shards", 128, 90, BREAKS + 0.05f);
        shaped(shards, VFXShapes.SPHERE, "radius", 1f, "thickness", 0f);
        change(shards.starter(), "direction", Composition.OVERWRITE, unit(sum(get("direction"), times(wayToBlow(), random(-0.2f, 0.5f)))));
        stands(shards, sum(blow(), times(get("direction"), random(0.4f, 2.4f))));
        flies(shards, times(get("direction"), random(1f, 8f)));
        lives(shards, 0.3f, 1.1f);
        mostly(shards.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, 0.3f, 1.5f);
        shards.start(SetAttributeBlock.Scale.class).between(new Vector3f(0.06f, 0.02f, 1), new Vector3f(0.22f, 0.04f, 1));
        shards.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.05f, 0.08f, 0.14f, 0.8f, 1), new HDRColor(0.75f, 0.86f, 1, 0.7f, 1));
        with(shards.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", get("direction"), "up", random(new Vector3f(-1), new Vector3f(1)));
        shards.update(DragBlock.class).input("drag", 3);
        shards.update(GravityBlock.class).input("force", new Vector3f(0, -3, 0));
        shards.update(SpinBlock.class).input("min", 10f).input("max", 160f);
        waxes(mesh(shards, "vfx/ice_spike", plain(), COVERS), "size", 0, 0.5f, 0.1f, 1, 0.7f, 1, 1, 0);

        var wave = burst("wave in the air", 1, 1, BREAKS);
        lives(wave, 0.8f);
        stands(wave, ground(0));
        fringe(wave, times(radius(2), lerp(1f, 1.6f, settles(lived()))), times(minus(1f, smoothstep(0f, 0.8f, lived())), 0.55f), 4);
        var dust = dissolves(picture("dust_ring"), "mist_strands", 1, 1);
        dust.dissolve.texture.channel = KilaTexture.Channel.A;
        dust.dissolve.texture.polar = true;
        dust.dissolve.texture.rotation = 90;
        dust.dissolve.texture.tiling(9, 0.5f).scroll(0, -0.4f);
        dust.dissolve.softness = 0.8f;
        var ring = cold(painted(wave, dust, GLOWS, 1.2f, times(radius(2.8f), lerp(1f, 1.9f, settles(lived()))))).called("frost blown away");
        waxes(ring, "alpha", 0, 0.22f, 1, 0.1f);
        data(ring, lerp(0.3f, 1f, lived()), 0f);

        var air = burst("cold air", 128, 70, BREAKS);
        shaped(air, VFXShapes.CIRCLE, "radius", 1f);
        flies(air, sum(times(get("position"), vec3(3.5f, 0f, 3.5f)), random(new Vector3f(-0.4f, 0.1f, -0.4f), new Vector3f(0.4f, 1.3f, 0.4f))));
        change(air.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.95f)), ground(0.5f)));
        lives(air, 1, 3);
        cloud(air, 1.4f, 3.4f, 0.16f);

        var glitter = burst("glitter", 1024, 620, BREAKS);
        shaped(glitter, VFXShapes.SPHERE, "radius", 1f, "thickness", 0.1f);
        flies(glitter, sum(times(get("position"), random(1f, 6f)), random(new Vector3f(-1, 0, -1), new Vector3f(1, 3, 1))));
        change(glitter.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.95f)), ground(0)));
        put(glitter.start(KillBlock.class), "condition", isLess(part(get("position"), "g"), GROUND));
        lives(glitter, 0.8f, 3);
        glitter.update(GravityBlock.class).input("force", new Vector3f(0, -2.4f, 0));
        glitter.update(DragBlock.class).input("drag", 1.6f);
        cold(twinkles(glitter, 0.03f, 0.13f));
    }

    private void lights() {
        var fire = burst("light of the fire", 1, 1, 0.1f);
        lives(fire, BREAKS);
        stands(fire, sum(heart(), new Vector3f(1.4f, 1.4f, 2.4f)));
        var flickers = sum(1f, times(part(shaking(new Vector3f(-1), new Vector3f(1)), "r"), 0.06f));
        var warm = hot(light(fire, radius(3), times(times(unless(frozen()), flickers), sum(4f, sum(times(during(OPENS, 0.08f, BREAKS, 0.1f), 9f), times(during(OPENS, 0.05f, OPENS + 0.1f, 0.8f), 30f))))));
        change(warm, SetAttributeBlock.Color.class, Composition.MULTIPLY, vec3(1f, 1.06f, 1.35f));

        var ice = burst("light of the ice", 1, 1, FIRST);
        lives(ice, BREAKS + 3 - FIRST);
        // from high above, or it would be white under the shield and dark around it
        stands(ice, sum(times(blow(), 0.5f), new Vector3f(0, 9, 0)));
        var light = light(ice, radius(6), sum(times(frozen(), times(minus(1f, smoothstep(BREAKS, BREAKS + 3, effectTime())), 110f)),
                sum(times(struck(), 330f), times(during(BREAKS, 0.03f, BREAKS + 0.05f, 0.7f), 700f))));
        cold(light);
        change(light, SetAttributeBlock.Color.class, Composition.MULTIPLY, vec3(1.25f, 1.01f, 0.97f));
    }
}
