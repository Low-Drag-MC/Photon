package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.nodes.artistic.gradient.SampleGradientNode;
import com.lowdragmc.kilagraph.rendertype.nodes.input.basic.Vec3Node;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.AndNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.BranchNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.CompareNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.AddNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.interpolation.LerpNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.range.RemapNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.AttractBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidFoamBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LiquidOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.LiquidDropNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NoiseNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ShapeDistanceNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ShapePointNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import org.joml.Vector3f;

/** What particles do that push each other about: water that bursts, runs and foams, and sand. */
final class LiquidPresets extends PresetBuilder {
    private LiquidPresets(VFXGraph graph) {
        super(graph);
    }

    private static VFXSystemBuilder.Node liquid(VFXSystemBuilder system, Vector3f size, Vector3f center, int resolution) {
        return system.update(LiquidBlock.class).option(LiquidBlock.BOX_SIZE, size).option(LiquidBlock.BOX_CENTER, center)
                .option(LiquidBlock.RESOLUTION, resolution);
    }

    /** A slab of it comes in and goes ahead, as much as the gap it comes through lets in. */
    private void pours(VFXSystemBuilder system, Vector3f size, Vector3f center, Vector3f velocity, float perSecond) {
        system.spawn(SpawnRateBlock.class).input("rate", perSecond);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "box").input("size", size).input("center", center);
        system.start(SetAttributeBlock.Velocity.class).input("value", velocity);
    }

    private VFXSystemBuilder.Node drop(String output, VFXSystemBuilder.Node to, String input) {
        var drop = graph.node(LiquidDropNode.class);
        wire(drop, output, to, input);
        return drop;
    }

    /** Flecks of white that fly off where it is thin and fast. */
    private VFXSystemBuilder spray(VFXSystemBuilder water, int most, float rate, float fast) {
        var spray = graph.system().named("spray").capacity(most).world();
        var trigger = water.trigger(TriggerBlock.OVER_TIME, spray).input("rate", rate);
        var thin = graph.node(CompareNode.class).option("op", "greater").input("b", 0.5f);
        drop("spray", thin, "a").input("fast", fast);
        wire(thin, "out", trigger, VFXBlock.ONLY_WHEN);
        spray.inherit("position", "velocity");
        spray.start(SetAttributeBlock.Velocity.class).option(Composition.OPTION, Composition.ADD).between(new Vector3f(-0.6f, 0, -0.6f), new Vector3f(0.6f, 1.2f, 0.6f));
        spray.start(SetAttributeBlock.Lifetime.class).onTheWay(0.25f, 0.7f);
        spray.start(SetAttributeBlock.Size.class).onTheWay(0.02f, 0.06f);
        spray.update(GravityBlock.class);
        spray.update(CollideBlocksBlock.class).input("bounce", 0.1f).input("friction", 0.5f);
        var output = spray.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.SOFT_CIRCLE), BlendMode.Preset.ALPHA);
        output.block(StretchBlock.class).input("bySpeed", 0.25f).input("most", 3f);
        fade(output, 0x00FFFFFF, 0xE0F4FAFF, 0xC0E8F4FF, 0x00E0F0FF);
        return spray;
    }

    /** Its drops grow smaller before they are gone. */
    private void shrinks(VFXSystemBuilder.Context output, float rise, float fall) {
        wire(graph.node(EnvelopeNode.class).input("rise", rise).input("fall", fall), "value", output, "dropSize");
    }

    /** Water that shoots out ahead and bursts on whoever and whatever is in its way. */
    static void jet(VFXGraph graph) {
        new LiquidPresets(graph).jet();
        graph.arrange();
    }

    /** Rapids that part around whoever this is played on, as if there was something around them. */
    static void forceField(VFXGraph graph) {
        new LiquidPresets(graph).forceField();
        graph.arrange();
    }

    private void forceField() {
        var water = graph.system().named("rapids").capacity(260_000).world();
        pours(water, new Vector3f(8.4f, 0.65f, 0.6f), new Vector3f(0, GROUND + 0.4f, -7.6f), new Vector3f(0, 0, 4.5f), 50_000);
        water.start(SetAttributeBlock.Lifetime.class).input("value", 20f);
        water.update(GravityBlock.class);
        // what keeps going is pushed on, or it would come to rest on the flat
        water.update(ForceBlock.class).called("Downhill").input("force", new Vector3f(0, 0, 2.5f));
        water.update(TurbulenceBlock.class).called("Over a rough bed").input("strength", 15f).input("frequency", 1.1f).input("octaves", 2).input("evolution", 1.6f);
        var field = water.update(AttractBlock.class).called("Keeps it away").input("falloff", 0.6f);
        graph.expose("force", TypeHandles.FLOAT, -60f, field.model(), "strength");
        graph.expose("radius", TypeHandles.FLOAT, 2.4f, field.model(), "radius");
        // it turns white sooner where it is held up
        var foam = water.update(LiquidFoamBlock.class).input("amount", 0.6f).input("speed", 2.2f).input("patchSize", 0.35f).input("foamLife", 0.8f);
        var ring = graph.node(ShapeDistanceNode.class).option(ShapePorts.OPTION, "sphere");
        graph.read("radius", ring.model(), "radius");
        var sooner = graph.node(RemapNode.class).input("inMin", 0f).input("inMax", 2.5f).input("outMin", 2.5f).input("outMax", 7.5f);
        wire(ring, "distance", sooner, "in");
        wire(sooner, "out", foam, "stirring");
        liquid(water, new Vector3f(10, 3.5f, 19), new Vector3f(0, 1.2f, 1.4f), 152).option(LiquidBlock.PER_CELL, 4f);
        graph.expose("color", TypeHandles.HDR_COLOR, new HDRColor(0.75f, 0.95f, 1, 1, 1), water.start(SetAttributeBlock.Color.class).model(), "value");
        var looks = water.output(LiquidOutputContext.class)
                .input(LiquidOutputContext.MURK, 1.6f).input(LiquidOutputContext.ABSORPTION, 1.4f).input(LiquidOutputContext.FOAM_EDGE, 0.7f);
        graph.expose("depthColor", TypeHandles.HDR_COLOR, new HDRColor(0.22f, 0.42f, 0.52f, 1, 1), looks.model(), LiquidOutputContext.TINT);
        var view = water.output(LiquidOutputContext.class).option(LiquidOutputContext.KIND, LiquidOutputContext.GRAINS).input(LiquidOutputContext.GRAIN_SIZE, 0.05f);
        var tone = graph.node(SampleGradientNode.class).input("gradient", gradient(0xFF0A2A8C, 0xFF1E78E6, 0xFF3C96FF, 0xFFFF7A1E, 0xFFFF5A08));
        var share = graph.node(MultiplyNode.class).input("b", 0.12f);
        drop("speed", share, "a");
        wire(share, "out", tone, "time");
        wire(tone, "color", view.block(SetAttributeBlock.Color.class).called("Blue is slow, orange fast"), "value");
        var finer = graph.node(LerpNode.class).input("a", 1f).input("b", 0.6f);
        drop("spray", finer, "t");
        var one = graph.node(BranchNode.class).input("t", 0f);
        wire(finer, "out", one, "f");
        var other = graph.node(BranchNode.class).input("t", 1f).input("f", 0f);
        graph.expose("showSpeed", TypeHandles.BOOL, false, one.model(), "predicate");
        graph.read("showSpeed", other.model(), "predicate");
        wire(one, "out", looks, "dropSize");
        wire(other, "out", view, "dropSize");
        spray(water, 12_000, 6, 4);
    }

    /** Water that comes out of a gate ahead of it, falls, and goes where the ground lets it. */
    static void floodgate(VFXGraph graph) {
        new LiquidPresets(graph).floodgate();
        graph.arrange();
    }

    private void floodgate() {
        var water = graph.system().named("creek").capacity(240_000).world();
        pours(water, new Vector3f(2.6f, 0.9f, 0.5f), new Vector3f(0, 0, 0), new Vector3f(0, -0.5f, 3), 20_000);
        water.start(SetAttributeBlock.Lifetime.class).input("value", 12f);
        water.update(GravityBlock.class);
        water.update(TurbulenceBlock.class).input("strength", 5f).input("frequency", 0.8f).input("evolution", 1.2f);
        water.update(LiquidFoamBlock.class).input("amount", 0.8f).input("speed", 2f).input("stirring", 5f).input("patchSize", 0.8f).input("foamLife", 1.6f);
        liquid(water, new Vector3f(16, 9, 17), new Vector3f(0.5f, -2.5f, 7.8f), 112).option(LiquidBlock.PER_CELL, 6f).option(LiquidBlock.MIXING, 0.4f);

        // what comes out together has a color of its own, and is drawn out into streaks on its way
        var travelled = graph.node(MultiplyNode.class).input("a", -3f);
        wire(graph.node(EffectTimeNode.class), "time", travelled, "b");
        var there = graph.node(AddNode.class);
        wire(attribute("position"), "value", there, "a");
        var back = graph.node(Vec3Node.class);
        wire(travelled, "out", back, "z");
        wire(back, "out", there, "b");
        var cloud = graph.node(NoiseNode.class).input("frequency", 0.9f).input("octaves", 2);
        wire(there, "out", cloud, "position");
        var share = graph.node(RemapNode.class).input("inMin", -0.3f).input("inMax", 0.3f).input("outMin", 0f).input("outMax", 1f);
        wire(cloud, "value", share, "in");
        var tone = graph.node(SampleGradientNode.class);
        graph.expose("colors", RenderTypeGraphTypes.GRADIENT, gradient(0xFF0A62B8, 0xFF12A0DA, 0xFF32D2D0, 0xFF1CB080), tone.model(), "gradient");
        wire(share, "out", tone, "time");
        wire(tone, "color", water.start(SetAttributeBlock.Color.class), "value");

        var surface = water.output(LiquidOutputContext.class).input(LiquidOutputContext.MURK, 5f)
                .input(LiquidOutputContext.MIRRORING, 0.7f).input(LiquidOutputContext.ROUGHNESS, 0.3f).input(LiquidOutputContext.SMOOTHING, 1.4f)
                .input(LiquidOutputContext.FOAM_EDGE, 0.1f).input(LiquidOutputContext.FROTH, 0.35f);
        graph.expose("depthColor", TypeHandles.HDR_COLOR, new HDRColor(0.3f, 0.75f, 0.85f, 1, 1), surface.model(), LiquidOutputContext.TINT);
        spray(water, 8_000, 3, 3.5f);
    }

    /** A bed of sand with more of it poured on top: it piles up, slides, and keeps the marks of who goes through. */
    static void sand(VFXGraph graph) {
        new LiquidPresets(graph).sand();
        graph.arrange();
    }

    private void sand() {
        var sand = graph.system().named("sand").capacity(120_000).world();
        sand.spawn(SpawnBurstBlock.class).called("The bed").input("count", 90_000f);
        var pouring = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.EFFECT_TIME).input("begins", 0.6f).input("rise", 0.2f).input("ends", 13f).input("fall", 0.4f);
        var much = graph.node(MultiplyNode.class);
        wire(pouring, "value", much, "a");
        graph.expose("pours", TypeHandles.FLOAT, 2000f, much.model(), "b");
        wire(much, "out", sand.spawn(SpawnRateBlock.class).called("What is poured"), "rate");

        var later = graph.node(CompareNode.class).option("op", "greater").input("b", 0.3f);
        wire(graph.node(EffectTimeNode.class), "time", later, "a");
        var bed = graph.node(ShapePointNode.class).option(ShapePorts.OPTION, "box").input("size", new Vector3f(7.5f, 0.35f, 4)).input("center", new Vector3f(0, GROUND + 0.18f, 0));
        var above = graph.node(ShapePointNode.class).option(ShapePorts.OPTION, "box").input("size", new Vector3f(0.32f, 0.1f, 0.32f)).input("center", new Vector3f(-1.7f, 2.3f, -0.6f));
        wire(random3(), "value", bed, "numbers");
        wire(random3(), "value", above, "numbers");
        var where = graph.node(BranchNode.class);
        wire(later, "out", where, "predicate");
        wire(above, "position", where, "t");
        wire(bed, "position", where, "f");
        wire(where, "out", sand.start(SetAttributeBlock.Position.class), "value");
        var fast = graph.node(BranchNode.class).input("t", -2.2f).input("f", 0f);
        wire(later, "out", fast, "predicate");
        var down = graph.node(Vec3Node.class);
        wire(fast, "out", down, "y");
        wire(down, "out", sand.start(SetAttributeBlock.Velocity.class), "value");
        sand.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var grain = graph.node(SampleGradientNode.class);
        graph.expose("colors", RenderTypeGraphTypes.GRADIENT, gradient(0xFFC79A66, 0xFFDDB680, 0xFFEFD3A2), grain.model(), "gradient");
        wire(graph.node(RandomNode.class), "value", grain, "time");
        wire(grain, "color", sand.start(SetAttributeBlock.Color.class), "value");

        sand.update(GravityBlock.class);
        liquid(sand, new Vector3f(10, 4.2f, 7), new Vector3f(0, 1.5f, 0), 116).option(LiquidBlock.MATERIAL, LiquidBlock.SAND).option(LiquidBlock.PER_CELL, 6f).input("restAngle", 33f);
        var gone = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.EFFECT_TIME).option(EnvelopeNode.UNTIL, EnvelopeNode.STOPPED).input("rise", 0f).input("fall", 1.2f);
        wire(gone, "over", sand.update(KillBlock.class), "condition");
        var output = sand.output(LiquidOutputContext.class).option(LiquidOutputContext.KIND, LiquidOutputContext.GRAINS).input(LiquidOutputContext.GRAIN_SIZE, 0.022f).input(LiquidOutputContext.RELIEF, 0.8f);
        wire(gone, "value", output, "dropSize");

        var dust = graph.system().named("dust").capacity(3_000).world();
        var trigger = sand.trigger(TriggerBlock.OVER_TIME, dust).input("rate", 9f);
        var stirred = graph.node(CompareNode.class).option("op", "greater").input("b", 1.4f);
        drop("speed", stirred, "a");
        // one in so many of them, or a few would make it all
        var some = graph.node(CompareNode.class).option("op", "greater").input("b", 0.955f);
        wire(graph.node(RandomNode.class), "value", some, "a");
        var both = graph.node(AndNode.class);
        wire(stirred, "out", both, "a");
        wire(some, "out", both, "b");
        wire(both, "out", trigger, VFXBlock.ONLY_WHEN);
        dust.inherit("position", "velocity", "color");
        dust.start(SetAttributeBlock.Velocity.class).option(Composition.OPTION, Composition.ADD).between(new Vector3f(-0.3f, 0.1f, -0.3f), new Vector3f(0.3f, 0.5f, 0.3f));
        dust.start(SetAttributeBlock.Lifetime.class).onTheWay(0.7f, 1.6f);
        dust.start(SetAttributeBlock.Size.class).onTheWay(0.25f, 0.6f);
        dust.update(DragBlock.class).input("drag", 3f);
        var puff = dust.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.SOFT_CIRCLE), BlendMode.Preset.ALPHA);
        fade(puff, 0x00FFFFFF, 0x38FFFFFF, 0x1CFFFFFF, 0x00FFFFFF);
        overLife(puff, "size", 0.6f, 1.8f);
    }

    private void jet() {
        var water = graph.system().named("water").capacity(140_000).world();
        var speed = water.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("vector", new Vector3f(0, 0, 1)).input("spread", 2f);
        graph.expose("speed", TypeHandles.FLOAT, 6f, speed.model(), "min");
        graph.read("speed", speed.model(), "max");
        // as much as the mouth it comes from holds at that speed
        wire(times("speed", 8000f), "out", water.spawn(SpawnRateBlock.class), "rate");
        water.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").option(Sampling.OPTION, Sampling.EVEN).input("radius", 0.34f).input("angles", new Vector3f(90, 0, 0));
        water.start(SetAttributeBlock.Lifetime.class).onTheWay(1.7f, 2.4f);
        graph.expose("color", TypeHandles.HDR_COLOR, new HDRColor(0.08f, 0.85f, 0.95f, 1, 1), water.start(SetAttributeBlock.Color.class).model(), "value");
        water.update(GravityBlock.class).input("force", down(3));
        water.update(ForceBlock.class).called("On and on").input("force", new Vector3f(0, 0, 6));
        water.update(TurbulenceBlock.class).input("strength", 14f).input("frequency", 2.6f).input("evolution", 1.5f);
        water.update(LiquidFoamBlock.class).input("amount", 0.15f).input("speed", 6f);
        liquid(water, new Vector3f(8, 5, 8), new Vector3f(0, 0, 3.2f), 112).option(LiquidBlock.COHESION, 0.05f);
        var output = water.output(LiquidOutputContext.class).input(LiquidOutputContext.MURK, 14f).input(LiquidOutputContext.SHINE, 5f).input(LiquidOutputContext.ROUGHNESS, 0.25f).input(LiquidOutputContext.MIRRORING, 2f).input(LiquidOutputContext.TINT, new HDRColor(0.25f, 0.45f, 0.8f, 1, 1));
        shrinks(output, 0, 0.3f);
    }
}
