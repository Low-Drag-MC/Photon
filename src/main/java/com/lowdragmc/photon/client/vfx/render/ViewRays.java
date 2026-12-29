package com.lowdragmc.photon.client.vfx.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Where a pixel is looked along, in view space: {@code (ahead + x right + y up) distance + eye} for x and y from -1 to
 * 1, or {@code ahead distance + x right + y up + eye} where all rays are parallel. The distance is that along the middle
 * of the view. The projection may have turns and shifts in it, as that of the game has while the player walks.
 *
 * @param depth how a distance becomes a depth
 */
record ViewRays(Vector3f eye, Vector3f ahead, Vector3f right, Vector3f up, boolean parallel, float depthScale, float depthOffset) {

    static ViewRays current() {
        return of(RenderSystem.getProjectionMatrix());
    }

    static ViewRays of(Matrix4f projection) {
        var inverse = projection.invert(new Matrix4f());
        var center = inverse.transform(new Vector4f(0, 0, 1, 0));
        var rowW = projection.getRow(3, new Vector4f());
        var rowZ = projection.getRow(2, new Vector4f());
        if (Math.abs(center.w) < 1e-7f) {
            var near = at(inverse, 0, 0, -1);
            var ahead = at(inverse, 0, 0, 1).sub(near).normalize();
            var from = new Vector3f(near).fma(-near.dot(ahead), ahead);
            float scale = rowZ.x * ahead.x + rowZ.y * ahead.y + rowZ.z * ahead.z;
            float offset = rowZ.x * from.x + rowZ.y * from.y + rowZ.z * from.z + rowZ.w;
            return new ViewRays(from, ahead, at(inverse, 1, 0, -1).sub(near), at(inverse, 0, 1, -1).sub(near), true, scale, offset);
        }
        var eye = new Vector3f(center.x, center.y, center.z).div(center.w);
        var ahead = ray(inverse, eye, 0, 0);
        float along = (rowZ.x * rowW.x + rowZ.y * rowW.y + rowZ.z * rowW.z) / (rowW.x * rowW.x + rowW.y * rowW.y + rowW.z * rowW.z);
        return new ViewRays(eye, ahead, ray(inverse, eye, 1, 0).sub(ahead), ray(inverse, eye, 0, 1).sub(ahead), false, along, rowZ.w - along * rowW.w);
    }

    private static Vector3f at(Matrix4f inverse, float x, float y, float z) {
        var at = inverse.transform(new Vector4f(x, y, z, 1));
        return new Vector3f(at.x, at.y, at.z).div(at.w);
    }

    private static Vector3f ray(Matrix4f inverse, Vector3f eye, float x, float y) {
        var far = inverse.transform(new Vector4f(x, y, 0.5f, 1));
        // one over w is how far that is along the middle of the view
        return new Vector3f(far.x, far.y, far.z).div(far.w).sub(eye).mul(far.w);
    }

    void bind(ShaderInstance shader) {
        shader.safeGetUniform("RayEye").set(eye.x, eye.y, eye.z, parallel ? 1f : 0f);
        shader.safeGetUniform("RayAhead").set(ahead.x, ahead.y, ahead.z, depthScale);
        shader.safeGetUniform("RayRight").set(right.x, right.y, right.z, depthOffset);
        shader.safeGetUniform("RayUp").set(up);
    }
}
