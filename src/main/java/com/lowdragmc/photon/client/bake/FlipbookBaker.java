package com.lowdragmc.photon.client.bake;

import com.lowdragmc.lowdraglib2.client.RenderTargetScope;
import com.lowdragmc.lowdraglib2.client.scene.FBOWorldSceneRenderer;
import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.UISurface;
import com.lowdragmc.photon.client.fx.FX;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.FloatBuffer;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import lombok.Getter;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryUtil;

/**
 * Plays an effect where nobody sees it and draws it at even intervals, all pictures into one image: row by row, the
 * first at the top left. Each is drawn before black and before white, which tells how much of what is behind it is
 * covered whatever blending its materials use.
 */
public final class FlipbookBaker implements AutoCloseable {
    private static final float DEPTH = 256;
    /** Alpha below this is no more than rounding. */
    private static final float NOTHING = 0.5f / 255;

    /**
     * What a picture shows, seen without perspective.
     *
     * @param center counted from the place of the effect
     * @param yaw    as of the player who looks at it
     * @param size   how many blocks fit across
     */
    public record View(Vector3f center, float yaw, float pitch, float size) {
        public Vector3f direction() {
            // looking straight down leaves open which way is up
            float yaw = this.yaw * Mth.DEG_TO_RAD, pitch = Mth.clamp(this.pitch, -89.9f, 89.9f) * Mth.DEG_TO_RAD;
            return new Vector3f(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch)).normalize();
        }

        public Vector3f right() {
            return direction().cross(0, 1, 0).normalize();
        }

        public Vector3f up() {
            return right().cross(direction());
        }

