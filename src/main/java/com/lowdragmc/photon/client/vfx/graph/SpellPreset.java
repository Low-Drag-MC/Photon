package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.nodes.channel.CombineNode;
import com.lowdragmc.kilagraph.rendertype.nodes.constant.ColorNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.LengthNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.NormalizeNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.AddNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.trigonometry.CosNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.trigonometry.SinNode;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.timeline.PostProcessClip;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaColorLink;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMainTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaProjection;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.IVFXReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.PostEffectReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.ShakeReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.SoundReaction;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CountNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RhythmNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RotateNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShape;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/** Effects told in scenes: what one can change about them, when each part of them comes, and the looks most of them have. */
abstract class SpellPreset extends PresetNodes {
    protected static final BlendMode.Preset GLOWS = BlendMode.Preset.ADDITIVE, COVERS = BlendMode.Preset.ALPHA, SOLID = BlendMode.Preset.OPAQUE,
            BURNS = BlendMode.Preset.PREMULTIPLIED;
    protected static final Vector3f UP = new Vector3f(0, 1, 0);

    private final Set<String> known = new HashSet<>();

    protected SpellPreset(VFXGraph graph) {
        super(graph);
    }

    // ---- what one can change -----------------------------------------------------------------

    protected final Value place(String name, Vector3f initial) {
        var node = graph.node(AddNode.class).input("b", 0f);
        if (known.add(name)) graph.expose(name, RenderTypeGraphTypes.VEC3, initial, node.model(), "a");
        else graph.read(name, node.model(), "a");
        return new Value(node, "out");
    }

    protected final Value number(String name, float initial, float times) {
        var node = graph.node(MultiplyNode.class).input("b", times);
        if (known.add(name)) graph.expose(name, TypeHandles.FLOAT, initial, node.model(), "a");
        else graph.read(name, node.model(), "a");
        return new Value(node, "out");
    }

    /** Places on the blackboard, for a node that takes a list of them. */
    protected final void list(String name, Supplier<ListValue> initial, VFXSystemBuilder.Node node) {
        if (known.add(name)) graph.expose(name, VFXTypes.LIST, initial.get(), node.model(), "list");
        else graph.read(name, node.model(), "list");
    }

    protected static HDRColor color(float r, float g, float b, float bright) {
        return new HDRColor(r, g, b, 1, bright);
    }

    /** For where a colour goes through nodes. */
    protected final Value tone(HDRColor color) {
        return new Value(graph.node(ColorNode.class).option("mode", ColorNode.MODE_HDR).option("hdr_color", color), "color");
    }

    /** Gives {@code node} a colour from the blackboard. */
    protected final VFXSystemBuilder.Node tint(VFXSystemBuilder.Node node, String port, String name, HDRColor initial) {
        if (known.add(name)) graph.expose(name, TypeHandles.HDR_COLOR, initial, node.model(), port);
        else graph.read(name, node.model(), port);
        return node;
    }

    /** The edge of what {@link #dissolves}. */
    protected final void burns(VFXSystemBuilder.Context output, String name, HDRColor initial) {
        tint(set(output.block(SetAttributeBlock.Any.class), "customData1", Composition.OVERWRITE), "value", name, initial);
    }

    protected final void tint(VFXSystemBuilder.Context context, String name, HDRColor initial) {
        tint(context.block(SetAttributeBlock.Color.class).option(Composition.OPTION, Composition.MULTIPLY), "value", name, initial);
    }

    // ---- when it comes -----------------------------------------------------------------------

    /** All at one moment. */
    protected final VFXSystemBuilder burst(String name, int capacity, Object count, Object time) {
        var system = graph.system().named(name).capacity(capacity).world();
        with(system.spawn(SpawnBurstBlock.class), "count", count, "time", time);
        return system;
    }

    /** For so many seconds from a moment on. */
    protected final VFXSystemBuilder flow(String name, int capacity, Object perSecond, Object from, Object seconds) {
        var system = graph.system().named(name).capacity(capacity).world();
        with(system.spawner().option(SpawnContext.RUNS, SpawnContext.ONCE), SpawnContext.DELAY_BEFORE, from, SpawnContext.DURATION, seconds);
        put(system.spawn(SpawnRateBlock.class), "rate", perSecond);
        return system;
    }

    /** Only when another system says so. */
    protected final VFXSystemBuilder answer(String name, int capacity) {
        return graph.system().named(name).capacity(capacity).world();
    }

