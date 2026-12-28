package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The object playing an effect as a frame shows it.
 *
 * @param light packed block and sky light where it is
 * @param t     how far through its life it is
 * @param age   in ticks
 */
public record ObjectFrame(VFXPose pose, Quaternionf rotation, Vector3f scale, int light, float t, float age) {
}
