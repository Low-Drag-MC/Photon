package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.ComputeGraphCompiler;
import com.lowdragmc.kilagraph.rendertype.compiler.StageError;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.Reactions;
import com.lowdragmc.photon.client.gameobject.particle.renderer.RibbonSection;
import com.lowdragmc.photon.client.gpu.ComputeCompileException;
import com.lowdragmc.photon.client.vfx.attribute.AttributeLayout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXInput;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.grid.GridShape;
import com.lowdragmc.photon.client.vfx.liquid.LiquidLook;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import com.lowdragmc.photon.client.vfx.smoke.SmokeSettings;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;

/**
 * A graph as programs, independent of the graph itself.
 *
 * @param objects  exposed variables no uniform holds: the meshes and volumes it reads
 * @param borrowed the nodes of other graphs with code in here, and the block of this graph that each is there for
 * @param tuned    the numbers of the graph, when they are not part of the code
 */
public record CompiledVFX(ComputeGraphCompiler.Inputs inputs, Set<String> objects, List<ParticleSystem> systems, List<Queue> queues,
                          List<InputEvent> inputEvents, List<OutputEvent> outputEvents, List<StageError> errors,
                          Map<UUID, UUID> borrowed, @Nullable float[] tuned) {

    /** Whether nothing but values sets the two apart, which what plays the one can take over from the other. */
    public boolean isLike(CompiledVFX other) {
        return tuned != null && other.tuned != null && errors.isEmpty() && other.errors.isEmpty()
                && inputs.samplers().equals(other.inputs.samplers()) && inputs.samplerDefaults().equals(other.inputs.samplerDefaults())
                && inputs.variableFields().equals(other.inputs.variableFields()) && inputs.variableSamplers().equals(other.inputs.variableSamplers())
                && objects.equals(other.objects) && queues.equals(other.queues) && inputEvents.equals(other.inputEvents)
                && alike(outputEvents, other.outputEvents, OutputEvent::isLike) && alike(systems, other.systems, ParticleSystem::isLike);
    }

    /** The same with the values of another that {@link #isLike} it. */
    public CompiledVFX with(CompiledVFX other) {
        return new CompiledVFX(other.inputs, objects, systems, queues, inputEvents, other.outputEvents, errors, other.borrowed, other.tuned);
    }

    /** Writes {@link #tuned} into the block of variables that begins at {@code base}. */
    public void writeTuned(Std140Layout block, ByteBuffer target, int base) {
        if (tuned == null) return;
        int at = base + Objects.requireNonNull(block.member(TunedValues.NAME)).offset();
        for (int i = 0; i < tuned.length; i++) target.putFloat(at + i * 4, tuned[i]);
    }

    private static <T> boolean alike(List<T> some, List<T> others, BiPredicate<T, T> alike) {
        if (some.size() != others.size()) return false;
        for (int i = 0; i < some.size(); i++) {
            if (!alike.test(some.get(i), others.get(i))) return false;
        }
        return true;
    }

    /** Whether all that its kernels read is there: {@link VFXData#isReady}. */
    public boolean hasData(Function<String, Object> values) {
        // every one of them, so that all are under way
        return systems.stream().flatMap(ParticleSystem::kernels).flatMap(kernel -> kernel.data.stream()).distinct()
                .filter(each -> !each.data.isReady(values)).count() == 0;
    }

    /** What the driver refused, as a node of this graph. */
    public Problem problem(ComputeCompileException refused) {
        var problem = Problem.of(refused);
        var user = problem.node() == null ? null : borrowed.get(problem.node());
        return user == null ? problem : new Problem(problem.text(), user);
    }

    public boolean hears(String event) {
        return inputEvents.stream().anyMatch(input -> input.name().equals(event));
    }

    public boolean uses(String variable) {
        return inputs.variableFields().containsKey(variable) || inputs.variableSamplers().containsKey(variable) || objects.contains(variable);
    }

    public boolean particlesDie() {
        return systems.stream().allMatch(ParticleSystem::particlesDie);
    }

    /**
     * @param grid   null when its particles come and go
     * @param slots  floats the spawners keep between steps, after the state's header
     * @param level  how many systems of the graph feed into it one after the other: lower ones step first
     * @param queue  the index of the queue its triggered births come from, -1 without any
     * @param looped whether some of those only arrive in the step after the one that asked for them
     */
    public record ParticleSystem(UUID id, int capacity, VFXSpace space, @Nullable GridShape grid, AttributeLayout layout, int slots, boolean particlesDie,
                                 int level, int queue, boolean looped, Kernel spawn, Kernel initialize, List<Pass> passes,
                                 List<Output> outputs) {
        private Stream<Kernel> kernels() {
            return Stream.of(Stream.of(spawn, initialize), passes.stream().map(Pass::kernel), outputs.stream().map(Output::kernel))
                    .flatMap(some -> some).filter(Objects::nonNull);
        }

        private boolean isLike(ParticleSystem other) {
            return id.equals(other.id) && capacity == other.capacity && space == other.space && Objects.equals(grid, other.grid)
                    && layout.equals(other.layout) && slots == other.slots && particlesDie == other.particlesDie && level == other.level
                    && queue == other.queue && looped == other.looped && spawn.isLike(other.spawn) && initialize.isLike(other.initialize)
                    && alike(passes, other.passes, Pass::isLike) && alike(outputs, other.outputs, Output::isLike);
        }
    }

    /** @param first which iteration of its stage it begins with, of {@code all}; -1 when it does not ask */
    public record Pass(Kernel kernel, int times, int first, int all) {
        private boolean isLike(Pass other) {
            return kernel.isLike(other.kernel) && times == other.times && first == other.first && all == other.all;
        }
    }

    /** @param glsl complete but for its {@code #moj_import} lines */
    public record Kernel(String name, String glsl, List<Binding> data, List<QueueBinding> queues) {
        private boolean isLike(Kernel other) {
            return name.equals(other.name) && glsl.equals(other.glsl) && queues.equals(other.queues)
                    && alike(data, other.data, (mine, theirs) -> mine.slots.equals(theirs.slots) && mine.data.isLike(theirs.data));
        }
    }

    public record Binding(VFXData data, VFXData.Slots slots) {
    }

    /** @param queue an index into {@link CompiledVFX#queues} */
    public record QueueBinding(int queue, int storage) {
    }

    /**
     * A buffer of uints: a header with the number of entries and of records, then {@code capacity} entries, each the
     * index of a record, then the records. A record is the share of the step left when it was made, then attributes
     * in {@code space}.
     */
    public record Queue(int capacity, VFXSpace space, AttributeLayout layout) {
        public static final int HEADER = 4;

        public int recordWords() {
            return 1 + layout.stride();
        }

        /** The word the first record starts at. */
        public int records() {
            return HEADER + capacity;
        }

        public long bytes() {
            return 4L * (records() + (long) capacity * recordWords());
        }
    }

    /** @param stage the node that waits for it */
    public record InputEvent(String name, int queue, UUID stage) {
    }

    /** What may be sent along with {@code event}. */
    public List<VFXAttribute> parameters(InputEvent event) {
        return queues.get(event.queue).layout().attributes().stream().filter(attribute -> !VFXAttributes.isInternal(attribute)).toList();
    }

    /** Its queue is in world axes. */
    public record OutputEvent(String name, int queue, Reactions reactions) {
        private boolean isLike(OutputEvent other) {
            return name.equals(other.name) && queue == other.queue;
        }
    }

    public enum Shape {
        QUAD, MESH, RIBBON, SURFACE, LIGHT, SMOKE, LIQUID, FEED, HAZE;

        public boolean isDrawn() {
            return this != LIGHT && this != FEED && this != HAZE;
        }

        /** Smoke and liquids are drawn in a way of their own. */
        public boolean hasMaterial() {
            return isDrawn() && this != SMOKE && this != LIQUID;
        }
    }

    /** Of particles that are drawn, in blocks from the camera. */
    public record Range(float nearest, float farthest) {
        /** Its square is still a number. */
        public static final float ENDLESS = 1e18f;
    }

    /**
     * @param kernel    runs the output's blocks and then what {@link OutputGlsl} adds for the materials at hand
     * @param written   attributes something gives a value; the others are what a new particle has
     * @param places    whether its blocks have a say in where a particle is, how large, or whether it is shown at all
     * @param range     null for all
     * @param spread    how much, as a share of it, the distance at which one of them comes or goes differs from the next
     * @param meshSizes the share of the picture's height a particle takes up at least with each of several meshes; null
     *                  for the meshes to go by weight or index
     * @param pieces    whether each particle is one piece of the mesh, see {@code MeshPieces}
     * @param surface   the grid whose cells it joins to a sheet
     * @param feeds     the system whose smoke it is one more source of, or -1
     * @param fills     whether its particles fill the space around them with smoke
     * @param mesh      what it draws instead of the model of its look
     * @param shadow    whether it is in the shadow map of a shader pack
     * @param look      how it is drawn, unless the playing object says otherwise
     */
    public record Output(UUID id, String name, Shape shape, Kernel kernel, Set<VFXAttribute> written, String lighting,
                         String sort, boolean culls, boolean places, @Nullable Range range, float spread, int columns, int rows, @Nullable Vector4f meshSizes, boolean pieces, @Nullable Ribbon ribbon, @Nullable GridShape surface,
                         @Nullable LightGlsl.Settings light, @Nullable SmokeSettings.Source smoke, @Nullable LiquidLook.Source liquid, int feeds, boolean fills, @Nullable VFXInput mesh, boolean shadow, OutputLook look) {
        private boolean isLike(Output other) {
            return id.equals(other.id) && name.equals(other.name) && shape == other.shape && kernel.isLike(other.kernel) && written.equals(other.written)
                    && lighting.equals(other.lighting) && sort.equals(other.sort) && culls == other.culls && places == other.places && Objects.equals(range, other.range) && spread == other.spread
                    && columns == other.columns && rows == other.rows && Objects.equals(meshSizes, other.meshSizes) && pieces == other.pieces && Objects.equals(ribbon, other.ribbon)
                    && Objects.equals(surface, other.surface) && Objects.equals(light, other.light) && feeds == other.feeds && fills == other.fills && Objects.equals(mesh, other.mesh) && shadow == other.shadow && look.equals(other.look)
                    && (smoke == null) == (other.smoke == null) && (smoke == null || smoke.box().equals(other.smoke.box()))
                    && (liquid == null) == (other.liquid == null) && (liquid == null || liquid.isLike(other.liquid));
        }
    }

    /**
     * The options of a {@link RibbonOutputContext}.
     *
     * @param section null for a band that faces the camera
     * @param carried whether each point takes the way it lies from the one before it
     */
    public record Ribbon(String connect, String texture, @Nullable RibbonSection section, boolean carried) {
    }
}
