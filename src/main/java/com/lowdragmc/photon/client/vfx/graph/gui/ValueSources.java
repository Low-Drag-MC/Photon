package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.GradientValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.nodes.artistic.curve.SampleCurveNode;
import com.lowdragmc.kilagraph.rendertype.nodes.artistic.gradient.SampleGradientNode;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.Node;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.GraphNodeCreationData;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.NodeItemLibraryData;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.NodeModelLibraryItem;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.SpawnFlags;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.InputOutputPortsNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.group.GroupInputNode;
import com.lowdragmc.photon.client.vfx.graph.operator.AgeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

final class ValueSources {
    private static final Map<TypeHandle, String> RANDOM = Map.of(TypeHandles.FLOAT, "Float", RenderTypeGraphTypes.VEC2, "Vec2",
            RenderTypeGraphTypes.VEC3, "Vec3", RenderTypeGraphTypes.VEC4, "Vec4", TypeHandles.INT, "Int");

    private static final List<TypeHandle> FOUR = List.of(RenderTypeGraphTypes.VEC4, TypeHandles.COLOR, TypeHandles.HDR_COLOR);
    private static final List<TypeHandle> NUMBERS = List.of(TypeHandles.FLOAT, TypeHandles.INT);

    private final VFXGraphView view;
    private final PortModel input;
    private final VFXGraph graph;
    private final TypeHandle type;

    ValueSources(VFXGraphView view, PortModel input) {
        this.view = view;
        this.input = input;
        graph = (VFXGraph) view.getGraph();
        type = input.getDataTypeHandle();
    }

    TreeBuilder.Menu menu(float x, float y) {
        var menu = TreeBuilder.Menu.start();
        if (input.isConnected()) {
            menu.leaf("photon.vfx.editor.source.value", () -> view.edit("photon.vfx.editor.source.value", () -> new VFXEdits(graph).release(input)));
            menu.crossLine();
        }
        if (type.equals(TypeHandles.FLOAT)) {
            menu.leaf("photon.vfx.editor.source.curve", () -> feed("photon.vfx.editor.source.curve", this::curve));
        }
        if (type.equals(TypeHandles.HDR_COLOR) || type.equals(TypeHandles.COLOR) || type.equals(RenderTypeGraphTypes.VEC4)) {
            menu.leaf("photon.vfx.editor.source.gradient", () -> feed("photon.vfx.editor.source.gradient", this::gradient));
        }
        if (RANDOM.containsKey(type)) {
            menu.leaf("photon.vfx.editor.source.random", () -> feed("photon.vfx.editor.source.random", () -> {
                var node = node(RandomNode.class);
                VFXGraph.setOption(node, "type", RANDOM.get(type));
                // what was set so far is the most there will be
                if (part(constant(), 0.5f) instanceof Object half && !half.equals(part(constant(), 0))) {
                    VFXGraph.setInput(node, "min", half);
                    VFXGraph.setInput(node, "max", part(constant(), 1));
                }
                return node.getOutputsById().get("value");
            }));
        }
        attributes(menu);
        groupInputs(menu);
        parameters(menu);
        computations(menu);
        menu.crossLine();
        menu.leaf("photon.vfx.editor.source.operator", () -> operators(x, y));
        menu.leaf("photon.vfx.editor.open", () -> view.open(view.outline().placeOf((AbstractNodeModel) input.getNodeModel())));
        return menu;
    }

    private void feed(String name, Supplier<PortModel> source) {
        view.edit(name, () -> {
            var output = source.get();
            if (output != null) new VFXEdits(graph).feed(input, output);
        });
    }

    private NodeModel node(Class<? extends Node> type) {
        var at = VFXArrangement.room(VFXOutline.of(graph), VFXOutline.of(graph).placeOf((AbstractNodeModel) input.getNodeModel()));
        return graph.addNode(type, at.x, at.y);
    }

