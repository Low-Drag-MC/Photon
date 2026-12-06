package com.lowdragmc.photon.client.gameobject.emitter.particle;

import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

import javax.annotation.Nullable;

/**
 * Per-particle overrides for imperative emission via {@link ParticleEmitter#emit(EmitParams, int)}.
 * Any {@code null} field falls back to the emitter's authored {@link ParticleConfig} and shape.
 *
 * <p>Units match Photon's native particle units: positions and velocities (blocks/tick) are in the
 * emitter's simulation space (except when {@link #applyShapeToPosition} is {@code true}, where
 * {@link #position} offsets the shape-sampled position in simulation space), {@link #rotation3D} is in
 * degrees, {@link #startColor} is packed ARGB, and {@link #startLifetime} is in ticks.
 */
public final class EmitParams {
    @Nullable
    public Vector3f position;
    @Nullable
    public Vector3f velocity;
    @Nullable
    public Vector3f startSize3D;
    @Nullable
    public Vector3f rotation3D;
    @Nullable
    public Integer startColor;
    /** Unclamped rgba with any HDR intensity multiplied in; wins over {@link #startColor}. */
    @Nullable
    public Vector4f startColorHDR;
    @Nullable
    public Float startLifetime;
    @Nullable
    public Long randomSeed;
    public boolean applyShapeToPosition;

    public static EmitParams create() {
        return new EmitParams();
    }

    public EmitParams position(float x, float y, float z) {
        this.position = new Vector3f(x, y, z);
        return this;
    }

    public EmitParams position(@Nullable Vector3f position) {
        this.position = position == null ? null : new Vector3f(position);
        return this;
    }

    public EmitParams velocity(float x, float y, float z) {
        this.velocity = new Vector3f(x, y, z);
        return this;
    }

    public EmitParams velocity(@Nullable Vector3f velocity) {
        this.velocity = velocity == null ? null : new Vector3f(velocity);
        return this;
    }

    public EmitParams startSize(float size) {
        this.startSize3D = new Vector3f(size, size, size);
        return this;
    }

    public EmitParams startSize3D(float x, float y, float z) {
        this.startSize3D = new Vector3f(x, y, z);
        return this;
    }

    public EmitParams startSize3D(@Nullable Vector3f size) {
        this.startSize3D = size == null ? null : new Vector3f(size);
        return this;
    }

    public EmitParams rotation(float degreesZ) {
        this.rotation3D = new Vector3f(0f, 0f, degreesZ);
        return this;
    }

    public EmitParams rotation3D(float degX, float degY, float degZ) {
        this.rotation3D = new Vector3f(degX, degY, degZ);
        return this;
    }

    public EmitParams rotation3D(@Nullable Vector3f degrees) {
        this.rotation3D = degrees == null ? null : new Vector3f(degrees);
        return this;
    }

    public EmitParams startColor(@Nullable Integer argb) {
        this.startColor = argb;
        return this;
    }

    public EmitParams startColorHDR(float r, float g, float b, float a) {
        this.startColorHDR = new Vector4f(r, g, b, a);
        return this;
    }

    public EmitParams startColorHDR(@Nullable Vector4fc rgba) {
        this.startColorHDR = rgba == null ? null : new Vector4f(rgba);
        return this;
    }

    public EmitParams startLifetime(@Nullable Float ticks) {
        if (ticks != null && (!Float.isFinite(ticks) || ticks < 0f)) {
            throw new IllegalArgumentException("startLifetime must be finite and >= 0: " + ticks);
        }
        this.startLifetime = ticks;
        return this;
    }

    /** Every particle of the emit takes this seed, as with Unity's: emitting more than one, they come out alike. */
    public EmitParams randomSeed(@Nullable Long seed) {
        this.randomSeed = seed;
        return this;
    }

    public EmitParams applyShapeToPosition(boolean apply) {
        this.applyShapeToPosition = apply;
        return this;
    }
}
