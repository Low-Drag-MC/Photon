package com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.photon.client.fx.ScreenEffects;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import net.minecraft.client.Minecraft;

/** Shakes the camera of whoever is near. */
@Getter
@Setter
@Accessors(chain = true)
@LDLRegisterClient(name = "shake", registry = "photon:vfx_reaction")
public class ShakeReaction implements IVFXReaction {
    /** Degrees. */
    @Configurable(name = "ShakeReaction.strength", tips = "photon.vfx_reaction.shake.strength.tips")
    @ConfigNumber(range = {0, 14}, wheel = 0.1)
    private float strength = 1.5f;
    @Configurable(name = "ShakeReaction.seconds", tips = "photon.vfx_reaction.shake.seconds.tips")
    @ConfigNumber(range = {0.01, 30}, wheel = 0.05)
    private float seconds = 0.5f;
    /** To and fro in a second. */
    @Configurable(name = "ShakeReaction.frequency", tips = "photon.vfx_reaction.shake.frequency.tips")
    @ConfigNumber(range = {0.1, 60}, wheel = 1)
    private float frequency = 14;
    /** Blocks. */
    @Configurable(name = "ShakeReaction.distance", tips = "photon.vfx_reaction.distance.tips")
    @ConfigNumber(range = {0, 512}, wheel = 1)
    private float distance = 32;

    @Override
    public void react(VFXEmitter emitter, VFXEvent event) {
        // the camera is not in an editor's scene
        if (emitter.getLevel() != Minecraft.getInstance().level) return;
        ScreenEffects.shake(event.position(), distance, seconds, strength, frequency, emitter::timeScale);
    }
}
