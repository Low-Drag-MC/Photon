package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.math.vector.CrossNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaFresnel;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RhythmNode;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * A serpent of light that comes swimming along a way, lies down in a coil and raises its head, looks along z, and strikes that way again and
 * again until it is told to end. Its body is a strip that slides along the way; where its head is all of it follows.
 */
final class SerpentPreset extends SpellPreset {
    private static final String THICK = "thickness", GLOW = "glow", EYES = "eyes", BREATH = "breath", WAY = "way", STRIKE = "strike";
    /** Seconds: how long it takes to come, when it first draws back to strike, how often it does, and how long it takes to leave. */
    private static final float COMES = 2.4f, FIRST = 5.2f, EVERY = 7.5f, LEAVES = 1.4f;
    private static final int POINTS = 256;
    /** Blocks. */
    private static final float BODY = 33;

    private static final HDRColor LAVENDER = new HDRColor(0.6f, 0.56f, 1, 1, 1.3f), VIOLET = new HDRColor(0.62f, 0.16f, 1, 1, 1.6f), RED = new HDRColor(1, 0.1f, 0.13f, 1, 3);

    private final float shareOfBody, raisedFrom;

    private SerpentPreset(VFXGraph graph) {
        super(graph);
        float far = length(calm()), raised = length(raised(CALM));
        shareOfBody = BODY / far;
        raisedFrom = 1 - raised / far;
    }

    static void build(VFXGraph graph) {
        var preset = new SerpentPreset(graph);
        preset.body();
        preset.head();
        preset.wake();
        preset.haze();
        preset.ground();
        preset.breath();
        graph.arrange();
    }

    // ---- the way it goes ---------------------------------------------------------------------

    private static final float[][] COMING = {{-8, 0.85f, -25}, {-5.2f, 0.85f, -16}, {-6.2f, 0.85f, -9.5f}, {-4.9f, 0.85f, -4}};
    private static final float[][] CALM = {{-2.2f, 1.15f, 2.7f}, {-1.75f, 2.3f, 3.6f}, {-1.45f, 3.9f, 3.1f}, {-1.2f, 5.5f, 2}, {-1.05f, 7, 1.5f}, {-0.95f, 8.3f, 2.2f}, {-0.9f, 8.7f, 3.5f}, {-0.85f, 8.1f, 4.7f}, {-0.8f, 7.1f, 5.4f}};
    private static final float[][] STRUCK = {{-2.2f, 1.15f, 2.7f}, {-1.75f, 2.3f, 3.6f}, {-1.45f, 3.7f, 3.6f}, {-1.2f, 5.2f, 3.3f}, {-1.05f, 6.4f, 4.1f}, {-0.95f, 6.4f, 5.5f}, {-0.9f, 5.5f, 6.8f}, {-0.85f, 4.5f, 7.9f}, {-0.8f, 3.6f, 9.3f}};

    private static List<Vector3f> calm() {
        return through(CALM);
    }

    private static List<Vector3f> raised(float[][] raised) {
        var points = new ArrayList<Vector3f>();
        points.add(coiled(380));
        for (var each : raised) points.add(new Vector3f(each));
        return points;
    }

    private static Vector3f coiled(float degrees) {
        float far = Mth.lerp(degrees / 380, 4.7f, 3);
        return new Vector3f(-far * Mth.cos(degrees * Mth.DEG_TO_RAD), 0.85f, far * Mth.sin(degrees * Mth.DEG_TO_RAD));
    }

    private static List<Vector3f> through(float[][] raised) {
        var points = new ArrayList<Vector3f>();
        for (var each : COMING) points.add(new Vector3f(each));
        for (int i = 0; i < 380; i += 20) points.add(coiled(i));
        points.addAll(raised(raised));
        return points;
    }

    private static float length(List<Vector3f> points) {
        float all = 0;
        for (int i = 1; i < points.size(); i++) all += points.get(i).distance(points.get(i - 1));
        return all;
    }

