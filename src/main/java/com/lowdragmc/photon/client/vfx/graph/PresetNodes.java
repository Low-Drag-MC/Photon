package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.nodes.channel.CombineNode;
import com.lowdragmc.kilagraph.rendertype.nodes.channel.SplitNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.AndNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.BranchNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.CompareNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.ModNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.AddNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.DivideNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.SubtractNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.interpolation.LerpNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.interpolation.SmoothstepNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.range.MaxNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.range.MinNode;
import com.lowdragmc.lowdraglib2.math.curve.ExplicitCubicBezierCurve2;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.BlockNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.Node;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.operator.AgeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ChanceNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** Graphs that do their sums with ordinary nodes, as one put together by hand does. */
abstract class PresetNodes extends PresetBuilder {
    protected PresetNodes(VFXGraph graph) {
        super(graph);
    }

    /** What a node gives, to go on with. Wherever one is taken a number will do, too. */
    protected record Value(VFXSystemBuilder.Node node, String port) {
        Value called(String name) {
            node.called(name);
            return this;
        }
    }

    protected final void put(VFXSystemBuilder.Node node, String port, Object value) {
        if (value instanceof Value from) wire(from.node, from.port, node, port);
        else node.input(port, value);
    }

    /** @param inputs a port and what it gets, one after the other */
    protected final VFXSystemBuilder.Node with(VFXSystemBuilder.Node node, Object... inputs) {
        for (int i = 0; i < inputs.length; i += 2) put(node, (String) inputs[i], inputs[i + 1]);
        return node;
    }

    protected final Value value(Class<? extends Node> type, String output, Object... inputs) {
        return new Value(with(graph.node(type), inputs), output);
    }

