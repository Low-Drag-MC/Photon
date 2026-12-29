package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.InheritBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.AgeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastWorldNode;
import org.joml.Vector3f;

/**
 * A beam that writes glowing lines on whatever it meets. Whoever plays it says from where to where, or lets it draw by itself.
 * Each mark finds its own place between where the beam pointed a step ago and where it points now, so that lines have no gaps
 * and lie on the blocks however uneven those are.
 */
final class LaserPreset extends WiredPreset {
    private static final String AIM = "aim", BEFORE = "aimBefore", GAS = "fire and smoke";
    private static final float ENDS = 8;
    private static final Parameter FROM = new Parameter("from", RenderTypeGraphTypes.VEC3, new Vector3f(2.6f, 2.1f, 4.6f));
    private static final Parameter TARGET = new Parameter("target", RenderTypeGraphTypes.VEC3, new Vector3f(0, GROUND, 0));
    private static final Parameter OWN = parameter("ownMovement", 1), FIRING = parameter("firing", 1), COOLS = parameter("coolsIn", 8), WIDTH = parameter("lineWidth", 0.15f);

    private final VFXSystemBuilder laser;

    private LaserPreset(VFXGraph graph) {
        super(graph);
        laser = graph.system().named("laser").capacity(1).world();
    }

    static void build(VFXGraph graph) {
        var preset = new LaserPreset(graph);
        preset.laser();
        preset.beam();
        preset.scorch();
        preset.burns();
        preset.fire();
        preset.sparks();
    }

    private Out time() {
        return out(graph.node(EffectTimeNode.class), "time");
    }

    private Out cosine(Out angle) {
        return sine(add(angle, (float) (Math.PI / 2)));
    }

    /** Where it points to: the target, and around it by itself. */
    private Out aim() {
        var turn = times(time(), 1.5f);
        var far = add(times(sine(times(time(), 0.67f)), 1.1f), 1.5f);
        return add(TARGET, times(vec3(times(cosine(turn), far), times(sine(times(time(), 0.83f)), 0.3f), times(sine(turn), far)), OWN));
    }

    /** Hits blocks, not creatures: a mark would stay where they were. */
    private VFXSystemBuilder.Node ray(Out aim) {
        var ray = graph.node(RaycastWorldNode.class).option(RaycastWorldNode.ENTITIES, false).option("space", VFXSpace.LOCAL.id()).input("distance", 48f);
        return give(give(ray, "position", FROM), "direction", minus(aim, FROM));
    }

    private Out shows() {
        var stopped = out(graph.node(EffectTimeNode.class), "stopped");
        return times(FIRING, when(compare(stopped, "greater", 0f), 0f, 1f));
    }

    private Out age() {
        return out(graph.node(AgeNode.class), "age");
    }

