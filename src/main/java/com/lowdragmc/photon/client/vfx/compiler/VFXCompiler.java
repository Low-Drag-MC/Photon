package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.graph.exec.EvaluationEnvironment;
import com.lowdragmc.kilagraph.rendertype.compiler.ComputeGraphCompiler;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderStage;
import com.lowdragmc.kilagraph.rendertype.compiler.StageAffinity;
import com.lowdragmc.kilagraph.rendertype.compiler.StageError;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.IConstantNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.IVariableNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.variable.IVariable;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.SubgraphNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.variable.VariableDeclarationModelBase;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.attribute.AttributeLayout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope.Firing;
import com.lowdragmc.photon.client.vfx.compiler.VFXStructure.Chain;
import com.lowdragmc.photon.client.vfx.compiler.VFXStructure.Step;
import com.lowdragmc.photon.client.vfx.data.SharedInputs;
import com.lowdragmc.photon.client.vfx.data.SmokeData;
import com.lowdragmc.photon.client.vfx.data.StripData;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXInput;
import com.lowdragmc.photon.client.vfx.data.world.LightData;
import com.lowdragmc.photon.client.vfx.graph.Per;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.HazeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.LiquidOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupBlock;
import com.lowdragmc.photon.client.vfx.graph.group.GroupContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupInputNode;
import com.lowdragmc.photon.client.vfx.graph.group.GroupRef;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups.Group;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import com.lowdragmc.photon.client.vfx.grid.CellsBefore;
import com.lowdragmc.photon.client.vfx.grid.Deposits;
import com.lowdragmc.photon.client.vfx.grid.GridShape;
import com.lowdragmc.photon.client.vfx.liquid.LiquidFlow;
import com.lowdragmc.photon.client.vfx.liquid.LiquidSettings;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2i;
import org.joml.Vector3f;

import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.*;

/**
 * Turns a {@link VFXGraph} into kernels. Each stage of a system is emitted first, which is how it becomes known what
 * it reads and writes; only then is it decided what a particle has to keep between stages, and the code that loads
 * and stores it goes around the emitted statements.
 */
public final class VFXCompiler extends ComputeGraphCompiler implements VFXScope {

    private static final class Draft {
        final Chain chain;
        final int index;
        final List<Emission> updates = new ArrayList<>();
        final List<Emission> outputs = new ArrayList<>();
        Emission spawn, initialize;
        int spawnSlots;
        boolean particlesDie;
        /** What says how much is left of a particle without an end of its own once the effect has ended; null for grids. */
        @Nullable
        String leaving;
        @Nullable
        VFXInput pieces;
        int queue = -1;
        int level;
        boolean looped;
        /** Whether a particle's end sets something off while it can come in more than one go over them. */
        boolean mourned;
        /** What other systems read of its particles. */
        final Set<VFXAttribute> asked = new LinkedHashSet<>();
        boolean followed;
        boolean carried;
        final Map<String, GlslType> types = new HashMap<>();
        /** What an update took for not written. */
        final Set<VFXAttribute> missed = new LinkedHashSet<>();

        Draft(Chain chain, int index) {
            this.chain = chain;
            this.index = index;
        }

        @Nullable
        GridShape grid() {
            return chain.initialize().context().grid();
        }

        VFXSpace space() {
            return chain.initialize().context().space();
        }

        int perStrip() {
            return chain.initialize().context().perStrip();
        }

        boolean reads(VFXAttribute attribute) {
            return asked.contains(attribute) || stages().anyMatch(stage -> stage.read.contains(attribute));
        }

        Stream<Emission> stages() {
            return Stream.of(Stream.of(spawn, initialize), updates.stream(), outputs.stream()).flatMap(stages -> stages);
        }
    }

    /** A module group whose modules are being emitted in the place of {@code block}. */
    private record Use(NodeModel block, Group group, Map<String, ShaderExpr> given) {
    }

    private final VFXGraph graph;
    /** By system, what its updates write further down than something that asks for it: a step repeats, so it has been there. */
    private final Map<Integer, Set<VFXAttribute>> writtenLater;
    private Set<VFXAttribute> wanted = Set.of();
    private List<Chain> chains = List.of();
    private int systemIndex;
    private Draft draft;
    private VFXSpace space = VFXSpace.LOCAL;
    /** Whether the emitter is anywhere else than its object. */
    private boolean placed;
    private Emission stage;
    private int iterations = 1;
    private final Set<VFXAttribute> writtenBefore = new LinkedHashSet<>();
    private boolean particlesDie;
    private boolean moves;
    private int unless;
    private boolean carries;
    private final List<CompiledVFX.Queue> queues = new ArrayList<>();
    private final Set<String> objects = new LinkedHashSet<>();
    /** By grid, what others leave for its cells. */
    private final Map<Integer, Deposits> deposits = new HashMap<>();
    /** Decide what goes where before the blocks of an output run. */
    private static final List<VFXAttribute> SETTLED_BEFORE_OUTPUT = List.of(VFXAttributes.STRIP_INDEX, VFXAttributes.STRIP_POSITION, VFXAttributes.MESH_INDEX);

    /** The innermost one last. */
    private final List<Use> uses = new ArrayList<>();
    private final Map<UUID, UUID> borrowed = new HashMap<>();

    /** Null to write them into the code, where they cost nothing. */
    @Nullable
    private TunedValues tuned;

    private VFXCompiler(VFXGraph graph, Map<Integer, Set<VFXAttribute>> writtenLater) {
        super(graph);
        this.graph = graph;
        this.writtenLater = writtenLater;
    }

    /** For tests: whether every graph is built the way the editor plays it. */
    private static final boolean ALWAYS_TUNABLE = Boolean.getBoolean("photon.vfx.tunable");

    /** Never throws for what is wrong with the graph: see {@link CompiledVFX#errors}. */
    public static CompiledVFX compile(VFXGraph graph) {
        return compile(graph, Set.of());
    }

    /** @param kept attributes to store even where nothing in the graph asks for them */
    public static CompiledVFX compile(VFXGraph graph, Set<VFXAttribute> kept) {
        return compile(graph, kept, ALWAYS_TUNABLE);
    }

    /**
     * @param kept    see {@link #compile(VFXGraph, Set)}
     * @param tunable whether its numbers are to be changed while it plays: see {@link CompiledVFX#isLike}
     */
    public static CompiledVFX compile(VFXGraph graph, Set<VFXAttribute> kept, boolean tunable) {
        var writtenLater = new HashMap<Integer, Set<VFXAttribute>>();
        while (true) {
            var compiler = new VFXCompiler(graph, writtenLater);
            compiler.wanted = kept;
            if (tunable) compiler.tuned = new TunedValues();
            var compiled = compiler.compile();
            if (compiled != null) return compiled;
        }
    }

    /** What is wrong with the module groups nothing in {@code graph} uses. The others are looked at where they are used. */
    public static List<StageError> checkUnusedGroups(VFXGraph graph) {
        var errors = new ArrayList<StageError>();
        var used = VFXGroups.usedBy(graph).groups();
        for (var group : VFXGroups.in(null, graph)) {
            if (used.contains(group.model()) || group.model().getState() == ModelState.DISABLED) continue;
            List<StageError> least = null;
            for (var section : VFXGroups.sections(group.model())) {
                var found = new VFXCompiler(graph, Map.of()).check(group, section);
                if (least == null || found.size() < least.size()) least = found;
            }
            if (least != null) errors.addAll(least);
            else errors.add(new StageError(group.model().getUid(), group.name(), ShaderStage.COMPUTE, StageAffinity.ANY, Component.translatable("vfx.error.group_mixed")));
        }
        return errors;
    }

    private List<StageError> check(Group group, VFXContext section) {
        placed = false;
        draft = new Draft(new Chain(new Step<>(null, new InitializeContext()), List.of(), List.of(), false, List.of(), List.of()), 0);
        var kernel = begin(section.stage(), "group").kernel;
        inKernel(kernel, () -> emitBlocks(VFXStructure.blocks(group.model()), section, block -> true));
        return List.copyOf(stageErrors());
    }

