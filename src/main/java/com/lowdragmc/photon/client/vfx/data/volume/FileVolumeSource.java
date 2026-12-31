package com.lowdragmc.photon.client.vfx.data.volume;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigSetter;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import dev.vfyjxf.taffy.style.AlignItems;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

@LDLRegisterClient(name = "volume_file", registry = "photon:volume_source")
public final class FileVolumeSource implements IVolumeSource {
    private record Key(ResourceLocation file, boolean zUp) {
    }

    @Getter
    @Configurable(name = "FileVolumeSource.file", tips = "photon.volume_source.volume_file.file.tips")
    private ResourceLocation file = Photon.id("volumes/missing.vf");
    /** What wrote it has z pointing up, as Unreal, Blender and Houdini's exporters may. */
    @Getter
    @Setter
    @Configurable(name = "FileVolumeSource.zUp", tips = "photon.volume_source.volume_file.zUp.tips")
    private boolean zUp;

    public FileVolumeSource() {
    }

    public FileVolumeSource(ResourceLocation file) {
        this.file = file;
    }

    @ConfigSetter(field = "file")
    public void setFile(ResourceLocation file) {
        this.file = file;
    }

    @Nullable
    @Override
    public Volume get() {
        var key = new Key(file, zUp);
        return VolumeCache.INSTANCE.get(key, () -> {
            try (var in = Minecraft.getInstance().getResourceManager().open(key.file)) {
                var volume = VolumeFiles.read(in.readAllBytes());
                return key.zUp ? turned(volume) : volume;
            }
        });
    }

    @Override
    public boolean isUnderWay() {
        return get() == null && VolumeCache.INSTANCE.isUnderWay(new Key(file, zUp));
    }

    /** x, y, z to x, z, -y */
    private static Volume turned(Volume from) {
        var values = new float[from.values.length];
        int i = 0;
        for (int z = 0; z < from.height; z++) {
            for (int y = 0; y < from.depth; y++) {
                for (int x = 0; x < from.width; x++) {
                    for (int c = 0; c < from.channels; c++) {
                        int own = from.channels < 3 || c == 0 || c > 2 ? c : 3 - c;
                        float value = from.get(x, from.height - 1 - z, y, own);
                        values[i++] = from.channels >= 3 && c == 2 ? -value : value;
                    }
                }
            }
        }
        return new Volume(from.width, from.depth, from.height, from.channels, values,
                new Vector3f(from.min.x, from.min.z, -from.max.y), new Vector3f(from.max.x, from.max.z, -from.min.y));
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        IVolumeSource.super.buildConfigurator(father);
        var row = new Configurator();
        row.addInlineChild(new Button().setText("photon.gui.editor.tips.select_volume").setOnClick(event -> {
            var ui = event.currentElement.getModularUI();
            if (ui == null) return;
            Dialog.showFileDialog("photon.gui.editor.tips.select_volume", LDLib2.getAssetsDir(), true,
                    Dialog.suffixFilter(".vf", ".fga"), picked -> {
                        var location = picked == null || !picked.isFile() ? null : IModelSource.getAssetLocationFromFile(picked);
                        if (location == null) return;
                        VolumeCache.INSTANCE.invalidate(new Key(location, zUp));
                        setFile(location);
                        row.notifyChanges();
                    }).show(ui.ui.rootElement);
        }).layout(layout -> layout.alignSelf(AlignItems.CENTER)));
        father.addConfigurator(row);
    }
}
