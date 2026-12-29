package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.BranchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.JaggedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.RopeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.DirectionNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EntityAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;

/** From the effect to the creature next to it, and from each to the next. */
final class LightningPreset extends WiredPreset {
    /** The most creatures it goes to, the bolts of a link and the points of a bolt. */
    private static final int LINKS = 8, BOLTS = 4, POINTS = 40;
    /** What forks off the bolts of a link. */
    private static final int FORKS = 10, FORK_POINTS = 12;
    /** The arcs around someone who is hit, and the points of one. */
    private static final int WRAPS = 7, WRAP_POINTS = 14;
    private static final HDRColor GLOW = light(1, 0.95f, 3.2f);
    /** How often a second the bolts strike anew. */
    private static final float STRIKES = 14;

    private LightningPreset(VFXGraph graph) {
        super(graph);
    }

    static void chain(VFXGraph graph) {
        var preset = new LightningPreset(graph);
        preset.bolts();
        preset.forks();
        preset.wraps();
        preset.glow();
        preset.sparks();
        graph.arrange();
    }

    /** The creature that is hit by so many before it, or nothing. */
    private VFXSystemBuilder.Node target(Object link) {
        var target = graph.node(EntityAtNode.class).option(EntityOptions.WHO, EntityOptions.MOBS).option(EntityOptions.RANGE, 14f)
                .option(EntityAtNode.ORDER, EntityAtNode.CHAIN);
        return give(target, "index", link);
    }