    /** Null when it learned something about {@link #writtenLater} and has to be run again. */
    @Nullable
    private CompiledVFX compile() {
        var structure = VFXStructure.of(graph, this::reportError);
        chains = structure.chains();
        var drafts = new ArrayList<Draft>();
        for (var chain : chains) {
            var draft = emit(chain, drafts.size());
            draft.asked.addAll(wanted);
            drafts.add(draft);
        }
        if (hasMissed(drafts)) return null;
        var outputEvents = connect(drafts, structure.outputEvents());
        // the shared uniform blocks are only complete now
        var layouts = drafts.stream().map(VFXCompiler::layout).toList();
        for (var draft : drafts) {
            draft.stages().flatMap(stage -> stage.others.values().stream()).forEach(other -> other.layout = layouts.get(other.system));
        }
        var systems = new ArrayList<CompiledVFX.ParticleSystem>();
        var inputEvents = new ArrayList<CompiledVFX.InputEvent>();
        for (var draft : drafts) {
            systems.add(finish(draft, layouts.get(draft.index)));
            for (var event : draft.queue < 0 ? List.<Step<EventContext>>of() : draft.chain.events()) {
                inputEvents.add(new CompiledVFX.InputEvent(event.context().name(), draft.queue));
            }
        }
        return new CompiledVFX(inputs(), Set.copyOf(objects), List.copyOf(systems), List.copyOf(queues), List.copyOf(inputEvents), outputEvents,
                List.copyOf(stageErrors()), Map.copyOf(borrowed), tuned == null ? null : tuned.values());
    }

    @Override
    @Nullable
    protected ShaderExpr chosen(AbstractNodeModel node, String id, GlslType type, @Nullable Object value) {
        var there = tuned == null ? null : tuned.place(node.getUid(), id, type, value);
        if (there != null && type == GlslType.GRADIENT) addFunction("pv_tunedGradient", TunedValues.GRADIENT_FUNCTION);
        if (there != null && type == GlslType.CURVE) addFunction("pv_tunedCurve", TunedValues.CURVE_FUNCTION);
        return there;
    }

    @Override
    public Std140Layout variables() {
        return tuned == null ? super.variables() : super.variables().addArray(TunedValues.NAME, GlslType.VEC4, TunedValues.SLOTS);
    }

    private boolean hasMissed(List<Draft> drafts) {
        boolean any = false;
        for (var draft : drafts) {
            for (var update : draft.updates) {
                draft.missed.stream().filter(update.written::contains)
                        .forEach(writtenLater.computeIfAbsent(draft.index, key -> new LinkedHashSet<>())::add);
            }
            any |= !Collections.disjoint(draft.missed, writtenLater.getOrDefault(draft.index, Set.of()));
        }
        return any;
    }

    private Draft emit(Chain chain, int index) {
        var draft = this.draft = new Draft(chain, index);
        systemIndex = index;
        space = draft.space();
        writtenBefore.clear();
        particlesDie = false;
        var prefix = "system" + index + ".";
        var grid = draft.grid();
        placed = grid == null && isPlaced(chain.initialize().model());

        int slots = BIRTH_SLOT + 1;
        var spawn = draft.spawn = begin(VFXStage.SPAWN, prefix + "spawn");
        // the cells of a grid are all there from the start
        for (var spawner : grid == null ? chain.spawners() : List.<Step<SpawnContext>>of()) {
            int slot = slots;
            slots += 2;
            inKernel(spawn.kernel, () -> isolated(() -> emitSpawner(spawner, slot)));
        }
        draft.spawnSlots = grid == null ? slots : GridGlsl.SLOTS;

        var initialize = draft.initialize = begin(VFXStage.INITIALIZE, prefix + "initialize");
        initialize.written.add(VFXAttributes.PARTICLE_ID);
        if (grid != null) initialize.written.add(VFXAttributes.POSITION);
        if (draft.perStrip() > 0) initialize.written.addAll(List.of(VFXAttributes.STRIP_INDEX, VFXAttributes.STRIP_POSITION));
        if (grid != null && space == VFXSpace.WORLD) initialize.data.add(new CellsBefore());
        inKernel(initialize.kernel, () -> {
            settlePlace();
            emitBlocks(chain.initialize(), block -> true);
        });
        writtenBefore.addAll(initialize.written);

        boolean ends = chain.updates().stream().flatMap(step -> step.blocks().stream()).anyMatch(block -> has(block, VFXBlock::isLast, new HashSet<>()));
        draft.mourned = ends && chain.updates().stream().mapToInt(step -> step.context().iterations()).sum() > 1;
        for (var step : chain.updates()) {
            boolean last = draft.updates.size() == chain.updates().size() - 1;
            var update = begin(VFXStage.UPDATE, prefix + "update" + draft.updates.size());
            carries = step.blocks().stream().anyMatch(block -> has(block, VFXBlock::carries, new HashSet<>()));
            draft.carried |= carries;
            moves = step.context().does(UpdateContext.MOVE) && !carries && (grid == null || grid.moves());
            iterations = step.context().iterations();
            boolean guarded = last && draft.mourned;
            inKernel(update.kernel, () -> {
                settlePlace();
                if (guarded) line("if (p_alive) {");
                emitBlocks(step, block -> !block.isLast());
                emitUpdateOptions(step.context());
                if (guarded) line("}");
                if (last && ends) chain.updates().forEach(any -> emitBlocks(any, VFXBlock::isLast));
            });
            writtenBefore.addAll(update.written);
            draft.updates.add(update);
        }
        moves = false;
        carries = false;
        iterations = 1;
        if (grid == null && !draft.updates.isEmpty()) draft.leaving = leaving(chain, draft.updates.getLast());

        for (var output : chain.outputs()) {
            var emission = begin(VFXStage.OUTPUT, prefix + "output" + draft.outputs.size());
            inKernel(emission.kernel, () -> {
                settlePlace();
                emitBlocks(output, block -> true);
                line(draft.leaving == null ? "float pv_left = 1.0;" : draft.leaving + "\n" + VFXAttributes.SIZE.variable() + " *= pv_left;");
                if (output.context().shape() == CompiledVFX.Shape.SURFACE && (grid == null || !grid.isSheet())) {
                    reportError(output.model(), Component.translatable("vfx.error.no_sheet"));
                }
                isolated(() -> compileNode(output.model(), ctx -> output.context().emit(ctx, this)));
            });
            if (output.context() instanceof RibbonOutputContext) emission.read.addAll(RibbonGlsl.READS);
            if (output.context().spread() > 0) emission.read.add(VFXAttributes.PARTICLE_ID);
            for (var attribute : SETTLED_BEFORE_OUTPUT) {
                if (emission.written.contains(attribute)) {
                    reportError(output.model(), Component.translatable("vfx.error.before_output", Component.translatable("vfx.attribute." + attribute.name())));
                }
            }
            draft.outputs.add(emission);
        }
        // those without an end of their own leave once the effect ends
        draft.particlesDie = particlesDie || draft.leaving != null;
        return draft;
    }

