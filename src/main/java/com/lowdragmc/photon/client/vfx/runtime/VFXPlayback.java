package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.cache.CacheLibrary;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.PlaybackGlsl;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import net.minecraft.util.Mth;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.*;

/** Shows a simulation cache in the place of the steps of one effect. */
final class VFXPlayback {
    private static final int HEADER = NEXT_ID + 4;
    /** Seconds before now that events are still told of after a pause. */
    private static final double RECENT = 0.5;
    /** Smoke is not in a cache. Seconds that what feeds it is shown for again, for it to look as it would by now. */
    static final double SMOKE_MEMORY = 3;

    private record Moment(VFXInstance.Step step, double time) {
    }

    private final CacheLibrary.Loaded loaded;
    private final boolean smokes;
    private final ArrayDeque<Moment> moments = new ArrayDeque<>();
    private double shown;
    private double time;
    /** When it stopped having new particles, -1 while it has. */
    private double stopped = -1;
    private final List<VFXEvent> due = new ArrayList<>();

    VFXPlayback(CacheLibrary.Loaded loaded, CompiledVFX compiled) {
        this.loaded = loaded;
        smokes = compiled.systems().stream().flatMap(system -> system.outputs().stream()).anyMatch(output -> output.smoke() != null);
    }

    boolean smokes() {
        return smokes;
    }

    CacheLibrary.Loaded loaded() {
        return loaded;
    }

    void reset() {
        time = 0;
        stopped = -1;
        due.clear();
        moments.clear();
    }

    void add(VFXInstance.Step step, double time) {
        while (!moments.isEmpty() && (!smokes || moments.getFirst().time < time - SMOKE_MEMORY)) moments.removeFirst();
        moments.add(new Moment(step, time));
    }

    /** Has {@code instance} show the next of the moments it was moved to; false when it is up to date. */
    boolean next(VFXInstance instance) {
        var moment = moments.poll();
        if (moment == null) return false;
        instance.latest = moment.step;
        shown = moment.time;
        return true;
    }

    void moveTo(double time, VFXPose pose, boolean spawning, boolean silent) {
        if (spawning) stopped = -1;
        else if (stopped < 0) stopped = this.time;
        if (!silent) remember(Math.max(this.time, time - RECENT), time, pose);
        this.time = time;
    }

    private void remember(double from, double to, VFXPose pose) {
        var cache = loaded.cache();
        if (cache.events().isEmpty() || cache.duration() <= 0) return;
        double loop = cache.loops() ? cache.duration() : Double.POSITIVE_INFINITY;
        for (int i = cache.loops() ? (int) (from / loop) : 0; i == 0 || i * loop < to; i++) {
            for (var event : cache.events()) {
                double at = event.time() + (i == 0 ? 0 : i * loop);
                if (at <= from || at > to) continue;
                var age = event.values().get(VFXAttributes.AGE.name());
                if (stopped >= 0 && at - (age == null ? 0 : age[0]) > stopped) continue;
                due.add(placed(event, pose));
            }
            if (!cache.loops()) break;
        }
    }

    private static VFXEvent placed(SimulationCache.Event event, VFXPose pose) {
        var values = new HashMap<String, float[]>();
        event.values().forEach((name, value) -> {
            var attribute = VFXAttributes.byName(name);
            if (attribute != null && attribute.meaning() == Meaning.DIRECTION && value.length == 3) {
                var turned = pose.localToWorld().transformDirection(new Vector3f(value));
                values.put(name, new float[]{turned.x, turned.y, turned.z});
            } else {
                values.put(name, value.clone());
            }
        });
        return new VFXEvent(event.name(), new Vector3d(pose.localToWorld().transformPosition(new Vector3f(event.position()))).add(pose.origin()), values);
    }

    /** Tells the listeners of {@code instance}, who may end it or start others. */
    void tell(VFXInstance instance) {
        var events = List.copyOf(due);
        due.clear();
        for (var event : events) {
            var listeners = instance.listeners.get(event.name());
            if (instance.closed) return;
            if (listeners != null) EventBox.tell(listeners, event);
        }
    }

    boolean isOver() {
        var cache = loaded.cache();
        if (!cache.loops() && time >= cache.duration()) return true;
        return stopped >= 0 && time - stopped > cache.tracks().stream().mapToDouble(SimulationCache.Track::longest).max().orElse(0);
    }

    void record(GpuDevice device, CommandList commands, VFXScheduler.Recorder recorder, VFXInstance instance) {
        var latest = Objects.requireNonNull(instance.latest);
        var step = recorder.latestStep(instance);
        var cache = loaded.cache();
        double at = shown * cache.rate();
        int whole = (int) Math.floor(cache.loops() ? at % Math.max(cache.frames(), 1) : Math.min(at, cache.frames() - 1));
        int frame = Mth.clamp(whole, 0, Math.max(cache.frames() - 1, 0));
        boolean last = frame == cache.frames() - 1;
        int next = !last ? frame + 1 : cache.loops() ? 0 : frame;
        float share = last && !cache.loops() ? 0 : (float) (at - Math.floor(at));
        for (int i = 0; i < instance.systems().size(); i++) {
            var system = instance.systems().get(i);
            var track = cache.track(system.program().system().id(), i);
            int rows = track == null || cache.frames() == 0 ? 0 : track.frames().get(frame).rows();
            commands.upload(system.state.slice(0, HEADER), header(rows));
            var kernel = rows == 0 ? null : system.program().playback(track.layout());
            if (kernel == null) continue;
            var moment = commands.uniforms(PlaybackGlsl.MOMENT.size(), (buffer, base) -> {
                PlaybackGlsl.MOMENT.putInts(buffer, base, "pv_from", track.frames().get(frame).start());
                PlaybackGlsl.MOMENT.putInts(buffer, base, "pv_to", track.frames().get(next).start());
                PlaybackGlsl.MOMENT.putInts(buffer, base, "pv_rows", rows);
                PlaybackGlsl.MOMENT.putInts(buffer, base, "pv_most", track.most());
                PlaybackGlsl.MOMENT.put(buffer, base, "pv_share", share);
                PlaybackGlsl.MOMENT.put(buffer, base, "pv_elapsed", share / cache.rate());
                PlaybackGlsl.MOMENT.put(buffer, base, "pv_youngest", latest.spawning() ? -1 : latest.stopped());
            });
            commands.kernel(kernel).uniform(STEP_BINDING, step).uniform(PlaybackGlsl.MOMENT_BINDING, moment)
                    .storage(ATTRIBUTES, system.attributes.all(), GpuAccess.WRITE)
                    .storage(LISTS, system.lists.all(), GpuAccess.WRITE)
                    .storage(STATE, system.state.all(), GpuAccess.READ_WRITE)
                    .storage(PlaybackGlsl.CACHE, loaded.buffer(device, track).all(), GpuAccess.READ)
                    .dispatch((rows + GROUP_SIZE - 1) / GROUP_SIZE);
        }
    }

    /** What a step leaves for whoever goes over the particles, with none in it yet. */
    private static ByteBuffer header(int rows) {
        var header = ByteBuffer.allocateDirect(HEADER).order(ByteOrder.nativeOrder());
        header.putInt(INIT_GROUPS + 4, 1).putInt(INIT_GROUPS + 8, 1);
        header.putInt(UPDATE_GROUPS, Math.max((rows + GROUP_SIZE - 1) / GROUP_SIZE, 1)).putInt(UPDATE_GROUPS + 4, 1)
                .putInt(UPDATE_GROUPS + 8, 1).putInt(UPDATE_GROUPS + 12, rows);
        return header;
    }
}
