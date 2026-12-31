package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RotateNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RotationNode;
import com.lowdragmc.photon.client.vfx.graph.operator.SoundNode;
import org.joml.Vector3f;

/** A ring of bars that dance to what is playing, each to a pitch of its own. */
final class MusicPreset extends WiredPreset {
    private static final int BARS = 96, POINTS = 240;
    private static final float ENDS = 0.6f;
    private static final Parameter RADIUS = parameter("radius", 1.5f), TALL = parameter("tall", 1.9f);

    private MusicPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new MusicPreset(graph);
        preset.bars();
        preset.wave();
        preset.sparks();
        graph.arrange();
    }

    private static TextureMaterial glow() {
        return new TextureMaterial(KilaTextures.SOFT_CIRCLE);
    }

    private Out time() {
        return out(graph.node(EffectTimeNode.class), "time");
    }

    /** So much of a turn around the middle, on a ring that turns slowly. */
    private Out around(Object turn, Object away, Object above) {
        var rotation = give(graph.node(RotationNode.class).option(RotationNode.FROM, RotationNode.AXIS), "angle", times(add(turn, times(time(), 0.015f)), 360f));
        return out(give(give(graph.node(RotateNode.class), "rotation", out(rotation, "rotation")), "in", vec3(away, above, 0f)), "out");
    }

    /** From 0 at one side of the ring to 1 at the other, both ways around, for its ends to meet. */
    private Out across(Object turn) {
        var side = minus(times(turn, 2f), 1f);
        return most(side, times(side, -1f));
    }

    private Out level(Object across) {
        return out(give(graph.node(SoundNode.class), "pitch", add(times(across, 0.9f), 0.05f)), "pitchLevel");
    }

    private Out hue(Object across) {
        var low = mix(color(light(1.9f, 0.4f, 0.06f)), color(light(1.3f, 0.12f, 0.8f)), saturate(times(across, 2f)));
        return mix(low, color(light(0.06f, 0.65f, 1.8f)), saturate(minus(times(across, 2f), 1f)));
    }

    private void bars() {
        var bars = graph.system().named("bars").capacity(BARS);
        bars.spawn(SpawnBurstBlock.class).input("count", (float) BARS);
        bars.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        give(own(bars.start(SetAttributeBlock.Any.class), "turn", "Float").called("Place on the ring"), "value",
                over(add(out(count(Per.PARTICLE, BARS), "place"), 0.5f), (float) BARS));

        var turn = get("turn", "Float");
        var across = across(turn);
        // in silence it breathes
        var calm = times(add(sine(add(times(turn, (float) Math.PI * 6), times(time(), 1.6f))), 1.3f), 0.03f);
        give(own(bars.update(SetAttributeBlock.Any.class), "level", "Float").called("How loud its pitch is"), "value", most(level(across), calm));
        own(bars.update(ApproachBlock.class), "peak", "Float").called("The peak sinks slowly").input("speed", 0.35f).input("to", 0f);
        give(own(bars.update(SetAttributeBlock.Any.class), "peak", "Float").called("Until something is louder"), "value", most(get("peak", "Float"), get("level", "Float")));
        give(bars.update(SetAttributeBlock.Position.class), "value", around(turn, RADIUS, GROUND));

        var here = leaving(bars, ENDS);
        var level = get("level", "Float");
        var bar = bars.output(QuadOutputContext.class).material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ADDITIVE);
        var height = times(level, TALL);
        upright(bar, vec3(0.06f, height, 1f), times(height, 0.5f));
        give(bar.block(SetAttributeBlock.Color.class), "value", hue(across));
        multiply(bar.block(SetAttributeBlock.Color.class), bright(times(add(level, 0.25f), here), here));

        var cap = bars.output(QuadOutputContext.class).material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ADDITIVE);
        upright(cap, vec3(0.06f, 0.018f, 1f), add(times(get("peak", "Float"), TALL), 0.03f));
        cap.block(SetAttributeBlock.Color.class).input("value", light(1.1f, 1.2f, 1.4f));
        multiply(cap.block(SetAttributeBlock.Color.class), here);

        var floor = bars.output(QuadOutputContext.class).material(glow(), BlendMode.Preset.ADDITIVE);
        floor.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.GROUND);
        give(floor.block(SetAttributeBlock.Position.class), "value", around(turn, RADIUS, GROUND + 0.02f));
        give(floor.block(SetAttributeBlock.Size.class), "value", add(level, 0.25f));
        give(floor.block(SetAttributeBlock.Color.class), "value", hue(across));
        multiply(floor.block(SetAttributeBlock.Color.class), bright(times(times(level, 0.35f), here), here));
    }

    private void upright(VFXSystemBuilder.Context output, Object scale, Object above) {
        give(output.block(SetAttributeBlock.Position.class), "value", add(get("position"), vec3(0f, above, 0f)));
        output.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXIS);
        output.block(SetAttributeBlock.Size.class).input("value", 1f);
        give(output.block(SetAttributeBlock.Scale.class), "value", scale);
    }

    private void wave() {
        var wave = graph.system().named("wave").strips(1, POINTS);
        wave.spawn(SpawnBurstBlock.class).input("count", 1f);
        wave.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var turn = out(graph.node(OnStripNode.class), "along");
        var heard = out(give(graph.node(SoundNode.class), "moment", across(turn)), "wave");
        give(wave.update(SetAttributeBlock.Position.class), "value", around(turn, times(RADIUS, 0.62f), add(times(heard, 0.8f), GROUND + 0.55f)));

        var line = wave.output(RibbonOutputContext.class).material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ADDITIVE);
        line.block(SetAttributeBlock.Size.class).input("value", 0.014f);
        line.block(SetAttributeBlock.Color.class).input("value", light(0.5f, 1.1f, 1.5f));
        multiply(line.block(SetAttributeBlock.Color.class), leaving(wave, ENDS));
    }

    private void sparks() {
        var sparks = graph.system().named("sparks").capacity(1024);
        sparks.spawn(SpawnRateBlock.class).input("rate", 420f);
        sparks.start(SetAttributeBlock.Lifetime.class).between(0.7f, 1.5f);
        give(own(sparks.start(SetAttributeBlock.Any.class), "turn", "Float"), "value", random(0f, 1f));
        var across = across(get("turn", "Float"));
        give(own(sparks.start(SetAttributeBlock.Any.class), "level", "Float").called("How loud it is where it starts"), "value", level(across));
        var level = get("level", "Float");
        give(sparks.start(SetAttributeBlock.Position.class), "value", around(get("turn", "Float"), RADIUS, add(times(level, TALL), GROUND)));
        give(sparks.start(SetAttributeBlock.Velocity.class), "value", vec3(random(-0.25f, 0.25f), times(level, random(1f, 3.4f)), random(-0.25f, 0.25f)));
        // only where it is loud
        give(sparks.start(SetAttributeBlock.Size.class), "value", times(rise(0.35f, 0.7f, level), random(0.05f, 0.12f)));
        give(sparks.start(SetAttributeBlock.Color.class), "value", hue(across));
        sparks.update(DragBlock.class).input("drag", 1.2f);
        sparks.update(GravityBlock.class).input("force", new Vector3f(0, -1.1f, 0));
        var light = sparks.output(QuadOutputContext.class).material(glow(), BlendMode.Preset.ADDITIVE);
        overLife(light, "size", 1, 0);
    }
}
