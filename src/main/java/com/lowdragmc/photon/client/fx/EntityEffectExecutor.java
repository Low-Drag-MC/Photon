package com.lowdragmc.photon.client.fx;

import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.joml.Math;
import org.joml.Quaternionf;

import java.util.*;
import java.util.Locale;

/**
 * Plays an FX attached to an entity: the FX root follows the entity's eye position every frame
 * (plus the configured offset/rotation, optionally auto-rotated to the entity's facing) and the FX
 * is destroyed when the entity dies. All accesses run on the client tick/render thread.
 */
public class EntityEffectExecutor extends FXEffectExecutor {
    public enum AutoRotate implements StringRepresentable {
        NONE,
        FORWARD,
        LOOK,
        XROT;

        public static final Codec<AutoRotate> CODEC = StringRepresentable.fromEnum(AutoRotate::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
    public static Map<Entity, List<EntityEffectExecutor>> CACHE = new HashMap<>();
    public final Entity entity;
    public final AutoRotate autoRotate;

    public EntityEffectExecutor(FX fx, Level level, Entity entity, AutoRotate autoRotate) {
        super(fx, level);
        this.entity = entity;
        this.autoRotate = autoRotate;
    }

    @Override
    public Entity owner() {
        return entity;
    }

    @Override
    public void updateFXObjectTick(IFXObject fxObject) {
        if (runtime == null || fxObject != runtime.root) {
            return;
        }
        if (!entity.isAlive()) {
            // anchor gone: stop the FX (force drops remnants immediately) and retire right away
            runtime.destroy(forcedDeath);
            retire(CACHE, entity);
        } else if (runtimeEnded()) {
            // self-evict finished runtimes instead of lingering until the next same-key start()
            retire(CACHE, entity);
        }
    }

    @Override
    public void updateFXObjectFrame(IFXObject fxObject, float partialTicks) {
        if (runtime != null && fxObject == runtime.root) {
            if (!entity.isAlive()) return;
            var position = entity.getEyePosition(partialTicks);
            runtime.root.setWorldPosition(position.x + offset.x, position.y + offset.y, position.z + offset.z);
            if (autoRotate != AutoRotate.NONE) {
                switch (autoRotate) {
                    case FORWARD -> {
                        var forward = entity.getForward();
                        var newRotation = new Quaternionf(rotation).rotateXYZ(
                                0,
                                (float) Math.atan2(-forward.z, forward.x),
                                (float) forward.y
                        );
                        runtime.root.updateRotation(newRotation);
                    }
                    case LOOK -> {
                        var lookAngles = entity.getLookAngle();
                        var newRotation = new Quaternionf(rotation).rotateXYZ(
                                0,
                                (float) Math.atan2(-lookAngles.z, lookAngles.x),
                                (float) lookAngles.y
                        );
                        runtime.root.updateRotation(newRotation);
                    }
                    case XROT -> {
                        var newRotation = new Quaternionf(rotation).rotateXYZ(
                                0,
                                Math.toRadians(-90 - entity.getVisualRotationYInDegrees()),
                                0
                        );
                        runtime.root.updateRotation(newRotation);
                    }
                }
            }
        }
    }

    @Override
    public void start() {
        if (!entity.isAlive()) return;

        var effects = CACHE.computeIfAbsent(entity, p -> new ArrayList<>());
        if (shouldSkipStart(effects)) {
            return;
        }
        resetFinishedNotification();
        this.runtime = fx.createRuntime();
        var root = this.runtime.getRoot();
        var eye = entity.getEyePosition();
        var position = eye.toVector3f().add(offset.x, offset.y, offset.z);
        if (FXObject.originFor(position.x) == 0 && FXObject.originFor(position.z) == 0
                || !(root instanceof FXObject object && object.followsFxOrigin())) {
            root.updatePos(position);
        } else {
            root.setWorldPosition(eye.x + offset.x, eye.y + offset.y, eye.z + offset.z);
        }
        root.updateRotation(rotation);
        root.updateScale(scale);
        this.runtime.emit(this, delay, startSection);
        effects.add(this);
    }
}
