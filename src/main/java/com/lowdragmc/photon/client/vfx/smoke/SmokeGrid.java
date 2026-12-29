package com.lowdragmc.photon.client.vfx.smoke;

import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.*;

import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.CommandList.UniformRange;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuSlice;
import com.lowdragmc.photon.client.gpu.GpuVolume;
import com.lowdragmc.photon.client.gpu.GpuVolume.Format;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.SmokeGlsl;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * The gas that the particles of one smoke output feed, in a box of cubic cells. The box of a local system is part of
 * the effect. In world space it lies along the world's axes and follows the effect by whole cells, so that the gas
 * stays where it is.
 *
 * <p>A step: the particles say what they give, the gas carries itself along, forces act on it, the pressure sees to it
 * that no cell gets more than it gives away, and light is measured for the picture.</p>
 */
public final class SmokeGrid implements AutoCloseable {
    /** Cells in all, whatever the settings ask for. */
    private static final double MOST_CELLS = 2_100_000;
    private static final int TEXTURES = GpuDevice.FIRST_TEXTURE_SLOT;
    // see vfx/smoke_plan.glsl
    private static final int REPORT = 64, REPORT_BYTES = 32;
    private static final int PLAN_BYTES = 104;
    /** Seconds without a particle after which what is left is made to vanish: in a closed box it might never. */
    private static final float PATIENCE = 10;
    /** The most time one step is good for. */
    private static final float LONGEST_STEP = 0.1f;
    /** As many steps a second as the settings are meant for. With others they come to the same in a second. */
    private static final float USUAL_STEPS = 60;
    /** How much of the pressure is still there a usual step later. */
    private static final double KEPT_PRESSURE = 0.98;
    /** The share of the box over which the gas thins out in the picture, towards its sides and towards its top. */
    private static final float FADE = 0.08f, FADE_UP = 0.18f;

    /**
     * What there was a few frames ago.
     *
     * @param at  {@link #clock} by then
     * @param low the first block of {@code BRICK} cells a side with anything in it; {@code high} the last
     */
    private record Report(double at, float smoke, float heat, int[] low, int[] high) {
        boolean isEmpty() {
            return smoke <= SmokeGlsl.NOTHING && heat <= SmokeGlsl.NOTHING;
        }
    }

    private static final int BRICK = 4;
    /** In seconds. */
    private static final double RECENT = 0.25;
    /** How often in a step the light of the fire goes on to the next bricks. */
    private static final int GLOW_ROUNDS = 3;

    private record Source(VFXInstance.SystemState system, CompiledVFX.Output output, ComputePipeline kernel) {
    }

    private final CompiledVFX.Output output;
    private final VFXProgram.SystemProgram program;
    private final VFXSpace space;
    private final SmokeKernels kernels;
    private final SmokeGlsl.Obstacles obstacles;
    public final int width, height, depth;
    /** The length of the edge of one. */
    public final float cell;

    private final List<Source> sources = new ArrayList<>(1);
    private final List<AutoCloseable> owned = new ArrayList<>();
    // what is there, what it was moved to, and what the forces made of that; then they change places
    private GpuVolume flow, movedFlow, nextFlow;
    private GpuVolume smoke, movedSmoke, nextSmoke;
    private GpuVolume pressure, pressureBefore;
    private final GpuVolume swirls, solid, divergence, addedSmoke, pull, addedHeat, light, bricks, glow;
    private final GpuBuffer splats, plan;

    private boolean fresh = true;
    /** How long it has run since it was empty. */
    private double clock;
    private float waiting;
    private float stepBefore;
    private float idle;
    /** The world position of its first corner; of a local one, from the effect. */
    private final Vector3d corner = new Vector3d();
    private final long[] cornerCell = new long[3];
    @Nullable
    private Report report;
    /** The one of other cells whose content it takes over with its first step. */
    @Nullable
    private SmokeGrid before;