    protected final void lives(VFXSystemBuilder system, Object min, Object max) {
        put(system.start(SetAttributeBlock.Lifetime.class), "value", min.equals(max) ? min : random(min, max));
    }

    protected final void lives(VFXSystemBuilder system, Object seconds) {
        put(system.start(SetAttributeBlock.Lifetime.class), "value", seconds);
    }

    /** From nothing to all of it in {@code rise} seconds, and in {@code fall} seconds back to nothing at the end of life. */
    protected final Value comesAndGoes(float rise, float fall) {
        return times(smoothstep(0f, rise, get("age")), minus(1f, smoothstep(minus(get("lifetime"), fall), get("lifetime"), get("age"))));
    }

    /** In the time of the effect: up to 1 in {@code rise} seconds, there until {@code to}, and gone after {@code fall} more. */
    protected final Value during(float from, float rise, float to, float fall) {
        return envelope(EnvelopeNode.EFFECT_TIME, from, rise, to + fall, fall);
    }

    /** Restlessly between these two, each particle for itself. */
    protected final Value flickers(float lowest, float highest, float perSecond) {
        var node = graph.node(RhythmNode.class).option(RhythmNode.SHAPE, RhythmNode.FLICKER).option(RhythmNode.APART, true);
        return new Value(with(node, RhythmNode.LOWEST, lowest, RhythmNode.HIGHEST, highest, "rate", perSecond), "value");
    }

    /** Which of them it is, from 0. */
    protected final Value count() {
        return new Value(graph.node(CountNode.class).option(Per.OPTION, Per.PARTICLE), "number");
    }

    // ---- more than particles -----------------------------------------------------------------

    protected static IVFXReaction shakes(float degrees, float seconds, float distance) {
        return new ShakeReaction().setStrength(degrees).setSeconds(seconds).setDistance(distance);
    }

    protected static IVFXReaction sounds(String sound, float volume, float lowest, float highest) {
        return new SoundReaction(ResourceLocation.withDefaultNamespace(sound), volume, lowest, highest);
    }

    /** A post effect of Photon's own, as strong as {@code weight} says from its beginning to its end. */
    protected static PostEffectReaction flares(String effect, float seconds, float distance, float... weight) {
        var reaction = new PostEffectReaction(effect).setSeconds(seconds).setDistance(distance);
        reaction.getClip().weight(over(weight));
        return reaction;
    }

    protected static PostEffectReaction with(PostEffectReaction reaction, String parameter, float... curve) {
        reaction.getClip().params().put(parameter, new PostProcessClip.ParamOverride(PostProcessClip.ParamKind.FLOAT, new ArrayList<>(List.of(over(curve)))));
        return reaction;
    }

    private static NumberFunction over(float... curve) {
        if (curve.length == 1) return NumberFunction.constant(curve[0]);
        float most = 0;
        for (int i = 1; i < curve.length; i += 2) most = Math.max(most, curve[i]);
        var curves = new ECBCurves();
        curves.getSegments().clear();
        for (int i = 0; i + 3 < curve.length; i += 2) curves.getSegments().add(line(curve[i], curve[i + 1] / most, curve[i + 2], curve[i + 3] / most));
        return new Curve(0, most, 0, most, "", "", curves);
    }

    protected static CurveValue slowing() {
        return new CurveValue(List.of(easeOut()), 0, 1);
    }

    // ---- where and which way ------------------------------------------------------------------

