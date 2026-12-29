package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.artistic.adjustment.HueNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.trigonometry.Atan2Node;
import com.lowdragmc.kilagraph.rendertype.nodes.math.vector.CrossNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.AddToGridBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.BendBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.FlowAlongBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KeepVolumeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LimitSpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SwirlBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.BlockAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.CellNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GridValueNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NearestEntityNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NoiseNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBlocksNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RotateNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RotationNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** Air that goes along with whoever moves through it, and what stands, lies and floats in it. */
final class WindPreset extends WiredPreset {
    private static final String WIND = "wind";
    private static final int WIDE = 60, HIGH = 14, BLADES = 30_000, POINTS = 4;
    private static final float CELL = 0.5f;
    /** How far the grass goes to each side. */
    private static final float FIELD = 10f;
    /** Of its own: how much more room the air wants, and where a blade stands and how long it is. */
    private static final String SWELL = "swell", ROOT = "root", TALL = "tall";

    private final Out time;

    private WindPreset(VFXGraph graph) {
        super(graph);
        time = out(graph.node(EffectTimeNode.class), "time");
    }

    static void build(VFXGraph graph) {
        var preset = new WindPreset(graph);
        preset.air();
        preset.blast();
        preset.slash();
        preset.grass();
        preset.dust();
        preset.leaves();
        graph.arrange();
    }

    /** The wind where the particle is. */
    private VFXSystemBuilder.Node wind() {
        return graph.node(GridValueNode.class).option(SystemReference.SYSTEM, WIND);
    }

    private Out windAt(Out place) {
        return out(give(wind(), "position", place), "value");
    }

    private static Vector3f up(float far) {
        return new Vector3f(0, far, 0);
    }

    // ---- the air -----------------------------------------------------------------------------

