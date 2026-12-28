package com.lowdragmc.photon.client.gameobject;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.ISceneObject;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.utils.LDLibExtraCodecs;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.DummyWorld;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.fx.IEffectExecutor;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.gui.editor.view.scene.SceneView;
import com.mojang.serialization.Codec;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Optional;

/**
 * FXObject is a scene object that is used for FXRuntime.
 * <br>
 * e.g. {@link Emitter}
 */
public interface IFXObject extends ISceneObject, IPersistedSerializable, IConfigurable {
    // dispatch on the object's FXObjectType; the discriminator is the type's registry name, and each
    // type owns its own (versioned) serialization via FXObjectType#codec().
    Codec<IFXObject> CODEC = PhotonRegistries.FX_OBJECTS.optionalCodec().dispatch(
            obj -> Optional.ofNullable(obj.getFXObjectType()),
            optional -> optional.map(type -> type.codec().fieldOf("data"))
                    .orElseGet(LDLibExtraCodecs::errorDecoder));


    @Nullable
    default CompoundTag serializeWrapper() {
        return (CompoundTag) CODEC.encodeStart(NbtOps.INSTANCE, this).result().orElse(null);
    }

    @Nullable
    static IFXObject deserializeWrapper(Tag tag) {
        return CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(null);
    }

    default IGuiTexture getIcon() {
        return IGuiTexture.EMPTY;
    }

    /** This object's registry type name (from its {@link FXObjectType}). */
    default String name() {
        return getFXObjectType().name();
    }

    /**
     * The invariant, type-level definition for this object kind (creator + icon + animatable properties).
     * Each concrete fx-object class returns its own registered {@link FXObjectType} singleton.
     */
    FXObjectType getFXObjectType();

    /**
     * emitter name unique for one project
     */
    String getName();

    void setName(String name);

    void setDelay(int delay);

    Level getLevel();

    void setLevel(Level level);

    /**
     * Particle-engine retention: whether the engine should keep this object (vanilla {@code Particle}
     * contract). Includes runtime keep-alive (timeline not finished). For "is this object still doing
     * something", use {@link #isPlaying()}.
     */
    boolean isAlive();

    /**
     * Whether this object still contributes activity to its FX: it is {@link #isActive() active} and is
     * (or has a descendant that is) emitting/showing something. Drives {@code FXRuntime.isFinished()}.
     * Unlike {@link #isAlive()}, a timeline-deactivated object is never playing, and runtime keep-alive
     * does not count.
     */
    boolean isPlaying();

    float getDeltaTime();

    @Override
    default String getConfigurableName() {
        return getName();
    }

    /**
     * should render particle. Hierarchical: hidden if this node is hidden by the manual eye-toggle
     * ({@link #isSelfVisible()}) or by the timeline ({@link #isSelfTimelineVisible()}), or if any
     * ancestor is hidden.
     */
    default boolean isVisible() {
        if (!isEnabled() || !isSelfVisible() || !isSelfTimelineVisible()) return false;
        var parent = transform().parent();
        if (parent != null && parent.sceneObject() instanceof IFXObject ifxObject) {
            return ifxObject.isVisible();
        }
        return true;
    }

    /**
     * A signal track of the effect's timeline fired, on live playback only.
     *
     * @param channel the track's display name
     * @param data    must not be changed
     */
    default void onTimelineSignal(String channel, String name, CompoundTag data) {
    }

    /**
     * Whether this node is active (ticking). Hierarchical: an inactive node and all its descendants
     * neither tick nor render. Driven at runtime by the timeline's activator/control tracks; defaults
     * to active for objects the timeline does not control.
     */
    default boolean isActive() {
        if (!isEnabled() || !isSelfActive()) return false;
        var parent = transform().parent();
        if (parent != null && parent.sceneObject() instanceof IFXObject ifxObject) {
            return ifxObject.isActive();
        }
        return true;
    }

    /**
     * The saved switch: off takes this object and everything under it out of the effect, whatever the
     * timeline says. On by default.
     */
    default boolean isEnabled() {
        return true;
    }

