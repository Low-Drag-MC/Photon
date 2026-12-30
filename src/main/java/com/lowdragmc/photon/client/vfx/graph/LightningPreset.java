package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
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
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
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
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import org.joml.Vector3f;

/** From the effect to the creature next to it, and from each to the next. */
final class LightningPreset extends WiredPreset {
    /** The most creatures it goes to, the bolts of a link and the points of a bolt. */
    private static final int LINKS = 8, BOLTS = 6, POINTS = 48;
    /** What forks off the bolts of a link. */
    private static final int FORKS = 10, FORK_POINTS = 12;
    /** The arcs around someone who is hit, and the points of one. */
    private static final int WRAPS = 7, WRAP_POINTS = 14;
    private static final HDRColor GLOW = light(2.1f, 1.95f, 4.2f), VIOLET = new HDRColor(0.36f, 0.27f, 1, 1, 1);
    /** How often a second the bolts strike anew. */
    private static final float STRIKES = 14;
    private static final float EACH = 2.6f, ENDS = 1.45f;

    private LightningPreset(VFXGraph graph) {
        super(graph);
    }

    static void chain(VFXGraph graph) {
        var preset = new LightningPreset(graph);
        preset.bolts();
        preset.forks();
        preset.wraps();
        preset.hand();
        preset.glow();
        preset.sparks();
        preset.embers();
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
        return when(out(target, "found"), cast(add(times(link, 0.09f), 0.1f), 0.04f, ENDS, 0.15f), 0f);
    }

