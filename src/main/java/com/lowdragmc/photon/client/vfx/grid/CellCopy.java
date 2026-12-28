package com.lowdragmc.photon.client.vfx.grid;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.FixedKernels;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuSlice;
import com.lowdragmc.photon.client.vfx.attribute.AttributeLayout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Some attributes of all cells of a grid as they were at one moment. */
public final class CellCopy implements AutoCloseable {
    private static final int AT_ONCE = 64;
    private static final Std140Layout SETTINGS = new Std140Layout().add("shift", GlslType.VEC3).add("cells", GlslType.INT)
            .add("stride", GlslType.INT).add("wide", GlslType.INT).add("first", GlslType.INT).add("count", GlslType.INT);

    static {
        for (int i = 0; i < AT_ONCE / 4; i++) SETTINGS.add("words" + i, GlslType.VEC4);
    }

    @Nullable
    private GpuBuffer buffer;

    public GpuBuffer buffer() {
        return Objects.requireNonNull(buffer);
    }

    /**
     * @param wanted where the copy has what of them
     * @param shift  what positions in the world are still off by
     * @param groups to go over the cells only when the GPU says so; null for always
     */
    public void record(CommandList commands, VFXInstance.SystemState system, AttributeLayout wanted, Vector3f shift, @Nullable GpuSlice groups) {
        var compiled = system.program().system();
        int cells = compiled.capacity();
        long bytes = Math.max(1, wanted.stride()) * 4L * cells;
        if (buffer == null || buffer.size() < bytes) {
            if (buffer != null) commands.closeAfter(buffer);
            buffer = Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx cells before", bytes);
        }
        var words = new int[wanted.stride()];
        for (var attribute : wanted.attributes()) {
            for (int i = 0; i < attribute.words(); i++) {
                words[wanted.offset(attribute) + i] = compiled.layout().offset(attribute) + i | (attribute.meaning() == Meaning.POSITION ? i + 1 << 24 : 0);
            }
        }
        for (int from = 0; from < words.length; from += AT_ONCE) {
            int first = from, count = Math.min(AT_ONCE, words.length - from);
            var settings = commands.uniforms(SETTINGS.size(), (block, base) -> {
                SETTINGS.put(block, base, "shift", shift.x, shift.y, shift.z);
                SETTINGS.putInts(block, base, "cells", cells);
                SETTINGS.putInts(block, base, "stride", compiled.layout().stride());
                SETTINGS.putInts(block, base, "wide", words.length);
                SETTINGS.putInts(block, base, "first", first);
                SETTINGS.putInts(block, base, "count", count);
                int at = base + Objects.requireNonNull(SETTINGS.member("words0")).offset();
                for (int i = 0; i < count; i++) block.putInt(at + i * 4, words[first + i]);
            });
            var dispatch = commands.kernel(FixedKernels.get("vfx_cells", "CELLS")).storage(0, buffer.all(), GpuAccess.WRITE)
                    .storage(1, system.attributes().all(), GpuAccess.READ).storage(2, system.lists().all(), GpuAccess.READ)
                    .storage(3, system.state().all(), GpuAccess.READ).uniform(0, settings);
            if (groups == null) dispatch.dispatch((cells + 63) / 64);
            else dispatch.dispatchIndirect(groups);
        }
    }

    @Override
    public void close() {
        if (buffer != null) buffer.close();
        buffer = null;
    }
}