    /** set/get this node's own active flag (timeline-driven, not persisted). */
    void setSelfActive(boolean active);

    boolean isSelfActive();

    /** This node's own playback-speed multiplier (timeline-driven by the speed track, not persisted,
     *  default 1). Clamped {@code >=0} when composed; {@code 0} freezes the node. */
    void setSelfTimeScale(float timeScale);

    float getSelfTimeScale();

    /**
     * Hierarchical playback speed: this node's own scale times every ancestor's. Drives the per-tick
     * simulation {@code dt} (see {@code FXObject.tick}); inherited by descendants exactly like
     * {@link #isActive()}/{@link #isVisible()}.
     */
    default float timeScale() {
        var self = Math.max(0, getSelfTimeScale());
        var parent = transform().parent();
        if (parent != null && parent.sceneObject() instanceof IFXObject ifxObject) {
            return self * ifxObject.timeScale();
        }
        return self;
    }

    /**
     * Per-tick simulation speed of this object alone (default {@link #timeScale()}). Modifiers children must not
     * inherit, such as {@code ParticleConfig.simulationSpeed} or a pause, belong here rather than in timeScale.
     */
    default float simulationTimeScale() {
        return timeScale();
    }

    /** set/get this node's own timeline-visibility flag (timeline-driven, not persisted). */
    void setSelfTimelineVisible(boolean visible);

    boolean isSelfTimelineVisible();

    /**
     * set fx self visible
     */
    void setSelfVisible(boolean visible);

    /**
     * is fx self visible
     */
    boolean isSelfVisible();

    void setEffect(IEffectExecutor effect);

    @Nullable
    IEffectExecutor getEffectExecutor();

    /**
     * force - remove without waiting.
     */
    void remove(boolean force);

    /**
     * reset runtime data
     */
    void reset();

    /**
     * Report what this object's first frame would otherwise load lazily, such as the program variants and
     * textures its renderer uses (see {@code FXHelper.preload}). Called on the render thread, on the cached
     * definition that runtimes are copied from. Does nothing by default.
     */
    default void preload(PreloadContext context) {
    }

    /**
     * copy this object
     */
    default IFXObject deepCopy() {
        return CODEC.encodeStart(NbtOps.INSTANCE, this).result().flatMap((tag) -> CODEC.parse(NbtOps.INSTANCE, tag).result()).orElse(null);
    }

    default IFXObject shallowCopy() {
        return deepCopy();
    }

    /**
     * deep copy this object
     */
    default IFXObject copy(boolean deep) {
        return deep ? deepCopy() : shallowCopy();
    }

    /**
     * Emit this object into the executor's level: resets its runtime state and adds it (as a vanilla
     * {@link Particle}) to the owning particle engine, which drives tick/render/removal from then on.
     */
    default void emit(@Nonnull IEffectExecutor effect) {
        emit(effect, null, null, null);
    }

    /** @deprecated typo; use {@link #emit(IEffectExecutor)}. */
    @Deprecated
    default void emmit(@Nonnull IEffectExecutor effect) {
        emit(effect);
    }

    /** @deprecated typo; use {@link #emit(IEffectExecutor, Vector3f, Quaternionf, Vector3f)}. */
    @Deprecated
    default void emmit(@Nonnull IEffectExecutor effect, @Nullable Vector3f position, @Nullable Quaternionf rotation, @Nullable Vector3f scale) {
        emit(effect, position, rotation, scale);
    }

    /**
     * Emit this object with an optional transform override. See {@link #emit(IEffectExecutor)}.
     */
    default void emit(@Nonnull IEffectExecutor effect, @Nullable Vector3f position, @Nullable Quaternionf rotation, @Nullable Vector3f scale) {
        setEffect(effect);
        reset();
        if (position != null) {
            updatePos(position);
        }
        if (rotation != null) {
            updateRotation(rotation);
        }
        if (scale != null) {
            updateScale(scale);
        }
        if (this instanceof FXObject object) {
            object.chooseFxOriginOnEmit();
        }
        setLevel(effect.getLevel());
        if (this instanceof Particle particle) {
            if (effect.getLevel() instanceof DummyWorld dummyWorld) {
                dummyWorld.getParticleManager().addParticle(particle);
            } else {
                Minecraft.getInstance().particleEngine.add(particle);
            }
        }
    }

