package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.nodes.artistic.gradient.SampleGradientNode;
import com.lowdragmc.kilagraph.rendertype.nodes.input.basic.Vec4Node;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.AnimatedGltfModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MultiMeshModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttractBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.FlockBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LimitSpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SteerClearBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NearestEntityNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Schools of fish that roam about, see rocks coming, part before them and join again, and burst apart when somebody comes. */
final class FishPreset extends WiredPreset {
    private static final int FISH = 6000, SCHOOLS = 5;
    private static final String SCHOOL = "school", FEAR = "fear";

    private FishPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        new FishPreset(graph).fish();
        graph.arrange();
    }

    /** One that swims by its custom data. */
    static MeshData swimmers(String... models) {
        var meshes = new MultiMeshModelSource();
        for (var model : models) meshes.addSource(swimmer(Photon.id("models/" + model + ".glb")), 1);
        return new MeshData(meshes);
    }

    private static AnimatedGltfModelSource swimmer(ResourceLocation model) {
        var source = new AnimatedGltfModelSource(model);
        source.setPerParticlePhase(true);
        source.setPhaseSource(AnimatedGltfModelSource.PhaseSource.Custom);
        source.setFrames(16);
        return source;
    }

    /** Where a school wants to be: each on a winding round of its own through the space it roams. */
    private Out goal(Object time) {
        var school = get(SCHOOL, "Float");
        var x = sine(add(times(time, 0.23f), times(school, 2.4f)));
        var y = sine(add(times(time, 0.31f), times(school, 1.7f)));
        var z = sine(add(times(time, 0.17f), times(school, 4.1f)));
        return times(vec3(x, y, z), new Parameter("roams", RenderTypeGraphTypes.VEC3, new Vector3f(10, 3.5f, 9)));
    }

    private Out vec4(Object x) {
        return out(give(graph.node(Vec4Node.class), "x", x), "out");
    }

    private void fish() {
        var fish = graph.system().named("fish").capacity(16384).world();
        give(fish.spawn(SpawnBurstBlock.class), "count", parameter("fish", FISH));
        give(own(fish.start(SetAttributeBlock.Any.class), SCHOOL, "Float").called("One of several schools"), "value", randomIndex(Per.PARTICLE, SCHOOLS));
        give(fish.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 2.2f), "center", goal(0f));
        fish.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.RANDOM).input("min", 1f).input("max", 3f);
        fish.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        fish.start(SetAttributeBlock.Size.class).onTheWay(0.3f, 0.52f);

        var fear = get(FEAR, "Float");
        var somebody = graph.node(NearestEntityNode.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.OWNER, true).option(EntityOptions.RANGE, 24f);
        var shy = compare(out(somebody, "distance"), "less", parameter("shyFrom", 4f));
        give(own(fish.update(ApproachBlock.class), FEAR, "Float").option(ApproachBlock.OWN_WAY_DOWN, true).called("Somebody comes near").input("speed", 12f).input("speedDown", 1.1f),
                "to", when(both(shy, out(somebody, "found")), 1f, 0f));
        give(give(fish.update(AttractBlock.class).called("Away from them").input("radius", 6f).input("falloff", 0.5f), "center", out(somebody, "center")),
                "strength", times(fear, -90f));

        var flock = fish.update(FlockBlock.class).input("radius", 0.9f).input("most", 24);
        give(flock, "separation", mix(9f, 26f, fear));
        give(flock, "alignment", mix(5f, 1f, fear));
        give(flock, "cohesion", mix(5f, 0f, fear));
        give(give(fish.update(AttractBlock.class).called("Towards where the school wants to be"), "center", goal(out(graph.node(EffectTimeNode.class), "time"))),
                "strength", mix(7f, 0f, fear));
        fish.update(TurbulenceBlock.class).input("strength", 3.2f).input("frequency", 0.16f).input("evolution", 0.15f);
        var pace = times(times(random(0.85f, 1.2f), mix(1f, 2.6f, fear)), parameter("speed", 4.2f));
        var limit = fish.update(LimitSpeedBlock.class).option(LimitSpeedBlock.KEEPS_MOVING, true).input("damping", 0.96f);
        give(limit, "limit", pace);
        give(limit, "least", times(pace, 0.6f));
        fish.update(SteerClearBlock.class).input("ahead", 3.5f).input("radius", 0.35f).input("strength", 2.2f);
        fish.update(CollideBlocksBlock.class).input("bounce", 0.2f).input("friction", 0f);

        var lasts = whileItLasts(fish, 1.5f);
        give(fish.update(SetAttributeBlock.Scale.class), "value", vec3(lasts, lasts, lasts));

        var bodies = fish.output(MeshOutputContext.class).option(MeshOutputContext.MESH_BY, MeshOutputContext.SCREEN_SIZE).option(MeshOutputContext.SIZES, new Vector4f(0.012f, 0, 0, 0))
                .option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).option(OutputContext.CULL, true).look(look -> look.setModel(swimmers("fish", "fish_far")));
        var skin = SwarmPresets.lit(0.45f);
        skin.main.texture.texture = MaterialLibrary.texture("fish");
        skin.fresnel.setEnable(true);
        skin.fresnel.color = new HDRColor(0.6f, 0.42f, 1, 1, 1);
        skin.fresnel.power = 2.5f;
        skin.fresnel.scale = 0.7f;
        bodies.material(skin, BlendMode.Preset.OPAQUE);
        give(bodies.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", get("velocity"));
        // the farther it comes the more it has swung its tail
        var swings = add(times(get("travelled"), 0.75f), add(random(0f, 1f), times(get("age"), 0.7f)));
        give(bodies.block(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "customData0").called("Where in a stroke of the tail"), "value", vec4(swings));
        // as light plays on scales: by which way they are turned, so that a turn runs through the school as a change of colour
        var sheen = dot(unit(get("velocity")), new Vector3f(0.75f, 0.35f, -0.55f));
        var colors = give(graph.node(SampleGradientNode.class), "gradient",
                new Parameter("colors", RenderTypeGraphTypes.GRADIENT, gradient(0xFFFFA97E, 0xFFFF7F9C, 0xFFD070F0, 0xFF7F58FF)));
        give(colors, "time", add(times(sheen, 0.5f), 0.5f));
        give(bodies.block(SetAttributeBlock.Color.class), "value", times(out(colors, "color"), 1.15f));
    }
}
