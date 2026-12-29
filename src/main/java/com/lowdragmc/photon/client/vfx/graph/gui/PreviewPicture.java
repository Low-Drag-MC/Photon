package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import lombok.Getter;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;

/**
 * A small picture of the effect for the lists it is in. It is taken again and again while the effect plays; what counts
 * is one from when there was much of it, or the one someone chose.
 */
public final class PreviewPicture {
    public static final int SIZE = 96;
    private static final int BETWEEN = 4, MOST = 24;
    /** What share of the most particles is much, and where of the time there are so many the picture is from. */
    private static final float MUCH = 0.8f, WHERE = 0.35f;

    private record Taken(int particles, int[] pixels) {
    }

    /** One time from its start to its end. */
    private final List<Taken> run = new ArrayList<>();
    @Nullable
    private Taken best;
    @Nullable
    private byte[] png;
    /** Whether it stays as it is. */
    @Getter
    private boolean kept;
    private int runs, since, between = BETWEEN, particles;
    private boolean wanted;

    void load(@Nullable byte[] png, boolean kept) {
        this.png = png;
        this.kept = kept;
        best = null;
        forget();
    }

    private void forget() {
        run.clear();
        runs++;
        since = 0;
        between = BETWEEN;
        wanted = false;
    }

    void startsOver() {
        if (kept) return;
        choose();
        forget();
    }

    public void keep(boolean kept) {
        this.kept = kept;
        forget();
        wanted = kept;
    }

    void tick(int particles) {
        this.particles = particles;
        if (kept || particles == 0 || ++since < between) return;
        since = 0;
        wanted = true;
    }

    /** A PNG, null as long as there is none. */
    @Nullable
    public byte[] getPng() {
        if (best == null || !kept && !run.isEmpty()) choose();
        if (best != null) {
            png = png(best.pixels);
        }
        return png;
    }

    private void choose() {
        int most = run.stream().mapToInt(Taken::particles).max().orElse(0);
        // at its beginning there may be little of it yet, and it is known how much there is in the end
        if (most == 0 || best != null && run.size() < MOST / 2 && most < best.particles * MUCH) return;
        var good = run.stream().filter(taken -> taken.particles >= most * MUCH).toList();
        best = good.get((int) (good.size() * WHERE));
    }

    /** The effect was drawn where the viewport is, and nothing over it yet. */
    void drawn() {
        var device = GpuDevice.get();
        if (!wanted || device == null) return;
        wanted = false;
        var view = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, view);
        int side = Math.min(view[2], view[3]), number = runs, seen = particles;
        if (side < SIZE / 2) return;
        device.readPixels(view[0] + (view[2] - side) / 2, view[1] + (view[3] - side) / 2, side, side, pixels -> {
            var copy = new int[side * side];
            pixels.asIntBuffer().get(copy);
            CompletableFuture.supplyAsync(() -> smaller(copy, side), Util.backgroundExecutor())
                    .thenAcceptAsync(small -> take(number, new Taken(seen, small)), Minecraft.getInstance());
        });
    }

    private void take(int number, Taken taken) {
        if (number != runs) return;
        if (kept) {
            best = taken;
            return;
        }
        run.add(taken);
        if (run.size() < MOST) return;
        for (int i = run.size() - 1; i >= 0; i -= 2) run.remove(i);
        between *= 2;
    }

    /** @param pixels rows from the bottom up */
    private static int[] smaller(int[] pixels, int side) {
        var small = new int[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) {
            int top = y * side / SIZE, bottom = Math.max(top + 1, (y + 1) * side / SIZE);
            for (int x = 0; x < SIZE; x++) {
                int left = x * side / SIZE, right = Math.max(left + 1, (x + 1) * side / SIZE);
                int r = 0, g = 0, b = 0, n = (bottom - top) * (right - left);
                for (int v = top; v < bottom; v++) {
                    for (int u = left; u < right; u++) {
                        int pixel = pixels[(side - 1 - v) * side + u];
                        r += pixel & 0xFF;
                        g += pixel >> 8 & 0xFF;
                        b += pixel >> 16 & 0xFF;
                    }
                }
                small[y * SIZE + x] = 0xFF000000 | b / n << 16 | g / n << 8 | r / n;
            }
        }
        return small;
    }

    @Nullable
    private static byte[] png(int[] pixels) {
        try (var image = new NativeImage(SIZE, SIZE, false)) {
            for (int i = 0; i < pixels.length; i++) image.setPixelRGBA(i % SIZE, i / SIZE, pixels[i]);
            return image.asByteArray();
        } catch (IOException e) {
            Photon.LOGGER.error("No picture of a VFX graph", e);
            return null;
        }
    }
}
