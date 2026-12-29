package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.FeedSmokeContext;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.AgeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import org.joml.Vector3f;

/**
 * A canister is thrown and fills the place where it comes to rest with thick smoke. The events "shot" and "blast" make
 * holes in it; without them it shows by itself what they do.
 */
final class TacticalSmokePreset extends WiredPreset {
    private static final String CANISTER = "canister", WAY = "way";
    private static final float FLIES = 0.9f, OPENS = 1.5f, FALL = 14;
    private static final Parameter VOLUME = parameter("volume", 230), LASTS = parameter("lasts", 18), OWN_SHOTS = parameter("ownShots", 22), OWN_BLASTS = parameter("ownBlasts", 1);
    private static final Parameter THROWN_FROM = new Parameter("thrownFrom", RenderTypeGraphTypes.VEC3, new Vector3f(-4, 1.8f, 8));
    private static final Parameter SHOT_FROM = new Parameter("shotFrom", RenderTypeGraphTypes.VEC3, new Vector3f(-2.1f, 1.3f, 7.4f));
    private static final Parameter BLAST_AT = new Parameter("blastAt", RenderTypeGraphTypes.VEC3, new Vector3f(2.4f, 0, 1.6f));
    private static final Parameter COLOR = new Parameter("smokeColor", TypeHandles.HDR_COLOR, new HDRColor(0.8f, 0.92f, 1, 1, 1));

