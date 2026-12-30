package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaFresnel;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaRamp;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.vfx.graph.EmitterTiming.Value;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FunnelBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/** The sky opens, a fist of fire comes down, the ground breaks and glows, and columns of fire wind up around it. */
final class HammerPreset extends SpellPreset {
    private static final float SLAM = 1.7f, FIRE = SLAM + 1.5f, LASTS = SLAM + 7, HIGH = 15, COLUMNS = 6, AROUND = 6.2f;
    private static final HDRColor GOLD = color(1, 0.62f, 0.24f, 1), EMBER = color(1, 0.3f, 0.06f, 1);
    private static final int[] MOLTEN = {0xFF000000, 0xFF4A0B00, 0xFFD2480A, 0xFFFFA534, 0xFFFFE7A6};

    private HammerPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new HammerPreset(graph);
        preset.sky();
        preset.fist();
        preset.slam();
        preset.ground();
        preset.stones("slabs", "vfx/slab", 24, 1.1f, 2.6f, 4, 13, 5, 10, 0.95f);
        preset.stones("chunks", "vfx/chunk", 50, 0.4f, 1.1f, 3, 15, 4, 12, 0.8f);
        preset.stones("splinters", "vfx/chunk", 90, 0.08f, 0.3f, 3, 13, 4, 14, 0.5f);
        preset.dust();
        preset.fire();
        graph.arrange();
    }

    private Value until(float seconds, float fall) {
        return minus(1f, smoothstep(seconds - fall, seconds, get("age")));
    }

    // ---- above -------------------------------------------------------------------------------

    /** Clouds around a hole in the sky, lit by what is in it. */
    private void sky() {
        var there = times(smoothstep(0f, 0.45f, get("age")), until(SLAM + 1.1f, 0.9f)).called("Is there");

        var clouds = burst("clouds", 256, 230, 0f);
        lives(clouds, SLAM + 1.1f);
        shaped(clouds, VFXShapes.CIRCLE, "radius", 9.5f, "thickness", 0.42f, "center", new Vector3f(0, HIGH, 0));
        var out = smoothstep(5.8f, 9.6f, length(minus(get("position"), new Vector3f(0, HIGH, 0)))).called("How far out");
        change(clouds.starter(), SetAttributeBlock.Position.class, Composition.ADD, random(new Vector3f(0, -0.6f, 0), new Vector3f(0, 0.9f, 0)));
        change(clouds.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, times(lerp(2.2f, 4.4f, out), random(0.8f, 1.25f)));
        change(clouds.starter(), SetAttributeBlock.Color.class, Composition.OVERWRITE, lerp(new Vector3f(2.3f, 0.9f, 0.23f), new Vector3f(0.13f, 0.035f, 0.02f), out));
        turned(clouds, new Vector3f(0, 0, 0), new Vector3f(0, 0, 360));
        flies(clouds, times(vec3(times(part(get("direction"), "b"), -1f), 0f, part(get("direction"), "r")), 0.9f));
        var puffs = quad(clouds, soft(oneOf(picture("smoke_puff"), 2, 2), 1), COVERS);
        change(puffs, "alpha", Composition.MULTIPLY, times(there, 0.85f));
        change(puffs, "size", Composition.MULTIPLY, lerp(0.4f, 1f, there));

        var hole = burst("hole", 1, 1, 0f);
        lives(hole, SLAM + 1.1f);
        stands(hole, new Vector3f(0, HIGH + 0.8f, 0));
        var night = ramp(surface("noise_value", 2, 2), 0xFF01020A, 0xFF030A22, 0xFF0C2258, 0xFF2C4A86, 0xFFE09A40);
        night.main.texture.colorMode = KilaTexture.ColorMode.RGBA;
        night.main.texture.scroll(0.03f, 0.02f);
        night.mask1.setEnable(true);
        night.mask1.texture.texture = MaterialLibrary.texture("mask_round");
        var disc = quad(hole, night, COVERS);
        aims(disc, new Vector3f(0, -1, 0));
        large(disc, times(there, 14f));
        var glow = quad(hole, "light:glow", GLOWS);
        large(glow, 30f);
        tint(glow, "glow", GOLD);
        change(glow, "alpha", Composition.MULTIPLY, times(there, 0.3f));

        var stars = burst("stars", 160, 150, 0.1f);
        lives(stars, SLAM + 0.6f);
        shaped(stars, VFXShapes.CIRCLE, "radius", 5.6f, "center", new Vector3f(0, HIGH + 0.5f, 0));
        tint(twinkles(stars, 0.05f, 0.26f), "glow", GOLD);
    }

    /** Comes slowly out of the hole, waits, and strikes. */
    private void fist() {
        var fist = burst("fist", 1, 1, 0.15f);
        lives(fist, SLAM - 0.15f);
        var age = get("age");
        var falls = most(over(minus(age, SLAM - 0.45f), 0.3f), 0f).called("Falls");
        var high = minus(lerp(HIGH + 5, HIGH - 1.5f, smoothstep(0f, 0.85f, age)), times(times(falls, falls), HIGH - 2)).called("How high");
        change(fist.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, vec3(0f, high, 0f));

        var skin = ramp(picture("noise_wisps"), 0xFF1A0500, 0xFF8A2A02, 0xFFE07A10, 0xFFFFC050);
        skin.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT).tiling(1.5f, 0.6f).scroll(-0.8f, 0);
        skin.ramp.intensity = 0.4f;
        skin.fresnel.setEnable(true);
        skin.fresnel.power = 2.4f;
        skin.fresnel.color = color(1, 0.55f, 0.15f, 2.6f);
        skin.doubleSided = false;
        fistOf(mesh(fist, "vfx/fist", skin, COVERS).called("skin"), 2);
        skin.depthWrite = true;
        var creases = ramp(picture("noise_value"), 0xFFFFE9A0, 0xFFFFA838, 0xFF8A2C04, 0xFF100300, 0xFF000000, 0xFF000000);
        creases.ramp.input = KilaRamp.Input.V;
        creases.ramp.intensity = 1.1f;
        creases.doubleSided = false;
        creases.cameraOffset = 0.02f;
        fistOf(mesh(fist, "vfx/fist", creases, GLOWS).called("creases"), 3);

        var halo = quad(fist, "light:glow", GLOWS);
        large(halo, 11f);
        tint(halo, "glow", GOLD);
        change(halo, "alpha", Composition.MULTIPLY, 0.16f);

        var tail = quad(fist, oneOf(flames(1, 1, 0, 0), 4, 1), GLOWS).called("tail");
        faces(tail, OrientBlock.AXIS);
        large(tail, 1f);
        scaled(tail, vec3(7f, times(falls, 13f), 1f));
        change(tail, SetAttributeBlock.Position.class, Composition.ADD, vec3(0f, times(falls, 5f), 0f));
        light(fist, 16f, 9f).block(SetAttributeBlock.Color.class).input("value", GOLD);
    }

    /** In front of the hole although it is half in it. */
    private void fistOf(VFXSystemBuilder.Context output, int order) {
        output.look(look -> look.setOrderInLayer(order));
        with(output.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", new Vector3f(0, -1, 0), "up", new Vector3f(0, 0, -1));
        large(output, 2.7f);
    }

    // ---- the strike --------------------------------------------------------------------------

    private void slam() {
        var flash = burst("flash", 1, 1, SLAM - 0.03f);
        lives(flash, 0.5f);
        stands(flash, new Vector3f(0, 0.6f, 0));
        flash.tells(TriggerBlock.BIRTH, "OnStrike", shakes(5, 0.9f, 64), with(flares("radial_blur", 0.5f, 80, 0, 1, 0.5f, 0.7f, 1, 0), "Strength", 0, 0.26f, 1, 0.04f),
                sounds("entity.generic.explode", 1.6f, 0.5f, 0.6f), sounds("item.mace.smash_ground_heavy", 2, 0.6f, 0.7f));
        var white = quad(flash, "light:glow", GLOWS);
        large(white, 70f);
        tint(white, "glow", GOLD);
        waxes(white, "alpha", 0, 1, 0.16f, 1, 0.32f, 0, 1, 0);
        change(white, SetAttributeBlock.Color.class, Composition.MULTIPLY, new HDRColor(1, 1, 1, 1, 5));
        var burst = quad(flash, "light:burst", GLOWS);
        large(burst, times(minus(1.1f, lived()), 44f));
        tint(burst, "glow", GOLD);
        waxes(burst, "alpha", 0, 1, 0.3f, 0.8f, 0.6f, 0);
        change(burst, SetAttributeBlock.Color.class, Composition.MULTIPLY, new HDRColor(1, 1, 1, 1, 3));
        var ring = painted(flash, picture("shock_ring"), GLOWS, 1.5f, lerp(3f, 26f, minus(1f, times(minus(1f, lived()), minus(1f, lived())))));
        tint(ring, "glow", GOLD);
        waxes(ring, "alpha", 0, 1, 1, 0);

        var sparks = burst("sparks", 1600, 1500, SLAM);
        shaped(sparks, VFXShapes.CIRCLE, "radius", 1.2f, "center", new Vector3f(0, GROUND + 0.2f, 0));
        mostly(sparks.start(AttributeOverLifeBlock.class), "velocity", Composition.OVERWRITE, new Vector3f(4), new Vector3f(24));
        change(sparks.starter(), SetAttributeBlock.Velocity.class, Composition.MULTIPLY,
                unit(sum(times(get("direction"), random(0.3f, 1f)), vec3(random(-0.3f, 0.3f), random(0.1f, 1.1f), random(-0.3f, 0.3f)))));
        var flying = sprays(sparks, 0.4f, 1.7f, 0.032f);
        change(flying, SetAttributeBlock.Color.class, Composition.OVERWRITE, new HDRColor(1, 0.66f, 0.3f, 1, 3.5f));
    }

    private void ground() {
        var ground = burst("ground", 1, 1, SLAM);
        lives(ground, LASTS - SLAM);
        stands(ground, new Vector3f(0, GROUND, 0));
        var age = get("age");
        var stays = until(LASTS - SLAM, 1.5f);

        var burnt = painted(ground, picture("scorch"), COVERS, 1.5f, 17f).called("burnt");
        change(burnt, "alpha", Composition.OVERWRITE, times(stays, 0.8f));
        var hollow = painted(ground, picture("glow_soft"), COVERS, 1.5f, 9f).called("hollow");
        hollow.block(SetAttributeBlock.Color.class).input("value", new HDRColor(0.012f, 0.008f, 0.006f, 1, 1));
        change(hollow, "alpha", Composition.OVERWRITE, times(stays, 0.95f));

        var molten = ramp(picture("cracks_molten"), MOLTEN);
        molten.ramp.offset.bindCustom(0, 0, 1);
        molten.ramp.intensity = 1.05f;
        var opens = molten.dissolve;
        opens.setEnable(true);
        opens.texture.texture = MaterialLibrary.texture("noise_value");
        opens.direction = KilaDissolve.Direction.RADIAL;
        opens.directionInvert = true;
        opens.directionWeight = 0.85f;
        opens.progress.value = 0;
        opens.progress.bindCustom(0, 1, 1);
        opens.softness = 0.1f;
        opens.edgeWidth.value = 0;
        var cracks = painted(ground, molten, GLOWS, 1.5f, 15f).called("cracks");
        data(cracks, sum(lerp(0.25f, 0f, smoothstep(0f, 0.7f, age)), lerp(0f, -1f, smoothstep(1.6f, 5.5f, age))), lerp(1f, 0f, smoothstep(0f, 0.22f, age)));

        var glow = painted(ground, picture("glow_soft"), GLOWS, 1.5f, 19f).called("glow");
        tint(glow, "glow", GOLD);
        change(glow, "alpha", Composition.MULTIPLY, sum(times(minus(1f, smoothstep(0f, 0.8f, age)), 0.9f), times(minus(1f, smoothstep(1.5f, 4.5f, age)), 0.12f)));
        var light = light(ground, 15f, sum(times(minus(1f, smoothstep(0f, 0.7f, age)), 26f), times(minus(1f, smoothstep(1.5f, 4.5f, age)), 6f)));
        change(light, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 1.4f, 0));
        light.block(SetAttributeBlock.Color.class).input("value", GOLD);
    }

    /** They fly off with the side they broke at still burning, and lie there cold. */
    private void stones(String name, String model, int count, float smallest, float largest, float slowest, float fastest, float lowest, float highest, float burning) {
        var stones = burst(name, count, count, SLAM);
        lives(stones, LASTS - SLAM - 1, LASTS - SLAM);
        shaped(stones, VFXShapes.CIRCLE, "radius", 2.2f, "thickness", 0.8f, "center", new Vector3f(0, GROUND + 0.5f, 0));
        mostly(stones.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, smallest, largest);
        set(stones.start(SetAttributeBlock.Any.class), "scale", Composition.OVERWRITE).between(new Vector3f(0.7f), new Vector3f(1.25f));
        flies(stones, sum(times(get("direction"), random(slowest, fastest)), vec3(0f, random(lowest, highest), 0f)));
        stones.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        own(stones, "heat", either(chance(burning), random(0.75f, 1f), 0f));
        stones.update(GravityBlock.class);
        stones.update(DragBlock.class).input("drag", 0.35f);
        stones.update(CollideBlocksBlock.class).input("bounce", 0.22f).input("friction", 0.4f);
        stones.update(SpinBlock.class).input("max", 420f);

        var stone = lit(0.35f, 0.2f);
        stone.main.texture.texture = ResourceLocation.withDefaultNamespace("textures/block/deepslate.png");
        stone.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        stone.main.texture.nearest = true;
        var gone = until(LASTS - SLAM, 0.9f);
        change(mesh(stones, model, stone, SOLID).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).called("stone"), "size", Composition.MULTIPLY, gone);
        var hot = ramp(picture("noise_value"), MOLTEN);
        hot.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT).tiling(0.8f, 0.8f);
        hot.ramp.offset.bindCustom(0, 0, 1);
        hot.ramp.intensity = 1.15f;
        hot.doubleSided = false;
        var side = mesh(stones, model + "_hot", hot, GLOWS).called("burning side");
        change(side, "size", Composition.MULTIPLY, gone);
        data(side, minus(times(get("heat", "Float"), 1.5f), sum(1.1f, times(get("age"), 0.4f))));
    }

    private void own(VFXSystemBuilder system, String name, Object value) {
        put(custom(system.start(SetAttributeBlock.Any.class), name, "Float"), "value", value);
    }

    private void dust() {
        var blown = burst("blown dust", 128, 110, SLAM);
        lives(blown, 1.4f, 3.2f);
        shaped(blown, VFXShapes.CIRCLE, "radius", 2f, "center", new Vector3f(0, GROUND + 0.4f, 0));
        flies(blown, sum(times(get("direction"), random(5f, 17f)), vec3(0f, random(0.2f, 2.2f), 0f)));
        change(blown.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, random(1.4f, 3f));
        blown.update(DragBlock.class).input("drag", 2.6f);
        puffs(blown, 0.34f, 1, 2.2f);

        var haze = flow("haze", 128, 34f, SLAM + 0.3f, 3.6f);
        lives(haze, 2.2f, 3.6f);
        shaped(haze, VFXShapes.CIRCLE, "radius", 10f, "center", new Vector3f(0, GROUND + 0.8f, 0));
        flies(haze, times(get("direction"), random(0.1f, 0.6f)));
        change(haze.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, random(3.5f, 6f));
        puffs(haze, 0.22f, 1, 1.3f);
    }

    private void puffs(VFXSystemBuilder system, float thick, float from, float to) {
        turned(system, new Vector3f(), new Vector3f(0, 0, 360));
        change(system.starter(), SetAttributeBlock.Color.class, Composition.OVERWRITE, lerp(new Vector3f(0.17f, 0.12f, 0.095f), new Vector3f(0.36f, 0.25f, 0.18f), random(0f, 1f)));
        var output = quad(system, soft(oneOf(picture("dust_puff"), 2, 2), 1.2f), COVERS);
        change(output, "size", Composition.MULTIPLY, lerp(from, to, lived()));
        waxes(output, "alpha", 0, 0, 0.08f, 1, 0.4f, 0.8f, 1, 0);
        change(output, "alpha", Composition.MULTIPLY, thick);
    }

    // ---- fire --------------------------------------------------------------------------------

    /** Skins of burning strands, one in the other, that wind up around a few places and are torn to shreds before they are gone. */
    private void fire() {
        var fire = burst("fire", (int) COLUMNS, COLUMNS, FIRE);
        lives(fire, 2.3f, 2.7f);
        around(fire, GROUND - 0.1f);
        flies(fire, new Vector3f());
        change(fire.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, random(13f, 16f));
        skin(fire, "inner strands", 0.45f, 2, 1.4f, 0.9f, 0.9f, 0.44f, 0xFF0A0302, 0xFF2A0C03, 0xFF6A2404, 0xFFD0660F, 0xFFFFB24A);
        skin(fire, "strands", 0.62f, 2, 1.7f, 1.1f, 1.2f, 0.5f, 0xFF120503, 0xFF3A1204, 0xFF9A3C06, 0xFFF08A20, 0xFFFFD080);
        skin(fire, "outer strands", 0.85f, 3, 1.6f, 1.3f, 1.5f, 0.6f, 0xFF1A0803, 0xFF4E1A05, 0xFFB85208, 0xFFFF9C2C, 0xFFFFDC98);
        var glow = quad(fire, "light:glow", GLOWS);
        faces(glow, OrientBlock.AXIS);
        large(glow, 1f);
        scaled(glow, new Vector3f(8, 20, 1));
        change(glow, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 5, 0));
        tint(glow, "glow", GOLD);
        change(glow, "alpha", Composition.MULTIPLY, times(burns(), 0.13f));
        var pool = painted(fire, picture("glow_soft"), GLOWS, 1.5f, 15f);
        tint(pool, "glow", GOLD);
        change(pool, "alpha", Composition.MULTIPLY, times(burns(), flickers(0.16f, 0.24f, 12)));
        var light = light(fire, 13f, times(burns(), flickers(7f, 11f, 12)));
        change(light, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 2, 0));
        light.block(SetAttributeBlock.Color.class).input("value", GOLD);

        var embers = flow("embers", 2048, 600f, FIRE, 1.9f);
        lives(embers, 0.6f, 1.6f);
        around(embers, GROUND);
        put(custom(embers.start(SetAttributeBlock.Any.class), "column", "Vec3").called("The one it is of"), "value", get("position"));
        shaped(embers, VFXShapes.CIRCLE, "radius", 2.4f).option(Composition.OPTION, Composition.ADD);
        put(embers.update(FunnelBlock.class).input("height", 14f).input("radius", 1.4f).input("topRadius", 2.4f).input("around", 9f).input("rise", 9f).input("pull", 2f)
                .input("sway", 1f).input("drag", 5f), "center", get("column", "Vec3"));
        tint(twinkles(embers, 0.03f, 0.12f), "embers", EMBER);
    }

    private Value burns() {
        return times(smoothstep(0f, 0.3f, get("age")), minus(1f, smoothstep(minus(get("lifetime"), 1.2f), get("lifetime"), get("age"))));
    }

    /** Evenly around the middle, a gap towards +z. */
    private static void around(VFXSystemBuilder system, float height) {
        shaped(system, VFXShapes.CIRCLE).option(Sampling.OPTION, Sampling.SEQUENCE).input("radius", AROUND).input("center", new Vector3f(0, height, 0))
                .input("count", (int) COLUMNS);
    }

    private static KilaMaterial flames(float across, float along, float slant, float climbs, int... argb) {
        var material = ramp(picture(slant == 0 ? "flame_tongues" : "flame_strands"), argb.length > 0 ? argb : new int[]{0xFF1A0500, 0xFF7A2002, 0xFFF07010, 0xFFFFC860});
        if (slant != 0) material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT).tiling(across, along).skew(slant, 0).scroll(0, -climbs);
        return material;
    }

    private void skin(VFXSystemBuilder fire, String name, float wide, float across, float along, float slant, float climbs, float open, int... argb) {
        var material = flames(across, along, slant, climbs, argb);
        material.ramp.intensity = 1.35f;
        material.backColor = new HDRColor(0.2f, 0.12f, 0.1f, 1, 1);
        material.doubleSided = wide < 0.5f;
        var gaps = material.dissolve;
        gaps.setEnable(true);
        gaps.texture.texture = MaterialLibrary.texture("noise_value");
        gaps.texture.tiling(across, along * 0.6f).skew(slant, 0).scroll(0, -climbs * 0.8f);
        gaps.progress.value = 0;
        gaps.progress.bindCustom(0, 0, 1);
        gaps.softness = 0.16f;
        gaps.edgeWidth.value = 0.05f;
        gaps.edgeColor = new HDRColor(0.9f, 0.3f, 0.05f, 1, 0.7f);
        var frays = material.mask1;
        frays.setEnable(true);
        frays.texture.texture = MaterialLibrary.texture("mask_up");
        frays.power = 0.4f;
        var sways = material.vertexOffset;
        sways.setEnable(true);
        sways.texture.texture = MaterialLibrary.texture("noise_value");
        sways.texture.tiling(1, 0.9f).scroll(0.1f, -0.6f);
        sways.strength.value = 0.07f;
        sways.bidirectional = true;
        var output = mesh(fire, "vfx/fire_column", material, COVERS).called(name);
        aims(output, sum(UP, times(get("direction"), 0.1f)));
        scaled(output, new Vector3f(wide, wide, 1));
        data(output, lerp(1f, open, burns()));
    }
}
