package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslFormat;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuSlice;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX.Queue;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** The queues of one playing effect, and what goes between them and code. */
final class EventBox implements AutoCloseable {
    private static final int SENT_HEADER = 4;

    private record Sent(String name, int count, @Nullable Vector3d position, Map<String, Object> values) {
    }

    private final CompiledVFX compiled;
    private final List<GpuBuffer> queues = new ArrayList<>();
    private final Map<Integer, GpuBuffer> outgoing = new HashMap<>();
    private final List<Sent> sent = new ArrayList<>();
    /** Whether particles may have reported something since the last {@link #collect}. */
    private boolean stepped;

    EventBox(CompiledVFX compiled) {
        this.compiled = compiled;
    }

    void allocate(GpuDevice device) {
        for (var queue : compiled.queues()) {
            queues.add(device.createBuffer("vfx queue", queue.bytes()));
        }
    }

    GpuSlice queue(int index) {
        return queues.get(index).all();
    }

    void reset(CommandList commands) {
        for (var queue : queues) {
            commands.fill(queue.slice(0, Queue.HEADER * 4L), 0);
        }
    }

    // ---- in ----------------------------------------------------------------------------------

    boolean send(String name, int count, @Nullable Vector3d position, Map<String, Object> values) {
        if (count <= 0 || compiled.inputEvents().stream().noneMatch(event -> event.name().equals(name))) return false;
        sent.add(new Sent(name, count, position == null ? null : new Vector3d(position), Map.copyOf(values)));
        return true;
    }

    boolean hasMail() {
        return !sent.isEmpty();
    }

    void clear() {
        sent.clear();
    }

    /** Puts what was sent into the queues, for the step about to run at {@code pose}. */
    void deliver(GpuDevice device, CommandList commands, VFXProgram program, VFXPose pose) {
        if (sent.isEmpty()) return;
        for (var event : compiled.inputEvents()) {
            var mail = sent.stream().filter(each -> each.name.equals(event.name())).toList();
            if (mail.isEmpty()) continue;
            var queue = compiled.queues().get(event.queue());
            var data = ByteBuffer.allocateDirect(SENT_HEADER + mail.size() * 4 * (1 + queue.recordWords())).order(ByteOrder.nativeOrder());
            data.putInt(0, mail.size());
            for (int i = 0; i < mail.size(); i++) {
                write(mail.get(i), queue, pose, data, SENT_HEADER + i * 4 * (1 + queue.recordWords()));
            }
            var buffer = outgoing.get(event.queue());
            if (buffer == null || buffer.size() < data.capacity()) {
                if (buffer != null) commands.closeAfter(buffer);
                buffer = device.createBuffer("vfx sent events", Mth.smallestEncompassingPowerOfTwo(data.capacity()));
                outgoing.put(event.queue(), buffer);
            }
            commands.upload(buffer.all(), data);
            commands.kernel(program.sender(event.queue())).storage(0, buffer.all(), GpuAccess.READ)
                    .storage(1, queue(event.queue()), GpuAccess.READ_WRITE).dispatch((mail.size() + 63) / 64);
        }
        sent.clear();
    }

    private static void write(Sent event, Queue queue, VFXPose pose, ByteBuffer target, int at) {
        target.putInt(at, event.count);
        // born at the end of the step: nothing of it is left
        target.putInt(at + 4, 0);
        at += 8;
        for (var attribute : queue.layout().attributes()) {
            var value = value(event, attribute, queue.space(), pose);
            int offset = at + queue.layout().offset(attribute) * 4;
            for (int i = 0; i < value.length; i++) {
                if (attribute.type() == GlslType.INT || attribute.type() == GlslType.BOOL) {
                    target.putInt(offset + i * 4, (int) value[i]);
                } else {
                    target.putFloat(offset + i * 4, value[i]);
                }
            }
        }
    }

    private static float[] value(Sent event, VFXAttribute attribute, VFXSpace space, VFXPose pose) {
        if (attribute == VFXAttributes.POSITION) {
            if (event.position == null) {
                return space == VFXSpace.LOCAL ? new float[3] : components(pose.localToWorld().getTranslation(new Vector3f()));
            }
            var near = VFXPose.offset(event.position, pose.origin());
            return components(space == VFXSpace.WORLD ? near : pose.localToWorld().invert(new Matrix4f()).transformPosition(near));
        }
        var given = event.values.get(attribute.name());
        if (given == null) return attribute.initialValue();
        var value = GlslFormat.components(given, attribute.type());
        if (attribute.meaning() != Meaning.DIRECTION || space == VFXSpace.WORLD) return value;
        return components(pose.localToWorld().invert(new Matrix4f()).transformDirection(new Vector3f(value)));
    }

    private static float[] components(Vector3f v) {
        return new float[]{v.x, v.y, v.z};
    }

    // ---- out ---------------------------------------------------------------------------------

    void stepped() {
        stepped = true;
    }

    /**
     * Fetches what particles reported in the steps recorded since the last time. Without a listener it is only thrown
     * away.
     *
     * @param pose      where these steps left the effect; they all counted from its origin
     * @param listeners by event; not kept here, where they would hold on to a forgotten effect
     */
    void collect(CommandList commands, VFXPose pose, Map<String, List<Consumer<VFXEvent>>> listeners) {
        if (!stepped) return;
        stepped = false;
        for (var event : compiled.outputEvents()) {
            var buffer = queues.get(event.queue());
            var to = listeners.get(event.name());
            if (to != null) {
                var queue = compiled.queues().get(event.queue());
                var origin = new Vector3d(pose.origin());
                commands.readback(buffer.all(), data -> {
                    var events = read(event.name(), queue, data, origin);
                    for (var listener : List.copyOf(to)) {
                        events.forEach(listener);
                    }
                });
            }
            commands.fill(buffer.slice(0, Queue.HEADER * 4L), 0);
        }
    }

    private static List<VFXEvent> read(String name, Queue queue, ByteBuffer data, Vector3d origin) {
        int count = Math.min(data.getInt(0), queue.capacity());
        var events = new ArrayList<VFXEvent>(Math.max(count, 0));
        for (int i = 0; i < count; i++) {
            int record = data.getInt((Queue.HEADER + i) * 4);
            int at = (queue.records() + record * queue.recordWords() + 1) * 4;
            var values = new HashMap<String, float[]>();
            for (var attribute : queue.layout().attributes()) {
                var value = new float[attribute.words()];
                for (int c = 0; c < value.length; c++) {
                    int from = at + (queue.layout().offset(attribute) + c) * 4;
                    value[c] = attribute.type() == GlslType.INT || attribute.type() == GlslType.BOOL ? data.getInt(from) : data.getFloat(from);
                }
                values.put(attribute.name(), value);
            }
            var position = values.remove(VFXAttributes.POSITION.name());
            events.add(new VFXEvent(name, new Vector3d(origin).add(position[0], position[1], position[2]), values));
        }
        return events;
    }

    @Override
    public void close() {
        queues.forEach(GpuBuffer::close);
        queues.clear();
        outgoing.values().forEach(GpuBuffer::close);
        outgoing.clear();
        sent.clear();
    }
}
