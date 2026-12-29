package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.LengthNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BrokenModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.EmitterTiming.Value;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideParticlesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ComeToRestBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.Contact;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.HoldTogetherBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionPieceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/** A statue that breaks where it is hit: send the event {@code hit} with a position, and the velocity of what hit it. */
final class BreakingStatuePreset extends PresetNodes {
    private static final String HITS = "hits", MESH = "mesh";
    private static final IModelSource LION = new JsonModelSource(Photon.id("vfx/lion"));
    private static final int PIECES = 800;
    private static final float FLIGHT = 0.06f;

    private VFXSystemBuilder hits, puffs;

    private BreakingStatuePreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new BreakingStatuePreset(graph);
        preset.hits();
        preset.byItself();
        preset.statue();
        preset.shots();
        preset.chips();
        preset.dust();
        graph.arrange();
    }

    /** What is hit, for a moment. */
    private void hits() {
        hits = graph.system().named(HITS).capacity(64).world().on("hit");
        hits.inherit("position").inheritAs("direction", "velocity");
        hits.start(SetAttributeBlock.Lifetime.class).input("value", 0.12f);
        graph.expose("radius", TypeHandles.FLOAT, 0.27f, hits.start(SetAttributeBlock.Size.class).model(), "value");
        hits.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.72f, 0.3f, 1, 5));

        var flash = hits.output(QuadOutputContext.class).called("Flash").material(MaterialLibrary.get("light:star"), BlendMode.Preset.ADDITIVE);
        change(flash, SetAttributeBlock.Size.class, Composition.OVERWRITE, 0.8f);
        overLife(flash, "size", 1, 0);
        put(hits.output(LightOutputContext.class).option(LightOutputContext.MOST, 4).input("range", 5f), "intensity", times(minus(1f, lived()), 1.2f));
    }

    /** Now and then a hit of its own, to see it at work. Games turn that off and say where it is hit. */
    private void byItself() {
        var tries = graph.system().named("by itself").capacity(16).world();
        graph.expose("hitsPerSecond", TypeHandles.FLOAT, 1.5f, tries.spawn(SpawnRateBlock.class).model(), "rate");
        tries.start(SetAttributeBlock.Lifetime.class).input("value", 0.1f);
        tries.start(PositionMeshBlock.class).input("mesh", new MeshValue(LION));
        tries.trigger(TriggerBlock.BIRTH, hits);
    }

    /** What flies there. */
    private void shots() {
        var shots = atHits("shots", 64, 1).inheritAs("velocity", "direction");
        shots.start(SetAttributeBlock.Lifetime.class).input("value", FLIGHT);
        change(shots.starter(), SetAttributeBlock.Position.class, Composition.ADD, times(get("velocity"), -FLIGHT));
        change(shots.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, either(isLess(0.1f, length(get("velocity"))), 0.05f, 0f));
        shots.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.75f, 0.4f, 1, 4));
        shots.output(QuadOutputContext.class).material(MaterialLibrary.get("light:streak"), BlendMode.Preset.ADDITIVE)
                .block(StretchBlock.class).input("bySpeed", 0.5f).input("most", 30f);
    }

    private Value length(Object of) {
        return value(LengthNode.class, "out", "v", of);
    }

    private VFXSystemBuilder.Node mesh(VFXSystemBuilder.Node node) {
        graph.read(MESH, node.model(), "mesh");
        return node;
    }

    private void statue() {
        var stone = new BrokenModelSource(LION, PIECES).setSeed(3).setUneven(0.6f).setInside(BrokenModelSource.Inside.Block, 0.7f);
        var statue = graph.system().named("statue").capacity(1024).world();
        statue.spawn(SpawnBurstBlock.class).input("count", 1024f);
        graph.expose("rubbleLasts", TypeHandles.FLOAT, 60f, statue.start(SetAttributeBlock.Lifetime.class).model(), "value");
        graph.expose(MESH, VFXTypes.MESH, new MeshValue(stone), statue.start(PositionPieceBlock.class).model(), "mesh");

        statue.update(GravityBlock.class);
        statue.update(CollideParticlesBlock.class).option(CollideParticlesBlock.BULK, true).input("bounce", 0f).input("strength", 0.5f);
        statue.update(CollideBlocksBlock.class).option(Contact.RADIUS, Contact.BOX).input("bounce", 0.2f).input("friction", 0.35f);
        statue.update(SpinBlock.class).input("min", 120f).input("max", 520f);
        statue.update(ComeToRestBlock.class);
        var hit = graph.node(OtherParticleNode.class).option(SystemReference.SYSTEM, HITS).option(OtherParticleNode.BY, OtherParticleNode.NEAREST);
        put(hit, "position", get("position"));
        var reach = graph.node(OtherParticleNode.class).option(SystemReference.SYSTEM, HITS).option(OtherParticleNode.BY, OtherParticleNode.HANDLE);
        reach.option(AttributeOption.ATTRIBUTE, "size");
        put(reach, "handle", new Value(hit, "handle"));
        var near = isLess(new Value(hit, "distance"), times(new Value(reach, "value"), random(0.7f, 1.25f))).called("Near enough");
        var away = sum(times(get("direction"), random(0.6f, 4.2f)), vec3(random(-0.7f, 0.7f), random(0f, 1.8f), random(-0.7f, 0.7f)));
        with(mesh(statue.update(HoldTogetherBlock.class)), "loosen", both(new Value(hit, "exists"), near), "velocity", away);

        puffs = graph.system().named("puffs").capacity(256).world().inherit("position");
        put(statue.trigger(TriggerBlock.COLLISION, puffs).called("Where one lands").input("count", 2), VFXBlock.ONLY_WHEN, isLess(get("collisions"), 2f));

        var output = statue.output(MeshOutputContext.class).option(MeshOutputContext.MESH_BY, MeshOutputContext.PIECE)
                .option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(stone(MaterialLibrary.texture("own")), BlendMode.Preset.OPAQUE)
                .look(look -> {
                    look.setModel(new MeshData(stone));
                    look.setShade(true);
                });
        graph.read(MESH, output.model(), MeshOutputContext.MESH);
        overLife(output, "size", 1, 0, 0.97f);
    }

    static KilaMaterial stone(ResourceLocation texture) {
        var material = lit(0.42f, 0.25f);
        material.main.texture.texture = texture;
        material.main.texture.nearest = true;
        return material;
    }

    /** Set off by every hit. */
    private VFXSystemBuilder atHits(String name, int capacity, int count) {
        var system = graph.system().named(name).capacity(capacity).world().inherit("position");
        hits.trigger(TriggerBlock.BIRTH, system).input("count", count);
        return system;
    }

    private static VFXSystemBuilder.Node about(VFXSystemBuilder system, float radius) {
        return system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.SPHERE.id()).option(Composition.OPTION, Composition.ADD)
                .input("radius", radius).input("thickness", 1f);
    }

    private void chips() {
        var chips = atHits("chips", 1024, 22);
        chips.start(SetAttributeBlock.Lifetime.class).onTheWay(2f, 6f);
        about(chips, 0.18f);
        chips.start(SpeedBlock.class).input("min", 0.8f).input("max", 4.5f);
        change(chips.starter(), SetAttributeBlock.Velocity.class, Composition.ADD, vec3(0f, random(0f, 2.4f), 0f));
        mostly(chips.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, 0.03f, 0.13f);
        set(chips.start(SetAttributeBlock.Any.class), "scale", Composition.OVERWRITE).between(new Vector3f(0.6f), new Vector3f(1.2f));
        chips.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        chips.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.2f, 0.2f, 0.2f, 1, 1), new HDRColor(0.5f, 0.49f, 0.48f, 1, 1));
        chips.update(GravityBlock.class);
        chips.update(CollideBlocksBlock.class).input("bounce", 0.3f).input("friction", 0.3f);
        chips.update(SpinBlock.class).input("max", 900f);
        var output = chips.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(stone(KilaTextures.WHITE), BlendMode.Preset.OPAQUE)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/pebble.obj")))));
        overLife(output, "size", 1, 0, 0.85f);
    }

    private void dust() {
        var dust = atHits("dust", 512, 13);
        about(dust, 0.22f);
        puff(dust, 0.35f, 1.5f);
        dust.start(SetAttributeBlock.Lifetime.class).onTheWay(0.5f, 1.7f);
        dust.start(SpeedBlock.class).input("min", 0.2f).input("max", 1.9f);

        about(puffs, 0.1f);
        puff(puffs, 0.15f, 0.6f);
        puffs.start(SetAttributeBlock.Lifetime.class).onTheWay(0.3f, 0.8f);
        puffs.start(SpeedBlock.class).input("min", 0.1f).input("max", 0.5f);
    }

    private void puff(VFXSystemBuilder dust, float smallest, float largest) {
        dust.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.8f, 0.78f, 0.75f, 0.45f, 1), new HDRColor(1.1f, 1.08f, 1.04f, 0.8f, 1));
        dust.start(SetAttributeBlock.Size.class).onTheWay(smallest, largest);
        dust.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "angle").onTheWay(new Vector3f(), new Vector3f(0, 0, 360));
        dust.update(DragBlock.class).input("drag", 2.6f);
        dust.update(GravityBlock.class).input("force", down(0.25f));
        var output = dust.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(MaterialLibrary.get("fire:smoke_cloud"), BlendMode.Preset.ALPHA);
        overLife(output, "size", 0.3f, 1).input("curve", new CurveValue(List.of(easeOut()), 0, 1));
        overLife(output, "alpha", 0, 1).input("curve", curve(0, 0.7f, 0.1f, 1, 0.5f, 0.5f, 1, 0));
    }
}