        /** @param part of a picture, from its top left: the least and the largest x, then y */
        public View cut(float[] part, float margin) {
            float wide = part[1] - part[0], high = part[3] - part[2];
            var middle = new Vector3f(center).add(right().mul(((part[0] + part[1]) / 2 - 0.5f) * size))
                    .add(up().mul((0.5f - (part[2] + part[3]) / 2) * size));
            return new View(middle, yaw, pitch, Math.max(wide, high) * size * (1 + margin));
        }
    }

    /**
     * @param resolution of one picture
     * @param start      in ticks
     * @param length     from the first picture to where one after the last would be, so that a loop closes
     */
    public record Sheet(int columns, int rows, int resolution, float start, float length) {
        public int count() {
            return columns * rows;
        }

        public float time(int picture) {
            return start + length * picture / count();
        }
    }

    private record Surface(RenderTarget target) implements UISurface {
        @Override
        public double guiScale() {
            return 1;
        }

        @Override
        public int screenWidth() {
            return target.width;
        }

        @Override
        public int screenHeight() {
            return target.height;
        }

        @Override
        public long windowHandle() {
            return Minecraft.getInstance().getWindow().getWindow();
        }
    }

    private final Sheet sheet;
    private final Rehearsal stage;
    private final HDRTarget target;
    private final FBOWorldSceneRenderer renderer;
    private final FloatBuffer pixels;
    @Getter
    private final NativeImage image;
    /** How many pictures there are already. */
    @Getter
    private int done;
    /** What moves where between them, when that is wanted. */
    @Nullable @Getter
    private final MotionVectors motion;
    @Nullable
    private CompletableFuture<Void> solving;
    private boolean closed;

    public FlipbookBaker(FX fx, long seed, @Nullable Level around, View view, Sheet sheet) {
        this(fx, seed, around, view, sheet, false);
    }

    /**
     * @param around     has the blocks it can bump into, which are not drawn: see {@link Rehearsal}
     * @param withMotion whether {@link #getMotion} is wanted
     */
    public FlipbookBaker(FX fx, long seed, @Nullable Level around, View view, Sheet sheet, boolean withMotion) {
        this.sheet = sheet;
        motion = withMotion ? new MotionVectors(sheet.columns, sheet.rows, sheet.resolution) : null;
        stage = new Rehearsal(fx, seed, around);
        int size = sheet.resolution;
        image = new NativeImage(sheet.columns * size, sheet.rows * size, true);
        pixels = MemoryUtil.memAllocFloat(size * size * 4);
        try (var ignored = RenderTargetScope.capture()) {
            target = new HDRTarget(size, size);
            renderer = new FBOWorldSceneRenderer(stage.world(), target);
            renderer.setFBOSize(size, size);
        }
        renderer.setParticleManager(stage);
        // without a block there is no pass for what is opaque
        renderer.addRenderedBlocks(List.of(), null);
        var center = new Vector3f(Rehearsal.PLACE).add(view.center);
        renderer.setCameraLookAt(new Vector3f(center).sub(view.direction().mul(view.size)), center, new Vector3f(0, 1, 0));
        renderer.useOrtho(true).setCameraOrtho(view.size / 2, view.size / 2, DEPTH);
    }

    /** Whether all pictures are there; their motion can still be on its way. */
    public boolean isDrawn() {
        return done == sheet.count();
    }

    public boolean isDone() {
        if (!isDrawn() || motion == null) return isDrawn();
        if (solving == null) solving = CompletableFuture.runAsync(motion::solve, Util.backgroundExecutor());
        if (!solving.isDone()) return false;
        solving.join();
        return true;
    }

    /** Draws the next picture. */
    public void advance() {
        if (isDrawn()) return;
        float time = sheet.time(done);
        int ticks = Mth.floor(time);
        stage.play(ticks - (int) stage.getTime());
        stage.setPartialTick(time - ticks);
        var before = new float[2][];
        for (int i = 0; i < 2; i++) before[i] = shoot(i);
        put(before[0], before[1]);
        done++;
    }

    private float[] shoot(float background) {
        renderer.setClearColor(background, background, background, 1);
        boolean scissored = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        try (var ignored = RenderTargetScope.capture(); var surface = UISurface.push(new Surface(target))) {
            renderer.drawScene(0, 0, sheet.resolution, sheet.resolution, -1, -1);
        } finally {
            // the renderer turns it on without telling Minecraft, which believes to know how it is
            if (scissored) {
                GlStateManager._enableScissorTest();
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
            } else {
                GlStateManager._disableScissorTest();
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
            }
        }
        RenderSystem.bindTexture(target.getColorTextureId());
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_FLOAT, pixels);
        var colors = new float[pixels.capacity()];
        pixels.get(0, colors);
        return colors;
    }

    /** What glows without covering anything counts as covering by its brightness: added or blended, it comes out right. */
    private void put(float[] black, float[] white) {
        int size = sheet.resolution;
        var colors = new float[size * size * 3];
        var alphas = new float[size * size];
        for (int i = 0; i < size * size; i++) {
            float covered = 1, brightest = 0;
            for (int c = 0; c < 3; c++) {
                float on = finite(black[i * 4 + c]);
                covered -= (finite(white[i * 4 + c]) - on) / 3;
                brightest = Math.max(brightest, on);
            }
            float alpha = Math.min(Math.max(covered, brightest), 1);
            if (alpha < NOTHING) continue;
            alphas[i] = alpha;
            for (int c = 0; c < 3; c++) colors[i * 3 + c] = Math.min(finite(black[i * 4 + c]) / alpha, 1);
        }
        if (motion != null) motion.add(colors, alphas, size);
        spread(colors, alphas, size);
        int left = done % sheet.columns * size, top = done / sheet.columns * size;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int from = (size - 1 - y) * size + x;
                image.setPixelRGBA(left + x, top + y, Math.round(alphas[from] * 255) << 24 | Math.round(colors[from * 3 + 2] * 255) << 16
                        | Math.round(colors[from * 3 + 1] * 255) << 8 | Math.round(colors[from * 3] * 255));
            }
        }
    }

    private static float finite(float value) {
        return Float.isFinite(value) ? Math.max(value, 0) : 0;
    }

    /** Colours what is next to something: filtering mixes the black of empty pixels in along the edges otherwise. */
    private static void spread(float[] colors, float[] alphas, int size) {
        var coloured = new boolean[alphas.length];
        for (int i = 0; i < alphas.length; i++) coloured[i] = alphas[i] > 0;
        for (int round = 0; round < 4; round++) {
            var before = coloured.clone();
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int at = y * size + x, count = 0;
                    if (before[at]) continue;
                    float r = 0, g = 0, b = 0;
                    for (int ny = Math.max(y - 1, 0); ny <= Math.min(y + 1, size - 1); ny++) {
                        for (int nx = Math.max(x - 1, 0); nx <= Math.min(x + 1, size - 1); nx++) {
                            int next = ny * size + nx;
                            if (!before[next]) continue;
                            r += colors[next * 3];
                            g += colors[next * 3 + 1];
                            b += colors[next * 3 + 2];
                            count++;
                        }
                    }
                    if (count == 0) continue;
                    colors[at * 3] = r / count;
                    colors[at * 3 + 1] = g / count;
                    colors[at * 3 + 2] = b / count;
                    coloured[at] = true;
                }
            }
        }
    }

    /**
     * The part of a picture anything is ever seen in, as {@link View#cut} takes it. Null when all of them are empty.
     */
    @Nullable
    public float[] content() {
        int size = sheet.resolution;
        int left = size, right = 0, top = size, bottom = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getPixelRGBA(x, y) >>> 24) < 4) continue;
                left = Math.min(left, x % size);
                right = Math.max(right, x % size + 1);
                top = Math.min(top, y % size);
                bottom = Math.max(bottom, y % size + 1);
            }
        }
        return right == 0 ? null : new float[]{(float) left / size, (float) right / size, (float) top / size, (float) bottom / size};
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        stage.close();
        renderer.releaseResource();
        image.close();
        MemoryUtil.memFree(pixels);
    }
}
