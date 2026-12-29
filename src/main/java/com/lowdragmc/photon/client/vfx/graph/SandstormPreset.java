package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.vfx.graph.block.CarriedBySmokeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OnGroundBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.FeedSmokeContext;
import com.lowdragmc.photon.client.vfx.graph.context.HazeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.AgeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EntityAtNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import org.joml.Vector3f;

/**
 * A storm of sand all around: haze that hides what is far, columns of wind that wander, sand that runs along the ground and
 * dust under the feet of whoever walks. One gas has all the dust, so that columns, gusts and creatures stir each other's.
 */
final class SandstormPreset extends WiredPreset {
    private static final String GAS = "columns of wind", COLUMN = "column", ANGLE = "angle";
    private static final float WIDE = 11, ENDS = 4;
    private static final int FEET = 16;
    private static final Parameter SIGHT = parameter("sight", 26), COLUMNS = parameter("columns", 3), AMOUNT = parameter("dust", 1);
    private static final Parameter WIND = new Parameter("wind", RenderTypeGraphTypes.VEC3, new Vector3f(5.5f, 0, 1.4f));
    private static final Parameter SAND = new Parameter("sandColor", TypeHandles.HDR_COLOR, new HDRColor(0.95f, 0.71f, 0.43f, 1, 1.05f));
    private static final Parameter AIR = new Parameter("airColor", TypeHandles.HDR_COLOR, new HDRColor(0.375f, 0.238f, 0.14f, 1, 1));

