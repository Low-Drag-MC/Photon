package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.attribute.AttributeLayout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.compiler.KernelInterface;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/** Reads particles of one system back, for people to look at. With more than it has rows for it follows some of them. */
public final class VFXProbe implements VFXScheduler.FrameWork, AutoCloseable {
    private static final int HEADER = 8;

    /** @param slot stays the same as long as the particle lives; another one may have it afterwards */
    public record Row(int slot, int[] words) {
        public float number(AttributeLayout layout, VFXAttribute attribute, int component) {
            int word = words[layout.offset(attribute) + component];
            return attribute.type() == GlslType.INT || attribute.type() == GlslType.BOOL ? word : Float.intBitsToFloat(word);
        }
    }

    /** @param rows by slot */
    public record Sample(VFXProgram.SystemProgram system, int alive, List<Row> rows) {
        public AttributeLayout layout() {
            return system.system().layout();
        }
    }

    private final VFXInstance instance;
    private final int index;
    private final int most;
    private final Consumer<Sample> receiver;
    @Nullable
    private final GpuBuffer buffer;
    private boolean waiting;
    private boolean closed;

    /** @param index of the system, see {@link VFXProgram#systems} */
    public VFXProbe(VFXInstance instance, int index, int rows, Consumer<Sample> receiver) {
        this.instance = instance;
        this.index = index;
        this.receiver = receiver;
        var system = system().system();
        most = Math.min(rows, system.capacity());
        var device = GpuDevice.get();
        buffer = device == null ? null : device.createBuffer("vfx probe", HEADER + most * (1L + system.layout().stride()) * 4);
        if (buffer != null) AutoCloseCleaner.registerRenderThread(this, buffer);
    }

    public VFXInstance instance() {
        return instance;
    }

    public VFXProgram.SystemProgram system() {
        return instance.program().systems().get(index);
    }

    /** Asks for how they are after the coming step, unless it still waits for an answer. */
    public void request() {
        if (waiting || closed || buffer == null) return;
        waiting = true;
        VFXScheduler.afterSteps(this);
    }

    @Override
    public void failed() {
        waiting = false;
    }

    @Override
    public void record(CommandList commands, VFXScheduler.Recorder recorder) {
        var kernel = closed || buffer == null || !recorder.hasParticles(instance) ? null : system().gather(most);
        if (kernel == null) {
            waiting = false;
            return;
        }
        var state = instance.systems().get(index);
        int generation = instance.generation();
        commands.fill(buffer.slice(0, HEADER), 0);
        commands.kernel(kernel)
                .storage(KernelInterface.ATTRIBUTES, state.attributes().all(), GpuAccess.READ)
                .storage(KernelInterface.LISTS, state.lists().all(), GpuAccess.READ)
                .storage(KernelInterface.STATE, state.state().all(), GpuAccess.READ)
                .storage(KernelInterface.INSTANCES, buffer.all(), GpuAccess.READ_WRITE)
                .dispatchIndirect(state.groups());
        commands.readback(buffer.all(), data -> {
            waiting = false;
            if (!closed && generation == instance.generation()) receiver.accept(read(data));
        });
    }

    private Sample read(ByteBuffer data) {
        int stride = system().system().layout().stride();
        var rows = new ArrayList<Row>();
        for (int i = 0, count = Math.min(data.getInt(0), most); i < count; i++) {
            int at = HEADER + i * (1 + stride) * 4;
            var words = new int[stride];
            for (int word = 0; word < stride; word++) words[word] = data.getInt(at + 4 + word * 4);
            rows.add(new Row(data.getInt(at), words));
        }
        rows.sort(Comparator.comparingInt(Row::slot));
        return new Sample(system(), data.getInt(4), rows);
    }

    @Override
    public void close() {
        closed = true;
        if (buffer != null) buffer.close();
    }
}
