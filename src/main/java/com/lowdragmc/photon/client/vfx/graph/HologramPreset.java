package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpreadBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CellNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EntityAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GridValueNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBlocksNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RotateNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RotationNode;
import org.joml.Vector3f;

/** A map of the land around it as light above a table, with everyone who is there. */
final class HologramPreset extends WiredPreset {
    private static final String MAP = "map";
    /** How large the map is, and the land it shows. */
    private static final float RADIUS = 1.7f, REACH = 28;
    /** Where the map lies, and how much steeper than the land it is. */
    private static final float TABLE = GROUND + 1.15f, STEEP = 1.7f, SCALE = RADIUS / REACH;
    /** Its cells are rings about the middle: the first and the last of each are in one place. */
    private static final int AROUND = 241, RINGS = 40;
    private static final int BEACONS = 24;
    private static final int FLIGHTS = 7, FLIGHT_POINTS = 40;

    private HologramPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new HologramPreset(graph);
        preset.map();
        preset.beacons();
        preset.flights();
        graph.arrange();
    }

    private static TextureMaterial glow() {
        return new TextureMaterial(KilaTextures.SOFT_CIRCLE);
    }

    private Out time() {
        return out(graph.node(EffectTimeNode.class), "time");
    }

    /** So far from the middle, so much of a turn around it. */
    private Out around(Object turn, Object away) {
        var rotation = give(graph.node(RotationNode.class).option(RotationNode.FROM, RotationNode.AXIS), "angle", times(turn, -360f));
        return out(give(give(graph.node(RotateNode.class), "rotation", out(rotation, "rotation")), "in", vec3(away, 0f, 0f)), "out");
    }

    /** How high something is on the map that is so high above the ground. */
    private Out height(Object above) {
        return least(most(times(above, SCALE * STEEP), -0.45f), 1.6f);
    }

    private void map() {
        var map = graph.system().named(MAP).grid(AROUND, 1, RINGS, new Vector3f(RADIUS * 2, 1, RADIUS * 2));
        var cell = out(graph.node(CellNode.class), "cell");
        give(own(map.start(SetAttributeBlock.Any.class), "spot", "Vec3").called("Place on the map"), "value",
                around(over(part(cell, "r"), AROUND - 1f), times(add(part(cell, "b"), 0.35f), RADIUS / (RINGS - 0.65f))));

        own(map.update(SpreadBlock.class), "tall", "Float").input("rate", 12f);
        var ray = graph.node(RaycastBlocksNode.class).input("distance", 80f);
        give(ray, "position", add(times(get("spot", "Vec3"), 1 / SCALE), new Vector3f(0, 48, 0)));
        // kept, for the ray not to be cast twice
        give(own(map.update(SetAttributeBlock.Any.class), "land", "Vec2").called("How high the land is, and whether there is any"), "value",
                vec2(when(out(ray, "hit"), height(minus(part(out(ray, "point"), "g"), GROUND)), 0f), when(out(ray, "hit"), 1f, 0f)));
        give(own(map.update(ApproachBlock.class), "tall", "Float").input("speed", 10f), "to", part(get("land", "Vec2"), "r"));
        give(own(map.update(ApproachBlock.class), "known", "Float").input("speed", 3f), "to", part(get("land", "Vec2"), "g"));

        var sheet = map.output(SurfaceOutputContext.class).material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ADDITIVE);
        var seen = new Seen();
        give(sheet.block(SetAttributeBlock.Position.class), "value", seen.place);
        give(sheet.block(SetAttributeBlock.Color.class), "value", mix(color(light(0, 0.09f, 0.2f)), color(light(0.02f, 0.3f, 0.42f)), seen.lift));
        multiply(sheet.block(SetAttributeBlock.Color.class), bright(times(add(seen.wave, 0.35f), seen.shown), seen.shown));

        var dots = map.output(QuadOutputContext.class).material(glow(), BlendMode.Preset.ADDITIVE);
        var column = out(count(Per.PARTICLE, AROUND), "place");
        var spoke = compare(mod(column, 8f), "less", 0.5f);
        var there = both(compare(column, "less", AROUND - 1.5f), either(spoke, compare(seen.away, "greater", 0.25f)));
        give(dots.block(SetAttributeBlock.Position.class), "value", seen.place);
        give(dots.block(SetAttributeBlock.Size.class), "value", times(times(when(spoke, 0.017f, 0.012f), add(times(seen.away, 0.5f), 0.6f)), add(seen.wave, 1f)));
        give(dots.block(SetAttributeBlock.Color.class), "value", mix(color(light(0.03f, 0.35f, 0.75f)), color(light(0.45f, 1, 1)), seen.lift));
        var shown = when(there, seen.shown, 0f);
        multiply(dots.block(SetAttributeBlock.Color.class), bright(times(times(when(spoke, 1.7f, 0.8f), add(times(seen.wave, 2f), 0.7f)), shown), shown));
    }

    /** What the outputs of the map need to know about a cell of it. */
    private final class Seen {
        final Out away = times(length(get("spot", "Vec3")), 1 / RADIUS), tall = get("tall", "Float");
        final Out place = add(get("spot", "Vec3"), vec3(0f, add(tall, TABLE), 0f));
        final Out lift = saturate(add(times(tall, 1.6f), 0.12f));
        // a wave runs outwards again and again, and shows the map for the first time
        final Out since = minus(times(time(), 0.45f), away);
        final Out wave = when(compare(since, "greater", 0f), exp(times(fract(times(since, 0.4f)), -14f)), 0f);
        final Out shown = times(times(get("known", "Float"), minus(1f, rise(0.72f, 1f, away))), rise(0f, 0.15f, since));
    }

    private void beacons() {
        var beacons = graph.system().named("beacons").capacity(BEACONS);
        beacons.spawn(SpawnBurstBlock.class).input("count", (float) BEACONS);
        beacons.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var who = give(graph.node(EntityAtNode.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.OWNER, true).option(EntityOptions.RANGE, REACH),
                "index", out(count(Per.PARTICLE, 1), "number"));
        var center = out(who, "center");
        var feet = minus(part(center, "g"), times(part(out(who, "size"), "g"), 0.5f));
        give(beacons.update(SetAttributeBlock.Position.class), "value",
                vec3(times(part(center, "r"), SCALE), add(height(minus(feet, GROUND)), TABLE), times(part(center, "b"), SCALE)));
        var away = length(times(center, vec3(1f, 0f, 1f)));
        give(own(beacons.update(SetAttributeBlock.Any.class), "there", "Float"), "value",
                when(both(out(who, "found"), compare(away, "less", REACH * 0.95f)), 1f, 0f));

        var beat = sine(add(times(time(), 3f), times(out(count(Per.PARTICLE, 1), "number"), 1.7f)));
        var beam = beacons.output(QuadOutputContext.class).material(glow(), BlendMode.Preset.ADDITIVE);
        beam.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXIS);
        beam.block(SetAttributeBlock.Scale.class).input("value", new Vector3f(0.09f, 1, 1));
        beam.block(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).input("value", new Vector3f(0, 0.22f, 0));
        shine(beam, add(times(beat, 0.05f), 0.57f), light(1.6f, 0.67f, 0.19f));
        shine(beacons.output(QuadOutputContext.class).material(glow(), BlendMode.Preset.ADDITIVE), add(times(beat, 0.05f), 0.2f), light(0.7f, 0.25f, 0.07f));
        shine(beacons.output(QuadOutputContext.class).material(glow(), BlendMode.Preset.ADDITIVE), 0.05f, light(2.5f, 2.1f, 1.5f));
    }

    private void shine(VFXSystemBuilder.Context output, Object size, HDRColor color) {
        give(output.block(SetAttributeBlock.Size.class), "value", size);
        output.block(SetAttributeBlock.Color.class).input("value", color);
        multiply(output.block(SetAttributeBlock.Color.class), get("there", "Float"));
    }

    private void flights() {
        var flights = graph.system().named("flights").strips(FLIGHTS, FLIGHT_POINTS);
        flights.spawn(SpawnBurstBlock.class).input("count", (float) FLIGHTS);
        flights.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var flight = out(graph.node(OnStripNode.class), "strip");
        var clock = add(times(time(), 0.22f), times(flight, 0.391f));
        // each trip is another one
        var trip = add(times(floor(clock), (float) FLIGHTS), flight);
        var turn = luck(trip, 0, 1);
        var from = place(turn, luck(trip, 0.35f, 0.85f));
        var to = place(add(turn, luck(trip, 0.25f, 0.73f)), luck(trip, 0.35f, 0.85f));
        var head = times(fract(clock), 1.5f);
        var path = flights.update(PathBlock.class).option(PathBlock.BOW, PathBlock.ARC).input("up", new Vector3f(0, 1, 0));
        give(give(give(path, "from", from), "to", to), "height", add(times(distance(from, to), 0.3f), 0.3f));
        give(give(path, "start", head), "end", minus(head, 0.35f));
        var first = compare(out(graph.node(OnStripNode.class), "along"), "equal", 0f);
        give(own(flights.update(SetAttributeBlock.Any.class), "head", "Float"), "value", when(both(first, compare(head, "less", 1f)), 1f, 0f));

        var trail = flights.output(RibbonOutputContext.class).material(new TextureMaterial(KilaTextures.TRAIL), BlendMode.Preset.ADDITIVE);
        trail.block(SetAttributeBlock.Size.class).input("value", 0.012f);
        trail.block(SetAttributeBlock.Color.class).input("value", light(0.42f, 0.96f, 1.2f));
        overLife(trail, "size", 1, 0).option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.ALONG_STRIP);
        overLife(trail, "alpha", 1, 0).option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.ALONG_STRIP);
        var light = flights.output(QuadOutputContext.class).material(glow(), BlendMode.Preset.ADDITIVE);
        give(light.block(SetAttributeBlock.Size.class), "value", times(get("head", "Float"), 0.06f));
        light.block(SetAttributeBlock.Color.class).input("value", light(1.6f, 1.9f, 2));
    }

    private Out luck(Out number, float from, float to) {
        return out(give(graph.node(RandomNode.class).option(Per.OPTION, Per.NUMBER).input("min", from).input("max", to), "number", number), "value");
    }

    /** On the map, so much of a turn around it and so much of the way to its edge. */
    private Out place(Out turn, Out away) {
        var height = own(graph.node(GridValueNode.class).option(SystemReference.SYSTEM, MAP).option("at", "Cell"), "tall", "Float");
        give(height, "cell", vec3(floor(times(fract(turn), AROUND - 1f)), 0f, floor(times(away, (float) RINGS))));
        return add(around(turn, times(away, RADIUS)), vec3(0f, add(out(height, "value"), TABLE), 0f));
    }
}
