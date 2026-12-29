package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.channel.CombineNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.trigonometry.CosNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.trigonometry.SinNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideParticlesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.FloatBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FlowAlongBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KeepVolumeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpreadBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StirBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SwirlBlock;
import com.lowdragmc.photon.client.vfx.graph.block.WaterLookBlock;
import com.lowdragmc.photon.client.vfx.graph.block.WavesBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.BlockAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RotationNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** A shallow pool. Whoever wades through it, and a ball that goes about in it, drags the water and the stones on it along. */
final class PondPreset extends PresetBuilder {
    private static final int CELLS = 192, STONES = 260;
    private static final float SIDE = 12f, DEEP = 0.42f, LEVEL = GROUND + DEEP, BALL = 0.8f;
    private static final String WATER = "water", BALL_NAME = "ball";

    private PondPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new PondPreset(graph);
        preset.water();
        preset.ball();
        preset.stones();
        graph.arrange();
    }

    private VFXSystemBuilder.Node ofBall(String attribute) {
        return graph.node(OtherParticleNode.class).option(SystemReference.SYSTEM, BALL_NAME).option(AttributeOption.ATTRIBUTE, attribute);
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Node node, String name, String type) {
        return node.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, type);
    }

    private void water() {
        var water = graph.system().named(WATER).grid(CELLS, 1, CELLS, new Vector3f(SIDE, 1, SIDE));
        water.start(SetAttributeBlock.Position.class).called("Water level").option(Composition.OPTION, Composition.ADD).input("value", new Vector3f(0, LEVEL, 0));
        wire(graph.node(BlockAtNode.class), "solid", own(water.update(SetAttributeBlock.Any.class), "solid", "Bool").called("Blocks in the water"), "value");
        water.update(FlowAlongBlock.class);
        water.update(DragBlock.class).input("drag", 0.35f);
        water.update(SwirlBlock.class).input("strength", 2.5f);
        water.update(StirBlock.class).called("Who wades").option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.OWNER, true).input("waves", 1.5f);
        var ball = water.update(StirBlock.class).called("The ball").option(StirBlock.BY, StirBlock.POINT).input("radius", BALL / 2).input("waves", 1.5f);
        wire(ofBall("position"), "value", ball, "position");
        wire(ofBall("velocity"), "value", ball, "velocity");
        own(water.update(SpreadBlock.class), "rise", "Float").called("Small waves die down first").input("rate", 2f);
        own(water.update(ApproachBlock.class), "height", "Float").called("Back to level").input("to", 0f).input("speed", 0.4f);
        water.update(WavesBlock.class).input("speed", 1.5f).input("damping", 0.35f);
        water.stage(24).block(KeepVolumeBlock.class).option(KeepVolumeBlock.OBSTACLES, true);

        water.output(SurfaceOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new CustomShaderMaterial(Photon.id("water")), BlendMode.Preset.ALPHA)
                .block(WaterLookBlock.class).input("depth", DEEP).input("shallowColor", color(0.62f, 1f, 0.95f)).input("clarity", 3f).input("lightNet", 1.3f).input("rim", 0f);
    }

    private static HDRColor color(float r, float g, float b) {
        return new HDRColor(new Vector4f(r, g, b, 1), 1);
    }

    private static KilaMaterial lit(float ambient) {
        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = ambient;
        material.shading.wrap = 0.15f;
        return material;
    }

    private void ball() {
        var ball = graph.system().named(BALL_NAME).capacity(1);
        ball.spawn(SpawnBurstBlock.class).input("count", 1f);
        ball.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        ball.start(SetAttributeBlock.Size.class).input("value", BALL);
        ball.start(SetAttributeBlock.Position.class).input("value", new Vector3f(3.4f, LEVEL, 0));
        // from side to side in one time and to and fro in another
        var time = graph.node(EffectTimeNode.class);
        var across = graph.node(SinNode.class);
        wire(times(time, "time", 0.55f), "out", across, "a");
        var along = graph.node(CosNode.class);
        wire(times(time, "time", 0.77f), "out", along, "a");
        var way = graph.node(CombineNode.class);
        wire(times(across, "out", -1.87f), "out", way, "r");
        wire(times(along, "out", 2.77f), "out", way, "b");
        wire(way, "rgb", ball.update(SetAttributeBlock.Velocity.class).called("Around the pool"), "value");
        ball.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(lit(0.45f), BlendMode.Preset.OPAQUE)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/sphere.obj")))));
    }

    private void stones() {
        var stones = graph.system().named("stones").capacity(STONES);
        stones.spawn(SpawnBurstBlock.class).input("count", (float) STONES);
        stones.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        stones.start(SetAttributeBlock.Position.class).between(new Vector3f(-4.5f, LEVEL, -4.5f), new Vector3f(4.5f, LEVEL, 4.5f));
        stones.start(SetAttributeBlock.Size.class).between(0.2f, 0.32f);
        stones.start(SetAttributeBlock.Color.class).onTheWay(color(0.3f, 0.28f, 0.26f), color(0.46f, 0.42f, 0.37f));
        var turned = graph.node(RotationNode.class);
        wire(random3().input("min", new Vector3f(-17, -180, -17)).input("max", new Vector3f(17, 180, 17)), "value", turned, "angles");
        wire(turned, "rotation", stones.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "orientation"), "value");

        stones.update(FloatBlock.class).option(SystemReference.SYSTEM, WATER);
        var ball = stones.update(CollideShapeBlock.class).called("Out of the way of the ball").option(ShapePorts.OPTION, "sphere").input("radius", BALL / 2).input("bounce", 0.2f);
        wire(ofBall("position"), "value", ball, ShapePorts.CENTER);
        stones.update(CollideShapeBlock.class).called("Not over the rim").option(ShapePorts.OPTION, "box").option("inside", true)
                .input("size", new Vector3f(SIDE - 0.8f, 4, SIDE - 0.8f)).input("bounce", 0.2f);
        stones.update(CollideBlocksBlock.class).input("bounce", 0.1f);
        stones.stage(3).block(CollideParticlesBlock.class).input("bounce", 0.1f).input("strength", 0.8f).input("most", 16);
        stones.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(lit(0.3f), BlendMode.Preset.OPAQUE)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/pebble.obj")))));
    }
}
