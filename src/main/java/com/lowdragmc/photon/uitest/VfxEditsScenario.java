package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.GraphElementModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.EmitterTemplates;
import com.lowdragmc.photon.client.vfx.graph.StableIds;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** What the editor makes of a graph and does to it, without the editor: what belongs where, moving, copying, deleting. */
@LDLRegisterClient(name = "vfx_edits", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditsScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("every node is worked on in one place", VfxEditsScenario::places)
                .step("who a shared computation belongs to", VfxEditsScenario::shared)
                .step("modules move", VfxEditsScenario::moving)
                .step("what fed a module goes with it", VfxEditsScenario::removing)
                .step("inputs take their value from elsewhere", VfxEditsScenario::feeding)
                .step("sections come in where they belong", VfxEditsScenario::sections)
                .step("what two emitters share stays with the other", VfxEditsScenario::sharing)
                .step("copies of emitters", VfxEditsScenario::copies)
                .step("copies of modules", VfxEditsScenario::moduleCopies)
                .step("copies of modules find their place", VfxEditsScenario::copiesFindTheirPlace)
                .step("copies keep their order", VfxEditsScenario::inOrder)
                .step("several things go at once", VfxEditsScenario::removingSeveral)
                .step("copies go to other graphs", VfxEditsScenario::elsewhere)
                .step("a section that is switched off is passed by", VfxEditsScenario::switchedOff)
                .step("one plays alone", VfxEditsScenario::alone)
                .step("nodes in a ring", VfxEditsScenario::ring)
                .step("Photon's own graphs are the same every time", VfxEditsScenario::sameEveryTime)
                .step("copies of what triggers", VfxEditsScenario::triggers)
                .step("templates begin where they are set off", VfxEditsScenario::startAtSource)
                .step("a trail for each particle", VfxEditsScenario::trails);
    }

    private static void sameEveryTime(TestContext ctx) {
        VFXPresets.all().forEach((name, preset) -> {
            var resource = VFXGraphResource.INSTANCE;
            var one = StableIds.of(resource.serializeGraphResource(preset.get()), name);
            var other = StableIds.of(resource.serializeGraphResource(preset.get()), name);
            ctx.check(name + " is", one.equals(other));
            var kernels = kernels(resource.deserializeGraphResource(one, null));
            ctx.check("so are the kernels of " + name, !kernels.isEmpty() && kernels.equals(kernels(resource.deserializeGraphResource(other, null))));
        });
    }

    private static List<String> kernels(VFXGraph graph) {
        var kernels = new ArrayList<String>();
        for (var system : VFXCompiler.compile(graph).systems()) {
            kernels.add(system.spawn().glsl());
            kernels.add(system.initialize().glsl());
            system.passes().forEach(pass -> kernels.add(pass.kernel().glsl()));
            system.outputs().forEach(output -> kernels.add(output.kernel().glsl()));
        }
        return kernels;
    }

    private static void places(TestContext ctx) {
        VFXPresets.all().forEach((name, preset) -> {
            var graph = preset.get();
            var outline = VFXOutline.of(graph);
            var shared = outline.shared();
            var known = new ArrayList<AbstractNodeModel>(shared.common());
            shared.own().values().forEach(known::addAll);
            var lost = new ArrayList<String>();
            for (var node : graph.graphModel.getNodeModels()) {
                if (node instanceof ContextNodeModel) continue;
                var at = outline.placeOf(node);
                boolean owned = at instanceof BlockNodeModel || at instanceof ContextNodeModel || known.contains(at)
                        || at == node && !VFXOutline.computes(node);
                if (!owned) lost.add(node.getTitle().getString());
            }
            ctx.check("all of " + name, lost.isEmpty(), "none lost", lost);
            ctx.check("nothing unused in " + name, shared.unused().isEmpty(), 0, shared.unused().size());
            var loose = outline.loose().stream().filter(section -> !(VFXContext.of(section) instanceof OutputEventContext)).toList();
            ctx.check("nothing loose in " + name, loose.isEmpty(), 0, loose.size());
        });
    }

    private static void shared(TestContext ctx) {
        var graph = VFXPresets.all().get("guardian").get();
        var outline = VFXOutline.of(graph);
        equal(ctx, "emitters", List.of("dust", "flames", "bolts", "wave", "smoke"), outline.emitters().stream().map(Emitter::name).toList());
        var shared = outline.shared();
        equal(ctx, "of the dust", 3, shared.of(outline.emitters().getFirst().initialize()).size());
        var pair = new VFXGraph(false);
        var rate = pair.node(MultiplyNode.class);
        for (int i = 0; i < 2; i++) pair.connect(rate.model(), "out", pair.system().spawn(SpawnRateBlock.class).model(), "rate");
        equal(ctx, "of several", List.of(rate.model()), VFXOutline.of(pair).shared().common());
        var homeward = module(outline.emitters().getFirst(), "Homeward");
        equal(ctx, "nodes behind a module", 3, outline.nodesOf(homeward).size());
        equal(ctx, "and what it shares", 3, outline.sharedBy(homeward).size());
    }

    private static void moving(TestContext ctx) {
        var made = new VfxGraphs(new VFXGraph(false));
        var graph = made.graph;
        var drag = graph.addBlock(made.update, DragBlock.class);
        var force = graph.addBlock(made.update, ForceBlock.class);
        var gravity = graph.addBlock(made.update, GravityBlock.class);
        var edits = new VFXEdits(graph);
        edits.move((BlockNodeModel) drag, made.update, 3);
        equal(ctx, "to the end", List.of(force, gravity, drag), blocks(made.update));
        edits.move((BlockNodeModel) drag, made.update, 0);
        equal(ctx, "to the start", List.of(drag, force, gravity), blocks(made.update));
        edits.move((BlockNodeModel) force, made.update, 1);
        equal(ctx, "to where it is", List.of(drag, force, gravity), blocks(made.update));
        edits.move((BlockNodeModel) force, made.update, 2);
        equal(ctx, "or right behind it", List.of(drag, force, gravity), blocks(made.update));

        var other = graph.system().named("other");
        var size = (BlockNodeModel) graph.addBlock(made.initialize, SetAttributeBlock.Size.class);
        VFXGraph.setInput(size, "value", 0.7f);
        size.setName("Tiny");
        var target = other.start(SetAttributeBlock.Lifetime.class).model();
        var section = ((BlockNodeModel) target).getContextNodeModel();
        var random = graph.addNode(RandomNode.class, -400, 0);
        graph.connect(random, "value", size, "value");
        var uid = size.getUid();
        var moved = edits.move(size, section, 0);
        equal(ctx, "to another emitter", List.of(moved, target), blocks(section));
        ctx.check("gone from the first", !blocks(made.initialize).contains(size) && made.initialize.getBlockCount() == 0);
        equal(ctx, "under its id", uid, moved.getUid());
        equal(ctx, "with its name", "Tiny", moved.getName());
        equal(ctx, "its value", 0.7f, moved.getInputsById().get("value").getEmbeddedValue().getValue());
        ctx.check("and its wire", VFXOutline.sourceOf(moved.getInputsById().get("value")) == random.getOutputsById().get("value"));
        ctx.check("the graph finds it", graph.graphModel.getModel(uid) == moved);
        ctx.check("not everything fits everywhere", !VFXEdits.fits((BlockNodeModel) drag, made.spawn) && VFXEdits.fits((BlockNodeModel) drag, made.update));
    }

    private static void removing(TestContext ctx) {
        var made = new VfxGraphs(new VFXGraph(false)).burst(1);
        var graph = made.graph;
        var clock = graph.addNode(EffectTimeNode.class, -900, 0);
        var ours = graph.addNode(MultiplyNode.class, -500, 0);
        var stray = graph.addNode(MultiplyNode.class, -500, 400);
        var first = (BlockNodeModel) graph.addBlock(made.update, SetAttributeBlock.Size.class);
        var second = (BlockNodeModel) graph.addBlock(made.update, SetAttributeBlock.Size.class);
        graph.connect(clock, "time", ours, "a");
        graph.connect(ours, "out", first, "value");
        graph.connect(clock, "time", second, "value");
        var edits = new VFXEdits(graph);
        edits.remove(List.of(first));
        var left = nodes(graph);
        ctx.check("what only it used is gone", !left.contains(ours));
        ctx.check("what is used elsewhere stays", left.contains(clock));
        ctx.check("and what was not in use before", left.contains(stray));
        edits.remove(List.of(second));
        ctx.check("until nobody uses it", !nodes(graph).contains(clock));

        var whole = VFXPresets.all().get("guardian").get();
        for (var emitter : VFXOutline.of(whole).emitters()) new VFXEdits(whole).remove(emitter);
        equal(ctx, "nothing is left of a graph without emitters", 0, whole.graphModel.getNodeModels().stream()
                .filter(node -> node != null).count());
    }

    private static void feeding(TestContext ctx) {
        var made = new VfxGraphs(new VFXGraph(false)).burst(1);
        var graph = made.graph;
        var size = graph.addBlock(made.update, SetAttributeBlock.Size.class);
        VFXGraph.setInput(size, "value", 0.3f);
        var input = size.getInputsById().get("value");
        var edits = new VFXEdits(graph);
        var random = graph.addNode(RandomNode.class, 0, 0);
        edits.feed(input, random.getOutputsById().get("value"));
        ctx.check("from a node", VFXOutline.sourceOf(input).getNodeModel() == random);
        var clock = graph.addNode(EffectTimeNode.class, 0, 0);
        edits.feed(input, clock.getOutputsById().get("time"));
        ctx.check("from another", VFXOutline.sourceOf(input).getNodeModel() == clock);
        ctx.check("the first is gone", !nodes(graph).contains(random));
        edits.release(input);
        ctx.check("and from none", VFXOutline.sourceOf(input) == null && !nodes(graph).contains(clock));
        equal(ctx, "what was set counts again", 0.3f, input.getEmbeddedValue().getValue());
    }

    private static void sections(TestContext ctx) {
        var graph = new VFXGraph(false);
        var system = graph.system().named("fire");
        system.spawn(SpawnRateBlock.class);
        var edits = new VFXEdits(graph);
        edits.add(emitter(graph, 0), MeshOutputContext.class);
        ctx.check("an output", emitter(graph, 0).outputs().size() == 1 && emitter(graph, 0).updates().isEmpty());
        var stage = edits.add(emitter(graph, 0), SimulationStageContext.class);
        equal(ctx, "a stage before it", List.of(stage), emitter(graph, 0).updates());
        var update = edits.add(emitter(graph, 0), UpdateContext.class);
        equal(ctx, "the update before the stage", List.of(update, stage), emitter(graph, 0).updates());
        var later = edits.add(emitter(graph, 0), SimulationStageContext.class);
        equal(ctx, "another stage behind it", List.of(update, stage, later), emitter(graph, 0).updates());
        ctx.check("what is drawn follows the last", feeds(later, emitter(graph, 0).outputs().getFirst()));
        edits.add(emitter(graph, 0), SpawnContext.class);
        equal(ctx, "a second way to spawn", 2, emitter(graph, 0).sources().size());
        ctx.check("it compiles", errors(graph).isEmpty(), "no error", errors(graph));

        ctx.check("a stage can go up", VFXEdits.canMove(emitter(graph, 0), later, -1));
        ctx.check("but not over the update", !VFXEdits.canMove(emitter(graph, 0), stage, -1) && !VFXEdits.canMove(emitter(graph, 0), update, 1));
        edits.move(emitter(graph, 0), later, -1);
        equal(ctx, "it does", List.of(update, later, stage), emitter(graph, 0).updates());
        ctx.check("what is drawn follows the other", feeds(stage, emitter(graph, 0).outputs().getFirst()));

        edits.remove(emitter(graph, 0), later);
        equal(ctx, "without it", List.of(update, stage), emitter(graph, 0).updates());
        edits.remove(emitter(graph, 0), stage);
        edits.remove(emitter(graph, 0), update);
        ctx.check("the output stays with its emitter", emitter(graph, 0).updates().isEmpty() && emitter(graph, 0).outputs().size() == 1);

        var loose = graph.addContext(UpdateContext.class, 900, 0);
        equal(ctx, "one that belongs to none", List.of(loose), VFXOutline.of(graph).loose());
        edits.attach(emitter(graph, 0), loose);
        equal(ctx, "until it is given to one", List.of(loose), emitter(graph, 0).updates());
        ctx.check("with nothing left over", VFXOutline.of(graph).loose().isEmpty());
        edits.remove(emitter(graph, 0), emitter(graph, 0).initialize());
        ctx.check("without its Initialize there is no emitter", VFXOutline.of(graph).emitters().isEmpty() && VFXOutline.of(graph).loose().isEmpty());
    }

    private static void sharing(TestContext ctx) {
        for (var gone : List.of("the emitter", "the section", "both emitters")) {
            var graph = new VFXGraph(false);
            VfxGraphs one = new VfxGraphs(graph).burst(1), other = new VfxGraphs(graph).burst(1);
            var edits = new VFXEdits(graph);
            edits.remove(emitter(graph, 1), other.output);
            graph.flow(other.update, one.output);
            graph.flow(one.spawn, other.initialize);
            equal(ctx, "the first has it", List.of(one.output), emitter(graph, 0).outputs());
            equal(ctx, "the other borrows both", List.of(one.spawn, one.output), emitter(graph, 1).borrowed());
            switch (gone) {
                case "the emitter" -> edits.remove(emitter(graph, 0));
                case "the section" -> {
                    edits.remove(emitter(graph, 0), one.output);
                    edits.remove(emitter(graph, 0), one.spawn);
                    equal(ctx, "the first is without", List.of(), emitter(graph, 0).outputs());
                    equal(ctx, "and nothing spawns it", List.of(), emitter(graph, 0).sources());
                }
                default -> edits.remove(List.of(one.initialize, other.initialize));
            }
            if (gone.equals("both emitters")) {
                ctx.check("nothing is left", nodes(graph).isEmpty(), 0, nodes(graph).size());
                continue;
            }
            var left = VFXOutline.of(graph).emitters().getLast();
            equal(ctx, "without " + gone + ", it draws for the other", List.of(one.output), left.outputs());
            ctx.check("and spawns for it", left.sources().contains(one.spawn));
            ctx.check("with nothing loose", VFXOutline.of(graph).loose().isEmpty());
            ctx.check("it compiles", errors(graph).isEmpty(), "no error", errors(graph));
        }
    }

    private static void copies(TestContext ctx) {
        var graph = VFXPresets.all().get("guardian").get();
        var edits = new VFXEdits(graph);
        var bolts = emitter(graph, 2);
        int before = nodes(graph).size(), common = VFXOutline.of(graph).shared().common().size();
        int owned = bolts.sections().size() + VFXOutline.of(graph).shared().of(bolts.initialize()).size();
        for (var section : bolts.sections()) for (var block : section.getBlocks()) owned += VFXOutline.of(graph).nodesOf(block).size();
        for (var node : VFXOutline.of(graph).shared().of(bolts.initialize())) owned += VFXOutline.of(graph).nodesOf(node).size();
        var pasted = edits.pasteEmitters(edits.copy(List.of(bolts)), new Vector2f(500, 700), null);
        var outline = VFXOutline.of(graph);
        equal(ctx, "one more", 6, outline.emitters().size());
        var copy = outline.emitters().stream().filter(emitter -> emitter.initialize() == pasted.getFirst()).findFirst().orElseThrow();
        equal(ctx, "under its own name", "bolts 2", copy.name());
        equal(ctx, "where it was put", new Vector2f(500, 700), copy.initialize().getPosition());
        equal(ctx, "with the same modules", titles(bolts), titles(copy));
        equal(ctx, "and what they are fed by", before + owned, nodes(graph).size());
        equal(ctx, "what others use too is not copied", common, outline.shared().common().size());
        ctx.check("it compiles", errors(graph).isEmpty(), "no error", errors(graph));
        edits.remove(copy);
        equal(ctx, "and goes without a trace", before, nodes(graph).size());
    }

    private static void moduleCopies(TestContext ctx) {
        var graph = VFXPresets.all().get("guardian").get();
        var edits = new VFXEdits(graph);
        var dust = emitter(graph, 0);
        var update = dust.updates().getFirst();
        int before = nodes(graph).size();
        var homeward = module(dust, "Homeward");
        var copy = edits.copyModules(List.of(homeward, module(dust, "Whirl")));
        var pasted = edits.pasteModules(copy, update, 0);
        equal(ctx, "in their order", List.of("Whirl", "Homeward"), pasted.stream().map(AbstractNodeModel::getName).toList());
        equal(ctx, "where they were put", pasted, blocks(update).subList(0, 2));
        equal(ctx, "what a copy computes", 3, VFXOutline.of(graph).nodesOf(pasted.get(1)).size());
        equal(ctx, "from the same shared values", VFXOutline.of(graph).sharedBy(homeward), VFXOutline.of(graph).sharedBy(pasted.get(1)));
        equal(ctx, "nothing stays of what carried them", 0, VFXOutline.of(graph).loose().size());
        equal(ctx, "no other nodes", before + 3 + VFXOutline.of(graph).nodesOf(pasted.get(0)).size(), nodes(graph).size());
        ctx.check("it compiles", errors(graph).isEmpty(), "no error", errors(graph));
        var nowhere = edits.pasteModules(copy, dust.sources().getFirst(), -1);
        ctx.check("nothing where they do not fit", nowhere.isEmpty() && VFXOutline.of(graph).loose().isEmpty());
        edits.remove(pasted);
        equal(ctx, "and they go without a trace", before, nodes(graph).size());
        var size = dust.initialize().getBlocks().getLast();
        var both = edits.pasteModules(edits.copyModules(List.of(homeward, size)), update, -1);
        equal(ctx, "from two sections, from top to bottom", Stream.of(size, homeward).map(block -> block.getTitle().getString()).toList(), both.stream().map(block -> block.getTitle().getString()).toList());
    }

    private static void copiesFindTheirPlace(TestContext ctx) {
        var graph = VFXPresets.all().get("guardian").get();
        var edits = new VFXEdits(graph);
        var from = emitter(graph, 0);
        var spawns = from.sources().getFirst().getBlocks().getFirst();
        var starts = from.initialize().getBlocks().getFirst();
        var moves = module(from, "Homeward");
        var draws = from.outputs().getFirst().getBlocks().getFirst();
        var copy = edits.copyModules(List.of(spawns, starts, moves, draws));
        var other = graph.system().named("other");
        other.spawn(SpawnRateBlock.class);
        other.output(MeshOutputContext.class);
        for (var update : VFXOutline.of(graph).emitters().getLast().updates()) edits.remove(VFXOutline.of(graph).emitters().getLast(), update);
        var into = VFXOutline.of(graph).emitters().getLast();
        var done = edits.pasteModules(copy, into, into.outputs().getFirst(), 0);
        var sections = done.modules().stream().map(module -> VFXContext.of(module.getContextNodeModel()).stage()).toList();
        ctx.check("each in the section of its kind", sections.contains(VFXStage.SPAWN) && sections.contains(VFXStage.INITIALIZE), "Spawn and Initialize", sections);
        equal(ctx, "what is about sprites is not one for meshes, and there is no Update", 4, done.modules().size() + done.left().size());
        ctx.check("says what is left out", done.left().stream().anyMatch(title -> title.getString().equals(moves.getTitle().getString())), moves.getTitle().getString(), done.left());
        edits.add(into, UpdateContext.class);
        var again = edits.pasteModules(copy, emitter(graph, VFXOutline.of(graph).emitters().size() - 1), into.initialize(), -1);
        ctx.check("until there is one", again.left().stream().noneMatch(title -> title.getString().equals(moves.getTitle().getString())), "not left out", again.left());
        var alone = edits.pasteModules(edits.copyModules(List.of(starts)), from, from.updates().getFirst(), 0);
        ctx.check("one alone goes where it is told to, if it can", VFXEdits.fits(starts, from.updates().getFirst())
                == (alone.modules().getFirst().getContextNodeModel() == from.updates().getFirst()));
        equal(ctx, "nothing stays of what carried them", 0, VFXOutline.of(graph).loose().size());
    }

    private static void removingSeveral(TestContext ctx) {
        for (boolean backwards : new boolean[]{false, true}) {
            var graph = VFXPresets.all().get("guardian").get();
            var all = new ArrayList<GraphElementModel>(nodes(graph));
            for (var emitter : VFXOutline.of(graph).emitters()) emitter.sections().forEach(section -> all.addAll(section.getBlocks()));
            if (backwards) Collections.reverse(all);
            new VFXEdits(graph).remove(all);
            equal(ctx, "all of it", 0, nodes(graph).size());
            equal(ctx, "and its wires", 0L, graph.graphModel.getWireModels().stream().filter(Objects::nonNull).count());
        }
        var made = new VfxGraphs(new VFXGraph(false)).burst(8);
        var graph = made.graph;
        graph.addBlock(made.update, GravityBlock.class);
        for (int i = 0; i < 3; i++) new VFXEdits(graph).add(emitter(graph, 0), SimulationStageContext.class);
        var updates = emitter(graph, 0).updates();
        new VFXEdits(graph).remove(List.of(updates.get(0), updates.get(1), updates.get(2)));
        equal(ctx, "the one that is left", List.of(updates.get(3)), emitter(graph, 0).updates());
        equal(ctx, "is drawn", 1, emitter(graph, 0).outputs().size());
        ctx.check("no wire leads nowhere", graph.graphModel.getWireModels().stream().filter(Objects::nonNull).allMatch(wire ->
                wire.getFromPort() != null && wire.getToPort() != null), "both ends", "one");
        ctx.check("it compiles", errors(graph).isEmpty(), "no error", errors(graph));
    }

    private static void inOrder(TestContext ctx) {
        // the ids are others each time
        for (int i = 0; i < 6; i++) {
            var graph = VFXPresets.all().get("guardian").get();
            var edits = new VFXEdits(graph);
            var pasted = edits.pasteEmitters(edits.copy(VFXOutline.of(graph).emitters()), null, null);
            equal(ctx, "emitters", List.of("dust 2", "flames 2", "bolts 2", "wave 2", "smoke 2"),
                    pasted.stream().map(section -> ((InitializeContext) VFXContext.of(section)).name()).toList());
            var dust = emitter(graph, 0);
            var modules = List.of(module(dust, "Homeward"), dust.outputs().getFirst().getBlocks().getFirst(), dust.initialize().getBlocks().getLast());
            var titles = Stream.of(modules.get(2), modules.get(0)).map(block -> block.getTitle().getString()).toList();
            equal(ctx, "modules", titles, edits.pasteModules(edits.copyModules(modules.subList(0, 3)), dust.updates().getFirst(), -1).stream()
                    .map(block -> block.getTitle().getString()).toList().subList(0, 2));
        }
    }

    private static void elsewhere(TestContext ctx) {
        VFXPresets.all().forEach((name, preset) -> {
            var from = preset.get();
            var emitters = VFXOutline.of(from).emitters();
            var to = new VFXGraph();
            int before = VFXOutline.of(to).emitters().size();
            var pasted = new VFXEdits(to).pasteEmitters(new VFXEdits(from).copy(emitters), new Vector2f(), null);
            equal(ctx, "emitters of " + name, emitters.size(), pasted.size());
            equal(ctx, "next to those there are", before + emitters.size(), VFXOutline.of(to).emitters().size());
            ctx.check(name + " compiles there", errors(to).isEmpty(), "no error", errors(to));
        });
    }

    private static void switchedOff(TestContext ctx) {
        var made = new VfxGraphs(new VFXGraph(false)).burst(8);
        var graph = made.graph;
        graph.addBlock(made.update, GravityBlock.class);
        var stage = new VFXEdits(graph).add(emitter(graph, 0), SimulationStageContext.class);
        var full = compile(graph);
        equal(ctx, "both rounds", 2, updates(full));
        made.update.setState(ModelState.DISABLED);
        ctx.check("without the first", errors(graph).isEmpty() && compile(graph).systems().size() == 1, "no error", errors(graph));
        equal(ctx, "it is still drawn", 1, compile(graph).systems().getFirst().outputs().size());
        stage.setState(ModelState.DISABLED);
        equal(ctx, "without either", 1, compile(graph).systems().getFirst().outputs().size());
        made.initialize.setState(ModelState.DISABLED);
        equal(ctx, "without the emitter", 0, compile(graph).systems().size());
    }

    private static void alone(TestContext ctx) {
        var graph = VFXPresets.all().get("fireworks") == null ? null : VFXPresets.all().get("fireworks").get();
        ctx.require("there are fireworks", graph != null);
        var emitters = VFXOutline.of(graph).emitters();
        var stars = emitters.stream().filter(emitter -> emitter.name().equals("stars")).findFirst().orElseThrow();
        VFXEdits.playOnly(graph, stars.initialize().getUid());
        var systems = compile(graph).systems();
        equal(ctx, "it and what sets it off", 2, systems.size());
        equal(ctx, "only one is drawn", 1L, systems.stream().filter(system -> !system.outputs().isEmpty()).count());
        ctx.check("it compiles", errors(graph).isEmpty(), "no error", errors(graph));
    }

    private static void ring(TestContext ctx) {
        var made = new VfxGraphs(new VFXGraph(false)).burst(1);
        var graph = made.graph;
        var size = (BlockNodeModel) graph.addBlock(made.update, SetAttributeBlock.Size.class);
        var a = graph.addNode(MultiplyNode.class, 0, 0);
        var b = graph.addNode(MultiplyNode.class, 200, 0);
        graph.connect(a, "out", b, "a");
        graph.connect(b, "out", a, "a");
        graph.connect(b, "out", size, "value");
        var outline = VFXOutline.of(graph);
        ctx.check("used by the module", outline.nodesOf(size).contains(b) || outline.sharedBy(size).contains(b));
        ctx.check("it says so", !errors(graph).isEmpty());
        var edits = new VFXEdits(graph);
        var pasted = edits.pasteEmitters(edits.copy(outline.emitters()), new Vector2f(500, 0), null);
        equal(ctx, "a copy", 1, pasted.size());
        edits.remove(List.of(size));
        ctx.check("it goes with the module", !nodes(graph).contains(a) && !nodes(graph).contains(b));
    }

    private static void triggers(TestContext ctx) {
        var graph = new VFXGraph(false);
        var child = new VfxGraphs(graph).start(SetAttributeBlock.Lifetime.class, 1f);
        var made = new VfxGraphs(graph).burst(1);
        made.trigger(TriggerBlock.DEATH, child);
        var out = graph.addContext(OutputEventContext.class, 300, 0);
        graph.connect(made.trigger(TriggerBlock.BIRTH, child), TriggerBlock.EVENT, out, VFXContext.FLOW_IN);
        var edits = new VFXEdits(graph);
        ctx.check("an event for code belongs to no emitter", VFXOutline.of(graph).loose().equals(List.of(out)) && !VFXEdits.takes(emitter(graph, 0), out));
        var parent = VFXOutline.of(graph).emitters().stream().filter(emitter -> emitter.initialize() == made.initialize).findFirst().orElseThrow();
        var copy = edits.pasteEmitters(edits.copy(List.of(parent)), new Vector2f(500, 0), null).getFirst();
        equal(ctx, "the copy sets off the same emitter", 4L, triggersInto(child.initialize));
        equal(ctx, "and tells code the same", 2L, triggersInto(out));
        ctx.check("it compiles", errors(graph).isEmpty(), "no error", errors(graph));
        edits.remove(VFXOutline.of(graph).emitters().stream().filter(emitter -> emitter.initialize() == copy).findFirst().orElseThrow());
        equal(ctx, "gone with the copy", 2L, triggersInto(child.initialize));
    }

    private static VFXGraph setOff(String template, Consumer<VFXSystemBuilder> heads) {
        var graph = new VFXGraph(false);
        var first = graph.system().named("heads").world().capacity(16);
        first.spawn(SpawnBurstBlock.class).input("count", 4f);
        first.start(SetAttributeBlock.Position.class).between(new Vector3f(20, 0, 0), new Vector3f(24, 0, 0));
        heads.accept(first);
        var trigger = first.update(TriggerBlock.class).option(TriggerBlock.WHEN, TriggerBlock.BIRTH);
        if (template.equals("burst")) trigger.input("count", 50);
        var child = graph.system().named("child");
        EmitterTemplates.all().get(template).accept(child);
        new VFXEdits(graph).leaveTo(trigger.model(), VFXOutline.of(graph).emitters().stream().filter(emitter -> emitter.name().equals("child")).findFirst().orElseThrow().initialize());
        return graph;
    }

    private static void startAtSource(TestContext ctx) {
        for (var template : List.of("burst", "flames", "surface", "breaking", "ring")) {
            try (var sim = new VfxSim(setOff(template, heads -> heads.start(SetAttributeBlock.Lifetime.class).input("value", 5f)))) {
                var particles = sim.run(0.1).particles(1);
                ctx.check(template + ": some are born", !particles.isEmpty(), "more than 0", particles.size());
                double least = VfxSim.min(particles, p -> p.get("position")), most = VfxSim.max(particles, p -> p.get("position"));
                ctx.check(template + ": about those that set them off", least > 17 && most < 27, "17 to 27", least + " to " + most);
            }
        }
    }

    private static void trails(TestContext ctx) {
        var graph = setOff("trail", heads -> {
            heads.start(SetAttributeBlock.Lifetime.class).input("value", 5f);
            heads.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(0, 4, 0));
        });
        ctx.check("it compiles", errors(graph).isEmpty(), "no error", errors(graph));
        try (var sim = new VfxSim(graph)) {
            sim.run(0.5);
            var heads = sim.particles(0);
            var strips = new HashMap<Float, List<VfxSim.Particle>>();
            for (var point : sim.particles(1)) strips.computeIfAbsent(point.get("stripIndex"), key -> new ArrayList<>()).add(point);
            equal(ctx, "one ribbon for each", heads.size(), strips.size());
            for (var points : strips.values()) {
                ctx.check("in one line", VfxSim.max(points, p -> p.get("position")) - VfxSim.min(points, p -> p.get("position")) < 1e-3);
                ctx.check("of many points", points.size() >= 12, "12 or more", points.size());
            }
        }
    }

    private static long triggersInto(ContextNodeModel section) {
        return section.getInputsById().get(VFXContext.FLOW_IN).getConnectedWires().stream().filter(VFXEdits::isTrigger).count();
    }

    // ---- looking at it -----------------------------------------------------------------------

    private static void equal(TestContext ctx, String what, Object expected, Object actual) {
        boolean same = expected instanceof Number a && actual instanceof Number b ? a.doubleValue() == b.doubleValue() : expected.equals(actual);
        ctx.check(what, same, expected, actual);
    }

    private static Emitter emitter(VFXGraph graph, int index) {
        return VFXOutline.of(graph).emitters().get(index);
    }

    private static BlockNodeModel module(Emitter emitter, String name) {
        for (var section : emitter.sections()) {
            for (var block : section.getBlocks()) if (block.getName().equals(name)) return block;
        }
        throw new IllegalStateException("No module " + name);
    }

    private static List<BlockNodeModel> blocks(ContextNodeModel section) {
        return List.copyOf(section.getBlocks());
    }

    private static List<String> titles(Emitter emitter) {
        var titles = new ArrayList<String>();
        for (var section : emitter.sections()) {
            titles.add(section.getTitle().getString());
            for (var block : section.getBlocks()) titles.add(block.getTitle().getString());
        }
        return titles;
    }

    private static List<AbstractNodeModel> nodes(VFXGraph graph) {
        var nodes = new ArrayList<AbstractNodeModel>();
        for (var node : graph.graphModel.getNodeModels()) if (node != null) nodes.add(node);
        return nodes;
    }

    private static boolean feeds(ContextNodeModel section, ContextNodeModel next) {
        return next.getInputsById().get(VFXContext.FLOW_IN).getConnectedPorts().stream().map(port -> port.getNodeModel()).toList().equals(List.of(section));
    }

    private static CompiledVFX compile(VFXGraph graph) {
        return VFXCompiler.compile(graph);
    }

    private static List<?> errors(VFXGraph graph) {
        return compile(graph).errors();
    }

    private static int updates(CompiledVFX compiled) {
        return compiled.systems().getFirst().passes().size();
    }
}
