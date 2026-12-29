package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.Sampler2DValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.SamplerAddress;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.SamplerFilter;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.SamplerMode;
import com.lowdragmc.kilagraph.rendertype.nodes.artistic.gradient.SampleGradientNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.SubtractNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.interpolation.SmoothstepNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.range.RemapNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.vector.DistanceNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.vector.RotateAboutAxisNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MultiMeshModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttractBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideParticlesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ColorFromTextureBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LimitSpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionRowsBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NearestEntityNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NeighborsNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Many that act on each other. */
final class SwarmPresets extends PresetBuilder {
    private static final float FOREVER = 1e6f;

    private SwarmPresets(VFXGraph graph) {
        super(graph);
    }

    static void collidingBalls(VFXGraph graph) {
        new SwarmPresets(graph).balls();
    }

    static void livingPicture(VFXGraph graph) {
        new SwarmPresets(graph).picture();
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Node node, String name, String type) {
        return node.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, type);
    }

    private static KilaMaterial lit(float ambient) {
        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = ambient;
        material.shading.wrap = 0.25f;
        return material;
    }

    /** Fifty thousand balls that chase something, and glow where they are in each other's way. */
    private void balls() {
        final int all = 50_000;
        final float size = 0.17f, seconds = 6;
        var balls = graph.system().named("balls").capacity(all).world();
        balls.spawner().input(SpawnContext.DURATION, seconds).input(SpawnContext.LOOPS, 1);
        balls.spawn(SpawnRateBlock.class).input("rate", all / seconds);
        balls.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "box").input("size", new Vector3f(3, 1.2f, 3)).input("center", new Vector3f(0, 9, 0));
        balls.start(SetAttributeBlock.Velocity.class).input("value", down(9));
        balls.start(SetAttributeBlock.Lifetime.class).input("value", FOREVER);
        balls.start(SetAttributeBlock.Size.class).onTheWay(size * 0.92f, size * 1.08f);

        var around = graph.node(RotateAboutAxisNode.class).input("in", new Vector3f(6, 2.2f, 0)).input("axis", new Vector3f(0, 1, 0));
        wire(times(graph.node(EffectTimeNode.class), "time", 0.55f), "out", around, "angle");
        balls.update(GravityBlock.class).input("force", down(9));
        wire(around, "out", balls.update(AttractBlock.class).input("strength", 11f), "center");
        balls.update(DragBlock.class).input("drag", 0.35f);
        balls.update(LimitSpeedBlock.class).input("limit", 11f);

        var crowd = graph.node(NeighborsNode.class).input(NeighborsNode.RADIUS, size * 1.3f).input(NeighborsNode.MOST, 32);
        var squeezed = graph.node(RemapNode.class).input("inMin", 9f).input("inMax", 17f).input("outMin", 0f).input("outMax", 1f);
        wire(crowd, "count", squeezed, "in");
        var tone = graph.node(SampleGradientNode.class).input("gradient", gradient(0xFF0B4A78, 0xFF14679C, 0xFF7A3A52, 0xFFFF4A20, 0xFFFFB060));
        wire(squeezed, "out", tone, "time");
        wire(times(tone, "color", 1.5f), "out", balls.update(ApproachBlock.class).option(AttributeOption.ATTRIBUTE, "color").input("speed", 5f), "to");

        var solve = balls.stage(4);
        solve.block(CollideParticlesBlock.class).input("bounce", 0.05f).input("strength", 0.8f).input("most", 20);
        solve.block(CollideBlocksBlock.class).input("bounce", 0.15f).input("friction", 0.05f);

        var meshes = new MultiMeshModelSource();
        meshes.addSource(new ObjModelSource(Photon.id("models/ball.obj")), 1);
        meshes.addSource(new ObjModelSource(Photon.id("models/ball_far.obj")), 1);
        balls.output(MeshOutputContext.class).option(MeshOutputContext.MESH_BY, MeshOutputContext.SCREEN_SIZE)
                .option(MeshOutputContext.SIZES, new Vector4f(0.022f, 0, 0, 0)).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(lit(0.3f), BlendMode.Preset.OPAQUE).look(look -> look.setModel(new MeshData(meshes)));
        graph.arrange();
    }

    /** A painting of grains that whoever walks through it tears apart; they find their way back. */
    private void picture() {
        final int across = 192;
        final float side = 4.8f, grain = side / across;
        var picture = graph.system().named("grains").capacity(across * across);
        picture.spawn(SpawnBurstBlock.class).input("count", (float) across * across);
        picture.start(SetAttributeBlock.Lifetime.class).input("value", FOREVER);
        picture.start(PositionRowsBlock.class).input("rows", new Vector3f(across, across, 1)).input("extent", new Vector3f(side, side, 0));
        wire(attribute("position"), "value", own(picture.start(SetAttributeBlock.Any.class), "home", "Vec3"), "value");
        var paint = picture.start(ColorFromTextureBlock.class).input("extent", new Vector2f(side));
        graph.expose("picture", RenderTypeGraphTypes.SAMPLER2D, new Sampler2DValue("minecraft:textures/painting/skull_and_roses.png",
                SamplerMode.CUSTOM, SamplerFilter.NEAREST, SamplerAddress.CLAMP, false), paint.model(), "sampler");
        picture.start(SetAttributeBlock.Size.class).onTheWay(grain * 1.1f, grain * 1.5f);

        var home = own(attribute("home"), "home", "Vec3");
        var way = graph.node(SubtractNode.class);
        wire(home, "value", way, "a");
        wire(attribute("position"), "value", way, "b");
        var strays = graph.node(DistanceNode.class);
        wire(home, "value", strays, "a");
        wire(attribute("position"), "value", strays, "b");
        wire(times(way, "out", 1.6f), "out", picture.update(ApproachBlock.class).option(AttributeOption.ATTRIBUTE, "velocity").input("speed", 2.6f), "to");
        // close to their place nothing carries them off any more
        var astray = graph.node(SmoothstepNode.class).input("edge0", 0.35f).input("edge1", 1.6f);
        wire(strays, "out", astray, "x");
        wire(times(astray, "out", 6), "out", picture.update(TurbulenceBlock.class).input("frequency", 0.9f).input("octaves", 2).input("evolution", 0.3f), "strength");
        var body = graph.node(NearestEntityNode.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.OWNER, true);
        wire(body, "center", picture.update(AttractBlock.class).input("strength", -70f).input("radius", 1.4f).input("falloff", 1.2f), "center");
        picture.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).option(OutputContext.SORT, OutputContext.SORT_OFF)
                .material(texture("circle"), BlendMode.Preset.OPAQUE);
        graph.arrange();
    }
}