    /** Gives every system that is asked for births a queue, and every trigger the queues it reaches. */
    private List<CompiledVFX.OutputEvent> connect(List<Draft> drafts, List<Step<OutputEventContext>> events) {
        var queueOf = new HashMap<ContextNodeModel, Integer>();
        for (var draft : drafts) {
            if (!draft.chain.triggered() && draft.chain.events().isEmpty()) continue;
            if (draft.grid() != null) {
                reportError(draft.chain.initialize().model(), Component.translatable("vfx.error.grid_born"));
                continue;
            }
            draft.queue = queues.size();
            if (draft.reads(VFXAttributes.SOURCE)) {
                draft.initialize.written.add(VFXAttributes.SOURCE);
                draft.initialize.readFromSource.add(VFXAttributes.SOURCE);
            }
            if (draft.reads(VFXAttributes.SOURCE_PLACE)) {
                draft.initialize.written.add(VFXAttributes.SOURCE_PLACE);
                draft.initialize.readFromSource.add(VFXAttributes.POSITION);
            }
            queueOf.put(draft.chain.initialize().model(), draft.queue);
            // one call is one birth, however many particles that brings
            queues.add(new CompiledVFX.Queue(draft.chain.initialize().context().capacity() / Math.max(draft.perStrip(), 1), draft.space(),
                    new AttributeLayout(draft.initialize.readFromSource)));
        }
        var outputEvents = new ArrayList<CompiledVFX.OutputEvent>();
        for (var event : events) {
            queueOf.put(event.model(), queues.size());
            outputEvents.add(new CompiledVFX.OutputEvent(event.context().name(), queues.size(), event.context().reactions()));
            queues.add(new CompiledVFX.Queue(event.context().capacity(), VFXSpace.WORLD, new AttributeLayout(TOLD_TO_CODE)));
        }

        var seen = new HashSet<Draft>();
        for (var draft : drafts) {
            settleLevel(draft, drafts, seen, new HashSet<>());
        }
        for (var draft : drafts) {
            draft.stages().forEach(stage -> stage.targets.values().forEach(target -> {
                var grid = drafts.get(target.system);
                grid.asked.addAll(target.attributes);
                grid.initialize.written.addAll(target.attributes);
                agree(grid, target.attributes, draft.chain.initialize().model());
                grid.spawn.data.add(target.deposits);
                target.late = grid.level > draft.level;
            }));
        }
        for (var draft : drafts) {
            draft.stages().forEach(stage -> stage.others.values().forEach(other -> {
                var asked = drafts.get(other.system);
                asked.asked.addAll(other.asked);
                agree(asked, other.asked, draft.chain.initialize().model());
                asked.followed |= other.isFollowed();
                other.late = stage.stage != VFXStage.OUTPUT && asked.level > draft.level;
            }));
            for (var update : draft.updates) {
                for (var trigger : update.triggers) {
                    for (var target : trigger.targets()) {
                        var queue = queueOf.get(target.model());
                        if (queue == null) continue;
                        var receiver = drafts.stream().filter(each -> each.queue == queue).findFirst().orElse(null);
                        boolean late = receiver != null && receiver.level <= draft.level;
                        if (late) receiver.looped = true;
                        var layout = queues.get(queue);
                        agree(draft, layout.layout().attributes(), target.model());
                        update.calls.add(new Emission.Call(trigger, queue, layout, late));
                        for (var attribute : layout.layout().attributes()) {
                            update.read.add(attribute == VFXAttributes.SOURCE ? VFXAttributes.PARTICLE_ID : attribute);
                        }
                        for (var attribute : Emission.FOLLOWED) {
                            if (layout.layout().has(attribute)) update.readAtStart.add(attribute);
                        }
                    }
                }
            }
        }
        return List.copyOf(outputEvents);
    }

    /** @param asking who wants these attributes of the system's particles */
    private void agree(Draft draft, Collection<VFXAttribute> attributes, NodeModel asking) {
        for (var attribute : attributes) {
            var type = draft.types.putIfAbsent(attribute.name(), attribute.type());
            if (type != null && type != attribute.type()) reportError(asking, clash(attribute, type));
        }
    }

    private static Component clash(VFXAttribute attribute, GlslType type) {
        return Component.translatable("vfx.error.attribute_type", attribute.name().replaceFirst("^custom_", ""), attribute.type().glsl(), type.glsl());
    }

    /** One more than the highest of those that feed into it. A way back to a system being looked at does not count. */
    private static void settleLevel(Draft draft, List<Draft> drafts, Set<Draft> done, Set<Draft> path) {
        if (done.contains(draft) || !path.add(draft)) return;
        for (var other : drafts) {
            boolean feeds = other.updates.stream().flatMap(update -> update.triggers.stream())
                    .flatMap(trigger -> trigger.targets().stream())
                    .anyMatch(target -> target.model() == draft.chain.initialize().model())
                    || draft.stages().anyMatch(stage -> stage.others.containsKey(other.index))
                    || other.stages().anyMatch(stage -> stage.targets.containsKey(draft.index));
            if (!feeds || path.contains(other)) continue;
            settleLevel(other, drafts, done, path);
            draft.level = Math.max(draft.level, other.level + 1);
        }
        path.remove(draft);
        done.add(draft);
    }

    private static final List<VFXAttribute> TOLD_TO_CODE = List.of(VFXAttributes.POSITION, VFXAttributes.VELOCITY,
            VFXAttributes.DIRECTION, VFXAttributes.COLOR, VFXAttributes.SIZE, VFXAttributes.AGE, VFXAttributes.LIFETIME,
            VFXAttributes.PARTICLE_ID, VFXAttributes.CUSTOM_DATA_0);

    private static AttributeLayout layout(Draft draft) {
        var initialize = draft.initialize;
        var first = draft.updates.getFirst();
        if (draft.reads(VFXAttributes.TRAVELLED)) {
            var last = draft.updates.getLast();
            last.written.add(VFXAttributes.TRAVELLED);
            last.read.add(VFXAttributes.TRAVELLED);
            last.read.add(VFXAttributes.PREVIOUS_POSITION);
        }
        if (draft.reads(VFXAttributes.PREVIOUS_POSITION)) {
            initialize.written.add(VFXAttributes.PREVIOUS_POSITION);
            first.written.add(VFXAttributes.PREVIOUS_POSITION);
            first.read.add(VFXAttributes.POSITION);
        }
        // where it is born is always written: see initializePrologue
        if (draft.space() == VFXSpace.WORLD) initialize.written.add(VFXAttributes.POSITION);
        var layout = new AttributeLayout(kept(draft));
        if (draft.space() == VFXSpace.WORLD) {
            // moving the origin rewrites them
            for (var attribute : layout.attributes()) {
                if (attribute.meaning() == Meaning.POSITION) first.written.add(attribute);
            }
        }
        for (var told : List.of(VFXAttributes.COLLIDED, VFXAttributes.HIT, VFXAttributes.SINCE_TOUCH)) {
            if (layout.has(told)) first.written.add(told);
        }
        return layout;
    }

    /** What some stage sets and a later one needs. A renderer may ask for any attribute it knows. */
    private static Set<VFXAttribute> kept(Draft draft) {
        var written = written(draft);
        var kept = new LinkedHashSet<VFXAttribute>();
        for (var attribute : OutputGlsl.READ_BY_RENDERERS) {
            if (written.contains(attribute)) kept.add(attribute);
        }
        for (var attribute : written) {
            if (draft.asked.contains(attribute) || Stream.concat(draft.updates.stream(), draft.outputs.stream()).anyMatch(stage -> stage.read.contains(attribute))) {
                kept.add(attribute);
            }
        }
        return kept;
    }

    private static Set<VFXAttribute> written(Draft draft) {
        var written = new LinkedHashSet<>(draft.initialize.written);
        for (var update : draft.updates) {
            written.addAll(update.written);
        }
        return written;
    }

    private Emission begin(VFXStage type, String name) {
        stage = new Emission(type, newKernel(name));
        inKernel(stage.kernel, () -> addInclude(COMMON));
        return stage;
    }

    private void emitBlocks(Step<?> step, Predicate<VFXBlock> wanted) {
        emitBlocks(step.blocks(), step.context(), wanted);
    }

    private void emitBlocks(List<NodeModel> blocks, VFXContext section, Predicate<VFXBlock> wanted) {
        for (var block : blocks) {
            if (!(nodeOf(block) instanceof VFXBlock emitter)) continue;
            if (emitter instanceof GroupBlock use) {
                emitGroup(block, use.ref(), section, wanted);
            } else if (wanted.test(emitter)) {
                line("// " + emitter.getClass().getSimpleName());
                isolated(() -> compileNode(block, ctx -> onlyWhen(condition(block, ctx), VFXStructure.isSteady(VFXBlock.dependsOn(block)), () -> emitter.emit(ctx, this))));
            }
        }
    }

