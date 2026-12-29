package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.Sampler2DValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.SamplerAddress;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.SamplerFilter;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.SamplerMode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.vector.DotNode;
import com.lowdragmc.kilagraph.rendertype.nodes.texture.SamplerTexture2DNode;
import com.lowdragmc.kilagraph.rendertype.nodes.texture.TextureNode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.AddToGridBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.FollowTrailBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpreadBlock;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CellNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NoiseNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import org.joml.Vector3f;

/** Slime mould that creeps over a sheet of paper after its own scent, thicker where a picture is dark. */
final class MyceliumPreset extends PresetNodes {
    private static final int CELLS = 448, CREEPERS = 110_000;
    private static final float SIDE = 6f, CELL = SIDE / CELLS, GROWS = 5f;
    private static final String PAPER = "paper", TRAIL = "trail", DARK = "dark", GROWN = "grown", SCENT = "scent";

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
        return custom(node, name, "Float");
    }

    private Value own(String name) {
        return get(name, "Float");
    }

    private void paper() {
        var paper = graph.system().named(PAPER).grid(CELLS, CELLS, 1, new Vector3f(SIDE, SIDE, 1));
        var picture = graph.node(TextureNode.class).option("texture",
                new Sampler2DValue("minecraft:textures/painting/burning_skull.png", SamplerMode.CUSTOM, SamplerFilter.LINEAR, SamplerAddress.CLAMP, false));
        var place = value(CellNode.class, "fraction");
        var seen = value(SamplerTexture2DNode.class, "color", "sampler", new Value(picture, "sampler"), "uv", vec2(part(place, "r"), minus(1f, part(place, "g"))));
        var light = value(DotNode.class, "out", "a", vec3(part(seen, "r"), part(seen, "g"), part(seen, "b")), "b", new Vector3f(0.3f, 0.59f, 0.11f)).called("How light it is");
        put(own(paper.start(SetAttributeBlock.Any.class), DARK).called("The picture"), "value", minus(1f, smoothstep(0.12f, 0.72f, light)));

        own(paper.update(SpreadBlock.class), TRAIL).input("rate", 4f);
        own(paper.update(ApproachBlock.class), TRAIL).called("Fades").input("to", 0f).input("speed", 4f);
        // thin threads where the picture is light, all of it where it is dark
        var enough = lerp(2.6f, 0.3f, own(DARK)).called("How much it takes");
        with(own(paper.update(ApproachBlock.class).option(ApproachBlock.OWN_WAY_DOWN, true), GROWN).called("Grows"),
                "to", smoothstep(enough, times(enough, 1.7f), own(TRAIL)), "speed", 5f, "speedDown", lerp(1.5f, 0.03f, own(DARK)));
        // what is overgrown has nothing left to offer, so it moves on
        put(own(paper.update(SetAttributeBlock.Any.class), SCENT).called("What draws them there"), "value",
                sum(least(own(TRAIL), 0.6f), times(lerp(0.14f, 0.7f, own(DARK)), minus(1f, own(GROWN)))));

        var output = paper.output(SurfaceOutputContext.class).material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ALPHA);
        var fibres = value(NoiseNode.class, "value", "position", times(get("position"), new Vector3f(9, 60, 1)), "octaves", 2);
        var vignette = minus(1f, times(value(DotNode.class, "out", "a", get("position"), "b", get("position")), 1.1f / (SIDE * SIDE))).called("Darker at the edge");
        var sheet = times(new Vector3f(0.78f, 0.76f, 0.6f), times(vignette, sum(1f, times(fibres, 0.05f))));
        var ink = lerp(new Vector3f(0.12f, 0.055f, 0.04f), new Vector3f(0.035f, 0.02f, 0.025f), least(times(own(TRAIL), 0.5f), 1f));
        change(output, SetAttributeBlock.Color.class, Composition.OVERWRITE, lerp(sheet, ink, own(GROWN)).called("Ink on paper"));
    }

    private void creepers() {
        var creepers = graph.system().named("creepers").capacity(CREEPERS);
        creepers.spawn(SpawnRateBlock.class).input("rate", CREEPERS / GROWS);
        creepers.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        // the crack they come out of runs down from the top meanwhile
        var top = new Vector3f(-0.9f, SIDE * 0.49f, 0);
        put(creepers.start(PositionShapeBlock.class).called("Along a crack").option(ShapePorts.OPTION, VFXShapes.LINE.id()).input("from", top), "to",
                lerp(top, new Vector3f(0.8f, -SIDE * 0.49f, 0), envelope(EnvelopeNode.EFFECT_TIME, 0f, 2.5f, 1e6f, 0f)));
        var bends = value(NoiseNode.class, "value", "frequency", 1.6f, "octaves", 3);
        change(creepers.starter(), SetAttributeBlock.Position.class, Composition.ADD, vec3(sum(times(bends, 0.5f), random(-0.025f, 0.025f)), 0f, 0f)).called("Not a straight one");
        put(creepers.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("min", 0.6f).input("max", 0.6f), "vector",
                vec3(random(-1f, 1f), random(-1f, 1f), 0f));

        own(creepers.update(FollowTrailBlock.class).option(SystemReference.SYSTEM, PAPER), SCENT).input("ahead", CELL * 6);
        own(creepers.update(AddToGridBlock.class).option(SystemReference.SYSTEM, PAPER).option(GridChoices.FILTER, GridChoices.NEAREST), TRAIL).input("value", 3.5f);
    }
}
