package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.nodes.channel.CombineNode;
import com.lowdragmc.kilagraph.rendertype.nodes.channel.SplitNode;
import com.lowdragmc.kilagraph.rendertype.nodes.constant.ColorNode;
import com.lowdragmc.kilagraph.rendertype.nodes.input.basic.Vec2Node;
import com.lowdragmc.kilagraph.rendertype.nodes.input.basic.Vec3Node;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.AndNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.BranchNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.CompareNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.NotNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.OrNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.ExpNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.LengthNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.ModNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.NormalizeNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.AddNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.DivideNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.SqrtNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.SubtractNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.interpolation.LerpNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.interpolation.SmoothstepNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.range.FractNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.range.MaxNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.range.MinNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.range.SaturateNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.round.FloorNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.trigonometry.SinNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.vector.DistanceNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.vector.DotNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.math.curve.ExplicitCubicBezierCurve2;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.Node;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.operator.CountNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RhythmNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.joml.Vector3f;

/** For graphs without a line of code: numbers are worked out by the nodes for it. What one takes is an {@link Out} or a constant. */
abstract class WiredPreset extends PresetBuilder {
    private static final List<String> COMPARISONS = List.of("less", "lessEqual", "greater", "greaterEqual", "equal", "notEqual");
    /** What comes out of a node. */
    record Out(VFXSystemBuilder.Node node, String port) {
    }

    /** One of the numbers of the graph that whoever plays it can change. Read in several places it is still one. */
    record Parameter(String name, TypeHandle type, Object initial) {
    }

    private final Set<String> parameters = new HashSet<>();

    protected WiredPreset(VFXGraph graph) {
        super(graph);
    }

    static Out out(VFXSystemBuilder.Node node, String port) {
        return new Out(node, port);
    }

    protected final <T extends VFXSystemBuilder.Node> T give(T node, String input, Object value) {
        if (value instanceof Out out) wire(out.node(), out.port(), node, input);
        else if (value instanceof Parameter(var name, var type, var initial)) parameter(name, type, initial, node, input);
        else node.input(input, value);
        return node;
    }

    static Parameter parameter(String name, float initial) {
        return new Parameter(name, TypeHandles.FLOAT, initial);
    }

    private void parameter(String name, TypeHandle type, Object initial, VFXSystemBuilder.Node node, String port) {
        if (parameters.add(name)) graph.expose(name, type, initial, node.model(), port);
        else graph.read(name, node.model(), port);
    }

    /** One whose ports take numbers and vectors alike and leave a constant vector be. */
    private Out math(Class<? extends Node> type, Object... inputs) {
        var node = graph.node(type);
        for (int i = 0; i < inputs.length; i += 2) {
            give(node, (String) inputs[i], inputs[i + 1] instanceof Vector3f v ? vec3(v.x, v.y, v.z) : inputs[i + 1]);
        }
        return out(node, "out");
    }

    protected final Out add(Object a, Object b) {
        return math(AddNode.class, "a", a, "b", b);
    }

    protected final Out minus(Object a, Object b) {
        return math(SubtractNode.class, "a", a, "b", b);
    }

    protected final Out times(Object a, Object b) {
        return math(MultiplyNode.class, "a", a, "b", b);
    }

    protected final Out over(Object a, Object b) {
        return math(DivideNode.class, "a", a, "b", b);
    }

    protected final Out mod(Object a, Object b) {
        return math(ModNode.class, "a", a, "b", b);
    }

    protected final Out least(Object a, Object b) {
        return math(MinNode.class, "a", a, "b", b);
    }

    protected final Out most(Object a, Object b) {
        return math(MaxNode.class, "a", a, "b", b);
    }

    protected final Out mix(Object a, Object b, Object t) {
        return math(LerpNode.class, "a", a, "b", b, "t", t);
    }

    /** 0 below {@code from}, 1 above {@code to}. */
    protected final Out rise(Object from, Object to, Object x) {
        return math(SmoothstepNode.class, "edge0", from, "edge1", to, "x", x);
    }

    protected final Out saturate(Object x) {
        return math(SaturateNode.class, "a", x);
    }

    protected final Out fract(Object x) {
        return math(FractNode.class, "a", x);
    }

    protected final Out floor(Object x) {
        return math(FloorNode.class, "a", x);
    }

    protected final Out exp(Object x) {
        return math(ExpNode.class, "a", x);
    }

    protected final Out sine(Object x) {
        return math(SinNode.class, "a", x);
    }

    protected final Out root(Object x) {
        return math(SqrtNode.class, "a", x);
    }

    protected final Out distance(Object a, Object b) {
        return math(DistanceNode.class, "a", a, "b", b);
    }

    protected final Out length(Object v) {
        return math(LengthNode.class, "v", v);
    }

    protected final Out unit(Object v) {
        return math(NormalizeNode.class, "v", v);
    }

    protected final Out dot(Object a, Object b) {
        return math(DotNode.class, "a", a, "b", b);
    }