    private PortModel overLife(Class<? extends Node> type, String output) {
        var node = node(type);
        var age = graph.addNode(AgeNode.class, node.getPosition().x - VFXArrangement.NODE_WIDTH - VFXArrangement.NODE_GAP, node.getPosition().y);
        graph.connect(age, "share", node, "time");
        return node.getOutputsById().get(output);
    }

    /** Up to what was set so far. */
    private PortModel curve() {
        var output = overLife(SampleCurveNode.class, "value");
        if (constant() instanceof Float most && most != 0) {
            var ramp = CurveValue.defaultValue();
            VFXGraph.setInput((NodeModel) output.getNodeModel(), "curve", new CurveValue(ramp.segments(), Math.min(most, 0), Math.max(most, 0)));
        }
        return output;
    }

    /** From the colour that was set so far to nothing. */
    private PortModel gradient() {
        var output = overLife(SampleGradientNode.class, "color");
        int argb = switch (constant()) {
            case HDRColor color -> FastColor.ARGB32.colorFromFloat(share(color.getA()), share(color.getR()), share(color.getG()), share(color.getB()));
            case Integer color -> color;
            case null, default -> -1;
        };
        VFXGraph.setInput((NodeModel) output.getNodeModel(), "gradient",
                new GradientValue(new GradientColor(argb, argb & 0xFFFFFF), RenderTypeGraphTypes.BlendMode.BLEND));
        return output;
    }

    private static float share(float value) {
        return Mth.clamp(value, 0, 1);
    }

    @Nullable
    private Object constant() {
        var constant = input.getEmbeddedValue();
        return constant == null ? null : constant.getValue();
    }

    @Nullable
    private static Object part(@Nullable Object value, float share) {
        return switch (value) {
            case Float number -> number * share;
            case Integer number -> Math.round(number * share);
            case Vector2f vector -> new Vector2f(vector).mul(share);
            case Vector3f vector -> new Vector3f(vector).mul(share);
            case Vector4f vector -> new Vector4f(vector).mul(share);
            case null, default -> null;
        };
    }

    private void attributes(TreeBuilder.Menu menu) {
        menu.branch("photon.vfx.editor.source.attribute", branch -> {
            for (var attribute : VFXAttributes.all()) {
                if (!converts(AttributeOption.portType(attribute.type()))) continue;
                branch.leaf("vfx.attribute." + attribute.name(), () -> feed("photon.vfx.editor.source.attribute", () -> {
                    var node = node(GetAttributeNode.class);
                    VFXGraph.setOption(node, AttributeOption.ATTRIBUTE, attribute.name());
                    return node.getOutputsById().get(GetAttributeNode.VALUE);
                }));
            }
        });
    }

    private void parameters(TreeBuilder.Menu menu) {
        menu.branch("photon.vfx.editor.source.parameter", branch -> {
            for (var variable : graph.graphModel.getGraphVariableModels()) {
                if (variable == null || !converts(variable.getDataTypeHandle())) continue;
                branch.leaf(Component.literal(variable.getName()), () -> feed("photon.vfx.editor.source.parameter", () -> {
                    var outline = VFXOutline.of(graph);
                    var at = VFXArrangement.room(outline, outline.placeOf((AbstractNodeModel) input.getNodeModel()));
                    return graph.graphModel.createVariableNode(variable, at, null, null).getOutputPort();
                }));
            }
            if (!VFXTypes.VARIABLES.contains(type)) return;
            branch.crossLine();
            branch.leaf("photon.vfx.editor.source.new_parameter", () -> view.edit("photon.vfx.editor.source.new_parameter", () -> {
                var constant = input.getEmbeddedValue();
                new VFXEdits(graph).release(input);
                graph.expose(input.getDisplayName().getString(), type, constant == null ? null : constant.getValue(), (NodeModel) input.getNodeModel(), input.getUniqueName());
            }));
        });
    }

