package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.FlowAlongBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShallowWaterBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EntityAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GridChangeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GridValueNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBlocksNode;
import org.joml.Vector3f;

/** A sea that comes in from -x, breaks where the blocks under it rise, runs up them and back. The object is at its level. */
final class ShorePreset extends PresetBuilder {
    private static final String SEA = "sea";
    private static final int CELLS = 208, FOAMS = 11;
    private static final float SIDE = 26f, CELL = SIDE / CELLS;
    /** Higher than any wave: what is above it does not keep the water out. */
    private static final float TOP = 1.7f;

    private final VFXSystemBuilder.Node time;

    private ShorePreset(VFXGraph graph) {
        super(graph);
        time = graph.node(EffectTimeNode.class);
    }

    static void build(VFXGraph graph) {
        var preset = new ShorePreset(graph);
        preset.sea();
        preset.spray();
        graph.arrange();
    }

    private static VFXSystemBuilder.Node code(VFXSystemBuilder.Node block, String name, String inputs, String attributes, String body) {
        return block.called(name).option(CustomBlock.SPEC, VFXSystemBuilder.spec(inputs, attributes, body));
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Node node, String name, String type) {
        return node.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, type);
    }

    private VFXSystemBuilder.Node around(String name) {
        return own(graph.node(GridChangeNode.class).option(GridChangeNode.CHANGE, GridChangeNode.AVERAGE), name, "Float");
    }

    private void sea() {
        var sea = graph.system().named(SEA).grid(CELLS, 1, CELLS, new Vector3f(SIDE, 1, SIDE));
        var above = expression("place:VEC3", "above:VEC3", "above = vec3(place.x, %s, place.z);".formatted(TOP)).called("Over the waves");
        wire(attribute("position"), "value", above, "place");
        var ray = graph.node(RaycastBlocksNode.class).input("distance", 8f);
        wire(above, "above", ray, "position");
        var ground = expression("hit:BOOL point:VEC3", "ground:FLOAT", "ground = hit ? point.y : %s;".formatted(TOP - 8)).called("How high");
        wire(ray, "hit", ground, "hit");
        wire(ray, "point", ground, "point");
        wire(ground, "ground", own(sea.update(SetAttributeBlock.Any.class), "ground", "Float").called("Ground"), "value");
        own(sea.update(FlowAlongBlock.class), "foam", "Float").called("Foam flows along");
        own(sea.update(FlowAlongBlock.class), "drift", "Vec3").called("So does its pattern");

        var inputs = new StringBuilder("time:FLOAT tide:FLOAT waves:FLOAT");
        for (int i = 0; i < 2; i++) inputs.append(" found%1$d:BOOL center%1$d:VEC3 size%1$d:VEC3 moves%1$d:VEC3".formatted(i));
        var stir = code(sea.update(CustomBlock.class), "Swell, and who wades", inputs.toString(), "position:VEC3 ground:FLOAT depth:FLOAT flux:VEC4 known:BOOL", """
                if (!known) depth = max(tide - ground, 0.0);
                known = true;
                // waves come in where it is deep, no two of them the same
                float out_ = position.x + %1$s;
                float bent = position.z * 0.16 + 0.8 * sin(position.z * 0.21 + time * 0.13);
                float swell = sin(time * 1.55 + bent) * (0.7 + 0.3 * sin(time * 0.37)) + 0.35 * sin(time * 2.6 - bent * 1.7);
                float drive = 1.0 - smoothstep(0.8, 2.6, out_);
                depth += (max(tide + swell * 0.34 * waves - ground, 0.0) - depth) * drive * (1.0 - exp(-7.0 * pv_dt));
                // what is left on the sand soaks away
                if (ground > tide && depth < 0.05) depth = max(depth - 0.015 * pv_dt, 0.0);
                bool found[2] = bool[2](found0, found1);
                vec3 center[2] = vec3[2](center0, center1), size[2] = vec3[2](size0, size1), moves[2] = vec3[2](moves0, moves1);
                for (int i = 0; i < 2; i++) {
                    vec2 legs = max(abs(position.xz - center[i].xz) - size[i].xz * 0.3, 0.0);
                    float level = ground + depth;
                    bool wades = found[i] && center[i].y - size[i].y * 0.5 < level && center[i].y + size[i].y * 0.5 > level;
                    float inside = wades ? 1.0 - smoothstep(0.0, 0.2, length(legs)) : 0.0;
                    vec2 way = clamp(moves[i].xz, vec2(-5.0), vec2(5.0)) * depth * %2$s;
                    flux = mix(flux, vec4(max(-way.x, 0.0), max(way.x, 0.0), max(-way.y, 0.0), max(way.y, 0.0)), inside * (1.0 - exp(-12.0 * pv_dt)));
                }""".formatted(SIDE / 2, CELL));
        wire(time, "time", stir, "time");
        graph.expose("tide", TypeHandles.FLOAT, 0f, stir.model(), "tide");
        graph.expose("waves", TypeHandles.FLOAT, 1f, stir.model(), "waves");
        for (int i = 0; i < 2; i++) {
            var who = graph.node(EntityAtNode.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.OWNER, true).option(EntityOptions.RANGE, 16f).input("index", i);
            wire(who, "found", stir, "found" + i);
            wire(who, "center", stir, "center" + i);
            wire(who, "size", stir, "size" + i);
            wire(who, "velocity", stir, "moves" + i);
        }
        sea.stage(8).block(ShallowWaterBlock.class).input("damping", 0.12f);

        var foam = code(sea.stage(1).block(CustomBlock.class), "Foam where it breaks", "gathers:FLOAT",
                "ground:FLOAT depth:FLOAT velocity:VEC3 foam:FLOAT breaks:FLOAT drift:VEC3 soaked:FLOAT level:FLOAT wet:FLOAT", """
                float speed = length(velocity.xz);
                // faster than a wave can go in water this deep
                float rushes = speed / sqrt(9.8 * depth + 0.15);
                breaks = (smoothstep(0.55, 1.1, rushes) + clamp(-gathers * 0.3 - 0.35, 0.0, 1.0)) * smoothstep(0.015, 0.08, depth);
                foam += breaks * (0.85 - foam) * 2.4 * pv_dt;
                foam = max(foam, 0.0) * exp(-pv_dt * mix(0.28, 0.6, smoothstep(0.2, 1.5, depth)));
                if (depth < 0.004) foam *= exp(-1.2 * pv_dt);
                drift = (drift + velocity * pv_dt) * exp(-0.25 * pv_dt);
                soaked = depth > 0.004 ? 1.0 : soaked * exp(-0.12 * pv_dt);
                wet = depth > 0.004 ? 1.0 : 0.0;
                level = (ground + depth) * wet;""");
        wire(graph.node(GridChangeNode.class).option(GridChangeNode.CHANGE, GridChangeNode.DIVERGENCE).option(AttributeOption.ATTRIBUTE, "velocity"), "value", foam, "gathers");
        // dry cells take on the level of the water next to them, for the surface to run on into the ground
        var spread = code(sea.stage(3).block(CustomBlock.class), "Level at the shore", "levels:FLOAT wets:FLOAT", "depth:FLOAT level:FLOAT wet:FLOAT", """
                if (depth <= 0.004) {
                    level = levels;
                    wet = wets;
                }""");
        wire(around("level"), "value", spread, "levels");
        wire(around("wet"), "value", spread, "wets");

        code(sea.output(SurfaceOutputContext.class).called("Wet ground").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ALPHA).block(CustomBlock.class), "Darker", "",
                "position:VEC3 color:VEC4 ground:FLOAT soaked:FLOAT", """
                        position.y = ground + 0.012;
                        color = vec4(0.12, 0.08, 0.04, soaked * 0.42);""");

        var look = code(sea.output(SurfaceOutputContext.class).called("Water").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new CustomShaderMaterial(Photon.id("water")), BlendMode.Preset.ALPHA).block(CustomBlock.class), "Ripples and light on the ground", "time:FLOAT",
                "position:VEC3 color:VEC4 ground:FLOAT depth:FLOAT level:FLOAT wet:FLOAT drift:VEC3", """
                float still = 0.0;
                vec2 nets = vec2(0.0), at = position.xz - drift.xz * 0.5;
                for (int i = 0; i < 8; i++) {
                    float turn = float(i) * 2.399, wide = 0.8 + float(i) * 0.6;
                    vec2 way = vec2(cos(turn), sin(turn));
                    vec2 bent = at + 0.35 * vec2(sin(at.y * 1.7 + time * 0.6 + turn), cos(at.x * 1.5 - time * 0.5 + turn));
                    float wave = sin(dot(bent, way) * wide * 1.9 + time * (0.9 + 0.25 * float(i)));
                    still += wave * 0.03 / (0.6 + wide);
                    if (i > 1) nets[i & 1] += wave;
                }
                vec2 lines = pow(max(1.0 - abs(nets) * 0.42, 0.0), vec2(5.0));
                float light = (lines.x + lines.y) * 0.4 * exp(-depth * 0.7);
                color = vec4(mix(vec3(0.62, 0.95, 0.88), vec3(0.06, 0.36, 0.44), 1.0 - exp(-depth * 0.75)) * (0.95 + light), 1.0);
                position.y = wet > 0.0 ? level / wet : ground;
                if (depth > 0.004) position.y += still * smoothstep(0.05, 0.8, depth);
                else position.y = min(position.y, ground - 0.05);
                // it ends where the grid does
                vec2 rim = %s - abs(position.xz);
                color.a = wet > 0.0 ? smoothstep(0.1, 1.5, min(rim.x, rim.y)) : 0.0;""".formatted(SIDE / 2));
        wire(time, "time", look, "time");

        var lace = new KilaMaterial();
        lace.main.texture.texture = KilaTextures.WHITE;
        lace.dissolve.setEnable(true);
        lace.dissolve.texture.texture = KilaTextures.NOISE_CELLS;
        lace.dissolve.texture.tiling.set(FOAMS, FOAMS);
        lace.dissolve.softness = 0.22f;
        lace.dissolve.edgeWidth.value = 0;
        lace.dissolve.progress.value = 1;
        lace.dissolve.progress.bindCustom(0, 2, -1);
        lace.dissolve.offsetU.bindCustom(0, 0, 1);
        lace.dissolve.offsetV.bindCustom(0, 1, 1);
        code(sea.output(SurfaceOutputContext.class).called("Foam").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(lace, BlendMode.Preset.ALPHA)
                .block(CustomBlock.class), "On top", "", "position:VEC3 color:VEC4 customData0:VEC4 ground:FLOAT depth:FLOAT level:FLOAT wet:FLOAT foam:FLOAT drift:VEC3", """
                        position.y = depth > 0.004 ? ground + depth + 0.02 : wet > 0.0 ? min(level / wet, ground - 0.05) : ground - 0.05;
                        customData0 = vec4(-drift.xz * %s, foam, 0.0);
                        vec2 rim = %s - abs(position.xz);
                        color = vec4(vec3(1.0), smoothstep(0.02, 0.3, foam) * 0.95 * smoothstep(0.1, 1.5, min(rim.x, rim.y)));""".formatted(FOAMS / SIDE, SIDE / 2));
    }

    /** Drops thrown up where a wave breaks. */
    private void spray() {
        var spray = graph.system().named("spray").capacity(30_000);
        spray.spawn(SpawnRateBlock.class).input("rate", 60_000f);
        var spot = expression("luck:VEC3", "spot:VEC3", "spot = vec3((luck.x - 0.5) * %1$s, 0.0, (luck.y - 0.5) * %1$s);".formatted(SIDE - 2)).called("Anywhere");
        wire(random3(), "value", spot, "luck");
        wire(spot, "spot", spray.start(SetAttributeBlock.Position.class), "value");
        var start = code(spray.start(CustomBlock.class), "If the wave breaks here", "breaks:FLOAT flow:VEC3 level:FLOAT wet:FLOAT luck:VEC3 more:VEC3",
                "position:VEC3 velocity:VEC3 lifetime:FLOAT size:FLOAT", """
                bool thrown = luck.x < (breaks - 0.35) * 0.5 && wet > 0.9;
                position.y = level / max(wet, 0.01) + 0.03;
                float hard = clamp(length(flow.xz) * 0.35, 0.3, 1.4);
                velocity = flow * mix(0.6, 1.15, luck.y) + vec3((more.x - 0.5) * 1.2, mix(0.5, 2.6, luck.z * luck.z) * hard, (more.y - 0.5) * 1.2);
                size = mix(0.015, 0.05, more.z * more.z);
                lifetime = thrown ? mix(0.4, 1.1, more.x) : 0.0;""");
        for (var value : new String[]{"breaks", "velocity", "level", "wet"}) {
            var node = graph.node(GridValueNode.class).option(SystemReference.SYSTEM, SEA);
            if (value.equals("velocity")) node.option(AttributeOption.ATTRIBUTE, value);
            else own(node, value, "Float");
            wire(spot, "spot", node, "position");
            wire(node, "value", start, value.equals("velocity") ? "flow" : value);
        }
        wire(random3(), "value", start, "luck");
        wire(random3(), "value", start, "more");
        spray.update(GravityBlock.class);
        spray.update(CollideBlocksBlock.class).input("bounce", 0.1f).input("friction", 0.6f);
        code(spray.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.SOFT_CIRCLE), BlendMode.Preset.ALPHA).block(CustomBlock.class), "White", "",
                "color:VEC4 age:FLOAT lifetime:FLOAT", "color = vec4(1.0, 1.0, 1.0, 0.85 * (1.0 - smoothstep(0.6, 1.0, age / max(lifetime, 0.01))));");
    }
}