    /**
     * {@link #emit(IEffectExecutor, Vector3f, Quaternionf, Vector3f)} at a world position given in double precision,
     * which keeps an effect exact far from the world origin, where a float position is off by up to a few blocks.
     */
    default void emitAt(@Nonnull IEffectExecutor effect, Vector3dc position, @Nullable Quaternionf rotation, @Nullable Vector3f scale) {
        setWorldPosition(position.x(), position.y(), position.z());
        emit(effect, null, rotation, scale);
    }

    // transform
    default void updatePos(Vector3f newPos) {
        transform().position(newPos);
    }

    /**
     * Moves this object to a world position given in double precision. Prefer it to {@link #updatePos} for
     * anything that follows a world position (an entity, a block): Photon keeps the double value and simulates and
     * renders the effect relative to a nearby origin, so it stays exact at any distance from the world origin.
     * {@code transform().position()} still reads the (float) world position afterwards.
     */
    default void setWorldPosition(double x, double y, double z) {
        updatePos(new Vector3f((float) x, (float) y, (float) z));
    }

    /** This object's world position in double precision; see {@link #setWorldPosition}. */
    default Vector3d getWorldPosition(Vector3d dest) {
        var position = transform().position();
        return dest.set(position.x, position.y, position.z);
    }

    /**
     * Whether this object's effect simulates around the world origin, so its FX space is world space. The FX-space
     * methods below are {@link FXObject}'s; any other object simulates around the world origin.
     */
    default boolean isFxOriginZero() {
        return true;
    }

    default Vector3d getFxOrigin(Vector3d dest) {
        return dest.set(0, 0, 0);
    }

    default double fxOriginX() {
        return 0;
    }

    default double fxOriginY() {
        return 0;
    }

    default double fxOriginZ() {
        return 0;
    }

    default Matrix4f fxLocalToWorld() {
        return transform().localToWorldMatrix();
    }

    default Matrix4f fxWorldToLocal() {
        return transform().worldToLocalMatrix();
    }

    default Vector3f fxPosition() {
        return transform().position();
    }

    default Vector3d fxToWorld(Vector3fc fx, Vector3d dest) {
        return dest.set(fx.x(), fx.y(), fx.z());
    }

    default Vector3f fxToWorldFloat(Vector3f fx) {
        return fx;
    }

    default Vector3f worldToFx(double x, double y, double z, Vector3f dest) {
        return dest.set((float) x, (float) y, (float) z);
    }

    default Vector3f fxCameraPosition(Camera camera, Vector3f dest) {
        var position = camera.getPosition();
        return worldToFx(position.x, position.y, position.z, dest);
    }

    default void updateRotation(Quaternionf newRot) {
        transform().rotation(newRot);
    }

    default void updateRotation(Vector3f newRot) {
        transform().rotation(new Quaternionf().rotationXYZ(newRot.x, newRot.y, newRot.z));
    }

    default void updateScale(Vector3f newScale) {
        transform().scale(newScale);
    }

    default void copyTransformFrom(IFXObject fxObject) {
        var src = fxObject.transform();
        var dst = transform();
        dst.localPosition(new Vector3f(src.localPosition()));
        dst.localRotation(new Quaternionf(src.localRotation()));
        dst.localScale(new Vector3f(src.localScale()));
        dst._setInternalID(src.id());
        dst._setInternalParentID(src._getInternalParentID());
        dst._setInternalChildID(src._getInternalChildID());
    }

    // information inspection
    default void inspectSceneInformation(SceneView sceneView, UIElement container) {

    }

    // editor rendering
    default void drawEditorAfterWorld(SceneView.ParticleSceneEditor scene, MultiBufferSource bufferSource, float partialTicks) {

    }
}
