package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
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
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBlocksNode;
import org.joml.Vector3f;

/** A map of the land around it as light above a table, with everyone who is there. */
final class HologramPreset extends PresetBuilder {
    private static final int AROUND = 241, RINGS = 40, BEACONS = 24, ARCS = 7, ARC_POINTS = 40;
    /** How large it is, how many blocks it shows to each side, and where its table is. */
    private static final float RADIUS = 1.7f, REACH = 28f, TABLE = GROUND + 1.15f;
    private static final String MAP = "map";
    /** Where on the map something is, and back to the cell there. */
    private static final String PLACE = """
            const float SCALE = %s;
            const float STEEP = 1.7;
            """.formatted(RADIUS / REACH);

    private final VFXSystemBuilder.Node time;

    private HologramPreset(VFXGraph graph) {
        super(graph);
        time = graph.node(EffectTimeNode.class);
    }

    static void build(VFXGraph graph) {
        var preset = new HologramPreset(graph);
        preset.map();
        preset.beacons();
        preset.arcs();
        graph.arrange();
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Node node, String name, String type) {
        return node.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, type);
    }

    private static TextureMaterial glow() {
        return new TextureMaterial(KilaTextures.SOFT_CIRCLE);
    }

    private void map() {
        var map = graph.system().named(MAP).grid(AROUND, 1, RINGS, new Vector3f(RADIUS * 2, 1, RADIUS * 2));
        var ring = expression("cell:VEC3 cells:VEC3", "spot:VEC3", """
                float turn = 6.2831853 * cell.x / (cells.x - 1.0);
                spot = vec3(cos(turn), 0.0, sin(turn)) * %s * (cell.z + 0.35) / (cells.z - 0.65);""".formatted(RADIUS)).called("In rings");
        var cell = graph.node(CellNode.class);
        wire(cell, "cell", ring, "cell");
        wire(cell, "cells", ring, "cells");
        wire(ring, "spot", own(map.start(SetAttributeBlock.Any.class), "spot", "Vec3").called("Place on the map"), "value");

        var above = expression("spot:VEC3", "place:VEC3", "place = vec3(spot.x, 0.0, spot.z) * %s + vec3(0.0, 48.0, 0.0);".formatted(REACH / RADIUS)).called("High above that place");
        wire(own(attribute("position"), "spot", "Vec3"), "value", above, "spot");
        var ray = graph.node(RaycastBlocksNode.class).input("distance", 80f);
        wire(above, "place", ray, "position");
        own(map.update(SpreadBlock.class), "tall", "Float").input("rate", 12f);
        var measure = map.update(CustomBlock.class).called("How high the land is").option(CustomBlock.SPEC, VFXSystemBuilder.spec("hit:BOOL point:VEC3", "tall:FLOAT known:FLOAT", """
                %s
                float wanted = hit ? clamp((point.y - %s) * SCALE * STEEP, -0.45, 1.6) : 0.0;
                tall = mix(tall, wanted, 1.0 - exp(-10.0 * pv_dt));
                known = mix(known, float(hit), 1.0 - exp(-3.0 * pv_dt));""".formatted(PLACE, GROUND)));
        wire(ray, "hit", measure, "hit");
        wire(ray, "point", measure, "point");

        var sheet = map.output(SurfaceOutputContext.class).material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ADDITIVE);
        look(sheet, "Body of light", "", """
                color = vec4(mix(vec3(0.0, 0.09, 0.2), vec3(0.02, 0.3, 0.42), lift) * (0.35 + wave), 1.0) * shown;""");
        var dots = map.output(QuadOutputContext.class).material(glow(), BlendMode.Preset.ADDITIVE);
        look(dots, "Points of light", "size:FLOAT particleId:INT", """
                int column = particleId %% %1$d, row = particleId / %1$d;
                bool spoke = column %% 8 == 0;
                shown *= column == %1$d - 1 || (!spoke && away < 0.25) ? 0.0 : 1.0;
                size = (spoke ? 0.017 : 0.012) * (0.6 + 0.5 * away) * (1.0 + wave);
                color = vec4(mix(vec3(0.03, 0.35, 0.75), vec3(0.45, 1.0, 1.0), lift) * (spoke ? 1.7 : 0.8) * (0.7 + 2.0 * wave), 1.0) * shown;"""
                .formatted(AROUND));
    }

    private void look(VFXSystemBuilder.Context output, String name, String more, String body) {
        var look = output.block(CustomBlock.class).called(name).option(CustomBlock.SPEC, VFXSystemBuilder.spec("time:FLOAT", "position:VEC3 color:VEC4 spot:VEC3 tall:FLOAT known:FLOAT " + more, """
                float away = length(spot.xz) / %1$s;
                position = vec3(spot.x, %2$s + tall, spot.z);
                float lift = clamp(tall * 1.6 + 0.12, 0.0, 1.0);
                // a wave runs outwards again and again, and shows the map for the first time
                float since = time * 0.45 - away;
                float wave = exp(-14.0 * fract(since * 0.4)) * step(0.0, since);
                float shown = known * smoothstep(1.0, 0.72, away) * smoothstep(0.0, 0.15, since);
                """.formatted(RADIUS, TABLE) + body));
        wire(time, "time", look, "time");
    }

    private VFXSystemBuilder.Node heightAt(VFXSystemBuilder.Node of, String cell) {
        var height = own(graph.node(GridValueNode.class).option(SystemReference.SYSTEM, MAP).option("at", "Cell"), "tall", "Float");
        wire(of, cell, height, "cell");
        return height;
    }

    private void beacons() {
        var beacons = graph.system().named("beacons").capacity(BEACONS);
        beacons.spawn(SpawnBurstBlock.class).input("count", (float) BEACONS);
        beacons.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var who = graph.node(EntityAtNode.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.OWNER, true).option(EntityOptions.RANGE, REACH);
        wire(attribute("particleId"), "value", who, "index");
        var stand = beacons.update(CustomBlock.class).called("Where they are").option(CustomBlock.SPEC, VFXSystemBuilder.spec("found:BOOL center:VEC3 extent:VEC3", "position:VEC3 there:FLOAT", """
                %s
                vec3 feet = vec3(center.x, center.y - extent.y * 0.5 - %s, center.z) * SCALE;
                position = vec3(feet.x, %s + clamp(feet.y * STEEP, -0.45, 1.6), feet.z);
                there = found && length(feet.xz) < %s ? 1.0 : 0.0;""".formatted(PLACE, GROUND, TABLE, RADIUS * 0.95f)));
        wire(who, "found", stand, "found");
        wire(who, "center", stand, "center");
        wire(who, "size", stand, "extent");
        var beam = beacons.output(QuadOutputContext.class).material(glow(), BlendMode.Preset.ADDITIVE);
        beam.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXIS);
        shine(beam, "Beam", "scale:VEC3", """
                scale = vec3(0.09, 1.0, 1.0);
                position.y += 0.22;
                size = 0.62 * (0.92 + 0.08 * beat);
                color = vec4(vec3(1.0, 0.42, 0.12) * 1.6, 1.0) * there;""");
        shine(beacons.output(QuadOutputContext.class).material(glow(), BlendMode.Preset.ADDITIVE), "Glow", "", """
                size = 0.2 + 0.05 * beat;
                color = vec4(vec3(1.0, 0.36, 0.1) * 0.7, 1.0) * there;""");
        shine(beacons.output(QuadOutputContext.class).material(glow(), BlendMode.Preset.ADDITIVE), "Point", "", """
                size = 0.05;
                color = vec4(vec3(1.0, 0.85, 0.6) * 2.5, 1.0) * there;""");
    }

    private void shine(VFXSystemBuilder.Context output, String name, String more, String body) {
        var look = output.block(CustomBlock.class).called(name).option(CustomBlock.SPEC, VFXSystemBuilder.spec("time:FLOAT", "position:VEC3 size:FLOAT color:VEC4 there:FLOAT particleId:INT " + more,
                "float beat = sin(time * 3.0 + float(particleId) * 1.7);\n" + body));
        wire(time, "time", look, "time");
    }

    private void arcs() {
        var arcs = graph.system().named("flights").capacity(ARCS * ARC_POINTS);
        arcs.spawn(SpawnBurstBlock.class).input("count", (float) (ARCS * ARC_POINTS));
        arcs.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var strip = expression("id:INT", "strip:INT", "strip = id / %d;".formatted(ARC_POINTS)).called("Which flight");
        wire(attribute("particleId"), "value", strip, "id");
        wire(strip, "strip", arcs.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "stripIndex"), "value");
        var route = expression("id:INT time:FLOAT", "from:VEC3 to:VEC3 along:FLOAT", """
                float flight = float(id / %1$d), t = time * 0.22 + flight * 0.391;
                vec4 luck = fract(sin(vec4(12.99, 78.23, 37.72, 93.98) * (flight + 1.0) + floor(t) * vec4(3.17, 5.71, 7.33, 2.91)) * 43758.545);
                float a = 6.2831853 * luck.x, b = a + 1.6 + 3.0 * luck.y;
                from = vec3(floor(a / 6.2831853 * %2$s.0), 0.0, floor((0.35 + 0.5 * luck.z) * %3$s.0));
                to = vec3(floor(fract(b / 6.2831853) * %2$s.0), 0.0, floor((0.35 + 0.5 * luck.w) * %3$s.0));
                along = fract(t) * 1.5 - float(id %% %1$d) * 0.009;""".formatted(ARC_POINTS, AROUND - 1, RINGS)).called("From where to where");
        wire(attribute("particleId"), "value", route, "id");
        wire(time, "time", route, "time");
        var fly = arcs.update(CustomBlock.class).called("Fly").option(CustomBlock.SPEC, VFXSystemBuilder.spec(
                "from:VEC3 to:VEC3 along:FLOAT start:FLOAT end:FLOAT", "position:VEC3 size:FLOAT color:VEC4 particleId:INT head:FLOAT", """
                        float t = clamp(along, 0.0, 1.0), a = 6.2831853 * from.x / %1$s.0, b = 6.2831853 * to.x / %1$s.0;
                        vec3 p = vec3(cos(a), 0.0, sin(a)) * from.z / %2$s.0 * %3$s, q = vec3(cos(b), 0.0, sin(b)) * to.z / %2$s.0 * %3$s;
                        p.y = %4$s + start;
                        q.y = %4$s + end;
                        position = mix(p, q, t) + vec3(0.0, 4.0 * t * (1.0 - t) * (0.3 + 0.3 * length(p - q)), 0.0);
                        float back = float(particleId %% %5$d) / %5$s.0;
                        float shown = step(0.001, along) * step(along, 0.999);
                        size = 0.012 * (1.0 - back) * shown;
                        color = vec4(vec3(0.35, 0.8, 1.0) * (1.0 - back) * 1.2, 1.0) * shown;
                        head = particleId %% %5$d == 0 ? shown : 0.0;""".formatted(AROUND - 1, RINGS, RADIUS, TABLE, ARC_POINTS)));
        for (var port : new String[]{"from", "to", "along"}) wire(route, port, fly, port);
        wire(heightAt(route, "from"), "value", fly, "start");
        wire(heightAt(route, "to"), "value", fly, "end");
        arcs.output(RibbonOutputContext.class).material(new TextureMaterial(KilaTextures.TRAIL), BlendMode.Preset.ADDITIVE);
        var head = arcs.output(QuadOutputContext.class).material(glow(), BlendMode.Preset.ADDITIVE);
        head.block(CustomBlock.class).called("Its light").option(CustomBlock.SPEC, VFXSystemBuilder.spec("", "size:FLOAT color:VEC4 head:FLOAT", """
                size = 0.06 * head;
                color = vec4(vec3(0.8, 0.95, 1.0) * 2.0, 1.0) * head;"""));
    }
}
