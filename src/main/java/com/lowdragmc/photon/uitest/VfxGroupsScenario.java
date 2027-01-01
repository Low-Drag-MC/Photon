package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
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
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupBlock;
import com.lowdragmc.photon.client.vfx.graph.group.GroupContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.group.GroupInputNode;
import com.lowdragmc.photon.client.vfx.graph.group.GroupRef;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups.Group;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxEditing.equal;

/** Modules that are used as one, in their graph and out of the library. */
@LDLRegisterClient(name = "vfx_groups", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxGroupsScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "vfx").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("every use has values of its own", VfxGroupsScenario::values)
                .step("in every kind of section", VfxGroupsScenario::everywhere)
                .step("what it is given stays the same all through it", VfxGroupsScenario::before)
                .step("random numbers", VfxGroupsScenario::randomNumbers)
                .step("one in another", VfxGroupsScenario::nested)
                .step("meshes are given, too", VfxGroupsScenario::meshes)
                .step("what comes last in a step", VfxGroupsScenario::endings)
                .step("switched off", VfxGroupsScenario::switchedOff)
                .step("what does not work says so", VfxGroupsScenario::mistakes)
                .step("inputs that change", VfxGroupsScenario::inputsChange)
                .step("out of the library", VfxGroupsScenario::library)
                .step("code from elsewhere that does not build", VfxGroupsScenario::foreignCode)
                .step("packed and unpacked", VfxGroupsScenario::packing)
                .step("packed within another", VfxGroupsScenario::packedWithin)
                .step("unpacked with what it is given", VfxGroupsScenario::unpacking)
                .step("copies bring their groups along", VfxGroupsScenario::copies)
                .step("into the library and back", VfxGroupsScenario::publishing)
                .step("saved and read", VfxGroupsScenario::saved)
                .teardown("no graphs", ctx -> VfxTest.clean());
    }

    // ---- making them -------------------------------------------------------------------------

    /** Adds {@code amount} to the size, 0.25 unless told. */
    private static Group grow(VFXGraph graph) {
        var group = new GroupEdits(graph).create("grow", new Vector2f());
        var size = adding(graph, group.model());
        graph.connect(input(graph, "amount", "Float", 0.25f), GroupInputNode.VALUE, size, "value");
        return group;
    }

    private static NodeModel adding(VFXGraph graph, ContextNodeModel section) {
        var size = graph.addBlock(section, SetAttributeBlock.Size.class);
        VFXGraph.setOption(size, Composition.OPTION, Composition.ADD);
        return size;
    }

    private static NodeModel input(VFXGraph graph, String name, String type, Object value) {
        var node = graph.addNode(GroupInputNode.class, 0, 0);
        VFXGraph.setOption(node, GroupInputNode.NAME, name);
        VFXGraph.setOption(node, GroupInputNode.TYPE, type);
        if (value != null) VFXGraph.setInput(node, GroupInputNode.DEFAULT, value);
        return node;
    }

    private static BlockNodeModel use(Group group, ContextNodeModel section) {
        return new GroupEdits(VFXGraph.of(section)).use(group, section, -1);
    }

    private static VfxGraphs one(VFXGraph graph) {
        return new VfxGraphs(graph).capacity(16).burst(1).start(SetAttributeBlock.Size.class, 1f).start(SetAttributeBlock.Lifetime.class, 100f);
    }

    private static List<VfxSim.Particle> run(Consumer<VFXGraph> build, double seconds) {
        try (var sim = new VfxSim(build)) {
            return sim.run(seconds).particles();
        }
    }

    private static void near(TestContext ctx, String what, double expected, double got) {
        ctx.check(what, Math.abs(expected - got) < 1e-4, expected, got);
    }

    private static List<String> errors(VFXGraph graph) {
        return VFXCompiler.compile(graph).errors().stream().map(error -> error.reason() == null ? error.message() : error.reason().getString()).toList();
    }

    // ---- what they do ------------------------------------------------------------------------

    private static void values(TestContext ctx) {
        var particles = run(graph -> {
            var system = one(graph);
            var group = grow(graph);
            use(group, system.initialize);
            VFXGraph.setInput(use(group, system.initialize), "amount", 2f);
            var fed = use(group, system.initialize);
            var twice = graph.addNode(MultiplyNode.class, 0, 0);
            var age = graph.addNode(GetAttributeNode.class, 0, 0);
            VFXGraph.setOption(age, AttributeOption.ATTRIBUTE, "size");
            graph.connect(age, GetAttributeNode.VALUE, twice, "a");
            VFXGraph.setInput(twice, "b", 2f);
            graph.connect(twice, "out", fed, "amount");
        }, 0.05);
        near(ctx, "added one after the other", (1 + 0.25 + 2) * 3, particles.getFirst().get("size"));
    }

    private static void everywhere(TestContext ctx) {
        var made = new VfxGraphs[1];
        var graph = new VFXGraph(false);
        var system = made[0] = one(graph);
        graph.graphModel.deleteNodes(List.of(system.spawn), true, true);
        var spawn = graph.addContext(SpawnContext.class, 0, 0);
        graph.flow(spawn, system.initialize);
        var start = new GroupEdits(graph).create("start", new Vector2f());
        graph.connect(input(graph, "count", "Float", 1f), GroupInputNode.VALUE, graph.addBlock(start.model(), SpawnBurstBlock.class), "count");
        VFXGraph.setInput(use(start, spawn), "count", 5f);
        var group = grow(graph);
        use(group, system.initialize);
        use(group, system.update);
        use(group, system.output);
        var stage = system.stage(2);
        use(group, stage);
        equal(ctx, "no errors", List.of(), errors(graph));
        try (var sim = new VfxSim(copy -> copy.graphModel.deserializeNBT(Platform.getFrozenRegistry(),
                graph.graphModel.serializeNBT(Platform.getFrozenRegistry())))) {
            var particles = sim.run(0.05).particles();
            equal(ctx, "born", 5, particles.size());
            near(ctx, "at birth, in the update and twice in the stage", 1 + 0.25 * 4, particles.getFirst().get("size"));
            ctx.check("the output grows them once more", sim.program.systems().getFirst().system().outputs().getFirst().kernel().glsl().contains("0.25"));
        }
    }

    private static void before(TestContext ctx) {
        var particles = run(graph -> {
            var system = one(graph);
            var group = new GroupEdits(graph).create("swap", new Vector2f());
            VFXGraph.setInput(graph.addBlock(group.model(), SetAttributeBlock.Size.class), "value", 7f);
            graph.connect(input(graph, "was", "Float", 0f), GroupInputNode.VALUE, graph.addBlock(group.model(), SetAttributeBlock.Alpha.class), "value");
            var use = use(group, system.initialize);
            var size = graph.addNode(GetAttributeNode.class, 0, 0);
            VFXGraph.setOption(size, AttributeOption.ATTRIBUTE, "size");
            graph.connect(size, GetAttributeNode.VALUE, use, "was");
        }, 0.05);
        near(ctx, "size", 7, particles.getFirst().get("size"));
        near(ctx, "the size before", 1, particles.getFirst().get("color", 3));
    }

    private static void randomNumbers(TestContext ctx) {
        var particles = run(graph -> {
            var system = one(graph);
            var group = new GroupEdits(graph).create("dice", new Vector2f());
            var random = graph.addNode(RandomNode.class, 0, 0);
            graph.connect(random, "value", graph.addBlock(group.model(), SetAttributeBlock.Any.class), "value");
            var block = group.model().getBlocks().getFirst();
            VFXGraph.setOption(block, AttributeOption.ATTRIBUTE, "alpha");
            use(group, system.initialize);
            graph.connect(attribute(graph, "alpha"), GetAttributeNode.VALUE, setting(graph, system.initialize, "mass"), "value");
            use(group, system.initialize);
            // one number, given to two modules
            var given = new GroupEdits(graph).create("given", new Vector2f());
            var number = input(graph, "number", "Float", 0f);
            graph.connect(number, GroupInputNode.VALUE, setting(graph, given.model(), "size"), "value");
            graph.connect(number, GroupInputNode.VALUE, setting(graph, given.model(), "texIndex"), "value");
            graph.connect(graph.addNode(RandomNode.class, 0, 0), "value", use(given, system.initialize), "number");
            // so that they are kept
            graph.connect(attribute(graph, "mass"), GetAttributeNode.VALUE, setting(graph, system.update, "mass"), "value");
        }, 0.05);
        var it = particles.getFirst();
        ctx.check("another for every use", Math.abs(it.get("color", 3) - it.get("mass")) > 1e-5, "two numbers", it.get("color", 3) + " and " + it.get("mass"));
        near(ctx, "but one that is given is one", it.get("size"), it.get("texIndex"));
    }

    private static NodeModel attribute(VFXGraph graph, String name) {
        var node = graph.addNode(GetAttributeNode.class, 0, 0);
        VFXGraph.setOption(node, AttributeOption.ATTRIBUTE, name);
        return node;
    }

    private static NodeModel setting(VFXGraph graph, ContextNodeModel section, String name) {
        var block = graph.addBlock(section, SetAttributeBlock.Any.class);
        VFXGraph.setOption(block, AttributeOption.ATTRIBUTE, name);
        return block;
    }

    private static void nested(TestContext ctx) {
        var particles = run(graph -> {
            var system = one(graph);
            var inner = grow(graph);
            var outer = new GroupEdits(graph).create("twice", new Vector2f());
            var by = input(graph, "by", "Float", 0.5f);
            graph.connect(by, GroupInputNode.VALUE, use(inner, outer.model()), "amount");
            graph.connect(by, GroupInputNode.VALUE, use(inner, outer.model()), "amount");
            // the same name means something else in there
            use(inner, outer.model());
            VFXGraph.setInput(use(new Group(null, graph, outer.model()), system.initialize), "by", 3f);
        }, 0.05);
        near(ctx, "size", 1 + 3 + 3 + 0.25, particles.getFirst().get("size"));
    }

    private static void meshes(TestContext ctx) {
        var graph = new VFXGraph(false);
        var system = one(graph);
        var group = new GroupEdits(graph).create("on a mesh", new Vector2f());
        var node = input(graph, "mesh", "Mesh", null);
        graph.connect(node, GroupInputNode.VALUE, graph.addBlock(group.model(), PositionMeshBlock.class), "mesh");
        var outer = new GroupEdits(graph).create("around", new Vector2f());
        graph.connect(input(graph, "shape", "Mesh", null), GroupInputNode.VALUE, use(group, outer.model()), "mesh");
        var use = use(new Group(null, graph, outer.model()), system.initialize);
        equal(ctx, "it asks for a mesh", List.of(new GroupRef.Input("shape", "Mesh")), ((GroupBlock) VFXGraph.nodeOf(use)).ref().inputs());
        equal(ctx, "no errors", List.of(), errors(graph));
        ctx.check("nothing to set", VFXCompiler.compile(graph).objects().isEmpty());
        graph.expose("body", VFXTypes.MESH, new MeshValue(new JsonModelSource()), use, "shape");
        equal(ctx, "or what the user of the effect chooses", Set.of("body"), VFXCompiler.compile(graph).objects());
    }

    private static void endings(TestContext ctx) {
        int[] born = new int[2];
        for (int packed = 0; packed < 2; packed++) {
            boolean pack = packed == 1;
            try (var sim = new VfxSim(graph -> {
                var first = new VfxGraphs(graph).capacity(16).burst(4).start(SetAttributeBlock.Lifetime.class, 0.2f);
                var second = new VfxGraphs(graph).capacity(64).start(SetAttributeBlock.Lifetime.class, 100f);
                VFXGraph.setInput(first.trigger(TriggerBlock.DEATH, second), "count", 3);
                first.each(GravityBlock.class);
                if (pack) new GroupEdits(graph).pack(first.update.getBlocks(), "end", new Vector2f());
            })) {
                born[packed] = sim.run(0.5).particles(1).size();
            }
        }
        equal(ctx, "born of those that died", List.of(12, 12), List.of(born[0], born[1]));
    }

    private static void switchedOff(TestContext ctx) {
        for (var part : List.of("the use", "the group", "a module")) {
            var particles = run(graph -> {
                var system = one(graph);
                var group = grow(graph);
                var use = use(group, system.initialize);
                switch (part) {
                    case "the use" -> use.setState(ModelState.DISABLED);
                    case "the group" -> group.model().setState(ModelState.DISABLED);
                    default -> group.model().getBlocks().getFirst().setState(ModelState.DISABLED);
                }
                ctx.check("it keeps its input without " + part, use.getInputsById().containsKey("amount"));
            }, 0.05);
            near(ctx, part + " switched off", 1, particles.getFirst().get("size"));
        }
    }

    private static void mistakes(TestContext ctx) {
        var graph = new VFXGraph(false);
        var system = one(graph);
        var group = grow(graph);
        var use = use(group, system.initialize);
        graph.graphModel.deleteNodes(List.of(group.model()), true, true);
        expect(ctx, "gone", graph, use, "vfx.error.no_group", "grow");
        ctx.check("it keeps its input", use.getInputsById().containsKey("amount"));

        graph = new VFXGraph(false);
        system = one(graph);
        group = new GroupEdits(graph).create("falls", new Vector2f());
        graph.addBlock(group.model(), GravityBlock.class);
        use = use(group, system.update);
        equal(ctx, "gravity in an update", List.of(), errors(graph));
        ctx.check("does not go into a spawner", !VFXEdits.fits(use, system.spawn) && VFXEdits.fits(use, system.update) && !VFXEdits.fits(use, system.initialize));
        var wrong = graph.addBlock(system.initialize, GroupBlock.class);
        GroupEdits.point(wrong, group);
        expect(ctx, "in the wrong place", graph, wrong, "vfx.error.group_place",
                VFXGraph.nodeOf(group.model().getBlocks().getFirst()).getDisplayName().getString(), VFXContext.of(system.initialize).getDisplayName().getString());

        VFXGraph.setOption(group.model(), GroupContext.USED_IN, GroupContext.OUTPUT);
        graph.graphModel.deleteNodes(List.of(wrong), true, true);
        expect(ctx, "not meant for this", graph, use, "vfx.error.group_stage", "falls", VFXContext.of(system.update).getDisplayName().getString());
        ctx.check("nor offered there", !VFXEdits.fits(use, system.update));
        ctx.check("nor does it take what cannot be where it is meant to be", !VFXGroups.takes(VFXContext.of(group.model()), graph.addBlock(system.update, GravityBlock.class)));
        VFXGraph.setOption(group.model(), GroupContext.USED_IN, GroupContext.UPDATE);
        equal(ctx, "meant for this", List.of(), errors(graph));

        graph = new VFXGraph(false);
        system = one(graph);
        group = grow(graph);
        var other = new GroupEdits(graph).create("other", new Vector2f());
        use(group, other.model());
        ctx.check("two that use each other are not offered", !VFXEdits.fits(use(other, system.initialize), group.model()));
        var loop = graph.addBlock(group.model(), GroupBlock.class);
        GroupEdits.point(loop, new Group(null, graph, other.model()));
        expect(ctx, "in itself", graph, null, "vfx.error.group_in_itself", "other");

        graph = new VFXGraph(false);
        system = one(graph);
        group = new GroupEdits(graph).create("mixed", new Vector2f());
        graph.addBlock(group.model(), GravityBlock.class);
        ctx.check("a spawn module does not go with gravity", !VFXGroups.takes(VFXContext.of(group.model()), graph.addBlock(system.spawn, SpawnRateBlock.class)));
        equal(ctx, "an unused one is fine", List.of(), VFXCompiler.checkUnusedGroups(graph));
        graph.addBlock(group.model(), SpawnRateBlock.class);
        equal(ctx, "one of two minds is not", List.of(Component.translatable("vfx.error.group_mixed")),
                VFXCompiler.checkUnusedGroups(graph).stream().map(error -> error.reason()).toList());

        graph = new VFXGraph(false);
        one(graph);
        group = new GroupEdits(graph).create("broken", new Vector2f());
        var code = graph.addBlock(group.model(), CustomBlock.class);
        VFXGraph.setOption(code, CustomBlock.SPEC, ExpressionNode.toJson(new ExpressionNode.ExpressionSpec(List.of(), List.of(), "}")));
        equal(ctx, "the mistakes of one nothing uses", List.of(code.getUid()), VFXCompiler.checkUnusedGroups(graph).stream().map(error -> error.nodeUid()).toList());
        equal(ctx, "do not keep the rest from playing", List.of(), errors(graph));
    }

    private static void expect(TestContext ctx, String what, VFXGraph graph, NodeModel node, String key, Object... args) {
        var errors = VFXCompiler.compile(graph).errors();
        equal(ctx, what, List.of(Component.translatable(key, args).getString()),
                errors.stream().map(error -> error.reason().getString()).toList());
        if (node != null && !errors.isEmpty()) equal(ctx, what + ": where", node.getUid(), errors.getFirst().nodeUid());
    }

    private static void inputsChange(TestContext ctx) {
        var graph = new VFXGraph(false);
        var system = one(graph);
        var group = grow(graph);
        var given = use(group, system.initialize);
        VFXGraph.setInput(given, "amount", 2f);
        var wired = use(group, system.initialize);
        var random = graph.addNode(RandomNode.class, 0, 0);
        graph.connect(random, "value", wired, "amount");
        var edits = new GroupEdits(graph);
        ctx.check("nothing to do", !edits.sync());
        var node = group.inputs().get("amount");
        VFXGraph.setOption(node, GroupInputNode.NAME, "by");
        ctx.check("another name", edits.sync());
        equal(ctx, "for the same value", 2f, given.getInputsById().get("by").getEmbeddedValue().getValue());
        ctx.check("and wire", VFXOutline.sourceOf(wired.getInputsById().get("by")) == random.getOutputsById().get("value"));
        ctx.check("nothing is left of the old one", !wired.getInputsById().containsKey("amount") && !given.getInputsById().containsKey("amount"));

        var second = adding(graph, group.model());
        graph.connect(input(graph, "more", "Float", 0.75f), GroupInputNode.VALUE, second, "value");
        edits.sync();
        equal(ctx, "in the order they are used in", List.of("by", "more"), new ArrayList<>(group.inputs().keySet()));
        equal(ctx, "a new one starts with its default", 0.75f, given.getInputsById().get("more").getEmbeddedValue().getValue());
        equal(ctx, "the other keeps what it was given", 2f, given.getInputsById().get("by").getEmbeddedValue().getValue());

        VFXGraph.setOption(node, GroupInputNode.TYPE, "Vec3");
        edits.sync();
        equal(ctx, "of another kind", RenderTypeGraphTypes.VEC3, given.getInputsById().get("by").getDataTypeHandle());
        equal(ctx, "and it builds", List.of(), errors(graph));
        new VFXEdits(graph).remove(List.of((AbstractNodeModel) second));
        edits.sync();
        equal(ctx, "one that is not asked for any more", List.of("by"), ((GroupBlock) VFXGraph.nodeOf(given)).ref().inputs().stream().map(GroupRef.Input::name).toList());
        VFXGraph.setOption(node, GroupInputNode.NAME, " ");
        ctx.check("one without a name is nothing to give", group.inputs().isEmpty());
        equal(ctx, "but still a value", List.of(), errors(graph));
    }

    // ---- the library -------------------------------------------------------------------------

    private static IResourcePath growing(float amount) {
        return growing(amount, "amount");
    }

    private static IResourcePath growing(float amount, String input) {
        return VfxTest.graph("groups_library", graph -> {
            var group = grow(graph);
            VFXGraph.setOption(group.inputs().get("amount"), GroupInputNode.NAME, input);
            VFXGraph.setInput(group.inputs().get(input), GroupInputNode.DEFAULT, amount);
            // nobody can set this from another graph
            graph.expose("wind", TypeHandles.FLOAT, 0.5f, adding(graph, group.model()), "value");
            // and one of its own, in the group that is used
            var inner = new GroupEdits(graph).create("inner", new Vector2f());
            VFXGraph.setInput(adding(graph, inner.model()), "value", 0.125f);
            use(inner, group.model());
        });
    }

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

    private static void library(TestContext ctx) {
        var library = growing(0.25f);
        ctx.check("it is listed", VFXGroups.library().get(library).stream().map(Group::name).toList().equals(List.of("grow", "inner")));
        var path = VfxTest.graph("groups_user", graph -> {
            var system = one(graph);
            var group = VFXGroups.in(library).getFirst();
            use(group, system.initialize);
            VFXGraph.setInput(use(group, system.initialize), "amount", 2f);
        });
        near(ctx, "size", 1 + 0.25 + 2 + 2 * (0.5 + 0.125), size(path));
        ctx.check("it keeps its variables to itself", !VFXPrograms.get(path).program().compiled().uses("wind"));
        var entry = VFXPrograms.get(path);
        ctx.check("built once", VFXPrograms.get(path) == entry);

        growing(4f);
        ctx.check("built anew once it is saved", VFXPrograms.get(path) != entry);
        near(ctx, "a value that was set stays", 1 + 0.25 + 2 + 2 * (0.5 + 0.125), size(path));

        growing(0.25f, "more");
        near(ctx, "the input has another name, and who uses it was not saved since", 1 + 0.25 + 2 + 2 * (0.5 + 0.125), size(path));
        growing(4f);
        near(ctx, "and back", 1 + 0.25 + 2 + 2 * (0.5 + 0.125), size(path));

        // under a new id, as one made anew has
        VfxTest.graph("groups_library", graph -> VFXGraph.setInput(adding(graph, new GroupEdits(graph).create("grow", new Vector2f()).model()), "value", 0.0625f));
        near(ctx, "found by its name", 1 + 2 * 0.0625, size(path));

        VfxTest.remove("groups_library");
        equal(ctx, "missing", List.of(Component.translatable("vfx.error.no_group", "grow").getString()),
                errors(VFXPrograms.get(path).graph()).stream().distinct().toList());
        ctx.check("nothing plays", VFXPrograms.get(path).program().systems().isEmpty());
        growing(0.25f);
        ctx.check("and there again", VFXPrograms.get(path).program().problems().isEmpty());
    }

    private static void foreignCode(TestContext ctx) {
        Consumer<VFXGraph> broken = graph -> {
            var group = new GroupEdits(graph).create("code", new Vector2f());
            VFXGraph.setOption(graph.addBlock(group.model(), CustomBlock.class), CustomBlock.SPEC,
                    ExpressionNode.toJson(new ExpressionNode.ExpressionSpec(List.of(), List.of(new ExpressionNode.PortSpec("size", "FLOAT")), "size = nothing;")));
        };
        var library = VfxTest.graph("groups_code", broken);
        var graph = new VFXGraph(false);
        var use = use(VFXGroups.in(library).getFirst(), one(graph).initialize);
        var problems = VFXPrograms.build(graph).program().problems();
        equal(ctx, "one problem", 1, problems.size());
        equal(ctx, "of who uses it", use.getUid(), problems.getFirst().node());

        graph = new VFXGraph(false);
        broken.accept(graph);
        var group = VFXGroups.in(null, graph).getFirst();
        use(group, one(graph).initialize);
        problems = VFXPrograms.build(graph).program().problems();
        equal(ctx, "or of the module itself where that is in the graph", group.model().getBlocks().getFirst().getUid(), problems.getFirst().node());

        library = VfxTest.graph("groups_trigger", with -> {
            var other = one(with);
            var ends = new GroupEdits(with).create("sets off", new Vector2f());
            with.connect(with.addBlock(ends.model(), TriggerBlock.class), TriggerBlock.EVENT, other.initialize, VFXContext.FLOW_IN);
        });
        graph = new VFXGraph(false);
        use = use(VFXGroups.in(library).getFirst(), one(graph).update);
        var errors = VFXCompiler.compile(graph).errors();
        equal(ctx, "what it would set off is not here", List.of(use.getUid()), errors.stream().map(error -> error.nodeUid()).toList());
        ctx.check("with the name of the group", errors.getFirst().reason().getString().startsWith("sets off"), "sets off ...", errors.getFirst().reason().getString());
    }

    // ---- editing -----------------------------------------------------------------------------

    private static VfxGraphs falling(VFXGraph graph) {
        var system = one(graph).start(SetAttributeBlock.Velocity.class, new Vector3f(3, 4, 5));
        VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -2, 0));
        VFXGraph.setInput(system.each(DragBlock.class), "drag", 0.5f);
        var size = system.each(SetAttributeBlock.Size.class);
        graph.connect(attribute(graph, "age"), GetAttributeNode.VALUE, size, "value");
        return system;
    }

    private static String shown(List<VfxSim.Particle> particles) {
        var it = particles.getFirst();
        return Arrays.toString(it.values().get("position")) + Arrays.toString(it.values().get("velocity")) + it.get("size");
    }

    /** Within a group: what that is asked for stays its own. */
    private static void packedWithin(TestContext ctx) {
        var graph = new VFXGraph(false);
        var system = one(graph);
        var outer = new GroupEdits(graph).create("outer", new Vector2f());
        var twice = graph.addNode(MultiplyNode.class, 0, 0);
        var amount = input(graph, "amount", "Float", 0.25f);
        graph.connect(amount, GroupInputNode.VALUE, twice, "a");
        VFXGraph.setInput(twice, "b", 2f);
        // what it starts from is worked out, from something another module takes as well
        var shared = graph.addNode(MultiplyNode.class, 0, 0);
        VFXGraph.setInput(shared, "a", 0.5f);
        VFXGraph.setInput(shared, "b", 0.5f);
        var start = graph.addNode(MultiplyNode.class, 0, 0);
        graph.connect(shared, "out", start, "a");
        VFXGraph.setInput(start, "b", 1f);
        graph.connect(start, "out", amount, GroupInputNode.DEFAULT);
        var module = (BlockNodeModel) adding(graph, outer.model());
        graph.connect(twice, "out", module, "value");
        graph.connect(shared, "out", adding(graph, outer.model()), "value");
        VFXGraph.setInput(use(outer, system.initialize), "amount", 3f);
        near(ctx, "before", 1 + 6 + 0.25, size(VfxTest.save("groups_within", graph)));
        var use = new GroupEdits(graph).pack(List.of(module), "inner", new Vector2f());
        new GroupEdits(graph).sync();
        equal(ctx, "the outer one is asked for it", List.of("amount"), new ArrayList<>(outer.inputs().keySet()));
        equal(ctx, "and asks the other", List.of("amount"), new ArrayList<>(VFXGroups.of(use).inputs().keySet()));
        equal(ctx, "no errors", List.of(), errors(graph));
        near(ctx, "after", 1 + 6 + 0.25, size(VfxTest.save("groups_within", graph)));
    }

    private static void packing(TestContext ctx) {
        var plain = shown(run(VfxGroupsScenario::falling, 1));
        var system = new VfxGraphs[1];
        equal(ctx, "packed it does the same", plain, shown(run(graph -> {
            system[0] = falling(graph);
            var blocks = system[0].update.getBlocks();
            var use = new GroupEdits(graph).pack(List.of(blocks.get(2), blocks.get(1)), "pull", new Vector2f(300, 0));
            equal(ctx, "in its place", List.of(blocks.getFirst(), use), system[0].update.getBlocks());
            equal(ctx, "in their order", List.of(DragBlock.class, SetAttributeBlock.Size.class),
                    VFXGroups.of(use).model().getBlocks().stream().map(block -> (Object) VFXGraph.nodeOf(block).getClass()).toList());
            equal(ctx, "nothing to ask for", 0, VFXGroups.of(use).inputs().size());
        }, 1)));
        equal(ctx, "and unpacked again", plain, shown(run(graph -> {
            system[0] = falling(graph);
            var edits = new GroupEdits(graph);
            var use = edits.pack(List.copyOf(system[0].update.getBlocks()), "all", new Vector2f(300, 0));
            var modules = edits.unpack(use);
            equal(ctx, "all three", 3, modules.size());
            equal(ctx, "where it was", modules, system[0].update.getBlocks());
        }, 1)));

        // a value that modules on both sides take
        var graph = new VFXGraph(false);
        var made = one(graph);
        var twice = graph.addNode(MultiplyNode.class, 0, 0);
        VFXGraph.setInput(twice, "a", 1.5f);
        VFXGraph.setInput(twice, "b", 2f);
        var random = graph.addNode(RandomNode.class, 0, 0);
        random.setName("luck");
        var in = (BlockNodeModel) made.each(SetAttributeBlock.Alpha.class);
        var out = (BlockNodeModel) made.each(SetAttributeBlock.Size.class);
        graph.connect(random, "value", in, "value");
        graph.connect(random, "value", out, "value");
        var use = new GroupEdits(graph).pack(List.of(in), "side", new Vector2f());
        equal(ctx, "is asked for", List.of("luck"), new ArrayList<>(VFXGroups.of(use).inputs().keySet()));
        ctx.check("and given", VFXOutline.sourceOf(use.getInputsById().get("luck")).getNodeModel() == random);
        try (var sim = new VfxSim(copy -> copy.graphModel.deserializeNBT(Platform.getFrozenRegistry(),
                graph.graphModel.serializeNBT(Platform.getFrozenRegistry())))) {
            var it = sim.run(0.05).particles().getFirst();
            near(ctx, "one number for both", it.get("size"), it.get("color", 3));
        }
    }

    private static void unpacking(TestContext ctx) {
        var graph = new VFXGraph(false);
        var system = one(graph);
        var group = new GroupEdits(graph).create("push", new Vector2f());
        var amount = input(graph, "amount", "Float", 0.25f);
        graph.connect(amount, GroupInputNode.VALUE, adding(graph, group.model()), "value");
        var speed = graph.addBlock(group.model(), SetAttributeBlock.Velocity.class);
        graph.connect(amount, GroupInputNode.VALUE, speed, "value");
        var scale = graph.addBlock(group.model(), SetAttributeBlock.Alpha.class);
        graph.connect(input(graph, "alpha", "Float", 0.5f), GroupInputNode.VALUE, scale, "value");
        var use = use(group, system.initialize);
        VFXGraph.setInput(use, "amount", 2f);
        graph.connect(graph.addNode(RandomNode.class, 0, 0), "value", use, "alpha");
        var source = VFXOutline.sourceOf(use.getInputsById().get("alpha"));
        int before = group.model().getBlockCount();
        var modules = new GroupEdits(graph).unpack(use);
        equal(ctx, "the group stays as it is", before, group.model().getBlockCount());
        equal(ctx, "its inputs, too", List.of("amount", "alpha"), new ArrayList<>(group.inputs().keySet()));
        equal(ctx, "a number is written down", 2f, modules.get(0).getInputsById().get("value").getEmbeddedValue().getValue());
        ctx.check("a wire is a wire", VFXOutline.sourceOf(modules.get(2).getInputsById().get("value")) == source);
        try (var sim = new VfxSim(copy -> copy.graphModel.deserializeNBT(Platform.getFrozenRegistry(),
                graph.graphModel.serializeNBT(Platform.getFrozenRegistry())))) {
            var it = sim.run(0.05).particles().getFirst();
            near(ctx, "size", 3, it.get("size"));
            near(ctx, "a number taken for a vector", 2, it.get("velocity", 2));
        }

        var library = growing(0.25f);
        graph.graphModel.deleteNodes(List.of(group.model()), true, true);
        var foreign = use(VFXGroups.in(library).getFirst(), system.initialize);
        var taken = new GroupEdits(graph).unpack(foreign);
        equal(ctx, "one of the library", 3, taken.size());
        equal(ctx, "what is in it goes on being the library's", library, ((GroupBlock) VFXGraph.nodeOf(taken.get(2))).ref().vfxGraph());
        equal(ctx, "no errors", List.of(), errors(graph));
    }

    private static void copies(TestContext ctx) {
        var graph = new VFXGraph(false);
        var system = one(graph);
        var inner = grow(graph);
        var outer = new GroupEdits(graph).create("outer", new Vector2f());
        use(inner, outer.model());
        var use = use(new Group(null, graph, outer.model()), system.initialize);

        var other = new VFXGraph(false);
        var there = one(other);
        var copy = new VFXEdits(graph).copyModules(List.of(use));
        var pasted = new VFXEdits(other).pasteModules(copy, there.initialize, -1);
        equal(ctx, "the module", 1, pasted.size());
        equal(ctx, "with both groups", List.of("outer", "grow"), names(other));
        equal(ctx, "that work", List.of(), errors(other));
        ctx.check("of its own", VFXGroups.of(pasted.getFirst()).graph() == other);
        new VFXEdits(other).pasteModules(copy, there.initialize, -1);
        equal(ctx, "only once", 2, names(other).size());

        var different = new VFXGraph(false);
        var group = new GroupEdits(different).create("outer", new Vector2f());
        different.connect(input(different, "own", "Float", 0f), GroupInputNode.VALUE, adding(different, group.model()), "value");
        var into = new VFXEdits(different).pasteEmitters(new VFXEdits(graph).copy(VFXOutline.of(graph).emitters()), null, null);
        equal(ctx, "another of that name is not taken for it", List.of("outer", "outer 2", "grow"), names(different));
        equal(ctx, "by an emitter either", "outer 2", VFXGroups.of(into.getFirst().getBlocks().getLast()).name());

        var again = new VFXEdits(graph).pasteSections(new VFXEdits(graph).copySections(List.of(outer.model())), null, new Vector2f());
        equal(ctx, "a copy of a group has a name of its own", "outer 2", ((GroupContext) VFXContext.of(again.getFirst())).name());
        ctx.check("and is not the one that is used", VFXGroups.of(use).model() == outer.model());
        equal(ctx, "nothing comes along that is there", 3, names(graph).size());
    }

    private static List<String> names(VFXGraph graph) {
        return VFXGroups.in(null, graph).stream().map(Group::name).toList();
    }

    private static void publishing(TestContext ctx) {
        var graph = new VFXGraph(false);
        var system = one(graph);
        var inner = grow(graph);
        var group = new GroupEdits(graph).create("wind", new Vector2f());
        var fed = use(inner, group.model());
        graph.expose("strength", TypeHandles.FLOAT, 0.5f, adding(graph, inner.model()), "value");
        graph.expose("base", TypeHandles.FLOAT, 2f, fed, "amount");
        use(group, system.initialize);
        var here = VFXCompiler.compile(graph);
        ctx.check("both can be set", here.uses("strength") && here.uses("base"));

        var library = GroupEdits.alone(group);
        equal(ctx, "what is saved", List.of("wind", "grow"), names(library));
        equal(ctx, "asks for them", Set.of("base", "strength"), VFXGroups.in(null, library).getFirst().inputs().keySet());
        ctx.check("and has no variables", library.graphModel.getGraphVariableModels().stream().noneMatch(Objects::nonNull));
        var path = VfxTest.save("groups_published", library);
        new GroupEdits(graph).replace(group, path);
        equal(ctx, "the graph has the rest", List.of("grow"), names(graph));
        equal(ctx, "no errors", List.of(), errors(graph));
        var now = VFXCompiler.compile(graph);
        ctx.check("both can still be set", now.uses("strength") && now.uses("base"));
        near(ctx, "size", 1 + 2 + 0.5, size(VfxTest.save("groups_after", graph)));

        var use = (BlockNodeModel) system.initialize.getBlocks().getLast();
        var own = new GroupEdits(graph).bring(use, new Vector2f());
        ctx.check("and back", VFXGroups.of(use).model() == own.model() && own.graph() == graph);
        equal(ctx, "still no errors", List.of(), errors(graph));
        near(ctx, "size", 1 + 2 + 0.5, size(VfxTest.save("groups_after", graph)));
    }

    private static void saved(TestContext ctx) {
        var path = growing(0.25f);
        var graph = new VFXGraph(false);
        var use = use(VFXGroups.in(path).getFirst(), one(graph).initialize);
        VFXGraph.setInput(use, "amount", 9f);
        VfxTest.remove("groups_library");
        // without the group there
        var read = new VFXGraph(false);
        var registry = Platform.getFrozenRegistry();
        read.graphModel.deserializeNBT(registry, graph.graphModel.serializeNBT(registry));
        var block = (BlockNodeModel) read.graphModel.getModel(use.getUid());
        equal(ctx, "which one", ((GroupBlock) VFXGraph.nodeOf(use)).ref(), ((GroupBlock) VFXGraph.nodeOf(block)).ref());
        equal(ctx, "and what it is given", 9f, block.getInputsById().get("amount").getEmbeddedValue().getValue());
    }
}
