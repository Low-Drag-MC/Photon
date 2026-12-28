package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.ComputeGraphCompiler;
import com.lowdragmc.kilagraph.rendertype.compiler.StageError;
import com.lowdragmc.photon.client.vfx.attribute.AttributeLayout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * A graph as programs: everything a runtime needs, and nothing of the graph itself.
 *
 * @param inputs       what all its kernels share: the exposed variables, the built-in values and the textures
 * @param objects      exposed variables no uniform holds: the meshes and volumes it reads
 * @param queues       where births and messages wait that a particle or code asked for
 * @param inputEvents  the events code can send into it
 * @param outputEvents the events it tells code about
 */
public record CompiledVFX(ComputeGraphCompiler.Inputs inputs, Set<String> objects, List<ParticleSystem> systems, List<Queue> queues,
                          List<InputEvent> inputEvents, List<OutputEvent> outputEvents, List<StageError> errors) {

    /** Whether anything in it waits for that event. */
    public boolean hears(String event) {
        return inputEvents.stream().anyMatch(input -> input.name().equals(event));
    }

    /** Whether anything in it depends on the exposed variable of that name. */
    public boolean uses(String variable) {
        return inputs.variableFields().containsKey(variable) || inputs.variableSamplers().containsKey(variable) || objects.contains(variable);
    }

    /** Whether every system has some way to lose its particles once nothing new is born. */
    public boolean particlesDie() {
        return systems.stream().allMatch(ParticleSystem::particlesDie);
    }

    /**
     * @param slots        floats the spawners keep between steps, after the state's header
     * @param particlesDie whether anything ends a particle
     * @param level        how many systems of the graph feed into it one after the other: lower ones step first
     * @param queue        the index of the queue its triggered births come from, -1 without any
     * @param looped       whether some of those only arrive in the step after the one that asked for them
     */
    public record ParticleSystem(UUID id, int capacity, VFXSpace space, AttributeLayout layout, int slots, boolean particlesDie,
                                 int level, int queue, boolean looped, Kernel spawn, Kernel initialize, List<Pass> passes,
                                 List<Output> outputs) {
    }

    /** One go over the living particles. */
    public record Pass(Kernel kernel, int times) {
    }

    /**
     * @param glsl   complete but for its {@code #moj_import} lines
     * @param queues those it writes to
     */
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

    /** What an output makes of a particle. */
    public enum Shape {
        QUAD, MESH, RIBBON, LIGHT;

        /** Whether it is drawn, with materials and render settings. */
        public boolean isDrawn() {
            return this != LIGHT;
        }
    }

    /**
     * @param kernel  runs the output's blocks and then what {@link OutputGlsl} adds for the materials at hand
     * @param written attributes something gives a value; the others are what a new particle has
     * @param columns the sprite sheet
     * @param ribbon  how particles join, for {@link Shape#RIBBON}
     * @param light   for {@link Shape#LIGHT}
     * @param look    how it is drawn, unless the playing object says otherwise
     */
    public record Output(UUID id, String name, Shape shape, Kernel kernel, Set<VFXAttribute> written, String lighting,
                         String sort, boolean culls, int columns, int rows, @Nullable Ribbon ribbon,
                         @Nullable LightGlsl.Settings light, OutputLook look) {
    }

    /** The options of a {@link RibbonOutputContext}. */
    public record Ribbon(String connect, String texture) {
    }
}
