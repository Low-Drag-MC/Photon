package com.lowdragmc.photon.client.vfx.smoke;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuVolume;
import com.lowdragmc.photon.client.light.DynamicLight;
import com.lowdragmc.photon.client.light.DynamicLightRenderer.Near;
import com.lowdragmc.photon.client.light.DynamicLightRenderer;
import com.lowdragmc.photon.client.vfx.compiler.KernelInterface;
import com.lowdragmc.photon.client.vfx.compiler.SmokeGlsl;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import java.nio.ByteBuffer;
import java.util.List;
import net.minecraft.client.Camera;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Which of the dynamic lights a {@link SmokeGrid} is lit by, and how strongly at each place in it. That is worked out anew
 * for each frame that shows it, with the lights where they are by then, and only while there are any.
 */
final class SmokeLamps {
    /** Of more than that the weakest are left out. */
    static final int MOST = 32;
    private static final Std140Layout LAMPS = new Std140Layout()
            // where, along the world's axes from the origin of the effect, and how far it reaches
            .addArray("ps_lampAt", GlslType.VEC4, MOST)
            // and whether it is a cone
            .addArray("ps_lampColor", GlslType.VEC4, MOST)
            // the way of a cone, and the cosine at its edge
            .addArray("ps_lampWay", GlslType.VEC4, MOST)
            // the cosine where the cone begins to fade, and one more than the number of its map
            .addArray("ps_lampMore", GlslType.VEC4, MOST)
            .add("ps_lampEye", GlslType.VEC3)
            .add("ps_lampCount", GlslType.INT)
            .add("ps_lampShadows", GlslType.INT)
            .add("ps_lampStrength", GlslType.FLOAT)
            .add("ps_lampScattering", GlslType.FLOAT)
            .add("ps_lampMapSize", GlslType.INT)
            .add("ps_lampMapsPerRow", GlslType.INT);
    private static final int BINDING = KernelInterface.FIRST_DATA_UNIFORM;

    private SmokeLamps() {
    }

    static String declare() {
        return LAMPS.declare("PS_Lamps", BINDING);
    }

    /** Has the kernel fill {@code target}. */
    static void record(CommandList commands, ComputePipeline kernel, SmokeGrid grid, List<Near> lights, GpuVolume target, VFXPose pose, @Nullable Camera camera) {
        var settings = grid.settings();
        var origin = pose.origin();
        var maps = DynamicLightRenderer.visibilityMaps();
        var place = commands.uniforms(SmokeGlsl.GRID.size(), (buffer, base) -> {
            grid.place().write(SmokeGlsl.GRID, buffer, base, pose);
            SmokeGlsl.GRID.put(buffer, base, "ps_thickness", settings.look().thickness());
        });
        var lamps = commands.uniforms(LAMPS.size(), (buffer, base) -> {
            for (int i = 0; i < lights.size(); i++) {
                put(buffer, base, i, lights.get(i).light(), pose, maps == null ? -1 : lights.get(i).map());
            }
            var eye = camera == null ? null : camera.getPosition();
            if (eye != null) LAMPS.put(buffer, base, "ps_lampEye", (float) (eye.x - origin.x), (float) (eye.y - origin.y), (float) (eye.z - origin.z));
            LAMPS.putInts(buffer, base, "ps_lampCount", lights.size());
            LAMPS.putInts(buffer, base, "ps_lampShadows", settings.lights().shadows());
            LAMPS.put(buffer, base, "ps_lampStrength", settings.lights().strength());
            LAMPS.put(buffer, base, "ps_lampScattering", settings.lights().scattering());
            LAMPS.putInts(buffer, base, "ps_lampMapSize", DynamicLightRenderer.VISIBILITY_SIZE);
            LAMPS.putInts(buffer, base, "ps_lampMapsPerRow", DynamicLightRenderer.VISIBILITY_PER_ROW);
        });
        int slot = GpuDevice.FIRST_TEXTURE_SLOT;
        var dispatch = commands.kernel(kernel).uniform(SmokeGlsl.GRID_BINDING, place).uniform(BINDING, lamps)
                .volume(slot, grid.smoke(), true).volume(slot + 1, grid.bricks(), false).volume(slot + 2, grid.solid(), false)
                .image(0, target, GpuAccess.WRITE);
        if (maps != null) dispatch.texture(slot + 3, maps);
        dispatch.dispatchIndirect(grid.groups(1));
    }

    private static void put(ByteBuffer buffer, int base, int index, DynamicLight light, VFXPose pose, int map) {
        var origin = pose.origin();
        var at = light.position;
        LAMPS.putAt(buffer, base, "ps_lampAt", index, (float) (at.x - origin.x), (float) (at.y - origin.y), (float) (at.z - origin.z), light.range);
        var way = light.direction.length() > 1e-6f ? light.direction.normalize(new Vector3f()) : new Vector3f();
        boolean cone = light.type == DynamicLight.Type.SPOT && way.lengthSquared() > 0;
        LAMPS.putAt(buffer, base, "ps_lampColor", index, light.color.x * light.intensity, light.color.y * light.intensity, light.color.z * light.intensity, cone ? 1 : 0);
        // as DynamicLightRenderer has them
        float outer = light.outerAngle >= 0.1f ? Math.min(light.outerAngle, 179f) : 0.1f, inner = light.innerAngle > 0f ? Math.min(light.innerAngle, outer - 0.05f) : 0f;
        LAMPS.putAt(buffer, base, "ps_lampWay", index, way.x, way.y, way.z, (float) Math.cos(Math.toRadians(outer)));
        LAMPS.putAt(buffer, base, "ps_lampMore", index, (float) Math.cos(Math.toRadians(inner)), map + 1, 0, 0);
    }
}