    /** @param detail the share of the cells its settings ask for along each edge */
    private SmokeGrid(GpuDevice device, VFXProgram.SystemProgram program, CompiledVFX.Output output, SmokeKernels kernels, float detail) {
        this.output = output;
        this.program = program;
        this.space = program.system().space();
        this.kernels = kernels;
        var box = settings().box();
        this.obstacles = SmokeGlsl.Obstacles.of(box);
        var size = box.size();
        cell = cell(box, detail);
        width = cells(size.x);
        height = cells(size.y);
        depth = cells(size.z);
        try {
            flow = volume(device, "flow", Format.RGBA16F, 1);
            movedFlow = volume(device, "moved flow", Format.RGBA16F, 1);
            nextFlow = volume(device, "next flow", Format.RGBA16F, 1);
            smoke = volume(device, "density", Format.RGBA16F, 1);
            movedSmoke = volume(device, "moved density", Format.RGBA16F, 1);
            nextSmoke = volume(device, "next density", Format.RGBA16F, 1);
            pressure = volume(device, "pressure", Format.R32F, 1);
            pressureBefore = volume(device, "pressure before", Format.R32F, 1);
            swirls = volume(device, "swirls", Format.RGBA16F, 1);
            solid = volume(device, "solid", Format.R8, 1);
            divergence = volume(device, "divergence", Format.RG16F, 1);
            addedSmoke = volume(device, "added density", Format.RGBA16F, 2);
            pull = volume(device, "pull", Format.RGBA16F, 2);
            addedHeat = volume(device, "added heat", Format.R16F, 2);
            light = volume(device, "light", Format.RG16F, 2);
            bricks = volume(device, "bricks", Format.RGBA16F, BRICK);
            glow = volume(device, "glow", Format.R16F, BRICK);
            splats = own(device.createBuffer("vfx smoke splats", SmokeGlsl.splatBytes(cellCount())));
            plan = own(device.createBuffer("vfx smoke plan", PLAN_BYTES));
        } catch (RuntimeException e) {
            close();
            throw e;
        }
    }

    private static float cell(SmokeSettings.Box box, float detail) {
        var size = box.size();
        double edge = Math.max(size.x, Math.max(size.y, size.z)) / Math.max(box.cells() * detail, 8);
        return (float) Math.max(edge, Math.cbrt((double) size.x * size.y * size.z / MOST_CELLS));
    }

    /**
     * One with other cells that goes on with what is in this one, and closes it once it has that.
     *
     * @return this one when that would change next to nothing
     */
    public SmokeGrid resized(GpuDevice device, float detail) {
        float wanted = cell(settings().box(), detail);
        if (before != null || Math.abs(wanted / cell - 1) < 0.05f) return this;
        var next = new SmokeGrid(device, program, output, kernels, detail);
        next.sources.addAll(sources);
        next.clock = clock;
        next.waiting = waiting;
        next.idle = idle;
        next.fresh = fresh;
        next.before = this;
        return next;
    }

    /** What there is to see and to ask for a value now. */
    public SmokeGrid shown() {
        return before == null ? this : before;
    }

    /** Null when its kernels do not build. */
    @Nullable
    public static SmokeGrid create(GpuDevice device, VFXProgram.SystemProgram program, CompiledVFX.Output output, float detail) {
        var kernels = SmokeKernels.build(program, output);
        return kernels == null ? null : new SmokeGrid(device, program, output, kernels, detail);
    }

    /** Has what {@link #preload} waits for begun with. */
    public static void prepare(VFXProgram.SystemProgram program, CompiledVFX.Output output) {
        if (output.smoke() != null) SmokeKernels.prepare(program, output);
        else if (output.feeds() >= 0) SmokeKernels.prepareSplat(program, output);
    }

    /** @param output of a smoke, or one that feeds another's */
    public static void preload(VFXProgram.SystemProgram program, CompiledVFX.Output output) {
        SmokeKernels.splat(program, output);
        if (output.smoke() != null) SmokeKernels.build(program, output);
    }

    /** Has it fed by the particles of one more output. */
    public void feed(VFXInstance.SystemState system, CompiledVFX.Output output) {
        var kernel = SmokeKernels.splat(system.program(), output);
        if (kernel != null) sources.add(new Source(system, output, kernel));
    }

    private int cells(float length) {
        return Math.max(2, Mth.ceil(length / cell / BRICK - 1e-3f)) * BRICK;
    }

    private GpuVolume volume(GpuDevice device, String name, Format format, int share) {
        return own(device.createVolume("vfx smoke " + name, format, width / share, height / share, depth / share));
    }

