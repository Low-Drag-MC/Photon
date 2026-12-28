package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.AddToGridBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.FlowAlongBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KeepVolumeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SwirlBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.BlockAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.CellNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EntityAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GridValueNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ObjectNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBlocksNode;
import org.joml.Vector3f;

/** Air that goes along with whoever moves through it, and what stands, lies and floats in it. */
final class WindPreset extends PresetBuilder {
    private static final String WIND = "wind";
    private static final int WIDE = 60, HIGH = 14, BLADES = 30_000, POINTS = 4;
    private static final float CELL = 0.5f;
    /** How far the grass goes to each side. */
    private static final float FIELD = 10f;

    private final VFXSystemBuilder.Node time;

    private WindPreset(VFXGraph graph) {
        super(graph);
        time = graph.node(EffectTimeNode.class);
    }

    static void build(VFXGraph graph) {
        var preset = new WindPreset(graph);
        preset.air();
        preset.blast();
        preset.slash();
        preset.grass();
        preset.dust();
        preset.leaves();
        graph.arrange();
    }

    private static VFXSystemBuilder.Node code(VFXSystemBuilder.Node block, String name, String inputs, String attributes, String body) {
        return block.called(name).option(CustomBlock.SPEC, VFXSystemBuilder.spec(inputs, attributes, body));
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Node node, String name, String type) {
        return node.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, type);
    }

    private VFXSystemBuilder.Node windAt() {
        return graph.node(GridValueNode.class).option(SystemReference.SYSTEM, WIND);
    }

    // ---- the air -----------------------------------------------------------------------------

    private void air() {
        var air = graph.system().named(WIND).grid(WIDE, HIGH, WIDE, new Vector3f(WIDE * CELL, HIGH * CELL, WIDE * CELL)).world();
        wire(graph.node(BlockAtNode.class), "solid", own(air.update(SetAttributeBlock.Any.class), "solid", "Bool").called("Blocks in the way"), "value");
        air.update(FlowAlongBlock.class);
        air.update(SwirlBlock.class).input("strength", 3f);
        var inputs = new StringBuilder("time:FLOAT");
        for (int i = 0; i < 3; i++) inputs.append(" found%1$d:BOOL center%1$d:VEC3 size%1$d:VEC3 moves%1$d:VEC3".formatted(i));
        var stir = code(air.update(CustomBlock.class), "A breeze, and who walks", inputs.toString(), "position:VEC3 velocity:VEC3", """
                // gusts that come across the field one after the other
                float front = dot(position.xz, vec2(0.93, 0.37));
                float gust = 0.5 + 0.5 * sin(front * 0.45 - time * 1.5 + 1.3 * sin(position.z * 0.21 + time * 0.23));
                vec3 breeze = vec3(1.7, 0.0, 0.6) * (0.25 + 0.75 * gust * gust);
                velocity += (breeze - velocity) * (1.0 - exp(-0.6 * pv_dt));
                bool found[3] = bool[3](found0, found1, found2);
                vec3 center[3] = vec3[3](center0, center1, center2), size[3] = vec3[3](size0, size1, size2), moves[3] = vec3[3](moves0, moves1, moves2);
                for (int i = 0; i < 3; i++) {
                    vec3 out_ = max(abs(position - center[i]) - size[i] * 0.5, 0.0);
                    float inside = found[i] ? 1.0 - smoothstep(0.0, 0.8, length(out_)) : 0.0;
                    float fast = smoothstep(0.3, 1.5, length(moves[i]));
                    velocity = mix(velocity, moves[i] * 1.4, inside * fast * (1.0 - exp(-14.0 * pv_dt)));
                }
                float speed = length(velocity);
                if (speed > 24.0) velocity *= 24.0 / speed;""");
        wire(time, "time", stir, "time");
        for (int i = 0; i < 3; i++) {
            var who = graph.node(EntityAtNode.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.OWNER, true).option(EntityOptions.RANGE, 16f).input("index", i);
            wire(who, "found", stir, "found" + i);
            wire(who, "center", stir, "center" + i);
            wire(who, "size", stir, "size" + i);
            wire(who, "velocity", stir, "moves" + i);
        }
        code(air.update(CustomBlock.class), "A blast is soon over", "", "swell:FLOAT", "swell *= exp(-18.0 * pv_dt);");
        var keep = air.stage(20).block(KeepVolumeBlock.class).option(KeepVolumeBlock.OBSTACLES, true).option(KeepVolumeBlock.BORDERS, KeepVolumeBlock.OPEN);
        wire(own(attribute("position"), "swell", "Float"), "value", keep, "expansion");

        var arrows = air.output(QuadOutputContext.class).option(OutputContext.CULL, true).option(OutputContext.SORT, OutputContext.SORT_OFF)
                .material(new TextureMaterial(KilaTextures.SOFT_CIRCLE), BlendMode.Preset.ADDITIVE);
        arrows.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.VELOCITY);
        var show = code(arrows.block(CustomBlock.class), "Which way it goes", "shown:BOOL cell:VEC3", "color:VEC4 size:FLOAT scale:VEC3 velocity:VEC3", """
                float speed = length(velocity);
                float turn = atan(velocity.z, velocity.x) / 6.2831853;
                size = shown && int(cell.y) == %d ? 0.05 : 0.0;
                scale = vec3(1.0, 2.0 + min(speed, 9.0) * 2.4, 1.0);
                color = vec4((0.55 + 0.45 * cos(6.2831853 * (turn + vec3(0.0, 0.33, 0.67)))) * smoothstep(0.0, 5.0, speed) * 1.6, 1.0);""".formatted(HIGH / 2));
        graph.expose("showWind", TypeHandles.BOOL, false, show.model(), "shown");
        wire(graph.node(CellNode.class), "cell", show, "cell");
    }

    /** What the game asks for: air pushed away in one place, or along with a blade. */
    private VFXSystemBuilder push(String name, float lasts, String begin) {
        var push = graph.system().named(name).capacity(4096).world().on(name);
        push.inherit("position");
        push.start(SetAttributeBlock.Lifetime.class).onTheWay(lasts * 0.6f, lasts);
        var start = code(push.start(CustomBlock.class), "Which way", "luck:VEC3 right:VEC3 up:VEC3 forward:VEC3", "position:VEC3 velocity:VEC3 size:FLOAT", begin);
        wire(random3(), "value", start, "luck");
        var object = graph.node(ObjectNode.class);
        for (var way : new String[]{"right", "up", "forward"}) wire(object, way, start, way);
        code(push.update(CustomBlock.class), "Slower and slower", "", "velocity:VEC3", "velocity *= exp(-2.5 * pv_dt);");
        var leave = push.update(AddToGridBlock.class).option(SystemReference.SYSTEM, WIND).option(AddToGridBlock.MODE, AddToGridBlock.AVERAGE)
                .option(AddToGridBlock.PER_SECOND, false);
        wire(attribute("velocity"), "value", leave, "value");
        return push;
    }

    private void blast() {
        var blast = push("blast", 0.5f, """
                float turn = luck.x * 6.2831853, rise = 0.55 * luck.y;
                vec3 way = normalize(vec3(cos(turn), rise, sin(turn)));
                position += way * (0.4 + 0.8 * luck.z);
                velocity = way * mix(12.0, 19.0, luck.z);
                size = 0.0;""");
        // it takes up more and more room for a moment, or the air would only turn about in place
        var grows = expression("age:FLOAT", "swell:FLOAT", "swell = 90.0 * (1.0 - smoothstep(0.02, 0.14, age));").called("Bursts");
        wire(attribute("age"), "value", grows, "age");
        var room = own(blast.update(AddToGridBlock.class).option(SystemReference.SYSTEM, WIND), "swell", "Float").option(AddToGridBlock.MODE, AddToGridBlock.AVERAGE)
                .option(AddToGridBlock.PER_SECOND, false);
        wire(grows, "swell", room, "value");
    }

    private void slash() {
        push("slash", 0.35f, """
                float turn = radians(mix(-20.0, 200.0, luck.x)), far = mix(1.0, 2.6, sqrt(luck.y));
                vec3 way = right * cos(turn) + forward * sin(turn), along = right * -sin(turn) + forward * cos(turn);
                position += way * far + up * mix(-0.3, 0.5, luck.z);
                velocity = along * 15.0 + way * 5.0 + up * 1.5;
                size = 0.0;""");
    }

    // ---- what is in it -----------------------------------------------------------------------

    /** The ground under {@code place}, which is as the object sees it. */
    private VFXSystemBuilder.Node ground(VFXSystemBuilder.Node of, String place) {
        var ray = graph.node(RaycastBlocksNode.class).input("distance", 14f);
        wire(of, place, ray, "position");
        return ray;
    }

    private VFXSystemBuilder.Node anywhere() {
        var spot = expression("luck:VEC3", "above:VEC3", "above = vec3((luck.x - 0.5) * 2.0, 0.0, (luck.y - 0.5) * 2.0) * %s + vec3(0.0, 6.0, 0.0);".formatted(FIELD)).called("Anywhere");
        wire(random3(), "value", spot, "luck");
        return ground(spot, "above");
    }

    /** Blades of a few points each, in an even circle about the object, each bent by the air over it. */
    private void grass() {
        var grass = graph.system().named("grass").capacity(BLADES * POINTS);
        grass.spawn(SpawnBurstBlock.class).input("count", (float) (BLADES * POINTS));
        grass.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var sow = expression("id:INT", "blade:INT above:VEC3 luck:VEC4", """
                blade = id / %1$d;
                luck = fract(sin(vec4(blade) * vec4(12.9898, 78.233, 37.719, 59.133) + vec4(1.0, 2.0, 3.0, 4.0)) * 43758.5453);
                vec4 more = fract(luck * vec4(917.3, 431.7, 673.1, 839.9));
                float out_ = sqrt((float(blade) + luck.x) / %2$d.0) * %3$s, turn = float(blade) * 2.3999632 + luck.y * 0.8;
                // in tufts
                vec2 at = vec2(cos(turn), sin(turn)) * out_;
                at = mix(at, (floor(at * 2.2) + 0.5 + 0.35 * sin(floor(at * 2.2).yx * 4.7)) / 2.2, 0.45 * more.x);
                above = vec3(at.x, 6.0, at.y);""".formatted(POINTS, BLADES, FIELD)).called("Sow it");
        wire(attribute("particleId"), "value", sow, "id");
        wire(sow, "blade", grass.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "stripIndex"), "value");
        var ground = ground(sow, "above");
        var root = code(grass.start(CustomBlock.class), "Root it", "hit:BOOL point:VEC3 normal:VEC3 dice:VEC4", "root:VEC3 tall:FLOAT luck:VEC4", """
                root = point;
                luck = dice;
                float edge = 1.0 - smoothstep(0.75, 1.0, length(point.xz) / %s);
                // thick in some places, bare in others
                edge *= smoothstep(-0.55, 0.2, sin(point.x * 0.62 + 1.4 * sin(point.z * 0.43)) * sin(point.z * 0.71 + 1.1 * sin(point.x * 0.37)) + 0.35 * (dice.x - 0.5));
                tall = hit && normal.y > 0.5 && dice.w < 0.04 + edge ? mix(0.4, 1.1, dice.z * dice.z) * (0.45 + 0.55 * edge) : 0.0;""".formatted(FIELD));
        for (var port : new String[]{"hit", "point", "normal"}) wire(ground, port, root, port);
        wire(sow, "luck", root, "dice");

        var over = expression("root:VEC3 tall:FLOAT", "place:VEC3", "place = root + vec3(0.0, 0.25 + 0.5 * tall, 0.0);").called("Over it");
        wire(own(attribute("position"), "root", "Vec3"), "value", over, "root");
        wire(own(attribute("position"), "tall", "Float"), "value", over, "tall");
        var wind = windAt();
        wire(over, "place", wind, "position");
        var who = graph.node(EntityAtNode.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.OWNER, true).option(EntityOptions.RANGE, 16f);
        var bend = code(grass.update(CustomBlock.class), "Bend and spring back", "wind:VEC3 time:FLOAT found:BOOL center:VEC3 size:VEC3",
                "position:VEC3 particleId:INT root:VEC3 tall:FLOAT luck:VEC4 bend:VEC2 sway:VEC2", """
                float speed = length(wind.xz);
                vec2 push = wind.xz * 0.2 / (1.0 + 0.1 * speed);
                // trembles in it
                push += vec2(-wind.z, wind.x) * 0.045 * sin(time * (9.0 + 5.0 * luck.x) + luck.y * 6.28) / (1.0 + 0.1 * speed);
                // gives way to who stands in it
                vec2 off = root.xz - center.xz;
                float gap = length(off) - max(size.x, size.z) * 0.5;
                if (found && root.y > center.y - size.y * 0.5 - 0.6 && root.y < center.y) push += off / max(length(off), 0.01) * 1.2 * (1.0 - smoothstep(-0.1, 0.45, gap));
                sway += ((push - bend) * mix(45.0, 90.0, luck.z) - sway * 5.0) * pv_dt;
                bend += sway * pv_dt;
                vec2 whole = bend + (luck.xy - 0.5) * 0.7;
                float along = float(particleId %% %1$d) / %2$d.0, turn = min(length(whole), 1.45);
                vec2 way = whole / max(length(whole), 0.001);
                // an arc as long as the blade
                float angle = turn * along, sideways = turn > 0.01 ? (1.0 - cos(angle)) / turn : 0.0, upwards = turn > 0.01 ? sin(angle) / turn : along;
                position = root + tall * vec3(way.x * sideways, upwards, way.y * sideways);""".formatted(POINTS, POINTS - 1));
        wire(wind, "value", bend, "wind");
        wire(time, "time", bend, "time");
        for (var port : new String[]{"found", "center", "size"}) wire(who, port, bend, port);
        var blades = grass.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.OPAQUE);
        code(blades.block(CustomBlock.class), "Straw", "", "particleId:INT size:FLOAT color:VEC4 tall:FLOAT luck:VEC4 bend:VEC2", """
                float along = float(particleId %% %1$d) / %2$d.0;
                size = tall > 0.0 ? mix(0.028, 0.003, along) : 0.0;
                vec3 straw = mix(vec3(0.62, 0.43, 0.16), vec3(0.88, 0.7, 0.36), luck.x);
                // lying flat it shows more of its side to the sky
                float shine = smoothstep(0.3, 1.3, length(bend));
                color = vec4(mix(vec3(0.16, 0.11, 0.05), straw * (0.85 + 0.45 * shine), 0.15 + 0.85 * along), 1.0);""".formatted(POINTS, POINTS - 1));
    }

    /** Where the air is fast it takes along what lies on the ground. */
    private VFXSystemBuilder raised(String name, int capacity, float rate, float slowest, String begin) {
        var system = graph.system().named(name).capacity(capacity).world();
        system.spawn(SpawnRateBlock.class).input("rate", rate);
        var ground = anywhere();
        wire(ground, "point", system.start(SetAttributeBlock.Position.class), "value");
        var start = code(system.start(CustomBlock.class), "If the air is fast", "hit:BOOL wind:VEC3 luck:VEC3", "position:VEC3 velocity:VEC3 lifetime:FLOAT size:FLOAT color:VEC4 angle:VEC3", """
                position.y += 0.06;
                float speed = length(wind);
                bool lifted = hit && luck.x < smoothstep(%1$s, %1$s * 2.5, speed);
                """.formatted(slowest) + begin + "\nif (!lifted) lifetime = 0.0;");
        wire(ground, "hit", start, "hit");
        wire(random3(), "value", start, "luck");
        var low = expression("point:VEC3", "place:VEC3", "place = point + vec3(0.0, 0.35, 0.0);").called("Just over it");
        wire(ground, "point", low, "point");
        var wind = windAt();
        wire(low, "place", wind, "position");
        wire(wind, "value", start, "wind");
        return system;
    }

    private void dust() {
        var dust = raised("dust", 24_000, 9_000, 2.6f, """
                velocity = wind * 0.5 + vec3(0.0, speed * mix(0.05, 0.22, luck.y), 0.0);
                lifetime = mix(0.9, 2.4, luck.z);
                size = mix(0.25, 0.8, luck.y);
                angle = vec3(0.0, 0.0, luck.z * 360.0);
                color = vec4(mix(vec3(0.6, 0.42, 0.22), vec3(0.86, 0.68, 0.42), luck.z), 1.0);""");
        carry(dust, 4f, 0.5f);
        code(puffs(dust, BlendMode.Preset.ALPHA).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).block(CustomBlock.class), "Thin", "",
                "color:VEC4 size:FLOAT age:FLOAT lifetime:FLOAT", """
                        float life = age / max(lifetime, 0.01);
                        color.a = 0.3 * smoothstep(0.0, 0.12, life) * (1.0 - life);
                        size *= 0.7 + 1.5 * life;""");

        var grains = raised("grains", 24_000, 12_000, 2.2f, """
                velocity = wind * 0.7 + vec3(0.0, speed * mix(0.05, 0.35, luck.y * luck.y), 0.0);
                lifetime = mix(0.5, 1.6, luck.z);
                size = mix(0.015, 0.04, luck.y);
                color = vec4(mix(vec3(0.5, 0.34, 0.16), vec3(0.95, 0.8, 0.52), luck.z), 1.0);""");
        carry(grains, 6f, 3.5f);
        grains.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.OPAQUE);
    }

    private void carry(VFXSystemBuilder system, float grip, float weight) {
        var carry = code(system.update(CustomBlock.class), "Carried", "wind:VEC3", "velocity:VEC3", """
                velocity += (wind - velocity) * (1.0 - exp(-%s * pv_dt));
                velocity.y -= %s * pv_dt;""".formatted(grip, weight));
        wire(windAt(), "value", carry, "wind");
    }

    private void leaves() {
        var leaves = graph.system().named("leaves").capacity(700).world();
        leaves.spawn(SpawnBurstBlock.class).input("count", 420f);
        leaves.spawn(SpawnRateBlock.class).input("rate", 22f);
        wire(anywhere(), "point", leaves.start(SetAttributeBlock.Position.class), "value");
        leaves.start(SetAttributeBlock.Lifetime.class).onTheWay(14f, 24f);
        var start = code(leaves.start(CustomBlock.class), "One leaf", "luck:VEC3", "position:VEC3 size:FLOAT color:VEC4 orientation:VEC4", """
                position.y += 0.1;
                size = mix(0.09, 0.17, luck.x);
                color = vec4(mix(mix(vec3(0.42, 0.2, 0.06), vec3(0.75, 0.42, 0.1), luck.y), vec3(0.35, 0.36, 0.1), step(0.75, luck.z)), 1.0);
                orientation = pv_multiply(pv_axisAngle(vec3(0.0, 1.0, 0.0), luck.z * 360.0), pv_axisAngle(vec3(1.0, 0.0, 0.0), -90.0));""");
        wire(random3(), "value", start, "luck");
        var fly = code(leaves.update(CustomBlock.class), "Lifted and tumbling", "wind:VEC3 time:FLOAT collided:BOOL", "position:VEC3 velocity:VEC3 orientation:VEC4 particleId:INT", """
                float own = float(particleId) * 1.618, speed = length(wind);
                float lift = smoothstep(2.2, 6.0, speed);
                float grip = collided && lift < 0.2 ? 0.0 : 3.0;
                velocity.xz += (wind.xz - velocity.xz) * (1.0 - exp(-grip * pv_dt));
                velocity.y += (lift * (3.0 + speed * 0.9) * (0.6 + 0.4 * sin(time * 7.0 + own)) - 5.0) * pv_dt;
                velocity.y *= exp(-1.4 * pv_dt);
                float fast = length(velocity);
                // tumbles through the air, and comes to rest flat
                vec3 axis = normalize(vec3(velocity.z, 0.6 * sin(own), -velocity.x) + 0.001);
                if (fast > 0.25) orientation = normalize(pv_multiply(pv_axisAngle(axis, fast * 95.0 * pv_dt), orientation));
                if (collided && lift < 0.2) {
                    vec4 flat_ = pv_multiply(pv_axisAngle(vec3(0.0, 1.0, 0.0), own * 57.0), pv_axisAngle(vec3(1.0, 0.0, 0.0), -86.0));
                    if (dot(flat_, orientation) < 0.0) flat_ = -flat_;
                    orientation = normalize(mix(orientation, flat_, 1.0 - exp(-8.0 * pv_dt)));
                }""");
        wire(windAt(), "value", fly, "wind");
        wire(time, "time", fly, "time");
        wire(attribute("collided"), "value", fly, "collided");
        leaves.update(CollideBlocksBlock.class).input("bounce", 0.05f).input("friction", 0.5f);

        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = 0.5f;
        material.shading.wrap = 0.6f;
        var shapes = leaves.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).look(look -> {
            look.setModel(new MeshData(new ObjModelSource(Photon.id("models/petal.obj"))));
            var slot = new MaterialSetting(material);
            slot.setBlend(BlendMode.Preset.OPAQUE.create());
            slot.setDepthMask(true);
            slot.setCull(false);
            look.getMaterials().clear();
            look.getMaterials().add(slot);
        });
        code(shapes.block(CustomBlock.class), "Comes and goes", "", "size:FLOAT age:FLOAT lifetime:FLOAT", "size *= smoothstep(0.0, 0.4, age) * (1.0 - smoothstep(lifetime - 0.6, lifetime, age));");
    }
}
