package com.lowdragmc.photon.client.vfx.data.volume;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.StringTokenizer;
import org.joml.Vector3f;

public final class VolumeFiles {
    private static final int MOST = 256;

    private VolumeFiles() {
    }

    public static Volume read(byte[] file) throws IOException {
        var start = new String(file, 0, Math.min(3, file.length), StandardCharsets.US_ASCII);
        return start.equals("VF_") ? readVf(file) : readFga(new String(file, StandardCharsets.US_ASCII));
    }

    /**
     * Unity's: {@code VF_F} for one number or {@code VF_V} for three, the sizes as 16 bit integers, then floats, little
     * endian. It fills a block around the middle.
     */
    private static Volume readVf(byte[] file) throws IOException {
        if (file.length < 10) throw new IOException("Too short");
        int channels = file[3] == 'F' ? 1 : file[3] == 'V' ? 3 : 0;
        if (channels == 0) throw new IOException("Unknown kind of volume " + (char) file[3]);
        var data = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN).position(4);
        int width = data.getShort() & 0xffff, height = data.getShort() & 0xffff, depth = data.getShort() & 0xffff;
        check(width, height, depth);
        if (data.remaining() < 4L * width * height * depth * channels) throw new IOException("Too short");
        var values = new float[width * height * depth * channels];
        data.asFloatBuffer().get(values);
        return new Volume(width, height, depth, channels, finite(values), new Vector3f(-0.5f), new Vector3f(0.5f));
    }

    /** Unreal's, a list of numbers: the sizes, two corners of the box, then a direction for every place. */
    private static Volume readFga(String text) throws IOException {
        var numbers = new StringTokenizer(text, ", \t\r\n");
        try {
            int width = (int) next(numbers), height = (int) next(numbers), depth = (int) next(numbers);
            check(width, height, depth);
            var min = new Vector3f(next(numbers), next(numbers), next(numbers));
            var max = new Vector3f(next(numbers), next(numbers), next(numbers));
            var size = max.sub(min, new Vector3f());
            if (!size.isFinite() || !(Math.min(size.x, Math.min(size.y, size.z)) > 0)) throw new IOException("A box from " + min + " to " + max);
            var values = new float[width * height * depth * 3];
            for (int i = 0; i < values.length; i++) values[i] = next(numbers);
            return new Volume(width, height, depth, 3, finite(values), min, max);
        } catch (NumberFormatException e) {
            throw new IOException("Not a list of numbers", e);
        }
    }

    private static float next(StringTokenizer numbers) throws IOException {
        if (!numbers.hasMoreTokens()) throw new IOException("Too short");
        return Float.parseFloat(numbers.nextToken());
    }

    private static void check(int width, int height, int depth) throws IOException {
        if (Math.min(width, Math.min(height, depth)) < 1 || Math.max(width, Math.max(height, depth)) > MOST) {
            throw new IOException("A size of " + width + "x" + height + "x" + depth);
        }
    }

    private static float[] finite(float[] values) {
        for (int i = 0; i < values.length; i++) {
            if (!Float.isFinite(values[i])) values[i] = 0;
        }
        return values;
    }
}
