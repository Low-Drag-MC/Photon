package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideParticlesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FlowAlongBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KeepVolumeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SwirlBlock;
import com.lowdragmc.photon.client.vfx.graph.block.WavesBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.BlockAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GridChangeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GridValueNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NearestEntityNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import org.joml.Vector3f;

/** A shallow pool. Whoever wades through it, and a ball that rolls about in it, drags the water and the stones on it along. */
final class PondPreset extends PresetBuilder {
    private static final int CELLS = 192, STONES = 260;
    private static final float SIDE = 12f, LEVEL = GROUND + 0.42f, BALL = 0.8f;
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
        wire(graph.node(BlockAtNode.class), "solid", own(water.update(SetAttributeBlock.Any.class), "solid", "Bool").called("Blocks in the water"), "value");
        water.update(FlowAlongBlock.class);
        water.update(DragBlock.class).input("drag", 0.35f);
        water.update(SwirlBlock.class).input("strength", 2.5f);

        var stir = water.update(CustomBlock.class).called("Stir it").option(CustomBlock.SPEC, VFXSystemBuilder.spec(
                "found:BOOL center:VEC3 size:VEC3 moves:VEC3 ball:VEC3 rolls:VEC3", "position:VEC3 velocity:VEC3 height:FLOAT rise:FLOAT", """
                        vec2 at = position.xz;
                        // how far into each of the two this cell is, and how it goes along with it
                        vec2 legs = max(abs(at - center.xz) - size.xz * 0.3, 0.0);
                        bool wades = found && center.y - size.y * 0.5 < %1$s && center.y + size.y * 0.5 > %1$s;
                        float body = wades ? 1.0 - smoothstep(0.0, 0.18, length(legs)) : 0.0;
                        float round = 1.0 - smoothstep(%2$s, %2$s + 0.2, length(at - ball.xz));
                        for (int i = 0; i < 2; i++) {
                            float inside = i == 0 ? body : round;
                            vec2 way = i == 0 ? moves.xz : rolls.xz, from = i == 0 ? center.xz : ball.xz;
                            float speed = min(length(way), 6.0);
                            velocity.xz = mix(velocity.xz, way, inside * (1.0 - exp(-14.0 * pv_dt)));
                            // piled up in front of it and missing behind
                            float ahead = speed > 0.05 ? dot(at - from, way) / speed : 0.0;
                            rise += inside * ahead * speed * 26.0 * pv_dt;
                        }
                        height *= exp(-0.4 * pv_dt);""".formatted(LEVEL, BALL * 0.42f)));
        var who = graph.node(NearestEntityNode.class).option("who", "Living").option("owner", true);
        wire(who, "found", stir, "found");
        wire(who, "center", stir, "center");
        wire(who, "size", stir, "size");
        wire(who, "velocity", stir, "moves");
        wire(ofBall("position"), "value", stir, "ball");
        wire(ofBall("velocity"), "value", stir, "rolls");
        water.update(WavesBlock.class).input("speed", 1.5f).input("damping", 0.35f);
        water.stage(24).block(KeepVolumeBlock.class).option(KeepVolumeBlock.OBSTACLES, true);

