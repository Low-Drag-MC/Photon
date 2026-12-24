package com.lowdragmc.photon.client.compat.iris.cut;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.postfx.runtime.SceneBlit;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2fc;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.Arrays;
import java.util.function.IntToDoubleFunction;

/**
 * A square of small patches with known colours, drawn into a buffer the pack is about to read, and read back in
 * the order of their numbers from where the pack drew. {@code pack_tone.glsl} has the same constants.
 */
public final class TonePatches {
    public static final int COLUMNS = 37;
    public static final int COUNT = COLUMNS * COLUMNS;
    /** Edge of the square in pixels. */
    public static final int SIZE = COLUMNS * 4;

    private static final int GREYS = 0, LEVELS = 1, VALUES = 2, PICTURE = 3;

    private TonePatches() {
    }

    /** The greys of {@link ToneCurve}. */
    public static void drawGreys(int framebuffer, int x, int y) {
        drawGreys(framebuffer, x, y, ToneCurve.BLACKS);
    }

    public static void drawBlacks(int framebuffer, int x, int y) {
        drawGreys(framebuffer, x, y, COUNT);
    }

    private static void drawGreys(int framebuffer, int x, int y, int blacks) {
        var shader = patches(GREYS, x, y);
        if (shader == null) return;
        shader.safeGetUniform("Range").set(ToneCurve.DARKEST, ToneCurve.BRIGHTEST);
        shader.safeGetUniform("Blacks").set(blacks);
        draw(shader, framebuffer, x, y, SIZE, SIZE, false);
    }

    /** The colours a {@link ToneTable} of this range is measured at, {@link #COUNT} from number {@code first} on. */
    public static void drawLevels(int framebuffer, int x, int y, int first, Vector2fc range) {
        var shader = patches(LEVELS, x, y);
        if (shader == null) return;
        shader.safeGetUniform("First").set(first);
        shader.safeGetUniform("Range").set(range.x(), range.y());
        draw(shader, framebuffer, x, y, SIZE, SIZE, false);
    }

    /** What an earlier {@link #gather} put into {@code values}. */
    public static void drawValues(int framebuffer, int x, int y, HDRTarget values, int first) {
        var shader = patches(VALUES, x, y);
        if (shader == null) return;
        shader.setSampler("Values", values.getColorTextureId());
        shader.safeGetUniform("First").set(first);
        draw(shader, framebuffer, x, y, SIZE, SIZE, false);
    }

    /**
     * No patches but a piece of a picture as large as they are.
     *
     * @param pictureX pixel of the picture that comes to lie at {@code x}
     * @param share    how much of {@code texture} the picture takes up, from the lower left
     */
    public static void drawPicture(int framebuffer, int x, int y, int texture, int pictureX, int pictureY, float share,
                                   float factor) {
        var shader = patches(PICTURE, x, y);
        if (shader == null) return;
        shader.setSampler("Values", texture);
        shader.safeGetUniform("Picture").set((float) pictureX, (float) pictureY, share, factor);
        draw(shader, framebuffer, x, y, SIZE, SIZE, false);
    }

    /** A target for the {@link #COUNT} colours of one square. */
    public static HDRTarget createSquare() {
        return new HDRTarget(COLUMNS, COLUMNS, GL11.GL_NEAREST, false);
    }

    /** Patch 0 goes to pixel {@code first} of {@code into}, counted along its rows. */
    public static void gather(int texture, int x, int y, HDRTarget into, int first) {
        gather(texture, x, y, into, first, 1, null);
    }

    /**
     * @param weight how much of the old colour is replaced
     * @param blacks what {@link #drawBlacks} showed in the same square, to be taken off as light that lies over
     *               everything; null to take the colours as they are
     */
    static void gather(int texture, int x, int y, HDRTarget into, int first, float weight, @Nullable HDRTarget blacks) {
        var shader = PhotonShaders.getToneGatherShader();
        if (shader == null) return;
        shader.setSampler("Shown", texture);
        shader.setSampler("Blacks", blacks == null ? texture : blacks.getColorTextureId());
        shader.safeGetUniform("WithoutHaze").set(blacks == null ? 0 : 1);
        shader.safeGetUniform("Corner").set((float) x, (float) y);
        shader.safeGetUniform("First").set(first);
        shader.safeGetUniform("Width").set(into.width);
        shader.safeGetUniform("Weight").set(weight);
        draw(shader, into.frameBufferId, 0, 0, into.width, into.height, weight < 1);
    }

    /** The middle one of the differences between two gathered squares, by the channel that differs most. */
    public static float medianDifference(float[] pixels, int first, int second) {
        return median(i -> {
            float most = 0;
            for (int c = 0; c < 3; c++) {
                most = Math.max(most, Math.abs(shown(pixels, first + i, c) - shown(pixels, second + i, c)));
            }
            return most;
        });
    }

    public static float medianBrightness(float[] pixels, int first) {
        return median(i -> Math.max(shown(pixels, first + i, 0), Math.max(shown(pixels, first + i, 1), shown(pixels, first + i, 2))));
    }

    private static float shown(float[] pixels, int patch, int channel) {
        return Math.min(pixels[patch * 4 + channel], 1);
    }

    private static float median(IntToDoubleFunction value) {
        double[] values = new double[COUNT];
        for (int i = 0; i < COUNT; i++) values[i] = value.applyAsDouble(i);
        Arrays.sort(values);
        return (float) values[COUNT / 2];
    }

    private static @Nullable ShaderInstance patches(int mode, int x, int y) {
        var shader = PhotonShaders.getTonePatchesShader();
        if (shader == null) return null;
        shader.safeGetUniform("Mode").set(mode);
        shader.safeGetUniform("Corner").set((float) x, (float) y);
        return shader;
    }

    /** Fills a rectangle of {@code framebuffer}, colour only: a pack may keep something of its own in the alpha. */
    static void draw(ShaderInstance shader, int framebuffer, int x, int y, int width, int height, boolean blend) {
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        RenderSystem.viewport(x, y, width, height);
        shader.apply();
        // after apply, which sets the blend mode of its json
        if (blend) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
        } else {
            RenderSystem.disableBlend();
        }
        RenderSystem.colorMask(true, true, true, false);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        SceneBlit.drawFullscreenQuad();
        shader.clear();
        RenderSystem.colorMask(true, true, true, true);
    }
}
