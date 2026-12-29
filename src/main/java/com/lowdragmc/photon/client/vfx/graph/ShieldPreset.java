package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDepth;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaFresnel;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaLayer;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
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
    private static final String RADIUS = "radius", FIRE = "fire", ICE = "ice", FROM = "struckFrom";
    private static final float FLARES = 0.75f, OPENS = 1.5f, FIRST = 3.2f, SECOND = 4.4f, THIRD = 6.3f, BREAKS = 7.8f, ENDS = 11.5f, FLIGHT = 0.3f;
    private static final HDRColor HOT = new HDRColor(1, 0.47f, 0.18f, 1, 3.2f), COLD = new HDRColor(0.36f, 0.62f, 1, 1, 1.8f);

    private ShieldPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new ShieldPreset(graph);
        preset.ring();
        preset.charge();
        preset.shield();
        preset.glass();
        preset.blows();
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
        return unit(place(FROM, new Vector3f(6, 3.4f, 4.6f)));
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
            material.dissolve.directionWeight = 0.88f;
            material.dissolve.softness = 0.03f;
            var output = painted(ring, material, i == 0 ? COVERS : GLOWS, 1.2f, radius(2.84f)).called(i == 0 ? "burnt" : "burning");
            data(output, lerp(1.02f, i == 0 ? 0.88f : 0.92f, open), 0f);
            if (i == 0) {
                output.block(SetAttributeBlock.Color.class).input("value", new HDRColor(0.02f, 0.018f, 0.018f, 0.95f, 1));
                change(output, "alpha", Composition.MULTIPLY, comesAndGoes(0.2f, 1.5f));
            } else {
                hot(output);
                change(output, "alpha", Composition.MULTIPLY, times(times(unless(frozen()), 0.9f), during(0, 0.2f, OPENS + 2, 3)));
            }
        }
    }

    private void charge() {
        var sweep = burst("sweep", 2, 2, 0.05f);
        lives(sweep, 0.6f, 0.8f);
        stands(sweep, ground(0.12f));
        change(sweep.starter(), "angle", Composition.OVERWRITE, vec3(0f, 0f, times(count(), 180f)));
        change(sweep.updater(), "angle", Composition.OVERWRITE, vec3(0f, 0f, sum(times(count(), 180f), times(times(lived(), minus(2f, lived())), -290f))));
        var slash = quad(sweep, "magic:slash", GLOWS);
        faces(slash, OrientBlock.GROUND);
        large(slash, radius(2.25f));
        hot(slash);
        waxes(slash, "alpha", 0, 0, 0.15f, 1, 0.6f, 0.8f, 1, 0);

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
        for (var name : new String[]{"light:glow", "light:burst", "light:lens_streak"}) {
            var output = quad(opens, name, GLOWS);
            large(output, radius(name.endsWith("glow") ? 3.4f : 2.6f));
            hot(output);
            waxes(output, "alpha", 0, 1, 0.25f, 0.8f, 1, 0);
        }
    }

    // ---- the shield ---------------------------------------------------------------------------

    private static KilaMaterial rim(float power) {
        var material = picture("noise_value");
        material.main.texture.texture = KilaTextures.WHITE;
        material.fresnel.setEnable(true);
        material.fresnel.mode = KilaFresnel.Mode.FADE_CENTER;
        material.fresnel.power = power;
        return material;
    }

    private static KilaMaterial flames() {
        var material = surface("noise_value", 9, 0.9f);
        material.additive = 0.25f;
        material.backFacesFirst = true;
        material.main.texture.scroll(0.04f, 0.42f);
        ramp(material, 0x00301810, 0x30604838, 0xB0C0B0A0, 0xFFFFFFFF);
        material.layer.setEnable(true);
        material.layer.blend = KilaLayer.Blend.MULTIPLY;
        material.layer.texture.texture = MaterialLibrary.texture("noise_wisps");
        material.layer.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
        material.layer.texture.tiling(5, 0.7f).scroll(-0.05f, 0.6f);
        material.layer.strength.value = 0.45f;
        dissolves(material, "noise_value", 8, 0.7f);
        material.dissolve.texture.scroll(-0.03f, 0.55f);
        material.dissolve.direction = KilaDissolve.Direction.V;
        material.dissolve.directionInvert = true;
        material.dissolve.directionWeight = 0.62f;
        material.dissolve.softness = 0.3f;
        material.distortion.setEnable(true);
        material.distortion.texture.tiling(4, 1).scroll(0, 0.4f);
        material.distortion.strength.value = 0.05f;
        // and where it stands on whatever there is
        material.depth.setEnable(true);
        material.depth.soft = false;
        material.depth.contactWidth.value = 0.55f;
        material.depth.contactStrength.value = 1.4f;
        material.depth.contactColor = new HDRColor(1, 0.9f, 0.75f, 1, 1.6f);
        material.depth.contactMode = KilaDepth.ContactMode.ADD;
        material.depth.contactPower = 2.2f;
        material.depth.contactFollowsShape = false;
        return material;
    }

    /** Runs away from where it was struck. */
    private static KilaMaterial ice() {
        var material = surface("noise_value", 0.55f, 7);
        material.main.texture.polar = true;
        material.main.texture.scroll(-0.16f, 0.01f);
        material.backFacesFirst = true;
        ramp(material, 0x00203060, 0x10304880, 0x50709CE0, 0xC0D0E8FF, 0xFFFFFFFF);
        material.layer.setEnable(true);
        material.layer.blend = KilaLayer.Blend.MULTIPLY;
        material.layer.texture.texture = MaterialLibrary.texture("noise_value");
        material.layer.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
        material.layer.texture.tiling(2.4f, 2.4f).scroll(0.03f, 0.04f);
        material.layer.strength.value = 0.8f;
        material.distortion.setEnable(true);
        material.distortion.strength.value = 0.09f;
        return material;
    }

    private void shield() {
        var shield = burst("shield", 1, 1, OPENS);
        lives(shield, BREAKS - OPENS + 0.05f);
        stands(shield, ground(0));
        var grown = lerp(0.55f, 1f, minus(1f, times(minus(1f, smoothstep(0f, 0.35f, get("age"))), minus(1f, smoothstep(0f, 0.35f, get("age")))))).called("Grows");
        var fresh = minus(1f, smoothstep(0.1f, 1.1f, get("age"))).called("Fresh");

        var flames = mesh(shield, "vfx/dome", flames(), BURNS).called("flames");
        aims(flames, new Vector3f(0, -1, 0));
        change(flames, SetAttributeBlock.Position.class, Composition.ADD, times(UP, times(radius(1), grown)));
        large(flames, 1f);
        scaled(flames, times(vec3(radius(2), radius(2), radius(1)), grown));
        hot(flames);
        data(flames, lerp(0.7f, 0.25f, fresh), 0f);
        change(flames, "alpha", Composition.MULTIPLY, unless(frozen()));

        var edge = mesh(shield, "vfx/shell", rim(5), GLOWS).called("rim of fire");
        large(edge, times(radius(2), grown));
        hot(edge);
        change(edge, "alpha", Composition.MULTIPLY, times(unless(frozen()), lerp(0.4f, 1f, fresh)));

        for (int i = 0; i < 2; i++) {
            var cold = mesh(shield, "vfx/shell", i == 0 ? ice() : rim(2.6f), GLOWS).called(i == 0 ? "ice" : "rim of ice");
            if (i == 0) aims(cold, wayToBlow());
            large(cold, radius(2));
            cold(cold);
            change(cold, "alpha", Composition.MULTIPLY, times(frozen(), i == 0 ? sum(0.42f, times(struck(), 0.35f)) : sum(0.5f, times(struck(), 0.5f))));
            if (i == 0) brighten(cold, sum(1f, times(struck(), 0.7f)));
        }
    }

    /** What the shield is once the third blow has cracked it, piece by piece. */
    private void glass() {
        var shell = new BrokenModelSource(model("vfx/shell"), 150).setSeed(5).setUneven(0.55f).setGathered(0.4f, new Vector3f(0, 0, 0.5f)).setInside(BrokenModelSource.Inside.Hollow, 1);
        var glass = burst("glass", 256, 256, THIRD);
        put(glass.start(PositionPieceBlock.class).input("mesh", new MeshValue(shell)), "size", times(vec3(1f, 1f, 1f), radius(2)));
        var look = graph.node(RotationNode.class).option(RotationNode.FROM, RotationNode.LOOK);
        turnsAbout(glass, 0f, new Value(with(look, "forward", wayToBlow(), "up", UP), "rotation"));
        change(glass.starter(), SetAttributeBlock.Position.class, Composition.ADD, ground(0));
        put(glass.start(KillBlock.class), "condition", isLess(part(get("position"), "g"), GROUND - 0.25f));
        lives(glass, 0.7f, 2.2f);
        change(glass.starter(), SetAttributeBlock.Color.class, Composition.OVERWRITE, lerp(new Vector3f(0.3f, 0.55f, 1), new Vector3f(0.62f, 0.42f, 1), random(0f, 1f)));
        change(glass.starter(), SetAttributeBlock.Color.class, Composition.MULTIPLY, times(vec3(1f, 1f, 1f), random(0.4f, 1.6f)));

        glass.update(GravityBlock.class).input("force", new Vector3f(0, -3.4f, 0));
        glass.update(DragBlock.class).input("drag", 1.3f);
        glass.update(SpinBlock.class).input("min", 60f).input("max", 420f);
        var out = unit(minus(get("position"), times(blow(), 0.4f)));
        with(glass.update(HoldTogetherBlock.class).option(HoldTogetherBlock.STANDS, HoldTogetherBlock.NOTHING), "loosen", isLess(BREAKS, effectTime()), "velocity",
                sum(times(out, random(2.5f, 9f)), random(new Vector3f(-1, 0, -1), new Vector3f(1, 3, 1))));

        var material = picture("noise_value");
        material.main.texture.texture = KilaTextures.WHITE;
        material.additive = 0.6f;
        material.fresnel.setEnable(true);
        material.fresnel.power = 1.5f;
        material.fresnel.color = new HDRColor(0.6f, 0.8f, 1, 1, 1.3f);
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = 0.08f;
        material.shading.wrap = 0;
        var output = mesh(glass, shell, material, BURNS).option(MeshOutputContext.MESH_BY, MeshOutputContext.PIECE);
        var loose = smoothstep(BREAKS - 0.02f, BREAKS + 0.02f, effectTime());
        var near = minus(1f, smoothstep(0.1f, 1.1f, over(length(minus(get("position"), blow())), radius(1))));
        change(output, "alpha", Composition.MULTIPLY, lerp(times(sum(0.04f, times(near, 0.4f)), random(0.2f, 1f)), 0.5f, loose));
        waxes(output, "size", 0, 1, 0.55f, 0.95f, 1, 0);
    }

    // ---- what strikes it ----------------------------------------------------------------------

    private static KilaMaterial crystal() {
        var material = picture("noise_value");
        material.main.texture.texture = MaterialLibrary.texture("ice");
        material.additive = 0.25f;
        material.color = new HDRColor(0.65f, 0.65f, 0.65f, 1, 1);
        material.fresnel.setEnable(true);
        material.fresnel.power = 1.8f;
        material.fresnel.color = new HDRColor(0.6f, 0.75f, 0.9f, 1, 1);
        return material;
    }

    private void blows() {
        var flying = graph.system().named("blows").capacity(8).world();
        for (var moment : new float[]{FIRST, SECOND, THIRD}) flying.spawn(SpawnBurstBlock.class).input("count", 1).input("time", moment - FLIGHT);
        lives(flying, FLIGHT);
        var from = place(FROM, new Vector3f(6, 3.4f, 4.6f));
        var begins = times(vec3(part(from, "r"), 0f, part(from, "b")), 1f);
        change(flying.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(lerp(sum(begins, new Vector3f(0, 0.6f, 0)), blow(), lived()), times(UP, times(times(lived(), minus(1f, lived())), 2.4f))));
        var arc = quad(flying, "magic:slash", GLOWS);
        faces(arc, OrientBlock.CAMERA_PLANE);
        large(arc, 2.4f);
        cold(arc);
        change(arc, "angle", Composition.OVERWRITE, vec3(0f, 0f, times(lived(), -260f)));
        cold(quad(flying, "light:glow", GLOWS)).block(SetAttributeBlock.Size.class).input("value", 1.7f);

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
        for (var name : new String[]{"light:glow", "light:star", "light:lens_streak", "light:burst"}) {
            var output = cold(quad(hit, name, GLOWS));
            large(output, radius(name.endsWith("glow") ? 0.8f : name.endsWith("lens_streak") ? 2.2f : 1f));
            waxes(output, "alpha", 0, 1, 0.15f, 0.6f, 1, 0);
            waxes(output, "size", 0, 0.6f, 0.15f, 1, 1, 0.5f);
        }

        // ice shoots out of where it hit, as a flower
        var crystals = answer("crystals", 256);
        flying.trigger(TriggerBlock.DEATH, crystals).input("count", 58);
        stands(crystals, blow());
        shaped(crystals, VFXShapes.SPHERE, "radius", 1f, "thickness", 0f);
        change(crystals.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("direction"), 1f), times(wayToBlow(), random(0f, 0.8f)))));
        stands(crystals, sum(blow(), times(get("direction"), 0.12f)));
        lives(crystals, 0.35f, 1);
        crystals.start(SetAttributeBlock.Size.class).onTheWay(0.8f, 2.1f);
        with(crystals.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", get("direction"), "up", random(new Vector3f(-1), new Vector3f(1)));
        var spikes = cold(mesh(crystals, "vfx/ice_spike", crystal(), BURNS));
        var shot = envelope(EnvelopeNode.LIFE, 0f, 0.12f, 1f, 0.55f);
        scaled(spikes, times(vec3(0.16f, 0.16f, 1f), shot));
        change(spikes, "alpha", Composition.MULTIPLY, times(shot, 0.85f));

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

    /** The third stays where it hit and shines out of there until everything breaks. */
    private void spear() {
        var beams = burst("beams", 16, 11, THIRD);
        stands(beams, blow());
        change(beams.starter(), "direction", Composition.OVERWRITE, unit(sum(times(wayToBlow(), either(isLess(count(), 8f), 1f, -0.7f)), random(new Vector3f(-0.55f, -0.35f, -0.55f), new Vector3f(0.55f, 0.55f, 0.55f)))));
        lives(beams, BREAKS - THIRD);
        var output = cold(ray(beams, random(0.5f, 1.9f), random(3f, 9f), false));
        change(output, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.06f, 0.1f), times(random(0.25f, 0.8f), lerp(1f, 0.35f, lived()))));

        var heart = burst("heart of it", 1, 1, THIRD);
        stands(heart, times(blow(), 1.01f));
        lives(heart, BREAKS - THIRD);
        for (var name : new String[]{"light:star", "light:burst", "light:lens_streak"}) {
            var shines = cold(quad(heart, name, GLOWS));
            large(shines, radius(name.endsWith("lens_streak") ? 1.6f : 0.85f));
            change(shines, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.05f, 0.05f), lerp(1f, 0.55f, lived())));
        }
        var cracks = dissolves(picture("cracks_web"), "noise_value", 3, 3);
        cracks.main.texture.tiling(2.9f, 2.9f);
        cracks.main.texture.offset.set(-0.95f, -0.95f);
        cracks.main.texture.wrap(KilaTexture.Wrap.CLIP, KilaTexture.Wrap.CLIP);
        cracks.dissolve.direction = KilaDissolve.Direction.RADIAL;
        cracks.dissolve.directionInvert = true;
        cracks.dissolve.directionWeight = 0.8f;
        var web = cold(mesh(heart, "vfx/shell", cracks, GLOWS).called("cracks"));
        aims(web, wayToBlow());
        change(web, SetAttributeBlock.Position.class, Composition.OVERWRITE, ground(0));
        large(web, radius(2.005f));
        data(web, lerp(0.85f, 0.2f, minus(1f, times(minus(1f, lived()), minus(1f, lived())))), 0f);
        change(web, "alpha", Composition.MULTIPLY, 0.5f);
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
        mostly(slabs.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, 0.22f, 0.85f);
        slabs.start(SetAttributeBlock.Scale.class).between(new Vector3f(1, 0.16f, 0.3f), new Vector3f(1, 0.34f, 0.75f));
        slabs.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        slabs.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.16f, 0.16f, 0.17f, 1, 1), new HDRColor(0.4f, 0.4f, 0.42f, 1, 1));
        slabs.update(GravityBlock.class);
        slabs.update(CollideBlocksBlock.class).option(Contact.RADIUS, Contact.BOX).input("bounce", 0.2f).input("friction", 0.5f);
        slabs.update(SpinBlock.class).input("min", 120f).input("max", 620f);
        slabs.update(ComeToRestBlock.class);
        var output = mesh(slabs, "pebble", lit(0.4f, 0.3f), SOLID).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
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
        for (var name : new String[]{"light:glow", "light:burst", "light:lens_streak"}) {
            var output = cold(quad(flash, name, GLOWS));
            large(output, radius(name.endsWith("lens_streak") ? 5 : 2.4f));
                        waxes(output, "alpha", 0, 1, 0.15f, 0.8f, 1, 0);
        }

        var wave = burst("wave in the air", 1, 1, BREAKS);
        lives(wave, 0.8f);
        stands(wave, ground(0));
        var shell = cold(mesh(wave, "vfx/shell", rim(8), GLOWS));
        large(shell, times(radius(2), lerp(1f, 1.8f, minus(1f, times(minus(1f, lived()), minus(1f, lived()))))));
        waxes(shell, "alpha", 0, 1, 0.5f, 0.35f, 1, 0);
        var ring = cold(painted(wave, picture("shock_ring"), GLOWS, 1.2f, times(radius(2), lerp(1f, 2, minus(1f, times(minus(1f, lived()), minus(1f, lived())))))));
        waxes(ring, "alpha", 0, 0.7f, 1, 0);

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
        stands(fire, new Vector3f(0, 1.6f, 0));
        var flickers = sum(1f, times(part(shaking(new Vector3f(-1), new Vector3f(1)), "r"), 0.06f));
        hot(light(fire, radius(3), times(times(unless(frozen()), flickers), sum(4f, sum(times(during(OPENS, 0.08f, BREAKS, 0.1f), 9f), times(during(OPENS, 0.05f, OPENS + 0.1f, 0.8f), 30f))))));

        var ice = burst("light of the ice", 1, 1, FIRST);
        lives(ice, BREAKS + 2 - FIRST);
        stands(ice, times(blow(), 0.8f));
        cold(light(ice, radius(3.6f), sum(times(frozen(), times(minus(1f, smoothstep(BREAKS, BREAKS + 1.8f, effectTime())), 14f)),
                times(most(struck(), during(BREAKS, 0.03f, BREAKS + 0.05f, 0.6f)), 40f))));
    }
}
