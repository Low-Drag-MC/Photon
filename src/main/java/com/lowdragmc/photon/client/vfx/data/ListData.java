package com.lowdragmc.photon.client.vfx.data;

import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/** The items of a {@link ListValue}, in {@code pd_<name>[pd_<name>Count]}. */
public record ListData(VFXInput list) implements VFXData {
    private static final int HEADER = 16;

    private static final class Held implements AutoCloseable {
        @Nullable
        private GpuBuffer buffer;
        @Nullable
        private ListValue value;

        private void update(ListValue value, CommandList commands) {
            if (value.equals(this.value)) return;
            this.value = value;
            long bytes = HEADER + Math.max(1, value.items().size()) * 16L;
            if (buffer == null || buffer.size() < bytes) {
                if (buffer != null) commands.closeAfter(buffer);
                buffer = Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx list", HEADER + (bytes - HEADER) * 2);
            }
            var data = ByteBuffer.allocateDirect((int) bytes).order(ByteOrder.nativeOrder());
            data.putInt(value.items().size()).position(HEADER);
            for (var item : value.items()) data.putFloat(item.x).putFloat(item.y).putFloat(item.z).putFloat(item.w);
            commands.upload(buffer.slice(0, bytes), data.rewind());
        }

        @Override
        public void close() {
            if (buffer != null) buffer.close();
            buffer = null;
        }
    }

    public String name() {
        return "list" + Integer.toUnsignedString(list.hashCode(), 36);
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
    public String declare(Slots slots) {
        return "layout(std430, binding = @binding) readonly buffer PD_@name { int pd_@nameCount; int pd_@nameUnused[3]; vec4 pd_@name[]; };\n"
                .replace("@binding", "" + slots.storage()).replace("@name", name());
    }

    private Held held(VFXDataContext context) {
        return context.system().extra(this, Held::new);
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        held(context).update(list.of(context.instance(), ListValue.class, ListValue.EMPTY), commands);
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        kernel.storage(slots.storage(), Objects.requireNonNull(held(context).buffer).all(), GpuAccess.READ);
    }
}
