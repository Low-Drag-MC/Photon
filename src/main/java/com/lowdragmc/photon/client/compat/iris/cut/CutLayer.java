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

    /** @param over how much of the layer goes over the finished frame as well, less than 1 */
    public static void draw(PackScene.Layer layer, PackScene.Canvas scene, float over) {
        var shader = PhotonShaders.getCutLayerShader();
        if (shader == null) return;
        shader.setSampler("Scene", scene.copy());
        shader.setSampler("Layer", layer.colorTexture());
        shader.safeGetUniform("SeenThrough").set(layer.alpha() == PackScene.LayerAlpha.SEEN_THROUGH ? 1 : 0);
        shader.safeGetUniform("Over").set(over);
        scene.draw(shader);
    }

    /**
     * How much of a pixel of a layer goes into the picture when {@code over} of it is laid over the frame later: of both
     * together the scene keeps {@code 1 - covers}, and the layer shows once.
     */
    static float inside(float covers, float over) {
        return (1 - over) / (1 - over * covers);
    }

    /** A small picture of the layer, the {@code index}th from the bottom of the report. */
    public static void drawSmall(PackScene.Layer layer, HDRTarget report, int index) {
        PicturePlacement.drawLayer(layer, report, index * GLOW_HEIGHT, GLOW_WIDTH, GLOW_HEIGHT);
    }

    /** From the read back report: how much of the picture these layers cover together, 1 for all of it. */
    public static float covered(float[] pixels) {
        int cells = GLOW_WIDTH * GLOW_HEIGHT;
        double left = 0;
        for (int cell = 0; cell < cells; cell++) {
            double seen = 1;
            for (int i = cell * 4 + 3; i < pixels.length; i += cells * 4) seen *= 1 - Mth.clamp(pixels[i], 0, 1);
            left += seen;
        }
        return (float) (1 - left / cells);
    }

    /** From the read back report: the mean light of these layers in the picture, {@code over} of which is not in there. */
    public static float glow(float[] pixels, float over) {
        double glow = 0;
        for (int i = 0; i < pixels.length; i += 4) {
            float covers = Mth.clamp(pixels[i + 3], 0, 1);
            glow += Math.pow(ToneCurve.luma(pixels, i) * inside(covers, over), 2.2);
        }
        return (float) glow / (GLOW_WIDTH * GLOW_HEIGHT);
    }

    /** How much of the pack's exposure layers of this {@link #glow} leave to the scene, 1 for all of it. */
    public static float exposureLeft(float glow) {
        return 1 - Mth.clamp((glow - SOME_GLOW) / (MUCH_GLOW - SOME_GLOW), 0, 1);
    }
}
