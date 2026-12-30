package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.StageError;
import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.SpawnFlags;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.graph.GraphModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.SubgraphNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.volume.MeshVolumeSource;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.graph.VFXFunctionBuilder;
import com.lowdragmc.photon.client.vfx.graph.VFXFunctionGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.group.GroupInputNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshPointNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.graph.operator.VolumeNode;
import com.lowdragmc.photon.gui.editor.resource.VFXFunctionGraphResource;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** Functions that VFX graphs share, with what only particles have in them. */
@LDLRegisterClient(name = "vfx_functions", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxFunctionsScenario implements UIScenario {
    private static final MeshValue CUBE = new MeshValue(new ObjModelSource(ResourceLocation.parse("photon:models/cube.obj")));
    private static final MeshValue SPHERE = new MeshValue(new ObjModelSource(ResourceLocation.parse("photon:models/sphere.obj")));
    private static final VolumeValue AROUND = new VolumeValue(new MeshVolumeSource(SPHERE.source()));
    private static final List<IResourcePath> SAVED = new ArrayList<>();

    @Override
    public void define(ScenarioBuilder s) {
        s.step("a mesh goes in", VfxFunctionsScenario::meshes)
                .step("a mesh comes out", VfxFunctionsScenario::passed)
                .step("a volume through two of them", VfxFunctionsScenario::nested)
                // the graph that was saved has volumes of its own, which are made in the background
                .waitUntil("the volumes are made", ctx -> ctx.<VFXGraph>get("nested").graphModel.getNodeModels().stream().flatMap(node -> node instanceof NodeModel model ? model.getInputsById().values().stream() : Stream.empty())
                        .filter(port -> port.getEmbeddedValue() != null && port.getEmbeddedValue().getValue() instanceof VolumeValue)
                        .filter(port -> ((VolumeValue) port.getEmbeddedValue().getValue()).source().get() == null).count() == 0)
                .step("as without them", ctx -> {
                    try (var sim = new VfxSim(ctx.<VFXGraph>get("nested"))) {
                        var particles = sim.run(0.05).particles();
                        double off = VfxSim.max(particles, p -> vector(p, "scale").distance(vector(p, "angle"))), most = VfxSim.max(particles, p -> vector(p, "scale").length());
                        ctx.check("the same", particles.size() == 500 && off < 1e-5 && most > 0.01, "< 0.00001, of some", off + " of " + most);
                    }
                })
                .step("each use has its own random numbers", VfxFunctionsScenario::random)
                .step("in a module group", VfxFunctionsScenario::grouped)
                .step("starts with what it was declared with", VfxFunctionsScenario::declared)
                .step("those that come with Photon", VfxFunctionsScenario::common)
                .step("mistakes", VfxFunctionsScenario::mistakes)
                .step("saved again", VfxFunctionsScenario::savedAgain)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("no functions", ctx -> clean());
    }

    // ---- how they are made and called ------------------------------------------------------------

    static IResourcePath save(String name, VFXFunctionGraph function) {
        var path = BuiltinResourceProvider.TYPE.createFullPath("uitest_" + name);
        library().removeResource(path);
        library().addResource(path, VFXFunctionGraphResource.INSTANCE.serializeGraphResource(function));
        SAVED.add(path);
        return path;
    }

    static void clean() {
        SAVED.forEach(library()::removeResource);
        SAVED.clear();
        VfxTest.clean();
    }

    private static BuiltinResourceProvider<CompoundTag> library() {
        return (BuiltinResourceProvider<CompoundTag>) VFXFunctionGraphResource.INSTANCE.getResourceInstance().getBuiltinProviders().get(BuiltinResourceProvider.TYPE).getFirst();
    }

    static SubgraphNodeModel call(VFXGraph graph, IResourcePath function) {
        graph.graphModel.setReferenceResolver(path -> read(path));
        return call(graph.graphModel, function);
    }

    private static VFXFunctionGraph read(IResourcePath path) {
        var tag = library().getResource(path);
        return tag == null ? null : VFXFunctionGraphResource.INSTANCE.deserializeGraphResource(tag, VfxFunctionsScenario::read);
    }

    private static SubgraphNodeModel call(GraphModel graph, IResourcePath function) {
        var call = graph.createNodeWithType(SubgraphNodeModel.class, function.getResourceName(), new Vector2f(), null, node -> node.setExternalSubgraph(function), SpawnFlags.DEFAULT);
        call.defineNode();
        return call;
    }

    /** The graph as it is once it was saved: with its functions found by the library. */
    private static VFXGraph graph(String name, float count, Consumer<VfxGraphs> with) {
        return VFXLibrary.get(VfxTest.graph(name, graph -> with.accept(new VfxGraphs(graph).capacity(4096).burst(count).start(SetAttributeBlock.Lifetime.class, 1000f)))).graph();
    }

    private static List<Particle> run(String name, float count, Consumer<VfxGraphs> with) {
        try (var sim = new VfxSim(graph(name, count, with))) {
            return sim.run(0.05).particles();
        }
    }

    private static List<StageError> errors(VFXGraph graph) {
        return VFXCompiler.compile(graph).errors();
    }

    private static NodeModel start(VfxGraphs system, Class<? extends SetAttributeBlock> block, NodeModel from, String port) {
        var set = system.graph.addBlock(system.initialize, block);
        system.graph.connect(from, port, set, "value");
        return set;
    }

    private static Vector3f vector(Particle p, String attribute) {
        return new Vector3f(p.get(attribute, 0), p.get(attribute, 1), p.get(attribute, 2));
    }

    private static boolean onCube(Particle p) {
        var at = vector(p, "position").absolute();
        return Math.abs(Math.max(at.x, Math.max(at.y, at.z)) - 0.5f) < 0.001f;
    }

    private static boolean onSphere(Particle p) {
        return Math.abs(vector(p, "position").length() - 0.5f) < 0.02f;
    }

    /** What they are called by, and the ports of a call. */
    private record Function(IResourcePath path, String in, String out) {
    }

    private static Function onMesh() {
        var function = new VFXFunctionBuilder();
        var point = function.node(MeshPointNode.class, 1, 0);
        var in = function.input("mesh", VFXTypes.MESH, SPHERE, point, "mesh");
        var out = function.output("position", RenderTypeGraphTypes.VEC3, point, "position");
        return new Function(save("on_mesh", function.graph()), in, out);
    }

    // ---- what they do --------------------------------------------------------------------------

    private static void meshes(TestContext ctx) {
        var function = onMesh();
        var graph = graph("functions_mesh", 500, system -> {
            var call = call(system.graph, function.path);
            start(system, SetAttributeBlock.Position.class, call, function.out);
            system.graph.expose("shape", VFXTypes.MESH, SPHERE, call, function.in);
        });
        ctx.check("the variable is used", VFXCompiler.compile(graph).uses("shape"));
        try (var sim = new VfxSim(graph)) {
            var before = sim.run(0.05).particles();
            ctx.check("on the sphere", before.size() == 500 && before.stream().allMatch(VfxFunctionsScenario::onSphere) && before.stream().anyMatch(p -> !onCube(p)));
            sim.instance.set("shape", CUBE);
            var after = sim.again().run(0.05).particles();
            ctx.check("on the cube of the effect", after.size() == 500 && after.stream().allMatch(VfxFunctionsScenario::onCube));
        }
        var set = run("functions_mesh_set", 500, system -> {
            var call = call(system.graph, function.path);
            VFXGraph.setInput(call, function.in, CUBE);
            start(system, SetAttributeBlock.Position.class, call, function.out);
        });
        ctx.check("on the one that was set", set.size() == 500 && set.stream().allMatch(VfxFunctionsScenario::onCube));
    }

    private static void passed(TestContext ctx) {
        var function = new VFXFunctionBuilder();
        var ports = function.through("mesh", VFXTypes.MESH, SPHERE);
        var path = save("same_mesh", function.graph());
        var graph = graph("functions_passed", 500, system -> {
            var call = call(system.graph, path);
            system.graph.expose("shape", VFXTypes.MESH, SPHERE, call, ports.getFirst());
            system.graph.connect(call, ports.getLast(), system.graph.addBlock(system.initialize, PositionMeshBlock.class), "mesh");
        });
        try (var sim = new VfxSim(graph)) {
            ctx.check("the sphere", sim.run(0.05).particles().stream().allMatch(VfxFunctionsScenario::onSphere));
            sim.instance.set("shape", CUBE);
            ctx.check("the cube", sim.again().run(0.05).particles().stream().allMatch(VfxFunctionsScenario::onCube));
        }
    }

    private static void nested(TestContext ctx) {
        var inner = new VFXFunctionBuilder();
        var volume = inner.node(VolumeNode.class, 1, 0);
        VFXGraph.setInput(volume, "size", new Vector3f(1));
        var in = inner.input("volume", VFXTypes.VOLUME, VolumeValue.defaultValue(), volume, "volume");
        var out = inner.output("value", RenderTypeGraphTypes.VEC4, volume, "value");
        var innerPath = save("volume", inner.graph());
        var outer = new VFXFunctionBuilder();
        outer.graph().graphModel.setReferenceResolver(VfxFunctionsScenario::read);
        var call = call(outer.graph().graphModel, innerPath);
        var outerIn = outer.input("around", VFXTypes.VOLUME, VolumeValue.defaultValue(), call, in);
        var outerOut = outer.output("there", RenderTypeGraphTypes.VEC4, call, out);
        var path = save("volume_outer", outer.graph());
        ctx.put("nested", graph("functions_nested", 500, system -> {
            system.startBetween(SetAttributeBlock.Position.class, new Vector3f(-0.4f), new Vector3f(0.4f));
            var direct = system.graph.addNode(VolumeNode.class, 0, 0);
            VFXGraph.setInput(direct, "size", new Vector3f(1));
            VFXGraph.setInput(direct, "volume", AROUND);
            var through = call(system.graph, path);
            VFXGraph.setInput(through, outerIn, AROUND);
            for (var source : new NodeModel[]{direct, through}) {
                system.store(source, source == direct ? "value" : outerOut, source == direct ? "scale" : "angle");
            }
        }));
    }

    private static void random(TestContext ctx) {
        var function = new VFXFunctionBuilder();
        var out = function.output("luck", TypeHandles.FLOAT, function.node(RandomNode.class, 0, 0), "value");
        var path = save("luck", function.graph());
        var particles = run("functions_random", 200, system -> {
            var one = call(system.graph, path);
            start(system, SetAttributeBlock.Size.class, one, out);
            start(system, SetAttributeBlock.Alpha.class, one, out);
            start(system, SetAttributeBlock.Angle.class, call(system.graph, path), out);
        });
        ctx.check("one call is one number", particles.stream().allMatch(p -> p.get("size") == p.get("color", 3)));
        ctx.check("another call another", particles.stream().filter(p -> Math.abs(p.get("size") - p.get("angle")) > 0.001).count() > 190);
        ctx.check("and each particle its own", particles.stream().map(p -> p.get("size")).distinct().count() > 190);
    }

    private static void grouped(TestContext ctx) {
        var function = new VFXFunctionBuilder();
        var twice = function.code(1, 0, "a:FLOAT", "b:FLOAT", "b = a * 2.0;");
        var in = function.input("a", TypeHandles.FLOAT, 1f, twice, "a");
        var out = function.output("b", TypeHandles.FLOAT, twice, "b");
        var path = save("twice", function.graph());
        var particles = run("functions_group", 1, system -> {
            var graph = system.graph;
            var group = new GroupEdits(graph).create("double", new Vector2f());
            var given = graph.addNode(GroupInputNode.class, 0, 0);
            VFXGraph.setOption(given, GroupInputNode.NAME, "amount");
            var call = call(graph, path);
            graph.connect(given, GroupInputNode.VALUE, call, in);
            graph.connect(call, out, graph.addBlock(group.model(), SetAttributeBlock.Size.class), "value");
            VFXGraph.setInput(new GroupEdits(graph).use(group, system.initialize, -1), "amount", 1.5f);
        });
        ctx.check("twice what the group is given", particles.size() == 1 && particles.getFirst().get("size") == 3, 3, particles.getFirst().get("size"));
    }

    private static void declared(TestContext ctx) {
        var function = onMesh();
        var particles = run("functions_declared", 200, system -> start(system, SetAttributeBlock.Position.class, call(system.graph, function.path), function.out));
        ctx.check("the sphere it was declared with", particles.size() == 200 && particles.stream().allMatch(VfxFunctionsScenario::onSphere) && particles.stream().anyMatch(p -> !onCube(p)));
    }

    private static void common(TestContext ctx) {
        for (var entry : VFXFunctionGraphResource.all().entrySet()) {
            if (entry.getValue() != VFXFunctionGraphResource.INSTANCE || SAVED.contains(entry.getKey())) continue;
            var name = VFXFunctionGraphResource.nameOf(entry.getKey(), entry.getValue());
            var outputs = VFXFunctionGraphResource.outputsOf(entry.getKey(), entry.getValue());
            ctx.check(name + " has a name", !VfxEditing.text(name).equals(name), "a name", name);
            ctx.check(name + " gives something", !outputs.isEmpty());
            var graph = graph("functions_common", 1, system -> {
                var call = call(system.graph, entry.getKey());
                for (var output : outputs) start(system, output.type().equals(TypeHandles.FLOAT) ? SetAttributeBlock.Size.class : SetAttributeBlock.Position.class, call, output.port());
            });
            ctx.check(name + " compiles", errors(graph).isEmpty(), List.of(), errors(graph));
        }
        try (var sim = common("orbit", "Turns a Second", 1f)) {
            var orbit = sim.run(0.05).particles();
            double off = VfxSim.max(orbit, p -> Math.abs(vector(p, "position").length() - 1));
            ctx.check("around, one away", orbit.size() == 300 && off < 1e-4 && VfxSim.max(orbit, p -> Math.abs(p.get("position", 1))) < 1e-5, "< 0.0001", off);
        }
        try (var sim = common("mesh_to_mesh", "From", SPHERE, "To", CUBE, "Share", 0f)) {
            var from = places(sim, "Share", 0f);
            var to = places(sim, "Share", 1f);
            var half = places(sim, "Share", 0.5f);
            ctx.check("on one mesh", from.values().stream().allMatch(at -> Math.abs(at.length() - 0.5f) < 0.02f) && from.size() == 300);
            ctx.check("on the other", to.values().stream().allMatch(at -> Math.abs(new Vector3f(at).absolute().get(at.maxComponent()) - 0.5f) < 0.001f));
            double between = from.keySet().stream().mapToDouble(id -> new Vector3f(from.get(id)).lerp(to.get(id), 0.5f).distance(half.get(id))).max().orElse(1);
            ctx.check("and half way between", between < 1e-4, "< 0.0001", between);
        }
        try (var sim = common("wobble", "Position", new Vector3f(1, 2, 3), "Amount", 0f)) {
            double still = places(sim, "Amount", 0f).values().stream().mapToDouble(at -> at.distance(1, 2, 3)).max().orElse(1);
            double most = places(sim, "Amount", 0.5f).values().stream().mapToDouble(at -> Math.abs(at.x - 1)).max().orElse(1);
            ctx.check("where it is", still < 1e-5, 0, still);
            ctx.check("or not further than it may", most > 0.4 && most <= 0.5001, "0.5", most);
        }
    }

    /** From the beginning with another value: where each particle is. */
    private static Map<Integer, Vector3f> places(VfxSim sim, String variable, float value) {
        sim.instance.set(variable, value);
        return sim.again().run(0.05).particles().stream().collect(Collectors.toMap(p -> (int) p.get("particleId"), p -> vector(p, "position")));
    }

    /** @param inputs the last can be changed under its name */
    private static VfxSim common(String name, Object... inputs) {
        var path = VFXFunctionGraphResource.all().keySet().stream().filter(known -> VFXFunctionGraphResource.nameOf(known, VFXFunctionGraphResource.INSTANCE).equals("photon.vfx.function." + name)).findFirst().orElseThrow();
        return new VfxSim(graph("functions_common", 300, system -> {
            var call = call(system.graph, path);
            for (int i = 0; i < inputs.length; i += 2) {
                var title = (String) inputs[i];
                var port = call.getInputsById().values().stream().filter(input -> input.getTitle().getString().equals(title)).findFirst().orElseThrow().getUniqueName();
                if (i == inputs.length - 2) system.graph.expose(title, TypeHandles.FLOAT, inputs[i + 1], call, port);
                else VFXGraph.setInput(call, port, inputs[i + 1]);
            }
            start(system, SetAttributeBlock.Position.class, call, VFXFunctionGraphResource.outputsOf(path, VFXFunctionGraphResource.INSTANCE).getFirst().port());
        }));
    }

    private static void mistakes(TestContext ctx) {
        var function = onMesh();
        Consumer<VfxGraphs> uses = system -> start(system, SetAttributeBlock.Position.class, call(system.graph, function.path), function.out);
        VfxTest.graph("functions_missing", graph -> uses.accept(new VfxGraphs(graph).burst(1)));
        library().removeResource(function.path);
        told(ctx, "gone", VFXLibrary.get(VfxTest.path("functions_missing")).graph(), "uitest_on_mesh");

        var self = new VFXFunctionBuilder();
        var place = self.output("place", RenderTypeGraphTypes.VEC3, self.node(MeshPointNode.class, 0, 0), "position");
        var path = save("self", self.graph());
        self.graph().graphModel.setReferenceResolver(VfxFunctionsScenario::read);
        var call = call(self.graph().graphModel, path);
        self.output("again", RenderTypeGraphTypes.VEC3, call, place);
        var again = self.graph().graphModel.getGraphVariableModels().getLast().getUid().toString();
        library().removeResource(path);
        library().addResource(path, VFXFunctionGraphResource.INSTANCE.serializeGraphResource(self.graph()));
        VfxTest.graph("functions_self", graph -> {
            graph.graphModel.setReferenceResolver(asked -> self.graph());
            start(new VfxGraphs(graph).burst(1), SetAttributeBlock.Position.class, call(graph.graphModel, path), again);
        });
        told(ctx, "within itself", VFXLibrary.get(VfxTest.path("functions_self")).graph(), "uitest_self");

        var wrong = new VFXFunctionBuilder();
        var source = wrong.node(GetAttributeNode.class, 0, 0);
        VFXGraph.setOption(source, GetAttributeNode.FROM, GetAttributeNode.SOURCE);
        var out = wrong.output("place", RenderTypeGraphTypes.VEC3, source, GetAttributeNode.VALUE);
        var wrongPath = save("wrong", wrong.graph());
        var graph = VFXLibrary.get(VfxTest.graph("functions_wrong", made -> new VfxGraphs(made).burst(1).store(call(made, wrongPath), out, "position"))).graph();
        told(ctx, "an error in it", graph, "▸");
    }

    /** That the call is what the error is shown at. */
    private static void told(TestContext ctx, String what, VFXGraph graph, String says) {
        var errors = errors(graph);
        ctx.check(what + ": said at the call", errors.size() == 1 && graph.graphModel.getModel(errors.getFirst().nodeUid()) instanceof SubgraphNodeModel, "one error", errors);
        ctx.check(what + ": says which", !errors.isEmpty() && text(errors.getFirst()).contains(says), says, errors.isEmpty() ? null : text(errors.getFirst()));
    }

    private static String text(StageError error) {
        return error.reason() == null ? error.message() : error.reason().getString();
    }

    private static void savedAgain(TestContext ctx) {
        var function = onMesh();
        var path = VfxTest.graph("functions_again", graph -> {
            var system = new VfxGraphs(graph).capacity(512).burst(200).start(SetAttributeBlock.Lifetime.class, 1000f);
            start(system, SetAttributeBlock.Position.class, call(graph, function.path), function.out);
        });
        var before = VFXLibrary.get(path);
        var changed = read(function.path);
        var point = changed.graphModel.getNodeModels().stream().filter(node -> VFXGraph.nodeOf(node) instanceof MeshPointNode).map(NodeModel.class::cast).findFirst().orElseThrow();
        VFXGraph.setInput(point, "center", new Vector3f(0, 10, 0));
        library().removeResource(function.path);
        library().addResource(function.path, VFXFunctionGraphResource.INSTANCE.serializeGraphResource(changed));
        ctx.check("the graph is another", VFXLibrary.get(path) != before);
        try (var sim = new VfxSim(VFXLibrary.get(path).graph())) {
            double low = VfxSim.max(sim.run(0.05).particles(), p -> -p.get("position", 1));
            ctx.check("ten up", low < -9.4, "< -9.4", low);
        }
    }
}