    protected static VFXSystemBuilder.Node custom(VFXSystemBuilder.Node node, String name, String type) {
        return node.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, type);
    }

    protected final Value get(String attribute) {
        return new Value(attribute(attribute), "value");
    }

    protected final Value get(String own, String type) {
        return new Value(custom(attribute("size"), own, type), "value");
    }

    /** Sets, adds to, multiplies or blends an attribute. */
    protected static VFXSystemBuilder.Node set(VFXSystemBuilder.Node block, String attribute, String composition) {
        return block.option(AttributeOption.ATTRIBUTE, attribute).option(Composition.OPTION, composition);
    }

    protected final VFXSystemBuilder.Node change(VFXSystemBuilder.Context context, Class<? extends BlockNode> attribute, String composition, Object value) {
        return with(context.block(attribute).option(Composition.OPTION, composition), "value", value);
    }

    protected final VFXSystemBuilder.Node change(VFXSystemBuilder.Context context, String attribute, String composition, Object value) {
        return with(set(context.block(SetAttributeBlock.Any.class), attribute, composition), "value", value);
    }

    /** Not by its alpha: what has little of that is left out by materials, with the soft edges first. */
    protected final void brighten(VFXSystemBuilder.Context context, Value by) {
        change(context, SetAttributeBlock.Color.class, Composition.MULTIPLY, vec3(by, by, by).called("How bright"));
    }

    /** Most of them near {@code from}, few near {@code to}. */
    protected static VFXSystemBuilder.Node mostly(VFXSystemBuilder.Node overLife, String attribute, String composition, Object from, Object to) {
        var seldom = new ExplicitCubicBezierCurve2(new Vector2f(0, 0), new Vector2f(1 / 3f, 0), new Vector2f(2 / 3f, 0), new Vector2f(1, 1));
        return overLife.option(AttributeOverLifeBlock.ATTRIBUTE, attribute).option(Composition.OPTION, composition).option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.RANDOM)
                .input("curve", new CurveValue(List.of(seldom), 0, 1)).input("from", from).input("to", to);
    }

    // ---- sums --------------------------------------------------------------------------------

    /** The ports of sums take whatever is wired to them, but what is typed there is a number. */
    private Object whole(Object value) {
        return value instanceof Vector3f vector ? vec3(vector.x, vector.y, vector.z) : value instanceof Integer number ? number.floatValue() : value;
    }

    private Value math(Class<? extends Node> type, String output, Object... inputs) {
        for (int i = 1; i < inputs.length; i += 2) inputs[i] = whole(inputs[i]);
        return value(type, output, inputs);
    }

    protected final Value sum(Object a, Object b) {
        return math(AddNode.class, "out", "a", a, "b", b);
    }

    protected final Value minus(Object a, Object b) {
        return math(SubtractNode.class, "out", "a", a, "b", b);
    }

    protected final Value times(Object a, Object b) {
        return math(MultiplyNode.class, "out", "a", a, "b", b);
    }

    protected final Value over(Object a, Object b) {
        return math(DivideNode.class, "out", "a", a, "b", b);
    }

    protected final Value rest(Object a, Object b) {
        return math(ModNode.class, "out", "a", a, "b", b);
    }

    protected final Value least(Object a, Object b) {
        return math(MinNode.class, "out", "a", a, "b", b);
    }

    protected final Value most(Object a, Object b) {
        return math(MaxNode.class, "out", "a", a, "b", b);
    }

    protected final Value lerp(Object a, Object b, Object t) {
        return math(LerpNode.class, "out", "a", a, "b", b, "t", t);
    }

    protected final Value smoothstep(Object from, Object to, Object x) {
        return math(SmoothstepNode.class, "out", "edge0", from, "edge1", to, "x", x);
    }

    protected final Value isLess(Object a, Object b) {
        var node = graph.node(CompareNode.class).option("op", "less");
        return new Value(with(node, "a", whole(a), "b", whole(b)), "out");
    }

    protected final Value both(Object a, Object b) {
        return value(AndNode.class, "out", "a", a, "b", b);
    }

    protected final Value either(Value yes, Object then, Object otherwise) {
        return math(BranchNode.class, "out", "predicate", yes, "t", then, "f", otherwise);
    }

    protected final Value vec3(Object x, Object y, Object z) {
        return value(CombineNode.class, "rgb", "r", x, "g", y, "b", z);
    }

    protected final Value vec2(Object x, Object y) {
        return value(CombineNode.class, "rg", "r", x, "g", y);
    }

    protected final Value part(Value of, String channel) {
        return new Value(with(graph.node(SplitNode.class), "in", of), channel);
    }

    // ---- times and chances -------------------------------------------------------------------

    protected final Value random(Object min, Object max) {
        var node = graph.node(RandomNode.class).option("type", min instanceof Vector3f ? "Vec3" : "Float");
        return new Value(with(node, "min", min, "max", max), "value");
    }

    protected final Value chance(Object chance) {
        return value(ChanceNode.class, "yes", "chance", chance);
    }

    /** 0 at birth, 1 at the end. */
    protected final Value lived() {
        return value(AgeNode.class, "share");
    }

    protected final Value effectTime() {
        return value(EffectTimeNode.class, "time");
    }

    /** Another one in every step. */
    protected final Value shaking(Object min, Object max) {
        var node = graph.node(RandomNode.class).option("type", "Vec3").option(RandomNode.CHANGES, RandomNode.EVERY_STEP);
        return new Value(with(node, "min", min, "max", max), "value");
    }

    protected final Value envelope(String by, Object begins, Object rise, Object ends, Object fall) {
        var node = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, by);
        return new Value(with(node, "begins", begins, "rise", rise, "ends", ends, "fall", fall), "value");
    }

    /** Straight from point to point. */
    protected static CurveValue curve(float... xy) {
        var parts = new ArrayList<ExplicitCubicBezierCurve2>();
        for (int i = 0; i + 3 < xy.length; i += 2) parts.add(line(xy[i], xy[i + 1], xy[i + 2], xy[i + 3]));
        return new CurveValue(parts, 0, 1);
    }
}
