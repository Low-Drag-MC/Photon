package com.lowdragmc.photon.client.render;

import com.mojang.renderpearl.api.GpuFormat;
import net.minecraft.client.renderer.RenderPassLayouts;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PhotonPassLayoutsTest {

    private static final GpuFormat NONE = null;

    @Test
    void theGamesOwnPassesUseItsLayouts() {
        assertSame(RenderPassLayouts.COLOR_ONLY, PhotonPassLayouts.of(GpuFormat.RGBA8_UNORM, NONE));
        assertSame(RenderPassLayouts.COLOR_DEPTH, PhotonPassLayouts.of(GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT));
    }

    @Test
    void oneLayoutPerPairOfFormats() {
        assertSame(PhotonPassLayouts.SCENE, PhotonPassLayouts.of(PhotonPipelines.HDR_FORMAT, GpuFormat.D32_FLOAT));
        assertEquals(List.of(PhotonPipelines.HDR_FORMAT, GpuFormat.D32_FLOAT),
                PhotonPassLayouts.SCENE.attachmentFormats());
        assertEquals(List.of(GpuFormat.D32_FLOAT), PhotonPassLayouts.of(NONE, GpuFormat.D32_FLOAT).attachmentFormats());
    }

    @Test
    void aPassNeedsAnAttachment() {
        assertThrows(IllegalArgumentException.class, () -> PhotonPassLayouts.of(NONE, NONE));
    }
}
