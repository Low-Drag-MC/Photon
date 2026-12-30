package com.lowdragmc.photon.gui.editor.bake;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.editor.resource.ResourceFileImport;
import com.lowdragmc.photon.client.bake.FlipbookBaker.Sheet;
import com.lowdragmc.photon.client.bake.FlipbookBaker.View;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** What to bake, as it is set in {@link FlipbookDialog}. */
final class FlipbookSettings implements IConfigurable {
    @Configurable(name = "photon.flipbook.name", tips = "photon.flipbook.name.tips")
    String name = "flipbook";
    @Configurable(name = "photon.flipbook.columns")
    @ConfigNumber(range = {1, 32}, wheel = 1)
    int columns = 8;
    @Configurable(name = "photon.flipbook.rows")
    @ConfigNumber(range = {1, 32}, wheel = 1)
    int rows = 8;
    @Configurable(name = "photon.flipbook.resolution", tips = "photon.flipbook.resolution.tips")
    @ConfigNumber(range = {8, 2048}, wheel = 32)
    int resolution = 128;
    @Configurable(name = "photon.flipbook.motion", tips = "photon.flipbook.motion.tips")
    boolean motion;
    @Configurable(name = "photon.flipbook.start", tips = "photon.flipbook.start.tips")
    @ConfigNumber(range = {0, 12000}, wheel = 1)
    float start = 0;
    @Configurable(name = "photon.flipbook.length", tips = "photon.flipbook.length.tips")
    @ConfigNumber(range = {0.1, 12000}, wheel = 1)
    float length = 40;
    @Configurable(name = "photon.flipbook.center", tips = "photon.flipbook.center.tips")
    @ConfigNumber(range = {-256, 256}, wheel = 0.1)
    Vector3f center = new Vector3f();
    @Configurable(name = "photon.flipbook.size", tips = "photon.flipbook.size.tips")
    @ConfigNumber(range = {0.01, 256}, wheel = 0.1)
    float size = 8;
    @Configurable(name = "photon.flipbook.yaw", tips = "photon.flipbook.yaw.tips")
    @ConfigNumber(range = {-360, 360}, wheel = 5)
    float yaw = 180;
    @Configurable(name = "photon.flipbook.pitch", tips = "photon.flipbook.pitch.tips")
    @ConfigNumber(range = {-90, 90}, wheel = 5)
    float pitch = 0;

    View view() {
        return new View(new Vector3f(center), yaw, pitch, size);
    }

    void show(View view) {
        center = new Vector3f(view.center());
        size = Mth.clamp(view.size(), 0.01f, 256);
        yaw = view.yaw();
        pitch = view.pitch();
    }

    /** @param largest what a picture may have at most */
    Sheet sheet(int largest) {
        return new Sheet(columns, rows, Math.min(resolution, largest), start, length);
    }

    ResourceLocation location() {
        return ResourceLocation.fromNamespaceAndPath(ResourceFileImport.IMPORT_NAMESPACE,
                "textures/flipbook/%s_%dx%d.png".formatted(ResourceFileImport.sanitizeName(name), columns, rows));
    }
}
