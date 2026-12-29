package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.vfx.graph.block.CarriedBySmokeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.FeedSmokeContext;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import org.joml.Vector3f;

/** A burning ring that stands on the ground, with thick smoke going round it until the wind takes it along. What is behind shows through the middle. */
final class PortalPreset extends WiredPreset {
    private static final String SMOKE = "smoke";
    private static final float LEAVES = 1.2f;
    private static final Parameter RADIUS = parameter("radius", 1.6f), TURNS = parameter("turningSpeed", 3.4f), LIGHT = parameter("light", 1);
    private static final Parameter COLOR = new Parameter("lightColor", TypeHandles.HDR_COLOR, new HDRColor(0.09f, 0.38f, 1, 1, 1));
    private static final Parameter FIRE = new Parameter("fireColor", TypeHandles.HDR_COLOR, new HDRColor(0.16f, 0.62f, 1, 1, 30));
    private static final Parameter DYING_FIRE = new Parameter("dyingFireColor", TypeHandles.HDR_COLOR, new HDRColor(0.02f, 0.16f, 1, 1, 12));
    private static final Parameter WIND = new Parameter("wind", RenderTypeGraphTypes.VEC3, new Vector3f(2.6f, 0.9f, 0));

    private PortalPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new PortalPreset(graph);
        preset.smoke();
        preset.flames();
        preset.glow();
        preset.sparks();
        preset.keepsOpen();
        preset.lights();
    }

    /** The middle of the ring, for which the ground is always as far below. */
    private Out middle() {
        return vec3(0f, add(RADIUS, GROUND + 0.15f), 0f);
    }

    private Out shows() {
        var stopped = out(graph.node(EffectTimeNode.class), "stopped");
        return times(rise(0f, 0.8f, out(graph.node(EffectTimeNode.class), "time")), minus(1f, rise(0f, LEAVES, stopped)));
    }

    /** Born on the ring and off along it. */
    private VFXSystemBuilder ring(String name, int capacity, float rate, float inwards, float tube, float outwards) {
        var system = graph.system().named(name).capacity(capacity);
        give(system.spawn(SpawnRateBlock.class), "rate", times(shows(), rate));
        var place = system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "torus").input("angles", new Vector3f(90, 0, 0)).input("tubeRadius", tube);
        give(give(place, "radius", minus(RADIUS, inwards)), "center", middle());
        var way = unit(minus(get("position"), middle()));
        give(system.start(SetAttributeBlock.Velocity.class).called("Out of the ring"), "value", times(way, random(outwards * 0.5f, outwards)));
        var along = system.start(SpeedBlock.class).called("Round it").option(SpeedBlock.MODE, SpeedBlock.AROUND).option(Composition.OPTION, Composition.ADD).input("axis", new Vector3f(0, 0, 1));
        give(give(give(along, "center", middle()), "min", times(TURNS, 0.7f)), "max", times(TURNS, 1.3f));
        return system;
    }

    private void smoke() {
        var smoke = ring(SMOKE, 256, 210, -0.42f, 0.24f, 1.2f);
        smoke.start(SetAttributeBlock.Lifetime.class).onTheWay(0.25f, 0.7f);
        smoke.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.78f, 0.82f, 0.9f, 1, 1));
        var output = smoke.output(SmokeOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .input("radius", 0.3f).input("smokeRate", 9f).input("heatRate", 0f).input("carry", 6f)
                .option(SmokeOutputContext.BOX_SIZE, new Vector3f(11, 6.2f, 4.2f)).option(SmokeOutputContext.BOX_CENTER, new Vector3f(2.4f, 2.4f, 0))
                .option(SmokeOutputContext.RESOLUTION, 144).input(SmokeOutputContext.DRAG, 0.7f)
                .input(SmokeOutputContext.DISSIPATION, 0.55f).input(SmokeOutputContext.COOLING, 3.5f).input(SmokeOutputContext.BUOYANCY, 0.3f).input(SmokeOutputContext.WEIGHT, 0f)
                .input(SmokeOutputContext.VORTICITY, 1.6f).input(SmokeOutputContext.TURBULENCE, 1.6f).input(SmokeOutputContext.TURBULENCE_SIZE, 0.9f)
                .input(SmokeOutputContext.THICKNESS, 9f).input(SmokeOutputContext.HOT_AT, 1f).input(SmokeOutputContext.FIRE_LIGHT, 0.35f);
        give(give(give(output, SmokeOutputContext.HOT, FIRE), SmokeOutputContext.COOL, DYING_FIRE), SmokeOutputContext.WIND, WIND);
    }

    private void flames() {
        var flames = ring("flames", 1024, 2200, 0.02f, 0.07f, 0.45f);
        flames.start(SetAttributeBlock.Lifetime.class).onTheWay(0.12f, 0.4f);
        flames.output(FeedSmokeContext.class).option(SystemReference.SYSTEM, SMOKE).input("radius", 0.16f).input("smokeRate", 0.02f).input("heatRate", 2f).input("carry", 5f);
    }

    /** So that it shines evenly, however the flames flicker. */
    private void glow() {
        var glow = ring("glow", 256, 260, 0.05f, 0.04f, 0.1f);
        glow.start(SetAttributeBlock.Lifetime.class).onTheWay(0.35f, 0.8f);
        glow.start(SetAttributeBlock.Size.class).onTheWay(0.3f, 0.7f);
        give(glow.start(SetAttributeBlock.Color.class), "value", COLOR);
        fade(glow.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE), 0x00FFFFFF, 0x50FFFFFF, 0x50FFFFFF, 0x00FFFFFF);
    }

    private void sparks() {
        var sparks = ring("sparks", 512, 90, 0, 0.12f, 0.6f);
        sparks.start(SetAttributeBlock.Lifetime.class).onTheWay(0.5f, 2.2f);
        sparks.start(SetAttributeBlock.Size.class).onTheWay(0.012f, 0.035f);
        sparks.start(SetAttributeBlock.Color.class).input("value", light(1.2f, 3f, 6));
        sparks.update(CarriedBySmokeBlock.class).option(SystemReference.SYSTEM, SMOKE).input("drag", 2.5f);
        sparks.update(TurbulenceBlock.class).input("strength", 2f).input("frequency", 0.8f);
        overLife(sparks.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE), "size", 1, 0, 0.4f);
    }

    /** The middle stays clear, and the inner edge of the smoke sharp. */
    private void keepsOpen() {
        var clears = graph.system().named("clears the middle").capacity(1);
        clears.spawn(SpawnBurstBlock.class).input("count", 1f);
        clears.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        clears.leaves(LEAVES);
        give(clears.update(SetAttributeBlock.Position.class), "value", add(middle(), new Vector3f(0, 0, 0.8f)));
        var output = clears.output(FeedSmokeContext.class).option(SystemReference.SYSTEM, SMOKE).option(SmokeOutputContext.ALONG, SmokeOutputContext.ON_LINE)
                .input("smokeRate", 0f).input("heatRate", 0f).input("carry", 0f).input("clearRate", 45f);
        give(give(output, "radius", times(RADIUS, 0.93f)), "end", add(middle(), new Vector3f(0, 0, -1.8f)));
    }

    private void lights() {
        var ring = graph.system().named("light of the ring").capacity(1);
        lasting(ring, add(middle(), new Vector3f(0, 0, 0.3f)), 11, 8, 0);
        lasting(graph.system().named("light behind").capacity(1), add(middle(), new Vector3f(0.4f, 0.3f, -3.2f)), 10, 26, 0);
        var above = graph.system().named("light from above").capacity(1);
        lasting(above, add(middle(), new Vector3f(3.4f, 3f, 3f)), 11, 90, 4);
    }

    private void lasting(VFXSystemBuilder system, Out place, float range, float intensity, int shadows) {
        system.spawn(SpawnBurstBlock.class).input("count", 1f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var here = leaving(system, LEAVES);
        give(system.update(SetAttributeBlock.Position.class), "value", place);
        give(system.update(SetAttributeBlock.Color.class), "value", COLOR);
        if (shadows > 0) give(system.update(SetAttributeBlock.Color.class).called("Nearly white"), "value", mix(COLOR, color(HDRColor.white()), 0.7f));
        var output = system.output(LightOutputContext.class).option(LightOutputContext.MOST, 1).input("range", range);
        var flickers = randomPer(Per.PARTICLE, 0.85f, 1.1f, 9);
        give(output, "intensity", times(times(times(LIGHT, intensity), here), times(flickers, rise(0f, 1f, out(graph.node(EffectTimeNode.class), "time")))));
    }
}
