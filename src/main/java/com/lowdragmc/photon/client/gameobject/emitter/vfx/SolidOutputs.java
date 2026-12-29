package com.lowdragmc.photon.client.gameobject.emitter.vfx;

import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.ParticleQueueRenderType;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.world.phys.AABB;

/** Stands for an emitter among what is drawn before water and glass: it draws those outputs that are to be solid. */
final class SolidOutputs extends Particle {
    private static final int PATIENCE = 5;

    private final VFXEmitter emitter;
    /** Ticks of the emitter since whoever plays this one last did. */
    private int unseen;

    SolidOutputs(VFXEmitter emitter) {
        super(null, 0, 0, 0);
        this.emitter = emitter;
    }

    /** Whether nobody plays it any more: everything there was may have been cleared away. */
    boolean isForgotten() {
        return ++unseen > PATIENCE;
    }

    @Override
    public void tick() {
        unseen = 0;
    }

    @Override
    public boolean isAlive() {
        return emitter.isDrawnBy(this);
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTicks) {
        emitter.renderSolid(buffer, camera, partialTicks);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleQueueRenderType.OPAQUE_QUEUE;
    }

    @Override
    public AABB getRenderBoundingBox(float partialTicks) {
        return emitter.getRenderBoundingBox(partialTicks);
    }
}
