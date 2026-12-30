package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.ExpNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.EmitterTiming.Value;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideParticlesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.InheritBlock;
import com.lowdragmc.photon.client.vfx.graph.block.JaggedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;

import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import org.joml.Vector3f;

/** A bolt strikes, a ball of light swells and bursts into a thick cloud with fire in it, again and again; each blast pushes away what is left of those before. */
final class BlastsPreset extends SpellPreset {
    private static final String PRESSURE = "pressure", TARGET = "target", MIDDLE = "middle";
    private static final float OVER_GROUND = 1.1f, SMOKE_LASTS = 4.2f;
    private static final HDRColor BLUE = color(0.3f, 0.55f, 1, 1), PINK = color(1, 0.3f, 0.55f, 1), FIRE = color(1, 0.64f, 0.26f, 1), SMOKE = color(0.37f, 0.255f, 0.155f, 1),
            STONE = color(0.95f, 0.88f, 0.7f, 1);
    private static final int[] FLAME = {0xFFB02400, 0xFFFF6A08, 0xFFFFA820, 0xFFFFE070, 0xFFFFFFE0};

    private final VFXSystemBuilder bolts, charges, balls;

    private BlastsPreset(VFXGraph graph) {
        super(graph);
        bolts = answer("bolts", 8);
        charges = answer("charges", 8);
        balls = answer("balls of light", 8);
    }

    static void build(VFXGraph graph) {
        var preset = new BlastsPreset(graph);
        preset.bolts();
        preset.charges();
        preset.balls();
        preset.pressure();
        preset.smoke();
        preset.jets();
        preset.arcs();
        preset.floor();
        preset.sparks();
        preset.flash();
        graph.arrange();
    }

    private VFXSystemBuilder blast(String name, int capacity, int count) {
        var system = answer(name, capacity);
        balls.trigger(TriggerBlock.DEATH, system).input("count", count);
        system.inherit("position");
        return system;
    }

    /** From 1 to 0 over its life, fast at first. */
    private Value fades() {
        return times(minus(1f, lived()), minus(1f, lived()));
    }

    private Value swells() {
        return minus(1f, fades());
    }

    private Value exp(Object of) {
        return value(ExpNode.class, "out", "a", of);
    }

    /** Evenly all around, however many there are. */
    private Value around() {
        var turn = times(count(), 2.39996f);
        return vec3(cosine(turn), 0f, sine(turn)).called("Evenly all around");
    }

    /** Light on whatever is around. */
    private VFXSystemBuilder.Context pool(VFXSystemBuilder system, String name, HDRColor initial, Object wide, Object strong) {
        var material = picture("mask_round");
        material.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
        var pool = painted(system, material, GLOWS, 3, wide).called("light on the ground");
        tint(pool, name, initial);
        change(pool, "alpha", Composition.MULTIPLY, strong);
        return pool;
    }

    // ---- what comes before -------------------------------------------------------------------

    private void bolts() {
        put(bolts.spawn(SpawnPeriodicBlock.class).input("count", 1f).input("first", 0.1f), "period", number("secondsBetween", 1.3f, 1));
        put(shaped(bolts, VFXShapes.CIRCLE, "center", new Vector3f(0, GROUND + OVER_GROUND, 0)).called("Where it strikes"), "radius", number("reach", 4, 1));
        put(custom(bolts.start(SetAttributeBlock.Any.class), TARGET, "Vec3"), "value", get("position"));
        put(custom(bolts.start(SetAttributeBlock.Any.class), "from", "Vec3"), "value", vec3(either(chance(0.5f), -13f, 13f), random(0.4f, 1.4f), random(-4f, 4f)));
        change(bolts.starter(), SetAttributeBlock.Position.class, Composition.ADD, get("from", "Vec3"));
        flies(bolts, times(get("from", "Vec3"), -1 / 0.2f));
        lives(bolts, 0.2f);
        var streak = quad(bolts, "light:streak", GLOWS);
        faces(streak, OrientBlock.VELOCITY);
        large(streak, 1f);
        scaled(streak, new Vector3f(0.55f, 7, 1));
        tint(streak, "boltColor", BLUE);
        change(streak, SetAttributeBlock.Color.class, Composition.MULTIPLY, new HDRColor(1, 1, 1, 1, 5));
        var halo = quad(bolts, "light:glow", GLOWS);
        large(halo, 1.8f);
        tint(halo, "boltColor", BLUE);
        pool(bolts, "boltColor", BLUE, 6f, 0.35f);
    }

