package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.ComputeGraphCompiler;
import com.lowdragmc.kilagraph.rendertype.compiler.StageError;
import com.lowdragmc.photon.client.gpu.ComputeCompileException;
import com.lowdragmc.photon.client.gameobject.particle.renderer.RibbonSection;
import com.lowdragmc.photon.client.vfx.attribute.AttributeLayout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.grid.GridShape;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import com.lowdragmc.photon.client.vfx.smoke.SmokeSettings;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;

/**
 * A graph as programs, independent of the graph itself.
 *
 * @param objects  exposed variables no uniform holds: the meshes and volumes it reads
 * @param borrowed the nodes of other graphs with code in here, and the block of this graph that each is there for
 */
public record CompiledVFX(ComputeGraphCompiler.Inputs inputs, Set<String> objects, List<ParticleSystem> systems, List<Queue> queues,
                          List<InputEvent> inputEvents, List<OutputEvent> outputEvents, List<StageError> errors,
                          Map<UUID, UUID> borrowed) {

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
    }

    /** @param first which iteration of its stage it begins with, of {@code all}; -1 when it does not ask */
    public record Pass(Kernel kernel, int times, int first, int all) {
    }

    /** @param glsl complete but for its {@code #moj_import} lines */
    public record Kernel(String name, String glsl, List<Binding> data, List<QueueBinding> queues) {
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

    public record InputEvent(String name, int queue) {
    }

    /** Its queue is in world axes. */
    public record OutputEvent(String name, int queue) {
    }

    public enum Shape {
        QUAD, MESH, RIBBON, SURFACE, LIGHT, SMOKE, FEED;

        public boolean isDrawn() {
            return this != LIGHT && this != FEED;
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
     * @param range     null for all
     * @param meshSizes the share of the picture's height a particle takes up at least with each of several meshes; null
     *                  for the meshes to go by weight or index
     * @param surface   the grid whose cells it joins to a sheet
     * @param feeds     the system whose smoke it is one more source of, or -1
     * @param look      how it is drawn, unless the playing object says otherwise
     */
    public record Output(UUID id, String name, Shape shape, Kernel kernel, Set<VFXAttribute> written, String lighting,
                         String sort, boolean culls, @Nullable Range range, int columns, int rows, @Nullable Vector4f meshSizes, @Nullable Ribbon ribbon, @Nullable GridShape surface,
                         @Nullable LightGlsl.Settings light, @Nullable SmokeSettings smoke, int feeds, OutputLook look) {
    }

    /**
     * The options of a {@link RibbonOutputContext}.
     *
     * @param section null for a band that faces the camera
     */
    public record Ribbon(String connect, String texture, @Nullable RibbonSection section) {
    }
}
