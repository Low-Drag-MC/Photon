package com.lowdragmc.photon.client.vfx.cache;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.photon.client.bake.Rehearsal;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXConfig;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.attribute.AttributeLayout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Column;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Event;
import com.lowdragmc.photon.client.vfx.cache.TrackWriter.Rows;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.OtherParticles;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXProbe;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** Plays an effect where nobody sees it and writes down what the particles of one VFX emitter do. */
public final class CacheRecorder implements AutoCloseable {
    /** Ticks the emitter may take to begin. */
    private static final int LONGEST_WAIT = 2400;
    private static final int TICKS_AT_ONCE = 20;
    /** Seconds a loop is recorded for at least to have the last of its particles die. */
    private static final float SHORTEST_TAIL = 10;

    /**
     * @param start  in ticks from when the emitter begins
     * @param length in ticks
     * @param rate   frames per second
     */
    public record Settings(float start, float length, float rate, boolean loops) {
        public int frames() {
            return Math.max(1, Math.round(length / 20 * rate));
        }
    }

    /** One of its particle systems. */
    private final class Watched {
        private final CompiledVFX.ParticleSystem compiled;
        private final VFXProbe probe;
        private final AttributeLayout layout;
        /** By component of a row but the first, the word of the particle it is. */
        private final int[] sources;
        private final TrackWriter track;
        private final Int2IntOpenHashMap births = new Int2IntOpenHashMap();
        @Nullable
        private VFXProbe.Sample sample;

        private Watched(int index) {
            compiled = entry.program().systems().get(index).system();
            var instance = emitter.instance();
            layout = instance.program().systems().get(index).system().layout();
            probe = new VFXProbe(instance, index, compiled.capacity(), sample -> this.sample = sample);
            var columns = new ArrayList<Column>();
            columns.add(new Column(SimulationCache.SINCE_BIRTH, GlslType.FLOAT, false));
            for (var attribute : compiled.layout().attributes()) {
                columns.add(new Column(attribute.name(), attribute.type(), isExact(attribute)));
            }
            var rows = new RowLayout(columns);
            sources = new int[rows.components()];
            for (var attribute : compiled.layout().attributes()) {
                var column = rows.column(attribute.name());
                int first = rows.offset(column) + (column.exact() ? rows.halves() : 0);
                for (int i = 0; i < column.components(); i++) sources[first + i] = layout.offset(attribute) + i;
            }
            track = new TrackWriter(rows);
        }

        private boolean take(@Nullable VFXPose pose) {
            var rows = sample == null || pose == null ? List.<VFXProbe.Row>of() : sample.rows();
            sample = null;
            var keys = new long[rows.size()];
            var slots = new int[rows.size()];
            var values = new int[rows.size() * sources.length];
            var toEmitter = pose == null || compiled.space() == VFXSpace.LOCAL ? null : pose.localToWorld().invert(new Matrix4f());
            for (int row = 0; row < rows.size(); row++) {
                var particle = rows.get(row);
                var words = particle.words();
                int id = words[layout.offset(VFXAttributes.PARTICLE_ID)];
                int birth = births.computeIfAbsent(id, any -> frame);
                if (toEmitter != null) turn(words, toEmitter);
                keys[row] = id & 0xFFFFFFFFL;
                slots[row] = particle.slot();
                int at = row * sources.length;
                for (int i = 1; i < sources.length; i++) values[at + i] = words[sources[i]];
                values[at] = layout.has(VFXAttributes.AGE) ? words[layout.offset(VFXAttributes.AGE)]
                        : Float.floatToRawIntBits((frame - birth) / settings.rate);
            }
            return track.add(new Rows(keys, slots, values));
        }

        private void turn(int[] words, Matrix4f toEmitter) {
            for (var attribute : layout.attributes()) {
                if (attribute.meaning() == Meaning.PLAIN) continue;
                int at = layout.offset(attribute);
                var value = turned(attribute, words, at, toEmitter);
                for (int i = 0; i < value.length; i++) words[at + i] = Float.floatToRawIntBits(value[i]);
            }
        }

        /** Whether any of those born in the time of the loop is still there. */
        private boolean isLeftOver() {
            for (long key : track.keys(track.frames() - 1)) {
                int birth = births.get((int) key);
                if (birth > 0 && birth <= settings.frames()) return true;
            }
            return false;
        }
    }

