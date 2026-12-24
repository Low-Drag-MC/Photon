package com.lowdragmc.photon.client.gameobject.particle;

import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Arrays;

public final class TrailHistoryWindow {
    public static final int MAX_SAMPLES = 4096;
    /** Points closer than this are one point to the renderers: a shorter segment has no usable direction. */
    public static final float COINCIDENT_DISTANCE_SQ = 1e-8f;
    private static final int INITIAL_CAPACITY = 16;

    private float[] posX = new float[INITIAL_CAPACITY];
    private float[] posY = new float[INITIAL_CAPACITY];
    private float[] posZ = new float[INITIAL_CAPACITY];
    private float[] times = new float[INITIAL_CAPACITY];
    private int head = 0;
    private int size = 0;
    private float clock = 0f;

    public float clock() {
        return clock;
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public void clear() {
        head = 0;
        size = 0;
        clock = 0f;
    }

    public void advance(float dt) {
        if (dt > 0f && Float.isFinite(dt)) {
            clock += dt;
        }
    }

    public void record(Vector3f position, float minVertexDistance, float currentWindow) {
        record(position, clock, minVertexDistance, currentWindow);
    }

    /** Records a sample stamped {@code time}, which may run ahead of the clock (a frame between ticks) but never back. */
    public void record(Vector3f position, float time, float minVertexDistance, float currentWindow) {
        if (!position.isFinite() || !Float.isFinite(time)) return;
        float minDist = Float.isFinite(minVertexDistance) && minVertexDistance > 0f ? minVertexDistance : 0f;
        float minDistSq = minDist * minDist;
        float window = Float.isFinite(currentWindow) && currentWindow > 0f ? currentWindow : 0f;

        // an expired last sample is recorded again even when the head has not moved, so the window always holds
        // a recent anchor; projectFrame merges the repeated point
        if (size > 0) {
            int lastIdx = head + size - 1;
            if (time < times[lastIdx]) return;
            float cutoff = time - window;
            boolean lastStillVisible = times[lastIdx] >= cutoff;
            if (lastStillVisible) {
                float dx = position.x - posX[lastIdx];
                float dy = position.y - posY[lastIdx];
                float dz = position.z - posZ[lastIdx];
                if (dx * dx + dy * dy + dz * dz < minDistSq) {
                    return;
                }
            }
        }

        append(position.x, position.y, position.z, time);
    }

    public void evictOlderThan(float maxRetention) {
        if (size == 0) return;
        float retention = Float.isFinite(maxRetention) && maxRetention > 0f ? maxRetention : 0f;
        float evictCutoff = clock - retention;

        // Keep at most one predecessor strictly before evictCutoff so boundary interpolation remains exact.
        int firstAtOrAfter = lowerBound(evictCutoff);
        int keepFrom = Math.max(0, firstAtOrAfter - 1);
        if (keepFrom > 0) {
            dropPrefix(keepFrom);
        }
        if (size > MAX_SAMPLES) {
            dropPrefix(size - MAX_SAMPLES);
        }
    }

    public boolean hasSampleAtOrAfter(float time) {
        return size > 0 && times[head + size - 1] >= time;
    }

    public void projectWindow(float windowDuration, TrailParticle.TailArray out) {
        projectFrame(clock, windowDuration, null, out);
    }

    /**
     * Projects the samples newer than {@code renderClock - window} into {@code out}, oldest first, with the
     * tail end cut in by time between the two samples that straddle the cutoff. Each vertex's lifetime is its
     * time left in the window. A non-null {@code headPosition} is the live end at {@code renderClock}.
     * Coincident neighbours collapse into the newer one, so the output never has a zero-length segment.
     */
    public void projectFrame(float renderClock, float window, @Nullable Vector3f headPosition, TrailParticle.TailArray out) {
        out.clear();
        if (!(window > 0f) || !Float.isFinite(window) || !Float.isFinite(renderClock)) {
            return;
        }
        boolean hasHead = headPosition != null && headPosition.isFinite();
        float cutoff = renderClock - window;
        int firstIn = lowerBound(cutoff);

        if (firstIn > 0 && (firstIn < size || hasHead)) {
            int prev = head + firstIn - 1;
            float prevTime = times[prev];
            float nextTime, nx, ny, nz;
            if (firstIn < size) {
                int next = head + firstIn;
                nextTime = times[next];
                nx = posX[next];
                ny = posY[next];
                nz = posZ[next];
            } else {
                nextTime = renderClock;
                nx = headPosition.x;
                ny = headPosition.y;
                nz = headPosition.z;
            }
            float span = nextTime - prevTime;
            if (nextTime - cutoff > 1e-4f && span > 1e-6f) {
                float alpha = Math.clamp((cutoff - prevTime) / span, 0f, 1f);
                addDistinct(out, Mth.lerp(alpha, posX[prev], nx), Mth.lerp(alpha, posY[prev], ny),
                        Mth.lerp(alpha, posZ[prev], nz), 0f);
            }
        }

        for (int i = firstIn; i < size; i++) {
            int idx = head + i;
            addDistinct(out, posX[idx], posY[idx], posZ[idx], Math.max(0f, times[idx] - cutoff));
        }
        if (hasHead) {
            addDistinct(out, headPosition.x, headPosition.y, headPosition.z, window);
        }
    }

    private static void addDistinct(TrailParticle.TailArray out, float x, float y, float z, float lifeTime) {
        int last = out.size() - 1;
        if (last >= 0 && out.distanceSquared(last, x, y, z) <= COINCIDENT_DISTANCE_SQ) {
            out.setPoint(last, x, y, z, lifeTime);
        } else {
            out.add(x, y, z, lifeTime);
        }
    }

    public float sampleTime(int logicalIndex) {
        return times[head + logicalIndex];
    }

    public Vector3f samplePosition(int logicalIndex, Vector3f dest) {
        int idx = head + logicalIndex;
        return dest.set(posX[idx], posY[idx], posZ[idx]);
    }

    void translate(float x, float y, float z) {
        for (int i = head; i < head + size; i++) {
            posX[i] += x;
            posY[i] += y;
            posZ[i] += z;
        }
    }

    TrailHistoryWindow translated(float x, float y, float z) {
        var copy = new TrailHistoryWindow();
        int capacity = Math.max(size, INITIAL_CAPACITY);
        copy.posX = new float[capacity];
        copy.posY = new float[capacity];
        copy.posZ = new float[capacity];
        copy.times = Arrays.copyOfRange(times, head, head + capacity);
        for (int i = 0; i < size; i++) {
            copy.posX[i] = posX[head + i] + x;
            copy.posY[i] = posY[head + i] + y;
            copy.posZ[i] = posZ[head + i] + z;
        }
        copy.size = size;
        copy.clock = clock;
        return copy;
    }

    private void append(float x, float y, float z, float t) {
        if (size >= MAX_SAMPLES) {
            dropPrefix(size - MAX_SAMPLES + 1);
        }
        ensureSpaceForOne();
        int idx = head + size;
        posX[idx] = x;
        posY[idx] = y;
        posZ[idx] = z;
        times[idx] = t;
        size++;
    }

    private void dropPrefix(int count) {
        if (count <= 0) return;
        if (count >= size) {
            head = 0;
            size = 0;
            return;
        }
        head += count;
        size -= count;
        if (head >= 64 && head >= posX.length / 2) {
            compact();
        }
    }

    private void compact() {
        if (head == 0) return;
        if (size > 0) {
            System.arraycopy(posX, head, posX, 0, size);
            System.arraycopy(posY, head, posY, 0, size);
            System.arraycopy(posZ, head, posZ, 0, size);
            System.arraycopy(times, head, times, 0, size);
        }
        head = 0;
    }

    private void ensureSpaceForOne() {
        if (head + size < posX.length) return;
        if (head > 0 && size < posX.length) {
            compact();
            return;
        }
        int newCap = Math.min(MAX_SAMPLES + 1, Math.max(posX.length * 2, INITIAL_CAPACITY));
        if (head > 0) {
            compact();
        }
        posX = Arrays.copyOf(posX, newCap);
        posY = Arrays.copyOf(posY, newCap);
        posZ = Arrays.copyOf(posZ, newCap);
        times = Arrays.copyOf(times, newCap);
    }

    private int lowerBound(float targetTime) {
        int lo = 0;
        int hi = size;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (times[head + mid] < targetTime) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }
}