    @Nullable
    private static ShaderExpr condition(NodeModel block, ShaderCompileContext ctx) {
        var port = VFXBlock.dependsOn(block);
        return port == null || VFXBlock.isUnset(port) ? null : ctx.input(VFXBlock.ONLY_WHEN);
    }

    /** What {@code statements} need is worked out inside, so that it costs nothing where it is not wanted. */
    private void onlyWhen(@Nullable ShaderExpr condition, boolean steady, Runnable statements) {
        if (condition == null) {
            statements.run();
            return;
        }
        if (stage.stage == VFXStage.SPAWN) {
            // it still says when its spawner is done
            var before = "pv_unless" + unless++;
            line("vec3 " + before + " = vec3(pv_births, pv_burstCount, pv_wait);");
            statements.run();
            line("if (!(" + condition + ")) {");
            line("pv_births = " + before + ".x;");
            line("pv_burstCount = " + before + ".y;");
            if (steady) line("pv_wait = " + before + ".z;");
        } else {
            line("if (" + condition + ") {");
            statements.run();
        }
        line("}");
    }

    /** What it is given is worked out once, before its modules change anything. */
    private void emitGroup(NodeModel block, GroupRef ref, VFXContext section, Predicate<VFXBlock> wanted) {
        var group = VFXGroups.of(block);
        if (group == null) {
            reportError(block, Component.translatable("vfx.error.no_group", ref.name()));
            return;
        }
        if (uses.stream().anyMatch(use -> use.group.model() == group.model())) {
            reportError(block, Component.translatable("vfx.error.group_in_itself", group.name()));
            return;
        }
        if (group.model().getState() == ModelState.DISABLED) return;
        if (VFXContext.of(group.model()) instanceof GroupContext context && !context.isFor(section)) {
            reportError(block, Component.translatable("vfx.error.group_stage", group.name(), section.getDisplayName()));
            return;
        }
        var modules = VFXStructure.blocks(group.model());
        for (var module : modules) {
            if (VFXGroups.takes(section, module)) continue;
            reportError(block, Component.translatable("vfx.error.group_place", nodeOf(module) == null ? "?" : nodeOf(module).getDisplayName(), section.getDisplayName()));
            return;
        }
        isolated(() -> {
            var given = new HashMap<String, ShaderExpr>();
            var condition = new ShaderExpr[1];
            compileNode(block, ctx -> {
                condition[0] = condition(block, ctx);
                for (var input : ref.inputs()) {
                    if (GlslType.of(GroupInputNode.typeOf(input.type())) != null) given.put(input.name(), ctx.input(input.name()));
                }
            });
            onlyWhen(condition[0], VFXStructure.isSteady(VFXBlock.dependsOn(block)), () -> {
                uses.add(new Use(block, group, given));
                try {
                    emitBlocks(modules, section, wanted);
                } finally {
                    uses.removeLast();
                }
            });
        });
    }

    private static boolean has(NodeModel block, Predicate<VFXBlock> what, Set<ContextNodeModel> seen) {
        if (nodeOf(block) instanceof VFXBlock emitter && what.test(emitter)) return true;
        var group = VFXGroups.of(block);
        return group != null && group.model().getState() != ModelState.DISABLED && seen.add(group.model())
                && VFXStructure.blocks(group.model()).stream().anyMatch(module -> has(module, what, seen));
    }

    /** @param within names of what a node is in that {@code node} of this graph uses */
    private record User(NodeModel node, String within) {
    }

    /** What in this graph a node of another is there for; null when nothing from another is being emitted. */
    @Nullable
    private User user() {
        var within = calls().stream().map(call -> call.getTitle().getString() + " ▸ ").collect(Collectors.joining());
        if (!calls().isEmpty() && VFXGraph.of(calls().getFirst()) == graph) return new User(calls().getFirst(), within);
        for (int i = uses.size() - 1; i >= 0; i--) {
            var use = uses.get(i);
            if (VFXGraph.of(use.block) == graph) return use.group.graph() == graph ? null : new User(use.block, use.group.name() + " ▸ " + within);
        }
        return null;
    }

    @Override
    protected void onUnresolved(SubgraphNodeModel call) {
        reportError(call, Component.translatable("vfx.error.no_function", call.getTitle()));
    }

    @Override
    protected void addStageError(StageError error) {
        var user = user();
        super.addStageError(user == null ? error : new StageError(user.node.getUid(), user.within + error.nodeName(),
                error.usedIn(), error.affinity(), error.reason() == null ? null : Component.literal(user.within + error.nodeName() + ": ").append(error.reason())));
    }

    @Override
    protected void addFunction(String name, String glsl) {
        var user = compilingNode() == null ? null : user();
        if (user != null) borrowed.putIfAbsent(compilingNode().getUid(), user.node.getUid());
        super.addFunction(name, glsl);
    }

    /** The variables of a function, or of a graph a module group comes from, are nothing this graph's user can set. */
    @Override
    protected boolean isExposed(IVariable variable) {
        return super.isExposed(variable) && variable instanceof VariableDeclarationModelBase declared && declared.getGraphModel() == graph.graphModel;
    }

    private void emitSpawner(Step<SpawnContext> spawner, int slot) {
        line("pv_t0 = pv_slots[" + slot + "] + pv_rested;");
        line("pv_loopsBefore = pv_slots[" + (slot + 1) + "];");
        line("pv_t1 = pv_t0 + pv_stepTime;");
        line("pv_delay = 0.0;");
        line("pv_duration = -1.0;");
        compileNode(spawner.model(), ctx -> {
            line("pv_delay = max(" + ctx.input(SpawnContext.DELAY_BEFORE) + ", 0.0);");
            var context = spawner.context();
            line("pv_duration = " + context.duration(ctx) + ";");
            line("pv_loops = " + context.loops(ctx) + ";");
            line("pv_cycle = max(pv_delay + max(pv_duration, 0.0) + " + context.delayAfter(ctx) + ", 1e-5);");
        });
        line("if (pv_duration < 0.0) {");
        line("pv_past = pv_loopsBefore * PV_LONG;");
        line("pv_loopsBefore = 0.0;");
        line("}");
        line("pv_loopsLeft = pv_loops >= 0 ? max(float(pv_loops) - pv_loopsBefore, 0.0) : 1e9;");
        line("pv_lastMoment = 0.0;");
        line("pv_endless = false;");
        boolean thins = spawner.context().thins();
        if (thins) line("vec2 pv_before" + slot + " = vec2(pv_births, pv_burstCount);");
        emitBlocks(spawner, block -> true);
        if (thins) {
            line("pv_births = mix(pv_before" + slot + ".x, pv_births, pv_detail);");
            // a burst never goes missing altogether
            line("pv_burstCount = pv_before" + slot + ".y + ceil((pv_burstCount - pv_before" + slot + ".y) * pv_detail - 1e-3);");
        }
        line("pv_allDone = pv_allDone && pv_done();");
        for (var input : List.of(SpawnContext.DELAY_BEFORE, SpawnContext.DURATION, SpawnContext.DELAY_AFTER, SpawnContext.LOOPS)) {
            if (VFXStructure.isSteady(spawner.model().getInputsById().get(input))) continue;
            line("pv_waits(0.0);");
            break;
        }
        // counted apart: seconds alone would run out of digits
        line("if (pv_duration < 0.0) {");
        line("pv_loopsBefore = pv_past / PV_LONG;");
        line("pv_cycle = PV_LONG;");
        line("}");
        line("float pv_over = floor(pv_t1 / pv_cycle);");
        line("pv_t1 -= pv_over * pv_cycle;");
        line("pv_slots[" + (slot + 1) + "] = pv_loopsBefore + pv_over;");
        line("pv_slots[" + slot + "] = pv_t1 > 0.0 ? pv_t1 : 0.0;");
    }

