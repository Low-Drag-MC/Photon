package com.lowdragmc.photon.gui.editor;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.ui.Editor;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollerMode;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.DialogSizeStore;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.utils.AssetFiles;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXInstances;
import com.lowdragmc.photon.client.gameobject.FXInstanceObject;
import com.lowdragmc.photon.client.fx.fxpack.FXPackExporter;
import com.lowdragmc.photon.client.fx.fxpack.FXPacks;
import com.lowdragmc.photon.gui.editor.bake.FlipbookDialog;
import com.lowdragmc.photon.gui.editor.resource.ResourceDialogs;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * The FX editor's own File-menu entries. Exporting needs an open project; converting {@code .fx} definitions
 * into projects and managing {@code .fxpack} files work without one.
 */
@OnlyIn(Dist.CLIENT)
public final class FXFileActions {
    private FXFileActions() {
    }

    static void appendTo(Editor editor, TreeBuilder.Menu menu) {
        var project = editor.getCurrentProject() instanceof FXProject fxProject ? fxProject : null;
        menu.branch("ldlib.gui.editor.menu.export", export -> {
            if (project == null) {
                export.disabledLeaf("photon.export_fx");
                export.disabledLeaf("photon.export_fxpack");
                export.disabledLeaf("photon.export_flipbook");
                return;
            }
            if (project.getExportFile() != null && project.getProjectType() == FXProject.TYPE) {
                export.leaf(Icons.EXPORT, Component.translatable("photon.export_fx.again", project.getExportFile().getName())
                                .append(editor.getKeymap().shortcutHint(PhotonEditorActions.EXPORT_FX)),
                        () -> exportFx(editor, project, project.getExportFile()));
            }
            // plain .fx: pure definition data (references only) — usable wherever the
            // referenced resources already exist (this machine, a mod jar, an .fxpack)
            export.leaf("photon.export_fx", () -> showExportFxDialog(editor, project));
            // .fxpack: a resource-pack zip carrying the fx plus everything it references —
            // the self-contained distribution format (additive: exports into the same pack
            // accumulate, shared resources are stored once)
            export.leaf("photon.export_fxpack", () -> showExportFxPackDialog(editor, project));
            if (editor instanceof FXEditor fxEditor) export.leaf("photon.export_flipbook", () -> FlipbookDialog.show(fxEditor, project));
        });
        if (project != null && project.getProjectType() == FXFileType.INSTANCE) {
            menu.leaf(Icons.SAVE, "photon.fx_file.save_as_project", () -> saveAsProject(editor, project, null));
        }
        menu.leaf(Icons.IMPORT, "photon.convert_fx", () -> showConvertFxDialog(editor));
        menu.leaf(Icons.FOLDER, "photon.manage_fxpack", () -> showManageFxPackDialog(editor));
    }

    // ---- export ------------------------------------------------------------------------------------

    /**
     * Exports the open project to the {@code .fx} it went to last, asking where the first time.
     *
     * @return whether there was a project to export
     */
    static boolean exportFxAgain(Editor editor) {
        if (!(editor.getCurrentProject() instanceof FXProject project) || project.getProjectType() != FXProject.TYPE) return false;
        if (project.getExportFile() == null) {
            showExportFxDialog(editor, project);
        } else {
            exportFx(editor, project, project.getExportFile());
        }
        return true;
    }

    private static void showExportFxDialog(Editor editor, FXProject project) {
        Dialog.showFileDialog("ldlib.gui.editor.tips.save_as", new File(LDLib2.getAssetsDir(), "%s/fx/".formatted(Photon.MOD_ID)), false,
                Dialog.suffixFilter(FX.SUFFIX), file -> {
                    if (file == null || file.isDirectory()) return;
                    exportFx(editor, project, withSuffix(file, FX.SUFFIX));
                }).show(editor);
    }