    private TacticalSmokePreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new TacticalSmokePreset(graph);
        preset.canister();
        preset.shots();
        preset.blast();
    }

    private Out age() {
        return out(graph.node(AgeNode.class), "age");
    }

    private Out source(String attribute) {
        return out(graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, attribute).option(GetAttributeNode.FROM, GetAttributeNode.SOURCE), "value");
    }

    private void canister() {
        var canister = graph.system().named(CANISTER).capacity(1).world();
        canister.spawn(SpawnBurstBlock.class).input("count", 1f);
        give(canister.start(SetAttributeBlock.Position.class).called("Out of a hand"), "value", THROWN_FROM);
        // the last bit of the way it bounces and rolls
        give(canister.start(SetAttributeBlock.Velocity.class).called("To where the effect is"), "value",
                add(over(times(THROWN_FROM, -0.75f), FLIES), new Vector3f(0, FALL * FLIES / 2, 0)));
        give(canister.start(SetAttributeBlock.Lifetime.class), "value", LASTS);
        canister.start(SetAttributeBlock.Scale.class).input("value", new Vector3f(0.17f, 0.17f, 0.17f));
        canister.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        canister.update(GravityBlock.class).input("force", down(FALL));
        canister.update(CollideBlocksBlock.class).input("bounce", 0.35f).input("friction", 0.35f);
        canister.update(SpinBlock.class).input("max", 900f);
        canister.output(MeshOutputContext.class).called("Canister").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(lit(0.35f, 0.2f), BlendMode.Preset.OPAQUE)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/cylinder.obj")))))
                .block(SetAttributeBlock.Color.class).input("value", new HDRColor(0.2f, 0.26f, 0.2f, 1, 1));

        var smoke = canister.output(SmokeOutputContext.class).called("Smoke").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).option(SmokeOutputContext.ALONG, SmokeOutputContext.IN_SPACE)
                .input("density", 2f).input("fillSpeed", 6f).input("fillRate", 3.5f).input("holesLast", 4.5f).input("softness", 1f).input("flatness", 1.05f).input("roughness", 1.9f)
                .option(SmokeOutputContext.BOX_SIZE, new Vector3f(15, 7, 13)).option(SmokeOutputContext.BOX_CENTER, new Vector3f(0, 2.8f, 0)).option(SmokeOutputContext.RESOLUTION, 116)
                .option(SmokeOutputContext.DISSIPATION, 0.8f).option(SmokeOutputContext.COOLING, 1.6f).option(SmokeOutputContext.DRAG, 1.6f).option(SmokeOutputContext.BUOYANCY, 5f).option(SmokeOutputContext.WEIGHT, 0f)
                .option(SmokeOutputContext.VORTICITY, 0.6f).option(SmokeOutputContext.TURBULENCE, 1.1f).option(SmokeOutputContext.TURBULENCE_SIZE, 1.1f)
                .option(SmokeOutputContext.THICKNESS, 9f).option(SmokeOutputContext.SHADOW, 0.9f).option(SmokeOutputContext.HOT, new HDRColor(1, 0.5f, 0.14f, 1, 26)).option(SmokeOutputContext.COOL, new HDRColor(1, 0.12f, 0.02f, 1, 8)).option(SmokeOutputContext.HOT_AT, 1.3f)
                .option(SmokeOutputContext.FIRE_LIGHT, 0.4f);
        give(smoke.block(SetAttributeBlock.Color.class), "value", COLOR);
        give(smoke.block(SetAttributeBlock.Alpha.class).called("Thins out at the end"), "value", minus(1f, rise(minus(LASTS, 3f), LASTS, age())));
        give(smoke, "volume", times(VOLUME, rise(OPENS, OPENS + 0.3f, age())));
    }

    /** Each goes through the smoke and leaves a hole. */
    private void shots() {
        var shots = graph.system().named("shots").capacity(128).world().on("shot");
        var time = out(graph.node(EffectTimeNode.class), "time");
        give(shots.spawn(SpawnRateBlock.class).called("By itself"), "rate", times(times(rise(5f, 5.01f, time), minus(1f, rise(7f, 7.01f, time))), times(OWN_SHOTS, 0.5f)));
        var way = source("velocity");
        var told = compare(length(way), "greater", 0.001f);
        var aim = add(vec3(random(-3.2f, 3.2f), random(0.8f, 3.4f), 0f), minus(0f, SHOT_FROM));
        give(shots.start(SetAttributeBlock.Position.class).called("Where the event says"), "value", when(told, source("position"), SHOT_FROM));
        give(shots.start(SetAttributeBlock.Velocity.class).called("As fast as a bullet"), "value", times(unit(when(told, way, aim)), 110f));
        shots.start(SetAttributeBlock.Lifetime.class).input("value", 0.35f);
        shots.start(SetAttributeBlock.Size.class).input("value", 0.045f);
        shots.start(SetAttributeBlock.Color.class).input("value", light(6, 4, 1.8f));
        shots.update(CollideBlocksBlock.class).option("kill", true).option("radiusFrom", "Nothing");

        var tracer = shots.output(QuadOutputContext.class).called("Tracer").material(circle(), BlendMode.Preset.ADDITIVE);
        tracer.block(StretchBlock.class).input("bySpeed", 0.5f).input("most", 60f);
        var hole = shots.output(FeedSmokeContext.class).called("Hole").option(SystemReference.SYSTEM, CANISTER).option(SmokeOutputContext.ALONG, SmokeOutputContext.ON_LINE)
                .input("radius", 0.5f).input("smokeRate", 0f).input("heatRate", 0f).input("carry", 0f).input("clearRate", 200f);
        give(hole, "end", minus(get("position"), times(get("velocity"), least(age(), 0.08f))));

        var muzzle = graph.system().named("muzzle").capacity(32).world();
        shots.trigger(TriggerBlock.BIRTH, muzzle);
        muzzle.inherit("position");
        muzzle.start(SetAttributeBlock.Lifetime.class).input("value", 0.05f);
        muzzle.start(SetAttributeBlock.Size.class).onTheWay(0.5f, 0.9f);
        muzzle.start(SetAttributeBlock.Color.class).input("value", light(5, 3.4f, 1.6f));
        muzzle.output(QuadOutputContext.class).material(MaterialLibrary.get("light:glow"), BlendMode.Preset.ADDITIVE);
        muzzle.output(LightOutputContext.class).option(LightOutputContext.MOST, 2).input("range", 7f).input("intensity", 5f);

        var chips = graph.system().named("chips").capacity(512).world();
        shots.trigger(TriggerBlock.COLLISION, chips).input("count", 6);
        chips.inherit("position");
        chips.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.RANDOM).input("min", 1f).input("max", 5f);
        sparks(chips, 0.15f, 0.5f, 0.02f);
    }

    private void sparks(VFXSystemBuilder sparks, float shortest, float longest, float size) {
        sparks.start(SetAttributeBlock.Lifetime.class).onTheWay(shortest, longest);
        sparks.start(SetAttributeBlock.Size.class).onTheWay(size, size * 2);
        sparks.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 5));
        sparks.update(GravityBlock.class).input("force", down(11));
        sparks.update(DragBlock.class).input("drag", 0.8f);
        sparks.update(CollideBlocksBlock.class).input("bounce", 0.4f).input("friction", 0.3f);
        var streaks = sparks.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        streaks.block(StretchBlock.class).input("bySpeed", 0.5f).input("most", 7f);
        fade(streaks, 0xFFFFF0C8, 0xFFFFA83C, 0xFFFF4A14, 0x00A01000);
    }

    /** Blows the smoke out of its way, with a cloud of dirt that is gone soon. */
    private void blast() {
        var blast = graph.system().named("blast").capacity(8).world().on("blast");
        give(blast.spawn(SpawnBurstBlock.class).called("By itself").input("time", 10f), "count", OWN_BLASTS);
        var told = compare(length(source("position")), "greater", 0.001f);
        give(blast.start(SetAttributeBlock.Position.class).called("Where the event says"), "value", add(when(told, source("position"), BLAST_AT), new Vector3f(0, GROUND + 0.6f, 0)));
        blast.start(SetAttributeBlock.Lifetime.class).input("value", 0.6f);
        blast.start(SetAttributeBlock.Color.class).input("value", light(9, 5, 2.2f));
        var clears = blast.output(FeedSmokeContext.class).called("Clears a ball").option(SystemReference.SYSTEM, CANISTER).input("radius", 3.6f).input("smokeRate", 0f).input("heatRate", 0f).input("carry", 0f);
        give(clears, "clearRate", when(compare(age(), "less", 0.3f), 60f, 0f));
        var left = minus(1f, times(age(), 1 / 0.6f));
        give(blast.output(LightOutputContext.class).option(LightOutputContext.MOST, 1).input("range", 16f).input("intensity", 24f).block(SetAttributeBlock.Alpha.class), "value", times(left, times(left, left)));
        var flash = blast.output(QuadOutputContext.class).called("Flash").material(MaterialLibrary.get("light:glow"), BlendMode.Preset.ADDITIVE);
        flash.block(SetAttributeBlock.Size.class).input("value", 7f);
        give(flash.block(SetAttributeBlock.Alpha.class), "value", exp(times(age(), -22f)));

        var dirt = off(blast, "dirt", 512, 150);
        dirt.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("vector", new Vector3f(0, 1, 0)).input("spread", 72f).input("min", 2f).input("max", 15f);
        dirt.start(SetAttributeBlock.Lifetime.class).onTheWay(0.12f, 0.6f);
        dirt.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.42f, 0.39f, 0.35f, 1, 1), new HDRColor(0.72f, 0.69f, 0.64f, 1, 1));
        dirt.update(DragBlock.class).input("drag", 2.6f);
        var feed = dirt.output(FeedSmokeContext.class).option(SystemReference.SYSTEM, CANISTER).option(SmokeOutputContext.ALONG, SmokeOutputContext.ON_WAY)
                .input("radius", 0.42f).input("smokeRate", 8f).input("carry", 8f);
        give(feed, "heatRate", times(exp(times(age(), -9f)), 26f));

        var sparks = off(blast, "sparks", 1024, 260);
        sparks.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("vector", new Vector3f(0, 1, 0)).input("spread", 86f).input("min", 3f).input("max", 19f);
        sparks(sparks, 0.3f, 1.3f, 0.02f);

        var stones = off(blast, "stones", 128, 46);
        stones.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("vector", new Vector3f(0, 1, 0)).input("spread", 74f).input("min", 3f).input("max", 11f);
        stones.start(SetAttributeBlock.Lifetime.class).onTheWay(1.4f, 3f);
        stones.start(SetAttributeBlock.Size.class).onTheWay(0.05f, 0.15f);
        stones.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        stones.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.2f, 0.19f, 0.18f, 1, 1));
        stones.update(GravityBlock.class);
        stones.update(CollideBlocksBlock.class).input("bounce", 0.3f).input("friction", 0.4f);
        stones.update(SpinBlock.class).input("max", 700f);
        overLife(stones.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(lit(0.35f, 0.2f), BlendMode.Preset.OPAQUE)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/pebble.obj"))))), "size", 1f, 0f, 0.85f);
    }

    private VFXSystemBuilder off(VFXSystemBuilder blast, String name, int capacity, int count) {
        var system = graph.system().named(name).capacity(capacity).world();
        blast.trigger(TriggerBlock.BIRTH, system).input("count", count);
        system.inherit("position");
        return system;
    }
}