    private void emitUpdateOptions(UpdateContext context) {
        if (moves && isWritten(VFXAttributes.VELOCITY)) {
            integrate(VFXAttributes.POSITION, VFXAttributes.VELOCITY);
        }
        if (carries) {
            line("if (pv_newborn) {");
            integrate(VFXAttributes.POSITION, VFXAttributes.VELOCITY);
            line("} else {");
            read(VFXAttributes.PUSH);
            line(write(VFXAttributes.PUSH) + " = " + read(VFXAttributes.VELOCITY) + " - " + readStart(VFXAttributes.VELOCITY) + ";");
            line(write(VFXAttributes.VELOCITY) + " = " + readStart(VFXAttributes.VELOCITY) + ";");
            line("}");
        }
        if (context.does(UpdateContext.TURN) && isWritten(VFXAttributes.ANGULAR_VELOCITY)) {
            integrate(VFXAttributes.ANGLE, VFXAttributes.ANGULAR_VELOCITY);
        }
        if (context.does(UpdateContext.AGE)) {
            var age = read(VFXAttributes.AGE);
            line(write(VFXAttributes.AGE) + " = " + age + " + pv_dt;");
        }
        if (context.does(UpdateContext.REAP) && draft.grid() == null && isWritten(VFXAttributes.LIFETIME)) {
            particlesDie = true;
            var lifetime = read(VFXAttributes.LIFETIME);
            line("if (" + read(VFXAttributes.AGE) + " >= " + lifetime + " || pv_isNaN(" + lifetime + ")) p_alive = false;");
        }
    }

    private String leaving(Chain chain, Emission last) {
        var context = chain.updates().stream().map(Step::context).filter(update -> !(update instanceof SimulationStageContext)).findFirst();
        boolean ages = context.isPresent() && context.get().does(UpdateContext.REAP) && isWritten(VFXAttributes.LIFETIME);
        // a strip goes as one
        var luck = draft.perStrip() > 0 ? VFXAttributes.STRIP_INDEX : VFXAttributes.PARTICLE_ID;
        last.read.add(luck);
        return ParticleKernels.leaving(context.map(UpdateContext::leaves).orElse(UpdateContext.USUALLY_LEAVES), context.isEmpty() || context.get().does(UpdateContext.SHRINKS), ages, luck);
    }

    private void integrate(VFXAttribute value, VFXAttribute rate) {
        var by = read(rate);
        var from = read(value);
        line(write(value) + " = " + from + " + " + by + " * pv_dt;");
    }

    private CompiledVFX.ParticleSystem finish(Draft draft, AttributeLayout layout) {
        space = draft.space();
        var chain = draft.chain;
        int capacity = chain.initialize().context().capacity();
        var queue = draft.queue < 0 ? null : queues.get(draft.queue);
        var grid = draft.grid();
        var glsl = new ParticleKernels(draft.space(), grid, draft.perStrip(), layout, queue, draft.followed, draft.carried, draft.leaving);
        var system = capacity(capacity) + systemSeed(draft.index) + STEP.declare("PV_Step", STEP_BINDING) + STATE_DECLARATION + MATH
                + (grid == null ? "" : GridGlsl.own(grid, draft.space()));
        var calls = queue == null ? "" : QueueGlsl.declare();

        var spawn = kernel(draft.spawn, 1, system + calls + SPAWNER, glsl.spawnPrologue(), glsl.spawnEpilogue());
        var initialize = kernel(draft.initialize, GROUP_SIZE, system + calls + PARTICLE_BUFFERS + glsl.variables(draft.initialize),
                glsl.initializePrologue(draft.initialize), glsl.initializeEpilogue());

        var passes = new ArrayList<CompiledVFX.Pass>();
        for (int i = 0; i < draft.updates.size(); i++) {
            var update = draft.updates.get(i);
            var queues = QueueGlsl.bindings(update, FIRST_DATA_STORAGE);
            var declarations = system + PARTICLE_BUFFERS + glsl.variables(update) + QueueGlsl.callers(update, queues, draft.space(), draft.index);
            boolean last = i == draft.updates.size() - 1;
            int times = chain.updates().get(i).context().iterations();
            // the first and the last of its iterations can have more to do than those between them
            boolean apart = last || !update.calls.isEmpty();
            for (int done = 0; done < times; ) {
                var round = new ParticleKernels.Round(i == 0 && done == 0, done == times - 1, last && done == times - 1, draft.mourned);
                int count = round.first() || round.ends() ? 1 : times - done - (apart ? 1 : 0);
                passes.add(new CompiledVFX.Pass(kernel(update, GROUP_SIZE, declarations, glsl.updatePrologue(update, round),
                        glsl.updateEpilogue(update, round), queues), count, update.counts ? done : -1, times));
                done += count;
            }
        }

        var outputs = new ArrayList<CompiledVFX.Output>();
        for (int i = 0; i < draft.outputs.size(); i++) {
            outputs.add(output(draft, glsl, layout, draft.outputs.get(i), chain.outputs().get(i), system));
        }
        return new CompiledVFX.ParticleSystem(chain.initialize().model().getUid(), capacity, draft.space(), grid, layout, draft.spawnSlots,
                draft.particlesDie, draft.level, draft.queue, draft.looped, spawn, initialize, List.copyOf(passes),
                List.copyOf(outputs));
    }

    private CompiledVFX.Output output(Draft draft, ParticleKernels glsl, AttributeLayout layout, Emission emission,
                                      Step<OutputContext> step, String system) {
        var context = step.context();
        var all = written(draft);
        all.addAll(emission.written);
        boolean places = !Collections.disjoint(emission.written, List.of(VFXAttributes.POSITION, VFXAttributes.SIZE, VFXAttributes.SCALE, VFXAttributes.PIVOT))
                || emission.hides;
        var sheet = sheet(draft, emission, context instanceof QuadOutputContext quad ? quad : null);
        var ribbon = context instanceof RibbonOutputContext band ? new CompiledVFX.Ribbon(band.connect(), band.texture(), band.section(), band.carried()) : null;
        var light = context instanceof LightOutputContext lights ? lights.settings() : context instanceof HazeOutputContext haze ? haze.settings() : null;
        var smoke = context instanceof SmokeOutputContext gas ? gas.settings(shared(step.model(), gas.shared(), 0)) : null;
        var liquid = context instanceof LiquidOutputContext drops ? drops.settings(shared(step.model(), drops.shared(), 0)) : null;
        if (context.lighting().equals(OutputContext.LIGHT_WORLD)) emission.data.add(LightData.INSTANCE);
        var world = simulationToWorld(new ShaderExpr(VFXAttributes.POSITION.variable(), GlslType.VEC3), Meaning.POSITION);
        var kernel = kernel(emission, GROUP_SIZE,
                system + PARTICLE_BUFFERS + VIEW.declare("PV_View", VIEW_BINDING) + "#define PV_WORLD_POSITION " + world + "\n"
                        + PACK_LIGHT + "#define PV_STRIDE " + layout.stride() + "u\n"
                        + "// what is seen of a particle grows with this power of its size\n#define PV_COVERS " + (ribbon == null ? "2.0" : "1.0") + "\n" + glsl.variables(emission, OutputGlsl.READ_BY_RENDERERS)
                        + OutputGlsl.DECLARATIONS,
                OutputGlsl.prologue(glsl.loads()) + ParticleKernels.keepStart(emission), OutputGlsl.EXPANSION);
        return new CompiledVFX.Output(step.model().getUid(), context.name(), context.shape(), kernel, Set.copyOf(all), context.lighting(),
                context.sort(), context.culls(), places, context.range(), context.spread(), sheet.x, sheet.y,
                context instanceof MeshOutputContext meshes ? meshes.sizes() : null, context instanceof MeshOutputContext meshes && meshes.showsPieces(), ribbon, context.shape() == CompiledVFX.Shape.SURFACE ? draft.grid() : null, light, smoke, liquid, emission.feeds, context.fills(), emission.mesh, context.castsShadow(), context.look());
    }

