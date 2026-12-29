package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.InheritBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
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
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import org.joml.Vector3f;

/** Something burning falls out of the sky and bursts: spikes of smoke shoot on the way it was going, and a cold light from the side is on all of it. */
final class MeteorPreset extends WiredPreset {
    private static final String TRAIL = "trail", CLOUD = "cloud", HEAT = "heat";
    private static final float LASTS = 9;
    private static final Parameter FROM = new Parameter("comesFrom", RenderTypeGraphTypes.VEC3, new Vector3f(24, 14, -9));
    private static final Parameter FALLS = parameter("fallsFor", 1.3f), SIZE = parameter("size", 1), COLD = parameter("coldLight", 1);
    private static final HDRColor HOT = new HDRColor(1, 0.5f, 0.12f, 1, 20), COOL = new HDRColor(1, 0.1f, 0.012f, 1, 9);

    private final VFXSystemBuilder meteor;

    private MeteorPreset(VFXGraph graph) {
        super(graph);
        meteor = graph.system().named("meteor").capacity(1).world();
    }

    static void build(VFXGraph graph) {
        var preset = new MeteorPreset(graph);
        preset.meteor();
        preset.trail();
        preset.cloud();
        preset.spikes();
        preset.pieces();
        preset.fires();
        preset.sparks();
        preset.stones();
        preset.ground();
        preset.lights();
    }

    /** Where what is thrown up goes: off the ground, and on. */
    private Out onwards() {
        return times(FROM, new Vector3f(-1, 0.8f, -1));
    }

    private VFXSystemBuilder born(String name, int capacity, int count) {
        var system = graph.system().named(name).capacity(capacity).world();
        meteor.trigger(TriggerBlock.DEATH, system).input("count", count);
        system.inherit("position");
        return system;
    }

    private Out lived() {
        return out(graph.node(AgeNode.class), "share");
    }

