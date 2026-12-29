package com.lowdragmc.photon.client.vfx.grid;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.FixedKernels;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.compiler.KernelInterface;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What particles leave for the cells of a grid. Each cell has it added up in a place of its own, whoever comes first,
 * and takes it when the grid begins its next step.
 */
public final class Deposits implements VFXData {
    private static final int AT_ONCE = 8;
    private static final Std140Layout SETTINGS = new Std140Layout().add("cells", GlslType.INT).add("stride", GlslType.INT)
            .add("wide", GlslType.INT).add("count", GlslType.INT);

    static {
        for (int i = 0; i < AT_ONCE; i++) SETTINGS.add("entries" + i, GlslType.VEC4);
    }

    /** @param average whether the cell takes on what is left for it on average, rather than all of it on top */
    public record Entry(VFXAttribute attribute, boolean average) {
        private int words() {
            return attribute.words() * 2 + (average ? 2 : 0);
        }
    }

    private static final class Held implements AutoCloseable {
        private final GpuBuffer buffer;
        private int life = -1;

        private Held(long bytes) {
            buffer = Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx deposits", bytes);
        }

        @Override
        public void close() {
            buffer.close();
        }
    }

    private final List<Entry> entries = new ArrayList<>();

    public void add(Entry entry) {
        if (!entries.contains(entry)) entries.add(entry);
    }

    @Override
    public boolean isLike(VFXData other) {
        return other instanceof Deposits deposits && entries.equals(deposits.entries);
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /** Of a cell. */
    public int words() {
        return entries.stream().mapToInt(Entry::words).sum();
    }

    public int offset(Entry wanted) {
        int at = 0;
        for (var entry : entries) {
            if (entry.equals(wanted)) return at;
            at += entry.words();
        }
        throw new IllegalArgumentException("Nobody leaves " + wanted);
    }

    /** @param grid the system they are for */
    public GpuBuffer buffer(VFXInstance.SystemState grid, int life, CommandList commands) {
        var held = grid.extra(Deposits.class, () -> new Held(4L * words() * grid.program().system().capacity()));
        if (held.life != life) commands.fill(held.buffer.all(), 0);
        held.life = life;
        return held.buffer;
    }

    @Override
    public int preparations() {
        return 1;
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        var system = context.system();
        var compiled = system.program().system();
        var layout = compiled.layout();
        for (int from = 0; from < entries.size(); from += AT_ONCE) {
            int first = from, count = Math.min(AT_ONCE, entries.size() - from);
            var settings = commands.uniforms(SETTINGS.size(), (block, base) -> {
                SETTINGS.putInts(block, base, "cells", compiled.capacity());
                SETTINGS.putInts(block, base, "stride", layout.stride());
                SETTINGS.putInts(block, base, "wide", words());
                SETTINGS.putInts(block, base, "count", count);
                for (int i = 0; i < count; i++) {
                    var entry = entries.get(first + i);
                    SETTINGS.putInts(block, base, "entries" + i, layout.offset(entry.attribute), entry.attribute.words(), offset(entry),
                            (entry.average ? 1 : 0) + (entry.attribute.type() == GlslType.INT ? 2 : 0));
                }
            });
            commands.kernel(FixedKernels.get("vfx_receive", "STEPS " + KernelInterface.STEPS / 4))
                    .storage(0, buffer(system, context.life(), commands).all(), GpuAccess.READ_WRITE)
                    .storage(1, system.attributes().all(), GpuAccess.READ_WRITE).storage(2, system.state().all(), GpuAccess.READ)
                    .uniform(0, settings).dispatch((compiled.capacity() + 63) / 64);
        }
    }

    @Override
    public String declare(Slots slots) {
        return "";
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
    }
}
