package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideParticlesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.ConformBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Contact;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.RollBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.ChanceNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShape;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** Pebbles that push each other about and find together to circles, rosettes and the lines of a sounding plate. */
final class StonesPreset extends PresetNodes {
    private static final int STONES = 15_000;
    /** How far the field goes from the middle. */
    private static final float HALF = 7f;
    /** How long they have for each of the patterns. */
    private static final float EACH = 9f;
    private static final int PATTERNS = 4;

    private StonesPreset(VFXGraph graph) {
        super(graph);
    }

    static void patterns(VFXGraph graph) {
        new StonesPreset(graph).build();
    }

    private void build() {
        var stones = graph.system().named("stones").capacity(STONES);
        stones.spawn(SpawnBurstBlock.class).input("count", (float) STONES);
        stones.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.PLANE.id()).input("size", new Vector2f(2 * HALF)).input("center", new Vector3f(0, GROUND, 0));
        mostly(stones.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, 0.05f, 0.12f);
        put(stones.start(SetAttributeBlock.Position.class).called("On the ground, not in it").option(Composition.OPTION, Composition.ADD), "value", vec3(0f, times(get("size"), 0.45f), 0f));
        stones.start(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "color").option(Composition.OPTION, Composition.OVERWRITE)
                .option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.RANDOM)
                .input("gradient", gradient(0xFF292624, 0xFF524D47, 0xFF7A736B, 0xFF5C4024, 0xFF6B4D2B, 0xFF7A5B34, 0xFF8A693E, 0xFF997848, 0xFFA88654, 0xFFB89461));
        stones.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        stones.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);

        stones.update(GravityBlock.class).input("force", down(9));
        // they are shaken loose first, and find their places after that
        var shaken = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.CUSTOM);
        var loose = new Value(with(shaken, "time", rest(effectTime(), EACH), "rise", 0f, "ends", 1.3f, "fall", 0.6f), "value").called("Shaken loose");
        put(stones.update(DragBlock.class), "drag", lerp(9f, 1.5f, loose));
        var round = rest(effectTime(), EACH * PATTERNS);
        toThe(stones, VFXShapes.RINGS, 0, round).input("radius", 10.272f).input("rings", 17);
        toThe(stones, VFXShapes.WEAVE, 1, round).input("sides", 6).input("waveLength", 3.307f).input("lineDensity", 2.1f);
        toThe(stones, VFXShapes.SAND, 2, round).input("side", 2 * HALF).input("across", 2f).input("other", 6f).input("lineDensity", 4.6f);
        toThe(stones, VFXShapes.WEAVE, 3, round).input("sides", 5).input("waveLength", 3.307f).input("lineDensity", 2.6f);
        var jumps = graph.node(ChanceNode.class).option(ChanceNode.HOW, ChanceNode.PER_SECOND);
        var jumping = both(new Value(with(jumps, "rate", times(loose, 9f)), "yes"), isLess(part(get("position"), "g"), GROUND + 0.08f));
        put(stones.update(SetAttributeBlock.Velocity.class).called("Jumps").option(Composition.OPTION, Composition.ADD), "value",
                either(jumping, shaking(new Vector3f(-1.6f, 1, -1.6f), new Vector3f(1.6f, 2.1f, 1.6f)), new Vector3f()));
        stones.update(RollBlock.class).option(RollBlock.ON, RollBlock.LEVEL);

        var solve = stones.stage(3);
        solve.block(CollideParticlesBlock.class).input("bounce", 0.05f).input("strength", 0.8f).input("most", 24);
        put(solve.block(CollideShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.PLANE.id()).option(Contact.RADIUS, Contact.INPUT).input("center", new Vector3f(0, GROUND, 0))
                .input("bounce", 0f).input("friction", 0f), "particleRadius", times(get("size"), 0.45f));

        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = 0.22f;
        material.shading.wrap = 0.1f;
        stones.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(material, BlendMode.Preset.OPAQUE)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/pebble.obj")))));
        graph.arrange();
    }

    /** Draws them to the lines of a figure for as long as it is its turn. */
    private VFXSystemBuilder.Node toThe(VFXSystemBuilder stones, VFXShape shape, int turn, Value round) {
        var eager = new Value(with(graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.CUSTOM), "time", round,
                "begins", turn * EACH + 0.9f, "rise", 1.7f, "ends", (turn + 1) * EACH, "fall", 0f), "value").called("When it is its turn");
        var block = stones.update(ConformBlock.class).option(ShapePorts.OPTION, shape.id()).input("center", new Vector3f(0, GROUND, 0)).input("stickDistance", 0.25f);
        return with(block, "speed", times(eager, 1.5f), "force", times(eager, 25f), "stickForce", times(eager, 25f));
    }
}