    private static void exportFx(Editor editor, FXProject project, File target) {
        var id = FXInstanceEditing.idOf(target);
        if (id != null && refuseCycle(editor, project, id)) return;
        var showing = FXDocuments.showing(target);
        if (showing != null && showing != editor && showing.isCurrentProjectDirty()) {
            Dialog.showCheckBox("photon.export_fx", Component.translatable("photon.export_fx.open_edited", target.getName()), replace -> {
                if (replace) writeExport(editor, project, target, id);
            }).show(editor);
            return;
        }
        writeExport(editor, project, target, id);
    }

    private static void writeExport(Editor editor, FXProject project, File target, @Nullable ResourceLocation id) {
        try {
            writeFx(project.getFx(), target);
        } catch (Exception e) {
            Photon.LOGGER.error("Failed to export fx to {}", target, e);
            showError(editor, "photon.export_fx", e);
            return;
        }
        project.setExportFile(target);
        if (id != null) {
            project.addKnownAs(id);
            FXHelper.invalidate(List.of(id));
        }
        if (project.getProjectType() == FXFileType.INSTANCE && FXDocuments.isSame(editor.getCurrentProjectFile(), target)) {
            project.markSaved(target);
        }
        showWritten(editor, target);
        Dialog.showNotification(Component.translatable("photon.export_fx.done", target.getName()).getString(), 2).show(editor);
    }

    /** {@code file} was written by {@code by}: an editor that has it open would show, and save over it, what it held before. */
    static void showWritten(Editor by, File file) {
        try {
            FXDocuments.showWritten(by, file);
        } catch (Exception e) {
            Photon.LOGGER.error("Failed to open {} again", file, e);
        }
    }

    static void writeFx(FX fx, File target) throws IOException {
        var tag = fx.serializeNBT(Platform.getFrozenRegistry());
        // the format version, so FXHelper can run the datafixer on future loads
        tag.putInt("version", FXProject.VERSION);
        Files.createDirectories(target.getAbsoluteFile().getParentFile().toPath());
        NbtIo.writeCompressed(tag, target.toPath());
    }

    private static void showExportFxPackDialog(Editor editor, FXProject project) {
        var fx = project.getFx();
        Dialog.showFileDialog("ldlib.gui.editor.tips.save_as", FXPacks.getFxPacksDir(), false,
                Dialog.suffixFilter(FXPacks.SUFFIX), file -> {
                    if (file == null || file.isDirectory()) return;
                    var packFile = withSuffix(file, FXPacks.SUFFIX);
                    // the fx's id becomes <packname>:<name>
                    var projectFile = editor.getCurrentProjectFile();
                    var defaultName = projectFile != null ? baseName(projectFile, project.getSuffix()) : "effect";
                    Dialog.stringEditorDialog("photon.export_fxpack.fx_name", defaultName, null,
                            name -> exportIntoFxPack(editor, project, packFile, name)).show(editor);
                }).show(editor);
    }

    private static void exportIntoFxPack(Editor editor, FXProject project, File packFile, String fxName) {
        var fx = project.getFx();
        var namespace = baseName(packFile, FXPacks.SUFFIX);
        var fxId = FXPackExporter.fxId(namespace, fxName);
        if (refuseCycle(editor, project, fxId)) return;
        FXPackExporter.Result result;
        try {
            result = FXPackExporter.exportInto(packFile, namespace, fxName, fx, Platform.getFrozenRegistry());
        } catch (Exception e) {
            Photon.LOGGER.error("Failed to export fx into {}", packFile, e);
            showError(editor, "photon.export_fxpack", e);
            return;
        }
        result.warnings().forEach(warning -> Photon.LOGGER.warn("fxpack export: {}", warning));
        project.addKnownAs(result.fxId());
        Photon.LOGGER.info("Exported fx '{}' into {} ({} files)", result.fxId(), packFile, result.fileCount());
        Component message = Component.translatable("photon.fxpack.exported", result.fxId().toString(), packFile.getName());
        if (!result.warnings().isEmpty()) {
            message = join(message, Component.translatable("photon.fxpack.warnings", result.warnings().size()));
        }
        reportResolution(editor, packFile, result.fxId(), message);
    }

