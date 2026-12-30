package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.math.range.FractNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.trigonometry.TanNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaFresnel;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaLayer;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaScreenDistortion;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.JaggedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.operator.CameraNode;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshInfoNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import net.minecraft.world.entity.EntityType;
import org.joml.Vector3f;

/** Bubbles lift three of them up and burst. Then all around is a whirl of water, that runs together in the middle and is thrown out over the ground. */
final class WaterStormPreset extends WaterPreset {
    private static final String RADIUS = "radius", BUBBLE = "bubbleSize", CASTER = "caster";
    private static final String[] VICTIMS = {"first", "second", "third"};
    private static final Vector3f[] PLACES = {new Vector3f(-5, 0, -5), new Vector3f(0, 0, -6.2f), new Vector3f(5, 0, -5)};
    private static final float CATCHES = 0.1f, LIFTS = 0.35f, BURSTS = 1.5f, WINDS = 2.6f, WHIRLS = 3, GATHERS = 6.3f, THROWS = 7.75f, ENDS = 9.4f, LIFTED = 3.2f;
    private static final int DEEP = 0xFF183B45, DARK = 0xFF245863, TEAL = 0xFF418E9D, LIGHT = 0xFF78B9C5, PALE = 0xFFA9DCE4, CREST = 0xFFF3FCFF;

    private VFXSystemBuilder bubbles;

    private WaterStormPreset(VFXGraph graph) {
        super(graph, new HDRColor(0.47f, 0.86f, 0.94f, 1, 1), new HDRColor(0.84f, 0.96f, 1, 1, 1));
    }

    static void build(VFXGraph graph) {
        var preset = new WaterStormPreset(graph);
        preset.streams();
        preset.bubbles();
        preset.bursts();
        preset.winds();
        preset.whirl();
        preset.strandsOfTheWhirl();
        preset.aroundTheView();
        preset.column();
        preset.threads();
        preset.thrown();
        preset.lights();
        graph.arrange();
    }

    private Value radius(float times) {
        return number(RADIUS, 9, times);
    }

    private static Vector3f ground(float above) {
        return new Vector3f(0, GROUND + above, 0);
    }

    /** One of the three, by its number. */
    private Value victim(Value number) {
        return either(isLess(number, 1f), place(VICTIMS[0], PLACES[0]), either(isLess(number, 2f), place(VICTIMS[1], PLACES[1]), place(VICTIMS[2], PLACES[2])));
    }

    private static KilaMaterial plain() {
        var material = picture("noise_value");
        material.main.texture.texture = KilaTextures.WHITE;
        return material;
    }

    /** Whoever it is, white with light. */
    private void shines(String variable, EntityModelSource whom, float from, float seconds, Value bright) {
        var texels = graph.node(MeshInfoNode.class);
        graph.expose(variable, VFXTypes.MESH, new MeshValue(whom.setStandIn(false)), texels.model(), "mesh");
        var figure = burst(variable + " shines", 8192, new Value(texels, "texels"), from);
        lives(figure, seconds);
        for (var context : new VFXSystemBuilder.Context[]{figure.starter(), figure.updater()}) {
            var place = context.block(PositionMeshBlock.class).option(PositionMeshBlock.PLACE, MeshSurfaceData.TEXEL).option(Sampling.OPTION, Sampling.SEQUENCE).option(PositionMeshBlock.LIE, true).input("lift", 0.02f);
            graph.read(variable, place.model(), "mesh");
        }
        var output = foamy(quad(figure, new TextureMaterial(KilaTextures.WHITE), COVERS).look(look -> look.setOrderInLayer(4)));
        change(output, SetAttributeBlock.Size.class, Composition.MULTIPLY, 1.5f);
        change(output, "alpha", Composition.MULTIPLY, bright);
    }

    // ---- bubbles -----------------------------------------------------------------------------

