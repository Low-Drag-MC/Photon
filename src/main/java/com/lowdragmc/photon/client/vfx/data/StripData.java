package com.lowdragmc.photon.client.vfx.data;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.FixedKernels;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuSort;
import com.lowdragmc.photon.client.vfx.attribute.AttributeLayout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * Where a particle is on its ribbon and who is next to it, in the order a ribbon joins them: by {@code stripPosition}
 * where they have one, otherwise by birth. It is found out once a step. Who dies in it is still there until the next.
 */
public final class StripData implements VFXData {
    public static final StripData INSTANCE = new StripData();
    public static final List<VFXAttribute> READS = List.of(VFXAttributes.STRIP_INDEX, VFXAttributes.STRIP_POSITION, VFXAttributes.PARTICLE_ID);

    /** What is told of a particle. The first four are slots, below zero for none. */
    public enum Link {
        PREVIOUS, NEXT, FIRST, LAST, PLACE, COUNT
    }

    private static final Std140Layout SETTINGS = new Std140Layout().add("capacity", GlslType.INT).add("stride", GlslType.INT)
            .add("stripAt", GlslType.INT).add("positionAt", GlslType.INT).add("idAt", GlslType.INT).add("after", GlslType.INT);
    private static final int HEADER = 16;

    private StripData() {
    }

    private static final class Links implements AutoCloseable {
        private final GpuBuffer order, links;
        @Nullable
        private final GpuSort.Job job;
        private int life = -1, step = -1;
        private boolean within, busy;

        private Links(int capacity) {
            var device = Objects.requireNonNull(GpuDevice.get());
            order = device.createBuffer("vfx strip order", HEADER + capacity * 16L);
            links = device.createBuffer("vfx strips", capacity * 4L * Link.values().length);
            var sort = GpuSort.get(device);
            job = sort == null ? null : sort.job(order.all(), capacity, GpuSort.Items.QUADS);
        }

        @Override
        public void close() {
            order.close();
            links.close();
            if (job != null) job.close();
        }
    }

    private static Links links(VFXDataContext context) {
        return context.system().extra(StripData.class, () -> new Links(context.system().program().system().capacity()));
    }

    public ShaderExpr link(ShaderExpr slot, Link link) {
        return new ShaderExpr("pd_strip(" + slot + ", " + link.ordinal() + ")", GlslType.INT);
    }

    @Override
    public int storages() {
        return 1;
    }

    @Override
    public int preparations() {
        return 3;
    }

    @Override
    public String declare(Slots slots) {
        return """
                layout(std430, binding = %d) readonly buffer PD_Strips { uint pd_strips[]; };
                int pd_strip(int slot, int link) {
                    return slot < 0 ? -1 : int(pd_strips[slot * %d + link]);
                }
                """.formatted(slots.storage(), Link.values().length);
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        var links = links(context);
        var system = context.system();
        if (round == 0) {
            links.busy = links.life != context.life() || links.step != context.step() || links.within != context.within();
            if (links.life < 0) commands.fill(links.links.all(), -1);
            links.life = context.life();
            links.step = context.step();
            links.within = context.within();
        }
        if (!links.busy || links.job == null) return;
        switch (round) {
            case 0 -> {
                var compiled = system.program().system();
                var layout = compiled.layout();
                var settings = commands.uniforms(SETTINGS.size(), (buffer, base) -> {
                    SETTINGS.putInts(buffer, base, "capacity", compiled.capacity());
                    SETTINGS.putInts(buffer, base, "stride", layout.stride());
                    SETTINGS.putInts(buffer, base, "stripAt", offset(layout, VFXAttributes.STRIP_INDEX));
                    SETTINGS.putInts(buffer, base, "positionAt", offset(layout, VFXAttributes.STRIP_POSITION));
                    SETTINGS.putInts(buffer, base, "idAt", offset(layout, VFXAttributes.PARTICLE_ID));
                    SETTINGS.putInts(buffer, base, "after", context.within() ? 0 : 1);
                });
                commands.fill(links.order.slice(0, HEADER), 0);
                commands.kernel(FixedKernels.get("vfx_strips", "STRIP_LIST")).storage(0, links.order.all(), GpuAccess.READ_WRITE)
                        .storage(1, system.attributes().all(), GpuAccess.READ).storage(2, system.lists().all(), GpuAccess.READ)
                        .storage(3, system.state().all(), GpuAccess.READ).uniform(0, settings).dispatchIndirect(system.groups());
            }
            case 1 -> {
                // another one after the resources were loaded anew
                var sort = GpuSort.get(Objects.requireNonNull(GpuDevice.get()));
                if (sort != null) sort.record(commands, List.of(links.job));
            }
            default -> commands.kernel(FixedKernels.get("vfx_strips", "STRIP_LINK", "STRIP_WORDS " + Link.values().length + "u"))
                    .storage(0, links.order.all(), GpuAccess.READ).storage(1, links.links.all(), GpuAccess.WRITE)
                    .dispatchIndirect(system.groups());
        }
    }

    private static int offset(AttributeLayout layout, VFXAttribute attribute) {
        return layout.has(attribute) ? layout.offset(attribute) : -1;
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        kernel.storage(slots.storage(), links(context).links.all(), GpuAccess.READ);
    }
}
