package com.lowdragmc.photon.client.vfx.liquid;

import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.*;

import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.CommandList.UniformRange;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuVolume;
import com.lowdragmc.photon.client.vfx.box.Obstacles;
import com.lowdragmc.photon.client.vfx.box.VFXBox;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * What the particles of a liquid push each other about with: they leave their momentum on the nodes of a grid, there it
 * is evened out, and they take it from there again (the material point method). All that lasts is in the particles; the
 * grid is as good as new with every turn.
 *
 * <p>A step comes ahead of the update of the graph. What the forces there do to the velocities is taken for the push of
 * the next step, spread over its turns: so it does not matter how long a step is.</p>
 */
public final class LiquidGrid implements AutoCloseable {
    /** Nodes in all, whatever the settings ask for. */
    private static final double MOST_CELLS = 2_100_000;
    private static final int SOLID = GpuDevice.FIRST_TEXTURE_SLOT;
    static final int PARTS_BEFORE = 3, PARTS_OF_TURN = 4, PARTS_AFTER = 3;

    private LiquidSettings settings;
    private final LiquidKernels kernels;
    private final Obstacles obstacles;
    private final VFXBox box;
    private final List<AutoCloseable> owned = new ArrayList<>();
    private final GpuBuffer given, nodes;
    private final GpuVolume marks, solid, mirrors;
    /** Of the step being recorded. */
    private List<Runnable> parts = List.of();
    private int life = -1, step = -1;
    private float turnTime;

    private LiquidGrid(GpuDevice device, VFXSpace space, LiquidSettings settings, @Nullable LiquidKernels kernels) {
        this.settings = settings;
        this.kernels = kernels;
        this.obstacles = Obstacles.of(settings.box());
        this.box = place(space, settings);
        try {
            given = own(device.createBuffer("vfx liquid given", box.cellCount() * LiquidGlsl.NODE_BYTES));
            nodes = own(device.createBuffer("vfx liquid nodes", box.cellCount() * LiquidGlsl.NODE_BYTES));
            marks = own(device.createVolume("vfx liquid marks", GpuVolume.Format.RGBA16F, box.width, box.height, box.depth));
            solid = own(device.createVolume("vfx liquid solid", GpuVolume.Format.RGBA16F, box.width, box.height, box.depth));
            mirrors = own(device.createVolume("vfx liquid mirrors", GpuVolume.Format.R8, box.width, box.height, box.depth));
        } catch (RuntimeException e) {
            close();
            throw e;
        }
    }

    static LiquidGrid create(VFXProgram.SystemProgram program, LiquidSettings settings) {
        return new LiquidGrid(Objects.requireNonNull(GpuDevice.get()), program.system().space(), settings, LiquidKernels.build(program, settings));
    }

    /** Has the kernels for a system with a liquid begun with. */
    public static void prepare(VFXProgram.SystemProgram program) {
        var settings = program.liquid();
        if (settings != null) LiquidKernels.prepare(program, settings);
    }

    /** With one more cell on every side, for what the particles in the outermost ones leave there. */
    private static VFXBox place(VFXSpace space, LiquidSettings settings) {
        var size = settings.box().size();
        double cell = cell(space, settings);
        return new VFXBox(space, true, cells(size.x, cell), cells(size.y, cell), cells(size.z, cell), (float) cell);
    }

    /** The length of the edge of a cell. */
    private static double cell(VFXSpace space, LiquidSettings settings) {
        var size = settings.box().size();
        double cell = Math.max(settings.box().longest() / settings.box().cells(), Math.cbrt((double) size.x * size.y * size.z / MOST_CELLS));
        // so that floors and walls are where cells end
        if (space == VFXSpace.WORLD && settings.box().blocks() && cell < 1) cell = 1.0 / Math.round(1 / cell);
        return cell;
    }

    /** How far particles are from each other when it is at rest: each has a cube of that size for itself. */
    public static float spacing(VFXSpace space, LiquidSettings settings) {
        return (float) (cell(space, settings) / Math.cbrt(settings.perCell()));
    }

    private static int cells(float length, double cell) {
        return Math.max(1, Mth.ceil(length / cell - 1e-3)) + 2;
    }

    private <T extends AutoCloseable> T own(T resource) {
        owned.add(resource);
        return resource;
    }

    public VFXBox place() {
        return box;
    }

    /** As they are now: the numbers in them may change while it plays. */
    public LiquidSettings settings() {
        return settings;
    }

    /** The velocity of each cell, in cells a turn, and how full it is. */
    GpuBuffer nodes() {
        return nodes;
    }

    /** Seconds one turn of the latest step lasts. */
    float turnTime() {
        return turnTime;
    }

    /** Whether it has moved the particles of this life of the effect. */
    boolean holds(int life) {
        return this.life == life && turnTime > 0;
    }

