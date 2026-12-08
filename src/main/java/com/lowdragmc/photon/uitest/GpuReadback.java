package com.lowdragmc.photon.uitest;

import com.lowdragmc.photon.client.render.PhotonFullscreenPass;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;

import javax.annotation.Nullable;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Texels of a colour texture read back on either backend. A copy lands once the GPU has run the frame that recorded
 * it, so the values arrive through a callback a frame or more later: ask in one step, wait for them in a later one. A
 * texture without {@link GpuTexture#USAGE_COPY_SRC} is first drawn into one of the test's own
 * ({@link PhotonFullscreenPass#copy}), once per read, so nothing is made readable for the test's sake.
 * <p>
 * Rows count from the bottom, as Blaze3D stores a texture on both backends: row 0 of a render target is the window's
 * bottom row, and row 0 of an uploaded image is its first row.
 */
final class GpuReadback {
    private GpuReadback() {
    }

    /** Texels {@code (x, y)} of {@code texture}, in the order asked. */
    static void texels(GpuTexture texture, List<int[]> points, Consumer<List<float[]>> result) {
        var format = texture.getFormat();
        read(texture, points.size(), (source, buffer, landed) -> {
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            for (int i = 0; i < points.size(); i++) {
                var point = points.get(i);
                encoder.copyTextureToBuffer(source, buffer, (long) i * format.blockSize(), landed, 0,
                        point[0], point[1], 1, 1);
            }
            return points.size();
        }, data -> {
            var values = new ArrayList<float[]>(points.size());
            for (int i = 0; i < points.size(); i++) values.add(decode(data, i, format));
            result.accept(values);
        });
    }

    /** {@link #texels} at window pixels, {@code y} from the top. */
    static void texelsFromTop(GpuTexture texture, List<int[]> points, Consumer<List<float[]>> result) {
        var height = texture.getHeight(0);
        var flipped = new ArrayList<int[]>(points.size());
        for (var point : points) flipped.add(new int[]{point[0], height - 1 - point[1]});
        texels(texture, flipped, result);
    }

    /** The {@code width} x {@code height} texels from {@code (x, y)}, indexed {@code [row][column]}. */
    static void region(GpuTexture texture, int x, int y, int width, int height, Consumer<float[][][]> result) {
        var format = texture.getFormat();
        read(texture, width * height, (source, buffer, landed) -> {
            RenderSystem.getDevice().createCommandEncoder()
                    .copyTextureToBuffer(source, buffer, 0L, landed, 0, x, y, width, height);
            return 1;
        }, data -> {
            var values = new float[height][width][];
            for (int row = 0; row < height; row++) {
                for (int column = 0; column < width; column++) {
                    values[row][column] = decode(data, row * width + column, format);
                }
            }
            result.accept(values);
        });
    }

    private interface Copies {
        /** Records the copies into {@code buffer}, each running {@code landed} once it has; returns how many. */
        int record(GpuTexture source, GpuBuffer buffer, Runnable landed);
    }

    private static final class Pending {
        int copies;
        boolean abandoned;
    }

    private static void read(GpuTexture texture, int texels, Copies copies, Consumer<ByteBuffer> decode) {
        RenderSystem.assertOnRenderThread();
        var format = texture.getFormat();
        checkFormat(format);
        var device = RenderSystem.getDevice();
        var pending = new Pending();
        GpuTexture copy = null;
        GpuBuffer buffer = null;
        try {
            var source = texture;
            if ((texture.usage() & GpuTexture.USAGE_COPY_SRC) == 0) {
                copy = device.createTexture(() -> "Photon test readback copy",
                        GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_RENDER_ATTACHMENT, format,
                        texture.getWidth(0), texture.getHeight(0), 1, 1);
                try (var from = device.createTextureView(texture); var to = device.createTextureView(copy)) {
                    PhotonFullscreenPass.copy("Photon test readback copy", from, to, null);
                }
                source = copy;
            }
            buffer = device.createBuffer(() -> "Photon test readback",
                    GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) texels * format.blockSize());
            var ownedBuffer = buffer;
            var ownedCopy = copy;
            // the callbacks run after a later submit, never while the copies are being recorded
            pending.copies = copies.record(source, buffer, () -> {
                if (pending.abandoned || --pending.copies > 0) return;
                try (var view = ownedBuffer.map(true, false)) {
                    decode.accept(view.data().order(ByteOrder.nativeOrder()));
                } finally {
                    close(ownedBuffer, ownedCopy);
                }
            });
        } catch (RuntimeException e) {
            pending.abandoned = true;
            close(buffer, copy);
            throw e;
        }
    }

    private static void close(@Nullable GpuBuffer buffer, @Nullable GpuTexture copy) {
        if (buffer != null) buffer.close();
        if (copy != null) copy.close();
    }

    private static void checkFormat(GpuFormat format) {
        switch (format) {
            case RGBA16_FLOAT, RGBA32_FLOAT, RGBA8_UNORM -> {
            }
            default -> throw new IllegalArgumentException("no test readback of " + format);
        }
    }

    private static float[] decode(ByteBuffer data, int texel, GpuFormat format) {
        var base = texel * format.blockSize();
        var out = new float[4];
        for (int c = 0; c < 4; c++) {
            out[c] = switch (format) {
                case RGBA16_FLOAT -> Float.float16ToFloat(data.getShort(base + c * 2));
                case RGBA32_FLOAT -> data.getFloat(base + c * 4);
                default -> (data.get(base + c) & 0xFF) / 255f;
            };
        }
        return out;
    }
}
