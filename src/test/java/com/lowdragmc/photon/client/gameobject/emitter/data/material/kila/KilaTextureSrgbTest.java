package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class KilaTextureSrgbTest {
    @Test
    void offByDefault() {
        var texture = new KilaTexture();
        assertFalse(texture.srgb);
        assertEquals(0, texture.flags() & KilaTexture.FLAG_SRGB);
    }

    @Test
    void aTextureSlotSetsTheFlag() {
        var texture = new KilaTexture();
        texture.srgb = true;
        assertEquals(KilaTexture.FLAG_SRGB, texture.flags() & KilaTexture.FLAG_SRGB);
    }

    @Test
    void aProceduralNoiseHasNoTextureToDecode() {
        var texture = new KilaTexture().noise(KilaTexture.Noise.GRADIENT, 4);
        texture.srgb = true;
        assertEquals(0, texture.flags() & KilaTexture.FLAG_SRGB);
    }

    @Test
    void theFlagLeavesTheProgramAlone() {
        var texture = new KilaTexture();
        int before = texture.structureHash();
        texture.srgb = true;
        assertEquals(before, texture.structureHash());
    }

    @Test
    void theFlagSitsAboveTheUvFlags() {
        int uv = KilaTexture.FLAG_POLAR | KilaTexture.FLAG_SCREEN | KilaTexture.FLAG_CLIP_U | KilaTexture.FLAG_CLIP_V
                | KilaTexture.FLAG_WORLD_XZ | KilaTexture.FLAG_WORLD_XY | KilaTexture.FLAG_WORLD_ZY;
        assertEquals(0, uv & KilaTexture.FLAG_SRGB);
    }
}
