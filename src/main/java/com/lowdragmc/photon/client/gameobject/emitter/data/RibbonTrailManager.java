package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.RibbonTrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@OnlyIn(Dist.CLIENT)
public final class RibbonTrailManager {
    private static final Comparator<TileParticle> BY_AGE_DESC_SERIAL_ASC = Comparator
            .comparingDouble(TileParticle::getAge).reversed()
            .thenComparingLong(p -> Integer.toUnsignedLong(p.getSerial()));

    private final ArrayList<TileParticle> liveOwners = new ArrayList<>();
    private final ArrayList<TileParticle> orderedOwners = new ArrayList<>();
    private final ArrayList<ArrayList<TileParticle>> slotMembers = new ArrayList<>();
    private final ArrayList<RibbonTrailParticle> pool = new ArrayList<>();
    private final ArrayList<IParticle> activeStrips = new ArrayList<>();
    private TrailEmitter renderOwner;

    public void pipe(ParticleEmitter emitter, RenderPassPipeline pipeline, int ribbonCount, boolean attachToTransform) {
        var strips = prepare(emitter, ribbonCount, attachToTransform);
        if (!strips.isEmpty()) {
            pipeline.pipeQueue(emitter.config.trails.config.particleRenderType, strips, emitter);
        }
    }

    /**
     * Strip {@code k} links the live particles whose emission serial is {@code k} modulo the ribbon count,
     * oldest first. Keyed on the serial rather than the rank, so a dying particle never moves the others to
     * another strip; strip {@code k} is always pool entry {@code k}.
     */
    public List<IParticle> prepare(ParticleEmitter emitter, int ribbonCount, boolean attachToTransform) {
        int count = Math.max(1, ribbonCount);
        collectOwners(emitter);
        activeStrips.clear();

        if (slotMembers.size() > count) {
            slotMembers.subList(count, slotMembers.size()).clear();
        }
        for (var members : slotMembers) {
            members.clear();
        }
        int usedSlots = 0;
        for (var owner : orderedOwners) {
            int slot = (int) (Integer.toUnsignedLong(owner.getSerial()) % count);
            while (slotMembers.size() <= slot) {
                slotMembers.add(new ArrayList<>());
            }
            slotMembers.get(slot).add(owner);
            usedSlots = Math.max(usedSlots, slot + 1);
        }

        for (int slot = 0; slot < usedSlots; slot++) {
            var members = slotMembers.get(slot);
            var strip = slot < pool.size() ? pool.get(slot) : null;
            if (members.isEmpty() || (members.size() == 1 && !attachToTransform)) {
                if (strip != null) strip.clearMembers();
                continue;
            }
            strip = acquireStrip(emitter, slot);
            strip.setMembers(members, attachToTransform);
            activeStrips.add(strip);
        }
        for (int i = usedSlots; i < pool.size(); i++) {
            pool.get(i).clearMembers();
        }
        return activeStrips;
    }

    private void collectOwners(ParticleEmitter emitter) {
        var primaryQueue = emitter.getParticles().get(emitter.config.particleRenderType);
        int count = 0;
        boolean changed = false;
        if (primaryQueue != null) {
            for (var p : primaryQueue) {
                if (!(p instanceof TileParticle tile) || !tile.isAlive() || tile.getDelay() > 0f) continue;
                if (count == liveOwners.size()) {
                    liveOwners.add(tile);
                    changed = true;
                } else if (liveOwners.get(count) != tile) {
                    liveOwners.set(count, tile);
                    changed = true;
                }
                count++;
            }
        }
        if (count < liveOwners.size()) {
            liveOwners.subList(count, liveOwners.size()).clear();
            changed = true;
        }
        if (changed || needsResort()) {
            orderedOwners.clear();
            orderedOwners.ensureCapacity(count);
            orderedOwners.addAll(liveOwners);
            orderedOwners.sort(BY_AGE_DESC_SERIAL_ASC);
        }
    }

    private boolean needsResort() {
        for (int i = 1; i < orderedOwners.size(); i++) {
            if (BY_AGE_DESC_SERIAL_ASC.compare(orderedOwners.get(i - 1), orderedOwners.get(i)) > 0) {
                return true;
            }
        }
        return false;
    }

    private RibbonTrailParticle acquireStrip(ParticleEmitter emitter, int index) {
        // built in index order, so pool entry k always draws the same randoms from the seeded owner
        while (pool.size() <= index) {
            if (renderOwner == null) {
                // Isolated TrailEmitter so constructing strips never consumes the parent emitter's RNG.
                renderOwner = new TrailEmitter(emitter.config.trails.config);
                renderOwner.setRandomSeed(0L);
            }
            pool.add(new RibbonTrailParticle(renderOwner, emitter));
        }
        return pool.get(index);
    }

    public void clear() {
        for (var strip : pool) {
            strip.clearMembers();
        }
        liveOwners.clear();
        orderedOwners.clear();
        slotMembers.clear();
        activeStrips.clear();
        pool.clear();
        renderOwner = null;
    }
}
