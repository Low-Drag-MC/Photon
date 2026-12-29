package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.Contact;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import org.joml.Vector3f;

/** Ribbons of fire out of one place that swings about: they curl, fall, slide on over the ground and go to pieces there. */
final class FireRibbonsPreset extends WiredPreset {
    private static final String GOES = "goes", DOWN = "down";
    private static final int PIECE = 11;
    private static final Parameter RIBBONS = new Parameter("ribbons", TypeHandles.INT, 2), SPEED = parameter("speed", 4.2f), TURNS = parameter("turns", 5.2f), FALLS = parameter("falls", 7f),
            LASTS = parameter("lasts", 1.5f), WIDE = parameter("wide", 0.095f), FROM = new Parameter("from", RenderTypeGraphTypes.VEC3, new Vector3f(0, 1, 0)),
            FIRE = new Parameter("fire", TypeHandles.HDR_COLOR, new HDRColor(1, 0.4f, 0.06f, 1, 3.8f));

    private FireRibbonsPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new FireRibbonsPreset(graph);
        preset.ribbons();
        preset.source();
        graph.arrange();
    }

    private Out swing(Object at, float often, Object ahead) {
        return sine(add(times(at, often), ahead));
    }

    private void ribbons() {
        var ribbons = graph.system().named("ribbons").capacity(4096).world();
        give(ribbons.spawn(SpawnRateBlock.class).called("So close to each other that no turn has a corner"), "rate", times(RIBBONS, 260f));

        var clock = graph.node(EffectTimeNode.class);
        var number = give(count(Per.PARTICLE, 2), "inGroup", RIBBONS);
        var which = out(number, "place");
        give(ribbons.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "stripIndex").called("Which ribbon it is of"), "value", which);
        give(ribbons.start(SetAttributeBlock.Position.class), "value", FROM);
        // when it came out, and not when the step ended in which it did
        var when = minus(out(clock, "time"), out(clock, "delta"));
        var other = times(which, 1f);
        var turn = add(times(times(when, TURNS), minus(1f, times(other, 1.83f))), add(times(swing(when, 1.7f, times(other, 2.1f)), 2.2f), times(other, 2.6f)));
        var up = add(add(0.35f, times(swing(when, 3.1f, times(other, 1.9f)), 1.45f)), times(swing(when, 6.7f, other), 0.5f));
        var way = unit(vec3(sine(add(turn, 1.5708f)), up, sine(turn)));
        give(ribbons.start(SetAttributeBlock.Velocity.class).called("The way it is held then"), "value", times(way, times(SPEED, add(1f, times(swing(when, 1.3f, times(other, 4f)), 0.28f)))));
        give(ribbons.start(SetAttributeBlock.Lifetime.class), "value", times(LASTS, 1.3f));
        var luck = graph.node(RandomNode.class).option(Per.OPTION, Per.NUMBER).input("min", 0.66f).input("max", 1.2f);
        give(luck, "number", add(times(floor(over(out(number, "group"), (float) PIECE)), 16f), which));
        give(own(ribbons.start(SetAttributeBlock.Any.class), GOES, "Float").called("A piece at a time goes out"), "value", times(out(luck, "value"), LASTS));

        var age = get("age");
        var goes = get(GOES, "Float");
        var old = over(age, goes);
        var down = get(DOWN, "Float");
        give(ribbons.update(GravityBlock.class), "force", vec3(0f, times(FALLS, -1f), 0f));
        give(ribbons.update(TurbulenceBlock.class).called("Quivers before it goes out").input("frequency", 3f).input("evolution", 1f), "strength", times(times(rise(0.7f, 1f, old), minus(1f, rise(1f, 1.1f, old))), 8f));
        give(own(ribbons.update(SetAttributeBlock.Any.class), DOWN, "Float").called("For how long it is on the ground"), "value",
                when(either(get("collided"), compare(down, "greater", 0f)), add(down, out(clock, "delta")), 0f));
        give(ribbons.update(DragBlock.class).called("Slides to a stop"), "drag", when(compare(down, "greater", 0f), 1.5f, 0.1f));
        ribbons.update(CollideBlocksBlock.class).option(Contact.RADIUS, Contact.INPUT).input("particleRadius", 0.035f).input("bounce", 0f).input("friction", 0.03f);

        var embers = graph.system().named("embers").capacity(4096).world();
        give(ribbons.trigger(TriggerBlock.OVER_TIME, embers).input("rate", 11f), VFXBlock.ONLY_WHEN, both(compare(old, "greater", 0.8f), compare(old, "less", 1.05f)));
        give(ribbons.trigger(TriggerBlock.COLLISION, embers).input("count", 1), VFXBlock.ONLY_WHEN, both(compare(down, "less", 0.001f), compare(random(0f, 1f), "less", 0.5f)));
        embers.inherit("position");
        embers.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.7f, 0.1f, -0.7f), new Vector3f(0.7f, 1.5f, 0.7f));
        embers.start(SetAttributeBlock.Lifetime.class).between(0.35f, 1f);
        sparks(embers, 0.03f, 0.06f);

        var left = minus(1f, rise(minus(goes, 0.12f), goes, age));
        var band = ribbons.output(RibbonOutputContext.class).option(RibbonOutputContext.TEXTURE, RibbonOutputContext.OVER_LIFE).material(texture("laser"), BlendMode.Preset.ADDITIVE);
        give(band.block(SetAttributeBlock.Size.class), "value", times(times(WIDE, left), minus(1.15f, times(old, 0.55f))));
        give(band.block(SetAttributeBlock.Color.class), "value", times(FIRE, mix(color(light(1.1f, 1.25f, 1.5f)), color(new HDRColor(0.9f, 0.72f, 0.5f, 1, 1)), rise(0.1f, 0.9f, old))));
        var halo = ribbons.output(QuadOutputContext.class).material(MaterialLibrary.get("light:glow"), BlendMode.Preset.ADDITIVE);
        halo.block(SetAttributeBlock.Size.class).input("value", 0.8f);
        give(halo.block(SetAttributeBlock.Color.class), "value", times(FIRE, bright(times(left, 0.013f), 1f)));
    }

    private void sparks(VFXSystemBuilder sparks, float least, float most) {
        sparks.start(SetAttributeBlock.Size.class).between(least, most);
        give(sparks.start(SetAttributeBlock.Color.class), "value", times(FIRE, random(0.7f, 1.5f)));
        give(sparks.update(GravityBlock.class), "force", vec3(0f, times(FALLS, -0.7f), 0f));
        sparks.update(DragBlock.class).input("drag", 1.2f);
        sparks.update(CollideBlocksBlock.class).option(Contact.RADIUS, Contact.INPUT).input("particleRadius", 0.02f).input("bounce", 0.35f).input("friction", 0.35f);
        var dots = sparks.output(QuadOutputContext.class).material(MaterialLibrary.get("light:orb"), BlendMode.Preset.ADDITIVE);
        dots.block(StretchBlock.class).input("bySpeed", 0.7f).input("most", 5f);
        overLife(dots, "size", 1f, 0f, 0.4f);
    }

    private void source() {
        var spray = graph.system().named("spray").capacity(512).world();
        spray.spawn(SpawnRateBlock.class).input("rate", 150f);
        give(spray.start(SetAttributeBlock.Position.class), "value", FROM);
        spray.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-1.1f, -1.2f, -1.1f), new Vector3f(1.1f, 0.9f, 1.1f));
        spray.start(SetAttributeBlock.Lifetime.class).between(0.2f, 0.6f);
        sparks(spray, 0.035f, 0.07f);

        var light = graph.system().named("light").capacity(4);
        light.spawn(SpawnBurstBlock.class).input("count", 1f);
        give(light.start(SetAttributeBlock.Position.class), "value", FROM);
        light.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        give(light.update(SetAttributeBlock.Color.class), "value", times(FIRE, times(randomPer(Per.PARTICLE, 0.16f, 0.22f, 14f), whileItLasts(light, 1.2f))));
        light.output(LightOutputContext.class).option(LightOutputContext.MOST, 1).input("range", 14f).input("intensity", 95f).input("sourceRadius", 0.5f).input("volumetric", 0.6f);
    }
}
