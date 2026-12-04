package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Weak key/value registry sharing a template's {@code maxParticles} across live hierarchy copies. */
public final class SubEmitterCapacityPool {
    private static final WeakHashMap<ParticleEmitter, Set<ParticleEmitter>> GROUPS = new WeakHashMap<>();

    private SubEmitterCapacityPool() {
    }

    public static synchronized void register(ParticleEmitter template, ParticleEmitter copy) {
        if (template == null || copy == null || template == copy) return;
        GROUPS.computeIfAbsent(template, k -> Collections.newSetFromMap(new WeakHashMap<>())).add(copy);
    }

    public static synchronized void unregister(ParticleEmitter template, ParticleEmitter copy) {
        if (template == null || copy == null) return;
        var set = GROUPS.get(template);
        if (set != null) {
            set.remove(copy);
            if (set.isEmpty()) GROUPS.remove(template);
        }
    }

    public static synchronized int occupiedByOthers(ParticleEmitter template, ParticleEmitter self) {
        if (template == null) return 0;
        var set = GROUPS.get(template);
        if (set == null || set.isEmpty()) return 0;
        int total = 0;
        var iter = set.iterator();
        while (iter.hasNext()) {
            var other = iter.next();
            if (other == self) continue;
            if (!other.isAlive()) {
                iter.remove();
                continue;
            }
            total += other.getParticleAmount();
        }
        if (set.isEmpty()) GROUPS.remove(template);
        return total;
    }
}