    private void charges() {
        bolts.trigger(TriggerBlock.DEATH, charges).input("count", 1);
        charges.start(InheritBlock.class).option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, TARGET).option(AttributeOption.TYPE, "Vec3");
        stands(charges, get(TARGET, "Vec3"));
        lives(charges, 0.18f);
        var core = quad(charges, "light:orb", GLOWS);
        large(core, lerp(1.6f, 0.5f, lived()));
        tint(core, "boltColor", BLUE);
        change(core, SetAttributeBlock.Color.class, Composition.MULTIPLY, new HDRColor(1, 1, 1, 1, 4));
        pool(charges, "boltColor", BLUE, lerp(3f, 8f, swells()), 1.1f);
        light(charges, 8f, lerp(4f, 14f, lived())).block(SetAttributeBlock.Color.class).input("value", BLUE);
    }

    private void balls() {
        charges.trigger(TriggerBlock.DEATH, balls).input("count", 1);
        balls.inherit("position");
        lives(balls, 0.24f);
        var size = lerp(1.6f, 4.4f, swells());

        var core = ramp(picture("mask_round"), 0xFFFF1A08, 0xFFFF4A08, 0xFFFF9018, 0xFFFFD848, 0xFFFFFFC8);
        core.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
        core.ramp.intensity = 1.1f;
        core.alphaSharpen = 2.4f;
        large(order(quad(balls, core, COVERS).called("core"), 3), times(size, 0.95f));

        var skin = surface("noise_wisps", 2, 1);
        skin.main.texture.scroll(0.6f, 0.9f);
        skin.fresnel.setEnable(true);
        skin.fresnel.power = 1.8f;
        skin.fresnel.color = color(1, 0.22f, 0.75f, 1.5f);
        skin.doubleSided = false;
        var outer = order(mesh(balls, "vfx/ball", skin, GLOWS).called("skin"), 2);
        large(outer, size);
        change(outer, SetAttributeBlock.Color.class, Composition.OVERWRITE, new HDRColor(0.75f, 0.35f, 1, 1, 0.9f));
        var veil = plain();
        var inner = order(mesh(balls, "vfx/ball", veil, COVERS).called("veil"), 0);
        large(inner, times(size, 0.99f));
        change(inner, SetAttributeBlock.Color.class, Composition.OVERWRITE, new HDRColor(0.95f, 0.12f, 0.45f, 0.42f, 1));

        var glow = quad(balls, "light:glow", GLOWS);
        large(glow, 15f);
        tint(glow, "ballColor", PINK);
        change(glow, "alpha", Composition.MULTIPLY, 0.22f);
        pool(balls, "ballColor", PINK, 15f, 0.35f);
        light(balls, 13f, 20f).block(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.35f, 0.4f, 1, 1));
    }

    private static KilaMaterial plain() {
        var material = picture("glow_soft");
        material.main.texture.texture = KilaTextures.WHITE;
        material.doubleSided = false;
        return material;
    }

    private static VFXSystemBuilder.Context order(VFXSystemBuilder.Context output, int order) {
        return output.look(look -> look.setOrderInLayer(order));
    }

    // ---- the blast ---------------------------------------------------------------------------

    /** Is where the latest blast was for as long as it pushes. */
    private void pressure() {
        var pressure = blast(PRESSURE, 1, 1);
        lives(pressure, 0.3f);
        var ring = painted(pressure, picture("shock_ring"), GLOWS, 3, lerp(2f, 13f, swells())).called("ring on the ground");
        tint(ring, "boltColor", BLUE);
        change(ring, "alpha", Composition.MULTIPLY, times(fades(), 1.4f));
    }

    private void smoke() {
        var puffs = blast("puffs", 512, 60);
        var out = around();
        put(custom(puffs.start(SetAttributeBlock.Any.class), "column", "Float").called("In the column, or in the ring at its foot"), "value", either(chance(0.46f), 1f, 0f));
        put(custom(puffs.start(SetAttributeBlock.Any.class), "high", "Float").called("How far up the column"), "value", random(0f, 1f));
        var column = isLess(0.5f, get("column", "Float"));
        var high = get("high", "Float");
        var wide = lerp(2.2f, 6.5f, smoothstep(0.35f, 0.75f, high)).called("Wide at its top");
        flies(puffs, either(column, sum(times(out, times(wide, random(0.1f, 1f))), vec3(0f, lerp(2f, 13f, high), 0f)), sum(times(out, either(chance(0.72f), random(9f, 11f), random(1f, 8f))), vec3(0f, random(-1f, 0.6f), 0f))));
        change(puffs.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, either(column, lerp(1.7f, 2.6f, high), random(1.6f, 2.25f)));
        lives(puffs, SMOKE_LASTS * 0.8f, SMOKE_LASTS);
        puffs.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        put(custom(puffs.start(SetAttributeBlock.Any.class), "hot", "Float").called("How much fire is in it"), "value", random(0.35f, 1f));

        var blast = graph.node(OtherParticleNode.class).option(SystemReference.SYSTEM, PRESSURE).option(AttributeOption.ATTRIBUTE, "position");
        var away = minus(get("position"), new Value(blast, "value"));
        var strength = times(times(minus(1f, smoothstep(1.2f, 5f, length(away))), smoothstep(0.4f, 0.6f, get("age"))), either(new Value(blast, "exists"), 28f, 0f)).called("How strongly");
        put(puffs.update(ForceBlock.class).called("Pushed by later blasts"), "force",
                times(times(unit(sum(times(away, new Vector3f(1, 0.15f, 1)), new Vector3f(0, 0.01f, 0))), strength), number("push", 1, 1)));
        puffs.update(DragBlock.class).input("drag", 3.1f);
        puffs.update(GravityBlock.class).input("force", new Vector3f(0, 0.4f, 0));
        puffs.update(CollideParticlesBlock.class).input("bounce", 0f).input("strength", 0.06f).input("most", 10);
        puffs.update(CollideBlocksBlock.class).input("bounce", 0f).input("friction", 0.1f);

        // they swell at once and hardly any more after that, and shrink away in the end
        var grown = times(lerp(0.35f, 1f, minus(1f, exp(times(get("age"), -9f)))),
                lerp(1f, 0.55f, smoothstep(0.72f, 1f, lived()))).called("Grown");
        var body = mesh(puffs, "puff", cloud(), SOLID).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).called("smoke");
        change(body, "size", Composition.MULTIPLY, grown);
        tint(body, "smokeColor", SMOKE);
        change(body, SetAttributeBlock.Color.class, Composition.MULTIPLY, lerp(new Vector3f(0.75f), new Vector3f(1.2f), random(0f, 1f)));
        data(body, smoothstep(0.74f, 1f, lived()));

        var burning = ramp(picture("noise_value"), FLAME);
        burning.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT).tiling(1.4f, 1.4f).scroll(0, 0.15f);
        burning.ramp.intensity = 1.5f;
        burning.doubleSided = false;
        burning.alphaClip = 0.5f;
        dissolves(burning, "noise_value", 1.7f, 1.7f);
        burning.dissolve.texture.offset.set(0.37f, 0.61f);
        burning.dissolve.softness = 0.03f;
        burning.dissolve.edge = KilaDissolve.Edge.REPLACE;
        var fire = mesh(puffs, "puff", burning, SOLID).called("fire in it");
        change(fire, "size", Composition.MULTIPLY, times(grown, 1.012f));
        data(fire, lerp(1f, 0.44f, times(get("hot", "Float"), minus(1f, smoothstep(0.05f, 1.5f, get("age"))))), 0.05f);
        burns(fire, "fireColor", color(1, 0.22f, 0.02f, 1.6f));
    }

    private static KilaMaterial cloud() {
        var material = picture("puff_folds");
        material.worldLight = true;
        material.doubleSided = false;
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = 0.5f;
        material.shading.wrap = 0.6f;
        material.lit.setEnable(true);
        material.alphaClip = 0.5f;
        var goes = material.dissolve;
        goes.setEnable(true);
        goes.texture.texture = MaterialLibrary.texture("noise_value");
        goes.texture.tiling(1.2f, 1.2f);
        goes.progress.value = 0;
        goes.progress.bindCustom(0, 0, 1);
        goes.softness = 0.02f;
        goes.edgeWidth.value = 0;
        return material;
    }

    private void jets() {
        var jets = blast("jets", 64, 13);
        lives(jets, 0.2f, 0.42f);
        var way = unit(vec3(random(-1f, 1f), random(0.5f, 1.8f), random(-1f, 1f)));
        change(jets.starter(), "direction", Composition.OVERWRITE, way);
        change(jets.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, random(5f, 9.5f));
        var flame = oneOf(ramp(picture("flame_tongues"), FLAME), 4, 1);
        flame.ramp.intensity = 1.5f;
        dissolves(flame, "noise_value", 1, 0.6f);
        flame.dissolve.softness = 0.08f;
        var output = quad(jets, flame, COVERS);
        faces(output, OrientBlock.DIRECTION);
        scaled(output, vec3(0.3f, swells(), 1f));
        change(output, SetAttributeBlock.Position.class, Composition.ADD, times(get("direction"), times(times(get("size"), swells()), 0.46f)));
        data(output, smoothstep(0.35f, 1f, lived()), 0f);

        var bits = blast("burning bits", 512, 70);
        lives(bits, 0.5f, 1.5f);
        flies(bits, times(unit(vec3(random(-1f, 1f), random(0.1f, 1.3f), random(-1f, 1f))), random(4f, 15f)));
        change(bits.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, random(0.08f, 0.3f));
        bits.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        bits.update(GravityBlock.class).input("force", new Vector3f(0, -7, 0));
        bits.update(DragBlock.class).input("drag", 1.6f);
        bits.update(SpinBlock.class).input("max", 600f);
        var bit = mesh(bits, "vfx/chunk", plain(), SOLID);
        large(bit, times(get("size"), minus(1f, lived())));
        change(bit, SetAttributeBlock.Color.class, Composition.OVERWRITE, lerp(new Vector3f(3, 1.4f, 0.25f), new Vector3f(1.2f, 0.18f, 0.02f), lived()));
    }

    private void arcs() {
        var arcs = graph.system().named("arcs").strips(48, 20).world();
        balls.trigger(TriggerBlock.DEATH, arcs).input("count", 7);
        put(custom(arcs.start(SetAttributeBlock.Any.class), MIDDLE, "Vec3"), "value", new Value(graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "position")
                .option(GetAttributeNode.FROM, GetAttributeNode.SOURCE), "value"));
        put(arcs.start(SetAttributeBlock.Lifetime.class), "value", each(0.18f, 0.34f));
        change(arcs.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, 0.3f);
        var way = unit(vec3(each(-1f, 1f), each(-0.3f, 1f), each(-1f, 1f)));
        var side = unit(vec3(each(-1f, 1f), each(-0.6f, 1f), each(-1f, 1f)));
        var wide = sum(1.7f, times(get("age"), 8f));
        with(arcs.update(PathBlock.class).option(PathBlock.BOW, PathBlock.ARC), "height", 0.8f, "from", sum(get(MIDDLE, "Vec3"), times(way, wide)),
                "to", sum(get(MIDDLE, "Vec3"), times(side, wide)), "up", sum(way, side));
        arcs.update(JaggedBlock.class).input("rate", 26f).input("amplitude", 0.2f).input("bends", 5f);
        var bands = arcs.output(RibbonOutputContext.class).material(new TextureMaterial(KilaTextures.TRAIL), BlendMode.Preset.ADDITIVE);
        overLife(bands, "size", 1, 0.2f);
        change(bands, SetAttributeBlock.Color.class, Composition.OVERWRITE, new HDRColor(0.35f, 0.72f, 1, 1, 4));
    }

    private Value each(float from, float to) {
        return new Value(graph.node(RandomNode.class).option(Per.OPTION, Per.STRIP).input("min", from).input("max", to), "value");
    }

    /** What the floor was made of: slabs pressed up all around, and pieces that fly. */
    private void floor() {
        var slabs = blast("slabs", 256, 30);
        lives(slabs, 1.7f, 2.6f);
        var out = around();
        change(slabs.starter(), SetAttributeBlock.Position.class, Composition.ADD, sum(times(out, random(2f, 4.2f)), new Vector3f(0, 0.12f - OVER_GROUND, 0)));
        change(slabs.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, random(0.9f, 1.9f));
        with(slabs.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", unit(sum(UP, times(out, random(-0.75f, -0.1f)))), "up", random(new Vector3f(-1), new Vector3f(1)));
        var up = times(minus(1f, exp(times(get("age"), -14f))), minus(1f, smoothstep(0.7f, 1f, lived())));
        var lying = mesh(slabs, "vfx/slab", stone(), SOLID).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        change(lying, "size", Composition.MULTIPLY, up);
        tint(lying, "stoneColor", STONE);

        var stones = blast("stones", 512, 60);
        lives(stones, 1f, 2.2f);
        change(stones.starter(), SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 0.4f - OVER_GROUND, 0));
        flies(stones, sum(times(around(), random(4f, 10f)), vec3(0f, random(2f, 8f), 0f)));
        change(stones.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, times(random(0.3f, 1f), random(0.5f, 1f)));
        stones.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        stones.update(GravityBlock.class).input("force", new Vector3f(0, -19, 0));
        stones.update(CollideBlocksBlock.class).input("bounce", 0.15f).input("friction", 0.55f);
        stones.update(SpinBlock.class).input("max", 400f);
        var flying = mesh(stones, "vfx/chunk", stone(), SOLID).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        change(flying, "size", Composition.MULTIPLY, minus(1f, smoothstep(0.75f, 1f, lived())));
        tint(flying, "stoneColor", STONE);
    }


    private static KilaMaterial stone() {
        var material = lit(0.45f, 0.3f);
        material.lit.setEnable(true);
        return material;
    }

    private void sparks() {
        var sparks = blast("sparks", 2048, 220);
        flies(sparks, times(unit(vec3(random(-1f, 1f), random(-0.1f, 1.2f), random(-1f, 1f))), random(4f, 19f)));
        var output = sprays(sparks, 0.3f, 1.1f, 0.03f);
        change(output, SetAttributeBlock.Color.class, Composition.OVERWRITE, new HDRColor(1, 0.55f, 0.16f, 1, 4));
    }

    private void flash() {
        var flash = blast("flash", 8, 1);
        lives(flash, 0.9f);
        var fades = fades();
        light(flash, 14f, times(fades, 34f)).option(LightOutputContext.MOST, 4).block(SetAttributeBlock.Color.class).input("value", FIRE);
        pool(flash, "fireColor", FIRE, lerp(11f, 14f, swells()), times(fades, 0.85f));
        var burst = quad(flash, "light:glow", GLOWS);
        large(burst, 7f);
        tint(burst, "fireColor", FIRE);
        change(burst, "alpha", Composition.MULTIPLY, times(times(fades, fades), times(fades, fades)));
        flash.tells(TriggerBlock.BIRTH, "OnBlast", shakes(1.6f, 0.4f, 40), sounds("entity.generic.explode", 1, 0.7f, 0.9f));
    }
}
