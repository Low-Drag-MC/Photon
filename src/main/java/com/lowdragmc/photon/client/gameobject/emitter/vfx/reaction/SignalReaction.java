package com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction;

import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.photon.client.fx.timeline.PhotonSignals;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;

/**
 * Fires a signal as a timeline's signal track would: for the effect's own code and for {@link PhotonSignals}. Its data
 * has the particle's {@code position} in the world and its attributes.
 */
@Getter
@Setter
@LDLRegisterClient(name = "signal", registry = "photon:vfx_reaction")
public class SignalReaction implements IVFXReaction {
    @Configurable(name = "SignalReaction.channel", tips = "photon.vfx_reaction.signal.channel.tips")
    private String channel = "vfx";

    @Override
    public void react(VFXEmitter emitter, VFXEvent event) {
        var data = new CompoundTag();
        var position = new ListTag();
        for (int i = 0; i < 3; i++) position.add(DoubleTag.valueOf(event.position().get(i)));
        data.put("position", position);
        event.values().forEach((attribute, value) -> {
            if (value.length == 1) {
                data.putFloat(attribute, value[0]);
                return;
            }
            var list = new ListTag();
            for (float component : value) list.add(FloatTag.valueOf(component));
            data.put(attribute, list);
        });
        var executor = emitter.getEffectExecutor();
        double time = emitter.getAge();
        if (executor != null) executor.onTimelineSignal(channel, event.name(), data, time);
        PhotonSignals.fire(executor, channel, event.name(), data, time);
    }
}
