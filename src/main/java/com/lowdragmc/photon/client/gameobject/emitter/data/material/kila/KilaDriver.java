package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;

/**
 * A number a material can take from each particle: {@code value + scale * source}, resolved per vertex in a
 * {@link KilaParam} slot of its own.
 */
public class KilaDriver extends KilaLink {
    @Persisted
    public float value;

    public KilaDriver() {
    }

    public KilaDriver(float value) {
        this.value = value;
    }

    @Override
    public KilaDriver bind(Source source, float scale) {
        super.bind(source, scale);
        return this;
    }

    @Override
    public KilaDriver bindCustom(int stream, int channel, float scale) {
        super.bindCustom(stream, channel, scale);
        return this;
    }

    @Override
    protected boolean savesUnbound() {
        return true;
    }

    public void copyFrom(KilaDriver other) {
        value = other.value;
        super.copyFrom(other);
    }
}
