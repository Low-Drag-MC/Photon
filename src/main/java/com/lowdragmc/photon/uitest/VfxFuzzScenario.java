package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.BlockNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.Node;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.port.PortOrientation;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ICustomNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gpu.ComputeCompileException;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.ShaderSource;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.OutputGlsl;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.LiquidOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupBlock;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups.Group;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;

/**
 * Graphs put together at random. Each has to either say what is wrong with it or go through the driver's compiler,
 * and none may throw. {@code PHOTON_TEST_SEED} starts it elsewhere, {@code PHOTON_TEST_GRAPHS} sets how many.
 */
@LDLRegisterClient(name = "vfx_fuzz", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxFuzzScenario implements UIScenario {
    private static final List<Class<? extends OutputContext>> OUTPUTS = List.of(QuadOutputContext.class, MeshOutputContext.class,
            RibbonOutputContext.class, LightOutputContext.class, SmokeOutputContext.class, LiquidOutputContext.class);

    static long number(String name, long otherwise) {
        var value = System.getenv(name);
        return value == null ? otherwise : Long.parseLong(value);
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(600_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        long first = number("PHOTON_TEST_SEED", 1), last = first + number("PHOTON_TEST_GRAPHS", 80);
        s.step("start", ctx -> {
            ctx.put("next", first);
            ctx.put("failures", new ArrayList<String>());
            ctx.put("refused", new LinkedHashMap<String, Integer>());
        });
        s.timeoutMs(580_000).waitUntil("all are built", ctx -> {
            long until = System.nanoTime() + 200_000_000;
            long seed = ctx.<Long>get("next");
            while (seed < last && System.nanoTime() < until) check(ctx, seed++);
            ctx.put("next", seed);
            return seed >= last;
        });
        s.step("each builds or says why not", ctx -> {
            var failures = ctx.<List<String>>get("failures");
            failures.stream().limit(12).forEach(failure -> ctx.check("a graph", false, "builds", failure));
            ctx.check("no failures", failures.isEmpty(), 0, failures.size());
            ctx.<Map<String, Integer>>get("refused").forEach((why, count) -> ctx.log("refused " + count + ": " + why));
            ctx.check("no error in OpenGL", VfxTest.glError() == 0);
        });
    }

    private static void check(TestContext ctx, long seed) {
        try {
            var random = new Random(seed);
            var graph = build(random);
            var compiled = VFXCompiler.compile(graph);
            if (!compiled.errors().isEmpty()) {
                ctx.<Map<String, Integer>>get("refused").merge(compiled.errors().getFirst().message().replaceAll("[0-9a-f-]{36}", "a node"), 1, Integer::sum);
                return;
            }
            kernels(compiled);
            var used = pack(graph, random);
            if (used == null) return;
            compiled = VFXCompiler.compile(graph);
            if (!compiled.errors().isEmpty()) throw new IllegalStateException("Packed it is refused: " + compiled.errors().getFirst().message());
            kernels(compiled);
            new GroupEdits(graph).unpack(used);
            compiled = VFXCompiler.compile(graph);
            if (!compiled.errors().isEmpty()) throw new IllegalStateException("Unpacked it is refused: " + compiled.errors().getFirst().message());
            kernels(compiled);
        } catch (ComputeCompileException | RuntimeException | StackOverflowError e) {
            var at = e.getStackTrace();
            ctx.<List<String>>get("failures").add("seed " + seed + ": " + e + (e instanceof ComputeCompileException || at.length == 0 ? "" : " at " + at[0]
                    + " < " + at[Math.min(1, at.length - 1)] + " < " + at[Math.min(2, at.length - 1)]));
        }
    }

    private static void kernels(CompiledVFX compiled) throws ComputeCompileException {
        for (var system : compiled.systems()) {
            kernel(system.spawn().glsl());
            kernel(system.initialize().glsl());
            for (var pass : system.passes()) kernel(pass.kernel().glsl());
            for (var output : system.outputs()) kernel(OutputGlsl.program(output, new OutputGlsl.Variant(0, false, false)));
        }
    }

    /** Some modules of one section; null when no section has any. */
    @Nullable
    private static BlockNodeModel pack(VFXGraph graph, Random random) {
        var sections = new ArrayList<ContextNodeModel>();
        for (var node : graph.graphModel.getNodeModels()) {
            if (node instanceof ContextNodeModel section && section.getBlockCount() > 0) sections.add(section);
        }
        if (sections.isEmpty()) return null;
        var blocks = sections.get(random.nextInt(sections.size())).getBlocks();
        int from = random.nextInt(blocks.size());
        return new GroupEdits(graph).pack(List.copyOf(blocks.subList(from, from + 1 + random.nextInt(blocks.size() - from))), "packed", new Vector2f());
    }

    private static void kernel(String glsl) throws ComputeCompileException {
        var source = ShaderSource.resolve("fuzz", glsl);
        try {
            GpuDevice.get().createPipeline("fuzz", source).close();
        } catch (ComputeCompileException e) {
            Photon.LOGGER.info("The kernel that was refused:\n{}", source);
            throw e;
        }
    }

    static VFXGraph build(Random random) {
        var graph = new VFXGraph(false);
        var values = new ArrayList<Class<? extends Node>>();
        var blocks = new ArrayList<Class<? extends VFXBlock>>();
        for (var type : graph.getSupportNodes()) {
            if (VFXBlock.class.isAssignableFrom(type)) blocks.add(type.asSubclass(VFXBlock.class));
            else if (ShaderNode.class.isAssignableFrom(type) && !BlockNode.class.isAssignableFrom(type)) values.add(type);
        }
        var nodes = new ArrayList<NodeModel>();
        int count = 3 + random.nextInt(10);
        for (int i = 0; i < count; i++) {
            var node = graph.addNode(values.get(random.nextInt(values.size())), 0, 0);
            choose(random, node);
            wire(graph, random, node, nodes);
            nodes.add(node);
        }
        var groups = new ArrayList<Group>();
        for (int i = random.nextInt(3); i > 0; i--) {
            var group = new GroupEdits(graph).create("group", new Vector2f());
            for (int j = random.nextInt(4); j > 0; j--) {
                var block = add(graph, random, group.model(), blocks, groups);
                if (block != null) wire(graph, random, block, nodes);
            }
            groups.add(group);
        }
        var systems = new ArrayList<VfxGraphs>();
        int most = 1 + random.nextInt(3);
        for (int i = 0; i < most; i++) {
            var system = new VfxGraphs(graph, OUTPUTS.get(random.nextInt(OUTPUTS.size()))).capacity(64);
            VFXGraph.setOption(system.initialize, InitializeContext.NAME, "system" + i);
            if (random.nextBoolean()) system.space("World");
            var contexts = new ArrayList<>(List.of(system.spawn, system.initialize, system.update, system.output));
            if (random.nextInt(3) == 0) contexts.add(2, system.stage(1 + random.nextInt(3)));
            choose(random, system.output);
            for (var context : contexts) {
                var fitting = blocks.stream().filter(type -> List.of(type.getAnnotation(UseWithContext.class).value()).stream()
                        .anyMatch(accepted -> accepted.isInstance(VFXContext.of(context)))).toList();
                int length = random.nextInt(4);
                for (int j = 0; j < length; j++) {
                    var block = add(graph, random, context, fitting, groups);
                    if (block == null) continue;
                    wire(graph, random, block, nodes);
                    if (TriggerBlock.is(block) && !systems.isEmpty()) {
                        graph.connect(block, TriggerBlock.EVENT, systems.get(random.nextInt(systems.size())).initialize, VFXContext.FLOW_IN);
                    }
                }
            }
            systems.add(system);
        }
        return graph;
    }

    /** Null when it is one that cannot be there. */
    @Nullable
    private static NodeModel add(VFXGraph graph, Random random, ContextNodeModel section, List<Class<? extends VFXBlock>> types, List<Group> groups) {
        var block = (BlockNodeModel) graph.addBlock(section, types.get(random.nextInt(types.size())));
        choose(random, block);
        if (VFXGraph.nodeOf(block) instanceof GroupBlock && !groups.isEmpty()) GroupEdits.point(block, groups.get(random.nextInt(groups.size())));
        if (VFXGraph.nodeOf(block) instanceof GroupBlock && groups.isEmpty() || !VFXEdits.fits(block, section)) {
            section.removeBlock(block);
            return null;
        }
        return block;
    }

    /** Some of its options get another value. */
    static void choose(Random random, NodeModel node) {
        var custom = node instanceof ICustomNodeModel model ? model.getNode() : null;
        // setting one can take others away
        for (var id : node.getNodeOptions().stream().map(option -> option.getId()).toList()) {
            var option = node.getNodeOptions().stream().filter(each -> each.getId().equals(id)).findFirst().orElse(null);
            if (option == null || random.nextInt(5) < 2) continue;
            List<?> choices = custom instanceof VFXBlock block ? block.optionChoices(id) : custom instanceof ShaderNode shader ? shader.optionChoices(id)
                    : custom instanceof VFXContext context ? context.optionChoices(id) : List.of();
            if (option.tryGetValue(Object.class).result().orElse(null) instanceof Boolean) choices = List.of(true, false);
            if (id.equals(OtherParticleNode.SYSTEM) && custom instanceof OtherParticleNode) choices = List.of("system0", "system1");
            if (!choices.isEmpty()) VFXGraph.setOption(node, id, choices.get(random.nextInt(choices.size())));
        }
    }

    /** Some of its inputs get a wire from one of {@code sources}. */
    static void wire(VFXGraph graph, Random random, NodeModel node, List<NodeModel> sources) {
        for (var input : List.copyOf(node.getInputsByDisplayOrder())) {
            if (input.getOrientation() == PortOrientation.Vertical || random.nextInt(5) < 2) continue;
            var fitting = sources.stream().flatMap(source -> source.getOutputsByDisplayOrder().stream())
                    .filter(output -> graph.graphModel.canAssignTo(input, output)).toList();
            if (!fitting.isEmpty()) graph.graphModel.createWire(input, fitting.get(random.nextInt(fitting.size())));
        }
    }
}
