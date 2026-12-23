package com.lowdragmc.photon.client.gameobject;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.gameobject.particle.renderer.CameraMotion;
import com.lowdragmc.photon.client.render.PhotonCameraUtils;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.ParametersAreNonnullByDefault;

@ParametersAreNonnullByDefault
@Getter
@Setter
public class CameraAnchorObject extends FXObject {

    @LDLRegisterClient(name = "camera_anchor", registry = "photon:fx_object", priority = -80)
    public static final FXObjectType TYPE = new FXObjectType() {
        @Override
        public IFXObject create() {
            return new CameraAnchorObject();
        }

        @Override
        public IGuiTexture icon() {
            return Icons.EYE;
        }
    };

    @Configurable(name = "CameraAnchor.followPosition", tips = "photon.fx_object.camera_anchor.followPosition")
    private boolean followPosition = true;

    @Configurable(name = "CameraAnchor.followRotation", tips = "photon.fx_object.camera_anchor.followRotation")
    private boolean followRotation = true;

    @Configurable(name = "CameraAnchor.positionOffset", tips = "photon.fx_object.camera_anchor.positionOffset")
    @ConfigNumber(range = {-1000, 1000}, wheel = 0.1)
    private Vector3f positionOffset = new Vector3f(0f, 0f, -2f);

    @Configurable(name = "CameraAnchor.rotationOffset", tips = "photon.fx_object.camera_anchor.rotationOffset")
    @ConfigNumber(range = {-360, 360}, wheel = 5)
    private Vector3f rotationOffset = new Vector3f();

    @Nullable
    private transient Camera lastCamera;
    private transient long lastSyncFrame = Long.MIN_VALUE;

    public CameraAnchorObject() {
    }

    @Override
    public FXObjectType getFXObjectType() {
        return TYPE;
    }

    @Override
    public IFXObject shallowCopy() {
        var copy = new CameraAnchorObject();
        copy.followPosition = this.followPosition;
        copy.followRotation = this.followRotation;
        copy.positionOffset = new Vector3f(this.positionOffset);
        copy.rotationOffset = new Vector3f(this.rotationOffset);
        return copy;
    }

    /** Keeps the camera: an editor seek resets and replays ticks outside the scene's render, and must follow it. */
    @Override
    public void reset() {
        super.reset();
        this.lastSyncFrame = Long.MIN_VALUE;
    }

    @Override
    public void remove(boolean force) {
        if (force) {
            this.lastCamera = null;
        }
        super.remove(force);
    }

    @Override
    public void onDestroy() {
        this.lastCamera = null;
        super.onDestroy();
    }

    @Override
    public void updateTick(float dt) {
        super.updateTick(dt);
        if (!isCameraSyncActive()) return;
        var cam = lastCamera;
        if (cam == null && !PhotonParticleManager.isEditorSceneRendering()) {
            var mc = Minecraft.getInstance();
            // the player's camera only stands in for the world's effects, never for an editor scene's
            if (mc != null && mc.gameRenderer != null && getLevel() == mc.level) {
                cam = mc.gameRenderer.getMainCamera();
            }
        }
        if (cam != null) {
            syncToCamera(cam);
        }
    }

    /** 26.1 has no per-object render call; the frame drive during extraction is where the camera is known. */
    @Override
    public void extractFrame(Camera camera, float partialTicks) {
        if (isCameraSyncActive()) {
            syncOncePerFrame(camera);
        }
        super.extractFrame(camera, partialTicks);
    }

    private boolean isCameraSyncActive() {
        return isActive();
    }

    /** Every descendant asks before it renders; only the first ask of a frame does the work. */
    private void syncOncePerFrame(Camera camera) {
        long frame = CameraMotion.frame();
        if (frame == lastSyncFrame && camera == lastCamera) return;
        lastSyncFrame = frame;
        syncToCamera(camera);
    }

    public void syncToCamera(Camera camera) {
        this.lastCamera = camera;
        var camRot = new Quaternionf(camera.rotation());
        if (followPosition) {
            var eye = PhotonCameraUtils.eye(camera);
            var off = new Vector3f(positionOffset);
            if (followRotation) {
                camRot.transform(off);
            }
            if (isFxOriginZero()) {
                transform.position(eye.toVector3f().add(off));
            } else {
                setWorldPosition(eye.x + off.x, eye.y + off.y, eye.z + off.z);
            }
        }
        if (followRotation) {
            var rot = new Quaternionf(camRot);
            if (rotationOffset.x != 0f || rotationOffset.y != 0f || rotationOffset.z != 0f) {
                rot.rotateY(rotationOffset.y * Mth.DEG_TO_RAD)
                        .rotateX(rotationOffset.x * Mth.DEG_TO_RAD)
                        .rotateZ(rotationOffset.z * Mth.DEG_TO_RAD);
            }
            transform.rotation(rot);
        }
    }

    public static void syncAncestors(IFXObject node, Camera camera) {
        for (var p = node.transform().parent(); p != null; p = p.parent()) {
            if (p.sceneObject() instanceof CameraAnchorObject anchor && anchor.isCameraSyncActive()) {
                anchor.syncOncePerFrame(camera);
            }
        }
    }
}
