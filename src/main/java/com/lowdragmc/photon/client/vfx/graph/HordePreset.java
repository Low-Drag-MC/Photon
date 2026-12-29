package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.nodes.input.basic.Vec4Node;
import com.lowdragmc.kilagraph.rendertype.nodes.math.vector.RotateAboutAxisNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.AnimatedEntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.AnimatedGltfModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MultiMeshModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttractBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.CrawlBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.FlockBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LimitSpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.LightAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NearestEntityNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Thousands of silverfish that pour in, run over everything, crowd around whoever is there and shun the light. */
final class HordePreset extends WiredPreset {
    private static final String NERVE = "nerve", DEAD = "dead", NOSE = "nose", BACK = "back";

    private HordePreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        new HordePreset(graph).horde();
        graph.arrange();
    }

    private static MeshData bodies() {
        var meshes = new MultiMeshModelSource();
        meshes.addSource(new AnimatedEntityModelSource(EntityType.SILVERFISH).setPhaseSource(AnimatedGltfModelSource.PhaseSource.Custom).setSpeed(1), 1);
        meshes.addSource(new ObjModelSource(Photon.id("models/silverfish_far.obj")), 1);
        return new MeshData(meshes);
    }

    private static HDRColor shade(float light) {
        return new HDRColor(light, light, light, 1, 1);
    }

    private void horde() {
        final float pours = 6;
        var horde = graph.system().named("silverfish").capacity(16384).world();
        horde.spawner().option(SpawnContext.RUNS, SpawnContext.ONCE).input(SpawnContext.DURATION, pours);
        give(horde.spawn(SpawnRateBlock.class), "rate", over(parameter("creatures", 13_000), pours));
        give(horde.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle"), "radius", parameter("comeFrom", 1.6f));
        horde.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.RANDOM).input("min", 1f).input("max", 3f);
        horde.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        horde.start(SetAttributeBlock.Size.class).onTheWay(0.5f, 0.78f);
        horde.start(SetAttributeBlock.Color.class).onTheWay(shade(0.72f), shade(1.12f));

        var time = graph.node(EffectTimeNode.class);
        var dead = get(DEAD, "Float");
        var struck = compare(distance(get("position"), new Parameter("strikeAt", RenderTypeGraphTypes.VEC3, new Vector3f())), "less", parameter("strikeReach", 0));
        give(own(horde.update(SetAttributeBlock.Any.class), DEAD, "Float").called("For how long it is dead"), "value",
                when(either(struck, compare(dead, "greater", 0f)), add(dead, out(time, "delta")), 0f));
        var lives = when(compare(dead, "greater", 0f), 0f, 1f);

        var somebody = graph.node(NearestEntityNode.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.OWNER, true).option(EntityOptions.RANGE, 32f);
        var keepsOff = parameter("keepsOff", 1.6f);
        var close = both(out(somebody, "found"), compare(out(somebody, "distance"), "less", keepsOff));
        var light = graph.node(LightAtNode.class).option(LightAtNode.SLOPE, true);
        var bright = rise(4f, 10f, out(light, "block"));
        give(own(horde.update(ApproachBlock.class), NERVE, "Float").option(ApproachBlock.OWN_WAY_DOWN, true).called("Somebody is near, or it is bright").input("speed", 14f).input("speedDown", 1.4f),
                "to", most(when(close, 1f, 0f), bright));
        var nerve = get(NERVE, "Float");

        give(give(horde.update(AttractBlock.class).called("After whoever is there"), "center", out(somebody, "center")),
                "strength", when(out(somebody, "found"), times(parameter("hunts", 5f), minus(1f, nerve)), 0f));
        give(give(give(horde.update(AttractBlock.class).called("But off their feet").input("falloff", 0.6f), "center", out(somebody, "center")),
                "radius", add(keepsOff, 0.8f)), "strength", when(out(somebody, "found"), -90f, 0f));
        give(horde.update(ForceBlock.class).called("Away from the light"), "force", times(out(light, "towardLamps"), times(parameter("shunsLight", 26f), -1f)));
        horde.update(FlockBlock.class).called("Not on top of each other").input("radius", 0.42f).input("separation", 26f).input("alignment", 1.2f).input("cohesion", 0f).input("most", 16);
        horde.update(TurbulenceBlock.class).input("strength", 9f).input("frequency", 0.35f).input("evolution", 0.4f);
        horde.update(DragBlock.class).input("drag", 1f);
        // they run, stop short, and run again; nobody stops where it is bright
        var runs = when(compare(randomPer(Per.PARTICLE, 0f, 1f, 1.1f), "less", 0.22f), rise(0f, 0.4f, nerve), 1f);
        var pace = times(times(times(random(0.7f, 1.25f), mix(1f, 1.9f, nerve)), times(runs, lives)), parameter("speed", 3.3f));
        var limit = horde.update(LimitSpeedBlock.class).option(LimitSpeedBlock.KEEPS_MOVING, true).input("damping", 0.9995f);
        give(limit, "limit", pace);
        give(limit, "least", times(pace, 0.7f));
        horde.update(CrawlBlock.class).input("radius", 0.02f).input("climbs", 5f);
        give(own(horde.update(ApproachBlock.class), NOSE, "Vec3").called("Turns its nose the way it runs").input("speed", 14f), "to",
                when(compare(length(get("velocity")), "greater", 0.15f), unit(get("velocity")), get(NOSE, "Vec3")));
        give(own(horde.update(ApproachBlock.class), BACK, "Vec3").called("And its back away from what it runs on").input("speed", 12f), "to", get("direction"));
        give(horde.update(KillBlock.class).called("Gone some time after, or when the effect has ended"), "condition",
                either(compare(dead, "greater", random(2.5f, 5f)), compare(out(time, "stopped"), "greater", random(0.1f, 2.5f))));

        var puffs = graph.system().named("puffs").capacity(4096).world();
        horde.trigger(TriggerBlock.DEATH, puffs).input("count", 3);
        puffs.inherit("position");
        puffs.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.35f, 0.25f, -0.35f), new Vector3f(0.35f, 0.9f, 0.35f));
        puffs.start(SetAttributeBlock.Lifetime.class).between(0.4f, 0.8f);
        puffs.start(SetAttributeBlock.Size.class).between(0.14f, 0.3f);
        puffs.update(DragBlock.class).input("drag", 2f);
        puffs.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(ResourceLocation.withDefaultNamespace("textures/particle/generic_5.png")), BlendMode.Preset.ALPHA)
                .block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "alpha");

        var shapes = horde.output(MeshOutputContext.class).option(MeshOutputContext.MESH_BY, MeshOutputContext.SCREEN_SIZE).option(MeshOutputContext.SIZES, new Vector4f(0.022f, 0, 0, 0))
                .option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).look(look -> look.setModel(bodies()));
        var skin = SwarmPresets.lit(0.6f);
        skin.main.texture.texture = ResourceLocation.withDefaultNamespace("textures/entity/silverfish.png");
        skin.main.texture.nearest = true;
        skin.alphaClip = 0.5f;
        shapes.material(skin, BlendMode.Preset.OPAQUE);
        var over = saturate(over(dead, 0.35f));
        var up = give(give(give(graph.node(RotateAboutAxisNode.class), "in", get(BACK, "Vec3")), "axis", get(NOSE, "Vec3")), "angle", times(over, (float) Math.PI));
        give(give(shapes.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", get(NOSE, "Vec3")), "up", out(up, "out"));
        give(shapes.block(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).called("Lies on its back, not in the floor"), "value",
                times(get(BACK, "Vec3"), times(over, times(get("size"), 0.3f))));
        give(shapes.block(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "customData0").called("Where in a wriggle"), "value",
                out(give(graph.node(Vec4Node.class), "x", add(times(over(get("travelled"), get("size")), 0.55f), random(0f, 1f))), "out"));
    }
}
