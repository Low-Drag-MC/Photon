package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.data.points.PointsValue;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CurlNoiseNode;
import com.lowdragmc.photon.client.vfx.graph.operator.DirectionNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.PointOfCloudNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import org.joml.Vector3f;

/** A scan that comes apart into a cloud and gathers as another one, and back. */
final class PointsPreset extends WiredPreset {
    private static final float FOREVER = 1e6f;
    private static final Parameter FROM = new Parameter("from", VFXTypes.POINTS, new PointsValue(Photon.id("points/azaleas.ply"))),
            TO = new Parameter("to", VFXTypes.POINTS, new PointsValue(Photon.id("points/old_tree.ply"))),
            POINTS = parameter("points", 204_000), HOLDS = parameter("holds", 3f), TAKES = parameter("takes", 3.2f),
            WIDE = parameter("wide", 7f), WIDE_TO = parameter("wideTo", 5f), SCATTERS = parameter("scatters", 0.7f), GRAIN = parameter("grain", 0.026f), BRIGHT = parameter("bright", 1f);

    private PointsPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        new PointsPreset(graph).points();
        graph.arrange();
    }

    private VFXSystemBuilder.Node cloud(Parameter which, Parameter wide) {
        var node = give(graph.node(PointOfCloudNode.class), "cloud", which);
        return give(node, "size", vec3(wide, wide, wide));
    }

    private void points() {
        var points = graph.system().named("points").capacity(262_144).world();
        give(points.spawn(SpawnBurstBlock.class), "count", POINTS);
        give(points.start(SetAttributeBlock.Position.class).called("Where the first one has it"), "value", out(cloud(FROM, WIDE), "position"));
        points.start(SetAttributeBlock.Lifetime.class).input("value", FOREVER);

        var clock = graph.node(EffectTimeNode.class);
        var time = mod(out(clock, "time"), times(add(HOLDS, TAKES), 2f));
        var there = saturate(over(minus(time, HOLDS), TAKES));
        var back = saturate(over(minus(time, add(times(HOLDS, 2f), TAKES)), TAKES));
        var way = minus(there, back);

        var from = cloud(FROM, WIDE);
        var to = cloud(TO, WIDE_TO);
        var late = random(0f, 1f);
        var turned = rise(add(0.26f, times(late, 0.22f)), add(0.5f, times(late, 0.22f)), way);
        var apart = minus(rise(0f, 0.3f, way), rise(add(0.62f, times(late, 0.12f)), add(0.86f, times(late, 0.14f)), way));
        points.leaves(1.6f);
        var ended = rise(0f, 1.6f, out(clock, "stopped"));
        var between = mix(out(from, "position"), out(to, "position"), turned);
        var aside = times(out(graph.node(DirectionNode.class), "direction"), times(root(random(0f, 1f)), SCATTERS));
        var stirred = times(out(give(give(graph.node(CurlNoiseNode.class).input("frequency", 0.55f).input("octaves", 2), "position", between), "time", times(out(clock, "time"), 0.3f)), "value"), times(SCATTERS, 0.22f));
        // so many to a point that it would be seen
        var grains = out(graph.node(RandomNode.class).option("type", "Vec3").input("min", new Vector3f(-0.022f)).input("max", new Vector3f(0.022f)), "value");
        var place = add(add(between, grains), times(add(aside, stirred), most(apart, times(ended, 1.6f))));
        var pull = least(over(1f, most(out(clock, "delta"), 0.0001f)), random(14f, 30f));
        give(points.update(SetAttributeBlock.Velocity.class).called("After its place, and left behind by a moving object"), "value", times(minus(place, get("position")), pull));
        var tint = mix(out(from, "color"), out(to, "color"), turned);
        give(points.update(SetAttributeBlock.Color.class), "value", times(tint, bright(BRIGHT, 1f)));
        var known = both(out(from, "found"), out(to, "found"));
        give(points.update(SetAttributeBlock.Size.class), "value", when(known, times(GRAIN, random(0.7f, 1.3f)), 0f));

        var grain = new KilaMaterial();
        grain.slotRenderState = true;
        grain.main.texture.texture = KilaTextures.WHITE;
        var dots = points.output(QuadOutputContext.class).material(grain, BlendMode.Preset.OPAQUE);
        dots.block(StretchBlock.class).input("bySpeed", 0.9f).input("most", 5f);
    }
}