    private Out cast(Object begins, float rise, float ends, float fall) {
        var cast = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.CUSTOM).input("rise", rise).input("ends", ends).input("fall", fall);
        give(cast, "time", mod(out(graph.node(EffectTimeNode.class), "time"), EACH));
        return out(give(cast, "begins", begins), "value");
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
        var link = out(count(Per.STRIP, BOLTS), "group");
        // before the first creature there is none, which is where the effect is
        var from = out(target(minus(link, 1f)), "center");
        var to = target(link);
        // each of them lets go and takes hold somewhere else on the body
        give(give(bolts.update(PathBlock.class), "from", add(from, aside(0.32f))), "to", add(out(to, "center"), aside(0.38f)));
        var reach = least(times(distance(from, out(to, "center")), 0.17f), 0.75f);
        give(bolts.update(JaggedBlock.class).called("Swings from side to side").option(JaggedBlock.CHANGES, JaggedBlock.SMOOTHLY).option(JaggedBlock.ROUNDED, true)
                .input("rate", 5f).input("bends", 2f).input("octaves", 2).input("within", 0.3f), "amplitude", reach);
        bolts.update(JaggedBlock.class).called("Flickers").input("rate", STRIKES).input("bends", 7f).input("within", 0.1f).input("amplitude", 0.09f);
        var shown = shown(link, to);
        var flash = randomPer(Per.STRIP, 0f, 1f, STRIKES);
        give(bolts.update(SetAttributeBlock.Size.class), "value", times(times(randomPer(Per.STRIP, 0.03f, 0.1f, 5), shown), add(times(flash, 0.6f), 0.7f)));
        bolts.update(SetAttributeBlock.Color.class).input("value", GLOW);
        multiply(bolts.update(SetAttributeBlock.Color.class), bright(times(add(flash, 0.8f), shown), shown));
        ribbon(bolts);
        halo(bolts, 7);
    }

    private Out aside(float far) {
        return vec3(randomPer(Per.STRIP, -far * 0.6f, far * 0.6f, 5), randomPer(Per.STRIP, -far, far, 5), randomPer(Per.STRIP, -far * 0.6f, far * 0.6f, 5));
    }

    /** What the air around the lines catches of their light. */
    private void halo(VFXSystemBuilder lines, float wide) {
        var halo = ribbon(lines).called("glow around them");
        multiply(halo.block(SetAttributeBlock.Size.class), wide);
        halo.block(SetAttributeBlock.Color.class).option(Composition.OPTION, Composition.MULTIPLY).input("value", new HDRColor(0.06f, 0.035f, 0.1f, 1, 1));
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
        give(wraps.update(SetAttributeBlock.Size.class), "value", times(shown, 0.05f));
        wraps.update(SetAttributeBlock.Color.class).input("value", GLOW);
        multiply(wraps.update(SetAttributeBlock.Color.class), bright(times(shown, 1.2f), shown));
        var along = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.CUSTOM).input("rise", 0.5f).input("fall", 0.5f);
        give(along, "time", out(graph.node(OnStripNode.class), "along"));
        multiply(ribbon(wraps).block(SetAttributeBlock.Size.class), mix(0.3f, 1f, out(along, "value")));
    }

    /** Where it comes from: a ball of light that small arcs jump out of. */
    private void hand() {
        var ball = graph.system().named("ball of light").capacity(1);
        ball.spawn(SpawnBurstBlock.class).input("count", 1f);
        ball.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var shown = times(cast(0f, 0.12f, ENDS + 0.2f, 0.25f), randomPer(Per.PARTICLE, 0.6f, 1f, 18));
        ball.update(SetAttributeBlock.Color.class).input("value", VIOLET);
        multiply(ball.update(SetAttributeBlock.Color.class), bright(shown, 1f));
        lit(ball, 0.9f, 1.7f);
        var core = quad(ball, "light:orb", 0.55f, light(6, 7, 6));
        core.called("core");
        quad(ball, "light:star", 1.9f, light(2.4f, 2.8f, 2.4f)).called("rays");

        var arcs = lines("arcs out of it", 9, 10);
        var way = unit(vec3(randomPer(Per.STRIP, -1f, 1f, 11), randomPer(Per.STRIP, -1f, 1f, 11), randomPer(Per.STRIP, -1f, 1f, 11)));
        give(arcs.update(PathBlock.class).input("from", new Vector3f()), "to", times(way, randomPer(Per.STRIP, 0.4f, 1.1f, 11)));
        arcs.update(JaggedBlock.class).option(JaggedBlock.HOLD, RopeBlock.FIRST).input("rate", 11f).input("bends", 3f).input("amplitude", 0.16f);
        give(arcs.update(SetAttributeBlock.Size.class), "value", times(cast(0f, 0.1f, ENDS + 0.3f, 0.2f), 0.045f));
        arcs.update(SetAttributeBlock.Color.class).input("value", GLOW);
        overLife(ribbon(arcs), "size", 1, 0.15f).option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.ALONG_STRIP);
    }

    private static VFXSystemBuilder.Context quad(VFXSystemBuilder system, String material, Object size, HDRColor times) {
        var quad = system.output(QuadOutputContext.class).material(MaterialLibrary.get(material), BlendMode.Preset.ADDITIVE);
        quad.block(SetAttributeBlock.Size.class).input("value", size);
        quad.block(SetAttributeBlock.Color.class).option(Composition.OPTION, Composition.MULTIPLY).input("value", times);
        return quad;
    }

    /** Light on the ground below and in the air. */
    private void lit(VFXSystemBuilder system, Object above, float strong) {
        system.output(LightOutputContext.class).option(LightOutputContext.MOST, LINKS).input("range", 11f).input("intensity", 9 * strong);
        var pool = quad(system, "decal:glow", 8.5f, new HDRColor(0.42f * strong, 0.42f * strong, 0.42f * strong, 1, 1)).called("light on the ground");
        pool.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.GROUND);
        give(pool.block(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD), "value", vec3(0f, times(above, -1f), 0f));
        quad(system, "light:glow", 4.5f, new HDRColor(0.3f * strong, 0.3f * strong, 0.3f * strong, 1, 1)).called("light in the air");
    }

    private void glow() {
        var glow = graph.system().named("glow").capacity(LINKS);
        glow.spawn(SpawnBurstBlock.class).input("count", (float) LINKS);
        glow.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var link = out(count(Per.PARTICLE, 1), "number");
        var target = target(link);
        give(glow.update(SetAttributeBlock.Position.class), "value", out(target, "center"));
        glow.update(SetAttributeBlock.Color.class).input("value", VIOLET);
        multiply(glow.update(SetAttributeBlock.Color.class), bright(times(shown(link, target), randomPer(Per.PARTICLE, 0.55f, 1f, 18)), 1f));
        var high = part(out(target, "size"), "g");
        lit(glow, times(high, 0.5f), 1);
        // in front of them, so that they are white hot themselves
        var material = SpellPreset.picture("glow_soft");
        material.cameraOffset = 0.8f;
        var hot = glow.output(QuadOutputContext.class).called("white hot").material(SpellPreset.drawn(material, BlendMode.Preset.ADDITIVE), BlendMode.Preset.ADDITIVE);
        give(hot.block(SetAttributeBlock.Size.class), "value", times(high, 2));
        hot.block(SetAttributeBlock.Color.class).option(Composition.OPTION, Composition.MULTIPLY).input("value", light(1.7f, 2.1f, 0.8f));
        var burning = glow.output(QuadOutputContext.class).called("still burning").material(SpellPreset.drawn(material, BlendMode.Preset.ADDITIVE), BlendMode.Preset.ADDITIVE);
        give(burning.block(SetAttributeBlock.Size.class), "value", times(high, 0.8f));
        give(burning.block(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD), "value", vec3(0f, times(high, -0.3f), 0f));
        burning.block(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.26f, 0.04f, 1, 1));
        multiply(burning.block(SetAttributeBlock.Color.class), bright(times(when(out(target, "found"), 0.4f, 0f), times(burning(), randomPer(Per.PARTICLE, 0.7f, 1f, 12))), 1f));
    }

    private Out burning() {
        return cast(0.6f, 0.7f, EACH - 0.1f, 0.9f);
    }

    /** They keep on burning from their feet up. */
    private void embers() {
        var embers = graph.system().named("embers on them").capacity(1500).world();
        embers.spawn(SpawnRateBlock.class).input("rate", 1600f);
        var target = target(randomIndex(Per.PARTICLE, LINKS));
        var size = out(target, "size");
        var box = embers.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.BOX.id());
        var low = random(0f, 1f);
        give(give(box, "center", minus(out(target, "center"), vec3(0f, times(part(size, "g"), mix(0.45f, -0.1f, times(low, low))), 0f))),
                "size", vec3(times(part(size, "r"), 1.05f), 0.1f, times(part(size, "b"), 1.05f)));
        give(embers.start(SetAttributeBlock.Velocity.class), "value", vec3(random(-0.15f, 0.15f), random(0.1f, 0.7f), random(-0.15f, 0.15f)));
        embers.start(SetAttributeBlock.Lifetime.class).between(0.25f, 0.9f);
        embers.start(SetAttributeBlock.Size.class).between(0.03f, 0.1f);
        embers.start(SetAttributeBlock.Color.class).input("value", light(5, 1.3f, 0.16f));
        give(embers.start(KillBlock.class), "condition", compare(random(0f, 1f), "greaterEqual", when(out(target, "found"), burning(), 0f)));
        var output = embers.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        overLife(output, "size", 1, 0, 0.6f);
    }

    private void sparks() {
        var sparks = graph.system().named("sparks").capacity(6000).world();
        sparks.spawn(SpawnRateBlock.class).input("rate", 4500f);
        var link = randomIndex(Per.PARTICLE, LINKS);
        var target = target(link);
        var box = sparks.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.BOX.id());
        give(give(box, "center", out(target, "center")), "size", times(out(target, "size"), 0.95f));
        var way = graph.node(DirectionNode.class).input("angle", 75f);
        var luck = random(0f, 1f);
        give(sparks.start(SetAttributeBlock.Velocity.class), "value", times(out(way, "direction"), mix(1f, 6.5f, times(luck, luck))));
        sparks.start(SetAttributeBlock.Lifetime.class).between(0.35f, 1.3f);
        sparks.start(SetAttributeBlock.Size.class).between(0.02f, 0.07f);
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
