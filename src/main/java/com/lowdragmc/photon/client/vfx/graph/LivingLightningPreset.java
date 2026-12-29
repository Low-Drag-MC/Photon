package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.LengthNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.BranchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CameraOffsetBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.InheritBlock;
import com.lowdragmc.photon.client.vfx.graph.block.JaggedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ScreenSizeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.AgeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.DirectionNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshPointNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastWorldNode;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.entity.EntityType;
import org.joml.Vector3f;

/**
 * Someone full of lightning: arcs leap from the body to the ground, to walls and into the air. Each comes out thin,
 * flashes once it is there, and frays while it fades. They stay on the spot of the body they came from, wherever that goes.
 */
final class LivingLightningPreset extends PresetNodes {
    private static final String BODY = "body", RATE = "arcsPerSecond", REACH = "reach", THICKNESS = "thickness", CORE = "core", GLOW = "glow";
    /** What each arc keeps: which spot of the body it is from, how thick it is, when it flashes, and whether it ends at anything. */
    private static final String SPOT = "spot", THICK = "thick", FLASH = "flash", LANDS = "lands";
    private static final int POINTS = 72;
    /** Seconds from the body to the end. */
    private static final float LEAPS = 0.13f;

    private final Set<String> known = new HashSet<>();
    private VFXSystemBuilder arcs, sparks;