    private SandstormPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new SandstormPreset(graph);
        preset.columns();
        preset.haze();
        preset.gusts();
        preset.steps();
        preset.streams();
        preset.sand();
        preset.flecks();
        preset.embers();
    }

    private Out time() {
        return out(graph.node(EffectTimeNode.class), "time");
    }

    private Out cosine(Out angle) {
        return sine(add(angle, (float) (Math.PI / 2)));
    }

    private void rate(VFXSystemBuilder system, Object perSecond) {
        var stopped = out(graph.node(EffectTimeNode.class), "stopped");
        give(system.spawn(SpawnRateBlock.class), "rate", when(compare(stopped, "greater", 0f), 0f, perSecond));
    }

    private VFXSystemBuilder.Node anywhere(VFXSystemBuilder system, float from, float high) {
        return system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "box").input("center", new Vector3f(0, GROUND + from + high / 2, 0)).input("size", new Vector3f(WIDE * 2, high, WIDE * 2));
    }

    private void haze() {
        var haze = graph.system().named("low sight").capacity(1);
        haze.spawn(SpawnBurstBlock.class).input("count", 1f);
        haze.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        haze.start(SetAttributeBlock.Position.class).input("value", new Vector3f(0, 2, 0));
        var here = times(leaving(haze, ENDS), rise(0f, 2.5f, time()));
        give(haze.update(SetAttributeBlock.Color.class), "value", AIR);
        give(haze.update(SetAttributeBlock.Alpha.class), "value", here);
        var output = haze.output(HazeOutputContext.class).input("radius", 26f).input("edge", 12f).input("begins", -5f);
        // gusts come and go
        give(output, "sight", times(SIGHT, add(1f, times(times(sine(times(time(), 0.9f)), sine(times(time(), 0.37f))), 0.22f))));
    }

    private void columns() {
        var columns = graph.system().named(GAS).capacity(1024).world();
        rate(columns, times(COLUMNS, 75f));
        columns.start(SetAttributeBlock.Lifetime.class).onTheWay(1.5f, 2.1f);
        give(columns.start(SetAttributeBlock.Color.class), "value", SAND);
        give(own(columns.start(SetAttributeBlock.Any.class), COLUMN, "Float"), "value", floor(random(0f, minus(COLUMNS, 0.001f))));
        give(own(columns.start(SetAttributeBlock.Any.class), ANGLE, "Float"), "value", random(0f, (float) Math.PI * 2));
        var which = times(get(COLUMN, "Float"), 2.4f);
        // each wanders around the middle at its own distance
        var course = add(times(time(), 0.11f), which);
        var away = add(6f, times(sine(add(times(time(), 0.23f), times(which, 3f))), 2.4f));
        var age = out(graph.node(AgeNode.class), "age");
        var up = times(age, randomPer(Per.PARTICLE, 3.6f, 5.2f));
        var turn = add(get(ANGLE, "Float"), times(age, -5.5f));
        var far = times(add(0.3f, times(up, 0.075f)), randomPer(Per.PARTICLE, 0.4f, 1.2f));
        var sways = add(add(times(up, 0.7f), times(time(), 1.3f)), which);
        var bends = times(up, 0.07f);
        var place = vec3(add(times(cosine(course), away), times(sine(sways), bends)), add(up, GROUND + 0.1f), add(times(sine(course), away), times(cosine(sways), bends)));
        give(columns.update(SetAttributeBlock.Position.class).called("Round the column"), "value", add(place, vec3(times(cosine(turn), far), 0f, times(sine(turn), far))));
        give(columns.update(SetAttributeBlock.Velocity.class), "value", vec3(times(times(sine(turn), far), 5.5f), 4.4f, times(times(cosine(turn), far), -5.5f)));
        var output = columns.output(SmokeOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .input("radius", 0.4f).input("heatRate", 0f).input("carry", 7f)
                .option(SmokeOutputContext.BOX_SIZE, new Vector3f(24, 9, 24)).option(SmokeOutputContext.BOX_CENTER, new Vector3f(0, 4 + GROUND, 0)).option(SmokeOutputContext.RESOLUTION, 144)
                .option(SmokeOutputContext.LIMBS, true)
                .option(SmokeOutputContext.WIND, new Vector3f(1.5f, 0, 0.4f)).option(SmokeOutputContext.DRAG, 0.45f)
                .option(SmokeOutputContext.DISSIPATION, 0.5f).option(SmokeOutputContext.BUOYANCY, 0f).option(SmokeOutputContext.WEIGHT, 0.12f)
                .option(SmokeOutputContext.VORTICITY, 1.6f).option(SmokeOutputContext.TURBULENCE, 1.4f).option(SmokeOutputContext.TURBULENCE_SIZE, 1.6f)
                .option(SmokeOutputContext.THICKNESS, 3.2f);
        give(output, "smokeRate", times(AMOUNT, 3.4f));
    }

    private VFXSystemBuilder.Context feeds(VFXSystemBuilder system, float radius) {
        return system.output(FeedSmokeContext.class).option(SystemReference.SYSTEM, GAS).input("radius", radius).input("heatRate", 0f);
    }

    /** Dust that the wind drives along the ground. */
    private void gusts() {
        var gusts = graph.system().named("gusts").capacity(128).world();
        rate(gusts, 60f);
        anywhere(gusts, 0.1f, 0.3f);
        gusts.start(SetAttributeBlock.Lifetime.class).onTheWay(0.7f, 1.8f);
        give(gusts.start(SetAttributeBlock.Color.class), "value", SAND);
        give(gusts.start(SetAttributeBlock.Velocity.class), "value", times(WIND, random(0.7f, 1.5f)));
        gusts.update(TurbulenceBlock.class).input("strength", 4f).input("frequency", 0.35f);
        gusts.update(OnGroundBlock.class);
        var output = feeds(gusts, 0.36f).option(SmokeOutputContext.ALONG, SmokeOutputContext.ON_WAY).input("carry", 4f);
        give(output, "smokeRate", times(AMOUNT, 9f));
    }

    /** Under the feet of whoever walks in it. */
    private void steps() {
        var steps = graph.system().named("dust under feet").capacity(FEET).world();
        steps.spawn(SpawnBurstBlock.class).input("count", (float) FEET);
        steps.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        give(steps.start(SetAttributeBlock.Color.class), "value", SAND);
        var foot = graph.node(EntityAtNode.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.RANGE, WIDE).option(EntityOptions.OWNER, true)
                .option(EntityOptions.PARTS, EntityOptions.FEET).option("space", VFXSpace.LOCAL.id());
        give(foot, "index", out(count(Per.PARTICLE, FEET), "place"));
        give(steps.update(SetAttributeBlock.Position.class), "value", out(foot, "end"));
        give(steps.update(SetAttributeBlock.Velocity.class), "value", add(out(foot, "endVelocity"), new Vector3f(0, 0.6f, 0)));
        var moves = times(when(out(foot, "found"), 1f, 0f), rise(0.5f, 3f, length(out(foot, "endVelocity"))));
        var output = feeds(steps, 0.58f).input("carry", 2.5f);
        give(output, "smokeRate", times(times(AMOUNT, moves), times(leaving(steps, ENDS), 75f)));
    }

    /** Sand in long tongues, flat on the ground. */
    private void streams() {
        var streams = graph.system().named("streams of sand").capacity(512).world();
        rate(streams, times(AMOUNT, 340f));
        anywhere(streams, 0.02f, 0.04f);
        streams.start(SetAttributeBlock.Lifetime.class).onTheWay(0.7f, 1.7f);
        streams.start(SetAttributeBlock.Size.class).input("value", 1f);
        give(streams.start(SetAttributeBlock.Scale.class).called("Long and thin"), "value", vec3(random(1.6f, 4.5f), random(0.18f, 0.6f), 1f));
        give(streams.start(SetAttributeBlock.Color.class), "value", times(SAND, random(0.55f, 1.35f)));
        give(streams.start(SetAttributeBlock.Velocity.class), "value", times(WIND, random(0.8f, 1.5f)));
        streams.update(OnGroundBlock.class).input("lift", 0.03f);
        var output = streams.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(circle(), BlendMode.Preset.ALPHA);
        give(output.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES).option("space", VFXSpace.WORLD.id()).input("forward", new Vector3f(0, 1, 0)), "up",
                times(vec3(part(get("velocity"), "b"), 0f, part(get("velocity"), "r")), new Vector3f(-1, 0, 1)));
        fade(output, 0x00FFFFFF, 0x90FFFFFF, 0x90FFFFFF, 0x00FFFFFF);
    }

    private void sand() {
        var sand = graph.system().named("sand on the ground").capacity(4096).world();
        rate(sand, 1500f);
        anywhere(sand, 0.02f, 0.5f);
        sand.start(SetAttributeBlock.Lifetime.class).onTheWay(0.8f, 2f);
        sand.start(SetAttributeBlock.Size.class).onTheWay(0.016f, 0.04f);
        give(sand.start(SetAttributeBlock.Color.class), "value", times(SAND, 1.35f));
        give(sand.start(SetAttributeBlock.Velocity.class), "value", times(WIND, random(0.8f, 1.7f)));
        sand.update(TurbulenceBlock.class).input("strength", 7f).input("frequency", 0.5f);
        sand.update(GravityBlock.class).input("force", down(1.5f));
        sand.update(CollideBlocksBlock.class).input("bounce", 0.4f).input("friction", 0f);
        var grains = sand.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(circle(), BlendMode.Preset.ALPHA);
        grains.block(StretchBlock.class).input("bySpeed", 0.9f).input("most", 10f);
        fade(grains, 0x00FFFFFF, 0xC0FFFFFF, 0xC0FFFFFF, 0x00FFFFFF);
    }

    /** All through the air. The columns take them along. */
    private void flecks() {
        var flecks = graph.system().named("flecks").capacity(2048).world();
        rate(flecks, 640f);
        anywhere(flecks, 0.2f, 6.5f);
        flecks.start(SetAttributeBlock.Lifetime.class).onTheWay(1.6f, 3.6f);
        flecks.start(SetAttributeBlock.Size.class).onTheWay(0.018f, 0.055f);
        flecks.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.86f, 0.66f, 1, 1.8f));
        give(flecks.start(SetAttributeBlock.Velocity.class), "value", times(WIND, random(0.4f, 0.9f)));
        flecks.update(CarriedBySmokeBlock.class).option(SystemReference.SYSTEM, GAS).input("drag", 1.2f);
        flecks.update(TurbulenceBlock.class).input("strength", 5f).input("frequency", 0.3f);
        var output = flecks.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(circle(), BlendMode.Preset.ALPHA);
        output.block(StretchBlock.class).input("bySpeed", 0.12f).input("most", 3f);
        fade(output, 0x00FFFFFF, 0xF0FFFFFF, 0xF0FFFFFF, 0x00FFFFFF);
    }

    private void embers() {
        var embers = graph.system().named("embers").capacity(256).world();
        rate(embers, 80f);
        anywhere(embers, 0.1f, 4);
        embers.start(SetAttributeBlock.Lifetime.class).onTheWay(0.8f, 2.4f);
        embers.start(SetAttributeBlock.Size.class).onTheWay(0.015f, 0.035f);
        embers.start(SetAttributeBlock.Color.class).input("value", light(5, 1.7f, 0.4f));
        give(embers.start(SetAttributeBlock.Velocity.class), "value", times(WIND, random(0.4f, 1.1f)));
        embers.update(CarriedBySmokeBlock.class).option(SystemReference.SYSTEM, GAS).input("drag", 1.5f);
        embers.update(TurbulenceBlock.class).input("strength", 8f).input("frequency", 0.5f);
        var output = embers.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        output.block(StretchBlock.class).input("bySpeed", 0.35f).input("most", 5f);
        overLife(output, "size", 1, 0, 0.3f);
    }
}