    /** As many places all as far from each other as there are blocks, so that it moves evenly. */
    private static ListValue even(List<Vector3f> points) {
        var fine = new ArrayList<Vector3f>();
        for (int i = 0; i < points.size() - 1; i++) {
            var a = points.get(Math.max(i - 1, 0));
            var b = points.get(i);
            var c = points.get(i + 1);
            var d = points.get(Math.min(i + 2, points.size() - 1));
            for (int k = 0; k < 16; k++) {
                float t = k / 16f, s = 1 - t;
                var p = new Vector3f(c).sub(a).div(6).add(b);
                var q = new Vector3f(b).sub(d).div(6).add(c);
                fine.add(new Vector3f(b).mul(s * s * s).add(p.mul(3 * s * s * t)).add(q.mul(3 * s * t * t)).add(new Vector3f(c).mul(t * t * t)));
            }
        }
        fine.add(points.getLast());
        int count = Math.round(length(points));
        float step = length(fine) / count, left = 0;
        var items = new ArrayList<Vector4f>();
        for (int i = 1; i < fine.size(); i++) {
            float size = fine.get(i).distance(fine.get(i - 1));
            for (; left <= size && items.size() < count; left += step) items.add(new Vector4f(new Vector3f(fine.get(i - 1)).lerp(fine.get(i), left / size), 1).add(0, GROUND, 0, 0));
            left -= size;
        }
        items.add(new Vector4f(fine.getLast(), 1).add(0, GROUND, 0, 0));
        return new ListValue(items);
    }

    /** Where on its way its head is, from 0 to 1: ever slower. */
    private Value headAt() {
        var left = minus(1f, least(over(effectTime(), COMES), 1f));
        return minus(1f, times(left, left)).called("How far its head has come");
    }

    /** Since it last began to draw back. */
    private Value sinceStrike() {
        var node = graph.node(RhythmNode.class).option(RhythmNode.SHAPE, RhythmNode.SAW).option(RhythmNode.TIME, RhythmNode.EFFECT_TIME);
        return new Value(with(node, RhythmNode.HIGHEST, EVERY, "rate", 1 / EVERY, "phase", -FIRST / EVERY), "value").called("Since it drew back");
    }

