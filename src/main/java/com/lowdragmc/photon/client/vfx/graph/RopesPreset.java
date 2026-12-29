package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.NormalizeNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBodiesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.RopeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.ListItemNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ShapePointNode;
import com.lowdragmc.photon.client.vfx.graph.operator.StripParticleNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import java.util.List;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Ropes by the hundred that sway, give way to whoever walks through them, and light up where they are touched. */
final class RopesPreset extends WiredPreset {
    /** Of its own: how brightly it glows, and how long a piece of its rope is. */
    private static final String GLOW = "glow", PIECE = "piece";

    private final int ropes, points;
    private final VFXSystemBuilder system;

    private RopesPreset(VFXGraph graph, String name, int ropes, int points) {
        super(graph);
        this.ropes = ropes;
        this.points = points;
        system = graph.system().named(name).strips(ropes, points).world();
    }

    static void anemones(VFXGraph graph) {
        var preset = new RopesPreset(graph, "tentacles", 420, 16);
        preset.beds();
        preset.system.update(PinBlock.class).option(PinBlock.WHICH, RopeBlock.FIRST_TWO);
        // they float
        preset.system.update(GravityBlock.class).input("force", new Vector3f(0, 5, 0));
        preset.system.update(TurbulenceBlock.class).input("strength", 3.2f).input("frequency", 0.35f).input("evolution", 0.25f);
        preset.system.update(DragBlock.class).input("drag", 2.2f);
        preset.simulate(RopeBlock.FIRST_TWO, 0.05f, 1.6f);

        var tubes = preset.tubes();
        var along = preset.along();
        var tip = preset.rise(0.55f, 1f, along);
        var tone = preset.get("color");
        var lit = preset.add(preset.times(tone, preset.bright(preset.add(preset.mix(0.25f, 1f, preset.rise(0f, 0.7f, along)), preset.times(tip, 0.6f)), 1f)),
                preset.times(preset.color(new HDRColor(0.12f, 0.12f, 0.12f, 0, 1)), tip));
        preset.shine(tubes, lit, preset.add(preset.times(tone, preset.bright(1.8f, 1f)), preset.color(new HDRColor(0.45f, 0.45f, 0.45f, 0, 1))));
        // thinner towards a bead at the end
        overLife(tubes, "size", 0, 1.2f).option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.ALONG_STRIP)
                .input("curve", curve(0, 0.96f, 0.86f, 0.7f, 0.95f, 1, 0.97f, 0.98f, 1, 0.8f));
    }

    static void curtain(VFXGraph graph) {
        var preset = new RopesPreset(graph, "strands", 480, 24);
        preset.locks();
        preset.system.update(PinBlock.class).option(PinBlock.WHICH, RopeBlock.FIRST);
        preset.system.update(GravityBlock.class).input("force", down(9));
        preset.system.update(TurbulenceBlock.class).input("strength", 1.1f).input("frequency", 0.3f).input("evolution", 0.3f);
        preset.system.update(DragBlock.class).input("drag", 0.9f);
        preset.simulate(RopeBlock.FIRST, 0, 0.7f);

        var tubes = preset.tubes();
        var light = preset.mix(0.35f, 1.3f, preset.rise(0.35f, 1f, preset.along()));
        preset.shine(tubes, preset.times(preset.get("color"), preset.bright(light, 1f)), preset.color(light(1.5f, 0.93f, 1.5f)));
        preset.multiply(tubes.block(SetAttributeBlock.Size.class), preset.add(preset.times(preset.get(GLOW, "Float"), 0.5f), 1f));
    }

    private Out along() {
        return out(graph.node(OnStripNode.class), "along");
    }

    /** A line of a list for each rope. One that is there several times has as many more ropes. */
    private VFXSystemBuilder.Node line(String name, Vector4f... lines) {
        var item = graph.node(ListItemNode.class);
        list(name, new ListValue(List.of(lines)), item);
        return give(item, "index", out(graph.node(OnStripNode.class), "strip"));
    }

    /** Four beds on the ground, each with tentacles of its own kind. */
    private void beds() {
        var a = new Vector4f(0.7f, GROUND, -0.5f, 0.62f);
        var b = new Vector4f(-1, GROUND, 0.1f, 0.42f);
        var bed = line("beds", a, b, a, new Vector4f(-0.35f, GROUND, 0.95f, 0.24f), a, b, a, new Vector4f(0.35f, GROUND, 1, 0.16f));
        var long_ = new Vector4f(1.7f, 0.075f, 0, 0);
        var short_ = new Vector4f(0.85f, 0.055f, 0, 0);
        var kind = out(line("kinds", long_, short_, long_, new Vector4f(0.55f, 0.055f, 0, 0), long_, short_, long_, new Vector4f(0.4f, 0.055f, 0, 0)), "vector");
        var teal = new Vector4f(0.02f, 0.42f, 0.5f, 1);
        var rust = new Vector4f(0.75f, 0.16f, 0.04f, 1);
        var one = line("colors", teal, rust, teal, new Vector4f(0.3f, 0.6f, 0.05f, 1), teal, rust, teal, new Vector4f(0.7f, 0.06f, 0.25f, 1));
        var mint = new Vector4f(0.05f, 0.75f, 0.6f, 1);
        var gold = new Vector4f(0.6f, 0.3f, 0.05f, 1);
        var other = line("otherColors", mint, gold, mint, new Vector4f(0.5f, 0.7f, 0.1f, 1), mint, gold, mint, new Vector4f(0.85f, 0.2f, 0.4f, 1));

        var spot = graph.node(ShapePointNode.class).option(ShapePorts.OPTION, VFXShapes.CIRCLE.id());
        give(spot, "numbers", vec3(randomPer(Per.STRIP, 0f, 1f), 0f, randomPer(Per.STRIP, 0f, 1f)));
        var off = out(spot, "position");
        // those farther out lean outwards
        var way = out(give(graph.node(NormalizeNode.class), "v", add(times(off, 0.9f), new Vector3f(0, 1, 0))), "out");
        lay(add(out(bed, "vector"), times(off, out(bed, "number"))), way, times(part(kind, "r"), randomPer(Per.STRIP, 0.8f, 1.2f)));
        give(system.start(SetAttributeBlock.Size.class), "value", part(kind, "g"));
        give(system.start(SetAttributeBlock.Color.class), "value", mix(out(one, "value"), out(other, "value"), randomPer(Per.STRIP, 0f, 1f)));
    }

    /** In locks from the ceiling, with gaps between them. */
    private void locks() {
        var anywhere = randomPer(Per.STRIP, -1f, 1f);
        var across = mix(anywhere, over(add(floor(times(anywhere, 7f)), 0.5f), 7f), 0.35f);
        var root = vec3(times(across, 3.2f), 0.5f, add(randomPer(Per.STRIP, -0.55f, 0.55f), times(sine(times(across, 5f)), 0.35f)));
        lay(root, new Vector3f(0, -1, 0), randomPer(Per.STRIP, 2.7f, 3.4f));
        system.start(SetAttributeBlock.Size.class).input("value", 0.032f);
        give(system.start(SetAttributeBlock.Color.class), "value",
                mix(color(light(0.13f, 0.05f, 0.55f)), color(light(0.3f, 0.1f, 0.75f)), randomPer(Per.STRIP, 0f, 1f)));
    }

    private void lay(Out root, Object way, Out length) {
        system.spawn(SpawnBurstBlock.class).input("count", (float) ropes);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        give(give(system.start(PathBlock.class), "from", root), "to", add(root, times(way, length)));
        give(own(system.start(SetAttributeBlock.Any.class), PIECE, "Float"), "value", over(length, points - 1f));
    }

    /** @param fade how quickly the glow goes out */
    private void simulate(String hold, float bend, float fade) {
        var solve = system.stage(8);
        give(solve.block(RopeBlock.class).option(RopeBlock.HOLD, hold).input("bend", bend), "length", get(PIECE, "Float"));
        solve.block(CollideBodiesBlock.Entities.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.RANGE, 8f)
                .option(EntityOptions.OWNER, true).input("bounce", 0f).input("friction", 0.2f);

        // runs along the rope from where it was touched
        var spread = system.stage(3);
        var next = most(glowOf(StripParticleNode.PREVIOUS), glowOf(StripParticleNode.NEXT));
        var reached = most(get(GLOW, "Float"), minus(times(next, 0.94f), 0.02f));
        give(own(spread.block(SetAttributeBlock.Any.class), GLOW, "Float").called("Glow"), "value", least(add(reached, when(get("collided"), 0.4f, 0f)), 1f));
        own(spread.block(ApproachBlock.class), GLOW, "Float").called("Goes out").input("to", 0f).input("speed", fade / 3);
    }

    private Out glowOf(String which) {
        return out(own(graph.node(StripParticleNode.class).option(StripParticleNode.WHICH, which), GLOW, "Float"), "value");
    }

    private VFXSystemBuilder.Context tubes() {
        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = 0.3f;
        material.shading.wrap = 0.45f;
        material.fresnel.setEnable(true);
        material.fresnel.color = new HDRColor(0.35f, 0.4f, 0.6f, 1, 0.6f);
        return system.output(RibbonOutputContext.class).option(RibbonOutputContext.SECTION, RibbonOutputContext.TUBE)
                .option(RibbonOutputContext.SIDES, 6).material(material, BlendMode.Preset.OPAQUE);
    }

    private void shine(VFXSystemBuilder.Context tubes, Out dark, Out bright) {
        give(tubes.block(SetAttributeBlock.Color.class), "value", mix(dark, bright, get(GLOW, "Float")));
    }
}