    private <T extends AutoCloseable> T own(T resource) {
        owned.add(resource);
        return resource;
    }

    public CompiledVFX.Output output() {
        return output;
    }

    public SmokeSettings settings() {
        return program.smoke(output);
    }

    public long cellCount() {
        return (long) width * height * depth;
    }

    // ---- moving on ---------------------------------------------------------------------------

    /** Empties it with the next step. */
    public void reset() {
        fresh = true;
        clock = 0;
        waiting = 0;
        idle = 0;
        report = null;
    }

    /**
     * Has {@code seconds} go by. What is to be recorded for it comes back in parts: each needs those before it, but the
     * same one of several grids can go side by side.
     *
     * @param system the one it belongs to
     * @param time   of the effect, after them
     * @param pose   where the effect is by then
     */
    public List<Runnable> advance(CommandList commands, VFXScheduler.Recorder recorder, VFXInstance instance, VFXInstance.SystemState system,
                                  float seconds, float time, VFXPose pose) {
        clock += seconds;
        waiting += seconds;
        idle = sources.stream().anyMatch(source -> source.system.alive() > 0) ? 0 : idle + seconds;
        if (waiting < shortestStep(instance.distance()) - 1e-4f) return List.of();
        float shortest = shortestStep(instance.distance()), whole = Math.min(waiting, LONGEST_STEP);
        waiting = 0;
        var other = before;
        before = null;
        boolean goesOn = other != null && !fresh;
        // the gas of a long step would lag behind that of short ones
        int turns = Math.max(1, Mth.ceil(whole / (2 * shortest) - 0.01f));
        float step = whole / turns;
        var shift = place(pose);
        if (other != null) {
            commands.closeAfter(other);
            shift = new Vector3f();
            fresh = !goesOn;
        }
        // where its corner is in the cells of the other one, which has not come along with the effect for this step yet
        var offset = goesOn ? new Vector3d(corner).sub(other.corner).div(other.cell).get(new Vector3f()) : new Vector3f();
        float ratio = goesOn ? cell / other.cell : 1;
        var moved = shift;
        var grids = new UniformRange[turns];
        for (int i = 0; i < turns; i++) {
            boolean later = i > 0;
            // what it has to push in a step goes with the length of the step
            float kept = (fresh || goesOn) && !later ? 0 : (float) Math.pow(KEPT_PRESSURE, step * USUAL_STEPS) * (later ? 1 : step / stepBefore);
            float at = time - whole + step * (i + 1);
            grids[i] = commands.uniforms(SmokeGlsl.GRID.size(), (buffer, base) -> {
                write(buffer, base, instance, pose, step, at, later ? new Vector3f() : moved, kept, later);
                put(buffer, base, "ps_before", offset);
                SmokeGlsl.GRID.put(buffer, base, "ps_ratio", ratio);
            });
        }
        stepBefore = step;
        fresh = false;

        var grid = grids[0];
        var parts = new ArrayList<Runnable>();
        parts.add(() -> {
            recorder.prepareData(instance, system, obstacles.data(true));
            commands.fill(splats.all(), 0);
        });
        parts.add(() -> {
            for (var source : sources) {
                var from = source.system;
                var splat = recorder.bindOutput(instance, from, source.kernel, source.output.kernel());
                if (splat == null) continue;
                splat.uniform(SmokeGlsl.GRID_BINDING, grid).storage(ATTRIBUTES, from.attributes().all(), GpuAccess.READ)
                        .storage(LISTS, from.lists().all(), GpuAccess.READ).storage(STATE, from.state().all(), GpuAccess.READ)
                        .storage(SmokeGlsl.SPLATS, splats.all(), GpuAccess.READ_WRITE).dispatchIndirect(from.groups());
            }
        });
        GpuVolume firstFlow = flow, firstSmoke = smoke, firstPressure = pressure;
        if (goesOn) parts.add(() -> commands.copy(other.plan.all(), plan.all()));
        parts.add(() -> kernel(commands, kernels.plan(), grid).storage(SmokeGlsl.SPLATS, plan.all(), GpuAccess.READ_WRITE)
                .storage(SmokeGlsl.SPLATS + 1, splats.all(), GpuAccess.READ).dispatch(1));
        if (goesOn) {
            parts.add(() -> kernel(commands, kernels.resize(), grid).volume(TEXTURES, other.flow, true).volume(TEXTURES + 1, other.smoke, true)
                    .image(0, firstFlow, GpuAccess.WRITE).image(1, firstSmoke, GpuAccess.WRITE).image(2, swirls, GpuAccess.WRITE)
                    .image(3, firstPressure, GpuAccess.WRITE).dispatchIndirect(groups(0)));
        }
        parts.add(() -> {
            var solids = kernel(commands, kernels.solid(), grid).image(0, solid, GpuAccess.WRITE);
            recorder.bindData(instance, system, solids, obstacles.data(true));
            solids.dispatchIndirect(groups(0));
            kernel(commands, kernels.sources(), grid).storage(SmokeGlsl.SPLATS + 1, splats.all(), GpuAccess.READ)
                    .image(0, addedSmoke, GpuAccess.WRITE).image(1, pull, GpuAccess.WRITE).image(2, addedHeat, GpuAccess.WRITE)
                    .dispatchIndirect(groups(1));
        });
        int rounds = Mth.ceil(settings().detail().rounds() * Math.min(step * USUAL_STEPS, 4));
        for (var turn : grids) turn(parts, commands, recorder, instance, system, turn, rounds);

        GpuVolume flow = this.flow, smoke = this.smoke;
        parts.add(() -> {
            kernel(commands, kernels.light(), grid).volume(TEXTURES, smoke, true).image(0, light, GpuAccess.WRITE).dispatchIndirect(groups(1));
            kernel(commands, kernels.bricks(), grid).volume(TEXTURES, smoke, false).volume(TEXTURES + 1, flow, false)
                    .image(0, bricks, GpuAccess.WRITE).image(1, glow, GpuAccess.WRITE)
                    .storage(SmokeGlsl.SPLATS, plan.all(), GpuAccess.READ_WRITE).dispatchIndirect(groups(0));
        });
        for (int i = 0; i < GLOW_ROUNDS * 2 && settings().look().glows(); i++) {
            var spread = i % 2 == 0 ? kernels.glowEven() : kernels.glowOdd();
            parts.add(() -> kernel(commands, spread, grid).volume(TEXTURES, bricks, false).image(0, glow, GpuAccess.READ_WRITE)
                    .dispatchIndirect(groups(2)));
        }
        return parts;
    }

