package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.gl.GlDevice;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.KernelInterface;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.runtime.VFXHost;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.joml.Vector3d;

import static org.lwjgl.opengl.GL15C.*;
import static org.lwjgl.opengl.GL31C.*;

/** Runs a graph without an effect or a screen, and reads its particles back to compare them with what they should be. */
final class VfxSim implements AutoCloseable {
    /** One living particle: its attributes by name, whole numbers as floats. */
    record Particle(int slot, Map<String, float[]> values) {
        float get(String attribute) {
            return get(attribute, 0);
        }

        float get(String attribute, int component) {
            var value = values.get(attribute);
            if (value == null) throw new IllegalStateException("No attribute " + attribute + " in " + values.keySet());
            return value[component];
        }
    }

    static final double STEP = VFXInstance.LONGEST_STEP;

    final VFXProgram program;
    final VFXInstance instance;
    private double time;
    private double step = STEP;
    private VFXPose pose = new VFXPose(new Matrix4f(), new Vector3d());

    VfxSim(Consumer<VFXGraph> build) {
        this(build, 12345);
    }

    VfxSim(Consumer<VFXGraph> build, int seed) {
        this(build, seed, false);
    }

    /** Keeps every attribute its blocks name, also those nothing reads. */
    static VfxSim keeping(Consumer<VFXGraph> build) {
        return new VfxSim(build, 12345, true);
    }

    VfxSim(VFXGraph graph) {
        this(graph, 12345, false);
    }

    private VfxSim(Consumer<VFXGraph> build, int seed, boolean keep) {
        this(built(build), seed, keep);
    }

    private static VFXGraph built(Consumer<VFXGraph> build) {
        var graph = new VFXGraph(false);
        build.accept(graph);
        return graph;
    }

    /** With its numbers beside the code, the way the editor plays a graph. */
    static VfxSim tunable(VFXGraph graph) {
        return new VfxSim(VFXCompiler.compile(graph, Set.of(), true), 12345);
    }

    private VfxSim(VFXGraph graph, int seed, boolean keep) {
        this(VFXCompiler.compile(graph, kept(graph, keep)), seed);
    }

    private static Set<VFXAttribute> kept(VFXGraph graph, boolean keep) {
        var kept = new HashSet<VFXAttribute>();
        for (var model : graph.graphModel.getNodeModels()) {
            if (!keep || !(model instanceof ContextNodeModel context)) continue;
            for (var block : context.getBlocks()) if (block.getNodeOptionById(AttributeOption.ATTRIBUTE) != null) kept.add(AttributeOption.of(block).stored());
        }
        return kept;
    }

    private VfxSim(CompiledVFX compiled, int seed) {
        program = VFXProgram.build(compiled);
        if (!program.problems().isEmpty()) {
            throw new IllegalStateException("The graph does not build: " + program.problems());
        }
        instance = new VFXInstance(program);
        instance.reset(seed);
    }

    /** From the beginning once more, with the same seed. */
    VfxSim again() {
        return again(instance.seed());
    }

    VfxSim again(int seed) {
        time = 0;
        instance.reset(seed);
        return this;
    }

    /** The length of the steps from here on, one tick at most. */
    VfxSim step(double seconds) {
        step = seconds;
        return this;
    }

    VfxSim at(Matrix4f localToWorld, Vector3d origin) {
        pose = new VFXPose(localToWorld, origin);
        return this;
    }

    /** From here on in a level, at a place in it. */
    VfxSim in(Level level, Vector3d origin) {
        instance.setHost(VFXHost.of(level));
        return at(new Matrix4f(), origin);
    }

    VfxSim in(VFXHost host, Vector3d origin) {
        instance.setHost(host);
        return at(new Matrix4f(), origin);
    }

    VfxSim run(double seconds) {
        return run(seconds, true);
    }

    VfxSim run(double seconds, boolean spawning) {
        int steps = (int) Math.round(seconds / step);
        double start = time;
        for (int i = 1; i <= steps; i++) {
            time = start + step * i;
            instance.advance(time, pose, spawning);
        }
        VFXScheduler.flush();
        return this;
    }

