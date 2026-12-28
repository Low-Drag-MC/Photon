package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.Sampler2DValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.SamplerAddress;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.SamplerFilter;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.SamplerMode;
import com.lowdragmc.kilagraph.rendertype.nodes.texture.SamplerTexture2DNode;
import com.lowdragmc.kilagraph.rendertype.nodes.texture.TextureNode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.AddToGridBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpreadBlock;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GridValueNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import org.joml.Vector3f;

/** Slime mould that creeps over a sheet of paper after its own scent, thicker where a picture is dark. */
final class MyceliumPreset extends PresetBuilder {
    private static final int CELLS = 448, CREEPERS = 110_000;
    private static final float SIDE = 6f, CELL = SIDE / CELLS, GROWS = 5f;
    private static final String PAPER = "paper";

    private MyceliumPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new MyceliumPreset(graph);
        preset.paper();
        preset.creepers();
        graph.arrange();
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Node node, String name) {
        return node.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, "Float");
    }

    private void paper() {
        var paper = graph.system().named(PAPER).grid(CELLS, CELLS, 1, new Vector3f(SIDE, SIDE, 1));
        var where = expression("position:VEC3", "uv:VEC2", "uv = vec2(position.x, -position.y) / %s + 0.5;".formatted(SIDE)).called("Place in the picture");
        wire(attribute("position"), "value", where, "position");
        var picture = graph.node(TextureNode.class).option("texture",
                new Sampler2DValue("minecraft:textures/painting/burning_skull.png", SamplerMode.CUSTOM, SamplerFilter.LINEAR, SamplerAddress.CLAMP, false));
        var look = graph.node(SamplerTexture2DNode.class);
        wire(picture, "sampler", look, "sampler");
        wire(where, "uv", look, "uv");
        var dark = expression("seen:VEC4", "dark:FLOAT", "dark = 1.0 - smoothstep(0.12, 0.72, dot(seen.rgb, vec3(0.3, 0.59, 0.11)));").called("How dark it is");
        wire(look, "color", dark, "seen");
        wire(dark, "dark", own(paper.start(SetAttributeBlock.Any.class), "dark").called("The picture"), "value");

        own(paper.update(SpreadBlock.class), "trail").input("rate", 4f);
        paper.update(CustomBlock.class).called("Fade and grow").option(CustomBlock.SPEC, VFXSystemBuilder.spec("", "trail:FLOAT dark:FLOAT grown:FLOAT scent:FLOAT", """
                trail *= exp(-4.0 * pv_dt);
                // thin threads where the picture is light, all of it where it is dark
                float enough = mix(2.6, 0.3, dark);
                float wanted = smoothstep(enough, enough * 1.7, trail);
                grown = mix(grown, wanted, 1.0 - exp(-(wanted > grown ? 5.0 : mix(1.5, 0.03, dark)) * pv_dt));
                // what is overgrown has nothing left to offer, so it moves on
                scent = min(trail, 0.6) + mix(0.14, 0.7, dark) * (1.0 - grown);"""));

        var output = paper.output(SurfaceOutputContext.class).material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ALPHA);
        output.block(CustomBlock.class).called("Ink on paper").option(CustomBlock.SPEC, VFXSystemBuilder.spec("", "position:VEC3 color:VEC4 grown:FLOAT trail:FLOAT", """
                vec2 at = position.xy / %s;
                float fibre = sin(at.x * 213.0 + sin(at.y * 37.0) * 3.0) * sin(at.y * 271.0 + sin(at.x * 41.0) * 3.0);
                vec3 paper = vec3(0.78, 0.76, 0.6) * (1.0 - 1.1 * dot(at, at)) * (1.0 + 0.025 * fibre);
                vec3 ink = mix(vec3(0.12, 0.055, 0.04), vec3(0.035, 0.02, 0.025), clamp(trail * 0.5, 0.0, 1.0));
                color = vec4(mix(paper, ink, grown), 1.0);""".formatted(SIDE)));
    }

    private void creepers() {
        var creepers = graph.system().named("creepers").capacity(CREEPERS);
        creepers.spawn(SpawnRateBlock.class).input("rate", CREEPERS / GROWS);
        creepers.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var begin = creepers.start(CustomBlock.class).called("Along a crack").option(CustomBlock.SPEC, VFXSystemBuilder.spec("luck:VEC3 time:FLOAT", "position:VEC3 heading:FLOAT", """
                // the crack runs down from the top while they are born
                float along = min(luck.x, 1.0) * clamp(time / 2.5, 0.0, 1.0);
                position = vec3(-0.9 + along * 1.7 + 0.12 * sin(along * 17.0) + 0.05 * sin(along * 41.0) + (luck.y - 0.5) * 0.05, %1$s - along * %2$s, 0.0);
                heading = luck.z * 6.2832;""".formatted(SIDE * 0.49f, SIDE * 0.98f)));
        wire(random3(), "value", begin, "luck");
        wire(graph.node(EffectTimeNode.class), "time", begin, "time");

        var ways = expression("position:VEC3 heading:FLOAT", "ahead:VEC3 left:VEC3 right:VEC3", """
                float far = %s, wide = 0.5;
                ahead = position + far * vec3(cos(heading), sin(heading), 0.0);
                left = position + far * vec3(cos(heading + wide), sin(heading + wide), 0.0);
                right = position + far * vec3(cos(heading - wide), sin(heading - wide), 0.0);""".formatted(CELL * 6)).called("Where it feels");
        wire(attribute("position"), "value", ways, "position");
        wire(own(attribute("position"), "heading"), "value", ways, "heading");
        var creep = creepers.update(CustomBlock.class).called("Follow the scent").option(CustomBlock.SPEC, VFXSystemBuilder.spec(
                "ahead:FLOAT left:FLOAT right:FLOAT luck:FLOAT", "position:VEC3 heading:FLOAT", """
                        float turn = 12.0 * pv_dt;
                        if (ahead < left && ahead < right) heading += (luck < 0.5 ? 1.55 : -1.55) * sqrt(pv_dt);
                        else if (left > right && left > ahead) heading += turn;
                        else if (right > left && right > ahead) heading -= turn;
                        heading += (luck - 0.5) * 1.2 * sqrt(pv_dt);
                        position.xy += vec2(cos(heading), sin(heading)) * 0.6 * pv_dt;
                        vec2 over = abs(position.xy) - %s;
                        if (max(over.x, over.y) > 0.0) {
                            position.xy = clamp(position.xy, -%1$s, %1$s);
                            heading = atan(-position.y, -position.x) + (luck - 0.5) * 2.0;
                        }""".formatted(SIDE * 0.495f)));
        for (var way : new String[]{"ahead", "left", "right"}) {
            var felt = own(graph.node(GridValueNode.class).option(SystemReference.SYSTEM, PAPER).option(GridChoices.FILTER, GridChoices.NEAREST), "scent");
            wire(ways, way, felt, "position");
            wire(felt, "value", creep, way);
        }
        wire(graph.node(RandomNode.class).option(RandomNode.CHANGES, RandomNode.EVERY_STEP), "value", creep, "luck");
        own(creepers.update(AddToGridBlock.class).option(SystemReference.SYSTEM, PAPER).option(GridChoices.FILTER, GridChoices.NEAREST), "trail").input("value", 3.5f);
    }
}
