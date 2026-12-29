package com.lowdragmc.photon.client.vfx.data.points;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigSetter;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.sync.bindings.impl.SupplierDataSource;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.utils.PersistedParser;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.mojang.serialization.Codec;
import dev.vfyjxf.taffy.style.AlignItems;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Where a point cloud comes from and how it is put. */
public final class PointFile implements IConfigurable, IPersistedSerializable {
    public static final Codec<PointFile> CODEC = PersistedParser.createCodec(PointFile::new);

    @Getter
    @Configurable(name = "PointFile.file", tips = "photon.points.file.tips")
    private ResourceLocation file = Photon.id("points/azaleas.ply");
    @Getter
    @Setter
    @Configurable(name = "PointFile.zUp", tips = "photon.points.zUp.tips")
    private boolean zUp;
    /** Scans are as large as what was scanned, and anywhere. */
    @Getter
    @Setter
    @Configurable(name = "PointFile.fits", tips = "photon.points.fits.tips")
    private boolean fits = true;
    @Getter
    @Setter
    @Configurable(name = "PointFile.shuffled", tips = "photon.points.shuffled.tips")
    private boolean shuffled = true;

    public PointFile() {
    }

    public PointFile(ResourceLocation file) {
        this.file = file;
    }

    @ConfigSetter(field = "file")
    public void setFile(ResourceLocation file) {
        this.file = file;
    }

    PointClouds.Key key() {
        return new PointClouds.Key(file, zUp, fits, shuffled);
    }

    /** Never null: nothing while it is still being read, or if it could not be. */
    public PointClouds.Loaded get() {
        return PointClouds.INSTANCE.get(key());
    }

    /** How many there are, or why there are none. */
    public Component state() {
        var loaded = get();
        if (loaded.refused() != null) return loaded.refused().copy().withStyle(ChatFormatting.RED);
        return loaded == PointClouds.LOADING ? Component.translatable("photon.points.loading")
                : Component.translatable("photon.points.count", "%,d".formatted(loaded.cloud().count()));
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        IConfigurable.super.buildConfigurator(father);
        var row = new Configurator();
        row.addInlineChild(new Button().setText("photon.gui.editor.tips.select_points").setOnClick(event -> {
            var ui = event.currentElement.getModularUI();
            if (ui == null) return;
            Dialog.showFileDialog("photon.gui.editor.tips.select_points", LDLib2.getAssetsDir(), true, Dialog.suffixFilter(".ply"), picked -> {
                var location = picked == null || !picked.isFile() ? null : IModelSource.getAssetLocationFromFile(picked);
                if (location == null) return;
                setFile(location);
                PointClouds.INSTANCE.forget(location);
                row.notifyChanges();
            }).show(ui.ui.rootElement);
        }).layout(layout -> layout.alignSelf(AlignItems.CENTER)));
        var state = new Configurator();
        state.addInlineChild(new Label().bindDataSource(SupplierDataSource.of(this::state)));
        father.addConfigurators(row, state);
    }
}
