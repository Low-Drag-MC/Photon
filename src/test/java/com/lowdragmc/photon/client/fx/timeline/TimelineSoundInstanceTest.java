package com.lowdragmc.photon.client.fx.timeline;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TimelineSoundInstanceTest {

    private static TimelineSoundInstance sound() {
        var event = SoundEvent.createVariableRangeEvent(ResourceLocation.withDefaultNamespace("test"));
        return new TimelineSoundInstance(event, SoundSource.MASTER, 1, 1, false, null);
    }

    @Test
    void playsAsLongAsItIsUpdated() {
        var sound = sound();
        for (int i = 0; i < 100; i++) {
            sound.update(1, 1, null);
            sound.tick();
        }
        assertFalse(sound.isStopped());
    }

    @Test
    void stopsOnceNothingUpdatesIt() {
        var sound = sound();
        for (int i = 0; i < TimelineSoundInstance.MAX_TICKS_WITHOUT_UPDATE; i++) sound.tick();
        assertFalse(sound.isStopped(), "a late update is waited for");
        sound.tick();
        assertTrue(sound.isStopped());
    }

    @Test
    void stopsOnTheNextTickWhenAskedTo() {
        var sound = sound();
        sound.requestStop();
        assertFalse(sound.isStopped());
        sound.tick();
        assertTrue(sound.isStopped());
    }
}