    /** Moves what is there along, by the step that {@code grid} says. */
    private void turn(List<Runnable> parts, CommandList commands, VFXScheduler.Recorder recorder, VFXInstance instance, VFXInstance.SystemState system,
                      UniformRange grid, int rounds) {
        GpuVolume flow = this.flow, movedFlow = this.movedFlow, nextFlow = this.nextFlow;
        GpuVolume smoke = this.smoke, movedSmoke = this.movedSmoke, nextSmoke = this.nextSmoke;
        GpuVolume before = this.pressure, pressure = this.pressureBefore;
        this.flow = nextFlow;
        this.nextFlow = flow;
        this.smoke = nextSmoke;
        this.nextSmoke = smoke;
        this.pressure = pressure;
        this.pressureBefore = before;

        parts.add(() -> planned(commands, kernels.move(), grid).volume(TEXTURES, flow, true).volume(TEXTURES + 1, smoke, true)
                .image(0, movedFlow, GpuAccess.WRITE).image(1, movedSmoke, GpuAccess.WRITE).dispatchIndirect(groups(0)));
        parts.add(() -> {
            var force = planned(commands, kernels.force(), grid).volume(TEXTURES, flow, true).volume(TEXTURES + 1, smoke, true)
                    .volume(TEXTURES + 2, movedFlow, true).volume(TEXTURES + 3, movedSmoke, true).volume(TEXTURES + 4, swirls, true)
                    .volume(TEXTURES + 5, solid, false).volume(TEXTURES + 6, addedSmoke, true).volume(TEXTURES + 7, pull, true)
                    .volume(TEXTURES + 8, addedHeat, true).image(0, nextFlow, GpuAccess.WRITE).image(1, nextSmoke, GpuAccess.WRITE);
            recorder.bindData(instance, system, force, obstacles.data(false));
            force.dispatchIndirect(groups(0));
        });
        parts.add(() -> planned(commands, kernels.divergence(), grid).volume(TEXTURES, nextFlow, false).volume(TEXTURES + 1, solid, false)
                .volume(TEXTURES + 2, addedHeat, true).volume(TEXTURES + 3, before, false).image(0, divergence, GpuAccess.WRITE)
                .image(1, pressure, GpuAccess.WRITE).dispatchIndirect(groups(0)));
        for (int i = 0; i < rounds * 2; i++) {
            var relax = i % 2 == 0 ? kernels.relaxEven() : kernels.relaxOdd();
            parts.add(() -> kernel(commands, relax, grid).volume(TEXTURES, divergence, false).image(0, pressure, GpuAccess.READ_WRITE)
                    .dispatchIndirect(groups(3)));
        }
        parts.add(() -> kernel(commands, kernels.project(), grid).volume(TEXTURES, pressure, false).volume(TEXTURES + 1, solid, false)
                .image(0, nextFlow, GpuAccess.READ_WRITE).dispatchIndirect(groups(0)));
        parts.add(() -> kernel(commands, kernels.swirls(), grid).volume(TEXTURES, nextFlow, true).image(0, swirls, GpuAccess.WRITE).dispatchIndirect(groups(0)));
    }

