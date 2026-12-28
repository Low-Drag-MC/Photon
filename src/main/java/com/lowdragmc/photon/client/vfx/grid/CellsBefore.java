package com.lowdragmc.photon.client.vfx.grid;

import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.vfx.compiler.KernelInterface;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import org.joml.Vector3f;

/** All that the cells of a grid in the world hold when it is about to move on. */
public record CellsBefore() implements VFXData {
    private static CellCopy copy(VFXDataContext context) {
        return context.system().extra(CellsBefore.class, CellCopy::new);
    }

    @Override
    public int storages() {
        return 1;
    }

    @Override
    public int preparations() {
        return 1;
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        copy(context).record(commands, context.system(), context.system().program().system().layout(), new Vector3f(),
                context.system().state().slice(KernelInterface.INIT_GROUPS, 12));
    }

    @Override
    public String declare(Slots slots) {
        return "layout(std430, binding = %d) readonly buffer PD_Before { uint pd_before[]; };\n".formatted(slots.storage());
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        kernel.storage(slots.storage(), copy(context).buffer().all(), GpuAccess.READ);
    }
}
