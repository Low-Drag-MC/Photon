package com.lowdragmc.photon.client.gameobject.emitter.data.shape;

public final class ShapeSampleContext {
    public int uvChannel;
    public boolean hasUv;
    public float u;
    public float v;
    public boolean wrapUv;
    public boolean hasVertexColor;
    public float colorR = 1f;
    public float colorG = 1f;
    public float colorB = 1f;
    public float colorA = 1f;

    public void setUv(float u, float v, boolean wrap) {
        this.hasUv = true;
        this.u = u;
        this.v = v;
        this.wrapUv = wrap;
    }

    public void setVertexColor(float r, float g, float b, float a) {
        this.hasVertexColor = true;
        this.colorR = r;
        this.colorG = g;
        this.colorB = b;
        this.colorA = a;
    }
}