    private void air() {
        var air = graph.system().named(WIND).grid(WIDE, HIGH, WIDE, new Vector3f(WIDE * CELL, HIGH * CELL, WIDE * CELL)).world();
        wire(graph.node(BlockAtNode.class), "solid", own(air.update(SetAttributeBlock.Any.class), "solid", "Bool").called("Blocks in the way"), "value");
        air.update(FlowAlongBlock.class);
        air.update(SwirlBlock.class).input("strength", 3f);

        // gusts that come across the field one after the other
        var gusts = give(graph.node(NoiseNode.class), "position", minus(get("position"), times(new Vector3f(3.1f, 0, 1.2f), time))).input("frequency", 0.12f);
        var breeze = times(new Vector3f(1.7f, 0, 0.6f), mix(0.25f, 1f, rise(-0.3f, 0.45f, out(gusts, "value"))));
        give(velocity(air).called("A breeze").input("speed", 0.6f), "to", breeze);
        var who = graph.node(NearestEntityNode.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.OWNER, true).option(EntityOptions.RANGE, 16f);
        var moves = out(who, "velocity");
        var taken = times(minus(1f, rise(0f, 0.8f, out(who, "distance"))), rise(0.3f, 1.5f, length(moves)));
        give(give(velocity(air).called("Goes along with whoever moves"), "to", times(moves, 1.4f)), "speed", times(taken, 14f));
        air.update(LimitSpeedBlock.class).input("limit", 24f);
        own(air.update(ApproachBlock.class), SWELL, "Float").called("A blast is soon over").input("speed", 18f);
        var keep = air.stage(20).block(KeepVolumeBlock.class).option(KeepVolumeBlock.OBSTACLES, true).option(KeepVolumeBlock.BORDERS, KeepVolumeBlock.OPEN);
        give(keep, "expansion", get(SWELL, "Float"));

        var arrows = air.output(QuadOutputContext.class).option(OutputContext.CULL, true).option(OutputContext.SORT, OutputContext.SORT_OFF)
                .material(new TextureMaterial(KilaTextures.SOFT_CIRCLE), BlendMode.Preset.ADDITIVE);
        arrows.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.VELOCITY);
        var shown = both(false, compare(part(out(graph.node(CellNode.class), "cell"), "g"), "equal", (float) (HIGH / 2)));
        graph.expose("showWind", TypeHandles.BOOL, false, shown.node().model(), "a");
        give(arrows.block(SetAttributeBlock.Size.class), "value", when(shown, 0.05f, 0f));
        var way = get("velocity");
        give(arrows.block(SetAttributeBlock.Scale.class), "value", vec3(1f, add(times(least(length(way), 9f), 2.4f), 2f), 1f));
        var heading = give(give(graph.node(Atan2Node.class), "a", part(way, "b")), "b", part(way, "r"));
        var hue = give(give(graph.node(HueNode.class), "in", new Vector3f(1, 0.1f, 0.1f)), "offset", times(out(heading, "out"), (float) (180 / Math.PI)));
        give(arrows.block(SetAttributeBlock.Color.class), "value", times(out(hue, "out"), times(rise(0f, 5f, length(way)), 1.6f)));
    }

    private static VFXSystemBuilder.Node velocity(VFXSystemBuilder system) {
        return system.update(ApproachBlock.class).option(AttributeOption.ATTRIBUTE, "velocity");
    }

    /** What the game asks for: air pushed away in one place, or along with a blade. */
    private VFXSystemBuilder push(String name, float lasts) {
        var push = graph.system().named(name).capacity(4096).world().on(name);
        push.inherit("position");
        push.start(SetAttributeBlock.Lifetime.class).onTheWay(lasts * 0.6f, lasts);
        push.update(DragBlock.class).input("drag", 2.5f);
        give(leave(push), "value", get("velocity"));
        return push;
    }

    private static VFXSystemBuilder.Node leave(VFXSystemBuilder system) {
        return system.update(AddToGridBlock.class).option(SystemReference.SYSTEM, WIND).option(AddToGridBlock.MODE, AddToGridBlock.AVERAGE).option(AddToGridBlock.PER_SECOND, false);
    }

    /** About where it was called for. */
    private static VFXSystemBuilder.Node circle(VFXSystemBuilder system, float radius, float inner) {
        return system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.CIRCLE.id()).option(Composition.OPTION, Composition.ADD)
                .input("radius", radius).input("thickness", 1 - inner / radius);
    }

    private void blast() {
        var blast = push("blast", 0.5f);
        circle(blast, 1.2f, 0.4f);
        blast.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "direction").option(Composition.OPTION, Composition.ADD).onTheWay(new Vector3f(), up(0.55f));
        blast.start(SpeedBlock.class).input("min", 12f).input("max", 19f);
        // it takes up more and more room for a moment, or the air would only turn about in place
        give(own(leave(blast), SWELL, "Float"), "value", times(minus(1f, rise(0.02f, 0.14f, get("age"))), 90f));
    }

    private void slash() {
        var slash = push("slash", 0.35f);
        circle(slash, 2.6f, 1).input("arc", 220f).input("angles", up(20));
        slash.start(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).onTheWay(up(-0.3f), up(0.5f));
        var way = get("direction");
        var along = give(give(graph.node(CrossNode.class), "a", way), "b", new Vector3f(0, 1, 0));
        give(slash.start(SetAttributeBlock.Velocity.class), "value", add(add(times(out(along, "out"), 15f), times(way, 5f)), up(1.5f)));
    }

    // ---- what is in it -----------------------------------------------------------------------

    /** The ground below. */
    private VFXSystemBuilder.Node ground() {
        return graph.node(RaycastBlocksNode.class).input("distance", 14f);
    }

    private void anywhere(VFXSystemBuilder system, float above) {
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.PLANE.id()).input("size", new Vector2f(2 * FIELD)).input("center", up(6));
        give(system.start(SetAttributeBlock.Position.class), "value", add(out(ground(), "point"), up(above)));
    }

    /** Blades of a few points each about the object, each bent by the air over it. */
    private void grass() {
        var grass = graph.system().named("grass").strips(BLADES, POINTS);
        grass.spawn(SpawnBurstBlock.class).input("count", (float) BLADES);
        grass.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        grass.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.CIRCLE.id()).option(Per.OPTION, Per.STRIP)
                .input("radius", FIELD).input("center", up(6));
        var tuft = add(floor(times(get("position"), 2.2f)), 0.5f);
        var off = times(sine(times(vec3(part(tuft, "b"), 0f, part(tuft, "r")), 4.7f)), 0.35f);
        give(grass.start(SetAttributeBlock.Position.class).called("In tufts"), "value",
                mix(get("position"), over(add(tuft, off), 2.2f), randomPer(Per.STRIP, 0f, 0.45f)));
        var ground = ground();
        var flat = compare(part(out(ground, "normal"), "g"), "greater", 0.5f);
        give(grass.start(KillBlock.class).called("Only on the ground"), "condition", not(both(out(ground, "hit"), flat)));
        give(own(grass.start(SetAttributeBlock.Any.class), ROOT, "Vec3"), "value", out(ground, "point"));
        // thick in some places, bare in others
        var root = get(ROOT, "Vec3");
        var patches = give(graph.node(NoiseNode.class), "position", root).input("frequency", 0.28f);
        var thick = times(minus(1f, rise(0.75f * FIELD, FIELD, length(times(root, new Vector3f(1, 0, 1))))), rise(-0.6f, -0.1f, out(patches, "value")));
        give(grass.start(KillBlock.class).called("Bare places"), "condition", compare(randomPer(Per.STRIP, -0.04f, 0.96f), "greater", thick));
        var luck = randomPer(Per.STRIP, 0f, 1f);
        give(own(grass.start(SetAttributeBlock.Any.class), TALL, "Float"), "value", times(mix(0.4f, 1.1f, times(luck, luck)), mix(0.45f, 1f, thick)));

        var tall = get(TALL, "Float");
        var bend = grass.update(BendBlock.class).option(BendBlock.STANDS, PinBlock.PLACE).option(BendBlock.GIVES_WAY, true)
                .option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.OWNER, true).option(EntityOptions.RANGE, 16f);
        give(give(bend, "place", root), "length", tall);
        give(bend, "up", vec3(randomPer(Per.STRIP, -0.2f, 0.2f), 1f, randomPer(Per.STRIP, -0.2f, 0.2f)));
        give(bend, "wind", windAt(add(root, vec3(0f, add(times(tall, 0.5f), 0.25f), 0f))));
        give(bend, "swings", randomPer(Per.STRIP, 1.1f, 1.5f)).input("give", 0.25f);

        var blades = grass.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.OPAQUE);
        overLife(blades, "size", 0.028f, 0.003f).option(Composition.OPTION, Composition.OVERWRITE).option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.ALONG_STRIP);
        var straw = mix(color(light(0.62f, 0.43f, 0.16f)), color(light(0.88f, 0.7f, 0.36f)), randomPer(Per.STRIP, 0f, 1f));
        // lying flat it shows more of its side to the sky
        var shine = mix(0.85f, 1.3f, rise(0.3f, 1.3f, length(get("lean", "Vec3"))));
        var along = out(graph.node(OnStripNode.class), "along");
        give(blades.block(SetAttributeBlock.Color.class), "value", mix(color(light(0.16f, 0.11f, 0.05f)), times(straw, bright(shine, 1f)), mix(0.15f, 1f, along)));
    }

    /** Where the air is fast it takes along what lies on the ground. */
    private VFXSystemBuilder raised(String name, float rate, float slowest, float along, float lift) {
        var system = graph.system().named(name).capacity(24_000).world();
        system.spawn(SpawnRateBlock.class).input("rate", rate);
        anywhere(system, 0.06f);
        var wind = windAt(add(get("position"), up(0.3f)));
        give(system.start(KillBlock.class).called("Where the air is still"), "condition", compare(random(0f, 1f), "greater", rise(slowest, slowest * 2.5f, length(wind))));
        give(system.start(SetAttributeBlock.Velocity.class), "value", add(times(wind, along), vec3(0f, times(length(wind), random(0.05f, lift)), 0f)));
        return system;
    }

    /** @param grip how quickly it takes on the speed of the air */
    private VFXSystemBuilder.Node carry(VFXSystemBuilder system, Object grip, float weight) {
        system.update(GravityBlock.class).input("force", down(weight));
        return give(give(system.update(ForceBlock.class).option(ForceBlock.FLOW, ForceBlock.WIND), "force", out(wind(), "value")), "drag", grip);
    }

    private void dust() {
        var dust = raised("dust", 9_000, 2.6f, 0.5f, 0.22f);
        dust.start(SetAttributeBlock.Lifetime.class).onTheWay(0.9f, 2.4f);
        dust.start(SetAttributeBlock.Size.class).onTheWay(0.25f, 0.8f);
        dust.start(SetAttributeBlock.Angle.class).onTheWay(new Vector3f(), new Vector3f(0, 0, 360));
        dust.start(SetAttributeBlock.Color.class).onTheWay(light(0.6f, 0.42f, 0.22f), light(0.86f, 0.68f, 0.42f));
        carry(dust, 4f, 0.5f);
        var puffs = puffs(dust, BlendMode.Preset.ALPHA).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        overLife(puffs, "alpha", 0, 0.3f).input("curve", curve(0, 0, 0.1f, 0.88f, 1, 0));
        overLife(puffs, "size", 0.7f, 2.2f);

        var grains = raised("grains", 12_000, 2.2f, 0.7f, 0.25f);
        grains.start(SetAttributeBlock.Lifetime.class).onTheWay(0.5f, 1.6f);
        grains.start(SetAttributeBlock.Size.class).onTheWay(0.015f, 0.04f);
        grains.start(SetAttributeBlock.Color.class).onTheWay(light(0.5f, 0.34f, 0.16f), light(0.95f, 0.8f, 0.52f));
        carry(grains, 6f, 3.5f);
        grains.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.OPAQUE);
    }

    private void leaves() {
        var leaves = graph.system().named("leaves").capacity(700).world();
        leaves.spawn(SpawnBurstBlock.class).input("count", 420f);
        leaves.spawn(SpawnRateBlock.class).input("rate", 22f);
        anywhere(leaves, 0.1f);
        leaves.start(SetAttributeBlock.Lifetime.class).onTheWay(14f, 24f);
        leaves.start(SetAttributeBlock.Size.class).onTheWay(0.09f, 0.17f);
        var brown = mix(color(light(0.42f, 0.2f, 0.06f)), color(light(0.75f, 0.42f, 0.1f)), random(0f, 1f));
        give(leaves.start(SetAttributeBlock.Color.class), "value", when(compare(random(0f, 1f), "less", 0.75f), brown, color(light(0.35f, 0.36f, 0.1f))));
        var flat = out(give(graph.node(RotationNode.class), "angles", vec3(-88f, random(0f, 360f), 0f)), "rotation");
        give(leaves.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "orientation"), "value", flat);

        var wind = out(wind(), "value");
        var speed = length(wind);
        var lift = rise(2.2f, 6f, speed);
        var rests = both(get("collided"), compare(lift, "less", 0.2f));
        carry(leaves, when(rests, 0f, 3f), 9);
        // it flutters, and so goes up and down
        var flutter = mix(0.6f, 1.4f, add(times(sine(add(times(time, 7f), random(0f, 6.28f))), 0.5f), 0.5f));
        give(leaves.update(ForceBlock.class).called("Lifted"), "force", vec3(0f, times(times(lift, flutter), add(times(speed, 0.9f), 6f)), 0f));

        // rolls over the way it flies, and comes to rest flat
        var way = get("velocity");
        var fast = length(way);
        var axis = add(vec3(part(way, "b"), random(-0.6f, 0.6f), times(part(way, "r"), -1f)), new Vector3f(0, 0.001f, 0));
        var turn = when(compare(fast, "greater", 0.25f), times(times(fast, 95f), out(graph.node(EffectTimeNode.class), "delta")), 0f);
        var roll = give(give(graph.node(RotationNode.class).option(RotationNode.FROM, RotationNode.AXIS), "axis", axis), "angle", turn);
        var rolled = give(give(graph.node(RotateNode.class).option(RotateNode.WHAT, RotateNode.ROTATION), "rotation", out(roll, "rotation")), "in", get("orientation"));
        give(leaves.update(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "orientation").called("Tumbling"), "value", out(rolled, "out"));
        give(give(leaves.update(ApproachBlock.class).option(AttributeOption.ATTRIBUTE, "orientation").called("Lying down"), "to", flat), "speed", when(rests, 8f, 0f));
        leaves.update(CollideBlocksBlock.class).input("bounce", 0.05f).input("friction", 0.5f);

        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = 0.5f;
        material.shading.wrap = 0.6f;
        var shapes = leaves.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).look(look -> {
            look.setModel(new MeshData(new ObjModelSource(Photon.id("models/petal.obj"))));
            var slot = new MaterialSetting(material);
            slot.setBlend(BlendMode.Preset.OPAQUE.create());
            slot.setDepthMask(true);
            slot.setCull(false);
            look.getMaterials().clear();
            look.getMaterials().add(slot);
        });
        var fade = graph.node(EnvelopeNode.class).input("rise", 0.03f).input("fall", 0.04f);
        multiply(shapes.block(SetAttributeBlock.Size.class), out(fade, "value"));
    }
}
