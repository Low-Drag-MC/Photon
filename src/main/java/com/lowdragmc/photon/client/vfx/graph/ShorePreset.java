package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.CompareNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.FloatBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FoamBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShallowWaterBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StirBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SwellBlock;
import com.lowdragmc.photon.client.vfx.graph.block.WaterLookBlock;
import com.lowdragmc.photon.client.vfx.graph.block.WetGroundBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GridValueNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import org.joml.Vector3f;

/** A sea that comes in from -x, breaks where the blocks under it rise, runs up them and back. The object is at its level. */
final class ShorePreset extends PresetBuilder {
    private static final String SEA = "sea", TIDE = "tide";
    private static final int CELLS = 208;
    private static final float SIDE = 26f, HIGH = 0.4f;
    /** Higher than any wave: what is above it does not keep the water out. */
    private static final float TOP = 1.7f;

    private ShorePreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new ShorePreset(graph);
        preset.sea();
        preset.spray();
        graph.arrange();
    }

    private void sea() {
        var sea = graph.system().named(SEA).grid(CELLS, 1, CELLS, new Vector3f(SIDE, 1, SIDE));
        sea.update(StirBlock.class).called("Who wades").option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.OWNER, true).option(EntityOptions.RANGE, 16f);
        var swell = sea.update(SwellBlock.class);
        var high = graph.node(MultiplyNode.class).input("b", HIGH);
        graph.expose("waves", TypeHandles.FLOAT, 1f, high.model(), "a");
        wire(high, "out", swell, "height");
        graph.expose(TIDE, TypeHandles.FLOAT, 0f, swell.model(), "level");
        sea.update(FoamBlock.class);
        var water = sea.stage(8).block(ShallowWaterBlock.class).input("above", TOP).input("damping", 0.12f).input("seepage", 0.015f);
        graph.read(TIDE, water.model(), "level");

        sea.output(SurfaceOutputContext.class).called("Wet ground").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ALPHA).block(WetGroundBlock.class);
        sea.output(SurfaceOutputContext.class).called("Water").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new CustomShaderMaterial(Photon.id("water")), BlendMode.Preset.ALPHA).block(WaterLookBlock.class).input("rim", 1.5f);
    }

    /** Drops thrown up where a wave breaks. */
    private void spray() {
        var spray = graph.system().named("spray").capacity(30_000);
        spray.spawn(SpawnRateBlock.class).input("rate", 60_000f);
        spray.start(SetAttributeBlock.Position.class).called("Anywhere").between(new Vector3f(1 - SIDE / 2, 0, 1 - SIDE / 2), new Vector3f(SIDE / 2 - 1, 0, SIDE / 2 - 1));
        var breaks = graph.node(GridValueNode.class).option(SystemReference.SYSTEM, SEA).option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM)
                .option(AttributeOption.NAME, "breaks").option(AttributeOption.TYPE, "Float");
        var calm = graph.node(CompareNode.class).option("op", "less");
        wire(breaks, "value", calm, "a");
        wire(graph.node(RandomNode.class).input("min", 0.35f).input("max", 2.35f), "value", calm, "b");
        wire(calm, "out", spray.start(KillBlock.class).called("Only where it breaks"), "condition");
        spray.start(FloatBlock.class).called("From the surface").option(SystemReference.SYSTEM, SEA).input("lift", 0.03f);
        spray.start(SetAttributeBlock.Velocity.class).called("With the wave").option(Composition.OPTION, Composition.MULTIPLY).onTheWay(new Vector3f(0.6f), new Vector3f(1.15f));
        spray.start(SetAttributeBlock.Velocity.class).called("And up").option(Composition.OPTION, Composition.ADD).between(new Vector3f(-0.6f, 0.2f, -0.6f), new Vector3f(0.6f, 2.2f, 0.6f));
        spray.start(SetAttributeBlock.Lifetime.class).between(0.4f, 1.1f);
        spray.start(SetAttributeBlock.Size.class).between(0.015f, 0.05f);
        spray.update(GravityBlock.class);
        spray.update(CollideBlocksBlock.class).input("bounce", 0.1f).input("friction", 0.6f);
        fade(spray.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.SOFT_CIRCLE), BlendMode.Preset.ALPHA), 0xD9FFFFFF, 0xD9FFFFFF, 0x00FFFFFF);
    }
}
