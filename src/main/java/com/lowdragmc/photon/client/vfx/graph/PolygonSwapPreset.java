package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.artistic.gradient.SampleGradientNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.OrNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.range.SaturateNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.NormalizeNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaProjection;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.block.CameraOffsetBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.Contact;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OnGroundBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShadeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShowBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshInfoNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NoiseNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OrderNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import net.minecraft.world.entity.EntityType;
import org.joml.Vector3f;

/**
 * Whoever has the effect comes apart from head to foot into panes of glass, and out of these someone else is put
 * together. Some time later it goes all the way back.
 */
final class PolygonSwapPreset extends PresetNodes {
    private static final String ARRIVES = "arrives", LEAVES = "leaves", SKIN = "skin", RING = "ring", TINT = "tint";
    /** Seconds: how long the change takes to run through one of them, and how long a pane is on its way. */
    private static final float PASSES = 2.9f, FLIES = 0.95f, PAUSE = 1f, STAYS = 1.5f;
    private static final float FIRST = 0.35f, SECOND = FIRST + PASSES + PAUSE, THIRD = SECOND + PASSES + STAYS, FOURTH = THIRD + PASSES + PAUSE;
    private static final float ENDS = FOURTH + PASSES + 0.15f;

    /** One of the two: its mesh, and when it comes and goes. */
    private final class Someone {
        private final String variable, called;
        private final EntityModelSource source;
        private boolean known;

        private Someone(String variable, String called, EntityModelSource source) {
            this.variable = variable;
            this.called = called;
            this.source = source;
        }

        private VFXSystemBuilder.Node of(VFXSystemBuilder.Node node) {
            if (known) graph.read(variable, node.model(), "mesh");
            else graph.expose(variable, VFXTypes.MESH, new MeshValue(source), node.model(), "mesh");
            known = true;
            return node;
        }

        private Value info(String what, int across) {
            return new Value(of(graph.node(MeshInfoNode.class).option(MeshSurfaceData.ACROSS, across)), what);
        }

        private Value size() {
            return info("size", 1);
        }

        private Value center() {
            return this == first ? info("center", 1) : sum(info("center", 1), feet());
        }

        private VFXSystemBuilder.Node on(VFXSystemBuilder.Node block, int across) {
            of(block.option(PositionMeshBlock.PLACE, MeshSurfaceData.TEXEL).option(MeshSurfaceData.ACROSS, across).option(Sampling.OPTION, Sampling.SEQUENCE));
            return this == first ? block : with(block, "center", feet());
        }

        /** @param up from its feet to its head */
        private Value turn(boolean up, float begins, String name) {
            var order = graph.node(OrderNode.class).called(name);
            return new Value(with(order, "direction", new Vector3f(0, up ? 1 : -1, 0), "center", center(), "size", size(),
                    "patches", 0.06f, "patchSize", 0.5f, "random", 0.03f, "begins", begins, "lasts", PASSES), "when");
        }

        /** A particle for each so many texels, which stays with them. */
        private VFXSystemBuilder parts(String name, int across) {
            var system = graph.system().named(called + ": " + name).capacity(across == 1 ? 16_384 : 4096);
            var count = info("texels", across);
            put(system.spawn(SpawnBurstBlock.class), "count", across > 1 ? times(count, 3f) : count);
            on(system.start(PositionMeshBlock.class), across).option(PositionMeshBlock.COLOR, true);
            var lives = system.start(SetAttributeBlock.Lifetime.class).input("value", ENDS);
            if (across > 1) {
                // head and legs are thin, and yet the ring around them is to be as full as any
                var height = over(minus(part(get("position"), "g"), part(feet(), "g")), part(size(), "g"));
                put(lives, "value", either(chance(lerp(1f, 0.3f, times(smoothstep(0.2f, 0.5f, height), smoothstep(0.95f, 0.75f, height)))), ENDS, 0f));
            }
            on(system.update(PositionMeshBlock.class), across);
            return system;
        }
    }

    private final Someone first = new Someone("creature", "first", new EntityModelSource().setHides(true));
    private final Someone second = new Someone("into", "second", new EntityModelSource(EntityModelSource.Whose.Nobody, 0, EntityType.WITCH));
    private boolean ringKnown, tintKnown;

