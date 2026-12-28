package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.photon.client.gameobject.emitter.data.model.MultiMeshModelSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.joml.Vector4f;

/**
 * Which particles of an output are drawn with one of its meshes: those whose mesh index says so or, where nothing sets
 * that, those whose luck lies between {@code from} and {@code to}. When they go by size it is that which lies there.
 *
 * @param count of the meshes, 0 when all particles have the same
 */
record MeshShare(int index, int count, float from, float to) {
    static final MeshShare ALL = new MeshShare(0, 0, 0, 1);

    boolean isAll() {
        return count == 0;
    }

    boolean isLucky() {
        return from < to;
    }

    /** @param sizes the share of the picture's height a particle takes up at least with the first mesh, the second.. */
    static List<MeshShare> bySize(int count, Vector4f sizes) {
        if (count == 1) return List.of(ALL);
        var shares = new ArrayList<MeshShare>();
        float to = Float.MAX_VALUE;
        for (int i = 0; i < Math.min(count, 4); i++) {
            shares.add(new MeshShare(i, count, sizes.get(i), to));
            to = Math.min(to, sizes.get(i));
        }
        return shares;
    }

    static List<MeshShare> of(MultiMeshModelSource meshes) {
        int count = meshes.meshCount();
        if (count == 1) return List.of(ALL);
        var weights = new float[count];
        float total = 0;
        int last = count - 1;
        for (int i = 0; i < count; i++) {
            float weight = meshes.getEntries().get(i).getWeight();
            if (!Float.isFinite(weight) || weight <= 0) continue;
            total += weights[i] = weight;
            last = i;
        }
        if (total <= 0) {
            Arrays.fill(weights, 1);
            total = count;
        }
        var shares = new ArrayList<MeshShare>();
        float from = 0;
        for (int i = 0; i < count; i++) {
            float to = i < last ? from + weights[i] / total : 1;
            shares.add(new MeshShare(i, count, from, to));
            from = to;
        }
        return shares;
    }
}
