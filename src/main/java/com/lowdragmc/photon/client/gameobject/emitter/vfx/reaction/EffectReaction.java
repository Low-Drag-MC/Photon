package com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction;

import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.SearchComponentConfigurator;
import com.lowdragmc.lowdraglib2.gui.ui.utils.UIElementProvider;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import lombok.Getter;
import lombok.Setter;
import java.util.ArrayList;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Plays another effect where the particle was. */
@Getter
@Setter
@LDLRegisterClient(name = "effect", registry = "photon:vfx_reaction")
public class EffectReaction implements IVFXReaction {
    @Nullable
    @Persisted
    private ResourceLocation effect;
    /** Its up is where the particle was going. */
    @Configurable(name = "EffectReaction.alongVelocity", tips = "photon.vfx_reaction.effect.alongVelocity.tips")
    private boolean alongVelocity;
    /** The particle's size is its scale. */
    @Configurable(name = "EffectReaction.scaled", tips = "photon.vfx_reaction.effect.scaled.tips")
    private boolean scaled;

    public EffectReaction() {
    }

    public EffectReaction(ResourceLocation effect) {
        this.effect = effect;
    }

    @Override
    public void react(VFXEmitter emitter, VFXEvent event) {
        var executor = emitter.getEffectExecutor();
        if (effect == null || executor == null) return;
        var host = emitter.getScene() instanceof FXRuntime scene ? scene : null;
        if (host != null && !host.admitsResourceSpawn(effect, emitter)) return;
        var fx = FXHelper.getFX(effect);
        if (fx == null) return;
        var runtime = fx.createRuntime();
        if (host != null) host.adoptAsResourceSpawn(runtime, effect);
        runtime.root.setWorldPosition(event.position().x, event.position().y, event.position().z);
        var velocity = event.vector("velocity");
        if (alongVelocity && velocity.isFinite() && velocity.lengthSquared() > 1e-10f) {
            velocity.normalize();
            runtime.root.updateRotation(new Quaternionf().rotationTo(0, 1, 0, velocity.x, velocity.y, velocity.z));
        }
        if (scaled) runtime.root.updateScale(new Vector3f(event.value("size")));
        runtime.emit(executor);
        emitter.trackSpawned(runtime);
    }

    @Override
    public void preload(PreloadContext context) {
        if (effect != null) context.fx(effect);
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        var candidates = new ArrayList<String>();
        candidates.add("");
        FXHelper.listAllFX().forEach(fx -> candidates.add(fx.toString()));
        father.addConfigurator(new SearchComponentConfigurator<>("EffectReaction.effect", () -> effect == null ? "" : effect.toString(),
                picked -> effect = picked == null || picked.isEmpty() ? null : ResourceLocation.parse(picked), "", true, (word, found) -> {
            var search = word.toLowerCase(Locale.ROOT);
            for (var candidate : candidates) {
                if (Thread.currentThread().isInterrupted()) return;
                if (candidate.toLowerCase(Locale.ROOT).contains(search)) found.accept(candidate);
            }
        }, text -> text, UIElementProvider.text(text -> Component.literal(text == null || text.isEmpty() ? "---" : text))));
        IVFXReaction.super.buildConfigurator(father);
    }
}