    private SharedInputs shared(NodeModel node, List<String> names, int depth) {
        var inputs = new HashMap<String, VFXInput>();
        for (var name : names) {
            var input = node.getInputsById().get(name);
            var given = object(input, depth);
            if (input != null && input.isConnected() && given.variable() == null && given.fallback() == null) {
                reportError(node, Component.translatable("vfx.error.one_for_all", input.getDisplayName()));
            }
            inputs.put(name, given);
        }
        return new SharedInputs(Map.copyOf(inputs));
    }

    @Override
    public SharedInputs shared(List<String> names) {
        return shared(Objects.requireNonNull(compilingNode()), names, uses.size());
    }

    private CompiledVFX.Kernel kernel(Emission emission, int groupSize, String declarations, String prologue, String epilogue) {
        return kernel(emission, groupSize, declarations, prologue, epilogue, List.of());
    }

    private CompiledVFX.Kernel kernel(Emission emission, int groupSize, String declarations, String prologue,
                                      String epilogue, List<CompiledVFX.QueueBinding> queues) {
        int storage = FIRST_DATA_STORAGE + queues.size();
        int uniform = FIRST_DATA_UNIFORM;
        int texture = GpuDevice.FIRST_TEXTURE_SLOT + inputs().samplers().size();
        var bindings = new ArrayList<CompiledVFX.Binding>();
        var sb = new StringBuilder(declarations);
        for (var data : emission.data) {
            var slots = new VFXData.Slots(storage, uniform, texture);
            storage += data.storages();
            uniform += data.uniforms();
            texture += data.textures();
            bindings.add(new CompiledVFX.Binding(data, slots));
            sb.append(data.declare(slots));
        }
        var glsl = source(emission.kernel, groupSize,
                new Bindings(VARIABLES_BINDING, ENVIRONMENT_BINDING, GpuDevice.FIRST_TEXTURE_SLOT), sb.toString(), prologue,
                epilogue);
        return new CompiledVFX.Kernel(emission.kernel.name(), glsl, List.copyOf(bindings), queues);
    }

    @Override
    public VFXStage stage() {
        return stage.stage;
    }

    @Override
    public VFXSpace space() {
        return space;
    }

    @Override
    public ShaderExpr read(VFXAttribute attribute) {
        if (stage.stage == VFXStage.SPAWN) {
            fail(Component.translatable("vfx.error.no_particle"));
            return new ShaderExpr(attribute.initial(), attribute.type());
        }
        settleType(attribute.stored());
        stage.read.add(attribute.stored());
        return new ShaderExpr(attribute.variable(), attribute.type());
    }

    private void settleType(VFXAttribute attribute) {
        var type = draft.types.putIfAbsent(attribute.name(), attribute.type());
        if (type != null && type != attribute.type()) fail(clash(attribute, type));
    }

    @Override
    public ShaderExpr readStart(VFXAttribute attribute) {
        var value = read(attribute);
        if (stage.stage == VFXStage.SPAWN) return value;
        stage.readAtStart.add(attribute.stored());
        return new ShaderExpr(Emission.atStart(attribute.stored()), attribute.stored().type());
    }

    @Override
    public String writeStart(VFXAttribute attribute) {
        return readStart(attribute).code();
    }

    @Override
    public ShaderExpr readSource(VFXAttribute attribute) {
        if (stage.stage != VFXStage.INITIALIZE) {
            fail(Component.translatable("vfx.error.no_source"));
            return new ShaderExpr(attribute.initial(), attribute.type());
        }
        stage.readFromSource.add(attribute.stored());
        // what nothing set off comes from where the emitter is
        if (placed && attribute == VFXAttributes.POSITION) return new ShaderExpr("(pv_birth < pv_spawned ? "
                + objectToSimulation(new ShaderExpr("pv_ownPlace", GlslType.VEC3), Meaning.POSITION) + " : " + attribute.variable(QueueGlsl.SOURCE) + ")", GlslType.VEC3);
        return new ShaderExpr(attribute.variable(QueueGlsl.SOURCE), attribute.type());
    }

    @Override
    public void fire(Firing firing, String amount) {
        if (user() != null && !VFXStructure.targets(compilingNode()).isEmpty()) {
            fail(Component.translatable("vfx.error.group_trigger"));
            return;
        }
        var name = stage.kernel.name().replaceAll("\\W+", "_") + "_" + stage.triggers.size();
        boolean spread = firing == Firing.ALONG_TIME || firing == Firing.ALONG_PATH;
        var trigger = new Emission.Trigger(name, firing, List.copyOf(VFXStructure.targets(compilingNode())),
                spread ? QueueGlsl.leftOver(name) : null);
        if (spread) {
            stage.read.add(trigger.leftOver());
            stage.read.add(VFXAttributes.PARTICLE_ID);
            stage.written.add(trigger.leftOver());
        }
        if (firing == Firing.ALONG_PATH) {
            stage.read.add(VFXAttributes.POSITION);
            stage.readAtStart.add(VFXAttributes.POSITION);
        }
        stage.triggers.add(trigger);
        line(trigger.amount() + " = " + amount + ";");
    }

    @Override
    public ShaderExpr isNewborn() {
        return new ShaderExpr("pv_newborn", GlslType.BOOL);
    }

    @Override
    public String write(VFXAttribute attribute) {
        // assigning one component keeps the others
        if (attribute.alias() != null) stage.read.add(attribute.stored());
        settleType(attribute.stored());
        stage.written.add(attribute.stored());
        return attribute.variable();
    }

    @Override
    public boolean isBornWith(VFXAttribute attribute) {
        var stored = attribute.stored();
        return stage.written.contains(stored) || writtenBefore.contains(stored);
    }

    @Override
    public boolean isWritten(VFXAttribute attribute) {
        var stored = attribute.stored();
        if (isBornWith(stored)) return true;
        if (stage.stage != VFXStage.UPDATE) return false;
        if (writtenLater.getOrDefault(systemIndex, Set.of()).contains(stored)) return true;
        draft.missed.add(stored);
        return false;
    }

    @Override
    public void place() {
        stage.places = true;
    }

    @Override
    public boolean isPlaced(boolean here) {
        return stage.places || !here && stage.stage == VFXStage.UPDATE && draft.updates.stream().anyMatch(update -> update.places);
    }

    @Override
    public boolean moves() {
        return moves;
    }

    @Override
    public void kill() {
        if (draft.grid() != null) {
            fail(Component.translatable("vfx.error.grid_dies"));
            return;
        }
        particlesDie = true;
        line("p_alive = false;");
    }

    @Override
    public void hide() {
        if (stage.stage != VFXStage.OUTPUT || draft.grid() != null) fail(Component.translatable("vfx.error.cannot_hide"));
        else {
            stage.hides = true;
            line("p_alive = false;");
        }
    }

    @Override
    public ShaderExpr deltaTime() {
        return new ShaderExpr("pv_dt", GlslType.FLOAT);
    }

    @Override
    public ShaderExpr random(int index) {
        if (isPerStrip()) return new ShaderExpr("pv_randomOf(" + stripKey() + ", " + salt(index) + ")", GlslType.FLOAT);
        if (stage.stage != VFXStage.SPAWN) stage.read.add(VFXAttributes.PARTICLE_ID);
        return new ShaderExpr("pv_random(" + salt(index) + ")", GlslType.FLOAT);
    }

    @Override
    public ShaderExpr randomEachStep(int index) {
        if (stage.stage != VFXStage.SPAWN) stage.read.add(VFXAttributes.PARTICLE_ID);
        return new ShaderExpr("pv_random(pv_hash(" + salt(index) + " ^ uint(pv_stepIndex)))", GlslType.FLOAT);
    }

    @Override
    public ShaderExpr number() {
        return read(isPerStrip() ? VFXAttributes.STRIP_INDEX : VFXAttributes.PARTICLE_ID);
    }