    /** Tells the author what playing the fx in game loads now, and offers the reload a pack new to the game needs. */
    private static void reportResolution(Editor editor, File packFile, ResourceLocation fxId, Component message) {
        if (!FXPacks.isLoadable(packFile)) {
            notify(editor, "photon.export_fxpack", join(message, Component.translatable("photon.fxpack.not_loadable")));
            return;
        }
        var resolution = FXPacks.resolve(packFile, fxId);
        switch (resolution.status()) {
            case LIVE -> notify(editor, "photon.export_fxpack", join(message, Component.translatable("photon.fxpack.live")));
            case SHADOWED -> notify(editor, "photon.export_fxpack",
                    join(message, Component.translatable("photon.fxpack.shadowed", resolution.sourcePackId())));
            case NOT_MOUNTED -> Dialog.showCheckBox("photon.export_fxpack",
                    join(message, Component.translatable("photon.fxpack.not_mounted")), reload -> {
                        if (reload) {
                            Minecraft.getInstance().reloadResourcePacks();
                        }
                    }).show(editor);
        }
    }

    // ---- conversion --------------------------------------------------------------------------------

    private static void showConvertFxDialog(Editor editor) {
        var fxDir = new File(LDLib2.getAssetsDir(), Photon.MOD_ID + "/fx");
        Dialog.showFileDialog("photon.convert_fx", Platform.getGamePath().toFile(), true,
                fxDir.isDirectory() ? fxDir : LDLib2.getAssetsDir(), Dialog.suffixFilter(FX.SUFFIX), file -> {
                    if (file == null || !AssetFiles.isFile(file)) return;
                    convertAndOpen(editor, file);
                }).show(editor);
    }

    /**
     * Saves the open {@code .fx}, edits included, as a project and goes on with that one.
     *
     * @param onFinish runs once the project is saved and open
     */
    static void saveAsProject(Editor editor, FXProject open, @Nullable Runnable onFinish) {
        var fxFile = editor.getCurrentProjectFile();
        if (fxFile == null) return;
        pickProjectFile(editor, "photon.fx_file.save_as_project", baseName(fxFile, FX.SUFFIX), projectFile -> {
            var converted = convert(editor, projectFile, () -> FXProjectConverter.convertOpen(open, fxFile, projectFile));
            if (converted == null) return;
            closeReplaced(projectFile);
            // its edits are in the project now
            editor.closeCurrentProject(false, null);
            showConverted(editor, converted, projectFile);
            if (onFinish != null) onFinish.run();
        });
    }

    /** The project's file was replaced on purpose: offering to save the one open from it over that would undo it. */
    private static void closeReplaced(File projectFile) {
        var showing = FXDocuments.showing(projectFile);
        if (showing != null) showing.closeCurrentProject(false, null);
    }

    /** Where a copy of an effect the packs hold may be written: a file of that name that is not taken. */
    static File copyOf(File fxFile) {
        return freeFile(new File(LDLib2.getAssetsDir(), "%s/fx".formatted(Photon.MOD_ID)), baseName(fxFile, FX.SUFFIX), FX.SUFFIX);
    }

    private static File freeFile(File directory, String name, String suffix) {
        var file = new File(directory, name + suffix);
        for (int i = 1; AssetFiles.exists(file); i++) {
            file = new File(directory, name + "_" + i + suffix);
        }
        return file;
    }

