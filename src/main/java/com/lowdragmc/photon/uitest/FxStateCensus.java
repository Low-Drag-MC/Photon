package com.lowdragmc.photon.uitest;

import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.SpawnFrame;
import com.lowdragmc.photon.client.gameobject.particle.TrailHistoryWindow;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Every float and double a playing effect's state reaches, by field path, that is far from zero. At a site far out,
 * those are coordinates, in world or in FX space; taking a census of the same moment in several runs tells which of
 * them moved with the FX origin. A matrix gives its translation ({@code #t}) and the point it maps to zero
 * ({@code #p}): whichever of the two is a position. Left out: renderer scratch, the unused slots of ring buffers,
 * the origin itself, sub-emitter copies (effects with origins of their own) and a spawn frame's matrices, which only
 * turn directions.
 */
final class FxStateCensus {
    static final double FLOOR = 500;
    private static final double CEILING = 1e6;

    private final Map<String, Double> values = new LinkedHashMap<>();
    @Nullable
    private final Set<String> also;
    private final IdentityHashMap<Object, Boolean> seen = new IdentityHashMap<>();
    private final ArrayDeque<Object> objects = new ArrayDeque<>();
    private final ArrayDeque<String> paths = new ArrayDeque<>();
    private int visited;

    private FxStateCensus(@Nullable Set<String> also) {
        this.also = also;
    }

    /** @param also paths to take whatever their value, besides every path far from zero */
    static Map<String, Double> take(FXRuntime runtime, @Nullable Set<String> also) {
        var census = new FxStateCensus(also);
        int i = 0;
        for (var object : runtime.objects.values()) census.push(object, "objects[" + i++ + "]");
        census.drain();
        census.values.put("#visited", (double) census.visited);
        return census.values;
    }

    // a spawn frame is a value shared by the particles born under it, until a new origin gives each its own
    private void push(Object object, String path) {
        if (object == null || !(object instanceof SpawnFrame) && seen.put(object, Boolean.TRUE) != null) return;
        objects.add(object);
        paths.add(path);
    }

    private void record(String path, double value) {
        if (!Double.isFinite(value)) return;
        if (Math.abs(value) >= FLOOR && Math.abs(value) <= CEILING || also != null && also.contains(path)) values.put(path, value);
    }

    private void drain() {
        while (!objects.isEmpty()) {
            var object = objects.poll();
            var path = paths.poll();
            visited++;
            try {
                visit(object, path);
            } catch (ReflectiveOperationException | RuntimeException e) {
                values.put(path + " !" + e.getClass().getSimpleName(), Double.NaN);
            }
        }
    }

    private void visit(Object object, String path) throws ReflectiveOperationException {
        switch (object) {
            case float[] array -> {
                for (int i = 0; i < array.length; i++) record(path + "[" + i + "]", array[i]);
            }
            case double[] array -> {
                for (int i = 0; i < array.length; i++) record(path + "[" + i + "]", array[i]);
            }
            case Object[] array -> {
                for (int i = 0; i < array.length; i++) element(array[i], path + "[" + i + "]");
            }
            case Map<?, ?> map -> {
                int i = 0;
                for (var value : map.values()) element(value, path + "{" + i++ + "}");
            }
            case Iterable<?> iterable when !isOwn(object.getClass()) -> {
                int i = 0;
                for (var value : iterable) element(value, path + "[" + i++ + "]");
            }
            case Matrix4fc matrix -> {
                record(path + "#t.x", matrix.m30());
                record(path + "#t.y", matrix.m31());
                record(path + "#t.z", matrix.m32());
                var zero = matrix.invert(new Matrix4f()).transformPosition(new Vector3f());
                record(path + "#p.x", zero.x);
                record(path + "#p.y", zero.y);
                record(path + "#p.z", zero.z);
            }
            case TrailHistoryWindow window -> live(TrailHistoryWindow.class, window, path, "head", "size", "posX", "posY", "posZ");
            case TrailParticle.TailArray tails -> live(TrailParticle.TailArray.class, tails, path, null, "size", "posX", "posY", "posZ");
            default -> fields(object, path);
        }
    }

    private void element(Object value, String path) {
        switch (value) {
            case null -> {
            }
            case Float f -> record(path, f);
            case Double d -> record(path, d);
            default -> {
                if (walkable(value)) push(value, path);
            }
        }
    }

    // the used part of a ring buffer: the rest holds samples that expired and were never moved
    private void live(Class<?> type, Object buffer, String path, String headField, String sizeField, String... arrays)
            throws ReflectiveOperationException {
        int head = headField == null ? 0 : field(type, headField).getInt(buffer);
        int size = field(type, sizeField).getInt(buffer);
        for (var name : arrays) {
            var array = (float[]) field(type, name).get(buffer);
            for (int i = head; i < head + size; i++) record(path + "." + name + "[" + (i - head) + "]", array[i]);
        }
    }

    private void fields(Object object, String path) throws ReflectiveOperationException {
        for (var type = object.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            if (!isOwn(type) && !type.getName().equals("net.minecraft.client.particle.Particle")) continue;
            for (var field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || skipped(type, field.getName())) continue;
                field.setAccessible(true);
                var kind = field.getType();
                if (kind == float.class) {
                    record(path + "." + field.getName(), field.getFloat(object));
                } else if (kind == double.class) {
                    record(path + "." + field.getName(), field.getDouble(object));
                } else if (!kind.isPrimitive() && isOwn(type)) {
                    var value = field.get(object);
                    if (walkable(value)) push(value, path + "." + field.getName());
                }
            }
        }
    }

    private static boolean skipped(Class<?> owner, String name) {
        return name.toLowerCase().contains("scratch")
                || owner == FXObject.class && name.startsWith("origin")
                || owner == ParticleEmitter.class && name.equals("spawnedRuntimes")
                || owner == SpawnFrame.class && (name.equals("emitterToSim") || name.equals("simToEmitter"));
    }

    private static boolean walkable(Object value) {
        if (value == null) return false;
        if (value instanceof float[] || value instanceof double[] || value instanceof Object[]) return true;
        if (value instanceof Map<?, ?> || value instanceof Iterable<?>) return true;
        return isOwn(value.getClass());
    }

    private static boolean isOwn(Class<?> type) {
        var name = type.getName();
        // renderers keep per-frame scratch only, rebuilt from the particles every frame
        return (name.startsWith("com.lowdragmc.photon.") && !name.contains(".renderer.") && !name.contains(".uitest."))
                || name.startsWith("org.joml.");
    }

    private static final Map<String, Field> FIELDS = new java.util.concurrent.ConcurrentHashMap<>();

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        var key = type.getName() + "#" + name;
        var cached = FIELDS.get(key);
        if (cached != null) return cached;
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        FIELDS.put(key, field);
        return field;
    }

    /** How a later take of the same moment compares: a path present in only one of them. */
    static List<String> missing(Map<String, Double> a, Map<String, Double> b) {
        var out = new ArrayList<String>();
        for (var key : a.keySet()) if (!b.containsKey(key)) out.add(key);
        return out;
    }
}
