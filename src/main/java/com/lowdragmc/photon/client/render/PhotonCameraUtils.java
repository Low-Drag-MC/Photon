package com.lowdragmc.photon.client.render;

import com.lowdragmc.lowdraglib2.client.scene.SceneCamera;
import com.lowdragmc.lowdraglib2.client.scene.SceneCameraContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * The two camera positions Photon extraction must keep apart:
 * <ul>
 *   <li>{@link #renderOrigin} — what vertex positions are made relative to ({@code camera.position()}).
 *       The editor's {@link SceneCamera} intentionally returns ZERO there (world-space extraction).</li>
 *   <li>{@link #facingEye} — the true eye position for view-dependent math (billboard planes, ribbon
 *       up-vectors). Using {@code position()} for this breaks in the editor, where it is ZERO.</li>
 * </ul>
 */
public final class PhotonCameraUtils {
    private static final Matrix4f LEVEL_PROJECTION = new Matrix4f();

    private PhotonCameraUtils() {
    }

    /**
     * The projection the world is drawn with this frame. Not {@code CameraRenderState.projectionMatrix}: vanilla
     * multiplies the view bob (and nausea skew) in after, so depth unprojected through that one slides while walking.
     */
    public static Matrix4fc levelProjection() {
        return LEVEL_PROJECTION;
    }

    /**
     * The projection {@code camera}'s view is drawn with: an editor scene publishes its own for the length of its
     * render (the bake runs inside it), the world's is {@link #levelProjection}. 1.21 read
     * {@code RenderSystem.getProjectionMatrix()}, the global 26.1 no longer keeps for a bake to find.
     */
    public static Matrix4fc projection(Camera camera) {
        if (camera instanceof SceneCamera && SceneCameraContext.isActive()) {
            var projection = SceneCameraContext.projection();
            if (projection != null) return projection;
        }
        return LEVEL_PROJECTION;
    }

    /** The camera of the bake in progress ({@code Emitter.extractBatches}); null outside one. */
    @Nullable
    private static Camera bakeCamera;

    /**
     * The camera the running bake draws for: what a per-particle record that depends on the view (a facing mode's
     * rotation) is computed against, from code that is handed only the particle. 1.21 asked the render pass it ran
     * in; a 26.1 bake runs once per draining view, each with its own camera. Outside a bake, the player's.
     */
    public static Camera bakeCamera() {
        var camera = bakeCamera;
        return camera != null ? camera : Minecraft.getInstance().gameRenderer.getMainCamera();
    }

    /** Enter a bake for {@code camera}; returns what {@link #exitBake} restores. */
    @Nullable
    public static Camera enterBake(Camera camera) {
        var previous = bakeCamera;
        bakeCamera = camera;
        return previous;
    }

    public static void exitBake(@Nullable Camera previous) {
        bakeCamera = previous;
    }

    /** {@link #facingEye} in double precision: what a camera's own motion is measured off. */
    public static Vec3 eye(Camera camera) {
        return camera instanceof SceneCamera scene ? scene.sceneEye() : camera.position();
    }

    /** {@code GameRendererMixin}, as the frame's projection is set. */
    public static void setLevelProjection(Matrix4fc projection) {
        LEVEL_PROJECTION.set(projection);
    }

    /** Origin that emitted vertex positions must be relative to. */
    public static Vector3f renderOrigin(Camera camera) {
        return camera.position().toVector3f();
    }

    /** The real eye position for facing/orientation math. */
    public static Vector3f facingEye(Camera camera) {
        if (camera instanceof SceneCamera scene) {
            return scene.sceneEye().toVector3f();
        }
        return camera.position().toVector3f();
    }
}
