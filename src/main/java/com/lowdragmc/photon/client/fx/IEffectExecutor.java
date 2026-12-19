package com.lowdragmc.photon.client.fx;

import com.lowdragmc.photon.client.gameobject.IFXObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * The context an {@link com.lowdragmc.photon.client.fx.FXRuntime} plays inside: supplies the level
 * and receives per-tick / per-frame callbacks from every emitted {@link IFXObject}.
 * <p>
 * Implementations anchor the FX to something and keep it in sync (or kill it): e.g.
 * {@link EntityEffectExecutor} follows an entity, {@link BlockEffectExecutor} a block, and the
 * editor's {@code FXProjectEffectExecutor} just provides a level + seeded RNG for previews.
 */
@OnlyIn(Dist.CLIENT)
public interface IEffectExecutor {

    Level getLevel();

    /**
     * update each FX objects during their duration, per tick. Execute low frequency logic here.
     * <br>
     * e.g., kill particle
     * @param fxObject fx object
     */
    default void updateFXObjectTick(IFXObject fxObject) {
    }

    /**
     * update each FX objects during rendering, per frame. Execute high frequency logic here.
     * <br>
     * e.g., update emitter position, rotation, scale
     * @param fxObject fx object
     * @param partialTicks partialTicks
     */
    default void updateFXObjectFrame(IFXObject fxObject, float partialTicks) {

    }

    /**
     * The world pose of an effect's root at {@code partialTicks}, for trails that record their path between ticks
     * (Frame / Fixed Rate sampling); every trail emitter carries its own offset from the root along. An animation system
     * that places the root on a bone answers with the bone's real pose there, so a fast swing keeps its arc.
     * Client thread, from the tick and from the frame; must not move the root.
     *
     * @param root         the root asking. Sub-emitter effects share their owner's executor, so answer only for the roots
     *                     {@link #updateFXObjectFrame} places
     * @param partialTicks the clock of {@link #updateFXObjectFrame}: 0 is where the root stands for the latest tick, 1
     *                     the next tick; negative values reach back before the latest tick
     * @return false (the default) when unknown: the trail then interpolates between the poses it saw
     */
    default boolean sampleRootPose(IFXObject root, float partialTicks, Vector3f position, Quaternionf rotation) {
        return false;
    }

    /**
     * {@link #sampleRootPose(IFXObject, float, Vector3f, Quaternionf)} with the position in double precision, which keeps
     * the pose exact far from the world origin. Photon asks this one; the default answers from the float version, so
     * override either.
     */
    default boolean sampleRootWorldPose(IFXObject root, float partialTicks, Vector3d position, Quaternionf rotation) {
        var scratch = new Vector3f();
        if (!sampleRootPose(root, partialTicks, scratch, rotation)) return false;
        position.set(scratch);
        return true;
    }

    default RandomSource getRandomSource() {
        return getLevel().random;
    }

    /**
     * The entity this effect belongs to, if any: beam raycasts skip it, and so does particle collision while its
     * "ignore owner" option is on, so a mob's own effect does not bounce off the mob. Game thread.
     */
    @Nullable
    default Entity owner() {
        return null;
    }

    /**
     * Called when a timeline {@code signal} track fires a signal during live forward playback. Override
     * to react per-effect; global subscribers can also listen via {@code PhotonSignals}.
     *
     * @param channel the signal track's display name (channel)
     * @param name    the signal's name (may repeat across signals)
     * @param data    the signal's custom data
     * @param time    the master-clock tick at which it fired
     */
    default void onTimelineSignal(String channel, String name, CompoundTag data, double time) {
    }

    /** The post-effect request sink this execution context feeds — timeline PostProcess clips
     *  submit here every frame. The editor executor overrides to its isolated scene stack. */
    default com.lowdragmc.photon.client.postfx.runtime.PostEffectStack postEffectSink() {
        return com.lowdragmc.photon.client.postfx.runtime.PostEffectStack.GLOBAL;
    }
}
