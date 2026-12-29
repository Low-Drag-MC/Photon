package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.graph.block.CameraFadeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ScreenSizeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.AgeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.DirectionNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ListItemNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastWorldNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RotateNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RotationNode;
import java.util.List;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Four sensors look around with fans of light. What a ray meets keeps a point of light, so that the dark takes shape. */
final class LidarPreset extends WiredPreset {
    private static final float REACH = 40;
    /** Points of one ray of light: where it starts, where it has lost most of it, and where it ends. */
    private static final int RAY_POINTS = 3;
    /** Rays in a twentieth of a second. */
    private static final int RAYS = 240;
    /** Where they are, at the corners of a small car, and how far each is turned from straight ahead. */
    private static final ListValue CORNERS = new ListValue(List.of(new Vector4f(-0.45f, 0.35f, 0.6f, -48), new Vector4f(0.45f, 0.35f, 0.6f, 48),
            new Vector4f(-0.45f, 0.35f, -0.6f, 220), new Vector4f(0.45f, 0.35f, -0.6f, 140)));

    private LidarPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new LidarPreset(graph);
        preset.sensors();
        preset.points();
        preset.rays();
    }

    private VFXSystemBuilder.Node sensor(Object index) {
        var sensor = graph.node(ListItemNode.class);
        list("sensors", CORNERS, sensor);
        return give(sensor, "index", index);
    }

    /** Somewhere within the fan of a sensor. */
    private Out way(VFXSystemBuilder.Node sensor, String each) {
        var turn = give(graph.node(RotationNode.class).option(RotationNode.FROM, RotationNode.AXIS), "angle", out(sensor, "number"));
        var ahead = give(graph.node(RotateNode.class), "rotation", out(turn, "rotation")).input("in", new Vector3f(0, 0.12f, 1));
        var way = graph.node(DirectionNode.class).option(DirectionNode.WITHIN, DirectionNode.SECTOR).option(Per.OPTION, each)
                .input("width", 78f).input("height", 54f);
        return out(give(way, "forward", out(ahead, "out")), "direction");
    }

    private VFXSystemBuilder.Node cast(Object from, Object way) {
        var cast = graph.node(RaycastWorldNode.class).option(EntityOptions.RANGE, REACH).input("distance", REACH);
        return give(give(cast, "position", from), "direction", way);
    }

    private void sensors() {
        var sensors = graph.system().named("sensors").capacity(4);
        sensors.spawn(SpawnBurstBlock.class).input("count", 4f);
        give(sensors.start(SetAttributeBlock.Position.class), "value", out(sensor(out(count(Per.PARTICLE, 1), "number")), "vector"));
        sensors.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        sensors.start(SetAttributeBlock.Size.class).input("value", 0.75f);
        sensors.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.2f, 0.45f, 1, 1, 1.2f));
        sensors.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        sensors.output(LightOutputContext.class).option(LightOutputContext.MOST, 4).input("range", 11f).input("intensity", 0.8f);
    }

    private void points() {
        var points = graph.system().named("points").capacity(262_144).world();
        points.spawn(SpawnRateBlock.class).input("rate", 16_000f);
        var sensor = sensor(randomIndex(Per.PARTICLE, 4));
        var met = cast(out(sensor, "vector"), way(sensor, Per.PARTICLE));
        var up = out(met, "normal");
        give(points.start(KillBlock.class), "condition", not(out(met, "hit")));
        give(points.start(SetAttributeBlock.Position.class), "value", add(out(met, "point"), times(up, 0.015f)));
        points.start(SetAttributeBlock.Lifetime.class).onTheWay(9f, 16f);
        points.start(SetAttributeBlock.Size.class).onTheWay(0.022f, 0.055f);

        var away = out(met, "away");
        var near = mix(color(light(0.75f, 0.88f, 1)), color(light(0.3f, 0.45f, 1)), random(0f, 1f));
        var far = mix(color(light(0.12f, 0.2f, 1)), color(light(0.42f, 0.2f, 1)), random(0f, 1f));
        var steep = part(up, "g");
        var level = when(compare(times(steep, steep), "greater", 0.25f), 0.55f, 1f);
        var tone = times(mix(near, far, rise(2f, 26f, add(away, random(0f, 6f)))), level);
        give(points.start(SetAttributeBlock.Color.class), "value", when(out(met, "onEntity"), color(light(1, 0.42f, 0.12f)), tone));
        // those nearby are crowded
        multiply(points.start(SetAttributeBlock.Color.class), bright(times(least(most(times(away, 0.2f), 0.12f), 1f), 2.6f), 1f));

        var dots = points.output(QuadOutputContext.class).option(OutputContext.CULL, true).material(circle(), BlendMode.Preset.ADDITIVE);
        var age = out(graph.node(AgeNode.class), "age");
        var fading = out(graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.AGE).option(EnvelopeNode.EASED, false)
                .input("rise", 0f).input("ends", 0.5f).input("fall", 0.5f), "value");
        var struck = times(fading, fading);
        var glimmer = times(sine(add(times(age, random(2f, 7f)), random(0f, 6.28f))), 0.25f);
        multiply(dots.block(SetAttributeBlock.Color.class), bright(add(add(glimmer, 0.75f), times(struck, 4f)), 1f));
        multiply(dots.block(SetAttributeBlock.Size.class), add(times(struck, 1.5f), 1f));
        overLife(dots, "alpha", 1, 0, 0.6f);
        dots.block(ScreenSizeBlock.class).option("mode", "At Least").input("pixels", 2f);
        // whoever looks on is met by the rays, too
        dots.block(CameraFadeBlock.class).input("nearGone", 0.9f).input("nearFull", 2f);
    }

    /** Lines of light from the sensors to what they see. */
    private void rays() {
        var rays = graph.system().named("rays").strips(RAYS * 6, RAY_POINTS);
        rays.spawn(SpawnPeriodicBlock.class).input("count", (float) RAYS).input("period", 0.05f);
        var sensor = sensor(randomIndex(Per.STRIP, 4));
        var from = out(sensor, "vector");
        var way = way(sensor, Per.STRIP);
        var along = out(graph.node(OnStripNode.class), "along");
        var path = give(rays.start(PathBlock.class).option(PathBlock.BY, PathBlock.CUSTOM), "share", times(along, along));
        give(give(path, "from", from), "to", add(from, times(way, least(out(cast(from, way), "away"), 26f))));
        give(rays.start(SetAttributeBlock.Lifetime.class), "value", randomPer(Per.STRIP, 0.06f, 0.18f));
        give(rays.start(SetAttributeBlock.Size.class), "value", randomPer(Per.STRIP, 0.014f, 0.028f));
        var tone = mix(color(light(0.1f, 0.32f, 1)), color(light(0.28f, 0.18f, 1)), randomPer(Per.STRIP, 0f, 1f));
        // bright at the sensor
        give(rays.start(SetAttributeBlock.Color.class), "value", mix(add(tone, color(new HDRColor(0.5f, 0.75f, 1, 0, 1.44f))), times(tone, bright(0.8f, 1f)), root(along)));
        var bands = rays.output(RibbonOutputContext.class).material(texture("laser"), BlendMode.Preset.ADDITIVE);
        overLife(bands, "alpha", 1f, 0f);
        bands.block(ScreenSizeBlock.class).option("mode", "At Least").input("pixels", 1f);
    }
}
