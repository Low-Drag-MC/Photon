package com.lowdragmc.photon.client.compat.iris.cut;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;

import java.util.function.Consumer;

/** Draws the layers handed to {@link PackScene} over the pack's scene. */
public final class CutLayer {
    /** Of the small pictures of the layers that {@link #glow} is told by. */
    public static final int GLOW_WIDTH = 16, GLOW_HEIGHT = 9;

    private static final float SOME_GLOW = 0.04f, MUCH_GLOW = 0.1f;

    private CutLayer() {
    }

    /**
     * @param framebuffer the scene's; {@code scene} is a copy of what is in it
     * @param width       of the picture, which lies at the lower left of both
     * @param factor      times this, a colour in the scene is what the pack's tone curve gets
     * @param tone        binds the {@link ToneTable}
     */
    public static void draw(int framebuffer, int width, int height, int scene, PackScene.Layer layer, float factor,
                            Consumer<ShaderInstance> tone) {
        var shader = PhotonShaders.getCutLayerShader();
        if (shader == null) return;
        tone.accept(shader);
        shader.setSampler("Scene", scene);
        shader.setSampler("Layer", layer.colorTexture());
        shader.safeGetUniform("Factor").set(factor);
        shader.safeGetUniform("PictureSize").set((float) width, (float) height);
        shader.safeGetUniform("SeenThrough").set(layer.alpha() == PackScene.LayerAlpha.SEEN_THROUGH ? 1 : 0);
        TonePatches.draw(shader, framebuffer, 0, 0, width, height, false);
    }

    /** A small picture of the layer, the {@code index}th from the bottom of the report. */
    public static void drawSmall(PackScene.Layer layer, HDRTarget report, int index) {
        PicturePlacement.overview(layer.colorTexture(), report, index * GLOW_HEIGHT, GLOW_WIDTH, GLOW_HEIGHT);
    }

    /** From the read back report: how much of the pack's exposure these layers leave to the scene, 1 for all of it. */
    public static float exposureLeft(float[] pixels) {
        double glow = 0;
        for (int i = 0; i < pixels.length; i += 4) glow += Math.pow(ToneCurve.luma(pixels, i), 2.2);
        glow /= GLOW_WIDTH * GLOW_HEIGHT;
        return 1 - Mth.clamp((float) (glow - SOME_GLOW) / (MUCH_GLOW - SOME_GLOW), 0, 1);
    }
}
