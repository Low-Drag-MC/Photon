package com.lowdragmc.photon.client.vfx.data.volume;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class VolumeFilesTest {
    private static byte[] vf(char kind, int width, int height, int depth, float... values) {
        var file = ByteBuffer.allocate(10 + values.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        file.put(("VF_" + kind).getBytes(StandardCharsets.US_ASCII)).putShort((short) width).putShort((short) height).putShort((short) depth);
        for (float value : values) file.putFloat(value);
        return file.array();
    }

    private static byte[] fga(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    @Test
    void oneNumberForEachPlace() throws IOException {
        var volume = VolumeFiles.read(vf('F', 2, 1, 2, 1, 2, 3, -4));
        assertEquals(1, volume.channels);
        assertEquals(2, volume.get(1, 0, 0, 0));
        assertEquals(3, volume.get(0, 0, 1, 0));
        assertEquals(-4, volume.lowest);
        assertEquals(new Vector3f(-0.5f), volume.min);
    }

    @Test
    void aDirectionForEachPlace() throws IOException {
        var volume = VolumeFiles.read(vf('V', 1, 2, 1, 1, 2, 3, 4, 5, Float.NaN));
        assertEquals(3, volume.channels);
        assertEquals(5, volume.get(0, 1, 0, 1));
        assertEquals(0, volume.get(0, 1, 0, 2), "what is no number counts as nothing");
    }

    @Test
    void unrealsHasABoxOfItsOwn() throws IOException {
        var volume = VolumeFiles.read(fga("2,1,1,\n-1,-2,-3,\n4,5,6,\n1,0,0,\n0,1,0,\n"));
        assertEquals(2, volume.width);
        assertEquals(new Vector3f(-1, -2, -3), volume.min);
        assertEquals(new Vector3f(4, 5, 6), volume.max);
        assertArrayEquals(new float[]{1, 0, 0, 0, 1, 0}, volume.values);
    }

    @Test
    void brokenFilesSaySo() {
        assertThrows(IOException.class, () -> VolumeFiles.read(vf('F', 2, 2, 2, 1, 2)), "too short");
        assertThrows(IOException.class, () -> VolumeFiles.read(vf('X', 1, 1, 1, 1)), "an unknown kind");
        assertThrows(IOException.class, () -> VolumeFiles.read(vf('F', 0, 1, 1)), "no size");
        assertThrows(IOException.class, () -> VolumeFiles.read(vf('F', 60000, 60000, 60000)), "more than fits");
        assertThrows(IOException.class, () -> VolumeFiles.read(fga("2,1,1,0,0,0,1,1,1,5")), "too few numbers");
        assertThrows(IOException.class, () -> VolumeFiles.read(fga("1,1,1, 0,0,0, 0,1,1, 1,2,3")), "a box without a width");
        assertThrows(IOException.class, () -> VolumeFiles.read(fga("1,1,1, 0,0,0, NaN,1,1, 1,2,3")), "a box without a place");
        assertThrows(IOException.class, () -> VolumeFiles.read(fga("hello")));
        assertThrows(IOException.class, () -> VolumeFiles.read(new byte[0]));
    }
}