    private void meteor() {
        meteor.spawn(SpawnBurstBlock.class).input("count", 1f).input("time", 0.15f);
        give(meteor.start(SetAttributeBlock.Position.class), "value", FROM);
        give(meteor.start(SetAttributeBlock.Lifetime.class), "value", FALLS);
        give(meteor.start(SetAttributeBlock.Velocity.class).called("To where the effect is"), "value", over(times(FROM, -1f), FALLS));
        give(meteor.start(SetAttributeBlock.Size.class), "value", times(SIZE, 0.9f));
        meteor.start(SetAttributeBlock.AngularVelocity.class).input("value", new Vector3f(160, 90, 220));
        meteor.update(CollideBlocksBlock.class).option("kill", true).option("radiusFrom", "Nothing");

        var rock = meteor.output(MeshOutputContext.class).called("Rock").option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.OPAQUE)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/pebble.obj")))));
        rock.block(SetAttributeBlock.Color.class).input("value", light(9, 4.2f, 1.2f));
        glow(meteor, "Core", 3.4f, light(7, 4.4f, 2.2f));
        glow(meteor, "Glow", 11, light(0.8f, 0.3f, 0.08f));
    }

    private void glow(VFXSystemBuilder system, String name, float size, HDRColor color) {
        var glow = system.output(QuadOutputContext.class).called(name).material(MaterialLibrary.get("light:glow"), BlendMode.Preset.ADDITIVE);
        multiply(glow.block(SetAttributeBlock.Size.class), size);
        glow.block(SetAttributeBlock.Color.class).input("value", color);
    }

    private static VFXSystemBuilder.Context gas(VFXSystemBuilder.Context gas, Vector3f size, Vector3f center, int cells) {
        return gas.option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).option(SmokeOutputContext.BOX_SIZE, size).option(SmokeOutputContext.BOX_CENTER, center)
                .option(SmokeOutputContext.RESOLUTION, cells).option(SmokeOutputContext.HOT, HOT).option(SmokeOutputContext.COOL, COOL).option(SmokeOutputContext.HOT_AT, 1.4f)
                .option(SmokeOutputContext.WEIGHT, 0.12f).option(SmokeOutputContext.FIRE_LIGHT, 0.3f);
    }

    /** What it leaves on its way is a gas of its own, as it is there before the other and gone sooner. */
    private void trail() {
        var trail = graph.system().named(TRAIL).capacity(1024).world();
        meteor.trigger(TriggerBlock.OVER_DISTANCE, trail).input("rate", 7f);
        trail.inherit("position", "size");
        trail.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").option(Composition.OPTION, Composition.ADD).input("radius", 0.3f);
        trail.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-1), new Vector3f(1));
        trail.start(SetAttributeBlock.Lifetime.class).onTheWay(0.08f, 0.3f);
        trail.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.62f, 0.6f, 0.6f, 1, 1));
        var gas = gas(trail.output(SmokeOutputContext.class), new Vector3f(27, 17, 13), new Vector3f(12, 7.3f, -4.5f), 120)
                .input("smokeRate", 11f).input("heatRate", 22f).input("carry", 5f)
                .option(SmokeOutputContext.DISSIPATION, 0.4f).option(SmokeOutputContext.COOLING, 2.2f).option(SmokeOutputContext.BUOYANCY, 0.8f)
                .option(SmokeOutputContext.VORTICITY, 1f).option(SmokeOutputContext.TURBULENCE, 1.5f).option(SmokeOutputContext.TURBULENCE_SIZE, 1f)
                .option(SmokeOutputContext.THICKNESS, 6f);
        give(gas, "radius", times(get("size"), 0.42f));
    }

    /** The heart of it, which the spikes shoot out of. */
    private void cloud() {
        var cloud = born(CLOUD, 256, 80);
        cloud.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").option(Composition.OPTION, Composition.ADD).input("radius", 0.7f).input("center", new Vector3f(0, 0.5f, 0));
        give(cloud.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 75f).input("min", 2f).input("max", 13f), "vector", onwards());
        cloud.start(SetAttributeBlock.Lifetime.class).onTheWay(0.2f, 1.1f);
        cloud.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.5f, 0.48f, 0.47f, 1, 1), new HDRColor(0.75f, 0.74f, 0.73f, 1, 1));
        cloud.update(DragBlock.class).input("drag", 2.5f);
        gas(cloud.output(SmokeOutputContext.class), new Vector3f(19, 11, 16), new Vector3f(-4.5f, 5, 2), 150)
                .input("radius", 0.55f).input("smokeRate", 4f).input("heatRate", 13f).input("carry", 9f)
                .option(SmokeOutputContext.DISSIPATION, 0.16f).option(SmokeOutputContext.COOLING, 1.15f).option(SmokeOutputContext.BUOYANCY, 1f)
                .option(SmokeOutputContext.EXPANSION, 0.12f).option(SmokeOutputContext.DRAG, 0.5f)
                .option(SmokeOutputContext.VORTICITY, 1f).option(SmokeOutputContext.TURBULENCE, 0.9f).option(SmokeOutputContext.TURBULENCE_SIZE, 1f)
                .option(SmokeOutputContext.THICKNESS, 9f).option(SmokeOutputContext.LAMP_SHADOWS, 3);
    }

    /** What leaves smoke wherever it goes, less and less hot. */
    private void smoking(VFXSystemBuilder system, String name, float perBlock, float smoke, Object heat) {
        give(own(system.update(SetAttributeBlock.Any.class), HEAT, "Float"), "value", heat);
        var puffs = graph.system().named(name).capacity(8192).world();
        system.trigger(TriggerBlock.OVER_DISTANCE, puffs).input("rate", perBlock);
        puffs.inherit("position", "velocity", "size", "color");
        own(puffs.start(InheritBlock.class), HEAT, "Float");
        puffs.start(SetAttributeBlock.Lifetime.class).input("value", 0.1f);
        puffs.update(DragBlock.class).input("drag", 14f);
        var feed = puffs.output(FeedSmokeContext.class).option(SystemReference.SYSTEM, CLOUD).input("smokeRate", smoke).input("carry", 7f);
        give(give(feed, "radius", get("size")), "heatRate", get(HEAT, "Float"));
    }

    private void spikes() {
        var spikes = born("spikes", 512, 210);
        spikes.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").option(Composition.OPTION, Composition.ADD).input("radius", 0.4f).input("center", new Vector3f(0, 0.4f, 0));
        give(spikes.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 66f).input("min", 10f).input("max", 42f), "vector", onwards());
        spikes.start(SetAttributeBlock.Lifetime.class).onTheWay(0.35f, 0.9f);
        spikes.start(SetAttributeBlock.Size.class).onTheWay(0.14f, 0.34f);
        spikes.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.6f, 0.59f, 0.58f, 1, 1), new HDRColor(0.8f, 0.8f, 0.8f, 1, 1));
        spikes.update(GravityBlock.class).input("force", down(5));
        spikes.update(DragBlock.class).input("drag", 3.4f);
        spikes.update(CollideBlocksBlock.class).option("kill", true).option("radiusFrom", "Nothing");
        smoking(spikes, "smoke of spikes", 5, 12, times(minus(1f, rise(0f, 0.6f, lived())), 30f));
    }

    /** A few that go far, burning as they fly. */
    private void pieces() {
        var pieces = born("burning pieces", 32, 16);
        give(pieces.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 80f).input("min", 9f).input("max", 17f), "vector", onwards());
        pieces.start(SetAttributeBlock.Lifetime.class).onTheWay(1.2f, 2.2f);
        pieces.start(SetAttributeBlock.Size.class).onTheWay(0.09f, 0.15f);
        pieces.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.75f, 0.75f, 0.76f, 1, 1));
        pieces.update(GravityBlock.class).input("force", down(9));
        pieces.update(DragBlock.class).input("drag", 0.35f);
        pieces.update(CollideBlocksBlock.class).input("bounce", 0.3f).input("friction", 0.5f);
        smoking(pieces, "smoke of pieces", 8, 14, times(minus(1f, rise(0.2f, 0.8f, lived())), 18f));
        var heads = pieces.output(QuadOutputContext.class).called("Burning head").material(MaterialLibrary.get("light:orb"), BlendMode.Preset.ADDITIVE);
        multiply(heads.block(SetAttributeBlock.Size.class), 4f);
        heads.block(SetAttributeBlock.Color.class).input("value", light(6, 3.4f, 1.6f));
        overLife(heads, "alpha", 1f, 0f, 0.6f);
    }

    /** What burns on where it came down. */
    private void fires() {
        var fires = born("fires", 128, 70);
        fires.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").option(Composition.OPTION, Composition.ADD).input("radius", 1.3f).input("center", new Vector3f(0, 0.2f, 0));
        fires.start(SetAttributeBlock.Lifetime.class).onTheWay(1f, LASTS - 3);
        fires.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.3f, 0.29f, 0.28f, 1, 1));
        var feed = fires.output(FeedSmokeContext.class).option(SystemReference.SYSTEM, CLOUD).input("radius", 0.24f).input("smokeRate", 0.5f);
        give(feed, "heatRate", mix(9f, 2f, lived()));
    }

    private void sparks() {
        var sparks = born("sparks", 4096, 900);
        give(sparks.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 85f).input("min", 3f).input("max", 24f), "vector", onwards());
        sparks.start(SetAttributeBlock.Lifetime.class).onTheWay(0.3f, 2.2f);
        sparks.start(SetAttributeBlock.Size.class).onTheWay(0.02f, 0.05f);
        sparks.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 5));
        sparks.update(GravityBlock.class).input("force", down(10));
        sparks.update(DragBlock.class).input("drag", 0.9f);
        sparks.update(CollideBlocksBlock.class).input("bounce", 0.4f).input("friction", 0.3f);
        var streaks = sparks.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        streaks.block(StretchBlock.class).input("bySpeed", 0.5f).input("most", 8f);
        fade(streaks, 0xFFFFF0C8, 0xFFFFA83C, 0xFFFF4A14, 0x00A01000);
    }

    private void stones() {
        var stones = born("stones", 128, 90);
        give(stones.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 80f).input("min", 3f).input("max", 15f), "vector", onwards());
        stones.start(SetAttributeBlock.Lifetime.class).onTheWay(LASTS - 4, LASTS);
        stones.start(SetAttributeBlock.Size.class).onTheWay(0.08f, 0.34f);
        stones.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        stones.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.1f, 0.095f, 0.09f, 1, 1), new HDRColor(0.26f, 0.25f, 0.24f, 1, 1));
        stones.update(GravityBlock.class);
        stones.update(CollideBlocksBlock.class).input("bounce", 0.3f).input("friction", 0.4f);
        stones.update(SpinBlock.class).input("max", 700f);
        var output = stones.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(lit(0.35f, 0.2f), BlendMode.Preset.OPAQUE)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/pebble.obj")))));
        overLife(output, "size", 1f, 0f, 0.92f);
    }

    private void ground() {
        var ground = born("scorched ground", 1, 1);
        ground.start(SetAttributeBlock.Lifetime.class).input("value", LASTS);
        give(ground.start(SetAttributeBlock.Size.class), "value", times(SIZE, 7f));
        var burnt = ground.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(MaterialLibrary.get("decal:scorch"), BlendMode.Preset.ALPHA);
        burnt.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.GROUND);
        overLife(burnt, "alpha", 1f, 0f, 0.8f);
    }

    private void lights() {
        var falling = meteor.output(LightOutputContext.class).option(LightOutputContext.MOST, 1).input("range", 18f).input("intensity", 9f);
        falling.block(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.52f, 0.2f, 1, 1));

        var flash = born("flash", 1, 1);
        flash.start(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).input("value", new Vector3f(0, 1.6f, 0));
        flash.start(SetAttributeBlock.Lifetime.class).input("value", LASTS - 2);
        flash.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.5f, 0.18f, 1, 1));
        var shows = out(graph.node(AgeNode.class), "age");
        var burst = times(exp(times(shows, -4f)), 22f);
        var burns = times(times(minus(1f, lived()), randomPer(Per.PARTICLE, 0.75f, 1.2f, 14)), 5f);
        give(flash.output(LightOutputContext.class).option(LightOutputContext.MOST, 1).option(LightOutputContext.SHADOWS, true).input("range", 22f), "intensity", add(burst, burns));
        var white = flash.output(QuadOutputContext.class).called("Flash").material(MaterialLibrary.get("light:glow"), BlendMode.Preset.ADDITIVE);
        white.block(SetAttributeBlock.Size.class).input("value", 13f);
        give(white.block(SetAttributeBlock.Color.class), "value", times(color(light(5, 2.8f, 1.2f)), exp(times(shows, -9f))));

        var cold = graph.system().named("cold light").capacity(1);
        cold.spawn(SpawnBurstBlock.class).input("count", 1f);
        cold.start(SetAttributeBlock.Position.class).input("value", new Vector3f(-14, 12, -2));
        cold.start(SetAttributeBlock.Lifetime.class).input("value", LASTS + 4);
        cold.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.12f, 0.55f, 1, 1, 1));
        var spot = cold.output(LightOutputContext.class).option(LightOutputContext.MOST, 1).option(LightOutputContext.SPOT, true).option(LightOutputContext.SHADOWS, true)
                .input("range", 42f).input("innerAngle", 32f).input("outerAngle", 62f).input("volumetric", 0.14f);
        give(spot, "direction", vec3(1f, -0.65f, 0.2f));
        var shown = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, "Life").input("begins", 0f).input("rise", 0.04f).input("ends", 0.88f).input("fall", 0.12f);
        give(spot, "intensity", times(times(COLD, 380f), out(shown, "value")));
    }
}