    protected final Out vec2(Object x, Object y) {
        return math(Vec2Node.class, "x", x, "y", y);
    }

    protected final Out vec3(Object x, Object y, Object z) {
        return math(Vec3Node.class, "x", x, "y", y, "z", z);
    }

    /** @param which of its numbers: r, g, b or a */
    protected final Out part(Object vector, String which) {
        return out(give(graph.node(SplitNode.class), "in", vector), which);
    }

    /** @param how one of {@link #COMPARISONS} */
    protected final Out compare(Object a, String how, Object b) {
        // an unknown one would quietly be "equal"
        if (!COMPARISONS.contains(how)) throw new IllegalArgumentException("No comparison '" + how + "', only " + COMPARISONS);
        return out(give(give(graph.node(CompareNode.class).option("op", how), "a", a), "b", b), "out");
    }

    protected final Out both(Object a, Object b) {
        return math(AndNode.class, "a", a, "b", b);
    }

    protected final Out either(Object a, Object b) {
        return math(OrNode.class, "a", a, "b", b);
    }

    protected final Out not(Object a) {
        return math(NotNode.class, "a", a);
    }

    protected final Out when(Object condition, Object yes, Object no) {
        return math(BranchNode.class, "predicate", condition, "t", yes, "f", no);
    }

    protected final Out random(Object from, Object to) {
        return randomPer(Per.PARTICLE, from, to);
    }

    protected final Out randomPer(String each, Object from, Object to) {
        return out(give(give(graph.node(RandomNode.class).option(Per.OPTION, each), "min", from), "max", to), "value");
    }

    protected final Out randomPer(String each, Object from, Object to, float rate) {
        var node = graph.node(RandomNode.class).option(Per.OPTION, each).option(RandomNode.CHANGES, RandomNode.AT_A_RATE).input("rate", rate);
        return out(give(give(node, "min", from), "max", to), "value");
    }

    /** Restlessly between these two, each particle for itself, without jumps. */
    protected final Out flickers(float lowest, float highest, float perSecond) {
        return out(graph.node(RhythmNode.class).option(RhythmNode.SHAPE, RhythmNode.FLICKER).option(RhythmNode.APART, true)
                .input(RhythmNode.LOWEST, lowest).input(RhythmNode.HIGHEST, highest).input("rate", perSecond), "value");
    }

    /** One of so many, from 0 on. */
    protected final Out randomIndex(String each, int of) {
        return out(graph.node(RandomNode.class).option("type", "Int").option(Per.OPTION, each).input("max", of - 1), "value");
    }

    protected final VFXSystemBuilder.Node count(String each, int inGroup) {
        return graph.node(CountNode.class).option(Per.OPTION, each).input("inGroup", inGroup);
    }

    protected final Out get(String attribute) {
        return out(attribute(attribute), "value");
    }

    /** One of the graph's own attributes. */
    protected final Out get(String name, String type) {
        return out(own(graph.node(GetAttributeNode.class), name, type), "value");
    }

    static <T extends VFXSystemBuilder.Node> T own(T node, String name, String type) {
        node.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, type);
        return node;
    }

    /** A list that whoever plays the effect can change, by its name. */
    protected final void list(String name, ListValue initial, VFXSystemBuilder.Node node) {
        parameter(name, VFXTypes.LIST, initial, node, "list");
    }

    protected final Out color(HDRColor color) {
        return out(graph.node(ColorNode.class).option("mode", ColorNode.MODE_HDR).option("hdr_color", color), "color");
    }

    /** A color of light, which may be brighter than 1. */
    static HDRColor light(float r, float g, float b) {
        float most = Math.max(Math.max(r, g), Math.max(b, 1));
        return new HDRColor(r / most, g / most, b / most, 1, most);
    }

    /** What makes a color so many times as bright and leaves its alpha alone. */
    protected final Out bright(Object times, Object alpha) {
        var node = graph.node(CombineNode.class);
        for (var port : List.of("r", "g", "b")) give(node, port, times);
        return out(give(node, "a", alpha), "rgba");
    }

    /** @param points the place and the height of each, both from 0 to 1, one after the other */
    static CurveValue curve(float... points) {
        var lines = new ArrayList<ExplicitCubicBezierCurve2>();
        for (int i = 2; i < points.length; i += 2) lines.add(line(points[i - 2], points[i - 1], points[i], points[i + 1]));
        return new CurveValue(lines, 0, 1);
    }

    /** Has its particles be gone so many seconds after the effect was told to end. 1 until then, on its way to 0 while they leave. */
    protected final Out leaving(VFXSystemBuilder system, float seconds) {
        system.leaves(seconds);
        return minus(1f, rise(0f, seconds, out(graph.node(EffectTimeNode.class), "stopped")));
    }

    /** Has an attribute be so many times of what it is. */
    protected final void multiply(VFXSystemBuilder.Node setter, Object value) {
        give(setter.option(Composition.OPTION, Composition.MULTIPLY), "value", value);
    }
}
