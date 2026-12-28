package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CameraFadeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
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
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBlocksNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBodiesNode;

/** Four sensors look around with fans of light. What a ray meets keeps a point of light, so that the dark takes shape. */
final class LidarPreset extends PresetBuilder {
    private static final float REACH = 40;
    /** Points of one ray of light: where it starts, where it has lost most of it, and where it ends. */
    private static final int RAY_POINTS = 3;
    /** Rays in a twentieth of a second. */
    private static final int RAYS = 240;

    /** From three random numbers to a ray of one of the sensors, which are at the corners of a small car. */
    private static final String SENSORS = """
            int corner = int(which * 3.999);
            float side = corner % 2 == 0 ? -1.0 : 1.0;
            float front = corner < 2 ? 1.0 : -1.0;
            from = vec3(side * 0.45, 0.35, front * 0.6);
            float turn = radians(front > 0.0 ? 48.0 : 40.0) * side + radians(78.0) * (luck.x - 0.5);
            float lift = radians(mix(-20.0, 34.0, luck.y));
            way = vec3(sin(turn) * cos(lift), sin(lift), front * cos(turn) * cos(lift));
            """;

    private LidarPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new LidarPreset(graph);
        preset.points();
        preset.rays();
        preset.sensors();
    }

    /** What the ray that {@code from} describes meets first, block or creature. */
    private VFXSystemBuilder.Node meets(VFXSystemBuilder.Node ray) {
        var first = expression("block:BOOL blockAway:FLOAT blockAt:VEC3 blockUp:VEC3 body:BOOL bodyAway:FLOAT bodyAt:VEC3 bodyUp:VEC3",
                "nothing:BOOL alive:FLOAT away:FLOAT at:VEC3 up:VEC3", """
                bool living = body && (!block || bodyAway < blockAway);
                nothing = !block && !body;
                alive = living ? 1.0 : 0.0;
                away = living ? bodyAway : blockAway;
                at = living ? bodyAt : blockAt;
                up = living ? bodyUp : blockUp;""").called("Whatever comes first");
        var blocks = graph.node(RaycastBlocksNode.class).input("distance", REACH);
        var bodies = graph.node(RaycastBodiesNode.Entities.class).option("range", REACH).input("distance", REACH);
        for (var cast : new VFXSystemBuilder.Node[]{blocks, bodies}) {
            var name = cast == blocks ? "block" : "body";
            wire(ray, "from", cast, "position");
            wire(ray, "way", cast, "direction");
            wire(cast, "hit", first, name);
            wire(cast, "away", first, name + "Away");
            wire(cast, "point", first, name + "At");
            wire(cast, "normal", first, name + "Up");
        }
        return first;
    }

    private void points() {
        var points = graph.system().named("points").capacity(262_144).world();
        points.spawn(SpawnRateBlock.class).input("rate", 16_000f);
        var ray = expression("which:FLOAT luck:VEC3", "from:VEC3 way:VEC3", SENSORS).called("A ray of one of the sensors");
        wire(graph.node(RandomNode.class), "value", ray, "which");
        wire(random3(), "value", ray, "luck");
        var met = meets(ray);
        wire(met, "nothing", points.start(KillBlock.class), "condition");
        var place = expression("at:VEC3 up:VEC3", "on:VEC3", "on = at + up * 0.015;").called("On the surface");
        wire(met, "at", place, "at");
        wire(met, "up", place, "up");
        wire(place, "on", points.start(SetAttributeBlock.Position.class), "value");
        points.start(SetAttributeBlock.Lifetime.class).onTheWay(9f, 16f);
        points.start(SetAttributeBlock.Size.class).onTheWay(0.022f, 0.055f);
        var tint = points.start(CustomBlock.class).called("Colour of what it met").option(CustomBlock.SPEC, VFXSystemBuilder.spec(
                "away:FLOAT up:VEC3 alive:FLOAT luck:VEC3", "color:VEC4", """
                vec3 near = mix(vec3(0.75, 0.88, 1.0), vec3(0.3, 0.45, 1.0), luck.x);
                vec3 far = mix(vec3(0.12, 0.2, 1.0), vec3(0.42, 0.2, 1.0), luck.y);
                vec3 tone = mix(near, far, smoothstep(2.0, 26.0, away + 6.0 * luck.z));
                tone *= abs(up.y) > 0.5 ? 0.55 : 1.0;
                float crowded = clamp(away / 5.0, 0.12, 1.0);
                color = vec4(mix(tone, vec3(1.0, 0.42, 0.12), alive) * 2.6 * crowded, 1.0);"""));
        wire(met, "away", tint, "away");
        wire(met, "up", tint, "up");
        wire(met, "alive", tint, "alive");
        wire(random3(), "value", tint, "luck");

        var dots = points.output(QuadOutputContext.class).option(OutputContext.CULL, true).material(circle(), BlendMode.Preset.ADDITIVE);
        var flash = dots.block(CustomBlock.class).called("Flash, then fade").option(CustomBlock.SPEC, VFXSystemBuilder.spec(
                "age:FLOAT share:FLOAT luck:VEC3", "color:VEC4 size:FLOAT", """
                float struck = exp(-age * 7.0);
                float glimmer = 0.75 + 0.25 * sin(age * (2.0 + 5.0 * luck.x) + luck.y * 6.28);
                color.rgb *= glimmer + 4.0 * struck;
                color.a *= 1.0 - smoothstep(0.6, 1.0, share);
                size *= 1.0 + 1.5 * struck;"""));
        var age = graph.node(AgeNode.class);
        wire(age, "age", flash, "age");
        wire(age, "share", flash, "share");
        wire(random3(), "value", flash, "luck");
        dots.block(ScreenSizeBlock.class).option("mode", "At Least").input("pixels", 2f);
        // whoever looks on is met by the rays, too
        dots.block(CameraFadeBlock.class).input("nearGone", 0.9f).input("nearFull", 2f);
    }

    /** Lines of light, each of three particles that work out the same ray. */
    private void rays() {
        var rays = graph.system().named("rays").capacity(RAY_POINTS * RAYS * 6);
        rays.spawn(SpawnPeriodicBlock.class).input("count", (float) RAY_POINTS * RAYS).input("period", 0.05f);
        var line = expression("id:INT", "which:FLOAT luck:VEC3 line:INT along:FLOAT", """
                line = id / %1$d;
                along = float(id %% %1$d) / %2$d.0;
                vec4 dice = fract(sin(vec4(line %% 8191) * vec4(12.9898, 78.233, 37.719, 59.133) + vec4(1.0, 2.0, 3.0, 4.0)) * 43758.5453);
                which = dice.w;
                luck = dice.xyz;""".formatted(RAY_POINTS, RAY_POINTS - 1)).called("Which ray");
        wire(attribute("particleId"), "value", line, "id");
        var ray = expression("which:FLOAT luck:VEC3", "from:VEC3 way:VEC3", SENSORS).called("A ray of one of the sensors");
        wire(line, "which", ray, "which");
        wire(line, "luck", ray, "luck");
        var met = meets(ray);
        var light = expression("from:VEC3 way:VEC3 away:FLOAT along:FLOAT luck:VEC3", "at:VEC3 life:FLOAT width:FLOAT", """
                float reached = along * along * min(away, 26.0);
                at = from + way * reached;
                life = 0.06 + 0.12 * luck.z;
                width = 0.014 + 0.014 * luck.x;""").called("Along the ray");
        wire(ray, "from", light, "from");
        wire(ray, "way", light, "way");
        wire(met, "away", light, "away");
        wire(line, "along", light, "along");
        wire(line, "luck", light, "luck");
        wire(light, "at", rays.start(SetAttributeBlock.Position.class), "value");
        wire(light, "life", rays.start(SetAttributeBlock.Lifetime.class), "value");
        wire(light, "width", rays.start(SetAttributeBlock.Size.class), "value");
        wire(line, "line", rays.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "stripIndex"), "value");
        wire(line, "along", rays.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "stripPosition"), "value");
        var tint = rays.start(CustomBlock.class).called("Bright at the sensor").option(CustomBlock.SPEC, VFXSystemBuilder.spec(
                "along:FLOAT luck:VEC3", "color:VEC4", """
                vec3 tone = mix(vec3(0.1, 0.32, 1.0), vec3(0.32, 0.16, 1.0), luck.y * luck.y);
                color = vec4(mix(mix(tone, vec3(0.5, 0.75, 1.0), 0.6) * 2.4, tone * 0.8, sqrt(along)), 1.0);"""));
        wire(line, "along", tint, "along");
        wire(line, "luck", tint, "luck");
        var bands = rays.output(RibbonOutputContext.class).option(RibbonOutputContext.CONNECT, RibbonOutputContext.BY_POSITION)
                .material(texture("laser"), BlendMode.Preset.ADDITIVE);
        overLife(bands, "alpha", 1f, 0f);
        bands.block(ScreenSizeBlock.class).option("mode", "At Least").input("pixels", 1f);
    }

    private void sensors() {
        var sensors = graph.system().named("sensors").capacity(4);
        sensors.spawn(SpawnBurstBlock.class).input("count", 4f);
        var corner = expression("id:INT", "at:VEC3", "at = vec3(id % 2 == 0 ? -0.45 : 0.45, 0.35, id < 2 ? 0.6 : -0.6);").called("At a corner");
        wire(attribute("particleId"), "value", corner, "id");
        wire(corner, "at", sensors.start(SetAttributeBlock.Position.class), "value");
        sensors.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        sensors.start(SetAttributeBlock.Size.class).input("value", 0.75f);
        sensors.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.2f, 0.45f, 1, 1, 1.2f));
        sensors.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        sensors.output(LightOutputContext.class).option(LightOutputContext.MOST, 4).input("range", 11f).input("intensity", 0.8f);
    }
}
