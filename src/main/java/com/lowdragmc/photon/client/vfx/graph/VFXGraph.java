package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.ShaderFunctionGraph;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderNode;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderStage;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.GraphLogger;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.GraphNodeRegistry;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.BlockNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.Node;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.variable.VariableKind;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.GraphNodeCreationData;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.SpawnFlags;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.constant.Constant;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.graph.CustomGraphModelImpl;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.CustomBlockNodeModelImpl;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ICustomNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.variable.VariableDeclarationModelBase;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.variable.VariableScope;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.vfx.compiler.Problem;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupInputNode;
import com.lowdragmc.photon.client.vfx.graph.operator.VFXOperator;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * A GPU effect: one or more particle systems, each a chain of {@link VFXContext contexts} joined top to bottom, whose
 * blocks run in order over every particle. What feeds a block is an ordinary shader graph, so nearly every value node
 * of one works here too.
 */
public class VFXGraph extends Graph {
    public static final GraphNodeRegistry NODE_REGISTRY = GraphNodeRegistry.create(Photon.id("vfx_graph"), VFXGraph.class);

    /** Shader nodes that only mean something for a mesh being drawn, by package. */
    private static final List<String> DRAWING_ONLY = List.of(
            "com.lowdragmc.kilagraph.rendertype.nodes.fog", "com.lowdragmc.kilagraph.rendertype.nodes.lighting",
            "com.lowdragmc.kilagraph.rendertype.nodes.scene.S", "com.lowdragmc.kilagraph.rendertype.nodes.scene.Globals",
            "com.lowdragmc.kilagraph.rendertype.nodes.math.derivative",
            "com.lowdragmc.kilagraph.rendertype.nodes.texture.LightMap",
            "com.lowdragmc.kilagraph.rendertype.nodes.texture.Overlay",
            "com.lowdragmc.kilagraph.rendertype.nodes.transform.",
            // its spaces are the drawn mesh's; ChangeSpaceNode has the ones a particle knows
            "com.lowdragmc.kilagraph.rendertype.nodes.math.vector.TransformNode");
    private static final Map<Class<?>, Boolean> RUNS_IN_KERNELS = new ConcurrentHashMap<>();

    public VFXGraph() {
        this(true);
    }

    /** @param initialize start with a small working system, rather than empty for a load to fill */
    public VFXGraph(boolean initialize) {
        if (initialize) buildDefault();
    }

    @Override
    protected CustomGraphModelImpl createGraphModel() {
        return new VFXGraphModel(this);
    }

    @Override
    public List<Class<? extends Node>> getSupportNodes() {
        var nodes = new ArrayList<Class<? extends Node>>(NODE_REGISTRY.getNodeClasses());
        nodes.addAll(maths());
        return nodes;
    }

    /** Those that only work something out, wherever they are. */
    static List<Class<? extends Node>> operators() {
        var nodes = new ArrayList<Class<? extends Node>>();
        for (var node : NODE_REGISTRY.getNodeClasses()) {
            if (VFXOperator.class.isAssignableFrom(node) && node != GroupInputNode.class) nodes.add(node);
        }
        nodes.addAll(maths());
        return nodes;
    }

    private static List<Class<? extends Node>> maths() {
        return ShaderFunctionGraph.NODE_REGISTRY.getNodeClasses().stream().filter(node -> RUNS_IN_KERNELS.computeIfAbsent(node, VFXGraph::runsInKernels)).toList();
    }