    private PolygonSwapPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new PolygonSwapPreset(graph);
        preset.of(preset.first, true);
        preset.of(preset.second, false);
        preset.specks();
        preset.stains();
        graph.arrange();
    }

    /** An effect that is bound to someone is where their eyes are, and one in the world on the ground. */
    private Value feet() {
        return vec3(0f, minus(part(first.center(), "g"), times(part(first.size(), "g"), 0.5f)), 0f).called("At the feet");
    }

    private void of(Someone someone, boolean isFirst) {
        for (int across : new int[]{1, 2}) {
            var parts = someone.parts(across == 1 ? "body" : "panes", across);
            put(custom(parts.start(SetAttributeBlock.Any.class), LEAVES, "Float"), "value", someone.turn(!isFirst, isFirst ? FIRST : THIRD, "When it goes"));
            put(custom(parts.start(SetAttributeBlock.Any.class), ARRIVES, "Float"), "value", someone.turn(false, isFirst ? FOURTH : SECOND, "When it is there"));
            if (across == 1) body(parts, isFirst);
            else panes(someone, parts, isFirst);
        }
    }

    private Value sinceLeft() {
        return minus(get("age"), get(LEAVES, "Float")).called("Since it left");
    }

    private Value sinceArrived() {
        return minus(get("age"), get(ARRIVES, "Float")).called("Since it is there");
    }

    /** As it is, wherever no pane has been cut out of it. */
    private void body(VFXSystemBuilder texels, boolean isFirst) {
        var skin = texels.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.OPAQUE);
        var goes = sinceLeft();
        var there = sinceArrived();
        var left = isLess(goes, 0f);
        var arrived = isLess(0f, there);
        put(skin.block(ShowBlock.class), "condition", isFirst ? value(OrNode.class, "out", "a", left, "b", arrived) : both(left, arrived));
        skin.block(ShadeBlock.class);
        var glows = most(smoothstep(-0.16f, 0f, goes), minus(1f, smoothstep(0f, 0.3f, there)));
        // the other end of its time says nothing about it
        var near = isFirst ? either(left, smoothstep(-0.16f, 0f, goes), minus(1f, smoothstep(0f, 0.3f, there))) : glows;
        put(change(skin, SetAttributeBlock.Color.class, Composition.BLEND, times(tone(), 1.5f)), "blend", times(near, 0.85f));
    }

    /** One colour next to the other along the ring and up, and all of them on their way. */
    private Value tone() {
        var noise = graph.node(NoiseNode.class).input("frequency", 0.75f);
        put(noise, "position", sum(get("position"), vec3(0f, times(effectTime(), -0.55f), times(effectTime(), 0.3f))));
        var tone = graph.node(SampleGradientNode.class).called("What color of the glass")
                .input("gradient", gradient(0xFF38FF6A, 0xFF46F2E0, 0xFF8A7CFF, 0xFFE05CFF, 0xFFFFA8E8, 0xFFFFE6A0, 0xFFE8FF3C, 0xFF38FF6A));
        put(tone, "time", rest(sum(times(new Value(noise, "value"), 1.5f), sum(times(effectTime(), 0.12f), random(1f, 1.16f))), 1f));
        var tinted = graph.node(MultiplyNode.class).called("Tint");
        if (tintKnown) graph.read(TINT, tinted.model(), "b");
        else graph.expose(TINT, TypeHandles.HDR_COLOR, new HDRColor(1, 1, 1, 1, 1), tinted.model(), "b");
        tintKnown = true;
        put(tinted, "a", new Value(tone, "color"));
        return new Value(tinted, "out");
    }

    private void panes(Someone someone, VFXSystemBuilder panes, boolean isFirst) {
        put(custom(panes.start(SetAttributeBlock.Any.class), SKIN, "Color"), "value", get("color"));

        var out = value(SaturateNode.class, "out", "a", over(sinceLeft(), FLIES)).called("On its way out");
        var in = value(SaturateNode.class, "out", "a", over(minus(0f, sinceArrived()), FLIES)).called("On its way in");
        put(custom(panes.update(SetAttributeBlock.Any.class), "away", "Float"), "value", isFirst ? least(out, in) : most(out, in));
        var away = get("away", "Float");

        // around it, all at the height they were cut out at
        var size = someone.size();
        var center = someone.center();
        var from = minus(get("position"), center);
        var aside = value(NormalizeNode.class, "out", "v", sum(times(from, vec3(over(1f, part(size, "r")), 0f, over(1f, part(size, "b")))),
                random(new Vector3f(-0.4f, 0, -0.4f), new Vector3f(0.4f, 0, 0.4f)))).called("Aside, as many each way");
        var ring = graph.node(MultiplyNode.class);
        if (ringKnown) graph.read(RING, ring.model(), "a");
        else graph.expose(RING, TypeHandles.FLOAT, 1f, ring.model(), "a");
        ringKnown = true;
        put(ring, "b", most(times(part(size, "g"), 0.42f), times(most(part(size, "r"), part(size, "b")), 0.62f)));
        var target = sum(sum(times(center, vec3(1f, 0f, 1f)), times(aside, times(new Value(ring, "out"), random(0.86f, 1.06f)))), vec3(0f, part(get("position"), "g"), 0f));
        var eased = minus(1f, times(minus(1f, away), minus(1f, away)));
        change(panes.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, lerp(get("position"), target, eased));
        with(panes.update(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward",
                lerp(get("direction"), sum(aside, random(new Vector3f(-0.12f), new Vector3f(0.12f))), smoothstep(0f, 0.3f, away)), "up", new Vector3f(0, 1, 0));
        change(panes.updater(), SetAttributeBlock.Color.class, Composition.OVERWRITE, tone());

        var shown = both(isLess(0f, away), isLess(away, 1f));
        var grown = times(lerp(1f, random(1.15f, 1.75f), smoothstep(0f, 0.35f, away)), minus(1f, smoothstep(random(0.55f, 0.85f), 1f, away))).called("How large");
        var hot = chance(0.08f).called("Catches the light");

        var glass = panes.output(QuadOutputContext.class).called("glass").option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL)
                .material(new TextureMaterial(MaterialLibrary.texture("pane")), BlendMode.Preset.ALPHA)
                // so that the bright edges of those behind do not add up
                .look(look -> look.getMaterials().getFirst().setDepthMask(true));
        put(glass.block(ShowBlock.class), "condition", shown);
        change(glass, SetAttributeBlock.Size.class, Composition.MULTIPLY, grown);
        var tinted = sum(times(get(SKIN, "Color"), lerp(1.4f, 0.22f, smoothstep(0f, 0.2f, away))), times(get("color"), 0.36f));
        change(glass, SetAttributeBlock.Color.class, Composition.OVERWRITE, either(hot, times(sum(get("color"), 0.7f), 0.9f), tinted));
        change(glass, "alpha", Composition.OVERWRITE, 0.86f);

        var edge = panes.output(QuadOutputContext.class).called("edge").material(new TextureMaterial(MaterialLibrary.texture("pane_edge")), BlendMode.Preset.ADDITIVE);
        put(edge.block(ShowBlock.class), "condition", shown);
        edge.block(CameraOffsetBlock.class).input("offset", 0.015f);
        change(edge, SetAttributeBlock.Size.class, Composition.MULTIPLY, times(grown, 1.5f));
        brighten(edge, times(either(hot, 1.6f, 1.05f), smoothstep(0f, 0.25f, away)));

        var lights = panes.output(LightOutputContext.class).option(LightOutputContext.MOST, 8).input("range", 5f);
        put(lights.block(ShowBlock.class), "condition", both(shown, chance(0.035f)));
        put(lights, "intensity", times(times(away, minus(1f, away)), 7f));
    }

    /** Dust of the glass, down to the feet. */
    private void specks() {
        var specks = graph.system().named("specks").capacity(1024);
        for (var begins : new float[]{FIRST, SECOND - 0.4f, THIRD, FOURTH - 0.4f}) {
            put(specks.spawn(SpawnRateBlock.class), "rate", times(envelope(EnvelopeNode.EFFECT_TIME, begins, 0.3f, begins + PASSES + 0.2f, 0.3f), 95f));
        }
        circle(specks.start(PositionShapeBlock.class), 1.1f, 0.35f);
        var time = effectTime();
        var down = value(SaturateNode.class, "out", "a", over(minus(time, FIRST), PASSES));
        var again = value(SaturateNode.class, "out", "a", over(minus(time, SECOND), PASSES));
        var up = value(SaturateNode.class, "out", "a", over(minus(time, THIRD), PASSES));
        var last = value(SaturateNode.class, "out", "a", over(minus(time, FOURTH), PASSES));
        var height = either(isLess(time, SECOND - 0.5f), minus(1f, down), either(isLess(time, THIRD - 0.5f), minus(1f, again), either(isLess(time, FOURTH - 0.5f), up, minus(1f, last)))).called("Where the change is, 1 at the top");
        change(specks.starter(), SetAttributeBlock.Position.class, Composition.ADD, sum(feet(), vec3(0f, times(sum(height, random(0f, 0.12f)), part(first.size(), "g")), 0f)));
        change(specks.starter(), SetAttributeBlock.Velocity.class, Composition.OVERWRITE, sum(times(get("position"), vec3(0.5f, 0f, 0.5f)), random(new Vector3f(-0.4f, -0.2f, -0.4f), new Vector3f(0.4f, 0.8f, 0.4f))));
        specks.start(SetAttributeBlock.Lifetime.class).onTheWay(0.7f, 1.7f);
        specks.start(SetAttributeBlock.Size.class).onTheWay(0.012f, 0.045f);
        change(specks.starter(), SetAttributeBlock.Color.class, Composition.OVERWRITE, times(tone(), 2.4f));
        specks.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        specks.update(GravityBlock.class).input("force", new Vector3f(0, -5, 0));
        specks.update(DragBlock.class).input("drag", 0.7f);
        specks.update(SpinBlock.class).input("min", 200f).input("max", 800f);
        specks.update(CollideBlocksBlock.class).option(Contact.RADIUS, Contact.THIN).input("bounce", 0.3f).input("friction", 0.4f);
        var output = specks.output(QuadOutputContext.class).material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ADDITIVE);
        overLife(output, "size", 1, 0).input("curve", curve(0, 0, 0.6f, 0.1f, 1, 1));
    }

    /** What is left of the colours on the ground. */
    private void stains() {
        var stains = graph.system().named("stains of light").capacity(128);
        float[] begins = {FIRST + PASSES * 0.72f, SECOND + PASSES * 0.75f, THIRD - 0.35f, FOURTH + PASSES * 0.75f};
        for (float begin : begins) {
            put(stains.spawn(SpawnRateBlock.class), "rate", times(envelope(EnvelopeNode.EFFECT_TIME, begin, 0.1f, begin + 0.75f, 0.15f), 24f));
        }
        circle(stains.start(PositionShapeBlock.class), 1.45f, 0.75f);
        stains.start(OnGroundBlock.class).option(OnGroundBlock.WITHOUT, OnGroundBlock.KILL).input("lift", 0f);
        stains.start(SetAttributeBlock.Lifetime.class).onTheWay(0.8f, 2f);
        stains.start(SetAttributeBlock.Size.class).onTheWay(0.7f, 2.2f);
        change(stains.starter(), SetAttributeBlock.Color.class, Composition.OVERWRITE, tone());
        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.SOFT_CIRCLE;
        material.worldLight = false;
        material.projection.setEnable(true);
        material.projection.orientation = KilaProjection.Orientation.PARTICLE;
        var glow = stains.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(material, BlendMode.Preset.ADDITIVE)
                .look(look -> {
                    look.setModel(new MeshData(new ObjModelSource(Photon.id("models/cube.obj"))));
                    look.setOrderInLayer(-1);
                });
        change(glow, SetAttributeBlock.Scale.class, Composition.OVERWRITE, vec3(1f, over(1f, get("size")), 1f));
        overLife(glow, "alpha", 0, 0.4f).input("curve", curve(0, 0, 0.15f, 1, 1, 0));
        var stars = stains.output(QuadOutputContext.class).material(MaterialLibrary.get("light:star"), BlendMode.Preset.ADDITIVE);
        put(stars.block(ShowBlock.class), "condition", chance(0.35f));
        change(stars, SetAttributeBlock.Position.class, Composition.ADD, new Vector3f(0, 0.05f, 0));
        change(stars, SetAttributeBlock.Size.class, Composition.OVERWRITE, random(0.15f, 0.5f));
        overLife(stars, "size", 0, 1).input("curve", curve(0, 0, 0.15f, 1, 0.5f, 0.4f, 0.7f, 0.7f, 1, 0));
    }

    private static void circle(VFXSystemBuilder.Node block, float radius, float thickness) {
        block.option(ShapePorts.OPTION, VFXShapes.CIRCLE.id()).input("radius", radius).input("thickness", thickness);
    }
}
