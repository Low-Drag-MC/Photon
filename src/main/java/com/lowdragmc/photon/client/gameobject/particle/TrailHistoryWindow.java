package com.lowdragmc.photon.client.gameobject.particle;

import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Arrays;

public final class TrailHistoryWindow {
    public static final int MAX_SAMPLES = 4096;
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
        if (!position.isFinite()) return;
        float minDist = Float.isFinite(minVertexDistance) && minVertexDistance > 0f ? minVertexDistance : 0f;
        float minDistSq = minDist * minDist;
        float window = Float.isFinite(currentWindow) && currentWindow > 0f ? currentWindow : 0f;

        if (size > 0) {
            int lastIdx = head + size - 1;
            float cutoff = clock - window;
            boolean lastStillVisible = times[lastIdx] >= cutoff;
            if (lastStillVisible) {
                float dx = position.x - posX[lastIdx];
                float dy = position.y - posY[lastIdx];
                float dz = position.z - posZ[lastIdx];
                if (dx * dx + dy * dy + dz * dz < minDistSq) {
                    if (size == 1) {
                        posX[lastIdx] = position.x;
                        posY[lastIdx] = position.y;
                        posZ[lastIdx] = position.z;
                        times[lastIdx] = clock;
                    }
                    return;
                }
            }
        }

        append(position.x, position.y, position.z, clock);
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

    public void projectWindow(float windowDuration, TrailParticle.TailArray out) {
        out.clear();
        if (size == 0 || windowDuration <= 0f || !Float.isFinite(windowDuration)) {
            return;
        }
        float cutoff = clock - windowDuration;
        int firstIn = lowerBound(cutoff);
        if (firstIn >= size) {
            return;
        }

        if (firstIn > 0) {
            int prev = head + firstIn - 1;
            int next = head + firstIn;
            float prevTime = times[prev];
            float nextTime = times[next];
            float span = nextTime - prevTime;
            if (nextTime - cutoff > 1e-4f && span > 1e-6f) {
                float alpha = Mth.clamp((cutoff - prevTime) / span, 0f, 1f);
                float ix = Mth.lerp(alpha, posX[prev], posX[next]);
                float iy = Mth.lerp(alpha, posY[prev], posY[next]);
                float iz = Mth.lerp(alpha, posZ[prev], posZ[next]);
                out.add(new TrailParticle.Tail(new Vector3f(ix, iy, iz), 0f, new Vector4f(1, 1, 1, 1), 0.2f));
            }
        }

        for (int i = firstIn; i < size; i++) {
            int idx = head + i;
            float remaining = Math.max(0f, times[idx] - cutoff);
            out.add(new TrailParticle.Tail(
                    new Vector3f(posX[idx], posY[idx], posZ[idx]),
                    remaining,
                    new Vector4f(1, 1, 1, 1),
                    0.2f));
        }
    }

    public float sampleTime(int logicalIndex) {
        return times[head + logicalIndex];
    }

    public Vector3f samplePosition(int logicalIndex, Vector3f dest) {
        int idx = head + logicalIndex;
        return dest.set(posX[idx], posY[idx], posZ[idx]);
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
