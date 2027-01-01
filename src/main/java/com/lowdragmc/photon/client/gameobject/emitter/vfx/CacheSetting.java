package com.lowdragmc.photon.client.gameobject.emitter.vfx;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.ToggleGroup;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.cache.CacheFile;
import com.lowdragmc.photon.client.vfx.cache.CacheLibrary;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.bake.CacheDialog;
import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.FlexDirection;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Shows a simulation cache instead of running the simulation. */
public class CacheSetting extends ToggleGroup {
    private static final ResourceLocation NONE = Photon.id("vfx_cache/none" + CacheFile.SUFFIX);

    private final VFXConfig config;
    @Getter
    @Setter
    @Configurable(name = "VFXConfig.cache.file", tips = "photon.vfx.config.cache.file")
    protected ResourceLocation file = NONE;

    CacheSetting(VFXConfig config) {
        this.config = config;
    }

    /** Switched off, it keeps what was recorded. */
    @Override
    public boolean skipDisableSerialize() {
        return file == null || file.equals(NONE);
    }

    @Override
    public void deserializeNBT(HolderLookup.@NotNull Provider provider, @NotNull CompoundTag tag) {
        // one that is switched off is only read if there is a file
        var saved = tag.contains("file") ? ResourceLocation.tryParse(tag.getString("file")) : null;
        file = saved == null ? NONE : saved;
        super.deserializeNBT(provider, tag);
    }

    /** Keeps what was preloaded, however long it takes until it is played. */
    @Nullable
    private CacheLibrary.Loaded warm;

    boolean isReady() {
        return !enable || file == null || !CacheLibrary.INSTANCE.isReading(file);
    }

    /** Null when it is to be simulated: because that is what is set, or because the file is not there. */
    @Nullable
    CacheLibrary.Loaded load() {
        return enable && file != null ? CacheLibrary.INSTANCE.get(file) : null;
    }

    void preload() {
        var loaded = warm = load();
        var device = loaded == null ? null : GpuDevice.get();
        if (device != null) loaded.cache().tracks().forEach(track -> loaded.buffer(device, track));
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        super.buildConfigurator(father);
        var buttons = new Configurator();
        var record = new Button().setText("photon.vfx.cache.record").setOnClick(event -> {
            var editor = event.currentElement.getFirstAncestorOfType(FXEditor.class);
            if (editor != null && editor.getCurrentProject() instanceof FXProject project) {
                CacheDialog.show(editor, project, config, buttons::notifyChanges);
            }
        });
        record.style(style -> style.tooltips("photon.vfx.cache.record.tips"));
        var select = new Button().setText("photon.vfx.cache.select").setOnClick(event -> {
            var ui = event.currentElement.getModularUI();
            if (ui == null) return;
            Dialog.showFileDialog("photon.vfx.cache.select", LDLib2.getAssetsDir(), true, Dialog.suffixFilter(CacheFile.SUFFIX), picked -> {
                var location = picked == null || !picked.isFile() ? null : IModelSource.getAssetLocationFromFile(picked);
                if (location == null) return;
                CacheLibrary.INSTANCE.refresh(location);
                setFile(location);
                buttons.notifyChanges();
            }).show(ui.ui.rootElement);
        });
        var row = new UIElement().addChildren(record, select);
        Style.defaultPipeline(row.getLayout(), layout -> layout.flexDirection(FlexDirection.ROW).justifyContent(AlignContent.CENTER).gapAll(2));
        buttons.addInlineChild(row);
        var state = new Label();
        Style.defaultPipeline(state.getTextStyle(), style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        Style.defaultPipeline(state.getLayout(), layout -> layout.widthPercent(100));
        var facts = new Configurator().addInlineChild(state);
        Runnable show = () -> {
            var text = describe();
            if (!text.equals(state.getText())) state.setText(text);
        };
        show.run();
        facts.addEventListener(UIEvents.TICK, event -> show.run());
        father.addConfigurators(buttons, facts);
    }

    private Component describe() {
        if (file == null || file.equals(NONE)) return Component.translatable("photon.vfx.cache.none");
        if (CacheLibrary.INSTANCE.isReading(file)) return Component.translatable("photon.points.loading");
        var loaded = CacheLibrary.INSTANCE.get(file);
        if (loaded == null) return Component.translatable("photon.vfx.cache.missing");
        var cache = loaded.cache();
        var text = Component.translatable(cache.loops() ? "photon.vfx.cache.facts.loop" : "photon.vfx.cache.facts", "%.1f".formatted(cache.duration()),
                "%.0f".formatted(cache.rate()), cache.tracks().stream().mapToInt(SimulationCache.Track::most).sum(), "%.1f".formatted(cache.bytes() / 1048576f));
        var entry = VFXPrograms.get(config.getGraph());
        if (entry != null && entry.program().problems().isEmpty() && cache.graph() != SimulationCache.fingerprint(entry.program().compiled())) {
            text.append("\n").append(Component.translatable("photon.vfx.cache.outdated"));
        }
        return text;
    }
}
