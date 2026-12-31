package com.lowdragmc.photon.client.vfx.render;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Who an output is made ready for: the camera, or a light that sees the shadows of it. */
public record Eye(Vec3 position, Quaternionf rotation) {
}
