package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.ExpNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.LengthNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.range.ClampNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.range.SaturateNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.vector.DotNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.block.AbstractForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AddToGridBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CameraOffsetBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FlowAlongBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShadeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShowBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StayOnBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.ChangeSpaceNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GridChangeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshInfoNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NoiseNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ObjectNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OrderNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ShapeDistanceNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Whoever has the effect, texel by texel: falling to petals, turning to light and back, and leaving shades behind. */
final class CreaturePresets extends PresetNodes {
    private static final String CREATURE = "creature";
    private static final HDRColor PINK = new HDRColor(1, 0.06f, 0.34f, 1, 1.5f);
    private static final HDRColor ICE = new HDRColor(0.096f, 0.577f, 1, 1, 2.6f), DEEP = new HDRColor(0.07f, 0.147f, 1, 1, 1.7f);

    /** After this the creature is nothing but ink in a flow. */
    private static final float GOES = 3.2f;
    private static final float BRUSHES = 25;
    private static final String SHEET = "sheet";

    private final EntityModelSource creature = new EntityModelSource();
    private boolean known;

    private CreaturePresets(VFXGraph graph, boolean hides) {
        super(graph);
        creature.setHides(hides);
    }

    /** Has the node use the creature, which is the same for all of the graph. */
    private VFXSystemBuilder.Node of(VFXSystemBuilder.Node node) {
        if (known) {
            graph.read(CREATURE, node.model(), "mesh");
        } else {
            graph.expose(CREATURE, VFXTypes.MESH, new MeshValue(creature), node.model(), "mesh");
        }
        known = true;
        return node;
    }

    private Value info(String what) {
        return new Value(of(graph.node(MeshInfoNode.class)), what);
    }

    /** The wider of its sides. */
    private Value wide() {
        var size = info("size");
        return most(part(size, "r"), part(size, "b"));
    }

    private VFXSystemBuilder.Node onTexel(VFXSystemBuilder.Node block) {
        return of(block.option(PositionMeshBlock.PLACE, MeshSurfaceData.TEXEL).option(Sampling.OPTION, Sampling.SEQUENCE).option(PositionMeshBlock.LIE, true));
    }

    /** A particle for each texel of the creature. */
    private VFXSystemBuilder texels(String name, float shortest, float longest) {
        var system = graph.system().named(name).capacity(16_384).world();
        put(system.spawn(SpawnBurstBlock.class), "count", info("texels"));
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(shortest, longest);
        return system;
    }

    /** When it is the turn of a texel: from one end of the creature to the other. */
    private Value turn(float up, float patches, float random, float begins, float lasts) {
        var order = graph.node(OrderNode.class).called("When it goes");
        return new Value(with(order, "direction", new Vector3f(0, up, 0), "center", info("center"), "size", info("size"), "patches", patches, "random", random,
                "begins", begins, "lasts", lasts), "when");
    }

    /** Stays where it is on the body, whatever that does, until its time comes. Its life begins then. */
    private void stay(VFXSystemBuilder system, Value until) {
        put(onTexel(system.update(StayOnBlock.class)).option(PositionMeshBlock.COLOR, true), "when", until);
    }