        var output = water.output(SurfaceOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new CustomShaderMaterial(Photon.id("water")), BlendMode.Preset.ALPHA);
        var look = output.block(CustomBlock.class).called("Ripples and light on the ground").option(CustomBlock.SPEC, VFXSystemBuilder.spec(
                "time:FLOAT around:FLOAT", "position:VEC3 color:VEC4 height:FLOAT velocity:VEC3", """
                        const float CELL = %s;
                        // ripples that are always there, carried by the flow a little
                        vec2 at = position.xz;
                        float still = 0.0;
                        vec2 nets = vec2(0.0);
                        for (int i = 0; i < 6; i++) {
                            float turn = float(i) * 2.399, wide = 1.5 + float(i) * 0.75;
                            vec2 way = vec2(cos(turn), sin(turn));
                            vec2 bent = at + 0.3 * vec2(sin(at.y * 1.9 + time * 0.6 + turn), cos(at.x * 1.7 - time * 0.5 + turn));
                            float wave = sin(dot(bent, way) * wide * 1.9 + time * (0.9 + 0.2 * float(i)));
                            still += wave * 0.012 / wide;
                            nets[i & 1] += wave;
                        }
                        // it gathers light in a net of lines, and brightens or darkens the ground where it bulges or is hollow
                        vec2 lines = pow(max(1.0 - abs(nets) * 0.42, 0.0), vec2(5.0));
                        float curved = (height - around) * 4.0 / (CELL * CELL);
                        float light = (lines.x + lines.y) * 0.45 + clamp(curved * 0.06, -0.5, 1.6);
                        color = vec4(mix(vec3(0.5, 0.9, 0.85), vec3(0.9, 1.0, 0.95), clamp(light, 0.0, 1.0)) * (0.95 + light), 1.0);
                        position.y = %s + height + still;""".formatted(SIDE / CELLS, LEVEL)));
        wire(graph.node(EffectTimeNode.class), "time", look, "time");
        wire(own(graph.node(GridChangeNode.class).option(GridChangeNode.CHANGE, GridChangeNode.AVERAGE), "height", "Float"), "value", look, "around");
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
        ball.start(SetAttributeBlock.Position.class).input("value", new Vector3f(3.2f, LEVEL, 0));
        var roll = ball.update(CustomBlock.class).called("Around the pool").option(CustomBlock.SPEC, VFXSystemBuilder.spec(
                "time:FLOAT", "position:VEC3 velocity:VEC3 orientation:VEC4", """
                        float turn = time * 0.55;
                        vec3 wanted = vec3(cos(turn) * 3.4 + sin(turn * 2.3) * 0.9, %s, sin(turn * 1.4) * 3.6);
                        velocity = (wanted - position) / max(pv_dt, 1e-3);
                        float speed = length(velocity);
                        if (speed > 6.0) velocity *= 6.0 / speed;
                        vec2 way = velocity.xz;
                        speed = length(way);
                        if (speed > 0.02) orientation = normalize(pv_multiply(pv_axisAngle(vec3(way.y, 0.0, -way.x) / speed, degrees(speed * pv_dt / %s)), orientation));"""
                        .formatted(LEVEL, BALL / 2)));
        wire(graph.node(EffectTimeNode.class), "time", roll, "time");
        ball.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(lit(0.45f), BlendMode.Preset.OPAQUE)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/sphere.obj")))));
    }

    private void stones() {
        var stones = graph.system().named("stones").capacity(STONES);
        stones.spawn(SpawnBurstBlock.class).input("count", (float) STONES);
        stones.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var lay = expression("luck:VEC3 more:VEC3", "at:VEC3 size:FLOAT tone:VEC4 turn:VEC4", """
                at = vec3((luck.x - 0.5) * 9.0, %s, (luck.y - 0.5) * 9.0);
                size = mix(0.2, 0.32, luck.z);
                turn = normalize(vec4((more.x - 0.5) * 0.3, more.y - 0.5, (more.z - 0.5) * 0.3, more.x + 0.2));
                tone = vec4(mix(vec3(0.3, 0.28, 0.26), vec3(0.46, 0.42, 0.37), more.x), 1.0);""".formatted(LEVEL)).called("Strewn about");
        wire(random3(), "value", lay, "luck");
        wire(random3(), "value", lay, "more");
        wire(lay, "at", stones.start(SetAttributeBlock.Position.class), "value");
        wire(lay, "size", stones.start(SetAttributeBlock.Size.class), "value");
        wire(lay, "tone", stones.start(SetAttributeBlock.Color.class), "value");
        wire(lay, "turn", stones.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "orientation"), "value");

        var drift = stones.update(CustomBlock.class).called("On the water").option(CustomBlock.SPEC, VFXSystemBuilder.spec(
                "flow:VEC3 swell:FLOAT ball:VEC3 particle:INT", "position:VEC3 velocity:VEC3 size:FLOAT orientation:VEC4", """
                        velocity.xz = mix(velocity.xz, flow.xz, 1.0 - exp(-3.5 * pv_dt));
                        velocity.y = 0.0;
                        position.y = mix(position.y, %1$s + swell, 1.0 - exp(-12.0 * pv_dt));
                        // out of the way of the ball, and back from the rim
                        vec2 off = position.xz - ball.xz;
                        float gap = length(off) - %2$s - size * 0.4;
                        if (gap < 0.0) {
                            position.xz -= off / max(length(off), 1e-3) * gap;
                            velocity.xz += off / max(length(off), 1e-3) * 0.4;
                        }
                        vec2 over = max(abs(position.xz) - %3$s, 0.0) * sign(position.xz);
                        velocity.xz -= over * 8.0 * pv_dt;
                        // each turns with the current in its own way
                        float speed = length(velocity.xz);
                        orientation = normalize(pv_multiply(pv_axisAngle(vec3(0.0, 1.0, 0.0), degrees(speed * pv_dt) * ((particle & 1) == 0 ? 1.3 : -0.9)), orientation));"""
                        .formatted(LEVEL, BALL / 2, SIDE / 2 - 0.4f)));
        wire(graph.node(GridValueNode.class).option(SystemReference.SYSTEM, WATER), "value", drift, "flow");
        wire(own(graph.node(GridValueNode.class).option(SystemReference.SYSTEM, WATER), "height", "Float"), "value", drift, "swell");
        wire(ofBall("position"), "value", drift, "ball");
        wire(graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "particleId"), "value", drift, "particle");
        var solve = stones.stage(3);
        solve.block(CollideParticlesBlock.class).input("bounce", 0.1f).input("strength", 0.8f).input("most", 16);
        stones.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(lit(0.3f), BlendMode.Preset.OPAQUE)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/pebble.obj")))));
    }
}