    private static CommandList.DispatchBuilder kernel(CommandList commands, ComputePipeline pipeline, UniformRange grid) {
        return commands.kernel(pipeline).uniform(SmokeGlsl.GRID_BINDING, grid);
    }

    private CommandList.DispatchBuilder planned(CommandList commands, ComputePipeline pipeline, UniformRange grid) {
        return kernel(commands, pipeline, grid).storage(SmokeGlsl.SPLATS, plan.all(), GpuAccess.READ);
    }

    private GpuSlice groups(int kind) {
        return plan.slice(kind * 16L, 12);
    }

    /** With more frames than it needs, or from far away, one step serves several of them. */
    private float shortestStep(double distance) {
        double away = distance / settings().box().size().get(settings().box().size().maxComponent());
        return away < 8 ? 0.01f : away < 16 ? 0.025f : 0.05f;
    }

    /** Has the box come along; by how many cells, as far as what is in it can stay. */
    private Vector3f place(VFXPose pose) {
        var center = settings().box().center();
        if (space == VFXSpace.LOCAL) {
            corner.set(center.x - width * cell / 2, center.y - height * cell / 2, center.z - depth * cell / 2);
            return new Vector3f();
        }
        var at = pose.localToWorld().getTranslation(new Vector3f()).add(center);
        double[] middle = {pose.origin().x + at.x, pose.origin().y + at.y, pose.origin().z + at.z};
        int[] sizes = {width, height, depth};
        var shift = new Vector3f();
        for (int i = 0; i < 3; i++) {
            long now = (long) Math.floor(middle[i] / cell - sizes[i] / 2.0 + 0.5);
            long moved = now - cornerCell[i];
            cornerCell[i] = now;
            corner.setComponent(i, now * (double) cell);
            if (Math.abs(moved) >= sizes[i]) fresh = true;
            else shift.setComponent(i, moved);
        }
        return fresh ? new Vector3f() : shift;
    }

