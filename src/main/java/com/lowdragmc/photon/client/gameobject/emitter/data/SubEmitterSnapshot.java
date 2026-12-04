package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import org.joml.Vector3f;
import org.joml.Vector4f;

public record SubEmitterSnapshot(
        Vector3f worldPosition,
        Vector3f worldVelocity,
        Vector4f color,
        Vector3f size,
        Vector3f rotation,
        float remainingLifetime,
        float totalLifetime,
        float age,
        float t
) {
    public static SubEmitterSnapshot from(TileParticle particle) {
        float life = particle.getLifetime();
        float age = particle.getAge();
        float remaining = life > 0f ? Math.max(0f, life - age) : -1f;
        return new SubEmitterSnapshot(
                particle.getWorldPos(1f),
                particle.getRealVelocity(),
                particle.getRealColor(1f),
                particle.getRealSize(1f),
                particle.getRealRotation(1f),
                remaining,
                life,
                age,
                particle.getT()
        );
    }

    public static SubEmitterSnapshot at(Vector3f worldPosition) {
        return new SubEmitterSnapshot(
                new Vector3f(worldPosition),
                new Vector3f(),
                new Vector4f(1f, 1f, 1f, 1f),
                new Vector3f(1f, 1f, 1f),
                new Vector3f(),
                -1f,
                0f,
                0f,
                0f
        );
    }
}
