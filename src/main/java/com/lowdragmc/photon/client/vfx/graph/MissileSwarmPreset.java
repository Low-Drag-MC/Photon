package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.vfx.graph.block.CarriedBySmokeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.FeedSmokeContext;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.AgeNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import org.joml.Vector3f;

/** A shell bursts overhead; over a hundred burning pieces rain down around it, every one with smoke of its own in one gas. */
final class MissileSwarmPreset extends PresetBuilder {
    private static final float PERIOD = 8;
    private static final Vector3f BURST = new Vector3f(0, 6.8f, 0);
    private static final String GAS = "exhaust";

    private final VFXSystemBuilder missiles, exhaust;

    private MissileSwarmPreset(VFXGraph graph) {
        super(graph);
        missiles = graph.system().named("missiles").capacity(512).world();
        exhaust = graph.system().named(GAS).capacity(8192).world();
    }

    static void build(VFXGraph graph) {
        var preset = new MissileSwarmPreset(graph);
        preset.missiles();
        preset.flames();
        preset.exhaust();
        preset.fires();
        preset.sparks();
        preset.embers();
    }

    private void missiles() {
        // three volleys, one shortly after the other
        for (int i = 0; i < 3; i++) {
            missiles.spawn(SpawnPeriodicBlock.class).input("count", 52f).input("period", PERIOD).input("first", 0.2f + i * 0.35f);
        }
        missiles.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 0.5f).input("center", BURST);
        var umbrella = expression("luck:VEC3", "velocity:VEC3", """
                float turn = luck.x * 6.2831853;
                float up = luck.z * luck.z;
                float outward = (0.5 + 4.4 * sqrt(luck.y)) * (1.0 - 0.4 * up);
                velocity = vec3(cos(turn) * outward, 0.5 + 4.0 * up, sin(turn) * outward);""").called("Umbrella");
        wire(random3(), "value", umbrella, "luck");
        wire(umbrella, "velocity", missiles.start(SetAttributeBlock.Velocity.class), "value");
        missiles.start(SetAttributeBlock.Lifetime.class).input("value", 6f);
        missiles.start(SetAttributeBlock.Size.class).onTheWay(0.13f, 0.22f);
        missiles.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.8f, 0.5f, 1, 5));
        missiles.update(GravityBlock.class).input("force", down(8.5f));
        missiles.update(TurbulenceBlock.class).input("strength", 3f).input("frequency", 0.4f).input("evolution", 0.4f);
        missiles.update(DragBlock.class).input("drag", 0.25f);
        missiles.update(CollideBlocksBlock.class).option("kill", true).option("radiusFrom", "Nothing");
        var heads = missiles.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        heads.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.VELOCITY);
        heads.block(StretchBlock.class).input("bySpeed", 0.2f).input("most", 2f);
        missiles.output(LightOutputContext.class).option(LightOutputContext.MOST, 10).input("range", 7f).input("intensity", 0.9f)
                .block(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.5f, 0.2f, 1, 1));
    }

    /** The streak behind each of them, sharper than the cells of the gas could show it. */
    private void flames() {
        var flames = graph.system().named("flames").capacity(8192).world();
        missiles.trigger(TriggerBlock.OVER_DISTANCE, flames).input("rate", 12f);
        flames.inherit("position", "size").inheritAs("stripIndex", "particleId");
        flames.start(SetAttributeBlock.Lifetime.class).input("value", 0.24f);
        flames.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 3));
        var streaks = flames.output(RibbonOutputContext.class).material(texture("kila_tail"), BlendMode.Preset.ADDITIVE);
        overLife(streaks, "size", 2.2f, 1.2f);
        fade(streaks, 0xFFFFC878, 0xFFFF8A28, 0xFFFF4A10, 0xC0D01C04, 0x00700800);
    }

    /** Behind each missile, close enough to be one trail of smoke. */
    private void exhaust() {
        missiles.trigger(TriggerBlock.OVER_DISTANCE, exhaust).input("rate", 8f);
        exhaust.inherit("position", "velocity");
        exhaust.start(SetAttributeBlock.Lifetime.class).input("value", 0.1f);
        exhaust.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.5f, 0.49f, 0.48f, 1, 1));
        exhaust.update(DragBlock.class).input("drag", 25f);
        exhaust.output(SmokeOutputContext.class).input("radius", 0.14f).input("smokeRate", 11f).input("heatRate", 11f).input("carry", 5f)
                .option(SmokeOutputContext.BOX_SIZE, new Vector3f(14, 10.5f, 14)).option(SmokeOutputContext.BOX_CENTER, new Vector3f(0, 4.7f, 0))
                .option(SmokeOutputContext.RESOLUTION, SmokeOutputContext.MOST_CELLS)
                .option(SmokeOutputContext.DISSIPATION, 0.45f).option(SmokeOutputContext.COOLING, 4.5f).option(SmokeOutputContext.BUOYANCY, 1.6f)
                .option(SmokeOutputContext.WEIGHT, 0f).option(SmokeOutputContext.VORTICITY, 0.8f)
                .option(SmokeOutputContext.TURBULENCE, 0.9f).option(SmokeOutputContext.TURBULENCE_SIZE, 0.8f)
                .option(SmokeOutputContext.THICKNESS, 6f)
                .option(SmokeOutputContext.HOT, new HDRColor(1, 0.55f, 0.16f, 1, 6)).option(SmokeOutputContext.COOL, new HDRColor(1, 0.13f, 0.02f, 1, 4))
                .option(SmokeOutputContext.HOT_AT, 1.2f).option(SmokeOutputContext.FIRE_LIGHT, 2f);
    }

    /** What burns on where they came down. */
    private void fires() {
        var fires = graph.system().named("fires").capacity(1024).world();
        missiles.trigger(TriggerBlock.COLLISION, fires).input("count", 1);
        fires.inherit("position");
        fires.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").option(Composition.OPTION, Composition.ADD).input("radius", 0.22f).input("center", new Vector3f(0, 0.18f, 0));
        fires.start(SetAttributeBlock.Lifetime.class).onTheWay(0.5f, 3.5f);
        fires.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.2f, 0.19f, 0.19f, 1, 1));
        var dying = expression("share:FLOAT", "heat:FLOAT smoke:FLOAT", """
                heat = 26.0 * (1.0 - share);
                smoke = 0.5 + 1.2 * share;""").called("Burning down");
        wire(graph.node(AgeNode.class), "share", dying, "share");
        var flames = fires.output(FeedSmokeContext.class).option(SystemReference.SYSTEM, GAS).input("radius", 0.15f);
        wire(dying, "heat", flames, "heatRate");
        wire(dying, "smoke", flames, "smokeRate");
    }

    private void sparks() {
        var sparks = graph.system().named("sparks").capacity(8192).world();
        missiles.trigger(TriggerBlock.COLLISION, sparks).input("count", 26);
        sparks.inherit("position");
        sparks.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 75f).input("min", 1f).input("max", 5.5f);
        sparks.start(SetAttributeBlock.Lifetime.class).onTheWay(0.3f, 1.3f);
        sparks.start(SetAttributeBlock.Size.class).onTheWay(0.015f, 0.035f);
        sparks.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 4));
        sparks.update(GravityBlock.class).input("force", down(12));
        sparks.update(CollideBlocksBlock.class).input("bounce", 0.4f).input("friction", 0.3f);
        var streaks = sparks.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        streaks.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.VELOCITY);
        streaks.block(StretchBlock.class).input("bySpeed", 0.9f).input("most", 7f);
        fade(streaks, 0xFFFFF0C8, 0xFFFFA83C, 0xFFFF4A14, 0x00A01000);
    }

    private void embers() {
        var embers = graph.system().named("embers").capacity(4096).world();
        missiles.trigger(TriggerBlock.OVER_DISTANCE, embers).input("rate", 1.2f);
        embers.inherit("position");
        embers.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.7f), new Vector3f(0.7f));
        embers.start(SetAttributeBlock.Lifetime.class).onTheWay(0.6f, 2.6f);
        embers.start(SetAttributeBlock.Size.class).onTheWay(0.012f, 0.03f);
        embers.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 4));
        embers.update(CarriedBySmokeBlock.class).option(SystemReference.SYSTEM, GAS).input("drag", 3f);
        embers.update(GravityBlock.class).input("force", down(0.9f));
        fade(embers.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE), 0xFFFFE0A0, 0xFFFF9A30, 0xFFFF4010, 0x00801000);
    }
}
