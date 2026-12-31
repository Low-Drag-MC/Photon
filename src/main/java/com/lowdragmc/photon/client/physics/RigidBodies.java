package com.lowdragmc.photon.client.physics;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.compat.minebox3d.MineBoxShapes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.loading.LoadingModList;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/** The rigid bodies of a world, of which there are some only with MineBox3D installed. Without it nothing here fails. */
public final class RigidBodies {
    public static final String MOD_ID = "minebox3d";
    /** How many shapes one asks for at once. */
    public static final int MOST = 64;

    private static boolean supported = LoadingModList.get() != null && LoadingModList.get().getModFileById(MOD_ID) != null;

    private RigidBodies() {
    }

    public static boolean isSupported() {
        return supported;
    }

    /**
     * The shapes that may reach into a room, the nearest to its middle first. Sensors, the ones that stand for an entity
     * and the ground made of blocks are none of them. Client thread.
     *
     * @param ahead how much of the current tick has gone by, 1 for where it ends
     */
    public static List<RigidShape> within(@Nullable Level level, AABB room, float ahead) {
        if (!supported || level == null || !Double.isFinite(room.getSize())) return List.of();
        var shapes = new ArrayList<RigidShape>();
        try {
            MineBoxShapes.collect(level, room, ahead, shapes);
        } catch (LinkageError e) {
            Photon.LOGGER.error("This version of MineBox3D is not one Photon knows; effects go without its rigid bodies", e);
            supported = false;
            return List.of();
        }
        var middle = new Vector3d(room.minX + room.maxX, room.minY + room.maxY, room.minZ + room.maxZ).mul(0.5);
        record Near(RigidShape shape, double away) {
        }
        return shapes.stream().map(shape -> new Near(shape, shape.away(middle))).sorted(Comparator.comparingDouble(Near::away)).limit(MOST).map(Near::shape).toList();
    }
}