    /** What a graph keeps for itself can be anything: a seed, or the handle of another particle. */
    private static boolean isExact(VFXAttribute attribute) {
        return attribute.type() == GlslType.INT || attribute.type() == GlslType.BOOL || attribute.meaning() == Meaning.POSITION
                || VFXAttributes.byName(attribute.name()) == null || attribute.name().startsWith("customData");
    }

    private static float[] turned(VFXAttribute attribute, int[] words, int at, Matrix4f toEmitter) {
        float x = Float.intBitsToFloat(words[at]), y = Float.intBitsToFloat(words[at + 1]), z = Float.intBitsToFloat(words[at + 2]);
        if (attribute.meaning() == Meaning.ROTATION) {
            var turn = toEmitter.getUnnormalizedRotation(new Quaternionf()).mul(new Quaternionf(x, y, z, Float.intBitsToFloat(words[at + 3])));
            return new float[]{turn.x, turn.y, turn.z, turn.w};
        }
        var value = new Vector3f(x, y, z);
        if (attribute.meaning() == Meaning.POSITION) toEmitter.transformPosition(value);
        else value.mul(toEmitter.get3x3(new Matrix3f()));
        return new float[]{value.x, value.y, value.z};
    }

    private final Settings settings;
    @Nullable
    private final VFXPrograms.Entry entry;
    @Nullable
    private final Rehearsal stage;
    @Nullable
    private final VFXEmitter emitter;
    private final List<Watched> systems = new ArrayList<>();
    private final List<Event> events = new ArrayList<>();
    private int frame;
    private boolean done;
    @Nullable
    private SimulationCache result;
    @Nullable
    private Component problem;
    private int jumping;

    /**
     * @param config of the emitter in {@code fx} that is meant
     * @param around has the blocks its particles can bump into
     */
    public CacheRecorder(FX fx, VFXConfig config, long seed, @Nullable Level around, Settings settings) {
        this.settings = settings;
        entry = VFXPrograms.get(config.getGraph());
        if (entry == null || entry.program().systems().isEmpty()) {
            stage = null;
            emitter = null;
            fail(Component.translatable("photon.vfx.cache.no_graph"));
            return;
        }
        stage = new Rehearsal(fx, seed, around);
        emitter = stage.runtime().objects.values().stream().filter(VFXEmitter.class::isInstance).map(VFXEmitter.class::cast)
                .filter(each -> each.getConfig() == config).findFirst().orElse(null);
        if (emitter == null) {
            fail(Component.translatable("photon.vfx.cache.no_emitter"));
            return;
        }
        emitter.rehearse(VFXPrograms.identified(entry));
        for (var event : entry.program().compiled().outputEvents()) emitter.listen(event.name(), this::hear);
    }

    private void fail(Component why) {
        problem = why;
        done = true;
    }

    public boolean isDone() {
        return done;
    }

    public int getFrame() {
        return frame;
    }

    /** Of what is recorded so far. */
    public long bytes() {
        return systems.stream().mapToLong(system -> system.track.words() * 4L).sum();
    }

    /** Null when it did not work: see {@link #getProblem}. */
    @Nullable
    public SimulationCache getResult() {
        return result;
    }

    @Nullable
    public Component getProblem() {
        return problem;
    }

    /** How many particles outlived the recording of a loop, which are seen to jump when it begins again. */
    public int getJumping() {
        return jumping;
    }

    /** Whether something is drawn by what particles remember of others: a loop has those in other places. */
    public boolean losesOthers() {
        return settings.loops && systems.stream().flatMap(system -> system.compiled.outputs().stream()).flatMap(output -> output.kernel().data().stream())
                .anyMatch(binding -> binding.data() instanceof OtherParticles others && others.isFollowed());
    }

