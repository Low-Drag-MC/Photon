package com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.fx.ScreenEffects;
import com.lowdragmc.photon.client.fx.timeline.PostProcessClip;
import com.lowdragmc.photon.client.fx.timeline.PostProcessTrack;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.postfx.PhotonPostFX;
import com.lowdragmc.photon.client.postfx.runtime.PostEffectStack;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import com.lowdragmc.photon.gui.editor.view.timeline.PostProcessTrackEditor;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.NotNull;

/** Plays a post effect once, as a clip on a timeline would. */
@Getter
@Setter
@Accessors(chain = true)
@LDLRegisterClient(name = "post_effect", registry = "photon:vfx_reaction")
public class PostEffectReaction implements IVFXReaction {
    @Configurable(name = "PostEffectReaction.seconds", tips = "photon.vfx_reaction.post_effect.seconds.tips")
    @ConfigNumber(range = {0.01, 60}, wheel = 0.05)
    private float seconds = 0.4f;
    @Configurable(name = "PostEffectReaction.distance", tips = "photon.vfx_reaction.distance.tips")
    @ConfigNumber(range = {0, 512}, wheel = 1)
    private float distance = 48;
    /** Weaker the farther away, or the same up to there. */
    @Configurable(name = "PostEffectReaction.fades", tips = "photon.vfx_reaction.post_effect.fades.tips")
    private boolean fades = true;
    /** The parameter of the effect that says where on the screen it is about. */
    @Configurable(name = "PostEffectReaction.center", tips = "photon.vfx_reaction.post_effect.center.tips")
    private String center = "Center";
    /** The one that says which way on the screen what the event tells of was moving. */
    @Configurable(name = "PostEffectReaction.direction", tips = "photon.vfx_reaction.post_effect.direction.tips")
    private String direction = "Direction";
    /** The hand of whoever looks through their own eyes is drawn after all effects. */
    @Configurable(name = "PostEffectReaction.hidesHand", tips = "photon.vfx_reaction.post_effect.hidesHand.tips")
    private boolean hidesHand;
    /** Which effect, how strong and with what. Its length does not matter. */
    private PostProcessClip clip = new PostProcessClip(0, 20, 1);

    public PostEffectReaction() {
    }

    /** @param effect the name of one that comes with Photon, or a whole path */
    public PostEffectReaction(String effect) {
        var path = PhotonPostFX.parsePath(effect);
        if (path != null) clip.effect(path.getPathWithType());
    }

    @Override
    public void preload(PreloadContext context) {
        context.onRenderThread(this::warm);
    }

    @Override
    public void warm() {
        PostEffectStack.warm(clip.effectPath());
    }

    @Override
    public void react(VFXEmitter emitter, VFXEvent event) {
        var executor = emitter.getEffectExecutor();
        if (executor == null) return;
        if (!fades && distance > 0) {
            var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            if (event.position().distance(camera.x, camera.y, camera.z) > distance) return;
        }
        var entities = clip.entities().find(emitter.getLevel(), executor.owner(), event.position(), emitter.getRuntime()::value);
        ScreenEffects.flare(new ScreenEffects.Where(event.position(), event.vector("velocity"), center, direction), fades ? distance : 0, seconds, clip,
                executor.postEffectSink(), entities, hidesHand, emitter::pace);
    }

    @Override
    public Tag serializeAdditionalNBT(HolderLookup.@NotNull Provider provider) {
        return PostProcessTrack.write(clip, new CompoundTag());
    }

    @Override
    public void deserializeAdditionalNBT(Tag tag, HolderLookup.@NotNull Provider provider) {
        clip = new PostProcessClip(0, 20, 1);
        if (tag instanceof CompoundTag compound) PostProcessTrack.read(clip, compound);
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        // a chosen effect and a value put back are no edits of a row
        PostProcessTrackEditor.build(father, clip, father::notifyChanges, () -> { });
        IVFXReaction.super.buildConfigurator(father);
    }
}
