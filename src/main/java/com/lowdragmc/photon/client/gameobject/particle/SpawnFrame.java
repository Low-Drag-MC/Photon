package com.lowdragmc.photon.client.gameobject.particle;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * An emitter, as a coordinate system, expressed in its own simulation space — the frame a particle was
 * born into.
 *
 * <p>Values an author gives "in the emitter's axes" (velocity-over-lifetime, force-over-lifetime) and
 * anything emitter-relative (an orbital pivot, the local-position GPU channel) live in this frame.
 * Simulation space is NOT that frame: outside {@code Local} it is the world, where a particle's stored
 * position is an absolute coordinate — reading it as emitter-relative drops an orbit pivot on the world
 * origin, hundreds of blocks away.
 *
 * <p>A particle keeps the frame it was born with rather than following the emitter, so an emitter that
 * moves or turns cannot re-aim particles it deliberately left behind in the world. That also matches
 * the pre-2.2.0 releases, where {@code World} simulation space was the emitter's spawn-time transform
 * rather than the identity.
 *
 * <p>Immutable and shared: every particle emitted while the emitter's transform is unchanged points at
 * the same instance (see {@code ParticleEmitter#currentSpawnFrame}), so this costs one reference per
 * particle instead of two matrices. A {@code null} frame means identity — in {@code Local} simulation
 * space the emitter's frame IS simulation space and no conversion is needed at all.
 */
@OnlyIn(Dist.CLIENT)
public final class SpawnFrame {

    private final Matrix4f emitterToSim;
    private final Matrix4f simToEmitter;
    private final Quaternionf emitterToSimRotation;
    private final float originX;
    private final float originY;
    private final float originZ;

    /**
     * @param emitterToWorld the emitter's {@code localToWorldMatrix} at spawn
     * @param worldToEmitter its {@code worldToLocalMatrix} at spawn
     * @param worldToSim     simulation space's {@code worldToLocal}
     * @param simToWorld     simulation space's {@code localToWorld}
     */
    public SpawnFrame(Matrix4f emitterToWorld, Matrix4f worldToEmitter, Matrix4f worldToSim, Matrix4f simToWorld) {
        // Copied, never referenced: Transform rebuilds its cached matrices in place of the old ones, so
        // holding a reference would silently un-freeze the frame. The inverse is composed from the two
        // already-cached matrices rather than inverted.
        this.emitterToSim = new Matrix4f(worldToSim).mul(emitterToWorld);
        this.simToEmitter = new Matrix4f(worldToEmitter).mul(simToWorld);
        this.emitterToSimRotation = extractPureRotation(this.emitterToSim);
        this.originX = emitterToSim.m30();
        this.originY = emitterToSim.m31();
        this.originZ = emitterToSim.m32();
    }

    private SpawnFrame(Matrix4f emitterToSim, Matrix4f simToEmitter, Quaternionf emitterToSimRotation,
                       float originX, float originY, float originZ) {
        this.emitterToSim = emitterToSim;
        this.simToEmitter = simToEmitter;
        this.emitterToSimRotation = emitterToSimRotation;
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
    }

    private static Quaternionf extractPureRotation(Matrix4f mat) {
        var basis = new Matrix3f(mat);
        var c0 = new Vector3f(basis.m00, basis.m01, basis.m02);
        var c1 = new Vector3f(basis.m10, basis.m11, basis.m12);
        var c2 = new Vector3f(basis.m20, basis.m21, basis.m22);
        if (c0.lengthSquared() > 1e-12f) c0.normalize(); else c0.set(1, 0, 0);
        if (c1.lengthSquared() > 1e-12f) c1.normalize(); else c1.set(0, 1, 0);
        if (c2.lengthSquared() > 1e-12f) c2.normalize(); else c2.set(0, 0, 1);
        // a mirrored frame is no rotation: flip an axis back, the axes still line up
        if (c0.dot(new Vector3f(c1).cross(c2)) < 0f) c0.negate();
        basis.set(c0.x, c0.y, c0.z, c1.x, c1.y, c1.z, c2.x, c2.y, c2.z);
        return new Quaternionf().setFromUnnormalized(basis).normalize();
    }

    /** Lightweight copy sharing the rotation matrices with an origin shifted in simulation space (sub-tick spawn). */
    public SpawnFrame withOriginOffset(float dx, float dy, float dz) {
        return new SpawnFrame(emitterToSim, simToEmitter, emitterToSimRotation, originX + dx, originY + dy, originZ + dz);
    }

    /** Pure rotation (without scale) from the emitter's spawn axes into simulation space. */
    public Quaternionf emitterToSimRotation() {
        return new Quaternionf(emitterToSimRotation);
    }

    /** The emitter's own origin in simulation space — the translation column of {@code emitterToSim}. */
    public float originX() {
        return originX;
    }

    public float originY() {
        return originY;
    }

    public float originZ() {
        return originZ;
    }

    /** Rotate a direction from the emitter's axes into simulation space (in place). */
    public Vector3f emitterDirToSim(Vector3f direction) {
        return emitterToSim.transformDirection(direction);
    }

    /** Rotate a direction from simulation space into the emitter's axes (in place). */
    public Vector3f simDirToEmitter(Vector3f direction) {
        return simToEmitter.transformDirection(direction);
    }
}
