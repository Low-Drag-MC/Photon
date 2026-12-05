package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.registry.AutoRegistry;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CustomDataRandomTest {
    private static final CustomData.ChannelRandom PER_CHANNEL = channel -> () -> 0.1f + 0.2f * channel;

    @BeforeAll
    static void initNumberFunctionRegistry() {
        if (PhotonRegistries.NUMBER_FUNCTIONS == null) {
            PhotonRegistries.NUMBER_FUNCTIONS = AutoRegistry.LDLibRegisterClient.create(
                    ResourceLocation.fromNamespaceAndPath("photon", "number_function"),
                    NumberFunction.class, AutoRegistry::noArgsCreator);
        }
    }

    private static CustomData randomVector(int channels) {
        var data = new CustomData();
        data.setChannelCount(channels);
        for (int c = 0; c < channels; c++) {
            data.getChannels().set(c, new RandomConstant(0, 10));
        }
        return data;
    }

    @Test
    void independentChannelsDrawTheirOwnRandom() {
        var data = randomVector(4);
        var out = new float[4];
        data.sampleInto(out, 0.5f, PER_CHANNEL, null);
        assertArrayEquals(new float[]{1, 3, 5, 7}, out, 1e-5f);
    }

    @Test
    void sharedChannelsAllDrawChannelZero() {
        var data = randomVector(4);
        data.setIndependentRandom(false);
        var out = new float[4];
        data.sampleInto(out, 0.5f, PER_CHANNEL, null);
        assertArrayEquals(new float[]{1, 1, 1, 1}, out, 1e-5f);
    }

    @Test
    void channelZeroIsTheSameEitherWay() {
        var independent = randomVector(2);
        var shared = randomVector(2);
        shared.setIndependentRandom(false);
        var a = new float[4];
        var b = new float[4];
        independent.sampleInto(a, 0.3f, PER_CHANNEL, null);
        shared.sampleInto(b, 0.3f, PER_CHANNEL, null);
        assertEquals(a[0], b[0]);
    }

    @Test
    void unusedComponentsStayZero() {
        var data = randomVector(2);
        var out = new float[]{9, 9, 9, 9};
        data.sampleInto(out, 0, PER_CHANNEL, null);
        assertEquals(0, out[2]);
        assertEquals(0, out[3]);
    }

    @Test
    void newStreamsAreIndependentAndCopiesKeepTheSetting() {
        var data = new CustomData();
        assertTrue(data.isIndependentRandom());
        assertTrue(data.copy().isIndependentRandom());
        data.setIndependentRandom(false);
        assertFalse(data.copy().isIndependentRandom());
    }

    @Test
    void aStreamSavedWithoutTheKeyLoadsShared() {
        var tag = new CompoundTag();
        tag.putString("type", "VECTOR");
        tag.putInt("channelCount", 2);
        tag.put("channels", new ListTag());
        tag.put("names", new ListTag());
        assertFalse(CustomData.fromNBT(tag).isIndependentRandom());
        tag.putBoolean("independentRandom", true);
        assertTrue(CustomData.fromNBT(tag).isIndependentRandom());
    }
}