    private void write(ByteBuffer buffer, int base, VFXInstance instance, VFXPose pose, float step, float time, Vector3f shift, float kept, boolean later) {
        var grid = SmokeGlsl.GRID;
        boolean local = space == VFXSpace.LOCAL;
        var toWorld = local ? pose.localToWorld() : new Matrix4f();
        var fromWorld = toWorld.invert(new Matrix4f());
        var gas = settings().gas();
        var detail = settings().detail();
        grid.put(buffer, base, "ps_toWorld", toWorld.get(new float[16]));
        grid.put(buffer, base, "ps_fromWorld", fromWorld.get(new float[16]));
        var from = local ? new Vector3d() : pose.origin();
        grid.put(buffer, base, "ps_corner", (float) (corner.x - from.x), (float) (corner.y - from.y), (float) (corner.z - from.z));
        grid.put(buffer, base, "ps_cell", cell);
        grid.put(buffer, base, "ps_size", width, height, depth);
        grid.put(buffer, base, "ps_step", step);
        put(buffer, base, "ps_shift", shift);
        grid.put(buffer, base, "ps_time", time);
        put(buffer, base, "ps_up", direction(fromWorld, new Vector3f(0, 1, 0)));
        grid.put(buffer, base, "ps_buoyancy", gas.buoyancy());
        put(buffer, base, "ps_wind", gas.wind());
        grid.put(buffer, base, "ps_weight", gas.weight());
        // the pattern stays where it is while the box moves, and is another one with every seed
        double period = 256.0 * detail.turbulenceSize();
        long seed = Integer.toUnsignedLong(instance.seed() * 0x9E3779B9);
        grid.put(buffer, base, "ps_noiseCorner", (float) ((corner.x + (seed & 1023)) % period), (float) (corner.y % period),
                (float) ((corner.z + (seed >> 10 & 1023)) % period));
        grid.put(buffer, base, "ps_turbulence", detail.turbulence());
        put(buffer, base, "ps_sun", direction(fromWorld, sun(instance.host().level())));
        grid.put(buffer, base, "ps_thickness", settings().look().thickness());
        grid.put(buffer, base, "ps_turbulenceDetail", 1 / detail.turbulenceSize());
        grid.put(buffer, base, "ps_turbulenceSpeed", detail.turbulenceSpeed());
        float hurry = Math.max(idle - PATIENCE, 0) * 0.2f;
        grid.put(buffer, base, "ps_dissipation", gas.dissipation() + hurry);
        grid.put(buffer, base, "ps_cooling", gas.cooling() + hurry);
        grid.put(buffer, base, "ps_drag", gas.drag());
        grid.put(buffer, base, "ps_vorticity", detail.vorticity());
        grid.put(buffer, base, "ps_expansion", gas.expansion());
        grid.put(buffer, base, "ps_hotAt", settings().look().hotAt());
        grid.put(buffer, base, "ps_keptPressure", kept);
        grid.putInts(buffer, base, "ps_closed", settings().box().walls() ? 1 : 0);
        grid.putInts(buffer, base, "ps_fresh", fresh ? 1 : 0);
        grid.putInts(buffer, base, "ps_later", later ? 1 : 0);
    }

    private static void put(ByteBuffer buffer, int base, String name, Vector3f value) {
        SmokeGlsl.GRID.put(buffer, base, name, value.x, value.y, value.z);
    }

    private static Vector3f direction(Matrix4f matrix, Vector3f way) {
        var turned = matrix.transformDirection(way);
        return turned.lengthSquared() > 1e-12f ? turned.normalize() : turned.set(0, 1, 0);
    }

    /** Where most of the light of the sky comes from; never from the side alone, which would leave half of it black. */
    private static Vector3f sun(@Nullable Level level) {
        float angle = level == null ? 0.6f : level.getSunAngle(1);
        float height = Mth.cos(angle);
        // the moon is across from it
        float side = height < 0 ? Mth.sin(angle) : -Mth.sin(angle);
        return new Vector3f(side, Math.max(Math.abs(height), 0.4f), 0.3f).normalize();
    }

    // ---- what is in it -----------------------------------------------------------------------

    /** Asks what is in it by now, once what is in the list is done. */
    public void look(CommandList commands, BooleanSupplier stillCurrent) {
        double at = clock;
        commands.readback(plan.slice(REPORT, REPORT_BYTES), data -> {
            if (!stillCurrent.getAsBoolean()) return;
            var low = new int[3];
            var high = new int[3];
            for (int i = 0; i < 3; i++) {
                low[i] = data.getInt(8 + i * 4);
                high[i] = data.getInt(20 + i * 4);
            }
            report = new Report(at, data.getFloat(0), data.getFloat(4), low, high);
        });
    }

    /** The latest, unless so much time went by at once that there may be something else now. */
    @Nullable
    private Report recent() {
        return report == null || clock - report.at > RECENT ? null : report;
    }

    /** Whether there is anything to see, going by what the GPU has reported. Also before it has. */
    public boolean isVisible() {
        var report = recent();
        return !fresh && (report == null || !report.isEmpty());
    }