    List<Particle> particles() {
        return particles(0);
    }

    List<Particle> particles(int index) {
        return particles(instance, index);
    }

    static List<Particle> particles(VFXInstance instance, int index) {
        var system = instance.systems().get(index);
        var compiled = system.program().system();
        var state = read(system.state());
        int alive = state.getInt(KernelInterface.ALIVE);
        int list = state.getInt(KernelInterface.ALIVE + 8);
        var lists = read(system.lists());
        var attributes = read(system.attributes());
        var layout = compiled.layout();
        var particles = new ArrayList<Particle>();
        for (int i = 0; i < alive; i++) {
            int slot = lists.getInt((compiled.capacity() * (1 + list) + i) * 4);
            var values = new HashMap<String, float[]>();
            for (var attribute : layout.attributes()) {
                var value = new float[attribute.words()];
                for (int c = 0; c < value.length; c++) {
                    int at = (slot * layout.stride() + layout.offset(attribute) + c) * 4;
                    value[c] = attribute.type() == GlslType.INT || attribute.type() == GlslType.BOOL
                            ? attributes.getInt(at) : attributes.getFloat(at);
                }
                values.put(attribute.name(), value);
            }
            particles.add(new Particle(slot, values));
        }
        return particles;
    }

    /** What the GPU itself says, without the few frames a readback takes. */
    int state(int index, int offset) {
        return read(instance.systems().get(index).state()).getInt(offset);
    }

    /** The state header and the spawners' slots, for a look at what went wrong. */
    String dump(int index) {
        var state = read(instance.systems().get(index).state());
        var sb = new StringBuilder();
        for (int at = 0; at < state.capacity(); at += 4) {
            sb.append(at == KernelInterface.STATE_HEADER ? " | " : " ");
            sb.append(at == 56 || at == 60 || at >= KernelInterface.STATE_HEADER ? "" + state.getFloat(at) : "" + state.getInt(at));
        }
        return sb.toString();
    }

    /**
     * ⚠️ Through a copy: read directly, NVIDIA's driver may answer from a shadow it took before the last indirect
     * dispatch, whatever barrier or {@code glFinish} comes first.
     */
    static ByteBuffer read(GpuBuffer buffer) {
        var data = ByteBuffer.allocateDirect((int) buffer.size()).order(ByteOrder.nativeOrder());
        int staging = glGenBuffers();
        glBindBuffer(GL_COPY_WRITE_BUFFER, staging);
        glBufferData(GL_COPY_WRITE_BUFFER, buffer.size(), GL_STREAM_READ);
        glBindBuffer(GL_COPY_READ_BUFFER, GlDevice.idOf(buffer));
        glCopyBufferSubData(GL_COPY_READ_BUFFER, GL_COPY_WRITE_BUFFER, 0, 0, buffer.size());
        glGetBufferSubData(GL_COPY_WRITE_BUFFER, 0, data);
        glBindBuffer(GL_COPY_READ_BUFFER, 0);
        glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
        glDeleteBuffers(staging);
        return data;
    }

    static double mean(List<Particle> particles, ToDoubleFunction<Particle> of) {
        return particles.stream().mapToDouble(of).average().orElse(Double.NaN);
    }

    static double max(List<Particle> particles, ToDoubleFunction<Particle> of) {
        return particles.stream().mapToDouble(of).max().orElse(Double.NaN);
    }

    static double min(List<Particle> particles, ToDoubleFunction<Particle> of) {
        return particles.stream().mapToDouble(of).min().orElse(Double.NaN);
    }

    static double length(Particle p, String attribute) {
        double sum = 0;
        for (var c : p.values.get(attribute)) sum += c * c;
        return Math.sqrt(sum);
    }

    static boolean distinct(List<Particle> particles, ToDoubleFunction<Particle> of) {
        var seen = new HashSet<Double>();
        return particles.stream().allMatch(p -> seen.add(of.applyAsDouble(p)));
    }

    @Override
    public void close() {
        instance.close();
    }
}
