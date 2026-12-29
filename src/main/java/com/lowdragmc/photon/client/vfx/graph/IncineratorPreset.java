package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.nodes.channel.CombineNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.NormalizeNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.AddNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.vector.RotateAboutAxisNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaColorLink;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.CameraOffsetBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CountNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Painted fire: strokes gather in a hand, rings tighten, a cross flashes, and after a moment of nothing a beam as thick as a house. What it hit goes on burning. */
final class IncineratorPreset extends PresetNodes {
    private static final String FROM = "from", TO = "to", WIDTH = "width", LASTS = "lasts", HOT = "hot", RIM = "rim";
    private static final float FLASHES = 2.15f, FIRES = 2.8f, REACH = 48, BURNS = 3;

    private final Set<String> known = new HashSet<>();

    private IncineratorPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new IncineratorPreset(graph);
        preset.slashes();
        preset.drawnIn();
        preset.rings();
        preset.flash();
        preset.haze();
        preset.beam();
        preset.muzzle();
        preset.torn();
        preset.lastRing();
        preset.embers();
        preset.burning();
        preset.lights();
        graph.arrange();
    }

    // ---- what one can change -----------------------------------------------------------------

    private Value place(String name, Vector3f initial) {
        var node = graph.node(AddNode.class).input("b", 0f);
        if (known.add(name)) graph.expose(name, RenderTypeGraphTypes.VEC3, initial, node.model(), "a");
        else graph.read(name, node.model(), "a");
        return new Value(node, "out");
    }

    private Value from() {
        return place(FROM, new Vector3f(1.2f, 1.6f, 0));
    }

    private Value to() {
        return place(TO, new Vector3f(10, 0.5f, 0));
    }

    private Value toward() {
        return value(NormalizeNode.class, "out", "v", minus(to(), from())).called("The way it goes");
    }

    private Value number(String name, float initial, float times) {
        var node = graph.node(MultiplyNode.class).input("b", times);
        if (known.add(name)) graph.expose(name, TypeHandles.FLOAT, initial, node.model(), "a");
        else graph.read(name, node.model(), "a");
        return new Value(node, "out");
    }

    /** Half as wide as the beam, times that. */
    private Value wide(float times) {
        return number(WIDTH, 2.8f, times / 2);
    }

    /** Which of them it is, from 0. */
    private Value number() {
        return new Value(graph.node(CountNode.class).option(Per.OPTION, Per.PARTICLE), "number");
    }

    private Value ends() {
        return sum(number(LASTS, 1.5f, 1), FIRES);
    }

    /** Between these moments. */
    private void during(VFXSystemBuilder system, Object rate, Object begins, Object ends) {
        put(system.spawn(SpawnRateBlock.class), "rate", either(both(isLess(begins, effectTime()), isLess(effectTime(), ends)), rate, 0f));
    }

    // ---- paint -------------------------------------------------------------------------------

    /** Strokes of a brush cut to a shape: custom data 0 says how much of them is gone and how wide their rim is, 1 is its colour. */
    private static KilaMaterial paint(@Nullable String shape, float weight, float along, float across, boolean lengthwise, float speed) {
        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.worldLight = false;
        var cut = material.dissolve;
        cut.setEnable(true);
        cut.texture.texture = MaterialLibrary.texture("brush");
        cut.texture.tiling(along, across).scroll(speed, 0);
        if (lengthwise) cut.texture.rotation = 90;
        cut.progress.value = 0;
        cut.progress.bindCustom(0, 0, 1);
        cut.edgeWidth.value = 0;
        cut.edgeWidth.bindCustom(0, 1, 1);
        cut.softness = 0.03f;
        cut.edge = KilaDissolve.Edge.REPLACE;
        cut.edgeColorLink.bindCustom(1, KilaColorLink.Mode.REPLACE);
        if (shape != null) {
            cut.direction = KilaDissolve.Direction.TEXTURE;
            cut.directionTexture.texture = MaterialLibrary.texture(shape);
            cut.directionTexture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
            cut.directionWeight = weight;
        }
        return material;
    }

    private VFXSystemBuilder.Context color(VFXSystemBuilder.Context output, Object gone, float rim) {
        change(output, "customData0", Composition.OVERWRITE, value(CombineNode.class, "rgba", "r", gone, "g", rim));
        read(output.block(SetAttributeBlock.Color.class).option(Composition.OPTION, Composition.MULTIPLY), HOT, new HDRColor(1, 0.6f, 0.25f, 1, 1.35f));
        read(set(output.block(SetAttributeBlock.Any.class), "customData1", Composition.OVERWRITE), RIM, new HDRColor(0.95f, 0.055f, 0.012f, 1, 1.3f));
        return output;
    }

    private void read(VFXSystemBuilder.Node node, String name, HDRColor initial) {
        if (known.add(name)) graph.expose(name, TypeHandles.HDR_COLOR, initial, node.model(), "value");
        else graph.read(name, node.model(), "value");
    }

    private static VFXSystemBuilder.Context tube(VFXSystemBuilder system, KilaMaterial material) {
        return mesh(system, "tube", material);
    }

    private static VFXSystemBuilder.Context mesh(VFXSystemBuilder system, String model, KilaMaterial material) {
        material.doubleSided = true;
        return system.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(material, BlendMode.Preset.ALPHA)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/vfx/" + model + ".obj")))));
    }

    private static VFXSystemBuilder.Context quad(VFXSystemBuilder system, KilaMaterial material) {
        return system.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(material, BlendMode.Preset.ALPHA);
    }

    private void aim(VFXSystemBuilder system) {
        with(system.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", toward());
    }

    private void large(VFXSystemBuilder system, Value scale) {
        system.start(SetAttributeBlock.Size.class).input("value", 1f);
        put(system.start(SetAttributeBlock.Scale.class), "value", scale);
    }

    private void lasts(VFXSystemBuilder system, Object min, Object max) {
        put(system.start(SetAttributeBlock.Lifetime.class), "value", random(min, max));
    }

    // ---- gathering ---------------------------------------------------------------------------

    private void slashes() {
        var slashes = graph.system().named("slashes").capacity(64);
        during(slashes, 15f, 0f, 1.25f);
        lasts(slashes, 0.42f, 0.62f);
        change(slashes.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(from(), random(new Vector3f(-0.25f), new Vector3f(0.25f))));
        slashes.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        slashes.start(SetAttributeBlock.Any.class).option("attribute", "angle").onTheWay(new Vector3f(), new Vector3f(0, 0, 360));
        var round = random(1.9f, 3.1f);
        large(slashes, vec3(times(round, 2f), times(round, 2f), random(0.55f, 1.2f)));
        change(slashes.updater(), "angle", Composition.OVERWRITE, vec3(0f, 0f, sum(random(0f, 360f), times(times(lived(), sum(1f, lived())), 170f))));

        var output = tube(slashes, crescent());
        overLife(output, "size", 1, 0.16f);
        color(output, envelope(0.85f, 0.45f, 0.3f, 0.6f), 0.4f);
        var redder = output.block(SetAttributeBlock.Color.class).option(Composition.OPTION, Composition.BLEND);
        put(redder, "blend", lerp(0.8f, 0.3f, lived()));
        graph.read(RIM, redder.model(), "value");
    }

    /** One stroke that goes a quarter around. */
    private static KilaMaterial crescent() {
        var material = paint("brush_taper", 0.6f, 1.6f, 0.35f, false, 0);
        material.dissolve.directionTexture.tiling(3.6f, 1);
        return material;
    }

    /** From one number to another and back again, as life goes on. */
    private Value envelope(float outside, float inside, float rise, float ends) {
        return lerp(outside, inside, envelope(EnvelopeNode.LIFE, 0f, rise, ends, 1 - ends));
    }

    private void drawnIn() {
        var sparks = graph.system().named("drawn in").capacity(256);
        during(sparks, 75f, 0.15f, 2.05f);
        lasts(sparks, 0.16f, 0.3f);
        with(sparks.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.SPHERE.id()).input("radius", 1.05f).input("thickness", 0.45f), "center", from());
        change(sparks.starter(), SetAttributeBlock.Velocity.class, Composition.OVERWRITE, times(get("direction"), random(-2.6f, -1.4f)));
        sparks.update(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.VELOCITY);
        large(sparks, vec3(random(0.04f, 0.075f), random(0.14f, 0.4f), 1f));
        var output = quad(sparks, stroke());
        color(output, envelope(1f, 0.35f, 0.3f, 0.6f), 0.3f);
    }

    private static KilaMaterial stroke() {
        return paint("brush_tip", 0.85f, 0.4f, 0.4f, true, 0);
    }

    private void rings() {
        var gone = smoothstep(2.02f, FLASHES, effectTime()).called("They shut");
        var large = times(times(smoothstep(0.35f, 1.7f, effectTime()), 1.5f), minus(1f, gone)).called("How large they get");
        for (int i = 0; i < 2; i++) {
            var rings = graph.system().named(i == 0 ? "ring" : "rings").capacity(16);
            if (i == 0) {
                rings.spawn(SpawnBurstBlock.class).input("count", 1f);
                rings.start(SetAttributeBlock.Lifetime.class).input("value", FLASHES);
            } else {
                during(rings, 6.5f, 0.5f, 2f);
                rings.start(SetAttributeBlock.Lifetime.class).input("value", 0.42f);
            }
            put(rings.start(SetAttributeBlock.Position.class), "value", from());
            rings.start(OrientBlock.class);
            change(rings.updater(), "angle", Composition.OVERWRITE, vec3(0f, 0f, sum(random(0f, 360f), times(effectTime(), 200f))));
            var output = quad(rings, ring());
            change(output, SetAttributeBlock.Size.class, Composition.OVERWRITE, i == 0 ? large : times(large, sum(0.12f, times(lived(), 0.86f))));
            color(output, i == 0 ? lerp(0.7f, 0.52f, smoothstep(0.35f, 1.2f, effectTime())) : envelope(0.9f, 0.6f, 0.35f, 0.75f), 0.28f);
            output.block(CameraOffsetBlock.class).input("offset", 0.4f);
        }

        var dot = graph.system().named("spark in the middle").capacity(1);
        dot.spawn(SpawnBurstBlock.class).input("count", 1f);
        dot.start(SetAttributeBlock.Lifetime.class).input("value", FLASHES);
        put(dot.start(SetAttributeBlock.Position.class), "value", from());
        glow(dot, times(smoothstep(0.3f, 1.6f, effectTime()), 0.4f), times(times(smoothstep(0.3f, 1.8f, effectTime()), minus(1f, gone)), 4f));
    }

    private static KilaMaterial ring() {
        var material = paint("brush_ring", 0.72f, 1.5f, 0.6f, false, 0);
        material.dissolve.texture.polar = true;
        material.dissolve.texture.rotation = 90;
        return material;
    }

    /** A bright dot, if it has one, and what it sheds. */
    private void glow(VFXSystemBuilder system, @Nullable Value dot, Value shine) {
        for (int i = dot == null ? 1 : 0; i < 2; i++) {
            var output = system.output(QuadOutputContext.class).called(i == 0 ? "dot" : "shine").option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL)
                    .material(MaterialLibrary.get(i == 0 ? "light:orb" : "light:glow"), BlendMode.Preset.ADDITIVE);
            change(output, SetAttributeBlock.Size.class, Composition.OVERWRITE, i == 0 ? dot : shine);
            graph.read(i == 0 ? HOT : RIM, output.block(SetAttributeBlock.Color.class).model(), "value");
            change(output, "alpha", Composition.MULTIPLY, i == 0 ? 1f : 0.42f);
            output.block(CameraOffsetBlock.class).input("offset", 0.5f);
        }
    }

    // ---- the cross ---------------------------------------------------------------------------

    private void flash() {
        var cross = graph.system().named("cross").capacity(2);
        cross.spawn(SpawnBurstBlock.class).input("count", 2f).input("time", FLASHES);
        cross.start(SetAttributeBlock.Lifetime.class).input("value", 0.55f);
        put(cross.start(SetAttributeBlock.Position.class), "value", from());
        var turned = sum(times(number(), 90f), sum(-28f, times(minus(1f, times(minus(1f, lived()), minus(1f, lived()))), 62f)));
        cross.start(SetAttributeBlock.Size.class).input("value", 1f);
        cross.start(OrientBlock.class);
        change(cross.updater(), "angle", Composition.OVERWRITE, vec3(0f, 0f, turned));
        var output = quad(cross, spike());
        var large = envelope(EnvelopeNode.LIFE, 0f, 0.55f, 0.72f, 0.26f);
        change(output, SetAttributeBlock.Scale.class, Composition.OVERWRITE, vec3(times(large, 0.7f), times(large, 7f), 1f));
        color(output, 0.42f, 0.53f);
        output.block(CameraOffsetBlock.class).input("offset", 0.6f);
        glow(cross, times(large, 0.9f), times(large, 5.5f));
    }

    private static KilaMaterial spike() {
        return paint("brush_spike", 0.96f, 0.4f, 0.4f, true, 0);
    }

    // ---- the beam ----------------------------------------------------------------------------

    /** How wide it is, as a share: more than whole at first, never quite still, gone at once. */
    private Value breath() {
        var since = minus(effectTime(), FIRES);
        var burst = lerp(1.4f, 1f, smoothstep(0f, 0.16f, since));
        var still = random(0.95f, 1.05f);
        ((VFXSystemBuilder.Node) still.node()).option("changes", "Every Step");
        return times(times(burst, still), minus(1f, smoothstep(minus(ends(), 0.05f), sum(ends(), 0.1f), effectTime()))).called("How wide it is");
    }

    private void beam() {
        var beam = graph.system().named("beam").capacity(1);
        beam.spawn(SpawnBurstBlock.class).input("count", 1f).input("time", FIRES);
        put(beam.start(SetAttributeBlock.Lifetime.class), "value", sum(number(LASTS, 1.5f, 1), 0.12f));
        put(beam.start(SetAttributeBlock.Position.class), "value", from());
        beam.start(SetAttributeBlock.Size.class).input("value", 1f);
        aim(beam);
        var length = times(smoothstep(-0.03f, 0.09f, minus(effectTime(), FIRES)), REACH);
        var wide = breath();
        // it begins round
        for (var half : new String[]{"dome", "tube"}) {
            var round = half.equals("dome");
            var dark = mesh(beam, half, coat()).called("coat: " + half);
            layer(dark, round, 1.9f, length, wide);
            graph.read(RIM, dark.block(SetAttributeBlock.Color.class).model(), "value");
            dark.block(SetAttributeBlock.Color.class).option(Composition.OPTION, Composition.MULTIPLY).input("value", new HDRColor(0.5f, 0.42f, 0.42f, 0.9f, 1));
            var strokes = mesh(beam, half, round ? paint("brush_band", 0.2f, 1.6f, 0.4f, false, 0.9f) : paint(null, 0, 3.4f, 1.5f, true, -3.5f)).called("strokes: " + half);
            layer(strokes, round, 2f, length, wide);
            color(strokes, round ? 0.6f : 0.76f, 0.28f);
            var core = mesh(beam, half, round ? coat() : paint(null, 0, 1.6f, 1, true, -5)).called("middle: " + half);
            layer(core, round, 0.78f, length, wide);
            color(core, 0.12f, 0.3f);
            core.look(look -> look.setOrderInLayer(1));
        }
        var outer = tube(beam, paint(null, 0, 2.2f, 1, true, -4.5f)).called("strokes around it");
        layer(outer, false, 2.35f, length, wide);
        color(outer, 0.88f, 0.25f);
    }

    /** The air around it. */
    private void haze() {
        var haze = graph.system().named("haze").capacity(16);
        haze.spawn(SpawnBurstBlock.class).input("count", 14f).input("time", FIRES);
        put(haze.start(SetAttributeBlock.Lifetime.class), "value", sum(number(LASTS, 1.5f, 1), 0.12f));
        change(haze.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(from(), times(toward(), sum(times(number(), 2.8f), 1f))));
        var soft = new KilaMaterial();
        soft.main.texture.texture = MaterialLibrary.texture("glow_soft");
        soft.worldLight = false;
        soft.depth.setEnable(true);
        soft.depth.distance = 2.5f;
        var output = haze.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(soft, BlendMode.Preset.ADDITIVE);
        change(output, SetAttributeBlock.Size.class, Composition.OVERWRITE, times(wide(8), breath()));
        graph.read(RIM, output.block(SetAttributeBlock.Color.class).model(), "value");
        change(output, "alpha", Composition.MULTIPLY, 0.4f);
        output.look(look -> look.setOrderInLayer(-1));
    }

    /** One of the coats, {@code wide} times half the width. The round part goes before the straight one. */
    private void layer(VFXSystemBuilder.Context output, boolean round, float wide, Value length, Value share) {
        var across = times(wide(wide), share);
        change(output, SetAttributeBlock.Scale.class, Composition.OVERWRITE, vec3(across, across, round ? wide(wide * 0.4f) : length));
        if (!round) change(output, SetAttributeBlock.Position.class, Composition.ADD, times(toward(), wide(wide * 0.4f)));
    }

    private static KilaMaterial coat() {
        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.worldLight = false;
        return material;
    }

    private void muzzle() {
        var bands = graph.system().named("muzzle").capacity(64);
        during(bands, 80f, FIRES, ends());
        lasts(bands, 0.14f, 0.28f);
        var along = random(0f, 1f);
        change(bands.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(from(), times(toward(), times(along, wide(0.6f)))));
        aim(bands);
        change(bands.starter(), "angle", Composition.OVERWRITE, random(new Vector3f(-13, -13, 0), new Vector3f(13, 13, 360)));
        var round = times(wide(2.3f), lerp(0.66f, 1.14f, smoothstep(0f, 0.7f, along)));
        large(bands, vec3(round, round, times(wide(1), random(0.4f, 0.85f))));
        var output = tube(bands, half());
        overLife(output, "size", 0.9f, 1.12f);
        color(output, envelope(0.95f, 0.46f, 0.25f, 0.5f), 0.25f);
    }

    /** A stroke that goes half around. */
    private static KilaMaterial half() {
        var material = paint("brush_taper", 0.45f, 1.4f, 0.4f, false, 0.6f);
        material.dissolve.directionTexture.tiling(1.8f, 1);
        return material;
    }

    private void torn() {
        var torn = graph.system().named("torn off").capacity(512);
        during(torn, 150f, FIRES, ends());
        lasts(torn, 0.2f, 0.5f);
        var turn = random(0f, 6.2831f);
        var around = value(RotateAboutAxisNode.class, "out", "in", new Vector3f(0, 1, 0), "axis", toward(), "angle", turn);
        change(torn.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE,
                sum(sum(from(), times(toward(), times(random(0.02f, 0.7f), REACH))), times(around, times(wide(1), random(0.95f, 1.3f)))));
        change(torn.starter(), SetAttributeBlock.Velocity.class, Composition.OVERWRITE, sum(times(toward(), random(14f, 30f)), times(around, random(0f, 1.6f))));
        torn.update(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.VELOCITY);
        large(torn, vec3(random(0.12f, 0.42f), random(1.2f, 4.4f), 1f));
        color(quad(torn, scrap()), envelope(1f, 0.52f, 0.2f, 0.4f), 0.22f);
    }

    private static KilaMaterial scrap() {
        var material = stroke();
        material.dissolve.directionWeight = 0.55f;
        material.dissolve.texture.tiling(0.5f, 0.6f);
        return material;
    }

    // ---- afterwards --------------------------------------------------------------------------

    private void lastRing() {
        var ring = graph.system().named("last ring").capacity(4);
        put(ring.spawn(SpawnBurstBlock.class).input("count", 3f), "time", ends());
        lasts(ring, 0.42f, 0.62f);
        change(ring.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(from(), times(toward(), wide(0.4f))));
        aim(ring);
        change(ring.starter(), "angle", Composition.OVERWRITE, random(new Vector3f(-5, -5, 0), new Vector3f(5, 5, 360)));
        var round = times(wide(4.2f), random(0.9f, 1.1f));
        large(ring, vec3(round, round, wide(0.75f)));
        var output = tube(ring, paint("brush_band", 0.45f, 1.6f, 0.6f, false, 0.4f));
        overLife(output, "size", 0.45f, 1).input("curve", new CurveValue(List.of(easeOut()), 0, 1));
        color(output, lerp(0.58f, 1f, lived()), 0.25f);
    }

    private void embers() {
        var embers = graph.system().named("embers").capacity(256);
        put(embers.spawn(SpawnBurstBlock.class).input("count", 110f), "time", ends());
        lasts(embers, 0.4f, 1.7f);
        var beside = times(random(new Vector3f(-0.5f), new Vector3f(0.5f)), wide(1));
        change(embers.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(sum(from(), times(toward(), times(random(0.03f, 0.75f), REACH))), beside));
        change(embers.starter(), SetAttributeBlock.Velocity.class, Composition.OVERWRITE, sum(times(toward(), random(1f, 9f)), random(new Vector3f(-0.6f), new Vector3f(0.6f))));
        embers.update(DragBlock.class).input("drag", 2.2f);
        embers.update(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.VELOCITY);
        large(embers, vec3(random(0.06f, 0.16f), random(0.14f, 0.5f), 1f));
        color(quad(embers, stroke()), lerp(0.3f, 1f, lived()), 0.25f);

        var burst = graph.system().named("knocked off").capacity(512);
        put(burst.spawn(SpawnBurstBlock.class).input("count", 170f), "time", sum(ends(), 0.02f));
        lasts(burst, 0.35f, 1.5f);
        with(burst.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.SPHERE.id()).input("radius", 0.55f), "center", to());
        change(burst.starter(), SetAttributeBlock.Velocity.class, Composition.OVERWRITE, sum(times(toward(), random(1f, 11f)), times(get("direction"), random(0.5f, 4f))));
        burst.update(DragBlock.class).input("drag", 2.6f);
        burst.update(GravityBlock.class).input("force", new Vector3f(0, -2.5f, 0));
        change(burst.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, random(0.05f, 0.17f));
        burst.start(OrientBlock.class);
        color(quad(burst, dab()), lerp(0.25f, 1f, times(lived(), lived())), 0.3f);
    }

    /** A dab of paint. */
    private static KilaMaterial dab() {
        var material = paint(null, 0, 0.2f, 0.2f, false, 0);
        material.dissolve.direction = KilaDissolve.Direction.RADIAL;
        material.dissolve.directionInvert = true;
        material.dissolve.directionWeight = 0.92f;
        return material;
    }

    private void burning() {
        var fire = graph.system().named("burning").capacity(1);
        put(fire.spawn(SpawnBurstBlock.class).input("count", 1f), "time", sum(ends(), 0.03f));
        fire.start(SetAttributeBlock.Lifetime.class).input("value", BURNS);
        put(fire.start(SetAttributeBlock.Position.class), "value", to());
        fire.start(OrientBlock.class);
        var output = quad(fire, flames());
        change(output, SetAttributeBlock.Size.class, Composition.OVERWRITE, 2.5f);
        color(output, lerp(0.5f, 1f, smoothstep(0.8f, 1f, lived())), 0.2f);
        output.block(CameraOffsetBlock.class).input("offset", 0.9f);
        glow(fire, null, times(minus(1f, smoothstep(0.8f, 1f, lived())), 4.5f));
    }

    private static KilaMaterial flames() {
        return paint("brush_fire", 0.68f, 0.8f, 0.45f, true, 0.9f);
    }

    private void lights() {
        var lights = graph.system().named("lights").capacity(16);
        lights.spawn(SpawnBurstBlock.class).input("count", 10f).input("time", FIRES);
        put(lights.start(SetAttributeBlock.Lifetime.class), "value", number(LASTS, 1.5f, 1));
        change(lights.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(from(), times(toward(), times(number(), 3.2f))));
        light(lights, wide(7), times(breath(), 14f));

        var hand = graph.system().named("light of the hand").capacity(1);
        hand.spawn(SpawnBurstBlock.class).input("count", 1f);
        hand.start(SetAttributeBlock.Lifetime.class).input("value", FLASHES + 0.5f);
        put(hand.start(SetAttributeBlock.Position.class), "value", from());
        light(hand, 6f, times(smoothstep(0.2f, 1.8f, effectTime()), 2f));

        var burning = graph.system().named("light of what burns").capacity(1);
        put(burning.spawn(SpawnBurstBlock.class).input("count", 1f), "time", ends());
        burning.start(SetAttributeBlock.Lifetime.class).input("value", BURNS);
        put(burning.start(SetAttributeBlock.Position.class), "value", sum(to(), new Vector3f(0, 0.6f, 0)));
        light(burning, 5f, times(minus(1f, smoothstep(0.75f, 1f, lived())), 2f));
    }

    private void light(VFXSystemBuilder system, Object range, Value intensity) {
        var light = system.output(LightOutputContext.class);
        with(light, "range", range, "intensity", intensity);
        graph.read(RIM, light.block(SetAttributeBlock.Color.class).model(), "value");
    }
}
