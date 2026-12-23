package com.lowdragmc.photon.client.gameobject.particle.renderer;

import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.render.PhotonCameraUtils;
import net.minecraft.client.Camera;
import org.joml.Matrix4fc;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.Collection;

public final class ParticleSorter {
    private TileParticle[] scratch = new TileParticle[0];
    private float[] keys = new float[0];
    private long[] tieKeys = new long[0];
    private int[] order = new int[0];
    private int count;
    private final Vector3f position = new Vector3f();

    public static boolean isOrthographic(@Nullable Matrix4fc projection) {
        return projection != null && Math.abs(projection.m33() - 1f) < 1e-4f && Math.abs(projection.m23()) < 1e-4f;
    }

    public int sort(Collection<IParticle> particles, RendererSetting.SortMode mode,
                    Camera camera, float partialTicks, boolean orthographic) {
        count = 0;
        if (mode == null || mode == RendererSetting.SortMode.NONE || particles.isEmpty()) {
            return 0;
        }
        int cap = particles.size();
        ensureCapacity(cap);

        // the true eye: an editor scene's camera position() is the render origin, not where it looks from
        var camPos = PhotonCameraUtils.eye(camera);
        float cx = 0, cy = 0, cz = 0;
        IParticleEmitter spaceEmitter = null;
        Matrix4f spaceToFx = null;
        var look = camera.forwardVector();
        float fx = look.x();
        float fy = look.y();
        float fz = look.z();

        var effectiveMode = mode;
        if (orthographic) {
            if (mode == RendererSetting.SortMode.DISTANCE) effectiveMode = RendererSetting.SortMode.DEPTH;
            else if (mode == RendererSetting.SortMode.DISTANCE_REVERSE) effectiveMode = RendererSetting.SortMode.DEPTH_REVERSE;
        }

        var position = this.position;
        for (var p : particles) {
            if (!(p instanceof TileParticle tile) || tile.getDelay() > 0) continue;
            int idx = count++;
            scratch[idx] = tile;
            order[idx] = idx;
            long serial = Integer.toUnsignedLong(tile.getSerial());
            if (tile.getEmitter() != spaceEmitter) {
                spaceEmitter = tile.getEmitter();
                spaceToFx = tile.getSpaceToFx();
                cx = (float) (camPos.x - spaceEmitter.fxOriginX());
                cy = (float) (camPos.y - spaceEmitter.fxOriginY());
                cz = (float) (camPos.z - spaceEmitter.fxOriginZ());
            }
            switch (effectiveMode) {
                case DISTANCE -> {
                    tile.getRawSimPos(partialTicks, position).mulPosition(spaceToFx);
                    float dx = position.x - cx, dy = position.y - cy, dz = position.z - cz;
                    keys[idx] = -(dx * dx + dy * dy + dz * dz);
                    tieKeys[idx] = serial;
                }
                case DISTANCE_REVERSE -> {
                    tile.getRawSimPos(partialTicks, position).mulPosition(spaceToFx);
                    float dx = position.x - cx, dy = position.y - cy, dz = position.z - cz;
                    keys[idx] = dx * dx + dy * dy + dz * dz;
                    tieKeys[idx] = serial;
                }
                case DEPTH -> {
                    tile.getRawSimPos(partialTicks, position).mulPosition(spaceToFx);
                    float depth = (position.x - cx) * fx + (position.y - cy) * fy + (position.z - cz) * fz;
                    keys[idx] = -depth;
                    tieKeys[idx] = serial;
                }
                case DEPTH_REVERSE -> {
                    tile.getRawSimPos(partialTicks, position).mulPosition(spaceToFx);
                    float depth = (position.x - cx) * fx + (position.y - cy) * fy + (position.z - cz) * fz;
                    keys[idx] = depth;
                    tieKeys[idx] = serial;
                }
                case OLDEST_IN_FRONT -> {
                    // Painter's order: draw youngest first, oldest last (on top).
                    keys[idx] = tile.getAge();
                    tieKeys[idx] = -serial;
                }
                case YOUNGEST_IN_FRONT -> {
                    keys[idx] = -tile.getAge();
                    tieKeys[idx] = serial;
                }
                default -> {
                    keys[idx] = 0f;
                    tieKeys[idx] = serial;
                }
            }
            if (!Float.isFinite(keys[idx])) {
                keys[idx] = 0f;
            }
        }
        if (count > 1) {
            quickSort(0, count - 1);
        }
        return count;
    }

    public TileParticle get(int sortedIndex) {
        return scratch[order[sortedIndex]];
    }

    public void releaseReferences() {
        Arrays.fill(scratch, 0, count, null);
        count = 0;
    }

    private void ensureCapacity(int required) {
        if (scratch.length >= required) return;
        int next = Math.max(required, Math.max(scratch.length * 2, 32));
        scratch = new TileParticle[next];
        keys = new float[next];
        tieKeys = new long[next];
        order = new int[next];
    }

    private boolean less(int aIdx, int bIdx) {
        int cmp = Float.compare(keys[aIdx], keys[bIdx]);
        if (cmp != 0) return cmp < 0;
        return tieKeys[aIdx] < tieKeys[bIdx];
    }

    private void quickSort(int lo, int hi) {
        while (lo < hi) {
            if (hi - lo <= 16) {
                insertionSort(lo, hi);
                return;
            }
            int mid = (lo + hi) >>> 1;
            if (less(order[mid], order[lo])) swap(lo, mid);
            if (less(order[hi], order[lo])) swap(lo, hi);
            if (less(order[hi], order[mid])) swap(mid, hi);
            int pivot = order[mid];
            int i = lo, j = hi;
            while (true) {
                while (less(order[i], pivot)) i++;
                while (less(pivot, order[j])) j--;
                if (i >= j) break;
                swap(i, j);
                i++;
                j--;
            }
            if (j - lo < hi - j) {
                quickSort(lo, j);
                lo = j + 1;
            } else {
                quickSort(j + 1, hi);
                hi = j;
            }
        }
    }

    private void insertionSort(int lo, int hi) {
        for (int i = lo + 1; i <= hi; i++) {
            int cur = order[i];
            int j = i - 1;
            while (j >= lo && less(cur, order[j])) {
                order[j + 1] = order[j];
                j--;
            }
            order[j + 1] = cur;
        }
    }

    private void swap(int i, int j) {
        int tmp = order[i];
        order[i] = order[j];
        order[j] = tmp;
    }
}