    /** Asks where a converted project goes, confirming before it replaces an existing file. */
    private static void pickProjectFile(Editor editor, String title, String name, Consumer<File> onPicked) {
        var root = LDLib2.getAssetsDir();
        var suffix = FXProject.TYPE.getSuffix();
        Dialog.showFileDialog(title, root, false, freeFile(root, name, suffix), Dialog.suffixFilter(suffix), file -> {
            if (file == null || file.isDirectory()) return;
            var projectFile = withSuffix(file, suffix);
            var showing = FXDocuments.showing(projectFile);
            var edited = showing != null && showing.isCurrentProjectDirty();
            if (!projectFile.exists() && !edited) {
                onPicked.accept(projectFile);
                return;
            }
            Dialog.showCheckBox("photon.convert_fx", Component.translatable(edited
                            ? "photon.convert_fx.overwrite_edited" : "photon.convert_fx.overwrite", projectFile.getName()),
                    overwrite -> {
                        if (overwrite) {
                            onPicked.accept(projectFile);
                        }
                    }).show(editor);
        }).show(editor);
    }

    @FunctionalInterface
    private interface Conversion {
        FXProjectConverter.Result run() throws Exception;
    }

    /** Converts and opens the project: in {@code editor} when it is an FX editor, in a tab beside it otherwise. */
    private static void openConverted(Editor editor, File projectFile, Conversion conversion) {
        var result = convert(editor, projectFile, conversion);
        if (result == null) return;
        closeReplaced(projectFile);
        showConverted(editor, result, projectFile);
    }

    @Nullable
    private static FXProjectConverter.Result convert(Editor editor, File projectFile, Conversion conversion) {
        try {
            var result = conversion.run();
            result.warnings().forEach(warning -> Photon.LOGGER.warn("fx conversion: {}", warning));
            return result;
        } catch (Exception e) {
            Photon.LOGGER.error("Failed to convert fx into {}", projectFile, e);
            showError(editor, "photon.convert_fx", e);
            return null;
        }
    }

    private static void showConverted(Editor editor, FXProjectConverter.Result result, File projectFile) {
        FXDocuments.load(editor, result.project(), projectFile);
        if (!result.warnings().isEmpty()) {
            notify(editor, "photon.convert_fx", Component.translatable("photon.convert_fx.missing", result.warnings().size()));
        }
    }

    // ---- pack management ---------------------------------------------------------------------------

    private static void showManageFxPackDialog(Editor editor) {
        Dialog.showFileDialog("photon.manage_fxpack", FXPacks.getFxPacksDir(), true,
                Dialog.suffixFilter(FXPacks.SUFFIX), file -> {
                    if (file != null && file.isFile()) {
                        showFxPackContents(editor, file);
                    }
                }).show(editor);
    }

    private static final String PACK_CONTENTS_SIZE_KEY = "photon.manage_fxpack.contents";
    private static final float PACK_CONTENTS_WIDTH = 360;
    private static final float PACK_CONTENTS_HEIGHT = 240;

    /** A pack's effects, each one convertible into a project or removable from the pack. */
    private static void showFxPackContents(Editor editor, File packFile) {
        var fxIds = listFx(editor, packFile);
        if (fxIds == null) return;
        var remembered = DialogSizeStore.get(PACK_CONTENTS_SIZE_KEY);
        var width = remembered != null ? remembered.x : PACK_CONTENTS_WIDTH;
        var height = remembered != null ? remembered.y : PACK_CONTENTS_HEIGHT;
        var dialog = new Dialog().windowMode(
                editor.getPositionX() + Math.max(0, (editor.getSizeWidth() - width) / 2f),
                editor.getPositionY() + Math.max(0, (editor.getSizeHeight() - height) / 2f),
                width, height).rememberSize(PACK_CONTENTS_SIZE_KEY);
        dialog.setTitle(packFile.getName());
        var notices = new UIElement().layout(layout -> {
            layout.widthPercent(100);
            layout.gapAll(2);
        });
        var list = new ScrollerView();
        list.scrollerStyle(style -> style.mode(ScrollerMode.VERTICAL));
        list.layout(layout -> {
            layout.widthPercent(100);
            layout.flex(1);
        });
        var contents = new PackContents(editor, dialog, packFile, notices, list);
        contents.fill(fxIds);
        dialog.addContent(notices);
        dialog.addContent(list);
        dialog.addButton(new Button().setOnClick(e -> dialog.close())
                .setText("ldlib.gui.tips.confirm").addClass("__confirm-button__"));
        dialog.show(editor);
    }