    private void groupInputs(TreeBuilder.Menu menu) {
        var group = view.groupOf((AbstractNodeModel) input.getNodeModel());
        if (group == null || !GroupInputNode.isInput(type)) return;
        var fed = VFXOutline.fedBy((AbstractNodeModel) input.getNodeModel());
        menu.branch("photon.vfx.editor.source.group", branch -> {
            for (var node : group.inputs().values()) {
                var output = node.getOutputsById().get(GroupInputNode.VALUE);
                if (fed.contains(node) || !converts(output.getDataTypeHandle())) continue;
                branch.leaf(ValueText.title(node), () -> feed("photon.vfx.editor.source.group", () -> output));
            }
            branch.crossLine();
            branch.leaf("photon.vfx.editor.source.new_group_input", () -> view.edit("photon.vfx.editor.source.new_group_input", () ->
                    new GroupEdits(graph).ask(input, group, VFXArrangement.room(VFXOutline.of(graph), VFXOutline.of(graph).placeOf((AbstractNodeModel) input.getNodeModel())))));
        });
    }

    private void computations(TreeBuilder.Menu menu) {
        var outputs = new LinkedHashSet<PortModel>();
        var current = VFXOutline.sourceOf(input);
        var fed = VFXOutline.fedBy((AbstractNodeModel) input.getNodeModel());
        for (var node : graph.graphModel.getNodeModels()) {
            if (!(node instanceof NodeModel model) || !VFXOutline.computes(model) || fed.contains(model) || VFXGraph.nodeOf(model) instanceof GroupInputNode) continue;
            for (var output : model.getOutputsById().values()) {
                if (output != current && output.isConnected() && graph.graphModel.isCompatiblePort(input, output)) outputs.add(output);
            }
        }
        if (outputs.isEmpty()) return;
        menu.branch("photon.vfx.editor.source.computed", branch -> {
            for (var output : outputs) {
                var user = output.getConnectedPorts().getFirst();
                var use = Component.empty().append(ValueText.source(output)).append(Component.literal("  → " + ValueText.title(
                        view.outline().placeOf((AbstractNodeModel) user.getNodeModel())).getString()).withColor(EditorParts.FAINT));
                branch.leaf(use, () -> feed("photon.vfx.editor.source.computed", () -> output));
            }
        });
    }

    private void operators(float x, float y) {
        view.itemLibrary.showWithNodesFitPort(x, y, List.of(input), item -> {
            if (!(item instanceof NodeModelLibraryItem library)) return;
            var wanted = library.getData() instanceof NodeItemLibraryData data ? data.portToConnect() : null;
            feed("photon.vfx.editor.source.operator", () -> {
                var outline = VFXOutline.of(graph);
                var at = VFXArrangement.room(outline, outline.placeOf((AbstractNodeModel) input.getNodeModel()));
                var made = library.createNode(new GraphNodeCreationData(graph.graphModel, at, SpawnFlags.DEFAULT, null));
                return made instanceof InputOutputPortsNodeModel node ? output(node, wanted) : null;
            });
        });
    }

    @Nullable
    private PortModel output(InputOutputPortsNodeModel node, @Nullable PortModel wanted) {
        for (var port : node.getPorts()) {
            if (wanted != null && port.getUniqueName().equals(wanted.getUniqueName()) && port.getDirection() == wanted.getDirection()) return port;
        }
        return node.getPortFitToConnectTo(input);
    }

    /** Whether a value of this kind is of use here: more can be wired than makes sense. */
    private boolean converts(TypeHandle from) {
        if (from.equals(type) || FOUR.contains(from) && FOUR.contains(type) || NUMBERS.contains(from) && NUMBERS.contains(type)) return true;
        return from.equals(TypeHandles.FLOAT) && (FOUR.contains(type) || type.equals(RenderTypeGraphTypes.VEC2) || type.equals(RenderTypeGraphTypes.VEC3));
    }
}