    /** Water that runs over to them, twice. */
    private void streams() {
        var streams = graph.system().named("streams").strips(12, 40).world();
        for (var moment : new float[]{0, 0.8f}) streams.spawn(SpawnBurstBlock.class).input("count", 6).input("time", moment);
        lives(streams, 0.55f);
        var strip = value(OnStripNode.class, "strip");
        var path = streams.update(PathBlock.class).option(PathBlock.WAY, PathBlock.TWO_POINTS).option(PathBlock.BOW, PathBlock.ARC);
        var lifted = times(smoothstep(LIFTS, LIFTS + 0.5f, effectTime()), LIFTED);
        with(path, "from", new Vector3f(0, 1.2f, -0.3f), "to", sum(victim(rest(strip, 3f)), vec3(0f, sum(0.9f, lifted), 0f)), "height", 0.7f, "up", vec3(sine(times(strip, 2.3f)), 0.8f, 0f),
                "end", smoothstep(0f, 0.22f, lived()), "start", smoothstep(0.3f, 1f, lived()));
        streams.update(JaggedBlock.class).option(JaggedBlock.CHANGES, JaggedBlock.SMOOTHLY).option(JaggedBlock.ROUNDED, true).input("amplitude", 0.4f).input("bends", 3f).input("octaves", 2).input("rate", 3f);
        var output = shaded(ribbon(streams, shades(strands(0.55f, 0.6f, -1.6f), DARK, TEAL, LIGHT, PALE, CREST), COVERS), 0.95f);
        large(output, times(0.55f, sum(0.35f, times(sine(times(value(OnStripNode.class, "along"), 3.1416f)), 0.65f))));
        data(output, lerp(0.15f, 0.9f, smoothstep(0.35f, 1f, lived())), 0f);

        var drops = flow("drops around the hands", 256, 170, 0f, 1.2f);
        shaped(drops, VFXShapes.SPHERE, "radius", 0.5f).option(Composition.OPTION, Composition.OVERWRITE);
        change(drops.starter(), SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 1.2f, -0.2f));
        flies(drops, random(new Vector3f(-1.6f, -0.5f, -3), new Vector3f(1.6f, 1.8f, 0.6f)));
        lives(drops, 0.2f, 0.6f);
        foamy(twinkles(drops, 0.03f, 0.08f));
    }

    private void bubbles() {
        bubbles = burst("bubbles", 8, 3, CATCHES);
        lives(bubbles, BURSTS - CATCHES);
        change(bubbles.starter(), "targetPosition", Composition.OVERWRITE, sum(victim(count()), new Vector3f(0, 0.75f, 0)));
        change(bubbles.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, get("targetPosition"));
        var up = times(smoothstep(LIFTS, LIFTS + 0.5f, effectTime()), LIFTED);
        change(bubbles.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(get("targetPosition"), vec3(0f, up, 0f)));
        var settles = times(minus(1f, smoothstep(0f, 0.5f, get("age"))), minus(1f, smoothstep(0f, 0.5f, get("age"))));
        var grown = times(minus(1f, times(cosine(times(get("age"), 21f)), settles)), sum(1f, times(smoothstep(0.94f, 1f, lived()), 0.1f))).called("Springs to its size");

        // the glass, what is bright of its rim, and thin clouds in it
        var glass = plain();
        glass.fresnel.setEnable(true);
        glass.fresnel.mode = KilaFresnel.Mode.FADE_CENTER;
        glass.fresnel.power = 1.6f;
        glass.screenDistortion.setEnable(true);
        glass.screenDistortion.source = KilaScreenDistortion.Source.NORMAL;
        glass.screenDistortion.strength.value = 0.05f;
        glass.shading.normal = KilaShading.Normal.MESH;
        var rim = surface("noise_wisps", 2, 1.4f);
        rim.main.texture.scroll(0.06f, 0.03f);
        rim.alphaSharpen = 1.5f;
        rim.fresnel.setEnable(true);
        rim.fresnel.mode = KilaFresnel.Mode.FADE_CENTER;
        rim.fresnel.power = 6;
        var veil = surface("mist_strands", 2, 1);
        veil.main.texture.scroll(0.1f, 0.12f);
        veil.fresnel.setEnable(true);
        veil.fresnel.mode = KilaFresnel.Mode.FADE_CENTER;
        veil.fresnel.power = 2;
        for (var look : new KilaMaterial[]{glass, veil, rim}) {
            look.vertexOffset.setEnable(true);
            look.vertexOffset.strength.value = 0.035f;
            look.vertexOffset.bidirectional = true;
            look.vertexOffset.edgeFade = 0.2f;
            look.vertexOffset.texture.tiling(2, 2).scroll(0.5f, 0.35f);
            var output = mesh(bubbles, "vfx/shell", look, look == glass ? COVERS : GLOWS).called(look == glass ? "glass" : look == rim ? "rim" : "veil");
            aims(output, UP);
            large(output, times(number(BUBBLE, 4.7f, 1), grown));
            if (look == glass) {
                output.block(SetAttributeBlock.Color.class).input("value", new HDRColor(0.72f, 0.95f, 1, 0.85f, 1));
            } else {
                wet(output, look == rim ? 2.2f : 0.3f);
            }
            change(output, "alpha", Composition.MULTIPLY, smoothstep(0f, 0.12f, get("age")));
        }

        for (int i = 0; i < 3; i++) {
            shines(VICTIMS[i] + "Body", new EntityModelSource(EntityModelSource.Whose.Nobody, 0, EntityType.PLAYER), BURSTS - 0.13f, 0.32f, comesAndGoes(0.03f, 0.12f));
        }
    }

    private void bursts() {
        bubbles.tells(TriggerBlock.DEATH, "OnBubbleBursts", shakes(1.1f, 0.4f, 32), sounds("entity.generic.splash", 1, 0.8f, 1.1f), sounds("block.bubble_column.bubble_pop", 1.6f, 0.5f, 0.8f));
        var bloom = answer("what was in it", 32).inherit("position");
        put(bubbles.trigger(TriggerBlock.OVER_TIME, bloom).input("rate", 40f), VFXBlock.ONLY_WHEN, isLess(BURSTS - 0.12f, effectTime()));
        lives(bloom, 0.45f, 0.6f);
        clouds(bloom, 4, 5.6f, 0.75f, 0xFF2B4D5C, 0xFF55899B, 0xFF86B7C8, PALE);

        var pieces = answer("torn pieces", 256).inherit("position");
        bubbles.trigger(TriggerBlock.DEATH, pieces).input("count", 26);
        change(pieces.starter(), "direction", Composition.OVERWRITE, unit(random(new Vector3f(-1), new Vector3f(1))));
        lives(pieces, 0.3f, 0.65f);
        shaded(torn(pieces, shades(oneOf(picture("water_shreds"), 4, 1), DARK, 0xFF386E80, TEAL, PALE), random(1f, 2.2f), random(1.6f, 3.4f), 0.3f, 1.2f), 1);

        var clouds = answer("clouds of drops", 128).inherit("position");
        bubbles.trigger(TriggerBlock.DEATH, clouds).input("count", 24);
        shaped(clouds, VFXShapes.SPHERE, "radius", 1.4f).option(Composition.OPTION, Composition.ADD);
        flies(clouds, random(new Vector3f(-10, -8, -10), new Vector3f(10, 7, 10)));
        lives(clouds, 0.6f, 1.05f);
        clouds.update(GravityBlock.class).input("force", new Vector3f(0, -6, 0));
        clouds(clouds, 2.2f, 4.2f, 0.55f, 0xFF1F4454, 0xFF3F7589, 0xFF7FB3C5, PALE);
        // and what is too fine to be seen
        var smoke = dissolves(shades(soft(oneOf(picture("smoke_puff"), 2, 2), 0.8f), 0xFF2A4452, 0xFF517F92, 0xFF8FBACB), "noise_value", 1, 1);
        smoke.dissolve.softness = 0.6f;
        var fine = shaded(quad(clouds, smoke, COVERS), 1).called("smoke");
        overLife(fine, "size", 0.6f, 1.25f).input("curve", slowing());
        waxes(fine, "alpha", 0, 0.6f, 0.4f, 0.45f, 1, 0);
        data(fine, lerp(0f, 0.8f, lived()), 0f);

        var drops = answer("drops", 1024).inherit("position");
        bubbles.trigger(TriggerBlock.DEATH, drops).input("count", 220);
        shaped(drops, VFXShapes.SPHERE, "radius", 1.2f).option(Composition.OPTION, Composition.ADD);
        flies(drops, random(new Vector3f(-6, -3, -6), new Vector3f(6, 6, 6)));
        fineDrops(drops, 0.3f, 0.8f, 0.1f, 14);
    }

    // ---- the whirl ---------------------------------------------------------------------------

    /** Up around whoever casts it. */
    private void winds() {
        var bands = graph.system().named("winds up").strips(2, 72).world();
        bands.spawn(SpawnBurstBlock.class).input("count", 2).input("time", WINDS);
        lives(bands, 0.7f);
        var strip = value(OnStripNode.class, "strip");
        var path = bands.update(PathBlock.class).option(PathBlock.WAY, PathBlock.SHAPE).option(ShapePorts.OPTION, VFXShapes.CONE.id());
        with(path, ShapePorts.CENTER, new Vector3f(0, 1.9f, 0), "radius", sum(1.25f, times(strip, 0.35f)), "topRadius", 0.6f, "height", 4.6f, "turns", 1.7f, "level", 0f, "climb", 1f, ShapePorts.ANGLES, vec3(0f, times(strip, 130f), 0f),
                "end", smoothstep(0f, 0.5f, lived()), "start", smoothstep(0.3f, 1f, lived()));
        var output = shaded(ribbon(bands, shades(strands(0.4f, 1.6f, -1.2f), DARK, TEAL, LIGHT, PALE, CREST), COVERS), 1);
        large(output, times(0.5f, sum(0.25f, times(sine(times(value(OnStripNode.class, "along"), 3.1416f)), 0.75f))));
        data(output, lerp(0.1f, 1f, smoothstep(0.3f, 1f, lived())), 0f);
    }

    /** All of it at first, less and less of it once it runs together. */
    private Value spread() {
        return lerp(1f, 0.3f, smoothstep(GATHERS - 0.2f, THROWS - 0.1f, effectTime())).called("Runs together");
    }

    /** In degrees. */
    private Value spin(float times) {
        var fast = most(0f, minus(effectTime(), GATHERS - 0.4f));
        return times(sum(times(minus(effectTime(), WHIRLS), 30f), times(times(fast, fast), 95f)), times).called("Turns, faster and faster");
    }

    /** Lies around the middle and turns. */
    private void lies(VFXSystemBuilder.Context output, float turns, float wide, float high) {
        var angle = times(spin(turns), 0.01745f);
        with(output.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", UP, "up", vec3(cosine(angle), 0f, sine(angle)));
        large(output, 1f);
        var size = times(radius(2 * wide), spread());
        scaled(output, vec3(size, size, high));
    }

    private void whirl() {
        var whirl = burst("whirl", 1, 1, WHIRLS + 0.1f);
        lives(whirl, THROWS - WHIRLS);
        stands(whirl, ground(0));
        whirl.tells(TriggerBlock.BIRTH, "OnWhirl", shakes(1.2f, 0.8f, 48), sounds("item.trident.riptide_3", 1.4f, 0.5f, 0.6f), sounds("block.conduit.activate", 2, 0.6f, 0.7f));

        // still and dark in the middle, and for a while after it
        var lake = burst("still water", 1, 1, WHIRLS + 0.05f);
        lives(lake, ENDS - WHIRLS);
        stands(lake, ground(0));
        var still = shades(picture("mask_round"), 0xFF11252E, 0xFF11252E);
        still.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
        still.alphaSharpen = 1.4f;
        still.layer.setEnable(true);
        still.layer.blend = KilaLayer.Blend.ADD;
        still.layer.affectsAlpha = false;
        still.layer.texture.texture = MaterialLibrary.texture("noise_value");
        still.layer.texture.tiling(2, 2).scroll(0.03f, 0.02f);
        var water = shaded(painted(lake, still, COVERS, 1.2f, radius(3.2f)), 1);
        change(water, "alpha", Composition.MULTIPLY, times(times(comesAndGoes(0.15f, 0.1f), minus(1f, smoothstep(THROWS + 0.45f, THROWS + 1, effectTime()))),
                sum(lerp(0.55f, 0.85f, spread()), times(smoothstep(THROWS, THROWS + 0.06f, effectTime()), 0.4f))));
        var veins = shades(picture("foam_flow"), TEAL, PALE, PALE);
        veins.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        veins.main.texture.polar = true;
        veins.main.texture.tiling(1.6f, 4).scroll(-0.05f, 0.012f);
        veins.uvEffects.setEnable(true);
        veins.uvEffects.twirl.value = 2.2f;
        veins.mask1.setEnable(true);
        veins.mask1.texture.texture = MaterialLibrary.texture("mask_round");
        veins.mask1.invert = true;
        veins.mask1.power = 1.3f;
        veins.mask2.setEnable(true);
        veins.mask2.texture.texture = MaterialLibrary.texture("mask_round");
        veins.mask2.power = 0.25f;
        var foam = shaded(painted(whirl, veins, COVERS, 1.2f, times(radius(2.1f), lerp(0.4f, 1f, spread()))), 0.8f).called("veins of foam");
        change(foam, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.6f, 0.1f), lerp(1.3f, 0.5f, spread())));

        // it comes around once and is there
        var comes = lerp(1.05f, -0.4f, smoothstep(0f, 0.75f, get("age")));
        var body = dissolves(shades(picture("noise_value"), DEEP, DARK, 0xFF37707F, TEAL, LIGHT), "water_whirl", 0.8f, 2);
        body.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        body.main.texture.colorMode = KilaTexture.ColorMode.RGBA;
        body.main.texture.tiling(0.7f, 3).scroll(0.05f, 0.03f);
        body.dissolve.softness = 0.6f;
        body.dissolve.texture.channel = KilaTexture.Channel.A;
        fromInside(body, 0.75f);
        var layer = shaded(mesh(whirl, "vfx/ring", body, COVERS), 1).called("body");
        lies(layer, 0.8f, 1.1f, 0.35f);
        data(layer, most(comes, 0.4f), 0f);
        change(layer, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.1f, 0.05f), 0.92f));

        for (int i = 0; i < 2; i++) {
            var crests = dissolves(shades(picture("water_whirl"), DEEP, DARK, TEAL, LIGHT, PALE, CREST), "water_strands", i == 0 ? 1.5f : 2.2f, i == 0 ? 4 : 6);
            crests.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
            crests.main.texture.tiling(i == 0 ? 1.1f : 2.1f, i == 0 ? 1 : 2).scroll(i == 0 ? -0.02f : -0.035f, i == 0 ? 0.01f : 0.03f);
            crests.main.texture.offset.set(i * 0.37f, i * 0.4f);
            crests.main.texture.skew(0, i == 0 ? 0.2f : 0.3f);
            crests.dissolve.softness = 0.4f;
            // foam in some places, and hardly any in others
            crests.layer.setEnable(true);
            crests.layer.affectsColor = false;
            crests.layer.texture.texture = MaterialLibrary.texture("noise_value");
            crests.layer.texture.tiling(0.6f, i == 0 ? 2 : 3).scroll(0.04f, -0.02f);
            crests.alphaSharpen = 1.6f;
            fromInside(crests, 0.75f);
            var strands = shaded(mesh(whirl, "vfx/ring", crests, COVERS), i == 0 ? 1 : 1.15f).called(i == 0 ? "strands" : "finer strands");
            lies(strands, i == 0 ? 1 : 1.35f, i == 0 ? 1.08f : 1.14f, i == 0 ? 0.6f : 0.95f);
            data(strands, most(comes, i == 0 ? 0.5f : 0.6f), 0f);
            change(strands, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.1f, 0.05f), 0.95f));
        }

        var carried = flow("drops over it", 1024, 260, WHIRLS + 0.4f, THROWS - WHIRLS - 0.4f);
        shaped(carried, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.75f);
        change(carried.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), times(radius(1.05f), spread())), vec3(0f, random(GROUND + 0.05f, GROUND + 0.9f), 0f)));
        flies(carried, sum(times(vec3(times(part(get("position"), "b"), -1f), 0f, part(get("position"), "r")), 0.5f), random(new Vector3f(-0.3f, 0.1f, -0.3f), new Vector3f(0.3f, 0.9f, 0.3f))));
        lives(carried, 0.6f, 1.8f);
        foamy(twinkles(carried, 0.03f, 0.085f));

        // gray with it, behind it all
        for (int i = 0; i < 2; i++) {
            var material = shades(picture("noise_value"), 0xFF33434C, 0xFF4F646F, 0xFF748C98);
            material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
            material.main.texture.tiling(5, 0.7f).scroll(i == 0 ? 0.03f : -0.02f, -0.02f);
            material.mask1.setEnable(true);
            material.mask1.texture.texture = MaterialLibrary.texture("mask_up");
            material.mask1.power = 1.3f;
            material.layer.setEnable(true);
            material.layer.affectsColor = false;
            material.layer.texture.texture = MaterialLibrary.texture("noise_value");
            material.layer.texture.tiling(3, 0.5f).scroll(-0.02f, -0.03f);
            material.layer.strength.value = 0.6f;
            material.alphaClip = 0;
            soft(material, 2);
            material.cameraFade.setEnable(true);
            material.cameraFade.near = 6;
            material.cameraFade.range = 6;
            var mist = shaded(mesh(lake, "vfx/tube", material, COVERS), 1).called(i == 0 ? "mist" : "mist behind it");
            aims(mist, UP);
            large(mist, 1f);
            var wide = radius(i == 0 ? 2.6f : 3.4f);
            scaled(mist, vec3(wide, wide, i == 0 ? 6 : 9f));
            change(mist, "alpha", Composition.MULTIPLY, times(comesAndGoes(0.8f, 0.9f), 0.85f));
        }
    }

    /** For the ring: what is nearer to its rim lasts longest, and the rim itself is soft. */
    private static void fromInside(KilaMaterial material, float weight) {
        material.dissolve.direction = KilaDissolve.Direction.U;
        material.dissolve.directionWeight = weight;
        material.mask1.setEnable(true);
        material.mask1.texture.texture = MaterialLibrary.texture("brush_band");
        material.mask1.texture.rotation = 90;
        material.mask1.power = 0.4f;
    }

    /** Torn and white, loosely around it and faster than it. */
    private void strandsOfTheWhirl() {
        var loose = graph.system().named("loose strands").strips(12, 64).world();
        loose.spawn(SpawnBurstBlock.class).input("count", 12).input("time", WHIRLS + 0.05f);
        lives(loose, THROWS - WHIRLS);
        var strip = value(OnStripNode.class, "strip");
        var own = value(FractNode.class, "out", "a", times(strip, 0.618f)).called("Another number for each");
        var path = loose.update(PathBlock.class).option(PathBlock.WAY, PathBlock.SHAPE).option(ShapePorts.OPTION, VFXShapes.CIRCLE.id());
        with(path, ShapePorts.CENTER, vec3(0f, sum(GROUND + 0.15f, times(own, 1.1f)), 0f), "radius", times(times(radius(1), spread()), sum(0.96f, times(own, 0.28f))), "turns", sum(0.4f, times(own, 0.35f)),
                ShapePorts.ANGLES, vec3(times(sine(sum(times(effectTime(), 1.3f), strip)), 1.6f), times(sum(spin(1.7f), times(strip, 137.5f)), -1f), times(cosine(sum(effectTime(), times(strip, 2f))), 1.6f)),
                "end", smoothstep(0f, 0.9f, get("age")));
        var output = shaded(ribbon(loose, shades(strands(0.4f, 1.6f, -0.12f), DARK, TEAL, LIGHT, PALE, CREST), COVERS), 1.1f);
        large(output, times(times(sum(0.25f, times(own, 0.6f)), sum(0.1f, times(sine(times(value(OnStripNode.class, "along"), 3.1416f)), 0.9f))), lerp(0.5f, 1f, spread())));
        data(output, sum(0.42f, times(own, 0.2f)), 0f);
        change(output, "alpha", Composition.MULTIPLY, comesAndGoes(0.1f, 0.1f));
    }

    /** Whoever is close enough looks at it out of the water. */
    private void aroundTheView() {
        var frame = burst("around the view", 1, 1, WHIRLS + 0.1f);
        lives(frame, THROWS + 0.85f - WHIRLS);
        stands(frame, new Vector3f());
        var camera = graph.node(CameraNode.class);
        for (int i = 0; i < 2; i++) {
            var material = dissolves(shades(picture("water_whirl"), 0xFF3A6272, 0xFF517F90, 0xFF6F9FB0, 0xFF97C1CF, 0xFFCDE6EE), "water_strands", i == 0 ? 0.9f : 2.3f, i == 0 ? 3 : 5);
            material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
            material.main.texture.polar = true;
            material.main.texture.tiling(i == 0 ? 1.6f : 2.8f, i == 0 ? 3 : 5).scroll(i == 0 ? 0.02f : -0.03f, i == 0 ? 0.03f : 0.05f);
            if (i == 0) material.main.texture.colorMode = KilaTexture.ColorMode.RGBA;
            material.uvEffects.setEnable(true);
            material.uvEffects.twirl.value = 2.2f;
            var cut = material.dissolve;
            cut.texture.polar = true;
            cut.direction = KilaDissolve.Direction.TEXTURE;
            cut.directionTexture.texture = MaterialLibrary.texture("mask_box");
            cut.directionInvert = true;
            cut.directionWeight = 0.7f;
            cut.softness = i == 0 ? 0.5f : 0.35f;
            material.depthTest = false;
            material.fog = false;
            var output = shaded(quad(frame, material, COVERS).look(look -> look.setOrderInLayer(20)), i == 0 ? 0.9f : 1).called(i == 0 ? "body" : "strands");
            data(output, i == 0 ? 0.62f : 0.67f, 0f);
            faces(output, OrientBlock.CAMERA_PLANE);
            var high = times(2 * 0.4f, value(TanNode.class, "out", "a", times(new Value(camera, "fov"), 0.00873f)));
            large(output, 1f);
            scaled(output, vec3(times(high, new Value(camera, "aspect")), high, 1f));
            change(output, SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(new Value(camera, "position"), times(new Value(camera, "forward"), 0.4f)));
            var close = minus(1f, smoothstep(radius(1.2f), radius(1.8f), length(new Value(camera, "position")))).called("Only from near");
            change(output, "alpha", Composition.MULTIPLY, times(times(comesAndGoes(0.4f, 0.6f), close), i == 0 ? 0.85f : 1));
        }
    }

    // ---- in the middle -----------------------------------------------------------------------

    private void column() {
        var column = burst("column", 1, 1, WHIRLS);
        lives(column, THROWS - WHIRLS + 0.75f);
        stands(column, ground(0));
        var thin = lerp(1f, 0.1f, smoothstep(GATHERS - 0.5f, THROWS - 0.35f, effectTime()));
        var wide = sum(times(thin, easedOut(smoothstep(0f, 0.12f, get("age")))), times(smoothstep(THROWS - 0.03f, THROWS + 0.04f, effectTime()), 0.95f)).called("How wide");
        var gone = minus(1f, smoothstep(THROWS + 0.14f, THROWS + 0.42f, effectTime()));
        for (int i = 0; i < 2; i++) {
            var material = soft(picture("trail_soft"), 1);
            material.main.texture.rotation = 90;
            material.alphaClip = 0;
            if (i == 0) {
                material.layer.setEnable(true);
                material.layer.texture.texture = MaterialLibrary.texture("mist_strands");
                material.layer.texture.tiling(1, 1.4f).scroll(0.03f, 0.5f);
                material.layer.strength.value = 0.45f;
            }
            var shaft = quad(column, material, GLOWS).called(i == 0 ? "light" : "its middle");
            faces(shaft, OrientBlock.AXIS);
            large(shaft, 1f);
            scaled(shaft, vec3(times(wide, i == 0 ? 5.5f : 2.8f), 26f, 1f));
            change(shaft, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 13, 0));
            if (i == 0) wet(shaft);
            else foamy(shaft);
            brighten(shaft, times(gone, lerp(1.2f, i == 0 ? 0.7f : 0.3f, thin)));
        }
        var pool = foamy(painted(column, lit(), GLOWS, 1.2f, times(radius(1), sum(1f, times(during(THROWS, 0.03f, THROWS + 0.12f, 0.4f), 1.1f))))).called("pool of light");
        var struck = sum(times(during(WHIRLS, 0.04f, WHIRLS + 0.15f, 0.5f), 0.6f), sum(lerp(0.42f, 0.3f, thin), times(during(THROWS, 0.02f, THROWS + 0.08f, 0.35f), 2.6f))).called("How bright");
        scaled(pool, vec3(1f, over(2.4f, get("size")), 1f));
        brighten(pool, times(struck, gone));

        shines(CASTER, new EntityModelSource(EntityModelSource.Whose.Owner, 0, EntityType.PLAYER), WHIRLS, THROWS + 0.9f - WHIRLS, comesAndGoes(0.1f, 0.35f));

        // around whoever casts it
        var ring = graph.system().named("ring around the caster").strips(4, 64).world();
        ring.spawn(SpawnBurstBlock.class).input("count", 4).input("time", WHIRLS + 0.15f);
        lives(ring, THROWS - WHIRLS - 0.5f);
        var strip = value(OnStripNode.class, "strip");
        var path = ring.update(PathBlock.class).option(PathBlock.WAY, PathBlock.SHAPE).option(ShapePorts.OPTION, VFXShapes.CIRCLE.id());
        with(path, ShapePorts.CENTER, new Vector3f(0, 2.9f, 0), "radius", sum(1.5f, times(strip, 0.07f)), "turns", 0.8f,
                ShapePorts.ANGLES, vec3(sum(times(sine(sum(times(effectTime(), 2.1f), strip)), 4f), 3f), times(sum(times(effectTime(), 190f), times(strip, 95f)), -1f), times(cosine(times(effectTime(), 1.7f)), 5f)),
                "end", smoothstep(0f, 0.4f, get("age")));
        var output = shaded(ribbon(ring, shades(strands(0.35f, 1, -0.4f), DARK, TEAL, LIGHT, PALE, CREST), COVERS), 1);
        large(output, times(0.24f, sum(0.1f, times(sine(times(value(OnStripNode.class, "along"), 3.1416f)), 0.9f))));
        data(output, 0.12f, 0f);
        change(output, "alpha", Composition.MULTIPLY, comesAndGoes(0.1f, 0.3f));
    }

    /** Thin and twisted, out of the sky. */
    private void threads() {
        var places = flow("where threads fall", 32, 6.5f, WHIRLS + 0.3f, GATHERS - WHIRLS);
        shaped(places, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.7f);
        change(places.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.95f)), ground(0)));
        lives(places, 0.75f, 1.3f);

        var threads = graph.system().named("threads").strips(64, 28).world().inherit("position", "lifetime");
        places.trigger(TriggerBlock.BIRTH, threads).input("count", 2);
        change(threads.starter(), "targetPosition", Composition.OVERWRITE, get("position"));
        var path = threads.update(PathBlock.class).option(PathBlock.WAY, PathBlock.TWO_POINTS);
        with(path, "from", sum(get("targetPosition"), new Vector3f(0, 14, 0)), "to", get("targetPosition"), "end", smoothstep(0f, 0.12f, lived()), "start", smoothstep(0.55f, 1.05f, lived()));
        threads.update(JaggedBlock.class).option(JaggedBlock.CHANGES, JaggedBlock.SMOOTHLY).option(JaggedBlock.ROUNDED, true).input("amplitude", 0.3f).input("bends", 5f).input("octaves", 2).input("rate", 1.6f);
        var water = shades(strands(0.3f, 1.3f, -0.9f), DARK, TEAL, LIGHT, PALE, CREST);
        water.cameraFade.setEnable(true);
        water.cameraFade.near = 7;
        water.cameraFade.range = 3;
        var thread = shaded(ribbon(threads, water, COVERS), 1);
        large(thread, eachStrip(0.18f, 0.45f));
        data(thread, lerp(0.25f, 0.85f, smoothstep(0.4f, 1f, lived())), 0f);

        var lands = answer("where they land", 64).inherit("position");
        places.trigger(TriggerBlock.BIRTH, lands).input("count", 1);
        lives(lands, 1.1f);
        var star = foamy(quad(lands, "light:star", GLOWS));
        large(star, 1.4f);
        change(star, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 0.15f, 0));
        waxes(star, "alpha", 0, 0, 0.06f, 1, 0.35f, 0.5f, 0.6f, 0, 1, 0);
        for (int i = 0; i < 2; i++) {
            var ripple = dissolves(shades(picture("shock_ring"), TEAL, LIGHT, PALE), "foam_flow", 1, 1);
            ripple.dissolve.softness = 0.5f;
            var rings = shaded(painted(lands, ripple, COVERS, 0.8f, times(easedOut(lived()), sum(random(2.4f, 3.8f), i * -1.2f))), 1).called(i == 0 ? "ripple" : "the one behind it");
            data(rings, lerp(0f, 0.6f, lived()), 0f);
            waxes(rings, "alpha", 0, 1, 0.5f, 0.8f, 1, 0);
        }
        var glow = foamy(painted(lands, lit(), GLOWS, 0.6f, 2.6f));
        waxes(glow, "alpha", 0, 0, 0.06f, 0.35f, 0.6f, 0, 1, 0);

        var drops = answer("drops where they land", 512).inherit("position");
        places.trigger(TriggerBlock.BIRTH, drops).input("count", 14);
        change(drops.starter(), SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 0.05f, 0));
        flies(drops, random(new Vector3f(-1.4f, 1.5f, -1.4f), new Vector3f(1.4f, 4.4f, 1.4f)));
        fineDrops(drops, 0.35f, 0.8f, 0.12f, 9.8f);
    }

    // ---- the end -----------------------------------------------------------------------------

    private void thrown() {
        // a wall of it that is torn at its rim, and pieces that come off
        var wall = burst("crown", 1, 1, THROWS);
        lives(wall, 0.62f);
        stands(wall, ground(0));
        for (int i = 0; i < 2; i++) {
            var glassy = dissolves(shades(picture("foam_burst"), 0x00295463, 0x10295463, 0x3046889B, 0xA0A9D9E5, 0xFFF2FBFF), "water_strands", 1, 5);
            glassy.main.texture.wrap(KilaTexture.Wrap.CLIP, KilaTexture.Wrap.REPEAT);
            glassy.main.texture.tiling(i == 0 ? 0.86f : 0.95f, i == 0 ? 2 : 3);
            glassy.main.texture.offset.set(0.02f, i * 0.3f);
            glassy.dissolve.direction = KilaDissolve.Direction.U;
            glassy.dissolve.directionWeight = 0.5f;
            glassy.dissolve.softness = 0.8f;
            glassy.vertexOffset.setEnable(true);
            glassy.vertexOffset.strength.value = 0.9f;
            glassy.vertexOffset.bidirectional = true;
            glassy.vertexOffset.texture.tiling(0.6f, 4).scroll(0, 0);
            var sheet = shaded(mesh(wall, "vfx/ring", glassy, COVERS), 1).called(i == 0 ? "wall" : "behind it");
            aims(sheet, UP);
            large(sheet, 1f);
            var out = times(radius(i == 0 ? 2 : 1.6f), lerp(0.95f, 1.35f, easedOut(lived())));
            var up = times(sine(times(least(sum(times(lived(), 1.1f), 0.12f), 1f), 3.1416f)), i == 0 ? 4.4f : 5.6f);
            scaled(sheet, vec3(out, out, up));
            data(sheet, lerp(-0.1f, 1.02f, smoothstep(0.15f, 0.9f, lived())), 0f);
        }
        var crown = burst("pieces of the crown", 256, 80, THROWS);
        shaped(crown, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.3f);
        change(crown.starter(), "direction", Composition.OVERWRITE, unit(sum(times(get("position"), vec3(1f, 0f, 1f)), times(UP, random(0.25f, 1.7f)))));
        change(crown.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.55f)), ground(0)));
        lives(crown, 0.35f, 0.8f);
        shaded(torn(crown, shades(oneOf(picture("water_shreds"), 4, 1), DEEP, 0xFF457C8D, LIGHT, 0xFFD6EFF7, CREST), random(1f, 2.6f), random(2.2f, 5.4f), 0.75f, 2.6f), 1);

        var flash = burst("flash", 1, 1, THROWS);
        lives(flash, 0.35f);
        flash.tells(TriggerBlock.BIRTH, "OnThrow", shakes(3.6f, 0.9f, 64), sounds("entity.generic.splash", 2, 0.4f, 0.5f),
                sounds("entity.player.splash.high_speed", 2, 0.5f, 0.6f), sounds("entity.generic.explode", 0.8f, 0.7f, 0.8f));
        stands(flash, ground(0.8f));
        var glow = foamy(quad(flash, "light:glow", GLOWS));
        large(glow, radius(1.5f));
        waxes(glow, "alpha", 0, 1, 0.3f, 0.7f, 1, 0);

        // it runs out over the ground, and is eaten away from the middle
        var sheet = burst("sheet", 1, 1, THROWS + 0.02f);
        lives(sheet, 0.95f);
        stands(sheet, ground(0));
        turned(sheet, new Vector3f(), new Vector3f(0, 360, 0));
        var runs = times(radius(3.1f), lerp(0.3f, 1f, easedOut(smoothstep(0f, 0.3f, get("age")))));
        for (int i = 0; i < 2; i++) {
            var material = i == 0 ? dissolves(shades(picture("foam_burst"), 0xFF35788B, 0xFF4B93A8, 0xFF6CAEC1, PALE, CREST), "foam_flow", 3.5f, 3.5f)
                    : dissolves(shades(picture("foam_flow"), DARK, TEAL, PALE, CREST), "noise_value", 2.6f, 2.6f);
            material.main.texture.wrap(i == 0 ? KilaTexture.Wrap.CLIP : KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
            material.main.texture.polar = i == 0;
            if (i == 1) {
                material.main.texture.tiling(3, 3);
                material.mask1.setEnable(true);
                material.mask1.texture.texture = MaterialLibrary.texture("mask_round");
                material.mask1.power = 0.2f;
            }
            material.dissolve.direction = KilaDissolve.Direction.RADIAL;
            material.dissolve.directionWeight = 0.72f;
            material.dissolve.softness = i == 0 ? 0.5f : 0.22f;
            var output = shaded(painted(sheet, material, COVERS, 1.2f, i == 0 ? runs : times(runs, 0.86f)), 0.95f).called(i == 0 ? "water" : "lace");
            data(output, i == 0 ? lerp(-0.2f, 1.02f, smoothstep(0.22f, 0.62f, lived())) : lerp(0.2f, 1.02f, smoothstep(0.24f, 0.95f, lived())), 0f);
            change(output, "alpha", Composition.MULTIPLY, i == 0 ? 0.95f : smoothstep(0.24f, 0.42f, lived()));
            if (i == 0) brighten(output, lerp(1.05f, 0.7f, smoothstep(0.14f, 0.34f, lived())));
        }

        var drops = burst("drops of it", 2048, 1200, THROWS);
        shaped(drops, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.4f);
        flies(drops, sum(times(get("position"), random(4f, 19f)), random(new Vector3f(-1, 2, -1), new Vector3f(1, 17, 1))));
        change(drops.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.3f)), ground(0.2f)));
        fineDrops(drops, 0.35f, 1.05f, 0.15f, 13);

        var clouds = burst("clouds of it", 128, 45, THROWS);
        shaped(clouds, VFXShapes.CIRCLE, "radius", 1f, "thickness", 0.4f);
        flies(clouds, sum(times(get("position"), random(8f, 30f)), random(new Vector3f(-0.5f, 1, -0.5f), new Vector3f(0.5f, 9, 0.5f))));
        change(clouds.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(times(get("position"), radius(0.25f)), ground(0.6f)));
        lives(clouds, 0.3f, 0.6f);
        clouds(clouds, 2, 4.6f, 0.5f, 0xFF45788A, 0xFF86B9CA, 0xFFC6E6F0, CREST);
    }

    private void lights() {
        var glow = burst("light", 1, 1, WHIRLS);
        lives(glow, THROWS - WHIRLS + 1.2f);
        stands(glow, new Vector3f(0, 2.4f, 0));
        wet(light(glow, radius(2), sum(sum(times(during(WHIRLS, 0.03f, WHIRLS + 0.12f, 0.6f), 40f), times(during(WHIRLS, 0.3f, THROWS, 0.3f), 14f)), times(during(THROWS, 0.03f, THROWS + 0.12f, 0.8f), 90f))));
        var bursting = answer("light of the bubbles", 8).inherit("position");
        bubbles.trigger(TriggerBlock.DEATH, bursting).input("count", 1);
        lives(bursting, 0.5f);
        wet(light(bursting, 7f, times(minus(1f, lived()), 30f)));
        var hands = burst("light of the hands", 1, 1, 0);
        lives(hands, BURSTS);
        stands(hands, new Vector3f(0, 1.8f, -1.6f));
        wet(light(hands, 8f, times(comesAndGoes(0.1f, 0.5f), 7f)));
    }
}