    private static boolean runsInKernels(Class<?> node) {
        if (BlockNode.class.isAssignableFrom(node) || !ShaderNode.class.isAssignableFrom(node)) return false;
        var name = node.getName();
        for (var prefix : DRAWING_ONLY) {
            if (name.startsWith(prefix)) return false;
        }
        // the mesh inputs sit right in the package, the plain vectors in one below it
        if (name.matches("com\\.lowdragmc\\.kilagraph\\.rendertype\\.nodes\\.input\\.(\\w+|fragment\\..*|vertex\\..*)")) return false;
        try {
            return ((ShaderNode) node.getDeclaredConstructor().newInstance()).stageAffinity().allows(ShaderStage.COMPUTE);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    @Override
    public List<TypeHandle> getSupportTypes() {
        return VFXTypes.ALL;
    }

    @Override
    public List<TypeHandle> getVariableSupportTypes() {
        return VFXTypes.VARIABLES;
    }

    /** It is part of no other graph. */
    @Override
    public Set<VariableKind> getSupportedSubgraphVariableKinds() {
        return Set.of();
    }

    @Override
    public List<TypeHandle> getLibrarySupportTypes() {
        return RenderTypeGraphTypes.CONSTANT_SUPPORT_TYPES;
    }

    @Override
    public boolean acceptsSubgraphGraph(Graph other) {
        return VFXFunctionGraph.isFunction(other);
    }

    /** What the driver refused of the kernels last built from it, which compiling alone cannot tell. */
    private List<Problem> buildProblems = List.of();

    /** Whether those are others than before. */
    public boolean setBuildProblems(List<Problem> problems) {
        boolean others = !problems.equals(buildProblems);
        buildProblems = problems;
        return others;
    }

    @Override
    public void onGraphChanged(GraphLogger logger) {
        super.onGraphChanged(logger);
        var compiled = VFXCompiler.compile(this);
        for (var error : compiled.errors()) {
            var node = graphModel.getModel(error.nodeUid());
            logger.error(node != null && error.reason() != null ? error.reason() : Component.literal(error.message()), node);
        }
        for (var problem : buildProblems) {
            logger.error(problem.text(), problem.node() == null ? null : graphModel.getModel(problem.node()));
        }
        for (var error : VFXCompiler.checkUnusedGroups(this)) logger.error(error.reason() != null ? error.reason() : Component.literal(error.message()), graphModel.getModel(error.nodeUid()));
        if (compiled.systems().isEmpty() && VFXGroups.in(null, this).isEmpty()) {
            boolean empty = graphModel.getNodeModels().stream().noneMatch(node -> VFXContext.of(node) instanceof InitializeContext);
            logger.warning(Component.translatable(empty ? "vfx.warn.empty" : "vfx.warn.no_system"));
        }
        for (var node : graphModel.getNodeModels()) {
            var context = VFXContext.of(node);
            var port = node instanceof NodeModel model ? model.getInputsById().get(VFXContext.FLOW_IN) : null;
            if (context != null && port != null && !port.isConnected() && !(context instanceof InitializeContext start && start.isGrid())) {
                logger.warning(Component.translatable("vfx.warn.not_reached", context.getDisplayName()), node);
            }
        }
        EmitterAdvice.give(this, logger);
    }

    /** Call {@link #arrange()} once everything is there. */
    public VFXSystemBuilder system() {
        return new VFXSystemBuilder(this);
    }

    public VFXSystemBuilder.Node node(Class<? extends Node> type) {
        return VFXSystemBuilder.node(addNode(type, 0, 0));
    }

    public <T extends VFXContext> ContextNodeModel addContext(Class<T> type, float x, float y) {
        return (ContextNodeModel) addNode(type, x, y);
    }

    public NodeModel addNode(Class<? extends Node> type, float x, float y) {
        var data = new GraphNodeCreationData(graphModel, new Vector2f(x, y), SpawnFlags.DEFAULT, null);
        return (NodeModel) CustomGraphModelImpl.createNodeFromData(data, type);
    }

    public NodeModel addBlock(ContextNodeModel context, Class<? extends BlockNode> type) {
        var block = new CustomBlockNodeModelImpl();
        block.setGraphModel(graphModel);
        try {
            block.initCustomNode(type.getDeclaredConstructor().newInstance());
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException("Block " + type.getName() + " has no public default constructor", e);
        }
        context.insertBlock(block, context.getBlockCount());
        block.defineNode();
        if (nodeOf(block) instanceof VFXBlock own) own.added(context);
        return block;
    }

    /** The graph {@code model} is in. */
    @Nullable
    public static VFXGraph of(AbstractNodeModel model) {
        return model.getGraphModel() instanceof CustomGraphModelImpl owner && owner.getGraph() instanceof VFXGraph graph ? graph : null;
    }

    @Nullable
    public static Node nodeOf(@Nullable AbstractNodeModel model) {
        return model instanceof ICustomNodeModel custom ? custom.getNode() : null;
    }

    /** @throws IllegalArgumentException for a value of another type, which could not be saved */
    public static void setOption(NodeModel node, String id, Object value) {
        for (var option : node.getNodeOptions()) {
            if (!option.id.equals(id)) continue;
            var constant = node.getInputConstantsById().get(option.portModel.getUniqueName());
            if (constant == null) break;
            constant.setValue(fitting(value, constant.getValue(), "'" + id + "' on " + node));
            node.defineNode();
            return;
        }
        throw new IllegalArgumentException("No option '" + id + "' on " + node);
    }

    /** @throws IllegalArgumentException for a value of another type, which could not be saved */
    public static void setInput(NodeModel node, String port, Object value) {
        var model = node.getInputsById().get(port);
        var constant = model == null ? null : model.getEmbeddedValue();
        if (constant == null) throw new IllegalArgumentException("No input '" + port + "' on " + node);
        constant.setValue(fitting(value, constant.getValue(), "'" + port + "' on " + node));
    }

    /** As something of the type of {@code usual}. */
    private static Object fitting(Object value, @Nullable Object usual, String where) {
        if (value instanceof Vector4f plain && usual instanceof HDRColor) return new HDRColor(plain, 1);
        if (value instanceof Integer whole && usual instanceof Float) return whole.floatValue();
        if (value instanceof Float number && usual instanceof Integer && number == number.intValue()) return number.intValue();
        if (usual == null || usual.getClass().isInstance(value)) return value;
        throw new IllegalArgumentException(where + " takes a " + usual.getClass().getSimpleName() + ", not " + value);
    }

    /** Gives a constant that holds a number, whole or not, another one. */
    public static void setNumber(Constant constant, float number) {
        if (constant.getValue() instanceof Integer) constant.setValue(Math.round(number));
        else constant.setValue(number);
    }

    public void connect(NodeModel from, String output, NodeModel to, String input) {
        graphModel.createWire(port(to, to.getInputsById(), input), port(from, from.getOutputsById(), output));
    }

    private static PortModel port(NodeModel node, Map<String, PortModel> ports, String name) {
        var port = ports.get(name);
        if (port == null) throw new IllegalArgumentException("No '" + name + "' on " + node + ", only " + ports.keySet());
        return port;
    }

    /** @return the name it has, another one when that was taken */
    public String expose(String name, TypeHandle type, Object initial, NodeModel to, String input) {
        var declaration = (VariableDeclarationModelBase) graphModel.createVariable(name, type,
                fitting(initial, type.getDefaultValue(), "The variable '" + name + "'"), VariableKind.LOCAL);
        declaration.setScope(VariableScope.EXPOSED);
        read(declaration, to, input);
        return declaration.getName();
    }

    /** One that was {@link #expose exposed} before. */
    public void read(String variable, NodeModel to, String input) {
        read(graphModel.getGraphVariableModels().stream().filter(each -> each.getName().equals(variable)).findFirst().orElseThrow(), to, input);
    }

    private void read(VariableDeclarationModelBase declaration, NodeModel to, String input) {
        graphModel.createWire(port(to, to.getInputsById(), input),
                graphModel.createVariableNode(declaration, new Vector2f(), null, null).getOutputPort());
    }

    public void flow(ContextNodeModel from, ContextNodeModel to) {
        connect(from, VFXContext.FLOW_OUT, to, VFXContext.FLOW_IN);
    }

    public void arrange() {
        VFXArrangement.apply(this);
    }

    private void buildDefault() {
        var fountain = system();
        fountain.spawn(SpawnRateBlock.class).input("rate", 80f);
        fountain.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-1, 3.4f, -1), new Vector3f(1, 5, 1));
        fountain.start(SetAttributeBlock.Lifetime.class).onTheWay(1.2f, 1.8f);
        fountain.start(SetAttributeBlock.Size.class).onTheWay(0.1f, 0.26f);
        fountain.update(GravityBlock.class).input("force", PresetBuilder.down(5));
        var output = fountain.output(QuadOutputContext.class).material(MaterialLibrary.get("light:orb"), BlendMode.Preset.ALPHA);
        PresetBuilder.fade(output, 0xFFFFF0C0, 0xFFFFA040, 0xFFFF4878, 0x006038FF);
        arrange();
    }

    /** In the graph's order: a host keeps a material for each. */
    public List<OutputContext> outputs() {
        var outputs = new ArrayList<OutputContext>();
        for (var node : graphModel.getNodeModels()) {
            if (VFXContext.of(node) instanceof OutputContext output) outputs.add(output);
        }
        return outputs;
    }
}
