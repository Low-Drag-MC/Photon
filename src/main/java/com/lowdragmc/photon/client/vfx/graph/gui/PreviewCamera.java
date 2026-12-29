package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.ui.elements.Scene;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Keeps all of the effect in the picture, until someone looks around by themselves. */
public final class PreviewCamera {
    private static final String KEY = "camera";
    private static final View FIRST = new View(new Vector3f(0.5f, 2, 0.5f), 6, 45, 20);
    /** Far enough for most, and near enough to see something of what loses a spark to the distance. */
    private static final float NEAREST = 4, FARTHEST = 30;

    private record View(Vector3f center, float zoom, float yaw, float pitch) {
    }

    private final Scene scene;
    private boolean automatic = true;
    /** As it was left the last time. */
    private View left;
    @Nullable
    private AABB seen;

    PreviewCamera(Scene scene) {
        this.scene = scene;
        look(FIRST);
    }

    private View view() {
        return new View(new Vector3f(scene.getCenter()), scene.getZoom(), scene.getRotationYaw(), scene.getRotationPitch());
    }

    private void look(View view) {
        scene.setCenter(new Vector3f(view.center));
        scene.setZoom(view.zoom);
        scene.setCameraYawAndPitch(view.yaw, view.pitch);
        left = view();
    }

    /** Something else is played. */
    void renew() {
        seen = null;
    }

    void fit() {
        automatic = true;
        left = view();
        seen = null;
    }

    public boolean isAutomatic() {
        if (automatic && !view().equals(left)) automatic = false;
        return automatic;
    }

    /** @param effect what can be seen of it now */
    void follow(AABB effect) {
        if (!isAutomatic()) return;
        seen = seen == null ? effect : seen.minmax(effect);
        var middle = seen.getCenter().toVector3f();
        float fov = scene.getRenderer() == null ? 60 : (float) scene.getRenderer().getFov();
        float wide = scene.getContentHeight() > 0 ? Math.max(scene.getContentWidth() / scene.getContentHeight(), 0.2f) : 1;
        float half = (float) Math.max(seen.getYsize(), Math.max(seen.getXsize(), seen.getZsize()) * 1.2 / wide) / 2;
        float zoom = Mth.clamp(half / Mth.sin(fov / 2 * Mth.DEG_TO_RAD) * 1.15f + 0.5f, NEAREST, FARTHEST);
        var now = view();
        if (Math.abs(zoom - now.zoom) < 0.05f && middle.distance(now.center) < 0.05f) return;
        look(new View(now.center.lerp(middle, 0.2f), Mth.lerp(0.2f, now.zoom, zoom), now.yaw, now.pitch));
    }

    void save(CompoundTag tag) {
        if (isAutomatic()) return;
        var view = view();
        var numbers = new ListTag();
        for (float number : new float[]{view.center.x, view.center.y, view.center.z, view.zoom, view.yaw, view.pitch}) numbers.add(FloatTag.valueOf(number));
        tag.put(KEY, numbers);
    }

    void load(CompoundTag tag) {
        var numbers = tag.getList(KEY, Tag.TAG_FLOAT);
        seen = null;
        look(numbers.size() != 6 ? FIRST : new View(new Vector3f(numbers.getFloat(0), numbers.getFloat(1), numbers.getFloat(2)), numbers.getFloat(3),
                numbers.getFloat(4), numbers.getFloat(5)));
        automatic = numbers.size() != 6;
    }
}
