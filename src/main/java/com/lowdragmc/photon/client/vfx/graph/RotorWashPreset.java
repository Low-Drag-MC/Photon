package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.CarriedBySmokeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.context.FeedSmokeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBlocksNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import org.joml.Vector3f;

/** The dust that something with rotors, or large wings, blows up from the ground under it. The object is where they turn. */
final class RotorWashPreset extends PresetNodes {
    private static final String DUST = "dust";

    private boolean known;

    private RotorWashPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new RotorWashPreset(graph);
        preset.dust();
        preset.air();
        preset.grains();
        graph.arrange();
    }

    private Value radius(float share) {
        var product = graph.node(MultiplyNode.class).input("b", share);
        if (known) graph.read("radius", product.model(), "a");
        else graph.expose("radius", TypeHandles.FLOAT, 3.2f, product.model(), "a");
        known = true;
        return new Value(product, "out");
    }

    /**
     * Begins on the ground, in the ring where the air comes down on it, and flies out from there.
     *
     * @return how hard it blows, which is the more the closer the ground is
     */
    private Value onGround(VFXSystemBuilder system, float lift, float slow, float quick) {
        put(system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.CIRCLE.id()).input("thickness", 0.5f), "radius", radius(1.2f));
        var ray = graph.node(RaycastBlocksNode.class).input("distance", 14f);
        var blows = new Value(custom(attribute("size"), "blows", "Float"), "value");
        put(custom(system.start(SetAttributeBlock.Any.class), "blows", "Float").called("The closer the harder"), "value", minus(1f, smoothstep(6f, 14f, new Value(ray, "away"))));
        with(system.start(SpeedBlock.class), "min", times(blows, slow), "max", times(blows, quick));
        change(system.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(new Value(ray, "point"), new Vector3f(0, lift, 0)));
        return blows;
    }

    private void dust() {
        var dust = graph.system().named(DUST).capacity(1024).world();
        dust.spawn(SpawnRateBlock.class).input("rate", 900f);
        var blows = onGround(dust, 0.15f, 7, 12);
        change(dust.starter(), SetAttributeBlock.Velocity.class, Composition.ADD, new Vector3f(0, 0.5f, 0));
        change(dust.starter(), SetAttributeBlock.Lifetime.class, Composition.OVERWRITE, either(chance(times(blows, 1.2f)), random(0.25f, 0.6f), 0f));
        dust.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.85f, 0.544f, 0.306f, 1, 1), new HDRColor(1, 0.64f, 0.36f, 1, 1));
        dust.update(DragBlock.class).input("drag", 1.5f);
        dust.output(SmokeOutputContext.class).input("radius", 0.4f).input("smokeRate", 3.4f).input("heatRate", 0f).input("carry", 7f)
                .option(SmokeOutputContext.BOX_SIZE, new Vector3f(30, 10, 30)).option(SmokeOutputContext.BOX_CENTER, new Vector3f(0, -4, 0))
                .option(SmokeOutputContext.RESOLUTION, SmokeOutputContext.MOST_CELLS)
                .option(SmokeOutputContext.DISSIPATION, 0.28f).option(SmokeOutputContext.DRAG, 0.55f).option(SmokeOutputContext.ROUNDS, 32).option(SmokeOutputContext.BUOYANCY, 0f).option(SmokeOutputContext.WEIGHT, 0.35f)
                .option(SmokeOutputContext.VORTICITY, 1.1f).option(SmokeOutputContext.TURBULENCE, 1.6f).option(SmokeOutputContext.TURBULENCE_SIZE, 1.4f)
                .option(SmokeOutputContext.THICKNESS, 4.5f).option(SmokeOutputContext.SHADOW, 0.6f);
    }

    /** The air on its way down: it has no dust in it, but moves the gas. */
    private void air() {
        var air = graph.system().named("air").capacity(512).world();
        air.spawn(SpawnRateBlock.class).input("rate", 500f);
        put(air.start(PositionShapeBlock.class).called("Under the rotor").option(ShapePorts.OPTION, VFXShapes.CIRCLE.id()).input("center", new Vector3f(0, -0.1f, 0)), "radius", radius(1));
        air.start(SetAttributeBlock.Velocity.class).input("value", down(9));
        air.start(SetAttributeBlock.Lifetime.class).onTheWay(0.4f, 0.7f);
        air.update(CollideBlocksBlock.class).input("bounce", 0f).input("friction", 0f);
        air.output(FeedSmokeContext.class).option(SystemReference.SYSTEM, DUST).input("radius", 0.6f).input("smokeRate", 0f).input("heatRate", 0f).input("carry", 4f);
    }

    private void grains() {
        var grains = graph.system().named("grains").capacity(30_000).world();
        grains.spawn(SpawnRateBlock.class).input("rate", 14_000f);
        var blows = onGround(grains, 0.05f, 5, 13.5f);
        var luck = random(0f, 1f);
        change(grains.starter(), SetAttributeBlock.Velocity.class, Composition.ADD, vec3(0f, times(blows, lerp(0.2f, 2.4f, times(luck, luck))), 0f)).called("Some of them higher");
        change(grains.starter(), SetAttributeBlock.Lifetime.class, Composition.OVERWRITE, either(chance(blows), random(0.5f, 1.7f), 0f));
        grains.start(SetAttributeBlock.Size.class).onTheWay(0.012f, 0.035f);
        grains.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.55f, 0.34f, 0.17f, 1, 1), new HDRColor(0.95f, 0.72f, 0.45f, 1, 1));
        grains.update(CarriedBySmokeBlock.class).input("drag", 2.5f);
        grains.update(GravityBlock.class).input("force", down(3f));
        grains.update(CollideBlocksBlock.class).input("bounce", 0.3f).input("friction", 0.2f);
        grains.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.OPAQUE).block(StretchBlock.class).input("bySpeed", 0.012f);
    }
}