    @Nullable
    private static List<ResourceLocation> listFx(Editor editor, File packFile) {
        try {
            // zip order is arbitrary; a long list has to be scannable
            return FXPacks.listFx(packFile).stream().sorted(Comparator.comparing(ResourceLocation::toString)).toList();
        } catch (Exception e) {
            Photon.LOGGER.error("Failed to read fx pack {}", packFile, e);
            showError(editor, "photon.manage_fxpack", e);
            return null;
        }
    }

    private record PackContents(Editor editor, Dialog dialog, File packFile, UIElement notices, ScrollerView list) {
        void fill(List<ResourceLocation> fxIds) {
            notices.clearAllChildren();
            if (!FXPacks.isLoadable(packFile)) {
                notices.addChild(wrappedLabel(Component.translatable("photon.fxpack.not_loadable")));
            } else if (!FXPacks.isMounted(packFile)) {
                notices.addChildren(wrappedLabel(Component.translatable("photon.manage_fxpack.not_mounted")),
                        new Button().setText("photon.fxpack.reload").setOnClick(e -> {
                            dialog.close();
                            Minecraft.getInstance().reloadResourcePacks();
                        }));
            }
            notices.setDisplay(!notices.getChildren().isEmpty());
            list.clearAllScrollViewChildren();
            if (fxIds.isEmpty()) {
                list.addScrollViewChild(new Label().setText("photon.manage_fxpack.empty"));
            }
            for (var fxId : fxIds) {
                list.addScrollViewChild(row(fxId));
            }
        }

        private UIElement row(ResourceLocation fxId) {
            var row = new UIElement().layout(layout -> {
                layout.widthPercent(100);
                layout.flexDirection(FlexDirection.ROW);
                layout.alignItems(AlignItems.CENTER);
                layout.gapAll(4);
            });
            var name = fxId.getPath().substring(fxId.getPath().lastIndexOf('/') + 1);
            // a long id is cut at the buttons, rolls while hovered and reads whole in the tooltip
            var label = new Label().setText(fxId.toString())
                    .textStyle(style -> style.textWrap(TextWrap.HOVER_ROLL))
                    .layout(layout -> layout.flex(1).minWidth(0));
            label.setOverflowVisible(false);
            label.style(style -> style.tooltips(Component.literal(fxId.toString())));
            return row.addChildren(label,
                    ResourceDialogs.iconButton(Icons.IMPORT, "photon.manage_fxpack.convert", e ->
                            pickProjectFile(editor, "photon.convert_fx.save_as", name, projectFile -> {
                                dialog.close();
                                openConverted(editor, projectFile,
                                        () -> FXProjectConverter.convertPacked(packFile, fxId, projectFile));
                            })),
                    ResourceDialogs.iconButton(Icons.DELETE, "photon.manage_fxpack.remove", e -> confirmRemove(fxId)));
        }

        private void confirmRemove(ResourceLocation fxId) {
            Dialog.showCheckBox("photon.manage_fxpack", Component.translatable("photon.manage_fxpack.remove_confirm", fxId.toString()),
                    remove -> {
                        if (!remove) return;
                        try {
                            // garbage-collects the resources nothing else in the pack uses
                            FXPacks.removeFx(packFile, fxId);
                        } catch (Exception e) {
                            Photon.LOGGER.error("Failed to remove {} from {}", fxId, packFile, e);
                            showError(editor, "photon.manage_fxpack", e);
                            return;
                        }
                        var fxIds = listFx(editor, packFile);
                        if (fxIds == null) {
                            dialog.close();
                            return;
                        }
                        // refilled in place: the window keeps its position, size and scroll
                        fill(fxIds);
                        dialog.focus();
                    }).show(editor);
        }
    }