    protected static VFXSystemBuilder.Node shaped(VFXSystemBuilder system, VFXShape shape, Object... inputs) {
        var block = system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, shape.id());
        for (int i = 0; i < inputs.length; i += 2) block.input((String) inputs[i], inputs[i + 1]);
        return block;
    }

    protected final void stands(VFXSystemBuilder system, Object position) {
        change(system.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, position);
    }

    protected final void flies(VFXSystemBuilder system, Object velocity) {
        change(system.starter(), SetAttributeBlock.Velocity.class, Composition.OVERWRITE, velocity);
    }

    protected final Value unit(Object way) {
        return value(NormalizeNode.class, "out", "v", way);
    }

    /** The z axis of its mesh goes this way. */
    protected final void aims(VFXSystemBuilder.Context context, Object forward) {
        with(context.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", forward);
    }

    protected static void faces(VFXSystemBuilder.Context context, String mode) {
        context.block(OrientBlock.class).option(OrientBlock.MODE, mode);
    }

    protected static void turned(VFXSystemBuilder system, Vector3f least, Vector3f most) {
        system.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "angle").onTheWay(least, most);
    }

    protected final void large(VFXSystemBuilder.Context context, Object size) {
        change(context, SetAttributeBlock.Size.class, Composition.OVERWRITE, size);
    }

    protected final void scaled(VFXSystemBuilder.Context context, Object scale) {
        change(context, SetAttributeBlock.Scale.class, Composition.OVERWRITE, scale);
    }

    protected final void data(VFXSystemBuilder.Context output, Object... four) {
        var value = value(CombineNode.class, "rgba");
        for (int i = 0; i < four.length; i++) put(value.node(), new String[]{"r", "g", "b", "a"}[i], four[i]);
        change(output, "customData0", Composition.OVERWRITE, value);
    }

    /** Rotates all it has about {@code middle}, for what a block has put there upright. */
    protected final void turnsAbout(VFXSystemBuilder system, Object middle, Value rotation) {
        var place = value(RotateNode.class, "out", "rotation", rotation, "in", minus(get("position"), middle));
        change(system.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(middle, place));
        change(system.starter(), "direction", Composition.OVERWRITE, value(RotateNode.class, "out", "rotation", rotation, "in", get("direction")));
        var all = graph.node(RotateNode.class).option(RotateNode.WHAT, RotateNode.ROTATION);
        with(all, "rotation", rotation, "in", get("orientation"));
        change(system.starter(), "orientation", Composition.OVERWRITE, new Value(all, "out"));
    }

    // ---- frequent kinds of particles -----------------------------------------------------------

    /** A ray out of where the particle is, along {@code direction} or straight up, that grows as long as {@code length}. */
    protected final VFXSystemBuilder.Context ray(VFXSystemBuilder system, Object wide, Value length, boolean upright) {
        return ray(system, "rays", wide, length, upright);
    }

    protected final VFXSystemBuilder.Context ray(VFXSystemBuilder system, String fourInARow, Object wide, Value length, boolean upright) {
        var output = quad(system, oneOf(picture(fourInARow), 4, 1), GLOWS);
        var grown = lerp(0.25f, 1f, minus(1f, times(minus(1f, lived()), minus(1f, lived())))).called("Grows");
        faces(output, upright ? OrientBlock.AXIS : OrientBlock.DIRECTION);
        large(output, 1f);
        scaled(output, vec3(wide, times(length, grown), 1f));
        change(output, SetAttributeBlock.Position.class, Composition.ADD, times(upright ? UP : get("direction"), times(times(length, grown), 0.5f)));
        return output;
    }

    /** Small lights that drift and glitter. */
    protected final VFXSystemBuilder.Context twinkles(VFXSystemBuilder system, float smallest, float largest) {
        mostly(system.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, smallest, largest);
        system.update(TurbulenceBlock.class).input("strength", 1.2f).input("frequency", 0.6f);
        var output = quad(system, "light:orb", GLOWS);
        waxes(output, "size", 0, 0, 0.15f, 1, 0.4f, 0.4f, 0.6f, 0.9f, 1, 0);
        return output;
    }

    /** Sparks that fly and fall, the longer the faster. */
    protected final VFXSystemBuilder.Context sprays(VFXSystemBuilder system, float shortest, float longest, float wide) {
        lives(system, shortest, longest);
        system.update(GravityBlock.class);
        system.update(DragBlock.class).input("drag", 1.2f);
        var output = quad(system, "light:streak", GLOWS);
        faces(output, OrientBlock.VELOCITY);
        large(output, 1f);
        scaled(output, vec3(wide * 2, sum(wide * 4, times(length(get("velocity")), 0.07f)), 1f));
        waxes(output, "alpha", 0, 1, 0.6f, 1, 1, 0);
        return output;
    }

    protected final Value sine(Object radians) {
        return value(SinNode.class, "out", "a", radians);
    }

    protected final Value cosine(Object radians) {
        return value(CosNode.class, "out", "a", radians);
    }

    protected final Value length(Object of) {
        return value(LengthNode.class, "out", "v", of);
    }

    // ---- looks -------------------------------------------------------------------------------

    /** A picture of the library, with a light of its own. */
    protected static KilaMaterial picture(String texture) {
        var material = new KilaMaterial();
        material.main.texture.texture = MaterialLibrary.texture(texture);
        material.main.texture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
        material.worldLight = false;
        material.doubleSided = true;
        return material;
    }

    /** All over a mesh, again and again, where it is light it is there. */
    protected static KilaMaterial surface(String texture, float across, float along) {
        var material = picture(texture);
        material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        material.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
        material.main.texture.tiling(across, along);
        return material;
    }

    /** One of several in the same picture. */
    protected static KilaMaterial oneOf(KilaMaterial material, int columns, int rows) {
        material.main.flipbook = true;
        material.main.columns = columns;
        material.main.rows = rows;
        material.main.frameSource = KilaMainTexture.FrameSource.DRIVER;
        material.main.randomStart = true;
        return material;
    }

    protected static KilaMaterial ramp(KilaMaterial material, int... argb) {
        material.ramp.setEnable(true);
        var colors = new GradientColor(argb);
        material.ramp.gradient.getRgbP().clear();
        material.ramp.gradient.getRgbP().addAll(colors.getRgbP());
        material.ramp.gradient.getAP().clear();
        material.ramp.gradient.getAP().addAll(colors.getAP());
        return material;
    }

    protected static KilaMaterial soft(KilaMaterial material, float distance) {
        material.depth.setEnable(true);
        material.depth.distance = distance;
        return material;
    }

    /** Gone where custom data 0 x says, with an edge of the width of its y. */
    protected static KilaMaterial dissolves(KilaMaterial material, String noise, float across, float along) {
        var cut = material.dissolve;
        cut.setEnable(true);
        cut.texture.texture = MaterialLibrary.texture(noise);
        cut.texture.tiling(across, along);
        cut.progress.value = 0;
        cut.progress.bindCustom(0, 0, 1);
        cut.edgeWidth.value = 0;
        cut.edgeWidth.bindCustom(0, 1, 1);
        cut.edgeColorLink.bindCustom(1, KilaColorLink.Mode.REPLACE);
        return material;
    }

    protected static IModelSource model(String name) {
        return new ObjModelSource(Photon.id("models/" + name + ".obj"));
    }

    /** One of its own is drawn as it says, back faces first for one. */
    protected static IMaterial drawn(IMaterial material, BlendMode.Preset blend) {
        if (material instanceof KilaMaterial kila) {
            kila.blend = blend;
            kila.depthWrite = blend == SOLID;
        }
        return material;
    }

    protected static VFXSystemBuilder.Context mesh(VFXSystemBuilder system, IModelSource model, IMaterial material, BlendMode.Preset blend) {
        return system.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(drawn(material, blend), blend)
                .look(look -> look.setModel(new MeshData(model)));
    }

    protected static VFXSystemBuilder.Context mesh(VFXSystemBuilder system, String model, IMaterial material, BlendMode.Preset blend) {
        return mesh(system, model(model), material, blend);
    }

    protected static VFXSystemBuilder.Context quad(VFXSystemBuilder system, IMaterial material, BlendMode.Preset blend) {
        return system.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(drawn(material, blend), blend);
    }

    protected static VFXSystemBuilder.Context quad(VFXSystemBuilder system, String ofLibrary, BlendMode.Preset blend) {
        return quad(system, MaterialLibrary.get(ofLibrary), blend).called(ofLibrary.substring(ofLibrary.indexOf(':') + 1));
    }

    /** Painted on whatever is there, {@code high} blocks up and down from where it is. */
    protected final VFXSystemBuilder.Context painted(VFXSystemBuilder system, KilaMaterial material, BlendMode.Preset blend, float high, Object wide) {
        material.projection.setEnable(true);
        material.projection.orientation = KilaProjection.Orientation.PARTICLE;
        var output = mesh(system, "cube", material, blend).look(look -> look.setOrderInLayer(-1));
        large(output, wide);
        scaled(output, vec3(1f, over(high * 2, get("size")), 1f).called("A box as high for all"));
        return output;
    }

    protected final VFXSystemBuilder.Context light(VFXSystemBuilder system, Object range, Object intensity) {
        return (VFXSystemBuilder.Context) with(system.output(LightOutputContext.class), "range", range, "intensity", intensity);
    }

    /** Its colour times these, one after the other. */
    protected static void cools(VFXSystemBuilder.Context output, int... argb) {
        output.block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "color").option(Composition.OPTION, Composition.MULTIPLY).input("gradient", gradient(argb));
    }

    protected static void waxes(VFXSystemBuilder.Context output, String attribute, float... curve) {
        overLife(output, attribute, 0, 1).input("curve", curve(curve));
    }
}
