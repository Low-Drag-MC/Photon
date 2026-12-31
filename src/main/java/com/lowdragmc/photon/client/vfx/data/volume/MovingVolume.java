package com.lowdragmc.photon.client.vfx.data.volume;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.lowdragmc.photon.client.gpu.FixedKernels;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.CommandList.UniformRange;
import com.lowdragmc.photon.client.gpu.GpuVolume;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.data.mesh.PosedMesh;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.List;
import java.util.Objects;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** The distances around a mesh that moves, measured on the GPU again for every pose. */
final class MovingVolume implements AutoCloseable {
    /** Places are measured in cubes of that many. */
    private static final int CUBE = 4;
    /** A place without a triangle, and one no line goes in or out at. */
    private static final int NOTHING = -1, NO_CROSSING = 512 | 512 << 10 | 512 << 20;
    /** Fewer triangles than that are shared, so that a few large ones are not a long wait. */
    private static final int MANY = 4096;
    private static final List<String> PARTS = List.of("DISTANCE_TRIANGLES", "DISTANCE_ROW", "DISTANCE_FILL");
    private static final Std140Layout SETTINGS = new Std140Layout().add("from", GlslType.VEC3).add("cell", GlslType.FLOAT)
            .add("cells", GlslType.IVEC3).add("triangles", GlslType.INT).add("shell", GlslType.FLOAT).add("hands", GlslType.INT)
            .add("numberBits", GlslType.INT).add("axis", GlslType.INT);

    private final PosedMesh mesh = new PosedMesh(1);
    @Nullable
    private GpuVolume texture;
    /** Of each place the triangle closest to it, how lines go in and out there, and where it is closest. */
    @Nullable
    private GpuBuffer known;
    private int measured = -1;
    private int resolution;
    private float shell;
    final Vector3f min = new Vector3f();
    final Vector3f max = new Vector3f();
    float cell;
    float lowest;

    /** Whether its kernels are built, which that has begun with. */
    static boolean isReady() {
        return PARTS.stream().map(part -> FixedKernels.start("vfx_distance", part)).filter(kernel -> !kernel.isReady()).count() == 0;
    }

    private static List<ComputePipeline> kernels() {
        return PARTS.stream().map(part -> FixedKernels.get("vfx_distance", part)).toList();
    }

    /** Null while there is nothing to measure. */
    @Nullable
    GpuVolume texture() {
        return texture;
    }

    void update(MeshVolumeSource source, VFXDataContext context, VFXSpace space, CommandList commands) {
        mesh.update(source.getMesh(), context, space, commands);
        if (measured == mesh.revision() && resolution == source.getResolution() && shell == source.getShell()) return;
        measured = mesh.revision();
        resolution = source.getResolution();
        shell = source.getShell();
        var size = mesh.high().sub(mesh.low(), new Vector3f()).add(2 * shell, 2 * shell, 2 * shell);
        if (mesh.topology().triangleCount() == 0 || !size.isFinite()) {
            close(commands);
            return;
        }
        // two places of room on each side, so that the surface has an outside everywhere
        cell = Math.max(size.get(size.maxComponent()) / (Math.clamp(resolution, 8, 128) - 4), 1e-5f);
        int width = places(size.x), height = places(size.y), depth = places(size.z);
        // it stretches and bends: what was large enough once stays that large
        if (texture == null || width > texture.width() || height > texture.height() || depth > texture.depth()) {
            if (texture != null) {
                width = Math.max(width, texture.width());
                height = Math.max(height, texture.height());
                depth = Math.max(depth, texture.depth());
            }
            close(commands);
            var device = Objects.requireNonNull(GpuDevice.get());
            texture = device.createVolume("vfx moving volume", GpuVolume.Format.R32F, width, height, depth);
            known = device.createBuffer("vfx closest triangles", 12L * width * height * depth);
        }
        var half = new Vector3f(texture.width(), texture.height(), texture.depth()).mul(cell / 2);
        var middle = mesh.low().add(mesh.high(), new Vector3f()).mul(0.5f);
        middle.sub(half, min);
        middle.add(half, max);
        measure(commands, Objects.requireNonNull(known), texture);
        min.add(mesh.from());
        max.add(mesh.from());
        var rest = source.of(mesh.topology());
        lowest = shell > 0 ? -shell : rest == null ? -size.get(size.minComponent()) / 2 : rest.lowest * mesh.scale();
    }

    private int places(float size) {
        return Mth.roundToward(Math.max(1, (int) Math.ceil(size / cell - 1e-3f)) + 4, CUBE);
    }

    private void measure(CommandList commands, GpuBuffer known, GpuVolume texture) {
        int triangles = mesh.topology().triangleCount();
        int width = texture.width(), height = texture.height(), depth = texture.depth();
        long each = 4L * width * height * depth;
        var closest = known.slice(0, each);
        var crossings = known.slice(each, each);
        var points = known.slice(2 * each, each);
        int hands = Math.clamp(MANY / triangles, 1, 64);
        var kernels = kernels();
        commands.fill(closest, NOTHING);
        commands.fill(crossings, NO_CROSSING);
        commands.kernel(kernels.get(0)).storage(0, mesh.buffer().all(), GpuAccess.READ).storage(1, closest, GpuAccess.READ_WRITE)
                .storage(2, crossings, GpuAccess.READ_WRITE).uniform(0, settings(commands, texture, triangles, hands, 0))
                .dispatch(Mth.positiveCeilDiv(triangles * hands, 64));
        int[] sides = {width, height, depth};
        for (int axis = 0; axis < 3; axis++) {
            commands.kernel(kernels.get(1)).storage(0, mesh.buffer().all(), GpuAccess.READ).storage(1, closest, GpuAccess.READ_WRITE)
                    .storage(2, crossings, GpuAccess.READ_WRITE).storage(3, points, GpuAccess.READ_WRITE)
                    .uniform(0, settings(commands, texture, triangles, hands, axis)).dispatch(sides[(axis + 1) % 3], sides[(axis + 2) % 3], 1);
        }
        commands.kernel(kernels.get(2)).storage(0, mesh.buffer().all(), GpuAccess.READ).storage(1, closest, GpuAccess.READ)
                .storage(2, crossings, GpuAccess.READ).image(0, texture, GpuAccess.WRITE).uniform(0, settings(commands, texture, triangles, hands, 0))
                .dispatch(width / CUBE, height / CUBE, depth / CUBE);
    }

    private UniformRange settings(CommandList commands, GpuVolume texture, int triangles, int hands, int axis) {
        return commands.uniforms(SETTINGS.size(), (buffer, base) -> {
            SETTINGS.put(buffer, base, "from", min.x, min.y, min.z);
            SETTINGS.put(buffer, base, "cell", cell);
            SETTINGS.putInts(buffer, base, "cells", texture.width(), texture.height(), texture.depth());
            SETTINGS.putInts(buffer, base, "triangles", triangles);
            SETTINGS.put(buffer, base, "shell", shell);
            SETTINGS.putInts(buffer, base, "hands", hands);
            SETTINGS.putInts(buffer, base, "numberBits", 32 - Integer.numberOfLeadingZeros(triangles));
            SETTINGS.putInts(buffer, base, "axis", axis);
        });
    }

    private void close(CommandList commands) {
        if (texture != null) commands.closeAfter(texture);
        if (known != null) commands.closeAfter(known);
        texture = null;
        known = null;
    }

    @Override
    public void close() {
        mesh.close();
        if (texture != null) texture.close();
        if (known != null) known.close();
    }
}