    /** Goes on to the next frame, or some way there. */
    public void advance() {
        if (done) return;
        double seconds = settings.start / 20 + frame / (double) settings.rate;
        float partial = emitter.partialTicksAt(seconds);
        if (Float.isNaN(partial)) {
            boolean over = systems.isEmpty() ? stage.getTime() > settings.start + LONGEST_WAIT : emitter.instance() == null;
            if (over) finish();
            else stage.play(Mth.clamp((int) (seconds * 20 - stage.getTime()) - 2, 1, TICKS_AT_ONCE));
            return;
        }
        if (systems.isEmpty()) {
            for (int i = 0; i < entry.program().systems().size(); i++) systems.add(new Watched(i));
        }
        stage.runtime().objects.values().forEach(object -> object.updateFrame(partial));
        systems.forEach(system -> system.probe.request());
        VFXScheduler.flush();
        var device = GpuDevice.get();
        if (device != null) device.finishReadbacks();
        var pose = emitter.instance() == null ? null : emitter.instance().latestPose();
        for (var system : systems) {
            if (system.take(pose)) continue;
            if (settings.loops && frame > settings.frames()) finish();
            else fail(Component.translatable("photon.vfx.cache.too_large", SimulationCache.MOST_WORDS / (1 << 18)));
            return;
        }
        frame++;
        if (isEnough()) finish();
    }

    private boolean isEnough() {
        int wanted = settings.frames();
        if (frame <= wanted) return false;
        if (!settings.loops) return true;
        return systems.stream().noneMatch(system -> system.compiled.particlesDie() && system.isLeftOver())
                || frame > wanted + Math.max(wanted, SHORTEST_TAIL * settings.rate);
    }

    private void hear(VFXEvent event) {
        var pose = emitter == null || emitter.instance() == null ? null : emitter.instance().latestPose();
        if (pose == null || frame == 0) return;
        var toEmitter = pose.localToWorld().invert(new Matrix4f());
        var position = new Vector3d(event.position()).sub(pose.origin());
        var values = new HashMap<String, float[]>();
        event.values().forEach((name, value) -> {
            var attribute = VFXAttributes.byName(name);
            values.put(name, attribute == null || attribute.meaning() != Meaning.DIRECTION ? value
                    : components(new Vector3f(value).mul(toEmitter.get3x3(new Matrix3f()))));
        });
        events.add(new Event(frame / settings.rate, event.name(), toEmitter.transformPosition(position.get(new Vector3f())), values));
    }

    private static float[] components(Vector3f v) {
        return new float[]{v.x, v.y, v.z};
    }

    private void finish() {
        done = true;
        if (systems.isEmpty() || systems.stream().allMatch(system -> system.births.isEmpty())) {
            fail(Component.translatable("photon.vfx.cache.nothing"));
            return;
        }
        var tracks = new ArrayList<SimulationCache.Track>();
        int frames = systems.stream().mapToInt(system -> system.track.frames()).min().orElse(0);
        for (var system : systems) {
            var track = system.track;
            if (settings.loops) {
                while (track.frames() <= settings.frames()) track.add(new Rows(new long[0], new int[0], new int[0]));
                var merge = new LoopMerge(track, settings.frames());
                jumping += merge.jumping();
                var id = track.layout().column(VFXAttributes.PARTICLE_ID.name());
                boolean inOrder = system.compiled.outputs().stream().anyMatch(output -> output.ribbon() != null
                        && !output.ribbon().connect().equals(RibbonOutputContext.BY_POSITION));
                track = merge.merge(id == null ? -1 : track.layout().halves() + track.layout().offset(id), inOrder, system.compiled.capacity());
                if (track == null) {
                    fail(Component.translatable("photon.vfx.cache.too_large", SimulationCache.MOST_WORDS / (1 << 18)));
                    return;
                }
            }
            tracks.add(track.finish(system.compiled.id()));
        }
        result = new SimulationCache(settings.rate, settings.loops, settings.loops ? settings.frames() : frames,
                SimulationCache.fingerprint(entry.program().compiled()), List.copyOf(tracks), settings.loops ? looped() : List.copyOf(events));
    }

    /** Those of the particles a loop has, when it has them: see {@link LoopMerge}. */
    private List<Event> looped() {
        float length = settings.frames() / settings.rate;
        var looped = new ArrayList<Event>();
        for (var event : events) {
            var age = event.values().get(VFXAttributes.AGE.name());
            float birth = event.time() - (age == null ? 0 : age[0]);
            if (birth <= 0 || birth > length) continue;
            looped.add(new Event(event.time() - (float) (Math.ceil(event.time() / length) - 1) * length, event.name(), event.position(), event.values()));
        }
        return List.copyOf(looped);
    }

    @Override
    public void close() {
        systems.forEach(system -> system.probe.close());
        if (stage != null) stage.close();
    }
}