    private void laser() {
        laser.spawn(SpawnBurstBlock.class).input("count", 1f);
        laser.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        give(own(laser.start(SetAttributeBlock.Any.class), AIM, "Vec3"), "value", aim());
        laser.leaves(ENDS);
        give(own(laser.update(SetAttributeBlock.Any.class), BEFORE, "Vec3"), "value", get(AIM, "Vec3"));
        give(own(laser.update(SetAttributeBlock.Any.class), AIM, "Vec3"), "value", aim());
        var ray = ray(get(AIM, "Vec3"));
        give(laser.update(SetAttributeBlock.Position.class).called("Where it hits"), "value", out(ray, "point"));
        give(laser.update(SetAttributeBlock.Any.class).option("attribute", "direction").called("Away from there"), "value", out(ray, "normal"));
        // nothing is shown of it while it does not fire
        var flickers = times(shows(), randomPer(Per.PARTICLE, 0.75f, 1.15f, 24));
        var glow = laser.output(QuadOutputContext.class).called("Glow where it hits").material(MaterialLibrary.get("light:glow"), BlendMode.Preset.ADDITIVE);
        glow.block(SetAttributeBlock.Size.class).input("value", 1.7f);
        give(glow.block(SetAttributeBlock.Color.class), "value", times(color(light(1.3f, 0.48f, 0.13f)), flickers));
        var core = laser.output(QuadOutputContext.class).called("White-hot").material(MaterialLibrary.get("light:orb"), BlendMode.Preset.ADDITIVE);
        core.block(SetAttributeBlock.Size.class).input("value", 0.42f);
        give(core.block(SetAttributeBlock.Color.class), "value", times(color(light(5, 3.2f, 1.6f)), flickers));
        var muzzle = laser.output(QuadOutputContext.class).called("Glow where it comes from").material(MaterialLibrary.get("light:glow"), BlendMode.Preset.ADDITIVE);
        give(muzzle.block(SetAttributeBlock.Position.class), "value", FROM);
        muzzle.block(SetAttributeBlock.Size.class).input("value", 0.8f);
        give(muzzle.block(SetAttributeBlock.Color.class), "value", times(color(light(1.2f, 0.42f, 0.1f)), flickers));
        var light = laser.output(LightOutputContext.class).option(LightOutputContext.MOST, 1).option(LightOutputContext.SHADOWS, true).input("range", 11f);
        give(light.block(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).called("A little off"), "value", times(get("direction"), 0.45f));
        light.block(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.45f, 0.14f, 1, 1));
        give(light, "intensity", times(flickers, 9f));
    }

    private void beam() {
        var beam = graph.system().named("beam").strips(1, 12);
        beam.spawn(SpawnBurstBlock.class).input("count", 1f);
        beam.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        beam.leaves(ENDS);
        give(beam.update(SetAttributeBlock.Position.class), "value", mix(FROM, out(ray(aim()), "point"), out(graph.node(OnStripNode.class), "along")));
        var on = times(shows(), randomPer(Per.STRIP, 0.85f, 1.1f, 30));
        var wide = beam.output(RibbonOutputContext.class).called("Glow").material(MaterialLibrary.get("trail:soft"), BlendMode.Preset.ADDITIVE);
        wide.block(SetAttributeBlock.Size.class).input("value", 0.3f);
        give(wide.block(SetAttributeBlock.Color.class), "value", times(color(light(0.9f, 0.27f, 0.05f)), on));
        var core = beam.output(RibbonOutputContext.class).called("Core").material(MaterialLibrary.get("trail:beam"), BlendMode.Preset.ADDITIVE);
        core.block(SetAttributeBlock.Size.class).input("value", 0.075f);
        give(core.block(SetAttributeBlock.Color.class), "value", times(color(light(4, 2.1f, 0.7f)), on));
    }

    /** Lie along the line that was drawn in this step. */
    private VFXSystemBuilder marks(String name, int capacity, float perBlock, float perSecond, float lift) {
        var marks = graph.system().named(name).capacity(capacity).world();
        give(laser.trigger(TriggerBlock.OVER_DISTANCE, marks), "rate", times(shows(), perBlock));
        give(laser.trigger(TriggerBlock.OVER_TIME, marks), "rate", times(shows(), perSecond));
        own(marks.start(InheritBlock.class), AIM, "Vec3");
        own(marks.start(InheritBlock.class), BEFORE, "Vec3");
        var ray = ray(mix(get(BEFORE, "Vec3"), get(AIM, "Vec3"), random(0f, 1f)));
        give(marks.start(KillBlock.class).called("None in the air"), "condition", not(out(ray, "hit")));
        give(marks.start(SetAttributeBlock.Position.class).called("Where the beam went"), "value", add(out(ray, "point"), times(out(ray, "normal"), lift)));
        give(marks.start(SetAttributeBlock.Any.class).option("attribute", "direction").called("Away from there"), "value", out(ray, "normal"));
        return marks;
    }

    private void lies(VFXSystemBuilder.Context output) {
        give(output.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES).option("space", VFXSpace.WORLD.id()).input("up", new Vector3f(0.31f, 0.57f, 0.76f)), "forward", get("direction"));
    }

    private void scorch() {
        var scorch = marks("scorch", 3072, 15, 2, 0.011f);
        scorch.start(SetAttributeBlock.Lifetime.class).onTheWay(14f, 20f);
        give(scorch.start(SetAttributeBlock.Size.class), "value", times(WIDTH, random(2f, 3.6f)));
        scorch.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.03f, 0.022f, 0.018f, 0.45f, 1));
        var output = scorch.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(circle(), BlendMode.Preset.ALPHA);
        lies(output);
        overLife(output, "alpha", 1f, 0f, 0.7f);
    }

    /** White, yellow, red and then out. */
    private void burns() {
        var burns = marks("glowing lines", 8192, 36, 12, 0.016f);
        give(burns.start(SetAttributeBlock.Lifetime.class), "value", times(COOLS, random(0.72f, 1f)));
        give(burns.start(SetAttributeBlock.Size.class), "value", times(WIDTH, random(0.8f, 1.35f)));
        burns.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 3.2f));
        var output = burns.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        lies(output);
        fade(output, 0xFFFFE9B0, 0xFFFFA63A, 0xFFFF6A14, 0xE0E8380A, 0xA0A81804, 0x50600800, 0x00200000);
    }

    /** Burns on for a while along the lines. */
    private void fire() {
        var fire = marks(GAS, 2048, 13, 16, 0.05f);
        fire.start(SetAttributeBlock.Lifetime.class).onTheWay(3.5f, 8f);
        fire.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.8f, 0.66f, 0.52f, 1, 1));
        var gas = fire.output(SmokeOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .input("radius", 0.11f).input("carry", 0.6f)
                .option(SmokeOutputContext.BOX_SIZE, new Vector3f(13, 7.5f, 11)).option(SmokeOutputContext.BOX_CENTER, new Vector3f(0, 3, 0)).option(SmokeOutputContext.RESOLUTION, 156)
                .option(SmokeOutputContext.DISSIPATION, 0.24f).option(SmokeOutputContext.COOLING, 1.7f).option(SmokeOutputContext.BUOYANCY, 3f).option(SmokeOutputContext.WEIGHT, 0f)
                .option(SmokeOutputContext.DRAG, 0.4f).option(SmokeOutputContext.VORTICITY, 1.6f).option(SmokeOutputContext.TURBULENCE, 1.6f).option(SmokeOutputContext.TURBULENCE_SIZE, 0.7f)
                .option(SmokeOutputContext.WIND, new Vector3f(-0.6f, 0, 0.1f))
                .option(SmokeOutputContext.THICKNESS, 8f).option(SmokeOutputContext.HOT, new HDRColor(1, 0.5f, 0.13f, 1, 11)).option(SmokeOutputContext.COOL, new HDRColor(1, 0.13f, 0.02f, 1, 4))
                .option(SmokeOutputContext.HOT_AT, 1.1f).option(SmokeOutputContext.FIRE_LIGHT, 0.4f);
        var burns = minus(1f, out(graph.node(AgeNode.class), "share"));
        give(gas, "heatRate", times(burns, random(5f, 26f)));
        give(gas, "smokeRate", times(burns, 7f));
        var light = fire.output(LightOutputContext.class).option(LightOutputContext.MOST, 8).input("range", 3.4f);
        light.block(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.4f, 0.1f, 1, 1));
        give(light, "intensity", times(times(burns, burns), 0.8f));

        var flames = graph.system().named("flames").capacity(2048).world();
        give(fire.trigger(TriggerBlock.OVER_TIME, flames), "rate", times(burns, 6f));
        flames.inherit("position", "direction");
        give(flames.start(SetAttributeBlock.Velocity.class), "value", add(times(get("direction"), random(0f, 0.3f)), vec3(random(-0.15f, 0.15f), random(0.4f, 1.1f), random(-0.15f, 0.15f))));
        flames.start(SetAttributeBlock.Lifetime.class).onTheWay(0.22f, 0.6f);
        flames.start(SetAttributeBlock.Size.class).onTheWay(0.18f, 0.5f);
        flames.start(SetAttributeBlock.Color.class).input("value", light(1.5f, 1, 0.7f));
        flames.update(TurbulenceBlock.class).input("strength", 1.6f).input("frequency", 1.3f);
        overLife(flames.output(QuadOutputContext.class).material(MaterialLibrary.get("fire:flame"), BlendMode.Preset.ADDITIVE), "size", 1, 0.3f);
    }

    private void sparks() {
        var sparks = graph.system().named("sparks").capacity(2048).world();
        give(laser.trigger(TriggerBlock.OVER_TIME, sparks), "rate", times(shows(), 650f));
        sparks.inherit("position", "direction");
        give(sparks.start(SetAttributeBlock.Velocity.class).called("Off the wall"), "value",
                add(times(get("direction"), random(0.6f, 3.4f)), vec3(random(-2.4f, 2.4f), random(-1.2f, 3f), random(-2.4f, 2.4f))));
        sparks.start(SetAttributeBlock.Lifetime.class).onTheWay(0.4f, 2.6f);
        sparks.start(SetAttributeBlock.Size.class).onTheWay(0.02f, 0.045f);
        sparks.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 7));
        sparks.update(GravityBlock.class).input("force", down(9));
        sparks.update(DragBlock.class).input("drag", 0.5f);
        sparks.update(CollideBlocksBlock.class).input("bounce", 0.35f).input("friction", 0.25f);
        var streaks = sparks.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        streaks.block(StretchBlock.class).input("bySpeed", 0.7f).input("most", 9f);
        fade(streaks, 0xFFFFF0C8, 0xFFFFA83C, 0xFFFF5A18, 0xC0D03008, 0x00801000);
    }
}
