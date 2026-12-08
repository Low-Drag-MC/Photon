package com.lowdragmc.photon.client.gameobject.emitter.data;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;

public record SubEmitterInheritance(
        @Nullable Vector4f color,
        @Nullable Vector3f size,
        @Nullable Vector3f rotation,
        /** Parent remaining lifetime in seconds (>= 0), or negative when disabled. */
        float lifetimeSecondsFactor
) {
    public static SubEmitterInheritance from(SubEmitterSnapshot snapshot, SubEmittersSetting.Emitter entry) {
        Vector4f c = entry.isInheritColor() ? new Vector4f(snapshot.color()) : null;
        Vector3f s = entry.isInheritSize() ? new Vector3f(snapshot.size()) : null;
        Vector3f r = entry.isInheritRotation() ? new Vector3f(snapshot.rotation()) : null;
        float lifeSec = entry.isInheritLifetime() && snapshot.remainingLifetime() >= 0f
                ? snapshot.remainingLifetime() * 0.05f
                : -1f;
        return new SubEmitterInheritance(c, s, r, lifeSec);
    }
}
