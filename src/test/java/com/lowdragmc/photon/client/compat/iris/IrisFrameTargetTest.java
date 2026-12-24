package com.lowdragmc.photon.client.compat.iris;

import com.mojang.renderpearl.api.GpuFormat;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which particle targets of a shader pack hold colour that FX can be composited into. */
class IrisFrameTargetTest {

    @Test
    void onlyFloatFormatsAreFloat() {
        assertTrue(IrisFrameTarget.isFloat(GpuFormat.RG11B10_FLOAT));
        assertTrue(IrisFrameTarget.isFloat(GpuFormat.RGBA16_FLOAT));
        assertFalse(IrisFrameTarget.isFloat(GpuFormat.RGBA8_UNORM));
        assertFalse(IrisFrameTarget.isFloat(GpuFormat.RGBA16_UNORM));
        assertFalse(IrisFrameTarget.isFloat(GpuFormat.RGBA32_UINT));
    }

    @Test
    void theSceneColourTakesFxHoweverManyTargetsAreWrittenBesideIt() {
        assertNull(IrisFrameTarget.whyNotAColourTarget(GpuFormat.RG11B10_FLOAT, true, true, 1));
        assertNull(IrisFrameTarget.whyNotAColourTarget(GpuFormat.RG11B10_FLOAT, true, true, 3));
    }

    @Test
    void aTranslucentLayerOfItsOwnTakesFx() {
        assertNull(IrisFrameTarget.whyNotAColourTarget(GpuFormat.RGBA16_FLOAT, false, true, 1));
    }

    @Test
    void packedDataDoesNot() {
        assertNotNull(IrisFrameTarget.whyNotAColourTarget(GpuFormat.RGBA8_UNORM, true, true, 1));
        assertNotNull(IrisFrameTarget.whyNotAColourTarget(GpuFormat.RGBA16_FLOAT, true, false, 1));
        assertNotNull(IrisFrameTarget.whyNotAColourTarget(GpuFormat.RGBA16_FLOAT, false, true, 3));
    }
}
