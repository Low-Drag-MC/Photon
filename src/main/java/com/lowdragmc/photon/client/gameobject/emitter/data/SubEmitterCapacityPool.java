package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Weak key/value registry sharing a template's {@code maxParticles} across live hierarchy copies. */
public final class SubEmitterCapacityPool {
    private static final WeakHashMap<ParticleEmitter, Group> GROUPS = new WeakHashMap<>();

    private static final class Group {
        private final Set<ParticleEmitter> members = Collections.newSetFromMap(new WeakHashMap<>());
        /** Every member's particle count at {@code countedAt}. */
        private final Map<ParticleEmitter, Integer> counts = new WeakHashMap<>();
        private long countedAt = Long.MIN_VALUE;
        private int total;
    }

    private SubEmitterCapacityPool() {
    }

    public static synchronized void register(ParticleEmitter template, ParticleEmitter copy) {
        if (template == null || copy == null || template == copy) return;
        GROUPS.computeIfAbsent(template, k -> new Group()).members.add(copy);
    }

    public static synchronized void unregister(ParticleEmitter template, ParticleEmitter copy) {
        if (template == null || copy == null) return;
        var group = GROUPS.get(template);
        if (group != null) {
            group.members.remove(copy);
            group.counts.remove(copy);
            if (group.members.isEmpty()) GROUPS.remove(template);
        }
    }

    /** Particles the other live copies hold, counted once per engine {@code tick}; a negative tick always recounts. */
    public static synchronized int occupiedByOthers(ParticleEmitter template, ParticleEmitter self, long tick) {
        if (template == null) return 0;
        var group = GROUPS.get(template);
        if (group == null || group.members.isEmpty()) return 0;
        if (tick < 0 || tick != group.countedAt) {
            group.counts.clear();
            group.total = 0;
            var iter = group.members.iterator();
            while (iter.hasNext()) {
                var member = iter.next();
                if (!member.isAlive()) {
                    iter.remove();
                    continue;
                }
                int amount = member.getParticleAmount();
                group.counts.put(member, amount);
                group.total += amount;
            }
            group.countedAt = tick;
            if (group.members.isEmpty()) {
                GROUPS.remove(template);
                return 0;
            }
        }
        var own = group.counts.get(self);
        return group.total - (own == null ? 0 : own);
    }

    /** {@code self} just took {@code added} particles: the copies counting after it in the same tick see them. */
    public static synchronized void noteAdded(ParticleEmitter template, ParticleEmitter self, int added) {
        if (template == null || added <= 0) return;
        var group = GROUPS.get(template);
        if (group == null || !group.members.contains(self)) return;
        group.counts.merge(self, added, Integer::sum);
        group.total += added;
    }
}
