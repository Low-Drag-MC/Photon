package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.vfx.graph.block.CarriedBySmokeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EntityAtNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import org.joml.Vector3f;

/** Thick smoke that hands and feet draw behind them, and that all of a creature cuts through. Without one, two wisps draw it. */
final class ReactiveSmokePreset extends WiredPreset {
    private static final String SMOKE = "hands and feet";
    private static final int LIMBS = 16;
    private static final float ENDS = 2;
    private static final Parameter AMOUNT = parameter("amount", 1), REACH = parameter("reach", 0.3f), RANGE = parameter("wispRadius", 1.5f);
    private static final Parameter HANDS = new Parameter("smokeOfHands", TypeHandles.HDR_COLOR, new HDRColor(0.62f, 0.94f, 0.98f, 1, 1.15f));
    private static final Parameter FEET = new Parameter("smokeOfFeet", TypeHandles.HDR_COLOR, new HDRColor(0.9f, 0.98f, 1, 1, 1.12f));

    private ReactiveSmokePreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new ReactiveSmokePreset(graph);
        preset.limbs();
        preset.motes();
    }

    private void limbs() {
        var smoke = graph.system().named(SMOKE).capacity(LIMBS).world();
        smoke.spawn(SpawnBurstBlock.class).input("count", (float) LIMBS);
        smoke.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var index = out(count(Per.PARTICLE, LIMBS), "place");
        var limb = graph.node(EntityAtNode.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.RANGE, 3f).option(EntityOptions.OWNER, true)
                .option(EntityOptions.PARTS, EntityOptions.HANDS_AND_FEET).option("space", VFXSpace.LOCAL.id());
        give(limb, "index", index);
        give(smoke.start(SetAttributeBlock.Color.class), "value", mix(HANDS, FEET, when(compare(out(count(Per.PARTICLE, 4), "place"), "less", 1.5f), 0f, 1f)));
        // two of them go round by themselves while there is nobody
        var alone = compare(out(limb, "count"), "less", 0.5f);
        var turn = add(times(out(graph.node(EffectTimeNode.class), "time"), 2.4f), times(index, (float) Math.PI));
        var swing = times(turn, 1.7f);
        var wisp = vec3(times(cosine(turn), RANGE), add(times(sine(swing), 0.7f), 1f), times(sine(turn), RANGE));
        var there = when(alone, when(compare(index, "less", 1.5f), 1f, 0f), when(out(limb, "found"), 1f, 0f));
        var way = when(out(limb, "found"), unit(minus(out(limb, "end"), out(limb, "center"))), new Vector3f());
        give(smoke.update(SetAttributeBlock.Velocity.class), "value", when(alone, times(vec3(times(sine(turn), minus(0f, RANGE)), times(cosine(swing), 0.7f * 1.7f), times(cosine(turn), RANGE)), 2.4f),
                out(limb, "endVelocity")));
        give(smoke.update(SetAttributeBlock.Position.class), "value", when(alone, wisp, add(out(limb, "end"), times(way, REACH))));
        var here = times(there, leaving(smoke, ENDS));
        var fast = rise(0.4f, 5f, length(get("velocity")));
        var output = smoke.output(SmokeOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .option(SmokeOutputContext.ALONG, SmokeOutputContext.ON_WAY).input("carry", 0.8f)
                .option(SmokeOutputContext.BOX_SIZE, new Vector3f(6.6f, 5, 6.6f)).option(SmokeOutputContext.BOX_CENTER, new Vector3f(0, 2.1f, 0))
                .option(SmokeOutputContext.RESOLUTION, 136).option(SmokeOutputContext.LIMBS, true)
                .option(SmokeOutputContext.DISSIPATION, 0.55f).option(SmokeOutputContext.COOLING, 1.1f).option(SmokeOutputContext.BUOYANCY, 0.5f).option(SmokeOutputContext.WEIGHT, 0f)
                .option(SmokeOutputContext.VORTICITY, 1.8f).option(SmokeOutputContext.TURBULENCE, 0.9f).option(SmokeOutputContext.TURBULENCE_SIZE, 0.7f)
                .option(SmokeOutputContext.THICKNESS, 9f).option(SmokeOutputContext.DRAG, 0.9f);
        give(output, "radius", add(0.16f, times(fast, 0.07f)));
        give(output, "smokeRate", times(times(AMOUNT, add(4f, times(fast, 105f))), here));
        give(output, "heatRate", times(add(1f, times(fast, 14f)), here));
    }

    /** Bits of light that show where the air goes. */
    private void motes() {
        var motes = graph.system().named("motes").capacity(512).world();
        var stopped = out(graph.node(EffectTimeNode.class), "stopped");
        give(motes.spawn(SpawnRateBlock.class), "rate", when(compare(stopped, "greater", 0f), 0f, 90f));
        motes.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("center", new Vector3f(0, 1.4f, 0)).input("radius", 2.4f);
        motes.start(SetAttributeBlock.Lifetime.class).onTheWay(1.5f, 4f);
        motes.start(SetAttributeBlock.Size.class).onTheWay(0.012f, 0.03f);
        motes.start(SetAttributeBlock.Color.class).input("value", light(1.6f, 3.6f, 4));
        motes.update(CarriedBySmokeBlock.class).option(SystemReference.SYSTEM, SMOKE).input("drag", 5f);
        motes.update(TurbulenceBlock.class).input("strength", 0.5f).input("frequency", 0.6f);
        fade(motes.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE), 0x00FFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0x00FFFFFF);
    }

    private Out cosine(Out angle) {
        return sine(add(angle, (float) (Math.PI / 2)));
    }
}
