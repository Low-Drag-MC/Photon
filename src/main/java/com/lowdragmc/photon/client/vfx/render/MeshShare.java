package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.photon.client.gameobject.emitter.data.model.MultiMeshModelSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Which particles of an output are drawn with one of its meshes: those whose mesh index says so or, where nothing sets
 * that, those whose luck lies between {@code from} and {@code to}.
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