    /** The texels as they are on the creature, with the light the game gives those. */
    private VFXSystemBuilder.Context skin(VFXSystemBuilder system) {
        var skin = system.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.OPAQUE);
        skin.block(ShadeBlock.class);
        return skin;
    }

    private void tint(VFXSystemBuilder.Context output, HDRColor color, Object share) {
        put(change(output, SetAttributeBlock.Color.class, Composition.BLEND, color), "blend", share);
    }

    private static VFXSystemBuilder.Context shining(VFXSystemBuilder system, ResourceLocation texture) {
        return system.output(QuadOutputContext.class).material(new TextureMaterial(texture), BlendMode.Preset.ADDITIVE);
    }

    private static void show(VFXSystemBuilder.Context output, String which) {
        output.block(ShowBlock.class).option(ShowBlock.WHICH, which);
    }

    private void showIf(VFXSystemBuilder.Context output, Value condition) {
        put(output.block(ShowBlock.class), "condition", condition);
    }

    // ---- to petals ---------------------------------------------------------------------------

    static void gommage(VFXGraph graph) {
        var preset = new CreaturePresets(graph, true);
        var petals = preset.texels("petals", 2.4f, 5f);
        petals.update(TurbulenceBlock.class).input("strength", 3.4f).input("frequency", 0.55f).input("evolution", 0.35f);
        petals.update(ForceBlock.class).option(AbstractForceBlock.FLOW, AbstractForceBlock.WIND)
                .input("force", new Vector3f(1.5f, 0.65f, 0.5f)).input("drag", 1.1f);
        petals.update(SpinBlock.class).option(SpinBlock.SETTLE, SpinBlock.NEVER).input("min", -210f).input("max", 210f);
        preset.stay(petals, preset.turn(-1, 3, 0.5f, 0.8f, 4.6f));

        var skin = preset.skin(petals);
        show(skin, ShowBlock.HELD);
        preset.tint(skin, new HDRColor(0.1f, 0.005f, 0.01f, 1, 1), preset.times(preset.smoothstep(-0.6f, 0f, preset.get("sinceRelease")), 0.75f).called("Darkens before it goes"));
        preset.loose(petals);
        graph.arrange();
    }

    private void loose(VFXSystemBuilder petals) {
        var material = lit(0.35f, 0.6f);
        material.doubleSided = true;
        var shapes = petals.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(material, BlendMode.Preset.OPAQUE)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/petal.obj")))));
        show(shapes, ShowBlock.RELEASED);
        var petal = chance(0.42f).called("A petal, not ash");
        // ash of what color it was, a little of it white
        change(shapes, SetAttributeBlock.Color.class, Composition.MULTIPLY, new HDRColor(0.45f, 0.45f, 0.45f, 1, 1));
        tint(shapes, new HDRColor(0.95f, 0.9f, 0.88f, 1, 1), either(chance(0.07f), 1f, 0f));
        put(shapes.block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "color").option(Composition.OPTION, Composition.BLEND)
                .option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.RANDOM).input("gradient", gradient(0xff5c060c, 0xff960a14, 0xffc4101c, 0xffe01a28, 0xff140a0e, 0xff140a0e)),
                "blend", either(petal, smoothstep(0f, 0.35f, get("age")), 0f));
        change(shapes, SetAttributeBlock.Size.class, Composition.MULTIPLY, either(petal, lerp(1f, random(1.6f, 3.8f), smoothstep(0f, 0.5f, get("age"))), 0.55f));
        change(shapes, SetAttributeBlock.Size.class, Composition.MULTIPLY, envelope(EnvelopeNode.LIFE, 0f, 0f, either(petal, 1f, 0.7f), 0.3f));
    }

    // ---- to light and back -------------------------------------------------------------------

    static void teleportOut(VFXGraph graph) {
        var preset = new CreaturePresets(graph, true);
        var light = preset.texels("light", 0.35f, 0.85f);
        var luck = preset.random(0f, 1f);
        preset.put(light.update(ForceBlock.class).called("Faster and faster"), "force", preset.vec3(0f, preset.lerp(12f, 46f, preset.times(luck, luck)), 0f));
        preset.stay(light, preset.turn(1, 0.1f, 0.1f, 0.42f, 1.05f));
        var left = preset.get("sinceRelease");
        var skin = preset.skin(light);
        show(skin, ShowBlock.HELD);
        preset.tint(skin, ICE, preset.smoothstep(-0.25f, 0f, left));
        var glow = preset.glow(light, preset.smoothstep(-0.3f, 0f, left));
        show(glow, ShowBlock.HELD);
        var streaks = preset.streaks(light, preset.minus(1f, preset.lived()));
        show(streaks, ShowBlock.RELEASED);
        stretch(streaks);
        preset.stage(0.3f, 1.35f, 1.9f);
        graph.arrange();
    }

    static void teleportIn(VFXGraph graph) {
        var preset = new CreaturePresets(graph, true);
        // a little before the particles that stand in for it are gone
        preset.creature.setHidesFor(1.8f);
        var light = preset.texels("light", 1.9f, 1.9f);
        preset.onTexel(light.start(PositionMeshBlock.class)).option(PositionMeshBlock.COLOR, true);
        preset.put(custom(light.start(SetAttributeBlock.Any.class), "arrives", "Float"), "value", preset.turn(1, 0, 0.14f, 0.55f, 0.87f));
        // down onto the body, where it stays
        preset.onTexel(light.update(PositionMeshBlock.class));
        var arrives = preset.get("arrives", "Float");
        var falls = preset.value(EnvelopeNode.class, "value");
        falls.node().option(EnvelopeNode.BY, EnvelopeNode.AGE).option(EnvelopeNode.UNTIL, EnvelopeNode.FOREVER).option(EnvelopeNode.EASED, false);
        preset.with(falls.node(), "begins", preset.minus(arrives, 0.45f), "rise", 0.45f);
        var left = preset.minus(1f, falls).called("What is left of the way");
        var height = preset.random(3f, 7f);
        var above = light.update(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).option("space", VFXSpace.WORLD.id());
        preset.put(above, "value", preset.vec3(0f, preset.times(height, preset.times(left, left)), 0f));

        var age = preset.get("age");
        var there = preset.isLess(arrives, age);
        var since = preset.minus(age, arrives);
        var skin = preset.skin(light);
        preset.showIf(skin, there);
        preset.tint(skin, ICE, preset.minus(1f, preset.smoothstep(0f, 0.4f, since)));
        preset.showIf(preset.glow(light, preset.minus(1f, preset.smoothstep(0f, 0.45f, since))), there);
        var streaks = preset.streaks(light, preset.smoothstep(-0.45f, 0f, since));
        preset.showIf(streaks, preset.both(preset.isLess(age, arrives), preset.isLess(-0.45f, since)));
        // for the stretching alone: where it is comes from the body
        var fast = preset.change(streaks, "velocity", Composition.OVERWRITE, preset.vec3(0f, preset.times(preset.times(height, left), -2 / 0.45f), 0f));
        fast.option("space", VFXSpace.WORLD.id());
        stretch(streaks);
        preset.stage(0.1f, 1.3f, 1.9f);
        graph.arrange();
    }

    /** Over the skin, brightest when {@code strength} is 1. */
    private VFXSystemBuilder.Context glow(VFXSystemBuilder system, Value strength) {
        var glow = shining(system, KilaTextures.WHITE);
        glow.block(CameraOffsetBlock.class).input("offset", 0.01f);
        glow.block(SetAttributeBlock.Color.class).onTheWay(DEEP, ICE);
        brighten(glow, times(strength, 0.55f));
        return glow;
    }

    private VFXSystemBuilder.Context streaks(VFXSystemBuilder system, Value strength) {
        var streaks = shining(system, KilaTextures.SOFT_CIRCLE);
        showIf(streaks, chance(0.7f));
        streaks.block(SetAttributeBlock.Color.class).onTheWay(DEEP, ICE);
        brighten(streaks, lerp(0.06f, 0.26f, strength));
        change(streaks, "alpha", Composition.OVERWRITE, strength);
        change(streaks, SetAttributeBlock.Size.class, Composition.MULTIPLY, 1.1f);
        return streaks;
    }

    private static void stretch(VFXSystemBuilder.Context streaks) {
        streaks.block(StretchBlock.class).input("bySpeed", 1.1f).input("most", 26f);
    }

    /** The circle on the ground, the light that stands on it, and what rises from there. */
    private void stage(float from, float to, float length) {
        circle("circle", 50, 0.03f, 1.5f, ICE, to, length);
        var light = circle("outer circle", -34, 0.04f, 2.2f, DEEP, to, length).output(LightOutputContext.class).option(LightOutputContext.MOST, 1)
                .input("range", 7f).input("intensity", 1.5f);
        light.block(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).input("value", new Vector3f(0, 1, 0));
        light.block(SetAttributeBlock.Color.class).input("value", new HDRColor(0.3f, 0.75f, 1, 1, 1));
        change(light, "alpha", Composition.OVERWRITE, envelope(EnvelopeNode.AGE, 0f, to, to + 0.4f, 0.4f));

        var beams = graph.system().named("beams").capacity(64);
        beams.spawn(SpawnBurstBlock.class).input("count", 26f);
        beams.start(SetAttributeBlock.Lifetime.class).input("value", length);
        beams.start(SetAttributeBlock.Size.class).input("value", 1f);
        with(beams.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.CIRCLE.id()), "center", info("center"), "radius", times(wide(), 0.55f));
        var luck = random(0f, 1f);
        var tall = part(info("size"), "g");
        var high = times(tall, lerp(1.6f, 3.4f, luck)).called("How high");
        put(set(beams.start(SetAttributeBlock.Any.class), "scale", Composition.OVERWRITE), "value", vec3(lerp(0.05f, 0.4f, times(luck, luck)), high, 1f));
        put(beams.start(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD), "value", vec3(0f, times(minus(high, tall), 0.5f), 0f));
        var shine = shining(beams, KilaTextures.SOFT_CIRCLE);
        shine.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXIS);
        shine.block(SetAttributeBlock.Color.class).onTheWay(DEEP, ICE);
        var begins = random(from, to - 0.35f).called("When it shines");
        brighten(shine, times(envelope(EnvelopeNode.AGE, begins, 0.12f, sum(begins, 0.6f), 0.45f), 0.4f));

        var motes = graph.system().named("motes").capacity(1024).world();
        motes.spawn(SpawnRateBlock.class).input("rate", 130f);
        with(motes.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.CIRCLE.id()), "center", info("center"), "radius", sum(times(wide(), 0.7f), 0.4f), "thickness", 0.6f);
        put(motes.start(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD), "value", vec3(0f, times(part(info("size"), "g"), random(-0.5f, -0.1f)), 0f));
        motes.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.1f, 0.5f, -0.1f), new Vector3f(0.1f, 2.4f, 0.1f));
        motes.start(SetAttributeBlock.Lifetime.class).onTheWay(0.4f, 1f);
        motes.start(SetAttributeBlock.Size.class).onTheWay(0.03f, 0.08f);
        fade(shining(motes, KilaTextures.SOFT_CIRCLE), 0x0060ffff, 0xff60e0ff, 0x003050ff);
    }

    private VFXSystemBuilder circle(String name, float turns, float lift, float more, HDRColor color, float to, float length) {
        var circle = graph.system().named(name).capacity(4);
        circle.spawn(SpawnBurstBlock.class).input("count", 1f);
        put(circle.start(SetAttributeBlock.Position.class).called("Under its feet"), "value",
                minus(info("center"), vec3(0f, minus(times(part(info("size"), "g"), 0.5f), lift), 0f)));
        var size = sum(times(wide(), 1.1f), more).called("How wide");
        put(circle.start(SetAttributeBlock.Size.class), "value", times(size, 0.6f));
        circle.start(SetAttributeBlock.Lifetime.class).input("value", length);
        circle.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES).input("forward", new Vector3f(0, 1, 0)).input("up", new Vector3f(0, 0, -1));
        circle.update(SpinBlock.class).option(SpinBlock.ABOUT, SpinBlock.AXIS).option(SpinBlock.SETTLE, SpinBlock.NEVER).input("min", turns).input("max", turns);
        put(circle.update(ApproachBlock.class).option(AttributeOption.ATTRIBUTE, "size").input("speed", 6f), "to", size);
        var rune = shining(circle, KilaTextures.RUNE_CIRCLE);
        rune.block(SetAttributeBlock.Color.class).input("value", color);
        brighten(rune, times(envelope(EnvelopeNode.AGE, 0f, 0.3f, to + 0.5f, 0.5f), 0.9f));
        return circle;
    }

    // ---- to ink ------------------------------------------------------------------------------

    /**
     * How the creature looks from where the camera is, painted on a sheet between the two every step. What a flow draws
     * out over its outline stays, and once the brushes are gone the flow has all of it.
     */
    static void inkDissolve(VFXGraph graph) {
        var preset = new CreaturePresets(graph, true);
        var skin = preset.texels("skin", GOES, GOES);
        preset.onTexel(skin.start(PositionMeshBlock.class)).option(PositionMeshBlock.COLOR, true);
        preset.onTexel(skin.update(PositionMeshBlock.class));
        preset.skin(skin);
        preset.brushes();
        preset.sheet();

        var specks = graph.system().named("specks").capacity(2048).world();
        preset.put(specks.spawn(SpawnBurstBlock.class), "count", preset.times(preset.info("texels"), 0.07f).called("For a few of the texels"));
        specks.start(SetAttributeBlock.Lifetime.class).onTheWay(0.6f, 2f);
        specks.update(TurbulenceBlock.class).input("strength", 2.4f).input("frequency", 1.4f);
        specks.update(DragBlock.class).input("drag", 1.4f);
        specks.update(ForceBlock.class).input("force", new Vector3f(0, 0.35f, 0));
        var hold = preset.of(specks.update(StayOnBlock.class).option(PositionMeshBlock.PLACE, MeshSurfaceData.TEXEL).option(PositionMeshBlock.COLOR, true));
        preset.put(hold, "when", preset.random(GOES - 0.9f, GOES + 0.6f));
        var seen = specks.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.SOFT_CIRCLE), BlendMode.Preset.ALPHA);
        show(seen, ShowBlock.RELEASED);
        overLife(seen, "size", 0.5f, 0f);
        graph.arrange();
    }

    private Value seen(Value value, String kind, String from, String to) {
        var node = graph.node(ChangeSpaceNode.class).option(ChangeSpaceNode.KIND, kind).option("space", from).option(ChangeSpaceNode.TO, to);
        return new Value(with(node, "in", value), "out");
    }

    private Value toCamera(Value value, String kind) {
        return seen(value, kind, VFXSpace.LOCAL.id(), ChangeSpaceNode.CAMERA);
    }

    /** How far away the sheet is: a little nearer than the creature, straight across the view. */
    private Value near(Value middle) {
        return most(minus(part(middle, "b"), 0.4f), 0.2f).called("A little in front of it");
    }

    private void brushes() {
        var brushes = graph.system().named("brushes").capacity(200_000);
        put(brushes.spawn(SpawnBurstBlock.class), "count", times(info("texels"), BRUSHES).called("Several for each texel"));
        brushes.start(SetAttributeBlock.Lifetime.class).input("value", GOES);
        // or those of see-through texels would paint, too
        onTexel(brushes.start(PositionMeshBlock.class));
        onTexel(brushes.update(PositionMeshBlock.class)).option(PositionMeshBlock.COLOR, true).option(PositionMeshBlock.ANYWHERE, true);
        brushes.update(ShadeBlock.class).option(ShadeBlock.FACES, ShadeBlock.DIRECTION);

        var at = toCamera(get("position"), ChangeSpaceNode.POSITION).called("As the camera sees it");
        var middle = toCamera(info("center"), ChangeSpaceNode.POSITION).called("The middle of it");
        var ahead = value(ClampNode.class, "out", "value", times(minus(part(middle, "b"), part(at, "b")), 24f), "min", -15f, "max", 15f);
        var counts = new Value(with(graph.node(ExpNode.class).option("base", "2"), "a", ahead), "out").called("What is in front counts for more");
        var facing = value(DotNode.class, "out", "a", toCamera(get("direction"), ChangeSpaceNode.DIRECTION), "b", at);
        put(custom(brushes.update(SetAttributeBlock.Any.class), "weight", "Float"), "value", either(isLess(facing, 0f), counts, 0f));
        put(brushes.update(SetAttributeBlock.Position.class).called("Onto the sheet"), "value",
                times(minus(over(at, part(at, "b")), over(middle, part(middle, "b"))), near(middle)));
        var leave = custom(brushes.update(AddToGridBlock.class).option(SystemReference.SYSTEM, SHEET), "seen", "Vec4").option(AddToGridBlock.MODE, AddToGridBlock.AVERAGE)
                .option(AddToGridBlock.PER_SECOND, false);
        with(leave, "value", get("color"), "weight", get("weight", "Float"));
    }

    private void sheet() {
        var sheet = graph.system().named(SHEET).grid(256, 288, 1, new Vector3f(3.2f, 3.6f, 1)).lasts(GOES + 5f);
        // along the lines of one hill on top of another, so that nothing gathers anywhere
        var hills = graph.node(NoiseNode.class).called("Hills to flow around");
        with(hills, "position", sum(get("position"), vec3(1.7f, 0f, times(effectTime(), 0.35f))), "frequency", 0.6f, "octaves", 4, "roughness", 0.42f);
        var slope = new Value(hills, "slope");
        var strength = sum(times(smoothstep(0.4f, 2.2f, effectTime()), 0.3f), times(smoothstep(GOES - 0.4f, GOES + 1.4f, effectTime()), 0.3f)).called("Stronger with time");
        put(sheet.update(SetAttributeBlock.Velocity.class), "value",
                times(vec3(sum(times(part(slope, "g"), -1.7f), 0.12f), sum(times(part(slope, "r"), 1.7f), 0.5f), 0f), strength));
        custom(sheet.update(FlowAlongBlock.class), "ink", "Vec4").option(GridChoices.FILTER, GridChoices.SHARP).option(GridChoices.BORDER, GridChoices.NOTHING);
        put(custom(sheet.update(ApproachBlock.class), "ink", "Vec4").called("Fade").input("to", new Vector4f(0)), "speed", either(isLess(effectTime(), GOES), 0.75f, 0.35f));
        var painted = either(isLess(0.5f, part(get("seen", "Vec4"), "a")), 1f, 0f).called("Is it there now");
        with(custom(sheet.update(SetAttributeBlock.Any.class).option(Composition.OPTION, Composition.BLEND), "ink", "Vec4").called("Paint"), "value", get("seen", "Vec4"), "blend", painted);
        put(custom(sheet.update(SetAttributeBlock.Any.class), "body", "Float"), "value", painted);
        custom(sheet.update(SetAttributeBlock.Any.class), "seen", "Vec4").input("value", new Vector4f(0));

        var output = sheet.output(SurfaceOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ALPHA);
        var ink = get("ink", "Vec4");
        change(output, SetAttributeBlock.Color.class, Composition.OVERWRITE, value(SaturateNode.class, "out", "a", over(ink, most(part(ink, "a"), 0.001f))));
        // the body itself is still there under it, but for its very edge
        var around = new Value(custom(graph.node(GridChangeNode.class).option(GridChangeNode.CHANGE, GridChangeNode.AVERAGE), "body", "Float"), "value");
        change(output, "alpha", Composition.OVERWRITE, times(smoothstep(0.02f, 0.6f, part(ink, "a")), either(isLess(0.99f, around), minus(1f, get("body", "Float")), 1f)));
        var border = graph.node(ShapeDistanceNode.class).option(ShapePorts.OPTION, VFXShapes.BOX.id()).input("size", new Vector3f(3.2f, 3.6f, 9));
        change(output, "alpha", Composition.MULTIPLY, smoothstep(0f, -0.4f, new Value(border, "distance")).called("Gone at the border"));
        var middle = toCamera(info("center"), ChangeSpaceNode.POSITION);
        change(output, SetAttributeBlock.Position.class, Composition.OVERWRITE, seen(sum(times(over(middle, part(middle, "b")), near(middle)), get("position")),
                ChangeSpaceNode.POSITION, ChangeSpaceNode.CAMERA, VFXSpace.LOCAL.id())).called("Across the view");
    }

    // ---- shades ------------------------------------------------------------------------------

    static void afterimage(VFXGraph graph) {
        var preset = new CreaturePresets(graph, false);
        var shades = graph.system().named("shades").capacity(131_072).world();
        var fast = preset.value(LengthNode.class, "out", "v", new Value(graph.node(ObjectNode.class), "velocity"));
        preset.put(shades.spawn(SpawnPeriodicBlock.class).input("period", 0.16f), "count",
                preset.either(preset.isLess(0.8f, fast), preset.info("texels"), 0f).called("While it moves"));
        preset.onTexel(shades.start(PositionMeshBlock.class)).option(PositionMeshBlock.COLOR, true);
        shades.start(SetAttributeBlock.Lifetime.class).onTheWay(0.5f, 0.8f);
        // stands there for a while before it comes apart
        var apart = preset.smoothstep(0.35f, 0.75f, preset.lived()).called("Comes apart");
        preset.put(shades.update(TurbulenceBlock.class).input("frequency", 1.6f), "strength", preset.times(apart, 11f));
        shades.update(DragBlock.class).input("drag", 2.5f);

        // first it looks like the creature itself, then it takes on the shade
        var turns = preset.smoothstep(0.08f, 0.42f, preset.lived()).called("Takes on the shade");
        preset.put(custom(shades.start(SetAttributeBlock.Any.class), "bright", "Float"), "value",
                preset.sum(preset.times(preset.value(DotNode.class, "out", "a", preset.get("color"), "b", preset.vec3(0.3f, 0.6f, 0.1f)), 1.3f), 0.25f));
        var bright = preset.get("bright", "Float");
        var fades = curve(0, 0, 0.12f, 0, 0.16f, 0.6f, 0.45f, 0.75f, 0.7f, 0.5f, 1, 0);
        var body = shades.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).option(OutputContext.SORT, OutputContext.SORT_OFF)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ALPHA).called("body");
        var glow = shining(shades, KilaTextures.WHITE).option(OutputContext.SORT, OutputContext.SORT_OFF).called("glow");
        // as bright as the texel, all of one shade
        var tinted = preset.change(body, SetAttributeBlock.Color.class, Composition.BLEND, PINK);
        graph.expose("shade", TypeHandles.HDR_COLOR, PINK, tinted.model(), "value");
        preset.put(tinted, "blend", turns);
        preset.change(body, SetAttributeBlock.Color.class, Composition.MULTIPLY, preset.lerp(1f, bright, turns));
        graph.read("shade", preset.change(glow, SetAttributeBlock.Color.class, Composition.OVERWRITE, PINK).model(), "value");
        preset.change(glow, SetAttributeBlock.Color.class, Composition.MULTIPLY, bright);
        for (var output : List.of(body, glow)) {
            output.block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "alpha").option(Composition.OPTION, Composition.OVERWRITE)
                    .input("from", 0f).input("to", 1f).input("curve", fades);
            preset.change(output, SetAttributeBlock.Size.class, Composition.MULTIPLY, preset.lerp(1f, preset.either(preset.chance(0.6f), 0.4f, 1.5f), apart));
        }
        preset.change(glow, "alpha", Composition.MULTIPLY, preset.times(turns, 0.45f));
        graph.arrange();
    }
}
