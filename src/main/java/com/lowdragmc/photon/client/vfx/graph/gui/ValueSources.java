package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.GradientValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.nodes.artistic.curve.SampleCurveNode;
import com.lowdragmc.kilagraph.rendertype.nodes.artistic.gradient.SampleGradientNode;
import com.lowdragmc.kilagraph.rendertype.nodes.input.basic.Vec2Node;
import com.lowdragmc.kilagraph.rendertype.nodes.input.basic.Vec3Node;
import com.lowdragmc.kilagraph.rendertype.nodes.input.basic.Vec4Node;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.CompareNode;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.Node;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphResource;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.GraphNodeCreationData;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.NodeItemLibraryData;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.NodeModelLibraryItem;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.SpawnFlags;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.InputOutputPortsNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.variable.VariableDeclarationModelBase;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.group.GroupInputNode;
import com.lowdragmc.photon.client.vfx.graph.operator.AgeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ChanceNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RepeatNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RhythmNode;
import com.lowdragmc.photon.client.vfx.graph.operator.SpawnStateNode;
import com.lowdragmc.photon.gui.editor.resource.VFXFunctionGraphResource;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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

    private static final Map<TypeHandle, Class<? extends Node>> VECTORS = Map.of(RenderTypeGraphTypes.VEC2, Vec2Node.class,
            RenderTypeGraphTypes.VEC3, Vec3Node.class, RenderTypeGraphTypes.VEC4, Vec4Node.class);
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
        addTo(menu, x, y);
        return menu;
    }

    void addTo(TreeBuilder.Menu menu, float x, float y) {
        if (input.isConnected()) {
            menu.leaf("photon.vfx.editor.source.value", () -> view.edit("photon.vfx.editor.source.value", () -> new VFXEdits(graph).release(input)));
            if (!isShared()) otherOutputs(menu);
            menu.crossLine();
        }
        if (isShared()) {
            parameters(menu);
            return;
        }
        // no particle is there yet for a spawner to ask
        boolean spawns = spawns();
        if (type.equals(TypeHandles.FLOAT)) {
            if (!spawns) leaf(menu, "curve", () -> curve(overLife()));
            menu.branch("photon.vfx.editor.source.time", branch -> {
                if (spawns) leaf(branch, "curve_loop", () -> curve(node(SpawnStateNode.class).getOutputsById().get("share")));
                leaf(branch, "curve_time", () -> curve(overTime()));
                leaf(branch, "in_and_out", this::inAndOut);
                for (var shape : List.of(RhythmNode.FLICKER, RhythmNode.WAVE, RhythmNode.PULSE, RhythmNode.BEAT)) {
                    leaf(branch, shape.toLowerCase(Locale.ROOT), () -> rhythm(shape));
                }
            });
        }
        if (FOUR.contains(type)) {
            if (!spawns) leaf(menu, "gradient", () -> gradient(overLife()));
            leaf(menu, "gradient_time", () -> gradient(overTime()));
        }
        if (RANDOM.containsKey(type)) {
            var random = spawns ? "photon.vfx.editor.source.random_spawn" : "photon.vfx.editor.source.random";
            menu.leaf(random, () -> feed(random, () -> {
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
        if (VECTORS.containsKey(type)) leaf(menu, "parts", this::parts);
        if (type.equals(TypeHandles.BOOL)) {
            comparisons(menu, spawns);
            if (!spawns) leaf(menu, "chance", () -> node(ChanceNode.class).getOutputsById().get("yes"));
        }
        if (!spawns) attributes(menu);
        groupInputs(menu);
        parameters(menu);
        computations(menu);
        functions(menu);
        menu.crossLine();
        menu.leaf("photon.vfx.editor.source.operator", () -> operators(x, y));
        menu.leaf("photon.vfx.editor.open", () -> view.open(view.outline().placeOf((AbstractNodeModel) input.getNodeModel())));
    }

    /** What else comes out of the node it is fed by. */
    private void otherOutputs(TreeBuilder.Menu menu) {
        var current = VFXOutline.sourceOf(input);
        if (current == null || !(current.getNodeModel() instanceof NodeModel node)) return;
        for (var output : node.getOutputsById().values()) {
            if (output != current && graph.graphModel.isCompatiblePort(input, output) && converts(output.getDataTypeHandle())) {
                menu.leaf(ValueText.source(output), () -> feed("photon.vfx.editor.source.computed", () -> output));
            }
        }
    }

    /** A number that is more than another. */
    private void comparisons(TreeBuilder.Menu menu, boolean spawns) {
        menu.branch("photon.vfx.editor.source.compare", branch -> {
            if (!spawns) {
                leaf(branch, "age", () -> isMore(overLife()));
                for (var attribute : VFXAttributes.all()) {
                    if (attribute.type() != GlslType.FLOAT) continue;
                    branch.leaf("vfx.attribute." + attribute.name(), () -> feed("photon.vfx.editor.source.compare", () -> isMore(read(attribute))));
                }
            }
            leaf(branch, "effect_time", () -> isMore(node(EffectTimeNode.class).getOutputsById().get("time")));
            for (var variable : graph.graphModel.getGraphVariableModels()) {
                if (variable == null || !NUMBERS.contains(variable.getDataTypeHandle())) continue;
                branch.leaf(Component.literal(variable.getName()), () -> feed("photon.vfx.editor.source.compare", () -> isMore(read(variable))));
            }
        });
    }

    private PortModel isMore(PortModel value) {
        var node = after(value, CompareNode.class);
        VFXGraph.setOption(node, "op", "greater");
        VFXGraph.setInput(node, "b", 0.5f);
        graph.connect((NodeModel) value.getNodeModel(), value.getUniqueName(), node, "a");
        return node.getOutputsById().get("out");
    }

    private PortModel read(VFXAttribute attribute) {
        var node = node(GetAttributeNode.class);
        VFXGraph.setOption(node, AttributeOption.ATTRIBUTE, attribute.name());
        return node.getOutputsById().get(GetAttributeNode.VALUE);
    }

    private PortModel read(VariableDeclarationModelBase variable) {
        return graph.graphModel.createVariableNode(variable, room(), null, null).getOutputPort();
    }

    /** Where there is place for one more node that feeds the input. */
    private Vector2f room() {
        var outline = VFXOutline.of(graph);
        return VFXArrangement.room(outline, outline.placeOf((AbstractNodeModel) input.getNodeModel()));
    }

    private void feed(String name, Supplier<PortModel> source) {
        view.edit(name, () -> {
            var output = source.get();
            if (output != null) new VFXEdits(graph).feed(input, output);
        });
    }

    private NodeModel node(Class<? extends Node> type) {
        var at = room();
        return graph.addNode(type, at.x, at.y);
    }

    private void leaf(TreeBuilder.Menu menu, String name, Supplier<PortModel> source) {
        var text = "photon.vfx.editor.source." + name;
        menu.leaf(text, () -> feed(text, source));
    }

    /** Whether no particle is asked for it, so that nothing can be computed. */
    private boolean isShared() {
        var node = VFXGraph.nodeOf(input.getNodeModel());
        var shared = node instanceof VFXContext context ? context.shared() : node instanceof VFXBlock block ? block.shared() : List.<String>of();
        return shared.contains(input.getUniqueName());
    }

    private boolean spawns() {
        var user = (AbstractNodeModel) input.getNodeModel();
        var place = VFXOutline.of(graph).placeOf(user);
        return VFXContext.of(place instanceof BlockNodeModel block ? block.getContextNodeModel() : place) instanceof SpawnContext;
    }

    private PortModel overLife() {
        return node(AgeNode.class).getOutputsById().get("share");
    }

    private PortModel overTime() {
        return node(RepeatNode.class).getOutputsById().get("share");
    }

    private NodeModel readAt(PortModel time, Class<? extends Node> type) {
        var node = after(time, type);
        graph.connect((NodeModel) time.getNodeModel(), time.getUniqueName(), node, "time");
        return node;
    }

    /** A node at the place of the one that has {@code output}, which moves to the left for it. */
    private NodeModel after(PortModel output, Class<? extends Node> type) {
        var from = (AbstractNodeModel) output.getNodeModel();
        var at = from.getPosition();
        var node = graph.addNode(type, at.x, at.y);
        from.setPosition(new Vector2f(at.x - VFXArrangement.NODE_WIDTH - VFXArrangement.NODE_GAP, at.y));
        return node;
    }

    /** Up to what was set so far. */
    private PortModel curve(PortModel time) {
        var node = readAt(time, SampleCurveNode.class);
        if (constant() instanceof Float most && most != 0) {
            var ramp = CurveValue.defaultValue();
            VFXGraph.setInput(node, "curve", new CurveValue(ramp.segments(), Math.min(most, 0), Math.max(most, 0)));
        }
        return node.getOutputsById().get("value");
    }

    /** A number for each of x, y, z and w, as they are set now. */
    private PortModel parts() {
        var node = node(VECTORS.get(type));
        var numbers = switch (constant()) {
            case Vector2f v -> new float[]{v.x, v.y};
            case Vector3f v -> new float[]{v.x, v.y, v.z};
            case Vector4f v -> new float[]{v.x, v.y, v.z, v.w};
            case null, default -> new float[0];
        };
        for (int i = 0; i < numbers.length; i++) VFXGraph.setInput(node, String.valueOf("xyzw".charAt(i)), numbers[i]);
        return node.getOutputsById().get("out");
    }

    private PortModel inAndOut() {
        var node = node(EnvelopeNode.class);
        VFXGraph.setOption(node, EnvelopeNode.BY, EnvelopeNode.EFFECT_TIME);
        VFXGraph.setOption(node, EnvelopeNode.UNTIL, EnvelopeNode.STOPPED);
        if (constant() instanceof Float most && most != 0) VFXGraph.setInput(node, EnvelopeNode.HIGHEST, most);
        return node.getOutputsById().get("value");
    }

    private PortModel rhythm(String shape) {
        var node = node(RhythmNode.class);
        VFXGraph.setOption(node, RhythmNode.SHAPE, shape);
        if (constant() instanceof Float most && most != 0) {
            VFXGraph.setInput(node, RhythmNode.LOWEST, most * 0.5f);
            VFXGraph.setInput(node, RhythmNode.HIGHEST, most);
        }
        return node.getOutputsById().get("value");
    }

    /** From the colour that was set so far to nothing. */
    private PortModel gradient(PortModel time) {
        var node = readAt(time, SampleGradientNode.class);
        int argb = switch (constant()) {
            case HDRColor color -> FastColor.ARGB32.colorFromFloat(share(color.getA()), share(color.getR()), share(color.getG()), share(color.getB()));
            case Integer color -> color;
            case null, default -> -1;
        };
        VFXGraph.setInput(node, "gradient", new GradientValue(new GradientColor(argb, argb & 0xFFFFFF), RenderTypeGraphTypes.BlendMode.BLEND));
        return node.getOutputsById().get("color");
    }

    private static float share(float value) {
        return Mth.clamp(value, 0, 1);
    }

    @Nullable
    private Object constant() {
        // not wired, a mesh output draws the model of its look
        if (input.getUniqueName().equals(MeshOutputContext.MESH) && VFXContext.of(input.getNodeModel()) instanceof MeshOutputContext output)
            return new MeshValue(output.look().source().getModel().getSource());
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
                branch.leaf("vfx.attribute." + attribute.name(), () -> feed("photon.vfx.editor.source.attribute", () -> read(attribute)));
            }
        });
    }

    private void parameters(TreeBuilder.Menu menu) {
        menu.branch("photon.vfx.editor.source.parameter", this::variables);
    }

    private void variables(TreeBuilder.Menu menu) {
        for (var variable : graph.graphModel.getGraphVariableModels()) {
            if (variable == null || !converts(variable.getDataTypeHandle())) continue;
            menu.leaf(Component.literal(variable.getName()), () -> feed("photon.vfx.editor.source.parameter", () -> read(variable)));
        }
        if (!VFXTypes.VARIABLES.contains(type)) return;
        menu.crossLine();
        menu.leaf("photon.vfx.editor.source.new_parameter", () -> view.edit("photon.vfx.editor.source.new_parameter", () -> {
            var initial = constant();
            var edits = new VFXEdits(graph);
            edits.release(input);
            view.showVariables(input);
            graph.expose(edits.freeVariableName(view.ownedName(input)), type, initial, (NodeModel) input.getNodeModel(), input.getUniqueName());
        }));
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
                    new GroupEdits(graph).ask(input, group, room())));
        });
    }

    private void computations(TreeBuilder.Menu menu) {
        var outputs = new LinkedHashSet<PortModel>();
        var current = VFXOutline.sourceOf(input);
        var fed = VFXOutline.fedBy((AbstractNodeModel) input.getNodeModel());
        for (var node : graph.graphModel.getNodeModels()) {
            if (!(node instanceof NodeModel model) || !VFXOutline.computes(model) || fed.contains(model) || VFXGraph.nodeOf(model) instanceof GroupInputNode) continue;
            // what is computed for one use has more to give than what that one takes
            if (model.getOutputsById().values().stream().noneMatch(PortModel::isConnected)) continue;
            for (var output : model.getOutputsById().values()) {
                if (output != current && graph.graphModel.isCompatiblePort(input, output) && converts(output.getDataTypeHandle())) outputs.add(output);
            }
        }
        if (outputs.isEmpty()) return;
        menu.branch("photon.vfx.editor.source.computed", branch -> {
            for (var output : outputs) {
                var user = ((NodeModel) output.getNodeModel()).getOutputsById().values().stream().filter(PortModel::isConnected).findFirst().orElseThrow().getConnectedPorts().getFirst();
                var use = Component.empty().append(ValueText.source(output)).append(Component.literal("  → " + ValueText.title(
                        view.outline().placeOf((AbstractNodeModel) user.getNodeModel())).getString()).withColor(EditorParts.FAINT));
                branch.leaf(use, () -> feed("photon.vfx.editor.source.computed", () -> output));
            }
        });
    }

    private void functions(TreeBuilder.Menu menu) {
        record Use(IResourcePath path, GraphResource<?> kind, VFXFunctionGraphResource.Output output, String name) {
        }
        var uses = new ArrayList<Use>();
        VFXFunctionGraphResource.all().forEach((path, kind) -> {
            var outputs = VFXFunctionGraphResource.outputsOf(path, kind);
            for (var output : outputs) {
                if (converts(output.type())) uses.add(new Use(path, kind, output, outputs.size() == 1 ? "" : " ▸ " + output.name()));
            }
        });
        if (uses.isEmpty()) return;
        menu.branch("photon.vfx.editor.source.function", branch -> {
            for (var use : uses) {
                var name = Component.translatable(VFXFunctionGraphResource.nameOf(use.path, use.kind)).append(use.name);
                branch.leaf(name, () -> feed("photon.vfx.editor.source.function", () -> {
                    var call = FunctionMenu.call(graph.graphModel, use.path, use.kind, room());
                    // what was set so far goes in where there is a place for it
                    var set = input.getEmbeddedValue();
                    if (set != null) call.getInputsById().values().stream().filter(port -> port.getDataTypeHandle().equals(type)).findFirst().ifPresent(port -> port.getEmbeddedValue().trySetValue(set.copy().getValue()));
                    return call.getOutputsById().get(use.output.port());
                }));
            }
        });
    }

    private void operators(float x, float y) {
        view.itemLibrary.showWithNodesFitPort(x, y, List.of(input), item -> {
            if (!(item instanceof NodeModelLibraryItem library)) return;
            var wanted = library.getData() instanceof NodeItemLibraryData data ? data.portToConnect() : null;
            feed("photon.vfx.editor.source.operator", () -> {
                var made = library.createNode(new GraphNodeCreationData(graph.graphModel, room(), SpawnFlags.DEFAULT, null));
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
