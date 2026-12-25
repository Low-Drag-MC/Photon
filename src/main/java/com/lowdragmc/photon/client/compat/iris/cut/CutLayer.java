package com.lowdragmc.photon.client.compat.iris.cut;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import net.minecraft.util.Mth;

/** Draws the layers handed to {@link PackScene} over the pack's scene. */
public final class CutLayer {
    /** Of the small pictures of the layers that the {@link #glow} is told by. */
    public static final int GLOW_WIDTH = 16, GLOW_HEIGHT = 9;

    /**
     * A pack aims at a mean brightness. A layer that reaches it alone, and is made brighter whenever the exposure
     * falls, makes the exposure fall for good; with less light, however much it covers, both come to rest.
     */
    static final float SOME_GLOW = 0.04f;
    private static final float MUCH_GLOW = 0.1f;

    private CutLayer() {
    }

    public static void draw(PackScene.Layer layer, PackScene.Canvas scene) {
        var shader = PhotonShaders.getCutLayerShader();
        if (shader == null) return;
        shader.setSampler("Scene", scene.copy());
        shader.setSampler("Layer", layer.colorTexture());
        shader.safeGetUniform("SeenThrough").set(layer.alpha() == PackScene.LayerAlpha.SEEN_THROUGH ? 1 : 0);
        scene.draw(shader);
    }

    /** A small picture of the layer, the {@code index}th from the bottom of the report. */
    public static void drawSmall(PackScene.Layer layer, HDRTarget report, int index) {
        PicturePlacement.overview(layer.colorTexture(), report, index * GLOW_HEIGHT, GLOW_WIDTH, GLOW_HEIGHT, true);
    }

    /** From the read back report: the mean light of these layers. */
    public static float glow(float[] pixels) {
        double glow = 0;
        for (int i = 0; i < pixels.length; i += 4) glow += Math.pow(ToneCurve.luma(pixels, i), 2.2);
        return (float) glow / (GLOW_WIDTH * GLOW_HEIGHT);
    }

    /** How much of the pack's exposure layers of this {@link #glow} leave to the scene, 1 for all of it. */
    public static float exposureLeft(float glow) {
        return 1 - Mth.clamp((glow - SOME_GLOW) / (MUCH_GLOW - SOME_GLOW), 0, 1);
    }
}