    @Override
    public String stripKey() {
        return KernelInterface.stripKey(read(VFXAttributes.STRIP_INDEX).code());
    }

    private boolean isPerStrip() {
        return Per.STRIP.equals(VFXContext.optionOf(compilingNode(), Per.OPTION, String.class, Per.PARTICLE));
    }

    @Override
    public int perStrip() {
        return draft.perStrip();
    }

    @Override
    public String salt(int index) {
        var node = compilingNode();
        int hash = node == null ? 0 : node.getUid().hashCode();
        for (var use : uses) hash = hash * 31 + use.block.getUid().hashCode();
        for (var call : calls()) hash = hash * 31 + call.getUid().hashCode();
        hash = hash * 31 + index * 0x9E3779B9;
        return Integer.toUnsignedString(hash) + "u";
    }

    @Override
    public ShaderExpr toSimulation(ShaderExpr value, Meaning meaning, VFXSpace from) {
        if (meaning == Meaning.PLAIN) return value;
        return switch (from) {
            case LOCAL -> objectToSimulation(!hasPlace() ? value : new ShaderExpr(switch (meaning) {
                case POSITION -> "(pv_rotate(pv_ownTurn, " + value + ") + pv_ownPlace)";
                case ROTATION -> "pv_multiply(pv_ownTurn, " + value + ")";
                default -> "pv_rotate(pv_ownTurn, " + value + ")";
            }, value.type()), meaning);
            case WORLD -> worldToSimulation(meaning != Meaning.POSITION ? value
                    : new ShaderExpr("(" + value.code() + " - pv_worldOrigin)", GlslType.VEC3), meaning);
        };
    }

    @Override
    public ShaderExpr fromSimulation(ShaderExpr value, Meaning meaning, VFXSpace to) {
        if (meaning == Meaning.PLAIN) return value;
        return switch (to) {
            case LOCAL -> {
                var object = simulationToObject(value, meaning);
                yield !hasPlace() ? object : new ShaderExpr(switch (meaning) {
                    case POSITION -> "pv_rotate(pv_conjugate(pv_ownTurn), " + object + " - pv_ownPlace)";
                    case ROTATION -> "pv_multiply(pv_conjugate(pv_ownTurn), " + object + ")";
                    default -> "pv_rotate(pv_conjugate(pv_ownTurn), " + object + ")";
                }, value.type());
            }
            case WORLD -> {
                var world = simulationToWorld(value, meaning);
                yield meaning != Meaning.POSITION ? world
                        : new ShaderExpr("(" + world.code() + " + pv_worldOrigin)", GlslType.VEC3);
            }
        };
    }

    @Override
    public ShaderExpr objectToSimulation(ShaderExpr value, Meaning meaning) {
        return space == VFXSpace.LOCAL ? value : transformed(true, value, meaning);
    }

    @Override
    public ShaderExpr simulationToObject(ShaderExpr value, Meaning meaning) {
        return space == VFXSpace.LOCAL ? value : transformed(false, value, meaning);
    }

    /** A spawner has no particle, and what the place is given may need one. */
    private boolean hasPlace() {
        return placed && stage.stage != VFXStage.SPAWN;
    }

    /** Has the kernel know where the emitter is before anything else happens in it. */
    private void settlePlace() {
        if (!hasPlace()) return;
        compileNode(draft.chain.initialize().model(), ctx -> {
            line("vec3 pv_ownPlace = " + ctx.input(InitializeContext.PLACE) + ";");
            line("vec4 pv_ownTurn = pv_euler(" + ctx.input(InitializeContext.TURN) + ");");
        });
        if (stage.stage != VFXStage.INITIALIZE) return;
        line(write(VFXAttributes.POSITION) + " = " + objectToSimulation(new ShaderExpr("pv_ownPlace", GlslType.VEC3), Meaning.POSITION) + ";");
        // a mesh stands as the emitter does; what faces the camera is not to stop doing so
        if (space == VFXSpace.LOCAL && draft.chain.outputs().stream().allMatch(output -> output.context().shape() == CompiledVFX.Shape.MESH)) {
            line(write(VFXAttributes.ORIENTATION) + " = pv_ownTurn;");
        }
    }

    private static boolean isPlaced(NodeModel initialize) {
        return Stream.of(InitializeContext.PLACE, InitializeContext.TURN).map(initialize.getInputsById()::get).anyMatch(port -> port != null
                && (port.isConnected() || port.getEmbeddedValue() != null && port.getEmbeddedValue().getValue() instanceof Vector3f at && at.lengthSquared() > 0));
    }

    @Override
    public ShaderExpr worldToSimulation(ShaderExpr value, Meaning meaning) {
        return space == VFXSpace.WORLD ? value : transformed(false, value, meaning);
    }

    @Override
    public ShaderExpr simulationToWorld(ShaderExpr value, Meaning meaning) {
        return space == VFXSpace.WORLD ? value : transformed(true, value, meaning);
    }

    @Override
    public String worldLength() {
        return space == VFXSpace.WORLD ? "1.0" : "length(mat3(pv_object) * vec3(0.0, 1.0, 0.0))";
    }

    @Override
    public ShaderExpr system(SystemValue value) {
        return value.expression();
    }

    private static ShaderExpr transformed(boolean toWorld, ShaderExpr value, Meaning meaning) {
        return new ShaderExpr(KernelInterface.transformed(toWorld, value.code(), meaning), value.type());
    }

    @Override
    @Nullable
    public ShaderExpr given(String input) {
        return uses.isEmpty() ? null : uses.getLast().given.get(input);
    }

    @Override
    public VFXInput object(String port) {
        var input = compilingNode() == null ? null : compilingNode().getInputsById().get(port);
        return object(input, uses.size());
    }

    private VFXInput object(@Nullable PortModel input, int depth) {
        var given = given(input, uses.subList(0, depth), calls(), new HashSet<>());
        if (given.variable == null || !isExposed(given.variable)) return new VFXInput(null, given.value);
        objects.add(given.variable.getName());
        return new VFXInput(given.variable.getName(), given.value);
    }

    /** What an input is given that has one value for all, as long as no effect says otherwise, and whatever the group or function it is in is given. */
    public static VFXInput usual(@Nullable PortModel input) {
        return new VFXInput(null, given(input, List.of(), List.of(), new HashSet<>()).value);
    }

    /** @param value of the variable by itself, when it comes from one */
    private record Given(@Nullable IVariable variable, @Nullable Object value) {
    }

    /** @param uses the node {@code input} belongs to is in; so it is in {@code calls}, within the last of them */
    private static Given given(@Nullable PortModel input, List<Use> uses, List<SubgraphNodeModel> calls, Set<PortModel> seen) {
        if (input == null || !seen.add(input)) return new Given(null, null);
        if (!input.isConnected()) {
            var constant = input.getEmbeddedValue();
            return new Given(null, constant == null ? null : constant.getValue());
        }
        var from = input.getFirstConnectedPort() instanceof PortModel source ? source.getNodeModel() : null;
        if (from instanceof IConstantNode constant) {
            return new Given(null, constant.tryGetValue(constant.getDataType()).result().orElse(null));
        }
        if (from instanceof NodeModel asked && nodeOf(asked) instanceof GroupInputNode wanted) {
            var given = uses.isEmpty() ? null : uses.getLast().block.getInputsById().get(wanted.name());
            return given != null && given.getDataTypeHandle().equals(input.getDataTypeHandle()) ? given(given, uses.subList(0, uses.size() - 1), List.of(), seen)
                    : given(asked.getInputsById().get(GroupInputNode.DEFAULT), uses, calls, seen);
        }
        if (from instanceof SubgraphNodeModel call) {
            var within = new ArrayList<>(calls);
            within.add(call);
            return given(sourceOf(call, (PortModel) input.getFirstConnectedPort()), uses, within, seen);
        }
        if (!(from instanceof IVariableNode node) || node.getVariable() == null) return new Given(null, null);
        var outside = calls.isEmpty() || !(node.getVariable() instanceof VariableDeclarationModelBase variable) ? null : inputOf(calls.getLast(), variable);
        if (outside != null) return given(outside, uses, calls.subList(0, calls.size() - 1), seen);
        return new Given(node.getVariable(), EvaluationEnvironment.defaultValueOf(node.getVariable()));
    }

