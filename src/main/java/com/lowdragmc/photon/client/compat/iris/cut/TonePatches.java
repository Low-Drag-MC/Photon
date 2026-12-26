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
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

import java.util.stream.IntStream;

/**
 * A square of small patches with known colours, drawn into a buffer the pack is about to read, and read back in
 * the order of their numbers from where the pack drew. {@code pack_tone.glsl} has the same constants.
 */
public final class TonePatches {
    public static final int COLUMNS = 37;
    public static final int COUNT = COLUMNS * COLUMNS;
    /** Edge of the square in pixels. */
    public static final int SIZE = COLUMNS * 4;

    private static final int GREYS = 0, LEVELS = 1, VALUES = 2, PICTURE = 3, BLACKS = 4;

    private TonePatches() {
    }

    /** The greys of {@link ToneCurve}. */
    public static void drawGreys(int framebuffer, int x, int y) {
        drawGreys(framebuffer, x, y, COUNT, ToneCurve.BLACKS);
    }

    /** From the darkest to the brightest of them in {@code count} steps, over and over, the first few black instead. */
    static void drawGreys(int framebuffer, int x, int y, int count, int blacks) {
        var shader = patches(GREYS, x, y);
        if (shader == null) return;
        shader.safeGetUniform("Range").set(ToneCurve.DARKEST, ToneCurve.BRIGHTEST);
        shader.safeGetUniform("Greys").set(count);
        shader.safeGetUniform("Blacks").set(blacks);
        draw(shader, framebuffer, x, y, SIZE, SIZE, false);
    }

    /** With a few marks as bright as the brightest of {@link #drawLevels}, by which {@link #gather} knows them again. */
    public static void drawBlacks(int framebuffer, int x, int y, Vector2fc range) {
        var shader = patches(BLACKS, x, y);
        if (shader == null) return;
        shader.safeGetUniform("Range").set(range.x(), range.y());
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
        gather(texture, x, y, into, first, 1, null, null);
    }

    /**
     * @param weight how much of the old colour is replaced
     * @param blacks what {@link #drawBlacks} showed in the same square, to be taken off by the {@code scale} as light
     *               that lies over everything, and to gather nothing where it is not shown in place; null to take the
     *               colours as they are
     */
    static void gather(int texture, int x, int y, HDRTarget into, int first, float weight, @Nullable HDRTarget blacks,
                       @Nullable ToneScale scale) {
        var shader = PhotonShaders.getToneGatherShader();
        if (shader == null) return;
        shader.setSampler("Shown", texture);
        shader.setSampler("Blacks", blacks == null ? texture : blacks.getColorTextureId());
        shader.setSampler("Scale", scale == null ? texture : scale.texture());
        shader.safeGetUniform("WithoutHaze").set(blacks == null ? 0 : 1);
        shader.safeGetUniform("Corner").set((float) x, (float) y);
        shader.safeGetUniform("First").set(first);
        shader.safeGetUniform("Width").set(into.width);
        shader.safeGetUniform("Weight").set(weight);
        draw(shader, into.frameBufferId, 0, 0, into.width, into.height, weight < 1);
    }

    /**
     * The middle one of the differences between two gathered squares, by the channel that differs most. Only of the
     * patches that are bright in the first, at least by half as much as {@link #brightness} says: anything looks like
     * black, which half of a picture may be.
     */
    public static float difference(float[] pixels, int first, int second) {
        float least = brightness(pixels, first) / 2;
        double[] differences = IntStream.range(0, COUNT).filter(i -> brightest(pixels, first + i) >= least).mapToDouble(i -> {
            float most = 0;
            for (int c = 0; c < 3; c++) {
                most = Math.max(most, Math.abs(shown(pixels, first + i, c) - shown(pixels, second + i, c)));
            }
            return most;
        }).sorted().toArray();
        return (float) differences[differences.length / 2];
    }

    /** Of the bright ones among the patches, by the channel that is brightest. Fewer than a tenth may be a glint. */
    public static float brightness(float[] pixels, int first) {
        return (float) IntStream.range(first, first + COUNT).mapToDouble(patch -> brightest(pixels, patch)).sorted()
                .toArray()[COUNT * 9 / 10];
    }

    private static float brightest(float[] pixels, int patch) {
        return Math.max(shown(pixels, patch, 0), Math.max(shown(pixels, patch, 1), shown(pixels, patch, 2)));
    }

    private static float shown(float[] pixels, int patch, int channel) {
        float value = pixels[patch * 4 + channel];
        return value > 0 ? Math.min(value, 1) : 0; // NaN is none
    }

    private static @Nullable ShaderInstance patches(int mode, int x, int y) {
        var shader = PhotonShaders.getTonePatchesShader();
        if (shader == null) return null;
        shader.safeGetUniform("Mode").set(mode);
        shader.safeGetUniform("Corner").set((float) x, (float) y);
        // the last one may be gone by now
        shader.setSampler("Values", 0);
        return shader;
    }

    /** @param pixels RGBA, rows from the bottom up, as many as the target has */
    static void fill(HDRTarget target, float[] pixels) {
        GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._bindTexture(target.getColorTextureId());
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, target.width, target.height, GL11.GL_RGBA, GL11.GL_FLOAT, pixels);
    }

    /** Fills a rectangle of {@code framebuffer}, colour only: a pack may keep something of its own in the alpha. */
    public static void draw(ShaderInstance shader, int framebuffer, int x, int y, int width, int height, boolean blend) {
        draw(shader, framebuffer, x, y, width, height, blend, false);
    }

    static void draw(ShaderInstance shader, int framebuffer, int x, int y, int width, int height, boolean blend, boolean alpha) {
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
        RenderSystem.colorMask(true, true, true, alpha);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        SceneBlit.drawFullscreenQuad();
        shader.clear();
        RenderSystem.colorMask(true, true, true, true);
    }
}