    /** Around what is in it as far as known, for an effect that is at {@code now}. */
    @Nullable
    public AABB box(VFXPose now) {
        if (!isVisible()) return null;
        var report = recent();
        if (report == null || report.high[0] < 0) return whole(now);
        // by the time the next report is there it will have gone further
        return around(new Vector3f(report.low[0] - 1, report.low[1] - 1, report.low[2] - 1).mul(BRICK).max(new Vector3f()),
                new Vector3f(report.high[0] + 2, report.high[1] + 2, report.high[2] + 2).mul(BRICK).min(new Vector3f(width, height, depth)), now);
    }

    /** Around all of its cells. */
    public AABB whole(VFXPose now) {
        return around(new Vector3f(), new Vector3f(width, height, depth), now);
    }

    private AABB around(Vector3f low, Vector3f high, VFXPose now) {
        var matrix = (space == VFXSpace.LOCAL ? new Matrix4f(now.localToWorld()).translate((float) corner.x, (float) corner.y, (float) corner.z)
                : new Matrix4f()).scale(cell);
        var from = new Vector3f();
        var to = new Vector3f();
        matrix.transformAab(low, high, from, to);
        var origin = space == VFXSpace.LOCAL ? now.origin() : corner;
        return new AABB(from.x, from.y, from.z, to.x, to.y, to.z).move(origin.x, origin.y, origin.z);
    }

    /** From places counted in cells to the world's axes, from {@code origin} on, for an effect that is at {@code localToWorld} there. */
    public Matrix4f toWorld(Matrix4f localToWorld, Vector3d origin) {
        if (space == VFXSpace.LOCAL) return new Matrix4f(localToWorld).translate((float) corner.x, (float) corner.y, (float) corner.z).scale(cell);
        return new Matrix4f().translation((float) (corner.x - origin.x), (float) (corner.y - origin.y), (float) (corner.z - origin.z)).scale(cell);
    }

    /** The same for the velocities in {@link #flow}. */
    public Matrix4f velocityToWorld(Matrix4f localToWorld) {
        return space == VFXSpace.LOCAL ? localToWorld : new Matrix4f();
    }

    /** From places counted in cells to coordinates counted from the camera, for an effect shown at {@code pose}. */
    public Matrix4f toCamera(VFXPose pose, Camera camera) {
        if (space == VFXSpace.LOCAL) {
            return VFXScheduler.toCamera(space, pose, camera).translate((float) corner.x, (float) corner.y, (float) corner.z).scale(cell);
        }
        var eye = camera.getPosition();
        return new Matrix4f().translation((float) (corner.x - eye.x), (float) (corner.y - eye.y), (float) (corner.z - eye.z)).scale(cell);
    }

    /**
     * Over how many cells it thins out towards the sides of the box that let it through, so that one does not see where
     * they are; not at the bottom, where it usually comes from.
     *
     * @param high towards the far sides, not the near ones
     */
    public Vector3f fade(VFXPose pose, boolean high) {
        if (settings().box().walls()) return new Vector3f();
        var up = space == VFXSpace.LOCAL ? direction(pose.localToWorld().invert(new Matrix4f()), new Vector3f(0, 1, 0)) : new Vector3f(0, 1, 0);
        var fade = new Vector3f(width, height, depth).mul(FADE);
        int axis = up.maxComponent();
        return fade.setComponent(axis, up.get(axis) > 0 == high ? fade.get(axis) * FADE_UP / FADE : 0);
    }

    /** Colour times density, and density. */
    public GpuVolume smoke() {
        return smoke;
    }

    /** See {@code vfx/smoke.glsl}; heat comes last. */
    public GpuVolume flow() {
        return flow;
    }

    /** What part of the sun's light and of the sky's gets there, for every other cell. */
    public GpuVolume light() {
        return light;
    }

    /** For every {@link #BRICK} cells along each axis the most of anything first. */
    public GpuVolume bricks() {
        return bricks;
    }

    /** How much light of the fire gets there, for every one of the {@link #bricks}. */
    public GpuVolume glow() {
        return glow;
    }

    @Override
    public void close() {
        if (before != null) before.close();
        before = null;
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