    @Override
    @Nullable
    public OtherParticles other(String name) {
        for (int i = 0; i < chains.size(); i++) {
            var context = chains.get(i).initialize().context();
            if (i == systemIndex || name.isEmpty() || !context.name().equals(name)) continue;
            int index = i;
            var other = stage.others.computeIfAbsent(index, key -> new OtherParticles(this, index, context));
            stage.data.add(other);
            return other;
        }
        return !name.isEmpty() && draft.chain.initialize().context().name().equals(name) ? own() : null;
    }

    @Override
    @Nullable
    public OtherParticles source(String name) {
        var sections = VFXStructure.triggers(draft.chain.initialize().model());
        OtherParticles found = null;
        for (int i = 0; i < chains.size(); i++) {
            var chain = chains.get(i);
            if (!name.isEmpty() && !chain.initialize().context().name().equals(name) || chain.updates().stream().noneMatch(update -> sections.contains(update.model()))) continue;
            if (found != null) return null;
            int index = i;
            found = i == systemIndex ? own() : stage.others.computeIfAbsent(index, key -> new OtherParticles(this, index, chain.initialize().context()));
        }
        if (found != null) stage.data.add(found);
        return found;
    }

    @Override
    public OwnParticles own() {
        var own = (OwnParticles) stage.others.computeIfAbsent(systemIndex, key -> new OwnParticles(this, systemIndex,
                draft.chain.initialize().context()));
        stage.data.add(own);
        return own;
    }

    @Override
    @Nullable
    public GridShape grid() {
        return draft.grid();
    }

    @Override
    public ShaderExpr cell() {
        return new ShaderExpr("pv_cellAt(pv_slot)", GlslType.IVEC3);
    }

    @Override
    @Nullable
    public GridTarget target(String name) {
        for (int i = 0; i < chains.size(); i++) {
            var context = chains.get(i).initialize().context();
            if (!context.isGrid() || !(name.isEmpty() ? i == systemIndex : context.name().equals(name))) continue;
            int index = i;
            // what is left for a grid by one emitted before it has to be known to both
            var target = stage.targets.computeIfAbsent(index, key -> new GridTarget(this, index, context, deposits.computeIfAbsent(index, any -> new Deposits())));
            stage.data.add(target);
            return target;
        }
        return null;
    }

    @Override
    public ShaderExpr iteration() {
        stage.counts = true;
        return new ShaderExpr("pv_iteration", GlslType.INT);
    }

    @Override
    @Nullable
    public ShaderExpr sheet(int columns, int rows) {
        if (columns * rows > 1) stage.sheet = new Vector2i(columns, rows);
        // a material may have one of its own
        if (stage.stage == VFXStage.OUTPUT) return new ShaderExpr("float(max(pv_columns * pv_rows, 1))", GlslType.FLOAT);
        int pictures = draft.chain.outputs().stream().map(Step::context).filter(QuadOutputContext.class::isInstance)
                .map(QuadOutputContext.class::cast).mapToInt(quad -> quad.columns() * quad.rows()).max().orElse(1);
        if (columns * rows > 1) pictures = columns * rows;
        return pictures > 1 ? new ShaderExpr(pictures + ".0", GlslType.FLOAT) : null;
    }

    /** What a module says near where it plays goes before what the output says. */
    private static Vector2i sheet(Draft draft, Emission emission, @Nullable QuadOutputContext quad) {
        if (emission.sheet != null) return emission.sheet;
        for (var update : draft.updates.reversed()) {
            if (update.sheet != null) return update.sheet;
        }
        return quad == null ? new Vector2i(1) : new Vector2i(quad.columns(), quad.rows());
    }

    @Override
    public int iterations() {
        return iterations;
    }

    @Override
    public StripData strips() {
        for (var attribute : StripData.READS) read(attribute);
        stage.data.add(StripData.INSTANCE);
        return StripData.INSTANCE;
    }

    @Override
    @Nullable
    public SmokeData smoke(String name) {
        int found = smoking(name);
        if (found < 0) return null;
        var smoke = new SmokeData(found);
        use(smoke);
        return smoke;
    }

    @Override
    @Nullable
    public LiquidFlow liquid(String name) {
        int found = found(name, chain -> liquidOf(chain) != null);
        if (found < 0) return null;
        var liquid = new LiquidFlow(found);
        use(liquid);
        return liquid;
    }

    @Override
    @Nullable
    public LiquidSettings liquid() {
        return liquidOf(chains.get(systemIndex));
    }

    @Nullable
    private static LiquidSettings liquidOf(Chain chain) {
        var found = new ArrayList<LiquidSettings>();
        for (var step : chain.updates()) for (var block : step.blocks()) {
            has(block, each -> each instanceof LiquidBlock liquid && found.add(liquid.settings()), new HashSet<>());
        }
        return found.isEmpty() ? null : found.getFirst();
    }

    @Override
    public boolean feedSmoke(String name) {
        stage.feeds = smoking(name);
        return stage.feeds >= 0;
    }

    @Override
    public void draws(VFXInput mesh) {
        stage.mesh = mesh;
    }

    @Override
    public void places(VFXInput mesh) {
        draft.pieces = mesh;
    }

    @Override
    @Nullable
    public VFXInput pieces() {
        return draft.pieces;
    }

    private int smoking(String name) {
        return found(name, chain -> chain.outputs().stream().anyMatch(output -> output.context() instanceof SmokeOutputContext));
    }

    /** The first that fits and has the name; without one the system at hand comes before all others. */
    private int found(String name, Predicate<Chain> fits) {
        int found = -1;
        for (int i = 0; i < chains.size(); i++) {
            var chain = chains.get(i);
            if (!fits.test(chain)) continue;
            if (name.isEmpty() ? found < 0 || i == systemIndex : found < 0 && chain.initialize().context().name().equals(name)) found = i;
        }
        return found;
    }

    @Override
    public void use(VFXData data) {
        stage.data.add(data);
    }

    @Override
    public void include(String library) {
        addInclude(library);
    }

    @Override
    public void spawnRate(String amount, boolean steady) {
        line("pv_endless = true;");
        line("pv_births += max(" + amount + ", 0.0) * pv_active();");
        line("pv_waits(" + (steady ? amount + " <= 0.0 ? PV_NEVER : " : "") + "pv_untilOn());");
    }

    @Override
    public void spawnAmount(String amount) {
        line("pv_endless = true;");
        line("pv_births += max(" + amount + ", 0.0) * (pv_active() / max(pv_stepTime, 1e-6));");
        line("pv_waits(pv_untilOn());");
    }

    @Override
    public void spawnBurst(String count, String time, boolean steady) {
        line("pv_burstCount += floor(max(" + count + ", 0.0)) * pv_passes(max(" + time + ", 0.0));");
        line("pv_waits(" + (steady ? "pv_untilMoment(max(" + time + ", 0.0))" : "pv_untilOn()") + ");");
    }

    @Override
    public void spawnBursts(String count, String first, String period, boolean steady) {
        line("pv_burstCount += floor(max(" + count + ", 0.0)) * pv_repeats(max(" + first + ", 0.0), max(" + period + ", 1e-3));");
        line("pv_waits(" + (steady ? "pv_untilRepeat(max(" + first + ", 0.0), max(" + period + ", 1e-3))" : "pv_untilOn()") + ");");
    }

    @Override
    public boolean isSteady(String input) {
        return compilingNode() instanceof NodeModel node && VFXStructure.isSteady(node.getInputsById().get(input));
    }

    private void fail(Component reason) {
        var node = compilingNode();
        if (node != null) reportError(node, reason);
    }
}
