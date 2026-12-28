package com.lowdragmc.photon.client.vfx.data;

import com.lowdragmc.photon.client.vfx.runtime.VFXHost;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXView;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Where and when a kernel runs.
 *
 * @param instance     the effect it is part of
 * @param system       the particles it works on
 * @param origin       the world position its world coordinates count from
 * @param localToWorld from the effect object to those coordinates
 * @param view         what the frame is seen from; the last one while an effect catches up unseen
 * @param scene        what was drawn of the frame so far; null while none is being drawn
 * @param duration     seconds of the step
 * @param shift        what positions kept along the world's axes are still off by, but for those just born
 */
public record VFXDataContext(VFXInstance instance, VFXInstance.SystemState system, Vector3d origin, Matrix4f localToWorld, VFXView view,
                             @Nullable VFXScene scene, float duration, Vector3f shift) {

    @Nullable
    public Level level() {
        return host().level();
    }

    /** Where in the world the effect object is, for what looks around it. */
    public Vector3d place() {
        return new Vector3d(origin).add(localToWorld.m30(), localToWorld.m31(), localToWorld.m32());
    }

    /** What the effect is part of. */
    public VFXHost host() {
        return instance.host();
    }
}