    private Value in(Value time, float begins, float rise, float ends, float fall) {
        var node = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.CUSTOM);
        return new Value(with(node, "time", time, "begins", begins, "rise", rise, "ends", ends, "fall", fall), "value");
    }

    private VFXSystemBuilder.Node along(VFXSystemBuilder.Context context, String list, Supplier<ListValue> initial, Value share) {
        var path = context.block(PathBlock.class).option(PathBlock.WAY, PathBlock.LIST).option(PathBlock.BY, PathBlock.CUSTOM);
        list(list, initial, path);
        put(path, "share", share);
        return path;
    }

    /** Puts every particle where the body is at this share of the way, and lets {@code direction} be where that goes. */
    private void lies(VFXSystemBuilder.Context context, Value share) {
        along(context, STRIKE, () -> even(through(STRUCK)), share);
        for (var each : List.of("position", "direction")) {
            with(custom(context.block(SetAttributeBlock.Any.class), "struck " + each, "Vec3").option(Composition.OPTION, Composition.OVERWRITE), "value", get(each));
        }
        along(context, WAY, () -> even(calm()), share);
        var since = sinceStrike();
        var strikes = minus(in(since, 0.62f, 0.17f, 2.6f, 1.1f), times(in(since, 0, 0.55f, 0.72f, 0.12f), 0.22f)).called("How far it strikes");
        for (var each : List.of("position", "direction")) put(change(context, each, Composition.BLEND, get("struck " + each, "Vec3")), "blend", strikes);
        var loose = smoothstep(raisedFrom, 1f, share);
        var sways = vec3(times(sine(times(effectTime(), 1.15f)), 0.42f), times(sine(times(effectTime(), 1.9f)), 0.2f), times(sine(sum(times(effectTime(), 0.85f), 1f)), 0.34f));
        change(context, SetAttributeBlock.Position.class, Composition.ADD, times(sways, times(loose, loose)));
    }

    /** What is up for it: straight up on the ground, and back in the plane its neck is raised in. */
    private Value back(Value share) {
        return either(isLess(share, raisedFrom), UP, unit(value(CrossNode.class, "out", "a", get("direction"), "b", new Vector3f(1, 0, 0)))).called("Its back");
    }

    // ---- itself ------------------------------------------------------------------------------

    private Value gone() {
        return smoothstep(0f, LEAVES, value(EffectTimeNode.class, "stopped")).called("How much of it is gone");
    }

    /** Bright and blurred as long as it is fast. */
    private Value rushes() {
        return minus(1f, smoothstep(COMES * 0.5f, COMES + 0.3f, effectTime())).called("Still rushes");
    }

    private static KilaMaterial scaly(float along, float around, float bright) {
        var material = picture("scales");
        material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        material.main.texture.tiling(along, around);
        ramp(material, 0xFF0A0826, 0xFF221F68, 0xFF4850A4, 0xFF7E8ED8, 0xFFC0D2FF);
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.bump = KilaShading.Bump.HEIGHT;
        material.shading.height.texture = MaterialLibrary.texture("scales");
        material.shading.height.noise = KilaTexture.Noise.TEXTURE;
        material.shading.height.tiling(along, around);
        material.shading.bumpStrength = 0.5f;
        material.shading.ambient = 0.2f;
        material.shading.lightDirection = new Vector3f(0.1f, 1, 0.2f);
        material.shading.lightColor = new HDRColor(0.86f, 0.9f, 1, 1, bright);
        material.fresnel.setEnable(true);
        material.fresnel.mode = KilaFresnel.Mode.RIM;
        material.fresnel.color = new HDRColor(0.62f, 0.58f, 1, 1, 2.4f);
        material.fresnel.power = 2.6f;
        material.doubleSided = false;
        return material;
    }

    private void body() {
        var body = graph.system().named("body").strips(1, POINTS).world().ends(LEAVES);
        body.spawn(SpawnBurstBlock.class).input("count", 1);
        var at = value(OnStripNode.class, "along");
        var share = minus(headAt(), times(at, shareOfBody)).called("Where on the way");
        lies(body.updater(), share);

        var thick = times(times(sum(0.88f, times(smoothstep(0f, 0.3f, at), 0.12f)), sum(0.03f, times(smoothstep(0f, 0.42f, minus(1f, at)), 0.97f))), smoothstep(0f, 0.05f, share)).called("How thick it is there");
        for (int i = 0; i < 4; i++) {
            var material = i == 0 ? scaly(20, 4, 1.35f) : picture(i == 1 ? "trail_streaks" : i == 2 ? "trail_soft" : "mist_strands");
            if (i == 0) dissolves(material, "noise_wisps", 12, 1);
            if (i % 2 == 1) {
                material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
                if (i == 1) material.main.texture.tiling(5, 3).scroll(-1.4f, 0);
                else material.main.texture.tiling(5, 2).scroll(0.22f, 0.05f);
                material.fresnel.setEnable(true);
                material.fresnel.mode = KilaFresnel.Mode.FADE_EDGES;
                material.fresnel.power = 0.6f;
            }
            var blend = i == 0 ? SOLID : GLOWS;
            var output = body.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(drawn(material, blend), blend)
                    .called(i == 0 ? "scales" : i == 1 ? "rushing light" : i == 2 ? "halo" : "mist on it");
            if (i != 2) {
                output.option(RibbonOutputContext.SECTION, RibbonOutputContext.TUBE).option(RibbonOutputContext.SIDES, 28).option(RibbonOutputContext.FACING, RibbonOutputContext.LEAST_TWIST);
                put(output, "axis", back(headAt()));
            }
            large(output, times(thick, number(THICK, 0.85f, i == 0 ? 2 : i == 1 ? 2.16f : i == 2 ? 4.6f : 2.5f)));
            if (i == 0) {
                data(output, lerp(-0.05f, 1.15f, smoothstep(minus(1f, at), 1f, sum(times(gone(), 1.6f), -0.6f))), 0.12f);
                burns(output, GLOW, LAVENDER);
                brighten(output, sum(0.8f, times(rushes(), 0.1f)));
            } else {
                tint(output, GLOW, LAVENDER);
                change(output, "alpha", Composition.MULTIPLY, times(minus(1f, gone()), i == 1 ? sum(0.03f, times(rushes(), 0.4f)) : i == 2 ? sum(0.055f, times(rushes(), 0.05f)) : sum(0.03f, times(minus(1f, smoothstep(0f, 0.3f, at)), 0.12f))));
            }
        }
    }

    /** One that is always where its head is. */
    private VFXSystemBuilder atHead(String name) {
        var system = graph.system().named(name).capacity(1).world().ends(LEAVES);
        system.spawn(SpawnBurstBlock.class).input("count", 1);
        lies(system.updater(), headAt());
        return system;
    }

    private void head() {
        var head = atHead("head");
        for (int i = 0; i < 2; i++) {
            KilaMaterial material;
            if (i == 0) {
                material = scaly(3, 2, 1.0f);
                material.shading.bumpStrength = 0.3f;
                material.fresnel.color = new HDRColor(0.66f, 0.62f, 1, 1, 1.9f);
                material.fresnel.power = 1.8f;
                dissolves(material, "noise_wisps", 1, 1);
            } else {
                material = new KilaMaterial();
                material.main.texture.texture = KilaTextures.WHITE;
                material.worldLight = false;
            }
            var output = mesh(head, i == 0 ? "vfx/serpent_head" : "vfx/serpent_eyes", material, SOLID).called(i == 0 ? "head" : "eyes");
            with(output.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", get("direction"), "up", back(headAt()));
            large(output, times(number(THICK, 0.85f, 1.95f), minus(1f, times(smoothstep(0.75f, 1f, gone()), i))));
            if (i == 0) {
                data(output, lerp(-0.05f, 1.15f, smoothstep(0.55f, 1f, gone())), 0.12f);
                burns(output, GLOW, LAVENDER);
                brighten(output, sum(1f, times(rushes(), 0.8f)));
            } else tint(output, EYES, RED);
        }
        var eyes = quad(head, "light:orb", GLOWS).called("glow of the eyes");
        large(eyes, times(flickers(2.4f, 3f, 14), minus(1f, gone())));
        change(eyes, SetAttributeBlock.Position.class, Composition.ADD, sum(times(get("direction"), 1.65f), times(back(headAt()), 0.5f)));
        tint(eyes, EYES, RED);
        change(eyes, "alpha", Composition.MULTIPLY, 0.7f);

        var light = light(head, 9f, times(minus(1f, gone()), 9f));
        change(light, SetAttributeBlock.Position.class, Composition.ADD, times(get("direction"), 1.5f));
        tint(light, GLOW, LAVENDER);
    }

    // ---- around it ---------------------------------------------------------------------------

    /** Torn off it while it rushes past. */
    private void wake() {
        var mist = flow("mist of the wake", 512, 260, 0.1f, COMES - 0.3f);
        lies(mist.starter(), minus(headAt(), random(-0.01f, 0.14f)));
        change(mist.starter(), SetAttributeBlock.Position.class, Composition.ADD, random(new Vector3f(-1, -0.9f, -1), new Vector3f(1, 0.8f, 1)));
        flies(mist, sum(times(get("direction"), random(1f, 7f)), random(new Vector3f(-0.8f, -0.1f, -0.8f), new Vector3f(0.8f, 1, 0.8f))));
        mist.update(DragBlock.class).input("drag", 2.5f);
        lives(mist, 0.6f, 1.5f);
        mist.start(SetAttributeBlock.Size.class).onTheWay(1.4f, 3.2f);
        turned(mist, new Vector3f(0, 0, -180), new Vector3f(0, 0, 180));
        var output = quad(mist, soft(oneOf(picture("smoke_puff"), 2, 2), 0.8f), COVERS).called("puff");
        waxes(output, "size", 0, 0.6f, 1, 1.5f);
        waxes(output, "alpha", 0, 0, 0.15f, 0.34f, 1, 0);
        cools(output, 0xFF8078E8, 0xFF4A40A8, 0xFF241E58);

        var sparks = flow("sparks of the wake", 1024, 420, 0.1f, COMES - 0.3f);
        lies(sparks.starter(), minus(headAt(), random(0f, 0.12f)));
        change(sparks.starter(), SetAttributeBlock.Position.class, Composition.ADD, random(new Vector3f(-1, -0.9f, -1), new Vector3f(1, 0.3f, 1)));
        flies(sparks, sum(times(get("direction"), random(3f, 14f)), random(new Vector3f(-3, 0.5f, -3), new Vector3f(3, 5, 3))));
        tint(sprays(sparks, 0.3f, 0.9f, 0.035f), GLOW, LAVENDER);
    }

    /** Rises from its head and its neck as long as it is there. */
    private void haze() {
        var haze = graph.system().named("haze").capacity(256).world();
        haze.spawn(SpawnRateBlock.class).input("rate", 110);
        lies(haze.starter(), minus(headAt(), times(random(0f, 1f), random(0f, 0.09f))));
        flies(haze, sum(times(get("direction"), random(-2.4f, -0.8f)), random(new Vector3f(-0.3f, 0.5f, -0.3f), new Vector3f(0.3f, 1.8f, 0.3f))));
        change(haze.starter(), SetAttributeBlock.Position.class, Composition.ADD, sum(times(get("direction"), random(0f, 1.2f)), random(new Vector3f(-0.6f, -0.5f, -0.6f), new Vector3f(0.6f, 0.8f, 0.6f))));
        haze.update(TurbulenceBlock.class).input("strength", 1.4f).input("frequency", 0.35f);
        lives(haze, 0.8f, 1.9f);
        haze.start(SetAttributeBlock.Size.class).onTheWay(1.1f, 2.4f);
        var smoke = dissolves(oneOf(picture("smoke_puff"), 2, 2), "mist_strands", 0.6f, 0.5f);
        smoke.dissolve.softness = 0.3f;
        var output = quad(haze, smoke, GLOWS).called("wisp");
        faces(output, OrientBlock.VELOCITY);
        scaled(output, vec3(0.8f, 1.9f, 1f));
        waxes(output, "size", 0, 0.5f, 1, 1.5f);
        tint(output, GLOW, LAVENDER);
        waxes(output, "alpha", 0, 0, 0.3f, 0.11f, 1, 0);
        cools(output, 0xFFD8D0FF, 0xFF9080F0, 0xFF6030B0);
        data(output, lerp(0.15f, 0.9f, lived()), 0f);
    }

    private void ground() {
        var ground = graph.system().named("light on the ground").capacity(1).world().ends(LEAVES);
        ground.spawn(SpawnBurstBlock.class).input("count", 1);
        stands(ground, new Vector3f(0, GROUND, 0));
        var there = times(smoothstep(COMES * 0.45f, COMES, effectTime()), minus(1f, gone())).called("Is there");
        String[] called = {"glow", "whirling light", "foam", "swirl"};
        float[] sizes = {30, 14, 15.5f, 17}, bright = {0.11f, 0.13f, 0.3f, 0.11f};
        for (int i = 0; i < called.length; i++) {
            var material = i == 0 ? picture("glow_soft") : i == 1 ? whirling("caustics", 1.1f, 2, "mask_round") : i == 2 ? whirling("foam_flow", 4, 1, "brush_ring") : picture("swirl");
            var output = painted(ground, material, GLOWS, 0.9f, sizes[i]).called(called[i]);
            if (i == 3) change(output, "angle", Composition.OVERWRITE, vec3(0f, sum(times(effectTime(), 40), times(headAt(), 900)), 0f));
            tint(output, GLOW, LAVENDER);
            change(output, "alpha", Composition.MULTIPLY, times(there, bright[i]));
        }
        splashes();
        mist();
        var light = light(ground, 13f, times(there, flickers(9, 11, 9)));
        change(light, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 1.2f, 0));
        tint(light, GLOW, LAVENDER);

        var rings = graph.system().named("rings on the ground").capacity(16).world();
        rings.spawner().input(SpawnContext.DELAY_BEFORE, COMES * 0.75f);
        rings.spawn(SpawnRateBlock.class).input("rate", 1.7f);
        stands(rings, new Vector3f(0, GROUND, 0));
        lives(rings, 1.9f);
        turned(rings, new Vector3f(0, -180, 0), new Vector3f(0, 180, 0));
        var ring = painted(rings, picture("brush_ring"), GLOWS, 0.9f, lerp(7.5f, 12.5f, lived())).called("ring");
        tint(ring, GLOW, LAVENDER);
        waxes(ring, "alpha", 0, 0, 0.2f, 0.34f, 1, 0);

        var veins = graph.system().named("veins of light").capacity(24).world();
        veins.spawner().input(SpawnContext.DELAY_BEFORE, COMES * 0.8f);
        veins.spawn(SpawnRateBlock.class).input("rate", 9);
        var angle = random(0f, Mth.TWO_PI);
        change(veins.starter(), "direction", Composition.OVERWRITE, vec3(cosine(angle), 0f, sine(angle)));
        stands(veins, sum(times(get("direction"), 6.4f), new Vector3f(0, GROUND, 0)));
        lives(veins, 0.4f, 1.2f);
        var vein = painted(veins, picture("trail_electric"), GLOWS, 0.6f, random(3.2f, 5.6f)).called("vein");
        aims(vein, value(CrossNode.class, "out", "a", get("direction"), "b", UP));
        scaled(vein, vec3(1f, over(1.2f, get("size")), 0.16f));
        tint(vein, GLOW, LAVENDER);
        change(vein, "alpha", Composition.MULTIPLY, times(flickers(0.1f, 1, 16), comesAndGoes(0.1f, 0.3f)));

        var motes = graph.system().named("motes").capacity(256).world();
        motes.spawner().input(SpawnContext.DELAY_BEFORE, COMES * 0.6f);
        motes.spawn(SpawnRateBlock.class).input("rate", 70);
        var where = random(0f, Mth.TWO_PI);
        stands(motes, sum(times(vec3(cosine(where), 0f, sine(where)), random(2.2f, 6f)), new Vector3f(0, GROUND + 0.1f, 0)));
        flies(motes, random(new Vector3f(-0.4f, 0.3f, -0.4f), new Vector3f(0.4f, 1.8f, 0.4f)));
        lives(motes, 0.8f, 2.4f);
        tint(twinkles(motes, 0.05f, 0.16f), GLOW, LAVENDER);
    }

    private static KilaMaterial whirling(String picture, float across, float around, String mask) {
        var material = picture(picture);
        material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        material.main.texture.polar = true;
        material.main.texture.tiling(across, around).scroll(-0.1f, 0.12f);
        material.mask1.setEnable(true);
        material.mask1.texture.texture = MaterialLibrary.texture(mask);
        return material;
    }

    private VFXSystemBuilder around(String name, int capacity, float perSecond, float near, float far, float up) {
        var system = graph.system().named(name).capacity(capacity).world();
        system.spawner().input(SpawnContext.DELAY_BEFORE, COMES * 0.6f);
        system.spawn(SpawnRateBlock.class).input("rate", perSecond);
        var angle = random(0f, Mth.TWO_PI);
        stands(system, sum(times(vec3(cosine(angle), 0f, sine(angle)), random(near, far)), new Vector3f(0, GROUND + up, 0)));
        return system;
    }

    /** What it lies in laps against it. */
    private void splashes() {
        var splashes = around("splashes", 64, 26, 5.4f, 6.4f, 0.25f);
        lives(splashes, 0.35f, 0.8f);
        splashes.start(SetAttributeBlock.Size.class).onTheWay(0.6f, 1.3f);
        var material = dissolves(oneOf(picture("splash_tongues"), 4, 1), "noise_wisps", 0.8f, 0.5f);
        var output = quad(splashes, material, GLOWS).called("splash");
        scaled(output, vec3(1.5f, 1f, 1f));
        waxes(output, "size", 0, 0.3f, 0.4f, 1, 1, 0.9f);
        tint(output, GLOW, LAVENDER);
        waxes(output, "alpha", 0, 0.4f, 0.5f, 0.35f, 1, 0);
        data(output, times(lived(), 0.6f), 0f);
    }

    private void mist() {
        var mist = around("mist on the ground", 128, 34, 3.5f, 9, 0.35f);
        flies(mist, random(new Vector3f(-0.4f, 0, -0.4f), new Vector3f(0.4f, 0.25f, 0.4f)));
        lives(mist, 1.6f, 3.2f);
        mist.start(SetAttributeBlock.Size.class).onTheWay(2.2f, 4.6f);
        turned(mist, new Vector3f(0, 0, -180), new Vector3f(0, 0, 180));
        var output = quad(mist, soft(oneOf(picture("smoke_puff"), 2, 2), 1.2f), GLOWS).called("mist");
        tint(output, GLOW, LAVENDER);
        waxes(output, "alpha", 0, 0, 0.35f, 0.05f, 1, 0);
    }

    // ---- when it strikes ---------------------------------------------------------------------

    /** Where its mouth is when it has struck, and the way it looks then. */
    private void mouth(VFXSystemBuilder system) {
        along(system.starter(), STRIKE, () -> even(through(STRUCK)), sum(1f, 0f));
        change(system.starter(), SetAttributeBlock.Position.class, Composition.ADD, times(get("direction"), 2.6f));
    }

    private VFXSystemBuilder breathes(String name, int capacity, float perSecond, float from, float seconds) {
        var system = graph.system().named(name).capacity(capacity).world();
        system.spawner().option(SpawnContext.RUNS, SpawnContext.AGAIN).input(SpawnContext.DELAY_BEFORE, FIRST + from).input(SpawnContext.DURATION, seconds)
                .input(SpawnContext.DELAY_AFTER, EVERY - FIRST - from - seconds);
        system.spawn(SpawnRateBlock.class).input("rate", perSecond);
        mouth(system);
        return system;
    }

    private void breath() {
        var flames = breathes("breath", 512, 420, 0.76f, 0.7f);
        flies(flames, sum(times(get("direction"), random(7f, 30f)), random(new Vector3f(-2.4f, -1.6f, -2.4f), new Vector3f(2.4f, 2.8f, 2.4f))));
        flames.update(DragBlock.class).input("drag", 2.6f);
        flames.update(TurbulenceBlock.class).input("strength", 5).input("frequency", 0.5f);
        lives(flames, 0.35f, 1.1f);
        flames.start(SetAttributeBlock.Size.class).onTheWay(0.7f, 1.9f);
        turned(flames, new Vector3f(0, 0, -180), new Vector3f(0, 0, 180));
        var fire = dissolves(oneOf(picture("smoke_puff"), 2, 2), "noise_wisps", 0.8f, 0.8f);
        fire.dissolve.softness = 0.25f;
        var output = quad(flames, fire, GLOWS).called("flame");
        waxes(output, "size", 0, 0.35f, 0.3f, 1, 1, 1.5f);
        tint(output, BREATH, VIOLET);
        cools(output, 0xFFFFB8F8, 0xFFE070FF, 0xFFA038F8, 0xFF4810A0);
        change(output, "alpha", Composition.MULTIPLY, 0.36f);
        data(output, lerp(-0.1f, 1.05f, smoothstep(0.15f, 1f, lived())), 0.05f);

        var embers = breathes("embers", 1024, 900, 0.77f, 0.6f);
        flies(embers, sum(times(get("direction"), random(3f, 34f)), random(new Vector3f(-6, -2, -6), new Vector3f(6, 9, 6))));
        tint(sprays(embers, 0.5f, 1.7f, 0.07f), BREATH, VIOLET);

        var flash = graph.system().named("flash").capacity(2).world();
        flash.spawn(SpawnPeriodicBlock.class).input("count", 1).input("first", FIRST + 0.79f).input("period", EVERY);
        mouth(flash);
        change(flash.starter(), SetAttributeBlock.Position.class, Composition.ADD, times(get("direction"), 1.6f));
        lives(flash, 0.9f);
        var glare = quad(flash, "light:orb", GLOWS);
        large(glare, 5f);
        tint(glare, BREATH, VIOLET);
        waxes(glare, "alpha", 0, 1, 0.3f, 0.45f, 1, 0);
        var light = light(flash, 13f, times(minus(1f, lived()), 42f));
        tint(light, BREATH, VIOLET);
        var spot = painted(flash, picture("glow_soft"), GLOWS, 3.5f, 13f);
        tint(spot, BREATH, VIOLET);
        waxes(spot, "alpha", 0, 0.8f, 0.4f, 0.5f, 1, 0);
        flash.tells(TriggerBlock.BIRTH, "OnStrike", shakes(1.3f, 0.6f, 40), sounds("entity.ender_dragon.growl", 1, 1.1f, 1.3f), sounds("entity.blaze.shoot", 1.2f, 0.6f, 0.8f));
    }
}