    /** Plans the step that {@code context} is about, unless it has been taken already. */
    void begin(VFXDataContext context, CommandList commands) {
        parts = List.of();
        if (kernels == null || !context.within() || life == context.life() && step == context.step()) return;
        life = context.life();
        step = context.step();
        settings = Objects.requireNonNull(context.system().program().liquid());
        var pose = new VFXPose(context.localToWorld(), context.origin());
        box.place(pose, settings.box().center());
        int turns = Math.max(1, Mth.ceil(context.duration() * settings.turns() - 0.01f));
        float duration = context.duration(), time = turnTime = duration / turns;
        var shift = context.system().program().system().space() == VFXSpace.WORLD ? context.shift() : new Vector3f();
        var grids = new UniformRange[turns];
        for (int i = 0; i < turns; i++) {
            int turn = i;
            grids[i] = commands.uniforms(LiquidGlsl.GRID.size(), (buffer, base) -> {
                var grid = LiquidGlsl.GRID;
                box.write(grid, buffer, base, pose);
                grid.put(buffer, base, "ps_turnTime", time);
                grid.put(buffer, base, "ps_shift", shift.x, shift.y, shift.z);
                grid.put(buffer, base, "ps_rate", time / box.cell);
                float sound = LiquidGlsl.SOUND * settings.turns() * time;
                grid.put(buffer, base, "ps_stiffness", sound * sound);
                grid.put(buffer, base, "ps_bulk", LiquidGlsl.BULK * settings.turns() * time);
                grid.put(buffer, base, "ps_friction", settings.friction());
                grid.put(buffer, base, "ps_cohesion", settings.cohesion());
                grid.put(buffer, base, "ps_mass", 1 / settings.perCell());
                grid.put(buffer, base, "ps_mixing", 1 - (float) Math.exp(-settings.mixing() * duration));
                grid.putInts(buffer, base, "ps_turn", turn);
                grid.putInts(buffer, base, "ps_turns", turns);
                grid.putInts(buffer, base, "ps_outside", settings.outside().ordinal());
            });
        }
        parts = new ArrayList<>();
        parts.add(() -> {
            for (var each : obstacles.data(true)) {
                for (int i = 0; i < each.data().preparations(); i++) each.data().prepare(i, context, commands);
            }
        });
        parts.add(() -> {
            var dispatch = commands.kernel(kernels.marks()).uniform(LiquidGlsl.GRID_BINDING, grids[0]).image(0, marks, GpuAccess.WRITE);
            bind(obstacles.data(true), context, commands, dispatch);
            cells(dispatch);
        });
        parts.add(() -> cells(commands.kernel(kernels.normals()).uniform(LiquidGlsl.GRID_BINDING, grids[0]).volume(SOLID, marks, false)
                .image(0, solid, GpuAccess.WRITE).image(1, mirrors, GpuAccess.WRITE)));
        for (var grid : grids) {
            parts.add(() -> commands.fill(given.all(), 0));
            parts.add(() -> particles(context, commands, kernels.scatter(), grid, GpuAccess.READ)
                    .storage(LiquidGlsl.NODES, given.all(), GpuAccess.READ_WRITE).dispatchIndirect(context.system().groups()));
            parts.add(() -> {
                var dispatch = commands.kernel(kernels.nodes()).uniform(LiquidGlsl.GRID_BINDING, grid)
                        .storage(LiquidGlsl.NODES, given.all(), GpuAccess.READ)
                        .storage(LiquidGlsl.NODES + 1, nodes.all(), GpuAccess.WRITE).volume(SOLID, solid, false).volume(SOLID + 1, mirrors, false);
                bind(obstacles.data(false), context, commands, dispatch);
                cells(dispatch);
            });
            parts.add(() -> {
                var dispatch = particles(context, commands, kernels.gather(), grid, GpuAccess.READ_WRITE)
                        .storage(LiquidGlsl.NODES, nodes.all(), GpuAccess.READ).volume(SOLID, solid, false);
                bind(obstacles.data(false), context, commands, dispatch);
                dispatch.dispatchIndirect(context.system().groups());
            });
        }
        if (settings.mixing() <= 0) return;
        var last = grids[turns - 1];
        parts.add(() -> commands.fill(given.all(), 0));
        parts.add(() -> particles(context, commands, kernels.leave(), last, GpuAccess.READ)
                .storage(LiquidGlsl.NODES, given.all(), GpuAccess.READ_WRITE).dispatchIndirect(context.system().groups()));
        parts.add(() -> particles(context, commands, kernels.take(), last, GpuAccess.READ_WRITE)
                .storage(LiquidGlsl.NODES, given.all(), GpuAccess.READ).dispatchIndirect(context.system().groups()));
    }

    /** Each part needs those before it, but the same one of several liquids can go side by side. */
    void go(int part) {
        if (part < parts.size()) parts.get(part).run();
    }

    private CommandList.DispatchBuilder particles(VFXDataContext context, CommandList commands, ComputePipeline kernel, UniformRange grid,
                                                  GpuAccess attributes) {
        var system = context.system();
        return commands.kernel(kernel).uniform(LiquidGlsl.GRID_BINDING, grid).storage(ATTRIBUTES, system.attributes().all(), attributes)
                .storage(LISTS, system.lists().all(), GpuAccess.READ).storage(STATE, system.state().all(), GpuAccess.READ);
    }

    private static void bind(List<CompiledVFX.Binding> data, VFXDataContext context, CommandList commands, CommandList.DispatchBuilder dispatch) {
        for (var each : data) each.data().bind(context, commands, dispatch, each.slots());
    }

    private void cells(CommandList.DispatchBuilder dispatch) {
        dispatch.dispatch((box.width + 3) / 4, (box.height + 3) / 4, (box.depth + 3) / 4);
    }

    @Override
    public void close() {
        for (var resource : owned) {
            try {
                resource.close();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
        owned.clear();
    }
}
