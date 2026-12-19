package com.lowdragmc.photon.client.gameobject.particle;

import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.IEffectExecutor;
import com.lowdragmc.photon.client.gameobject.CameraAnchorObject;
import com.lowdragmc.photon.client.gameobject.FXObject;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Supplies where a trail's emitter was between ticks, so a trail sampling faster than the tick ({@link TrailSamplingMode#Frame},
 * {@link TrailSamplingMode#FixedRate}) records the real path of a fast swing rather than a line between two tick poses.
 * Called on the client thread, from the tick and from the frame, and must not change the effect.
 *
 * @see IEffectExecutor#sampleRootPose
 */
@FunctionalInterface
public interface TrailPoseSampler {
    /**
     * @param partialTicks the time asked for, on the clock of {@link IEffectExecutor#updateFXObjectFrame}: 0 is the pose the
     *                     latest tick placed, 1 the next tick's. Negative values reach back before the latest tick: a
     *                     Fixed Rate trail catching up on a slow frame or on a tick no frame saw.
     * @param position     the world position to write
     * @param rotation     the world rotation to write
     * @return whether a pose was written; false makes the trail interpolate between the poses it saw
     */
    boolean samplePose(float partialTicks, Vector3f position, Quaternionf rotation);

    /**
     * {@code object}'s pose at {@code partialTicks}, carried along with its effect's root as the executor reports it
     * ({@link IEffectExecutor#sampleRootPose}); its offset from the root is the one it has now. Unknown under a camera
     * anchor, which doesn't follow the root.
     */
    static boolean fromRoot(FXObject object, float partialTicks, Vector3f position, Quaternionf rotation) {
        if (!fromRootFx(object, partialTicks, position, rotation)) return false;
        object.fxToWorldFloat(position);
        return true;
    }

    /** {@link #fromRoot} with the position in the FX space of {@code object}'s effect ({@link FXObject#fxPosition}). */
    static boolean fromRootFx(FXObject object, float partialTicks, Vector3f position, Quaternionf rotation) {
        var executor = object.getEffectExecutor();
        if (executor == null || !(object.getScene() instanceof FXRuntime runtime)) return false;
        for (var parent = object.transform().parent(); parent != null; parent = parent.parent()) {
            if (parent.sceneObject() instanceof CameraAnchorObject anchor && anchor.isActive()) return false;
        }
        var world = new Vector3d();
        if (!executor.sampleRootWorldPose(runtime.root, partialTicks, world, rotation) || !world.isFinite()
                || !rotation.isFinite() || rotation.lengthSquared() < 1e-12f) {
            return false;
        }
        object.worldToFx(world.x, world.y, world.z, position);
        var root = runtime.root;
        var rootPosition = root instanceof FXObject fx ? fx.fxPosition() : root.transform().position();
        var turn = new Quaternionf(root.transform().rotation()).invert().premul(rotation.normalize());
        var offset = object.fxPosition().sub(rootPosition);
        position.add(turn.transform(offset));
        rotation.set(turn).mul(object.transform().rotation());
        return true;
    }
}