    private LivingLightningPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new LivingLightningPreset(graph);
        preset.arcs();
        preset.lines();
        preset.crawling();
        preset.sparks();
        preset.landings();
        preset.spots();
        graph.arrange();
    }

    // ---- what one can change -----------------------------------------------------------------

    private void read(String name, VFXSystemBuilder.Node node, String port, Object initial) {
        var type = initial instanceof HDRColor ? TypeHandles.HDR_COLOR : initial instanceof MeshValue ? VFXTypes.MESH : TypeHandles.FLOAT;
        if (known.add(name)) graph.expose(name, type, initial, node.model(), port);
        else graph.read(name, node.model(), port);
    }

    private Value number(String name, float initial) {
        var node = graph.node(MultiplyNode.class).input("b", 1f);
        read(name, node, "a", initial);
        return new Value(node, "out");
    }

    private VFXSystemBuilder.Node body(VFXSystemBuilder.Node node) {
        read(BODY, node, "mesh", new MeshValue(new EntityModelSource(EntityModelSource.Whose.Owner, 0, EntityType.PLAYER)));
        return node;
    }

    private void colored(VFXSystemBuilder.Context context, String name, float alpha) {
        read(name, context.block(SetAttributeBlock.Color.class), "value", name.equals(CORE) ? new HDRColor(1, 0.8f, 0.42f, 1, 3.4f) : new HDRColor(1, 0.5f, 0.07f, 1, 1.5f));
        change(context, "alpha", Composition.MULTIPLY, alpha);
    }

    // ---- an arc ------------------------------------------------------------------------------

    private Value own(String name) {
        return get(name, name.equals(SPOT) ? "Vec3" : "Float");
    }

    private void keep(VFXSystemBuilder system, String name, Object value) {
        put(custom(system.start(SetAttributeBlock.Any.class), name, name.equals(SPOT) ? "Vec3" : "Float"), "value", value);
    }

    /** With all that the arc that set it off keeps. */
    private VFXSystemBuilder ofArc(VFXSystemBuilder system, String... names) {
        for (var name : names) custom(system.start(InheritBlock.class), name, name.equals(SPOT) ? "Vec3" : "Float");
        return system;
    }

    private Value age() {
        return value(AgeNode.class, "age");
    }

    private Value length(Value of) {
        return value(LengthNode.class, "out", "v", of);
    }

    private VFXSystemBuilder.Node spot(Object numbers) {
        var point = body(graph.node(MeshPointNode.class));
        put(point, "numbers", numbers);
        return point;
    }

    private void arcs() {
        arcs = graph.system().named("arcs").capacity(48).world();
        var gusts = graph.node(RandomNode.class).option(RandomNode.CHANGES, RandomNode.AT_A_RATE).input("rate", 3f).input("min", 0.25f).input("max", 1.75f);
        put(arcs.spawn(SpawnRateBlock.class), "rate", times(number(RATE, 8), new Value(gusts, "value")).called("Some at once, then few"));

        var spot = random(new Vector3f(), new Vector3f(1));
        var from = spot(spot);
        var luck = random(0f, 1f);
        var large = times(luck, luck).called("Few are large");
        var reach = times(lerp(1.3f, number(REACH, 13), large), random(0.7f, 1.15f));
        var way = sum(sum(times(new Value(from, "normal"), 0.6f), random(new Vector3f(-1), new Vector3f(1))), vec3(0f, random(-0.6f, 0.4f), 0f));
        var ray = graph.node(RaycastWorldNode.class).option(EntityOptions.WHO, EntityOptions.LIVING);
        with(ray, "position", sum(new Value(from, "position"), times(new Value(from, "normal"), 0.05f)), "direction", way, "distance", reach);

        put(arcs.start(SetAttributeBlock.Lifetime.class), "value", sum(random(0.42f, 0.75f), times(large, 0.25f)));
        change(arcs.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, new Value(from, "position"));
        change(arcs.starter(), "targetPosition", Composition.OVERWRITE, new Value(ray, "point"));
        change(arcs.starter(), "direction", Composition.OVERWRITE, new Value(ray, "normal"));
        keep(arcs, SPOT, spot);
        keep(arcs, THICK, times(lerp(0.03f, 0.105f, large), number(THICKNESS, 1)));
        keep(arcs, FLASH, random(0.1f, 0.26f));
        keep(arcs, LANDS, either(new Value(ray, "hit"), 1f, 0f));

        change(arcs.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, new Value(spot(own(SPOT)), "position"));
        glow(arcs, 9, 0.1f);
        // in front of the body, or it would not be lit itself
        put(light(arcs, 4.5f, 40).block(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD), "value", times(new Value(spot(own(SPOT)), "normal"), 0.45f));
    }

    /** Thin while it comes, at its strongest for a moment, and less and less from then on. */
    private Value strength() {
        var flash = own(FLASH);
        var bright = envelope(EnvelopeNode.AGE, flash, 0.02f, sum(flash, 0.26f), 0.2f).called("The flash");
        var steady = lerp(0.3f, 0.62f, smoothstep(flash, sum(flash, 0.03f), age()));
        return times(sum(steady, times(bright, 1.25f)), lerp(1f, 0.12f, smoothstep(0.42f, 0.95f, lived()))).called("How strong it is");
    }

    private void lines() {
        var lines = ofArc(graph.system().named("lines").strips(48, POINTS).world().inherit("lifetime", "targetPosition"), SPOT, THICK, FLASH);
        arcs.trigger(TriggerBlock.BIRTH, lines).input("count", 1);
        var from = new Value(spot(own(SPOT)), "position");
        var to = get("targetPosition");
        with(lines.update(PathBlock.class), "from", from, "to", to, "end", least(over(age(), LEAPS), 1f));
        var far = length(minus(to, from)).called("How far");
        var along = value(OnStripNode.class, "along");
        jagged(lines, times(times(far, 0.085f), sum(0.75f, lived())), 2.2f, 5);
        jagged(lines, times(times(far, 0.05f), times(times(along, along), sum(0.3f, times(lived(), 1.4f)))).called("It frays at its end"), 8, 3);
        put(lines.update(SetAttributeBlock.Size.class), "value", times(times(own(THICK), strength()), lerp(1.1f, 0.6f, along)));
        look(lines);

        var forks = ofArc(graph.system().named("forks").strips(48, 20).world().inherit("lifetime"), FLASH);
        put(arcs.trigger(TriggerBlock.BIRTH, forks).input("count", 2), VFXBlock.ONLY_WHEN, isLess(0.045f, own(THICK)));
        forks.update(BranchBlock.class).option(SystemReference.SYSTEM, "lines").input("first", 0.15f).input("last", 0.8f).input("minAngle", 15f).input("maxAngle", 45f)
                .input("minLength", 0.4f).input("maxLength", 2.2f).input("thinner", 0.5f);
        jagged(forks, sum(0.09f, times(lived(), 0.12f)), 3, 4);
        change(forks.updater(), SetAttributeBlock.Size.class, Composition.MULTIPLY, minus(1f, times(value(OnStripNode.class, "along"), 0.8f)));
        look(forks);
    }

    private void jagged(VFXSystemBuilder system, Value amplitude, float bends, int octaves) {
        put(system.update(JaggedBlock.class).option(JaggedBlock.CHANGES, JaggedBlock.NEVER).input("bends", bends).input("octaves", octaves)
                .input("roughness", 0.62f).input("within", 0.1f), "amplitude", amplitude);
    }

    private void look(VFXSystemBuilder lines) {
        var halo = ribbon(lines, "halo", 9);
        colored(halo, GLOW, 0.16f);
        var rim = ribbon(lines, "rim", 2.6f);
        colored(rim, GLOW, 0.9f);
        var core = ribbon(lines, "core", 1);
        colored(core, CORE, 1);
        for (var output : List.of(rim, core)) output.block(ScreenSizeBlock.class).option(ScreenSizeBlock.MODE, ScreenSizeBlock.AT_LEAST).input("pixels", 2.5f);
    }

    private VFXSystemBuilder.Context ribbon(VFXSystemBuilder lines, String name, float wide) {
        var output = lines.output(RibbonOutputContext.class).called(name).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL)
                .material(new TextureMaterial(KilaTextures.TRAIL), BlendMode.Preset.ADDITIVE);
        change(output, SetAttributeBlock.Size.class, Composition.MULTIPLY, wide);
        return output;
    }

    /** Short ones that leave the body and come back to it. */
    private void crawling() {
        var crawling = graph.system().named("over the body").strips(24, 24).world();
        put(crawling.spawn(SpawnRateBlock.class), "rate", times(number(RATE, 8), 0.8f));
        crawling.start(SetAttributeBlock.Lifetime.class).between(0.2f, 0.45f).option(Per.OPTION, Per.STRIP);
        keep(crawling, FLASH, 0.04f);
        keep(crawling, THICK, times(perStrip(0.014f, 0.034f), number(THICKNESS, 1)));
        var a = spot(perStrip(new Vector3f(), new Vector3f(1)));
        var b = spot(perStrip(new Vector3f(), new Vector3f(1)));
        var out = perStrip(0.5f, 1.5f);
        with(crawling.update(PathBlock.class).option(PathBlock.BOW, PathBlock.TANGENTS), "from", new Value(a, "position"), "to", new Value(b, "position"),
                "leaving", times(new Value(a, "normal"), out), "arriving", times(new Value(b, "normal"), times(out, -1f)), "end", least(over(age(), 0.07f), 1f));
        jagged(crawling, sum(0.05f, times(lived(), 0.07f)), 4, 4);
        put(crawling.update(SetAttributeBlock.Size.class), "value", times(own(THICK), strength()));
        look(crawling);
    }

    private Value perStrip(Object min, Object max) {
        var random = random(min, max);
        ((VFXSystemBuilder.Node) random.node()).option(Per.OPTION, Per.STRIP);
        return random;
    }

    // ---- where it begins and ends ------------------------------------------------------------

    private void glow(VFXSystemBuilder system, float times, float alpha) {
        var output = system.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(MaterialLibrary.get("light:glow"), BlendMode.Preset.ADDITIVE);
        change(output, SetAttributeBlock.Size.class, Composition.OVERWRITE, times(times(own(THICK), strength()), times));
        colored(output, GLOW, alpha);
        output.block(OrientBlock.class);
        output.block(CameraOffsetBlock.class).input("offset", 0.25f);
    }

    private VFXSystemBuilder.Context light(VFXSystemBuilder system, float range, float intensity) {
        var light = system.output(LightOutputContext.class);
        with(light, "range", range, "intensity", times(times(own(THICK), strength()), intensity));
        read(GLOW, light.block(SetAttributeBlock.Color.class), "value", null);
        return light;
    }

    private void landings() {
        var landings = ofArc(graph.system().named("landings").capacity(48).world().inherit("lifetime", "direction").inheritAs("position", "targetPosition"), THICK, FLASH);
        put(arcs.trigger(TriggerBlock.BIRTH, landings).input("count", 1), VFXBlock.ONLY_WHEN, isLess(0.5f, own(LANDS)));
        change(landings.starter(), SetAttributeBlock.Position.class, Composition.ADD, times(get("direction"), 0.12f));
        var now = both(isLess(own(FLASH), age()), isLess(age(), sum(own(FLASH), 0.06f))).called("As it flashes");
        put(landings.trigger(TriggerBlock.OVER_TIME, sparks), "rate", either(now, times(own(THICK), 6500f), 0f));
        glow(landings, 16, 0.5f);
        light(landings, 7, 60);
    }

    /** Hot for a while where one struck. */
    private void spots() {
        var spots = ofArc(graph.system().named("glowing spots").capacity(64).world().inherit("direction").inheritAs("position", "targetPosition"), THICK, FLASH);
        put(arcs.trigger(TriggerBlock.BIRTH, spots).input("count", 1), VFXBlock.ONLY_WHEN, isLess(0.5f, own(LANDS)));
        spots.start(SetAttributeBlock.Lifetime.class).between(0.8f, 2.4f);
        change(spots.starter(), SetAttributeBlock.Position.class, Composition.ADD, times(get("direction"), 0.02f));
        with(spots.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", get("direction"), "up", random(new Vector3f(-1), new Vector3f(1)));
        var shown = times(smoothstep(own(FLASH), sum(own(FLASH), 0.03f), age()), minus(1f, smoothstep(0.35f, 1f, lived())));
        for (int i = 0; i < 2; i++) {
            var output = spots.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL)
                    .material(MaterialLibrary.get(i == 0 ? "light:glow" : "light:orb"), BlendMode.Preset.ADDITIVE);
            var size = times(times(own(THICK), i == 0 ? 8f : 4f), random(0.8f, 1.4f));
            change(output, SetAttributeBlock.Size.class, Composition.OVERWRITE, i == 0 ? size : times(size, shown));
            colored(output, i == 0 ? GLOW : CORE, i == 0 ? 0.55f : 1);
            if (i == 0) change(output, "alpha", Composition.MULTIPLY, shown);
        }
    }

    private void sparks() {
        sparks = graph.system().named("sparks").capacity(2048).world().inherit("position", "direction");
        put(arcs.trigger(TriggerBlock.OVER_TIME, sparks).called("From the body"), "rate", times(own(THICK), 130f));
        sparks.start(SetAttributeBlock.Lifetime.class).between(0.3f, 1.9f);
        mostly(sparks.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, 0.02f, 0.075f);
        var cone = graph.node(DirectionNode.class).input("angle", 80f);
        put(cone, "forward", get("direction"));
        change(sparks.starter(), SetAttributeBlock.Velocity.class, Composition.OVERWRITE, times(new Value(cone, "direction"), random(0.6f, 5f)));
        sparks.update(GravityBlock.class).input("force", down(8));
        sparks.update(DragBlock.class).input("drag", 0.8f);
        sparks.update(CollideBlocksBlock.class).input("bounce", 0.4f).input("friction", 0.35f);
        var output = sparks.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(MaterialLibrary.get("light:orb"), BlendMode.Preset.ADDITIVE);
        colored(output, CORE, 1);
        output.block(StretchBlock.class).input("bySpeed", 0.03f);
        overLife(output, "size", 1, 0).input("curve", new CurveValue(List.of(line(0, 0, 0.5f, 0.15f), line(0.5f, 0.15f, 1, 1)), 0, 1));
    }
}
