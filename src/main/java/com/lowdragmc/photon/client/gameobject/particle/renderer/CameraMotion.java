package com.lowdragmc.photon.client.gameobject.particle.renderer;

import com.lowdragmc.photon.client.render.PhotonCameraUtils;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.WeakHashMap;

/**
 * The render-frame clock, and each camera's own translation in blocks/second measured from one frame's
 * position to the next. Keyed by camera rather than read off its entity, so the editor's free camera moves
 * a stretched billboard exactly like the player does, and a standing player whose head bobs does not.
 * Measured off the true eye ({@link PhotonCameraUtils#eye}): an editor scene's camera {@code position()} is
 * the render origin, which never moves.
 */
public final class CameraMotion {
    private static final WeakHashMap<Camera, Sample> CAMERAS = new WeakHashMap<>();
    private static long frame;
    private static long frameTime = System.nanoTime();

    private CameraMotion() {
    }

    /** Called once per rendered frame, in-world and in the editor alike. */
    public static synchronized void beginFrame() {
        frame++;
        frameTime = System.nanoTime();
    }

    public static long frame() {
        return frame;
    }

    /** Into {@code dest}; any thread, as a bake's workers ask too. */
    public static synchronized Vector3f velocity(Camera camera, Vector3f dest) {
        return dest.set(CAMERAS.computeIfAbsent(camera, ignored -> new Sample())
                .advance(frame, frameTime, PhotonCameraUtils.eye(camera)));
    }

    static final class Sample {
        private long frame = Long.MIN_VALUE;
        private long time;
        private Vec3 position;
        private final Vector3f velocity = new Vector3f();

        Vector3fc advance(long nextFrame, long nextTime, Vec3 nextPosition) {
            if (frame == nextFrame) return velocity;
            long elapsed = nextTime - time;
            if (position != null && elapsed > 0) {
                double perSecond = 1e9 / elapsed;
                velocity.set((float) ((nextPosition.x - position.x) * perSecond),
                        (float) ((nextPosition.y - position.y) * perSecond),
                        (float) ((nextPosition.z - position.z) * perSecond));
                if (!velocity.isFinite()) velocity.zero();
            } else {
                velocity.zero();
            }
            position = nextPosition;
            time = nextTime;
            frame = nextFrame;
            return velocity;
        }
    }
}
