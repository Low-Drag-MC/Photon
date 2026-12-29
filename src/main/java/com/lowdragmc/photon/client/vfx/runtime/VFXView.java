package com.lowdragmc.photon.client.vfx.runtime;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11C;

/**
 * What a frame is seen from. Steps nobody watches get that of the frame before, so that what depends on the camera does
 * not jump, or the player's when there was none lately.
 *
 * @param clip     from world axes, counted from the camera, to clip space
 * @param viewport width and height in pixels
 */
public record VFXView(Vec3 position, Quaternionf rotation, Matrix4f clip, int width, int height) {
    @Nullable
    private static VFXView last;
    private static int seen;

    /** While {@code camera}'s frame is being drawn, with its projection in place. */
    static VFXView of(@Nullable Camera camera) {
        if (camera == null) {
            if (last != null && VFXScheduler.frames() - seen <= 1) return last;
            camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            if (last != null) {
                var turn = new Quaternionf(camera.rotation());
                var projection = new Matrix4f(last.clip).rotate(last.rotation);
                return new VFXView(camera.getPosition(), turn, projection.rotate(new Quaternionf(turn).conjugate()), last.width, last.height);
            }
        }
        seen = VFXScheduler.frames();
        var rotation = new Quaternionf(camera.rotation());
        var clip = new Matrix4f(RenderSystem.getProjectionMatrix()).rotate(new Quaternionf(rotation).conjugate());
        var viewport = new int[4];
        GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, viewport);
        last = new VFXView(camera.getPosition(), rotation, clip, Math.max(1, viewport[2]), Math.max(1, viewport[3]));
        return last;
    }

    public Vector3f from(Vector3d origin) {
        return new Vector3f((float) (position.x - origin.x), (float) (position.y - origin.y), (float) (position.z - origin.z));
    }

    public Matrix4f clipFrom(Vector3d origin) {
        return new Matrix4f(clip).translate(from(origin).negate());
    }

    public Vector3f forward() {
        return rotation.transform(new Vector3f(0, 0, -1));
    }

    public Vector3f up() {
        return rotation.transform(new Vector3f(0, 1, 0));
    }

    public Vector3f right() {
        return rotation.transform(new Vector3f(1, 0, 0));
    }

    /** What the height of the picture spans a block away. */
    private float span() {
        // the rotation turns this row but does not make it longer
        float scale = new Vector3f(clip.m01(), clip.m11(), clip.m21()).length();
        return scale > 1e-6f ? 2 / scale : 2;
    }

    /** From the bottom to the top, in degrees. */
    public float fov() {
        return (float) Math.toDegrees(2 * Math.atan(span() / 2));
    }

    public float aspect() {
        return (float) width / height;
    }

    /** At a distance of one block. */
    public float blocksPerPixel() {
        return span() / height;
    }
}