    /** From 0 to 1 and back every time the lightning strikes: later for a link further on, and never for one that is not there. */
    private Out shown(Object link, VFXSystemBuilder.Node target) {
        var cast = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.CUSTOM).input("rise", 0.04f).input("ends", 1.45f).input("fall", 0.15f);
        give(cast, "time", mod(out(graph.node(EffectTimeNode.class), "time"), 2.6f));
        give(cast, "begins", add(times(link, 0.09f), 0.1f));
        return when(out(target, "found"), out(cast, "value"), 0f);
    }

    private VFXSystemBuilder lines(String name, int strips, int points) {
        var system = graph.system().named(name).strips(strips, points);
        system.spawn(SpawnBurstBlock.class).input("count", (float) strips);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        return system;
    }

    private static VFXSystemBuilder.Context ribbon(VFXSystemBuilder system) {
        return system.output(RibbonOutputContext.class).material(new TextureMaterial(KilaTextures.TRAIL), BlendMode.Preset.ADDITIVE);
    }

    private void bolts() {
        var bolts = lines("bolts", LINKS * BOLTS, POINTS);
        var number = count(Per.STRIP, BOLTS);
        var link = out(number, "group");
        var first = compare(out(number, "place"), "equal", 0f);
        // before the first creature there is none, which is where the effect is
        var from = out(target(minus(link, 1f)), "center");
        var to = target(link);
        give(give(bolts.update(PathBlock.class), "from", from), "to", out(to, "center"));
        var reach = least(times(distance(from, out(to, "center")), 0.3f), 1.5f);
        give(bolts.update(JaggedBlock.class).input("rate", STRIKES).input("within", 0.22f), "amplitude", times(reach, when(first, 0.55f, 1f)));
        var shown = shown(link, to);
        var flash = randomPer(Per.STRIP, 0f, 1f, STRIKES);
        give(bolts.update(SetAttributeBlock.Size.class), "value", times(times(when(first, 0.11f, 0.045f), shown), add(times(flash, 0.6f), 0.7f)));
        bolts.update(SetAttributeBlock.Color.class).input("value", GLOW);
        multiply(bolts.update(SetAttributeBlock.Color.class), bright(times(when(first, 2.2f, add(flash, 0.7f)), shown), shown));
        ribbon(bolts);
    }

    private void forks() {
        var forks = lines("forks", LINKS * FORKS, FORK_POINTS);
        forks.update(BranchBlock.class).option(SystemReference.SYSTEM, "bolts").option(BranchBlock.CHANGES, JaggedBlock.AT_A_RATE)
                .input("rate", STRIKES).input("minAngle", 15f).input("maxAngle", 55f).input("minLength", 0.3f).input("maxLength", 1.5f).input("thinner", 0.55f);
        forks.update(JaggedBlock.class).option(JaggedBlock.HOLD, RopeBlock.FIRST).input("rate", STRIKES).input("amplitude", 0.22f);
        overLife(ribbon(forks), "size", 1, 0).option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.ALONG_STRIP);
    }

    private void wraps() {
        var wraps = lines("arcs around them", LINKS * WRAPS, WRAP_POINTS);
        var link = out(count(Per.STRIP, WRAPS), "group");
        var target = target(link);
        var size = out(target, "size");
        var path = wraps.update(PathBlock.class).option(PathBlock.WAY, PathBlock.SHAPE).option(ShapePorts.OPTION, VFXShapes.CONE.id());
        var wide = times(part(size, "r"), 0.7f);
        give(give(give(path, "radius", wide), "topRadius", wide), "height", part(size, "g"));
        give(path, "center", minus(out(target, "center"), vec3(0f, times(part(size, "g"), 0.5f), 0f)));
        // from anywhere on them to anywhere else, up to a quarter of the way around
        give(path, "angles", vec3(0f, randomPer(Per.STRIP, 0f, 360f, 9), 0f));
        give(path, "turns", randomPer(Per.STRIP, -0.24f, 0.24f, 9));
        give(path, "level", randomPer(Per.STRIP, 0f, 1f, 9));
        give(path, "climb", randomPer(Per.STRIP, -0.6f, 0.6f, 9));
        wraps.update(JaggedBlock.class).option(JaggedBlock.HOLD, RopeBlock.NOTHING).input("rate", 9f).input("bends", 2f).input("amplitude", 0.2f);
        var shown = times(shown(link, target), when(compare(randomPer(Per.STRIP, 0f, 1f, 9), "greater", 0.35f), 1f, 0f));
        give(wraps.update(SetAttributeBlock.Size.class), "value", times(shown, 0.035f));
        wraps.update(SetAttributeBlock.Color.class).input("value", GLOW);
        multiply(wraps.update(SetAttributeBlock.Color.class), bright(times(shown, 1.2f), shown));
        var along = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.CUSTOM).input("rise", 0.5f).input("fall", 0.5f);
        give(along, "time", out(graph.node(OnStripNode.class), "along"));
        multiply(ribbon(wraps).block(SetAttributeBlock.Size.class), mix(0.3f, 1f, out(along, "value")));
    }

    private void glow() {
        var glow = graph.system().named("glow").capacity(LINKS);
        glow.spawn(SpawnBurstBlock.class).input("count", (float) LINKS);
        glow.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var link = out(count(Per.PARTICLE, 1), "number");
        var target = target(link);
        give(glow.update(SetAttributeBlock.Position.class), "value", out(target, "center"));
        give(glow.update(SetAttributeBlock.Size.class), "value", times(part(out(target, "size"), "g"), 1.9f));
        glow.update(SetAttributeBlock.Color.class).input("value", new HDRColor(0.36f, 0.34f, 1, 1, 1));
        multiply(glow.update(SetAttributeBlock.Color.class), times(shown(link, target), randomPer(Per.PARTICLE, 0.55f, 1f, 18)));
        glow.output(LightOutputContext.class).option(LightOutputContext.MOST, LINKS).input("range", 10f).input("intensity", 4f);
        var halo = glow.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        halo.block(SetAttributeBlock.Color.class).option(Composition.OPTION, Composition.MULTIPLY)
                .input("value", new HDRColor(0.3f, 0.3f, 0.3f, 1, 1));
    }

    private void sparks() {
        var sparks = graph.system().named("sparks").capacity(6000).world();
        sparks.spawn(SpawnRateBlock.class).input("rate", 4500f);
        var link = out(graph.node(RandomNode.class).option("type", "Int").input("max", LINKS - 1), "value");
        var target = target(link);
        var box = sparks.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.BOX.id());
        give(give(box, "center", out(target, "center")), "size", times(out(target, "size"), 0.95f));
        var way = graph.node(DirectionNode.class).input("angle", 75f);
        var luck = random(0f, 1f);
        give(sparks.start(SetAttributeBlock.Velocity.class), "value", times(out(way, "direction"), mix(1f, 6.5f, times(luck, luck))));
        sparks.start(SetAttributeBlock.Lifetime.class).between(0.35f, 1.3f);
        sparks.start(SetAttributeBlock.Size.class).between(0.018f, 0.05f);
        give(sparks.start(SetAttributeBlock.Color.class), "value", when(compare(random(0f, 1f), "less", 0.7f), color(light(4, 1.3f, 0.3f)), color(light(1.6f, 1.4f, 4.4f))));
        give(sparks.start(KillBlock.class), "condition", compare(random(0f, 1f), "greaterEqual", shown(link, target)));
        sparks.update(GravityBlock.class).input("force", down(7f));
        sparks.update(DragBlock.class).input("drag", 0.6f);
        sparks.update(CollideBlocksBlock.class).input("bounce", 0.35f).input("friction", 0.3f);
        var output = sparks.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        output.block(StretchBlock.class);
        overLife(output, "size", 1, 0, 0.5f);
    }
}
