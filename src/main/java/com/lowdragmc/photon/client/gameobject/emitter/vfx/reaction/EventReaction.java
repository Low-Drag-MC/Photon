package com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorSelectorConfigurator;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import lombok.Getter;
import lombok.Setter;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.NotNull;

@Getter
@Setter
public class EventReaction implements IConfigurable, IPersistedSerializable {
    @Configurable(name = "EventReaction.event", tips = "photon.vfx_reaction.event.tips")
    private String event = "";
    @Configurable(name = "EventReaction.chance", tips = "photon.vfx_reaction.chance.tips")
    @ConfigNumber(range = {0, 1}, wheel = 0.05)
    private float chance = 1;
    /** A tick; thousands of particles may report the same at once. */
    @Configurable(name = "EventReaction.most", tips = "photon.vfx_reaction.most.tips")
    @ConfigNumber(range = {1, 1024}, wheel = 1)
    private int most = 8;
    private IVFXReaction action = new SoundReaction();

    public EventReaction() {
    }

    public EventReaction(String event, IVFXReaction action) {
        this.event = event;
        this.action = action;
    }

    public void react(VFXEmitter emitter, List<VFXEvent> events) {
        react(emitter, event, events);
    }

    /** For one that belongs to an event, and has no name of its own. */
    public void react(VFXEmitter emitter, String event, List<VFXEvent> events) {
        int left = most;
        RandomSource random = emitter.getRandomSource();
        for (var reported : events) {
            if (left <= 0) return;
            if (!reported.name().equals(event) || chance < 1 && random.nextFloat() >= chance) continue;
            left--;
            action.react(emitter, reported);
        }
    }

    @Override
    public Tag serializeAdditionalNBT(HolderLookup.@NotNull Provider provider) {
        return action.save();
    }

    @Override
    public void deserializeAdditionalNBT(Tag tag, HolderLookup.@NotNull Provider provider) {
        if (tag instanceof CompoundTag compound) action = IVFXReaction.load(compound);
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        IConfigurable.super.buildConfigurator(father);
        buildAction(father);
    }

    /** Without the event, for where that is known. */
    public void buildUnnamed(ConfiguratorGroup father) {
        IConfigurable.super.buildConfigurator(father);
        father.getConfigurators().stream().filter(row -> row.getLabel().getString().equals(Component.translatable("EventReaction.event").getString())).findFirst()
                .ifPresent(father::removeConfigurator);
        buildAction(father);
    }

    private void buildAction(ConfiguratorGroup father) {
        father.addConfigurator(new ConfiguratorSelectorConfigurator<>("photon.vfx_reaction", () -> action.name(), name -> {
            if (!name.equals(action.name())) action = PhotonRegistries.VFX_REACTIONS.get(name).value().get();
        }, "sound", true, List.copyOf(PhotonRegistries.VFX_REACTIONS.keys()), name -> "photon.vfx_reaction." + name,
                (name, inner) -> action.buildConfigurator(inner)));
    }
}
