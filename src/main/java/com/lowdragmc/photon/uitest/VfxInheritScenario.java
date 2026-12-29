package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.IVariableNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.Node;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.port.PortType;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.constant.TypeConstant;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VortexBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupBlock;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.group.GroupInputNode;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import com.lowdragmc.photon.client.vfx.graph.inherit.EmitterLink;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance.Parent;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxEditing.equal;

/** Emitters that follow one of the library, except where they were changed themselves. */
@LDLRegisterClient(name = "vfx_inherit", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxInheritScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "vfx").requiresWorld(true).scenarioTimeoutMs(300_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("all there are in the library", VfxInheritScenario::presets)
                .step("values", VfxInheritScenario::values)
                .step("settings that bring others", VfxInheritScenario::options)
                .step("modules", VfxInheritScenario::modules)
                .step("the order of modules", VfxInheritScenario::order)
                .step("sections", VfxInheritScenario::sections)
                .step("computations", VfxInheritScenario::computations)
                .step("module groups", VfxInheritScenario::groups)
                .step("variables", VfxInheritScenario::variables)
                .step("one after the other", VfxInheritScenario::chain)
                .step("in a circle", VfxInheritScenario::circle)
                .step("missing and made anew", VfxInheritScenario::remade)
                .step("back to the parent", VfxInheritScenario::reverting)
                .step("another parent, or none", VfxInheritScenario::reparenting)
                .step("copies", VfxInheritScenario::copies);
        int first = (int) VfxFuzzScenario.number("PHOTON_TEST_SEED", 1), last = first + (int) VfxFuzzScenario.number("PHOTON_TEST_GRAPHS", 200);
        s.step("start", ctx -> ctx.put("seed", first));
        s.timeoutMs(240_000).waitUntil("changed at random on both sides", ctx -> {
            long until = System.nanoTime() + 200_000_000;
            int seed = ctx.get("seed");
            for (; seed < last && System.nanoTime() < until; seed++) {
                try {
                    random(new Random(seed));
                } catch (RuntimeException e) {
                    ctx.check("seed " + seed, false, "as it should be", e + " at " + e.getStackTrace()[0] + " < " + e.getStackTrace()[1]);
                }
            }
            ctx.put("seed", seed);
            return seed >= last;
        });
        s.teardown("no graphs", ctx -> VfxTest.clean());
    }

    // ---- making them -------------------------------------------------------------------------

    /** A burst of one that rises, falls and is drawn. */
    private static IResourcePath parent() {
        return VfxTest.graph("parent", graph -> {
            var system = new VfxGraphs(graph).capacity(16).burst(1).start(SetAttributeBlock.Size.class, 2f).start(SetAttributeBlock.Lifetime.class, 100f);
            VFXGraph.setOption(system.initialize, InitializeContext.NAME, "smoke");
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -2, 0));
            VFXGraph.setInput(system.each(DragBlock.class), "drag", 0.5f);
        });
    }

    private static VFXGraph read(IResourcePath path) {
        return VFXGraphResource.INSTANCE.deserializeGraphResource(VFXGraphResource.INSTANCE.getResourceInstance().getResource(path), null);
    }

    /** Saves {@code name} again with something changed, the way its editor does. */
    private static void change(String name, Consumer<VFXGraph> change) {
        var graph = read(VfxTest.path(name));
        change.accept(graph);
        VfxTest.save(name, graph);
    }

    private static Parent first(IResourcePath path) {
        return Inheritance.parentsIn(path).getFirst();
    }

    private static Emitter only(VFXGraph graph) {
        return VFXOutline.of(graph).emitters().getFirst();
    }

    private static VFXGraph child(IResourcePath parent) {
        var graph = new VFXGraph(false);
        new Inheritance(graph).inherit(first(parent), new Vector2f());
        return graph;
    }

    private static NodeModel module(VFXGraph graph, Class<? extends VFXBlock> type) {
        return only(graph).sections().stream().flatMap(section -> section.getBlocks().stream()).filter(block -> type.isInstance(VFXGraph.nodeOf(block))).findFirst().orElseThrow();
    }

    private static List<String> modules(ContextNodeModel section) {
        return section.getBlocks().stream().map(block -> VFXGraph.nodeOf(block).getClass().getSimpleName()).toList();
    }

    private static ContextNodeModel update(VFXGraph graph) {
        return only(graph).updates().getFirst();
    }

    private static Object value(NodeModel node, String input) {
        return node.getInputsById().get(input).getEmbeddedValue().getValue();
    }

    private static int own(VFXGraph graph) {
        return new Inheritance(graph).differences(only(graph)).count();
    }

    private static boolean sync(VFXGraph graph) {
        return new Inheritance(graph).sync();
    }

    // ---- seeing them -------------------------------------------------------------------------

    /** Everything about an emitter that its parent decides. */
    private static List<String> described(ContextNodeModel initialize) {
        var described = new ArrayList<String>();
        var emitter = VFXOutline.alone(initialize);
        var sections = new ArrayList<>(List.of(emitter.initialize()));
        sections.addAll(emitter.updates());
        sections.addAll(emitter.outputs());
        sections.addAll(emitter.sources());
        for (var section : sections) {
            described.add(described(section, 0));
            for (var block : section.getBlocks()) described.add("  " + described(block, 0));
        }
        return described;
    }

    private static String described(AbstractNodeModel node, int depth) {
        if (depth > 12) return "...";
        var custom = VFXGraph.nodeOf(node);
        boolean initialize = custom instanceof InitializeContext;
        var text = new StringBuilder((custom == null ? node : custom).getClass().getSimpleName());
        if (node instanceof IVariableNode variable) text.append(' ').append(variable.getVariable().getName());
        if (!initialize && node.getState() == ModelState.DISABLED) text.append(" off");
        if (!(node instanceof NodeModel model)) return text.toString();
        var settings = new TreeMap<String, String>();
        for (var option : model.getNodeOptions()) {
            if (initialize && (option.id.equals(InitializeContext.NAME) || option.id.equals(InitializeContext.PARENT))) continue;
            settings.put(option.id, custom instanceof GroupBlock use ? use.ref().name() : String.valueOf(
                    TypeConstant.serializeConstant(option.portModel.getEmbeddedValue(), Platform.getFrozenRegistry()).get("value")));
        }
        for (var input : model.getInputsById().values()) {
            if (!VFXOutline.isValue(input) || PortType.MISSING_PORT.equals(input.getPortType())) continue;
            var source = VFXOutline.sourceOf(input);
            settings.put(input.getUniqueName(), source != null ? source.getUniqueName() + " of " + described((AbstractNodeModel) source.getNodeModel(), depth + 1)
                    : input.getEmbeddedValue() == null ? "" : String.valueOf(TypeConstant.serializeConstant(input.getEmbeddedValue(), Platform.getFrozenRegistry()).get("value")));
        }
        return text.append(settings).toString();
    }

    private static void same(TestContext ctx, String what, ContextNodeModel parent, ContextNodeModel child) {
        equal(ctx, what, String.join("\n", described(parent)), String.join("\n", described(child)));
    }

    // ---- what it does ------------------------------------------------------------------------

    private static void presets(TestContext ctx) {
        int count = 0;
        for (var entry : Inheritance.library(null).entrySet()) {
            for (var parent : entry.getValue()) {
                var name = entry.getKey().getResourceName() + " " + parent.name();
                var graph = new VFXGraph(false);
                var initialize = new Inheritance(graph).inherit(parent, new Vector2f());
                same(ctx, name, parent.initialize(), initialize);
                equal(ctx, name + " has nothing of its own", 0, own(graph));
                ctx.check(name + " is not behind", !sync(graph));
                var saved = new VFXGraph(false);
                saved.graphModel.deserializeNBT(Platform.getFrozenRegistry(), graph.graphModel.serializeNBT(Platform.getFrozenRegistry()));
                equal(ctx, name + " neither has it when it was saved", 0, own(saved));
                ctx.check(name + " is not behind then", !sync(saved));
                count++;
            }
        }
        ctx.check("there were some", count > 15, "> 15", count);
    }

    private static void values(TestContext ctx) {
        var path = parent();
        var graph = child(path);
        equal(ctx, "its name", "smoke", only(graph).name());
        VFXGraph.setInput(module(graph, DragBlock.class), "drag", 3f);
        equal(ctx, "one thing of its own", 1, own(graph));
        ctx.check("which is known", new Inheritance(graph).differences(only(graph)).isChanged(module(graph, DragBlock.class), Inheritance.input("drag")));
        change("parent", parent -> {
            VFXGraph.setInput(module(parent, GravityBlock.class), "force", new Vector3f(0, -7, 0));
            VFXGraph.setInput(module(parent, DragBlock.class), "drag", 0.25f);
            VFXGraph.setOption(only(parent).initialize(), InitializeContext.CAPACITY, 99);
            VFXGraph.setOption(only(parent).initialize(), InitializeContext.NAME, "fog");
            module(parent, SetAttributeBlock.Size.class).setState(ModelState.DISABLED);
        });
        ctx.check("behind", sync(graph));
        equal(ctx, "what changed there", new Vector3f(0, -7, 0), value(module(graph, GravityBlock.class), "force"));
        equal(ctx, "a setting", 99, ((InitializeContext) VFXContext.of(only(graph).initialize())).capacity());
        equal(ctx, "switched off", ModelState.DISABLED, module(graph, SetAttributeBlock.Size.class).getState());
        equal(ctx, "what it changed itself", 3f, value(module(graph, DragBlock.class), "drag"));
        equal(ctx, "it keeps its name", "smoke", only(graph).name());
        equal(ctx, "and knows the new one of the parent", "fog", Inheritance.linkOf(only(graph).initialize()).name());
        ctx.check("only once", !sync(graph));
        VFXGraph.setInput(module(graph, DragBlock.class), "drag", 0.25f);
        equal(ctx, "set to the same again it has nothing of its own", 0, own(graph));
    }

    private static void options(TestContext ctx) {
        parent();
        var path = VfxTest.path("parent");
        Consumer<VFXGraph> between = parent -> {
            var size = module(parent, SetAttributeBlock.Size.class);
            VFXGraph.setOption(size, SetAttributeBlock.RANDOM, SetAttributeBlock.PER_COMPONENT);
            VFXGraph.setInput(size, "a", 5f);
            VFXGraph.setInput(size, "b", 6f);
        };
        var follows = child(path);
        var differs = child(path);
        VFXGraph.setOption(module(differs, SetAttributeBlock.Size.class), SetAttributeBlock.RANDOM, SetAttributeBlock.PER_COMPONENT);
        VFXGraph.setInput(module(differs, SetAttributeBlock.Size.class), "a", 1f);
        change("parent", between);
        sync(follows);
        same(ctx, "the inputs it brings", first(path).initialize(), only(follows).initialize());
        sync(differs);
        equal(ctx, "one that was set stays", 1f, value(module(differs, SetAttributeBlock.Size.class), "a"));
        equal(ctx, "one that was not does not", 6f, value(module(differs, SetAttributeBlock.Size.class), "b"));
        equal(ctx, "one thing of its own", 1, own(differs));

        VFXGraph.setOption(module(follows, SetAttributeBlock.Size.class), SetAttributeBlock.RANDOM, SetAttributeBlock.OFF);
        equal(ctx, "without its inputs it is one", 1, own(follows));
        change("parent", parent -> VFXGraph.setInput(module(parent, SetAttributeBlock.Size.class), "a", 8f));
        sync(follows);
        equal(ctx, "still", 1, own(follows));
        new Inheritance(follows).revert(only(follows), module(follows, SetAttributeBlock.Size.class), Inheritance.option(SetAttributeBlock.RANDOM));
        same(ctx, "taken back they come along", first(path).initialize(), only(follows).initialize());
    }

    private static void modules(TestContext ctx) {
        var path = parent();
        var graph = child(path);
        var update = update(graph);
        var edits = new VFXEdits(graph);
        edits.add(update, VortexBlock.class, 1);
        change("parent", parent -> new VFXEdits(parent).add(update(parent), TurbulenceBlock.class, 1));
        sync(graph);
        equal(ctx, "each where it was put", List.of("GravityBlock", "VortexBlock", "TurbulenceBlock", "DragBlock"), modules(update));
        equal(ctx, "its own is known", Set.of(module(graph, VortexBlock.class)), new Inheritance(graph).differences(only(graph)).added());

        edits.remove(List.of(module(graph, DragBlock.class)));
        change("parent", parent -> VFXGraph.setInput(module(parent, DragBlock.class), "drag", 9f));
        sync(graph);
        equal(ctx, "taken out it stays out", List.of("GravityBlock", "VortexBlock", "TurbulenceBlock"), modules(update));
        var removed = new Inheritance(graph).differences(only(graph)).removed();
        equal(ctx, "and is known", List.of("DragBlock"), removed.stream().map(EmitterLink.Part::kind).toList());
        new Inheritance(graph).restore(only(graph), removed.getFirst());
        equal(ctx, "brought back", List.of("GravityBlock", "VortexBlock", "TurbulenceBlock", "DragBlock"), modules(update));
        equal(ctx, "as it is there now", 9f, value(module(graph, DragBlock.class), "drag"));

        VFXGraph.setInput(module(graph, DragBlock.class), "drag", 1f);
        change("parent", parent -> new VFXEdits(parent).remove(List.of(module(parent, DragBlock.class), module(parent, TurbulenceBlock.class))));
        sync(graph);
        equal(ctx, "what the parent has no more goes, unless it was changed", List.of("GravityBlock", "VortexBlock", "DragBlock"), modules(update));
        equal(ctx, "that is its own now", 2, new Inheritance(graph).differences(only(graph)).added().size());
        change("parent", parent -> new VFXEdits(parent).move((BlockNodeModel) module(parent, SetAttributeBlock.Size.class), update(parent), 0));
        sync(graph);
        equal(ctx, "moved to another section", List.of("Size", "GravityBlock", "VortexBlock", "DragBlock"), modules(update));
        equal(ctx, "from the one it was in", List.of("Lifetime"), modules(only(graph).initialize()));
        equal(ctx, "no errors", List.of(), VFXCompiler.compile(graph).errors());
    }

    private static void order(TestContext ctx) {
        var path = parent();
        change("parent", parent -> new VFXEdits(parent).add(update(parent), TurbulenceBlock.class, -1));
        var follows = child(path);
        var differs = child(path);
        update(differs).moveBlock(2, 0);
        equal(ctx, "the order is one thing", 1, own(differs));
        change("parent", parent -> {
            update(parent).moveBlock(0, 1);
            new VFXEdits(parent).add(update(parent), VortexBlock.class, 2);
        });
        sync(follows);
        sync(differs);
        equal(ctx, "that of the parent", List.of("DragBlock", "GravityBlock", "VortexBlock", "TurbulenceBlock"), modules(update(follows)));
        equal(ctx, "its own, with what is new behind what it follows", List.of("TurbulenceBlock", "GravityBlock", "VortexBlock", "DragBlock"), modules(update(differs)));
        equal(ctx, "still one thing", 1, own(differs));
        new Inheritance(differs).revert(only(differs), update(differs), null);
        equal(ctx, "taken back", modules(update(follows)), modules(update(differs)));
        equal(ctx, "nothing is left", 0, own(differs));
    }

    private static void sections(TestContext ctx) {
        var path = parent();
        var graph = child(path);
        Consumer<VFXGraph> stage = parent -> {
            var emitter = only(parent);
            var stages = new VFXEdits(parent);
            VFXGraph.setOption(stages.add(emitter, SimulationStageContext.class), SimulationStageContext.ITERATIONS, 2);
            VFXGraph.setOption(stages.add(only(parent), SimulationStageContext.class), SimulationStageContext.ITERATIONS, 3);
            VFXGraph.setInput(stages.add(only(parent).updates().getLast(), GravityBlock.class, -1), "force", new Vector3f(1, 0, 0));
            stages.add(only(parent), MeshOutputContext.class);
        };
        change("parent", stage);
        sync(graph);
        same(ctx, "new ones with what is in them", first(path).initialize(), only(graph).initialize());
        change("parent", parent -> new VFXEdits(parent).move(only(parent), only(parent).updates().getLast(), -1));
        sync(graph);
        same(ctx, "in their order", first(path).initialize(), only(graph).initialize());

        var edits = new VFXEdits(graph);
        edits.remove(only(graph), only(graph).outputs().getFirst());
        edits.add(only(graph), QuadOutputContext.class);
        edits.move(only(graph), only(graph).updates().getLast(), -1);
        equal(ctx, "one out, one in and the order", 3, own(graph));
        change("parent", parent -> {
            new VFXEdits(parent).remove(only(parent), only(parent).updates().getLast());
            VFXGraph.setOption(only(parent).updates().getLast(), SimulationStageContext.ITERATIONS, 7);
        });
        sync(graph);
        equal(ctx, "a stage less", 2, only(graph).updates().size());
        equal(ctx, "the other as it is there", 7, ((SimulationStageContext) VFXContext.of(only(graph).updates().getLast())).iterations());
        equal(ctx, "with the outputs it chose", List.of("MeshOutputContext", "QuadOutputContext"),
                only(graph).outputs().stream().map(output -> VFXContext.of(output).getClass().getSimpleName()).toList());

        VFXGraph.setInput(edits.add(only(graph).updates().getLast(), DragBlock.class, -1), "drag", 1f);
        change("parent", parent -> new VFXEdits(parent).remove(only(parent), only(parent).updates().getLast()));
        sync(graph);
        equal(ctx, "one with a module of its own stays", 2, only(graph).updates().size());
        new Inheritance(graph).revertAll(only(graph));
        same(ctx, "all taken back", first(path).initialize(), only(graph).initialize());
        equal(ctx, "nothing is left", 0, own(graph));
    }

    private static void computations(TestContext ctx) {
        var path = parent();
        change("parent", parent -> {
            var random = parent.addNode(RandomNode.class, 0, 0);
            var twice = parent.addNode(MultiplyNode.class, 0, 0);
            parent.connect(random, "value", twice, "a");
            VFXGraph.setInput(twice, "b", 2f);
            var size = module(parent, SetAttributeBlock.Size.class);
            var lifetime = module(parent, SetAttributeBlock.Lifetime.class);
            parent.connect(twice, "out", size, "value");
            parent.connect(random, "value", lifetime, "value");
        });
        var graph = child(path);
        same(ctx, "what feeds them", first(path).initialize(), only(graph).initialize());
        long nodes = count(graph, Node.class);
        equal(ctx, "one number for both", 1, count(graph, RandomNode.class));
        change("parent", parent -> VFXGraph.setInput(source(module(parent, SetAttributeBlock.Size.class), "value"), "b", 3f));
        sync(graph);
        same(ctx, "a change in one", first(path).initialize(), only(graph).initialize());
        equal(ctx, "still one number", 1, count(graph, RandomNode.class));
        equal(ctx, "nothing is left over", nodes, count(graph, Node.class));
        change("parent", parent -> VFXGraph.setInput(source(module(parent, SetAttributeBlock.Lifetime.class), "value"), "max", 9f));
        sync(graph);
        same(ctx, "a change in both", first(path).initialize(), only(graph).initialize());
        equal(ctx, "one number again", 1, count(graph, RandomNode.class));

        VFXGraph.setInput(source(module(graph, SetAttributeBlock.Size.class), "value"), "b", 4f);
        equal(ctx, "changed here it is one thing", 1, own(graph));
        change("parent", parent -> new VFXEdits(parent).release(module(parent, SetAttributeBlock.Lifetime.class).getInputsById().get("value")));
        sync(graph);
        ctx.check("the one is a plain value", source(module(graph, SetAttributeBlock.Lifetime.class), "value") == null);
        equal(ctx, "the other stays", 4f, value(source(module(graph, SetAttributeBlock.Size.class), "value"), "b"));
        new Inheritance(graph).revert(only(graph), module(graph, SetAttributeBlock.Size.class), Inheritance.input("value"));
        same(ctx, "taken back", first(path).initialize(), only(graph).initialize());
        equal(ctx, "nothing is left over then", nodes, count(graph, Node.class));
    }

    private static NodeModel source(NodeModel node, String input) {
        var source = VFXOutline.sourceOf(node.getInputsById().get(input));
        return source == null ? null : (NodeModel) source.getNodeModel();
    }

    private static long count(VFXGraph graph, Class<?> type) {
        return graph.graphModel.getNodeModels().stream().filter(node -> type.isInstance(VFXGraph.nodeOf(node))).count();
    }

    private static void groups(TestContext ctx) {
        var path = parent();
        change("parent", parent -> {
            var group = new GroupEdits(parent).create("pull", new Vector2f());
            var input = parent.addNode(GroupInputNode.class, 0, 0);
            VFXGraph.setOption(input, GroupInputNode.NAME, "much");
            VFXGraph.setInput(input, GroupInputNode.DEFAULT, 0.5f);
            parent.connect(input, GroupInputNode.VALUE, parent.addBlock(group.model(), DragBlock.class), "drag");
            VFXGraph.setInput(new GroupEdits(parent).use(group, update(parent), -1), "much", 2f);
        });
        var graph = child(path);
        equal(ctx, "that of the parent", path, ((GroupBlock) VFXGraph.nodeOf(module(graph, GroupBlock.class))).ref().vfxGraph());
        equal(ctx, "with its value", 2f, value(module(graph, GroupBlock.class), "much"));
        equal(ctx, "nothing of its own", 0, own(graph));
        equal(ctx, "no errors", List.of(), VFXCompiler.compile(graph).errors());
        change("parent", parent -> {
            var input = VFXGroups.in(null, parent).getFirst().inputs().get("much");
            VFXGraph.setOption(input, GroupInputNode.NAME, "amount");
            new GroupEdits(parent).sync();
            VFXGraph.setInput(module(parent, GroupBlock.class), "amount", 3f);
        });
        new GroupEdits(graph).sync();
        sync(graph);
        new GroupEdits(graph).sync();
        equal(ctx, "under a new name", 3f, value(module(graph, GroupBlock.class), "amount"));
        equal(ctx, "nothing of its own then", 0, own(graph));
        new GroupEdits(graph).bring((BlockNodeModel) module(graph, GroupBlock.class), new Vector2f());
        equal(ctx, "a group of its own is something", 1, own(graph));
    }

    private static void variables(TestContext ctx) {
        var path = parent();
        change("parent", parent -> parent.expose("wind", TypeHandles.FLOAT, 0.5f, module(parent, DragBlock.class), "drag"));
        var graph = child(path);
        equal(ctx, "it has them as well", List.of("wind"), graph.graphModel.getGraphVariableModels().stream().map(variable -> variable.getName()).toList());
        new Inheritance(graph).inherit(first(path), new Vector2f());
        equal(ctx, "once", 1, graph.graphModel.getGraphVariableModels().size());
        equal(ctx, "nothing of its own", 0, own(graph));
        ctx.check("it is used", VFXPrograms.build(graph).program().compiled().uses("wind"));
    }

    // ---- where they are ----------------------------------------------------------------------

    private static double size(IResourcePath path) {
        var entry = VFXPrograms.get(path);
        if (!entry.program().problems().isEmpty()) return Double.NaN;
        try (var instance = new VFXInstance(entry.program())) {
            instance.reset(1);
            instance.advance(0.05, new VFXPose(new Matrix4f(), new Vector3d()), true);
            VFXScheduler.flush();
            return VfxSim.particles(instance, 0).getFirst().get("size");
        }
    }

    private static void resize(String name, float size) {
        change(name, graph -> VFXGraph.setInput(module(graph, SetAttributeBlock.Size.class), "value", size));
    }

    private static void chain(TestContext ctx) {
        var path = parent();
        var middle = VfxTest.graph("middle", graph -> new Inheritance(graph).inherit(first(path), new Vector2f()));
        var last = VfxTest.graph("last", graph -> new Inheritance(graph).inherit(first(middle), new Vector2f()));
        equal(ctx, "size", 2, size(last));
        var entry = VFXPrograms.get(last);
        ctx.check("built once", VFXPrograms.get(last) == entry);
        resize("parent", 5);
        ctx.check("built anew once the first of them is saved", VFXPrograms.get(last) != entry);
        equal(ctx, "without being saved", 5, size(last));
        resize("middle", 6);
        resize("parent", 7);
        equal(ctx, "the nearest one decides", 6, size(last));
        equal(ctx, "nothing is offered that follows it", List.of(path), offered(middle, path, middle, last));
        equal(ctx, "which all follow the first", List.of(), offered(path, path, middle, last));
    }

    private static List<IResourcePath> offered(IResourcePath here, IResourcePath... of) {
        var library = Inheritance.library(here);
        return Stream.of(of).filter(library::containsKey).toList();
    }

    private static void circle(TestContext ctx) {
        var path = parent();
        var other = VfxTest.graph("middle", graph -> new Inheritance(graph).inherit(first(path), new Vector2f()));
        change("parent", graph -> new Inheritance(graph).followCopy(only(graph), first(other)));
        VFXLibrary.clear();
        equal(ctx, "one", 2, size(path));
        equal(ctx, "the other", 2, size(other));
        var entry = VFXPrograms.get(path);
        ctx.check("built once", VFXPrograms.get(other) != null && VFXPrograms.get(path) == entry);
        var itself = VfxTest.graph("last", graph -> new Inheritance(graph).inherit(first(path), new Vector2f()));
        change("last", graph -> new Inheritance(graph).followCopy(only(graph), first(itself)));
        equal(ctx, "itself", 2, size(itself));
    }

    private static void remade(TestContext ctx) {
        var path = parent();
        var child = VfxTest.graph("middle", graph -> {
            new Inheritance(graph).inherit(first(path), new Vector2f());
            VFXGraph.setInput(module(graph, DragBlock.class), "drag", 3f);
        });
        VfxTest.remove("parent");
        equal(ctx, "without the parent it plays", 2, size(child));
        var graph = read(child);
        ctx.check("which is known", Inheritance.parentOf(Inheritance.linkOf(only(graph).initialize())) == null);
        equal(ctx, "as is what is its own", 1, own(graph));
        ctx.check("nothing happens", !sync(graph));
        new Inheritance(graph).revertAll(only(graph));
        equal(ctx, "that stays then", 1, own(graph));

        parent();
        resize("parent", 4);
        ctx.check("under new ids it is found by its name", sync(graph));
        equal(ctx, "what changed", 4f, value(module(graph, SetAttributeBlock.Size.class), "value"));
        equal(ctx, "what is its own", 3f, value(module(graph, DragBlock.class), "drag"));
        equal(ctx, "nothing twice", List.of("GravityBlock", "DragBlock"), modules(update(graph)));
        equal(ctx, "still one thing", 1, own(graph));
        equal(ctx, "it plays", 4, size(child));
    }

    private static void reverting(TestContext ctx) {
        var path = parent();
        var graph = child(path);
        var gravity = module(graph, GravityBlock.class);
        VFXGraph.setInput(gravity, "force", new Vector3f(1, 1, 1));
        gravity.setState(ModelState.DISABLED);
        VFXGraph.setInput(module(graph, DragBlock.class), "drag", 3f);
        var inheritance = new Inheritance(graph);
        equal(ctx, "three things", 3, own(graph));
        inheritance.revert(only(graph), gravity, Inheritance.input("force"));
        equal(ctx, "a value", new Vector3f(0, -2, 0), value(gravity, "force"));
        equal(ctx, "only that", 2, own(graph));
        VFXGraph.setInput(gravity, "force", new Vector3f(1, 1, 1));
        inheritance.revert(only(graph), gravity, null);
        equal(ctx, "a module", ModelState.ENABLED, gravity.getState());
        equal(ctx, "only one is left", 1, own(graph));
        new VFXEdits(graph).add(update(graph), VortexBlock.class, 0);
        new VFXEdits(graph).remove(List.of(gravity));
        new VFXEdits(graph).add(only(graph), MeshOutputContext.class);
        inheritance.revertAll(only(graph));
        same(ctx, "everything", first(path).initialize(), only(graph).initialize());
        equal(ctx, "nothing is left", 0, own(graph));
        ctx.check("the parent is as it was", first(path).initialize().getBlockCount() == 2);
    }

    private static void reparenting(TestContext ctx) {
        var path = parent();
        var graph = child(path);
        VFXGraph.setInput(module(graph, DragBlock.class), "drag", 3f);
        var other = VfxTest.graph("other", with -> {
            var system = new VfxGraphs(with).capacity(8).burst(1).start(SetAttributeBlock.Size.class, 1f);
            VFXGraph.setInput(system.each(DragBlock.class), "drag", 0.5f);
        });
        new Inheritance(graph).follow(only(graph).initialize(), first(other));
        equal(ctx, "modules of another", List.of("DragBlock"), modules(update(graph)));
        equal(ctx, "what is its own", 3f, value(module(graph, DragBlock.class), "drag"));
        equal(ctx, "what is not", 1f, value(module(graph, SetAttributeBlock.Size.class), "value"));

        new Inheritance(graph).release(only(graph).initialize());
        equal(ctx, "nothing is its own any more", 0, own(graph));
        VfxTest.remove("other");
        ctx.check("nor behind", !sync(graph));

        var alone = new VFXGraph(false);
        var system = new VfxGraphs(alone).burst(1).start(SetAttributeBlock.Size.class, 1f);
        VFXGraph.setOption(system.initialize, InitializeContext.NAME, "own");
        alone.expose("wind", TypeHandles.FLOAT, 0.5f, system.each(DragBlock.class), "drag");
        var library = new VFXGraph(false);
        new VFXEdits(library).pasteEmitters(new VFXEdits(alone).copy(List.of(only(alone))), null, null);
        VfxTest.save("other", library);
        var before = described(system.initialize);
        new Inheritance(alone).followCopy(only(alone), first(VfxTest.path("other")));
        equal(ctx, "as it was", before, described(system.initialize));
        equal(ctx, "following a copy of itself", 0, own(alone));
        resize("other", 9);
        sync(alone);
        equal(ctx, "which it does", 9f, value(module(alone, SetAttributeBlock.Size.class), "value"));
        ctx.check("with the sections it had", only(alone).updates().equals(List.of(system.update)));
    }

    private static void copies(TestContext ctx) {
        var path = parent();
        var graph = child(path);
        VFXGraph.setInput(module(graph, DragBlock.class), "drag", 3f);
        var edits = new VFXEdits(graph);
        var pasted = edits.pasteEmitters(edits.copy(List.of(only(graph))), new Vector2f(300, 0), null).getFirst();
        var emitters = VFXOutline.of(graph).emitters();
        equal(ctx, "two", 2, emitters.size());
        var inheritance = new Inheritance(graph);
        for (var emitter : emitters) equal(ctx, "each has one thing of its own", 1, inheritance.differences(emitter).count());
        edits.remove(List.of(emitters.getFirst().updates().getFirst().getBlocks().getFirst()));
        equal(ctx, "each for itself", List.of(2, 1), emitters.stream().map(emitter -> inheritance.differences(emitter).count()).toList());
        resize("parent", 8);
        sync(graph);
        for (var emitter : VFXOutline.of(graph).emitters()) {
            equal(ctx, "both follow", 8f, value((NodeModel) emitter.initialize().getBlocks().getFirst(), "value"));
        }
        var there = new VFXGraph(false);
        new VFXEdits(there).pasteEmitters(edits.copy(List.of(VFXOutline.of(graph).emitters().getLast())), null, null);
        equal(ctx, "in another graph, too", 1, own(there));
        resize("parent", 9);
        ctx.check("where it is behind", sync(there));
        ctx.check("the copy is another one", pasted != only(graph).initialize());
    }

    // ---- at random ---------------------------------------------------------------------------

    private static final class Changed {
        final Set<UUID> parts = new HashSet<>();
        boolean removed;
    }

    private static void random(Random random) {
        var saved = VfxFuzzScenario.build(random);
        VfxTest.save("random", saved);
        var path = VfxTest.path("random");
        var graph = child(path);
        demand("nothing of its own", 0, own(graph));
        demand("the same", String.join("\n", described(first(path).initialize())), String.join("\n", described(only(graph).initialize())));
        var changed = new Changed();
        for (int round = 0; round < 4; round++) {
            for (int i = random.nextInt(3); i > 0; i--) edit(random, graph, changed);
            for (int i = random.nextInt(3); i > 0; i--) edit(random, saved, new Changed());
            VfxTest.save("random", saved);
            sync(graph);
            demand("not behind", false, sync(graph));
            var own = new Inheritance(graph).differences(only(graph));
            for (var part : own.changed().keySet()) demand(VFXGraph.nodeOf(part) + " was changed " + own.changed().get(part), true, changed.parts.contains(part.getUid()));
            for (var part : own.added()) {
                demand(VFXGraph.nodeOf(part) + " was added or changed", true, changed.parts.contains(part.getUid())
                        || part instanceof ContextNodeModel section && section.getBlocks().stream().anyMatch(own.added()::contains));
                changed.parts.add(part.getUid());
            }
            demand("only what was taken out is", true, changed.removed || own.removed().isEmpty());
            VFXCompiler.compile(graph);
        }
        new Inheritance(graph).revertAll(only(graph));
        demand("nothing is left", 0, own(graph));
        demand("the same again", String.join("\n", described(first(path).initialize())), String.join("\n", described(only(graph).initialize())));
    }

    private static void demand(String what, Object expected, Object got) {
        if (expected.equals(got)) return;
        var lines = List.of(String.valueOf(got).split("\n"));
        var differing = Stream.of(String.valueOf(expected).split("\n")).filter(line -> !lines.contains(line)).toList();
        throw new IllegalStateException(what + ": expected " + differing + "\ngot " + lines.stream().filter(line -> !String.valueOf(expected).contains(line)).toList());
    }

    private static void edit(Random random, VFXGraph graph, Changed changed) {
        var emitter = only(graph);
        var edits = new VFXEdits(graph);
        var sections = emitter.sections();
        var section = sections.get(random.nextInt(sections.size()));
        var blocks = section.getBlocks();
        var module = blocks.isEmpty() ? null : blocks.get(random.nextInt(blocks.size()));
        var part = module == null || random.nextInt(4) == 0 ? section : module;
        switch (random.nextInt(9)) {
            case 0, 1 -> {
                VfxFuzzScenario.choose(random, part);
                changed.parts.add(part.getUid());
            }
            case 2 -> {
                number(random, part);
                changed.parts.add(part.getUid());
            }
            case 3 -> {
                var source = graph.addNode(RandomNode.class, 0, 0);
                VFXGraph.setInput(source, "max", (float) random.nextInt(100));
                VfxFuzzScenario.wire(graph, random, part, List.of(source));
                changed.parts.add(part.getUid());
            }
            case 4 -> {
                if (part == emitter.initialize()) return;
                part.setState(part.getState() == ModelState.DISABLED ? ModelState.ENABLED : ModelState.DISABLED);
                changed.parts.add(part.getUid());
            }
            case 5 -> {
                var types = section.getSupportBlockClasses().stream().filter(type -> type != GroupBlock.class).toList();
                if (types.isEmpty()) return;
                var look = look(section);
                changed.parts.add(edits.add(section, types.get(random.nextInt(types.size())), random.nextInt(blocks.size() + 1)).getUid());
                // some bring one along
                if (!Objects.equals(look, look(section))) changed.parts.add(section.getUid());
            }
            case 6 -> {
                if (module == null) return;
                edits.remove(List.of(module));
                changed.removed = true;
            }
            case 7 -> {
                if (module == null) return;
                var to = random.nextBoolean() ? section : sections.get(random.nextInt(sections.size()));
                if (!VFXEdits.fits(module, to)) return;
                edits.move(module, to, random.nextInt(to.getBlockCount() + 1));
                changed.parts.add(section.getUid());
                changed.parts.add(to.getUid());
            }
            default -> {
                if (random.nextBoolean() || section == emitter.initialize()) {
                    changed.parts.add(edits.add(emitter, random.nextBoolean() ? SimulationStageContext.class : QuadOutputContext.class).getUid());
                } else {
                    edits.remove(emitter, section);
                    changed.removed = true;
                }
            }
        }
    }

    private static OutputLook look(ContextNodeModel section) {
        return VFXContext.of(section) instanceof OutputContext output ? output.look() : null;
    }

    private static void number(Random random, NodeModel part) {
        for (var input : part.getInputsById().values()) {
            var constant = input.getEmbeddedValue();
            if (constant != null && constant.getValue() instanceof Float) constant.setValue((float) random.nextInt(100));
            if (constant != null && constant.getValue() instanceof Vector3f) constant.setValue(new Vector3f(random.nextInt(100)));
        }
    }
}
