package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderNode;
import com.lowdragmc.kilagraph.rendertype.nodes.artistic.adjustment.HueNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.BranchNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.CompareNode;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.BlockNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.Node;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ICustomNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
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
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AddToGridBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.BendBlock;
import com.lowdragmc.photon.client.vfx.graph.block.BranchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CarriedByLiquidBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CarriedBySmokeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ColorFromTextureBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FloatBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FoamBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FollowSourceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FollowTrailBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GridBlock;
import com.lowdragmc.photon.client.vfx.graph.block.HoldTogetherBlock;
import com.lowdragmc.photon.client.vfx.graph.block.JaggedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionPieceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShallowWaterBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SwellBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.block.WavesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.WetGroundBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupBlock;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.operator.CellNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GridChangeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GridNode;
import com.lowdragmc.photon.client.vfx.graph.operator.LiquidAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.LiquidDropNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import com.lowdragmc.photon.client.vfx.graph.operator.SmokeAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.SpawnStateNode;
import com.lowdragmc.photon.client.vfx.graph.operator.VFXOperator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Every node a VFX graph offers, in every setting and place it can have, goes through the driver's compiler. */
@LDLRegisterClient(name = "vfx_nodes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxNodesScenario implements UIScenario {
    /** For some of them only: {@code -Dphoton.vfx.nodes=PathBlock|BendBlock}. */
    private static final String ONLY = System.getProperty("photon.vfx.nodes", ".*");
    private static final List<Class<?>> ON_STRIPS = List.of(AttributeOverLifeBlock.class, PathBlock.class, JaggedBlock.class, BranchBlock.class, BendBlock.class, PinBlock.class);

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(300_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("list the nodes", ctx -> {
            var cases = new ArrayList<Runnable>();
            ctx.put("cases", cases);
            ctx.put("failures", new LinkedHashMap<String, String>());
            ctx.put("built", new java.util.HashSet<String>());
            for (var type : new VFXGraph(false).getSupportNodes()) {
                if (!type.getSimpleName().matches(ONLY)) continue;
                if (VFXBlock.class.isAssignableFrom(type)) {
                    blocks(ctx, cases, type.asSubclass(VFXBlock.class));
                } else if (ShaderNode.class.isAssignableFrom(type) && !BlockNode.class.isAssignableFrom(type)) {
                    values(ctx, cases, type);
                }
            }
            cases.add(() -> check(ctx, "a branch of yes and no", graph -> {
                var system = new VfxGraphs(graph).burst(1);
                var branch = graph.addNode(BranchNode.class, 0, 0);
                for (var to : List.of("predicate", "t", "f")) {
                    var compare = graph.addNode(CompareNode.class, 0, 0);
                    graph.connect(graph.addNode(EnvelopeNode.class, 0, 0), "value", compare, "a");
                    graph.connect(compare, "out", branch, to);
                }
                var sink = graph.addBlock(system.update, CustomBlock.class);
                VFXGraph.setOption(sink, CustomBlock.SPEC, VFXSystemBuilder.spec("yes:BOOL", "one:FLOAT", "one = yes ? 1.0 : 0.0;"));
                graph.connect(branch, "out", sink, "yes");
            }));
            ctx.log(cases.size() + " settings to build");
            ctx.check("there are some", cases.size() > (ONLY.equals(".*") ? 100 : 0));
        });
        s.timeoutMs(300_000).waitUntil("all are built", ctx -> {
            var cases = ctx.<List<Runnable>>get("cases");
            long until = System.nanoTime() + 1_000_000_000;
            while (!cases.isEmpty() && System.nanoTime() < until) {
                cases.removeLast().run();
            }
            return cases.isEmpty();
        });
        s.step("each one builds", ctx -> {
            var failures = ctx.<Map<String, String>>get("failures");
            failures.forEach((name, why) -> ctx.check(name, false, "builds", why));
            ctx.check("no failures", failures.isEmpty(), 0, failures.size());
            ctx.log(ctx.<java.util.Set<String>>get("built").size() + " different kernels");
        });
    }

    private static void blocks(TestContext ctx, List<Runnable> cases, Class<? extends VFXBlock> type) {
        for (var context : type.getAnnotation(UseWithContext.class).value()) {
            Function<VfxGraphs, ContextNodeModel> place = system -> switch (context.getSimpleName()) {
                case "SpawnContext" -> system.spawn;
                case "InitializeContext" -> system.initialize;
                case "UpdateContext" -> system.update;
                case "SimulationStageContext" -> system.stage(4);
                default -> system.output;
            };
            settings(ctx, cases, type.getSimpleName() + " in " + context.getSimpleName(), (graph, set, wired) -> {
                boolean onSurface = context == SurfaceOutputContext.class;
                var system = new VfxGraphs(graph, onSurface ? SurfaceOutputContext.class : context == MeshOutputContext.class ? MeshOutputContext.class : QuadOutputContext.class);
                // forces and collisions only do all they do to a particle that moves
                system.burst(1).start(SetAttributeBlock.Velocity.class, new org.joml.Vector3f(1));
                if (type == CarriedBySmokeBlock.class) new VfxGraphs(graph, SmokeOutputContext.class).burst(1);
                if (GridBlock.class.isAssignableFrom(type) || onSurface) arrange(system);
                if (type == HoldTogetherBlock.class) graph.addBlock(system.initialize, PositionPieceBlock.class);
                if (type == FollowSourceBlock.class) new VfxGraphs(graph).burst(1).trigger(TriggerBlock.BIRTH, system);
                if (type == SwellBlock.class) graph.addBlock(system.update, WavesBlock.class);
                if (type == WetGroundBlock.class) {
                    graph.addBlock(system.update, FoamBlock.class);
                    graph.addBlock(system.stage(4), ShallowWaterBlock.class);
                }
                if (type == CarriedByLiquidBlock.class) graph.addBlock(new VfxGraphs(graph).burst(1).update, LiquidBlock.class);
                // where a particle is on its strip is known at birth only if it is born as one
                if (ON_STRIPS.contains(type)) VFXGraph.setOption(system.initialize, InitializeContext.ARRANGED, InitializeContext.STRIPS);
                var block = graph.addBlock(place.apply(system), type);
                if (type == AddToGridBlock.class || type == FloatBlock.class || type == FollowTrailBlock.class) {
                    var grid = new VfxGraphs(graph);
                    arrange(grid);
                    if (type == FloatBlock.class) graph.addBlock(grid.update, WavesBlock.class);
                    VFXGraph.setOption(grid.initialize, InitializeContext.NAME, "grid");
                    VFXGraph.setOption((NodeModel) block, SystemReference.SYSTEM, "grid");
                }
                if (type == BranchBlock.class) {
                    var trunk = new VfxGraphs(graph).burst(1);
                    VFXGraph.setOption(trunk.initialize, InitializeContext.NAME, "trunk");
                    VFXGraph.setOption((NodeModel) block, SystemReference.SYSTEM, "trunk");
                }
                if (type == GroupBlock.class) GroupEdits.point((BlockNodeModel) block, new GroupEdits(graph).create("empty", new org.joml.Vector2f()));
                set.accept(block);
                if (type == ColorFromTextureBlock.class && ColorFromTextureBlock.CELL.equals(((NodeModel) block).getNodeOptions().stream()
                        .filter(option -> option.getId().equals(ColorFromTextureBlock.WHERE)).findFirst().flatMap(option -> option.tryGetValue(String.class).result()).orElse(null))) arrange(system);
                // only a birth has a source
                if (type == BranchBlock.class && context != InitializeContext.class) {
                    VFXGraph.setOption((NodeModel) block, BranchBlock.FROM, BranchBlock.RANDOM_POINT);
                    VFXGraph.setOption((NodeModel) block, SystemReference.SYSTEM, "trunk");
                }
                // a spawner has no particle whose values it could take
                if (wired && context != SpawnContext.class) wire(graph, (NodeModel) block);
            });
        }
    }

    private static void values(TestContext ctx, List<Runnable> cases, Class<? extends Node> type) {
        Setup setup = (graph, set, wired) -> {
            var system = new VfxGraphs(graph).burst(1);
            if (GridNode.class.isAssignableFrom(type) || type == CellNode.class) arrange(system);
            var node = graph.addNode(type, -300, 0);
            set.accept(node);
            // only what is one number has a slope
            if (type == GridChangeNode.class && GridChangeNode.SLOPE.equals(node.getNodeOptions().stream().filter(option -> option.getId().equals(GridChangeNode.CHANGE))
                    .findFirst().flatMap(option -> option.tryGetValue(String.class).result()).orElse(null))) VFXGraph.setOption(node, AttributeOption.ATTRIBUTE, "size");
            if (type == SpawnStateNode.class) {
                // only a spawner has one
                for (var port : node.getOutputsByDisplayOrder()) {
                    graph.connect(node, port.getUniqueName(), graph.addBlock(system.spawn, SpawnRateBlock.class), "rate");
                }
                return;
            }
            if (type == OtherParticleNode.class) {
                var other = new VfxGraphs(graph).burst(1);
                VFXGraph.setOption(other.initialize, InitializeContext.NAME, "other");
                other.trigger(TriggerBlock.BIRTH, system);
                VFXGraph.setOption(node, OtherParticleNode.SYSTEM, "other");
            }
            if (type == SmokeAtNode.class) new VfxGraphs(graph, SmokeOutputContext.class).burst(1);
            if (wired && VFXOperator.class.isAssignableFrom(type)) wire(graph, node);
            if (type == LiquidAtNode.class) graph.addBlock(new VfxGraphs(graph).burst(1).update, LiquidBlock.class);
            if (type == LiquidDropNode.class) graph.addBlock(system.update, LiquidBlock.class);
            boolean source = node.getInputConstantsById().values().stream().anyMatch(c -> GetAttributeNode.SOURCE.equals(c.getValue()));
            if (!VFXOperator.class.isAssignableFrom(type)) {
                // left alone, many of a shader's nodes read the uv of the mesh they draw
                var position = graph.addNode(GetAttributeNode.class, -600, 0);
                VFXGraph.setOption(position, AttributeOption.ATTRIBUTE, "position");
                for (var port : node.getInputsByDisplayOrder()) {
                    var glsl = GlslType.of(port.getDataTypeHandle());
                    if (glsl == null || glsl.components() > 0 && glsl != GlslType.INT && glsl != GlslType.BOOL) graph.connect(position, GetAttributeNode.VALUE, node, port.getUniqueName());
                }
            }
            var ports = new ArrayList<PortModel>();
            var inputs = new StringBuilder();
            var outputs = new StringBuilder();
            var body = new StringBuilder();
            for (var port : node.getOutputsByDisplayOrder()) {
                var glsl = GlslType.of(port.getDataTypeHandle());
                if (glsl == null || glsl.components() == 0) continue;
                inputs.append(" in%d:%s".formatted(ports.size(), glsl));
                outputs.append(" out%d:%s".formatted(ports.size(), glsl));
                body.append("out%1$d = in%1$d;\n".formatted(ports.size()));
                ports.add(port);
            }
            // all in one block: each block works a node out anew. Only a birth has a source
            var sink = graph.addBlock(source ? system.initialize : system.update, CustomBlock.class);
            VFXGraph.setOption(sink, CustomBlock.SPEC, VFXSystemBuilder.spec(inputs.toString(), outputs.toString(), body.toString()));
            for (int i = 0; i < ports.size(); i++) graph.connect(node, ports.get(i).getUniqueName(), sink, "in" + i);
        };
        settings(ctx, cases, type.getSimpleName(), setup);
        if (VFXOperator.class.isAssignableFrom(type)) cases.add(() -> check(ctx, type.getSimpleName() + ", in a function", graph -> {
            var made = new ArrayList<NodeModel>();
            setup.build(graph, made::add, true);
            if (graph.graphModel.extractSelectionToLocalSubgraph(made, Platform.getFrozenRegistry()) == null) throw new IllegalStateException("It does not become a function");
        }));
    }

    private static void arrange(VfxGraphs system) {
        VFXGraph.setOption(system.initialize, InitializeContext.ARRANGED, InitializeContext.GRID);
    }

    /** Has something else work out each thing it takes, in lines of its own that come before those that use it. */
    private static void wire(VFXGraph graph, NodeModel node) {
        var shared = VFXGraph.nodeOf(node) instanceof VFXBlock block ? block.shared() : List.<String>of();
        for (var port : node.getInputsByDisplayOrder()) {
            // nothing can be computed for what all particles share
            if (shared.contains(port.getUniqueName())) continue;
            var glsl = GlslType.of(port.getDataTypeHandle());
            if (glsl == GlslType.FLOAT) graph.connect(graph.addNode(EnvelopeNode.class, -600, 0), "value", node, port.getUniqueName());
            if (glsl == GlslType.VEC3) graph.connect(graph.addNode(HueNode.class, -600, 0), "out", node, port.getUniqueName());
        }
    }

    /** What it takes is not what it comes with. */
    private static void vary(NodeModel node) {
        for (var port : node.getInputsByDisplayOrder()) {
            var constant = port.getEmbeddedValue();
            if (constant == null) continue;
            var value = constant.getValue();
            if (value instanceof Boolean on) constant.setValue(!on);
            if (value instanceof Float number) constant.setValue(number * 0.75f + 0.3f);
            if (value instanceof Integer && port.getDataTypeHandle().equals(TypeHandles.INT)) constant.setValue(2);
            if (value instanceof Vector2f v) constant.setValue(new Vector2f(v).mul(0.75f).add(0.3f, 0.2f));
            if (value instanceof Vector3f v) constant.setValue(new Vector3f(v).mul(0.75f).add(0.3f, 0.2f, 0.1f));
            if (value instanceof Vector4f v) constant.setValue(new Vector4f(v).mul(0.75f).add(0.3f, 0.2f, 0.1f, 0.2f));
        }
    }

    private interface Setup {
        void build(VFXGraph graph, Consumer<NodeModel> set, boolean wired);
    }

    /** The node as it comes, and once more for each value one of its options can have. */
    private static void settings(TestContext ctx, List<Runnable> cases, String name, Setup setup) {
        cases.add(() -> check(ctx, name, graph -> setup.build(graph, node -> { }, false)));
        cases.add(() -> check(ctx, name + ", wired", graph -> setup.build(graph, node -> { }, true)));
        cases.add(() -> check(ctx, name + ", other values", graph -> setup.build(graph, VfxNodesScenario::vary, false)));
        var graph = new VFXGraph(false);
        setup.build(graph, node -> {
            var custom = node instanceof ICustomNodeModel model ? model.getNode() : null;
            for (var option : node.getNodeOptions()) {
                List<?> values = custom instanceof VFXBlock block ? block.optionChoices(option.getId())
                        : custom instanceof ShaderNode shader ? shader.optionChoices(option.getId()) : List.of();
                if (option.tryGetValue(Object.class).result().orElse(null) instanceof Boolean on) values = List.of(!on);
                for (var value : values) {
                    cases.add(() -> check(ctx, name + ", " + option.getId() + " = " + value,
                            other -> setup.build(other, model -> VFXGraph.setOption(model, option.getId(), value), true)));
                }
            }
        }, false);
    }

    private static void check(TestContext ctx, String name, Consumer<VFXGraph> build) {
        var failures = ctx.<Map<String, String>>get("failures");
        long begun = System.nanoTime();
        try {
            var graph = new VFXGraph(false);
            build.accept(graph);
            var compiled = VFXCompiler.compile(graph);
            if (!compiled.errors().isEmpty()) {
                failures.put(name, compiled.errors().getFirst().message());
                return;
            }
            var sources = sources(compiled);
            for (var source : sources) build(ctx, source);
            var loaded = new VFXGraph(false);
            var registry = Platform.getFrozenRegistry();
            loaded.graphModel.deserializeNBT(registry, graph.graphModel.serializeNBT(registry));
            var again = sources(VFXCompiler.compile(loaded));
            if (!again.equals(sources)) failures.put(name + ", saved and loaded", difference(sources, again));
        } catch (ComputeCompileException | RuntimeException e) {
            failures.put(name, String.valueOf(e.getMessage()));
        }
        long took = (System.nanoTime() - begun) / 1_000_000;
        if (took > 2000) Photon.LOGGER.info("{} took {} ms to build", name, took);
    }

    private static List<String> sources(CompiledVFX compiled) {
        var sources = new ArrayList<String>();
        for (var system : compiled.systems()) {
            sources.add(system.spawn().glsl());
            sources.add(system.initialize().glsl());
            for (var pass : system.passes()) sources.add(pass.kernel().glsl());
            for (var output : system.outputs()) sources.add(OutputGlsl.program(output, new OutputGlsl.Variant(0, false, false)));
        }
        return sources;
    }

    private static String difference(List<String> some, List<String> others) {
        var before = String.join("\n", some).split("\n");
        var after = String.join("\n", others).split("\n");
        for (int i = 0; i < Math.min(before.length, after.length); i++) {
            if (!before[i].equals(after[i])) return before[i].strip() + " became " + after[i].strip();
        }
        return before.length + " lines became " + after.length;
    }

    private static void build(TestContext ctx, String glsl) throws ComputeCompileException {
        var source = ShaderSource.resolve("test", glsl);
        // node ids differ from graph to graph and end up in salts and names
        if (!ctx.<java.util.Set<String>>get("built").add(source.replaceAll("pv_random\\(\\d+u\\)", "").replaceAll("[0-9a-f]{32}", ""))) return;
        GpuDevice.get().createPipeline("test", source).close();
    }

}
