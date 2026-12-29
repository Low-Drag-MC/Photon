package com.lowdragmc.photon.client.vfx.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * What the sky shines with, for what is lit without a material of the game.
 *
 * @param towards from where most of it comes, along the world's axes
 * @param light   the light from there, 0 where there is none
 */
public record Daylight(Vector3f towards, Vector3f light, Vector3f zenith, Vector3f horizon) {

    public static Daylight of(@Nullable Level level, Vec3 eye, float partialTicks) {
        var fog = RenderSystem.getShaderFogColor();
        var horizon = new Vector3f(fog[0], fog[1], fog[2]);
        // the level of an editor's scene has no sky of its own
        if (!(level instanceof ClientLevel world)) {
            return new Daylight(new Vector3f(0.4f, 0.8f, 0.45f).normalize(), new Vector3f(1, 0.97f, 0.9f), new Vector3f(0.4f, 0.6f, 0.95f), new Vector3f(0.75f, 0.85f, 0.95f));
        }
        var sky = world.getSkyColor(eye, partialTicks);
        var zenith = new Vector3f((float) sky.x, (float) sky.y, (float) sky.z);
        if (!world.dimensionType().hasSkyLight()) return new Daylight(new Vector3f(0, 1, 0), new Vector3f(), zenith, horizon);
        float angle = world.getSunAngle(partialTicks);
        float height = Mth.cos(angle);
        boolean night = height < 0;
        float up = Math.abs(height);
        // low above the horizon it is red, and gone where the other one takes over
        var light = night ? new Vector3f(0.13f, 0.17f, 0.28f) : new Vector3f(1, 0.55f + 0.4f * Math.min(up * 2.5f, 1), 0.25f + 0.6f * Math.min(up * 2.5f, 1));
        light.mul(Mth.clamp(up * 8, 0, 1) * (1 - 0.85f * world.getRainLevel(partialTicks)));
        // the moon is across from the sun
        float side = night ? Mth.sin(angle) : -Mth.sin(angle);
        return new Daylight(new Vector3f(side, up, 0.25f).normalize(), light, zenith, horizon);
    }
}
