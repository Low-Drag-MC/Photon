package com.lowdragmc.photon.client.vfx.data.sound;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.sound.sampled.AudioFormat;

/** Decoded sound as OpenAL takes it, of whatever is between the buffer's position and its limit. */
public record Pcm(ByteBuffer data, int channels, int bytes, float rate) {
    public static Pcm of(ByteBuffer data, AudioFormat format) {
        return new Pcm(data.slice().order(ByteOrder.nativeOrder()), format.getChannels(), format.getSampleSizeInBits() / 8, format.getSampleRate());
    }

    public int length() {
        return data.limit() / (channels * bytes);
    }

    /** The mean of its channels, -1 to 1. */
    public float at(int sample) {
        float sum = 0;
        int at = sample * channels * bytes;
        for (int c = 0; c < channels; c++, at += bytes) sum += bytes == 2 ? data.getShort(at) / 32768f : ((data.get(at) & 255) - 128) / 128f;
        return sum / channels;
    }
}
