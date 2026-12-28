package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideParticlesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;

/** Pebbles that push each other about and find together to circles, rosettes and the lines of a sounding plate. */
final class StonesPreset extends PresetBuilder {
    private static final int STONES = 15_000;
    /** How far the field goes from the middle. */
    private static final float HALF = 7f;

    private StonesPreset(VFXGraph graph) {
        super(graph);
    }

    static void patterns(VFXGraph graph) {
        new StonesPreset(graph).build();
    }

    private void build() {
        var stones = graph.system().named("stones").capacity(STONES);
        stones.spawn(SpawnBurstBlock.class).input("count", (float) STONES);
        var lay = expression("luck:VEC3 more:VEC3", "at:VEC3 size:FLOAT tone:VEC4 turn:VEC4", """
                at = vec3((luck.x * 2.0 - 1.0) * %1$s, 0.0, (luck.y * 2.0 - 1.0) * %1$s);
                size = mix(0.05, 0.12, luck.z * luck.z * luck.z);
                at.y = %2$s + size * 0.45;
                turn = normalize(vec4(luck - 0.5, more.z - 0.5));
                vec3 sand = mix(vec3(0.36, 0.25, 0.14), vec3(0.72, 0.58, 0.38), more.x);
                tone = vec4(more.y < 0.3 ? vec3(0.32, 0.3, 0.28) * (0.5 + more.x) : sand, 1.0);""".formatted(HALF, GROUND)).called("Strewn about");
        wire(random3(), "value", lay, "luck");
        wire(random3(), "value", lay, "more");
        wire(lay, "at", stones.start(SetAttributeBlock.Position.class), "value");
        wire(lay, "size", stones.start(SetAttributeBlock.Size.class), "value");
        wire(lay, "tone", stones.start(SetAttributeBlock.Color.class), "value");
        wire(lay, "turn", stones.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "orientation"), "value");
        stones.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);

        var drive = stones.update(CustomBlock.class).called("To the nearest line").option(CustomBlock.SPEC, VFXSystemBuilder.spec(
                "time:FLOAT luck:VEC3", "position:VEC3 velocity:VEC3 size:FLOAT", """
                        const float EACH = 9.0;
                        float now = mod(time, EACH), slope = 0.02;
                        int which = int(time / EACH) %% 4;
                        // the pattern is where this is zero: here, a little further along x, and along z
                        vec3 field;
                        for (int i = 0; i < 3; i++) {
                            vec2 p = position.xz + (i == 1 ? vec2(slope, 0.0) : i == 2 ? vec2(0.0, slope) : vec2(0.0));
                            float r = length(p);
                            if (which == 0) {
                                field[i] = sin(r * 5.2);
                            } else if (which == 2) {
                                vec2 q = p * 0.4488;
                                field[i] = sin(4.6 * (cos(1.0 * q.x) * cos(3.0 * q.y) - cos(3.0 * q.x) * cos(1.0 * q.y)));
                            } else {
                                float waves = 0.0;
                                float ways = which == 1 ? 6.0 : 5.0;
                                for (float k = 0.0; k < ways; k++) {
                                    float turn = 6.2831853 * k / ways;
                                    waves += cos(dot(p, vec2(cos(turn), sin(turn))) * 1.9);
                                }
                                field[i] = sin(waves * (which == 1 ? 2.1 : 2.6) + 0.6);
                            }
                        }
                        vec2 up = (field.yz - field.x) / slope;
                        vec2 way = -field.x * up / max(dot(up, up), 0.05);
                        float far = length(way);
                        // they are shaken loose first, and find their places after that
                        float shaken = 1.0 - smoothstep(0.7, 1.3, now), eager = smoothstep(0.9, 2.6, now);
                        vec2 wanted = way / max(far, 1e-4) * min(far * 3.0, 1.5) * eager;
                        bool rests = position.y <= %1$s + size * 0.5;
                        if (rests) {
                            velocity.xz = mix(velocity.xz, wanted, 1.0 - exp(-pv_dt * mix(1.5, 9.0, eager)));
                            if (luck.x < shaken * pv_dt * 9.0) velocity += vec3(luck.y * 2.0 - 1.0, 0.9 + luck.z, fract(luck.y * 61.0) * 2.0 - 1.0) * vec3(1.6, 1.1, 1.6);
                        }
                        velocity.y -= 9.0 * pv_dt;""".formatted(GROUND)));
        wire(graph.node(EffectTimeNode.class), "time", drive, "time");
        wire(random3().option(RandomNode.CHANGES, RandomNode.EVERY_STEP), "value", drive, "luck");

        var solve = stones.stage(3);
        solve.block(CollideParticlesBlock.class).input("bounce", 0.05f).input("strength", 0.8f).input("most", 24);
        solve.block(CustomBlock.class).called("The ground").option(CustomBlock.SPEC, VFXSystemBuilder.spec("unused:FLOAT",
                "position:VEC3 velocity:VEC3 size:FLOAT", """
                        float low = %s + size * 0.45;
                        if (position.y < low) {
                            position.y = low;
                            velocity.y = max(velocity.y, 0.0);
                        }""".formatted(GROUND)));
        stones.stage(1).block(CustomBlock.class).called("Roll").option(CustomBlock.SPEC, VFXSystemBuilder.spec("unused:FLOAT",
                "orientation:VEC4 velocity:VEC3 size:FLOAT", """
                        vec2 way = velocity.xz;
                        float speed = length(way);
                        if (speed > 0.02) orientation = normalize(pv_multiply(pv_axisAngle(vec3(way.y, 0.0, -way.x) / speed, degrees(speed * pv_dt / (0.5 * size))), orientation));"""));

        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = 0.22f;
        material.shading.wrap = 0.1f;
        stones.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(material, BlendMode.Preset.OPAQUE)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/pebble.obj")))));
        graph.arrange();
    }
}
