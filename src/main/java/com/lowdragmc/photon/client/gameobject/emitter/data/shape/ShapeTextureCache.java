package com.lowdragmc.photon.client.gameobject.emitter.data.shape;

import com.lowdragmc.photon.Photon;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Optional;

public final class ShapeTextureCache {
    private static final int MAX_ENTRIES = 32;
    private static final int MAX_PIXELS = 8 * 1024 * 1024;
    private static final LinkedHashMap<ResourceLocation, Optional<ImageData>> CACHE =
            new LinkedHashMap<>(16, 0.75f, true);
    private static long cachedPixels = 0;

    private ShapeTextureCache() {
    }

    public static final class ImageData {
        public final int width;
        public final int height;
        private final int[] argb;

        public ImageData(int width, int height, int[] argb) {
            if (width <= 0 || height <= 0 || (long) width * height > argb.length) {
                throw new IllegalArgumentException("Invalid image dimensions: " + width + "x" + height);
            }
            this.width = width;
            this.height = height;
            this.argb = argb;
        }

        public int pixelCount() {
            return argb.length;
        }

        public int sample(float u, float v, boolean bilinear, boolean wrap) {
            if (!Float.isFinite(u) || !Float.isFinite(v)) {
                return 0;
            }
            float su = wrap ? wrap01(u) : Mth.clamp(u, 0f, 1f);
            float sv = wrap ? wrap01(v) : Mth.clamp(v, 0f, 1f);
            float fx = su * width;
            float fy = sv * height;
            if (!bilinear) {
                int ix = wrap ? floorMod(Mth.floor(fx), width) : Mth.clamp(Mth.floor(fx), 0, width - 1);
                int iy = wrap ? floorMod(Mth.floor(fy), height) : Mth.clamp(Mth.floor(fy), 0, height - 1);
                return argb[iy * width + ix];
            }
            float px = fx - 0.5f;
            float py = fy - 0.5f;
            int x0 = Mth.floor(px);
            int y0 = Mth.floor(py);
            float tx = px - x0;
            float ty = py - y0;
            int ix0 = wrap ? floorMod(x0, width) : Mth.clamp(x0, 0, width - 1);
            int ix1 = wrap ? floorMod(x0 + 1, width) : Mth.clamp(x0 + 1, 0, width - 1);
            int iy0 = wrap ? floorMod(y0, height) : Mth.clamp(y0, 0, height - 1);
            int iy1 = wrap ? floorMod(y0 + 1, height) : Mth.clamp(y0 + 1, 0, height - 1);
            int c00 = argb[iy0 * width + ix0];
            int c10 = argb[iy0 * width + ix1];
            int c01 = argb[iy1 * width + ix0];
            int c11 = argb[iy1 * width + ix1];
            return bilerpArgb(c00, c10, c01, c11, tx, ty);
        }

        private static float wrap01(float x) {
            float f = x - Mth.floor(x);
            return f < 0f ? f + 1f : f;
        }

        private static int floorMod(int a, int n) {
            int m = a % n;
            return m < 0 ? m + n : m;
        }

        private static int bilerpArgb(int c00, int c10, int c01, int c11, float tx, float ty) {
            float w00 = (1f - tx) * (1f - ty);
            float w10 = tx * (1f - ty);
            float w01 = (1f - tx) * ty;
            float w11 = tx * ty;
            int a = Math.clamp(Math.round(((c00 >>> 24) & 0xFF) * w00 + ((c10 >>> 24) & 0xFF) * w10
                    + ((c01 >>> 24) & 0xFF) * w01 + ((c11 >>> 24) & 0xFF) * w11), 0, 255);
            int r = Math.clamp(Math.round(((c00 >>> 16) & 0xFF) * w00 + ((c10 >>> 16) & 0xFF) * w10
                    + ((c01 >>> 16) & 0xFF) * w01 + ((c11 >>> 16) & 0xFF) * w11), 0, 255);
            int g = Math.clamp(Math.round(((c00 >>> 8) & 0xFF) * w00 + ((c10 >>> 8) & 0xFF) * w10
                    + ((c01 >>> 8) & 0xFF) * w01 + ((c11 >>> 8) & 0xFF) * w11), 0, 255);
            int b = Math.clamp(Math.round((c00 & 0xFF) * w00 + (c10 & 0xFF) * w10
                    + (c01 & 0xFF) * w01 + (c11 & 0xFF) * w11), 0, 255);
            return (a << 24) | (r << 16) | (g << 8) | b;
        }
    }

    @Nullable
    public static synchronized ImageData get(@Nullable ResourceLocation location) {
        if (location == null) return null;
        var cached = CACHE.get(location);
        if (cached != null) return cached.orElse(null);
        var mc = Minecraft.getInstance();
        if (mc == null || mc.getResourceManager() == null) return null;
        var decoded = decode(mc, location);
        putInternal(location, decoded);
        return decoded;
    }

    public static synchronized void putSynthetic(ResourceLocation location, ImageData data) {
        putInternal(location, data);
    }

    public static synchronized void clear() {
        CACHE.clear();
        cachedPixels = 0;
    }

    private static void putInternal(ResourceLocation location, @Nullable ImageData data) {
        var existing = CACHE.remove(location);
        if (existing != null && existing.isPresent()) {
            cachedPixels -= existing.get().pixelCount();
        }
        long pixels = data == null ? 0 : data.pixelCount();
        while (!CACHE.isEmpty() && (CACHE.size() >= MAX_ENTRIES || cachedPixels + pixels > MAX_PIXELS)) {
            var oldest = CACHE.pollFirstEntry();
            if (oldest != null && oldest.getValue().isPresent()) {
                cachedPixels -= oldest.getValue().get().pixelCount();
            }
        }
        CACHE.put(location, Optional.ofNullable(data));
        cachedPixels += pixels;
    }

    @Nullable
    private static ImageData decode(Minecraft mc, ResourceLocation location) {
        var res = mc.getResourceManager().getResource(location);
        if (res.isEmpty()) return null;
        try (var stream = res.get().open(); var img = NativeImage.read(stream)) {
            int w = img.getWidth();
            int h = img.getHeight();
            if ((long) w * h > MAX_PIXELS) {
                Photon.LOGGER.warn("Shape texture {} ({}x{}) exceeds CPU cache pixel limit", location, w, h);
                return null;
            }
            int[] raw = img.getPixelsRGBA();
            int[] argb = new int[raw.length];
            for (int i = 0; i < raw.length; i++) {
                int abgr = raw[i];
                argb[i] = (abgr & 0xFF00FF00) | ((abgr & 0xFF) << 16) | ((abgr >>> 16) & 0xFF);
            }
            return new ImageData(w, h, argb);
        } catch (IOException | RuntimeException e) {
            Photon.LOGGER.warn("Failed to decode shape texture {}", location, e);
            return null;
        }
    }
}
