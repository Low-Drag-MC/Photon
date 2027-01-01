package com.lowdragmc.photon.gui.editor.bake;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXConfig;
import com.lowdragmc.photon.client.vfx.cache.CacheFile;
import com.lowdragmc.photon.client.vfx.cache.CacheLibrary;
import com.lowdragmc.photon.client.vfx.cache.CacheRecorder;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXFileActions;
import com.lowdragmc.photon.gui.editor.FXProject;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** Records what a VFX emitter of the effect that is open does, and has it show that from then on. */
public final class CacheDialog extends UIElement {
    /** For recording, of every tick. */
    private static final long BUDGET = 30_000_000;

    private final FXEditor editor;
    private final FX fx;
    private final VFXConfig config;
    private final Runnable changed;
    private final CacheOptions options = new CacheOptions();
    private final Label state = new Label();
    private final Button record = new Button();
    @Nullable
    private CacheRecorder recorder;
    /** Where that is to be saved. */
    @Nullable
    private ResourceLocation target;
    private Component outcome = Component.empty();

    private CacheDialog(FXEditor editor, FXProject project, VFXConfig config, Runnable changed) {
        this.editor = editor;
        this.config = config;
        this.changed = changed;
        fx = project.getFx();
        options.loops = config.isLooping();
        options.length = config.getDuration();
        var file = editor.getCurrentProjectFile();
        if (file != null) options.name = FXFileActions.baseName(file, project.getSuffix());
        addClass("__cache-dialog__");
        Style.defaultPipeline(getLayout(), layout -> layout.widthPercent(100).gapAll(4));
        var rows = new ConfiguratorGroup("", false).hideTitle();
        options.buildConfigurator(rows);
        Style.defaultPipeline(state.getTextStyle(), style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        Style.defaultPipeline(state.getLayout(), layout -> layout.widthPercent(100));
        addChildren(rows, state);
        addEventListener(UIEvents.REMOVED, event -> stop());
    }

    /** @param changed told once {@code config} shows what was recorded */
    public static void show(FXEditor editor, FXProject project, VFXConfig config, Runnable changed) {
        var content = new CacheDialog(editor, project, config, changed);
        var dialog = new Dialog();
        dialog.overlay.layout(layout -> layout.width(260).maxWidthPercent(95));
        dialog.setTitle("photon.vfx.cache.dialog");
        dialog.addContent(content);
        content.record.setText("photon.vfx.cache.start_recording").setOnClick(event -> {
            if (content.recorder == null) content.ask();
            else content.stop();
        });
        dialog.addButton(content.record);
        dialog.addButton(new Button().setText("photon.vfx.cache.close").setOnClick(event -> dialog.close()));
        dialog.show(editor);
    }

    public boolean isRecording() {
        return recorder != null;
    }

    private static File file(ResourceLocation location) {
        return new File(LDLib2.getAssetsDir(), location.getNamespace() + "/" + location.getPath());
    }

    private void ask() {
        var location = options.location();
        if (!file(location).exists()) {
            begin(location);
            return;
        }
        Dialog.showCheckBox("photon.vfx.cache.record", Component.translatable("photon.vfx.cache.replace", location.toString()), replace -> {
            if (replace) begin(location);
        }).show(getModularUI());
    }

    private void begin(ResourceLocation location) {
        stop();
        target = location;
        try {
            recorder = new CacheRecorder(fx, config, editor.sceneView.effect.getSeed(), editor.sceneView.level, options.settings());
        } catch (RuntimeException e) {
            failed(e);
        }
    }

    private void stop() {
        if (recorder != null) recorder.close();
        recorder = null;
        outcome = Component.empty();
    }

    private void failed(Exception e) {
        Photon.LOGGER.error("Recording a simulation cache failed", e);
        stop();
        outcome = Component.translatable("photon.vfx.cache.failed");
    }

    @Override
    public void screenTick() {
        super.screenTick();
        if (recorder != null) advance(recorder);
        var text = recorder == null ? outcome : Component.translatable("photon.vfx.cache.recording", recorder.getFrame(),
                options.settings().frames(), "%.1f".formatted(recorder.bytes() / 1048576f));
        if (!text.equals(state.getText())) state.setText(text);
        var label = Component.translatable(recorder == null ? "photon.vfx.cache.start_recording" : "photon.vfx.cache.stop_recording");
        if (!label.equals(record.text.getText())) record.setText(label);
    }

    private void advance(CacheRecorder recorder) {
        long until = System.nanoTime() + BUDGET;
        try {
            while (!recorder.isDone() && System.nanoTime() < until) recorder.advance();
            if (!recorder.isDone()) return;
            var result = recorder.getResult();
            if (result != null) save(result, target);
            stop();
            outcome = result == null ? recorder.getProblem() : saved(recorder);
        } catch (IOException | RuntimeException e) {
            failed(e);
        }
    }

    private Component saved(CacheRecorder recorder) {
        var text = Component.translatable("photon.vfx.cache.saved", target.toString());
        if (recorder.getJumping() > 0) text.append("\n").append(Component.translatable("photon.vfx.cache.jumping", recorder.getJumping()));
        if (recorder.losesOthers()) text.append("\n").append(Component.translatable("photon.vfx.cache.loses_others"));
        return text;
    }

    private void save(SimulationCache cache, ResourceLocation location) throws IOException {
        var file = file(location).toPath();
        Files.createDirectories(file.getParent());
        // apart, so that what is there survives when this fails halfway
        var written = Files.createTempFile(file.getParent(), "recording", null);
        try {
            try (var out = Files.newOutputStream(written)) {
                CacheFile.write(cache, out);
            }
            Files.move(written, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(written);
        }
        CacheLibrary.INSTANCE.refresh(location);
        config.getCache().setFile(location);
        config.getCache().setEnable(true);
        changed.run();
    }
}