    // ---- helpers -----------------------------------------------------------------------------------

    private static void showError(Editor editor, String title, Exception e) {
        notify(editor, title, e instanceof FXPacks.PackInUseException
                ? Component.translatable("photon.fxpack.in_use")
                : Component.translatable("photon.fxpack.failed", String.valueOf(e.getMessage())));
    }

    /**
     * Whether exporting {@code project} as {@code id} would make one of its FX instances place it inside
     * itself; if so the author is told through which effect.
     */
    static boolean refuseCycle(Editor editor, FXProject project, ResourceLocation id) {
        var through = cycleThrough(project, id);
        if (through == null) return false;
        notify(editor, "photon.fx_instance", Component.translatable("photon.fx_instance.export_cycle", id.toString(), through.toString()));
        return true;
    }

    /** The effect through which {@code project} exported as {@code id} would place itself, or null. */
    @Nullable
    public static ResourceLocation cycleThrough(FXProject project, ResourceLocation id) {
        for (var object : project.getFx().getFxData().objects()) {
            if (!(object instanceof FXInstanceObject instance) || instance.getFx() == null) continue;
            if (instance.getFx().equals(id)) return id;
            for (var placed : FXInstances.templates().closure(instance.getFx())) {
                if (placed.equals(id)) return instance.getFx();
            }
        }
        return null;
    }

    /** Opens the {@code .fx} an fx id names, wherever it is: an assets folder, a mod or a resource pack. */
    public static void openSource(Editor editor, @Nullable ResourceLocation fx) {
        if (fx == null) return;
        var file = FXHelper.fileOf(fx);
        if (!AssetFiles.isFile(file)) {
            notify(editor, "photon.fx_file", Component.translatable("photon.fx_file.not_found", fx.toString()));
            return;
        }
        FXDocuments.open(editor, file);
    }

    static void convertAndOpen(Editor editor, File file) {
        pickProjectFile(editor, "photon.convert_fx.save_as", baseName(file, FX.SUFFIX), projectFile -> openConverted(editor, projectFile, () -> {
            // open somewhere, it is converted as it is seen there
            var showing = FXDocuments.showing(file);
            return showing != null && showing.getCurrentProject() instanceof FXProject open
                    ? FXProjectConverter.convertOpen(open, file, projectFile)
                    : FXProjectConverter.convertFile(file, projectFile);
        }));
    }

    /** An {@code .fx} outside an assets folder's {@code <namespace>/fx/} has no id an effect can load it by. */
    public static void notifyOutsideAssets(Editor editor, File file) {
        notify(editor, "photon.fx_instance", Component.translatable(FXInstanceEditing.isUnderFxFolder(file)
                ? "photon.fx_instance.add_file.invalid_named" : "photon.fx_instance.add_file.outside_named", file.getName()));
    }

    static void notify(Editor editor, String title, Component message) {
        var dialog = new Dialog();
        dialog.setTitle(title);
        dialog.addContent(wrappedLabel(message));
        dialog.addButton(new Button().setOnClick(e -> dialog.close())
                .setText("ldlib.gui.tips.confirm").addClass("__confirm-button__"));
        dialog.show(editor);
    }

    /** Two sentences as one message, spaced the way the language spaces sentences. */
    private static Component join(Component first, Component second) {
        return Component.translatable("photon.fxpack.join", first, second);
    }

    private static UIElement wrappedLabel(Component text) {
        return new Label().textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true))
                .setText(text).layout(layout -> layout.widthPercent(100));
    }

    private static File withSuffix(File file, String suffix) {
        return file.getName().endsWith(suffix) ? file : new File(file.getParentFile(), file.getName() + suffix);
    }

    public static String baseName(File file, String suffix) {
        var name = file.getName();
        return name.endsWith(suffix) ? name.substring(0, name.length() - suffix.length()) : name;
    }
}
