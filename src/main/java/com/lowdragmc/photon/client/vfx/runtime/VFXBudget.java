package com.lowdragmc.photon.client.vfx.runtime;

import com.google.common.collect.MapMaker;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.gpu.CommandList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Shares the particles the player allows for among all effects, the nearest first. It goes by counts that are a few
 * frames old, so there can be more for a moment.
 */
final class VFXBudget {
    private static final Set<VFXInstance> HOLDING = Collections.newSetFromMap(new MapMaker().weakKeys().makeMap());

    private VFXBudget() {
    }

    static void add(VFXInstance instance) {
        HOLDING.add(instance);
    }

    static void remove(VFXInstance instance) {
        HOLDING.remove(instance);
    }

    static List<VFXInstance> all() {
        return HOLDING.stream().filter(instance -> !instance.isBroken()).toList();
    }

    static void share(CommandList commands) {
        long left = PhotonConfig.INSTANCE.gpuParticleBudget.get();
        var all = all();
        if (capacity(all) > left) {
            all = all.stream().sorted(Comparator.comparingDouble(VFXInstance::distance)).toList();
        } else {
            left = Long.MAX_VALUE;
        }
        for (var instance : all) {
            long alive = instance.systems().stream().filter(VFXBudget::counts).mapToLong(VFXInstance.SystemState::alive).sum();
            for (var system : instance.systems()) {
                if (!counts(system)) continue;
                system.limit(commands, left >= alive ? left - alive + system.alive()
                        : left <= 0 ? 0 : left * system.alive() / alive);
            }
            left -= alive;
        }
    }

    private static long capacity(List<VFXInstance> instances) {
        long capacity = 0;
        for (var instance : instances) {
            for (var system : instance.systems()) if (counts(system)) capacity += system.program().system().capacity();
        }
        return capacity;
    }

    /** A grid with holes is none: it keeps all of its cells, and takes no particles from others for them. */
    private static boolean counts(VFXInstance.SystemState system) {
        return system.program().system().grid() == null;
    }
}
