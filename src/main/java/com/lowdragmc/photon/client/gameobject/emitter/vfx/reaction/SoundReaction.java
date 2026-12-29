package com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction;

import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.RegistrySearchComponent;
import com.lowdragmc.lowdraglib2.gui.ui.utils.UIElementProvider;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunctionConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.joml.Vector3d;

@Getter
@Setter
@LDLRegisterClient(name = "sound", registry = "photon:vfx_reaction")
public class SoundReaction implements IVFXReaction {
    @Persisted
    private ResourceLocation sound = SoundEvents.AMETHYST_BLOCK_HIT.getLocation();
    @Configurable(name = "SoundReaction.volume")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class}, min = 0, max = 4, defaultValue = 1)
    private NumberFunction volume = NumberFunction.constant(1);
    @Configurable(name = "SoundReaction.pitch")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class}, min = 0.5f, max = 2, defaultValue = 1)
    private NumberFunction pitch = NumberFunction.constant(1);
    @Configurable(name = "SoundReaction.category")
    private SoundSource category = SoundSource.BLOCKS;

    public SoundReaction() {
    }

    public SoundReaction(ResourceLocation sound, float volume, float lowest, float highest) {
        this.sound = sound;
        this.volume = NumberFunction.constant(volume);
        this.pitch = lowest == highest ? NumberFunction.constant(lowest) : new RandomConstant(lowest, highest);
    }

    @Override
    public void react(VFXEmitter emitter, VFXEvent event) {
        if (BuiltInRegistries.SOUND_EVENT.get(sound) == null) return;
        var random = emitter.getRandomSource();
        var client = Minecraft.getInstance();
        // an editor's scene is nowhere near the player
        boolean near = emitter.getLevel() == client.level;
        var at = near ? event.position() : new Vector3d();
        client.getSoundManager().play(new SimpleSoundInstance(sound, category == null ? SoundSource.BLOCKS : category,
                volume.get(0, random::nextFloat).floatValue(), Math.clamp(pitch.get(0, random::nextFloat).floatValue(), 0.5f, 2),
                SoundInstance.createUnseededRandom(), false, 0, near ? SoundInstance.Attenuation.LINEAR : SoundInstance.Attenuation.NONE,
                at.x, at.y, at.z, !near));
    }

    private SoundEvent event() {
        var event = BuiltInRegistries.SOUND_EVENT.get(sound);
        return event == null ? SoundEvents.AMETHYST_BLOCK_HIT : event;
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        father.addConfigurator(new RegistrySearchComponent<>("SoundReaction.sound", this::event, picked -> {
            var key = BuiltInRegistries.SOUND_EVENT.getKey(picked);
            if (key != null) sound = key;
        }, event(), true, BuiltInRegistries.SOUND_EVENT, UIElementProvider.text(shown -> {
            var key = BuiltInRegistries.SOUND_EVENT.getKey(shown);
            return Component.literal(key == null ? "---" : key.toString());
        })));
        IVFXReaction.super.buildConfigurator(father);
    }
}
