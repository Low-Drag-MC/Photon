package com.lowdragmc.photon.gui.editor;

import com.lowdragmc.lowdraglib2.editor.project.IProject;
import com.lowdragmc.lowdraglib2.editor.project.ProjectType;
import com.lowdragmc.lowdraglib2.editor.ui.Editor;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.utils.AssetFiles;
import com.lowdragmc.photon.client.PhotonIcons;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;

import java.io.File;
import java.util.List;

/**
 * {@code .fx} files as the editor sees them: listed in the asset browser, opened and saved as they are, convertible
 * into a project, and placeable as FX instances from their menu (or by dragging them into the hierarchy). One that is
 * only in a mod or a resource pack opens too, and is saved as a project. Not in File → New: an effect starts out as
 * a project and becomes an {@code .fx} by exporting it.
 */
public final class FXFileType extends ProjectType {
    public static final FXFileType INSTANCE = new FXFileType();

    private FXFileType() {
        super("photon.fx_file", FX.SUFFIX, FXFileType::newProject);
        this.icon = PhotonIcons.FX_FILE;
    }

    private static FXProject newProject() {
        return new FXProject(INSTANCE);
    }

    @Override
    public void openProject(Editor editor, File file) throws Exception {
        FXDocuments.openLoaded(editor, file);
    }

    @Override
    public IProject loadProjectFromFile(File file) throws Exception {
        var project = newProject();
        FXProjectConverter.readFile(file, project);
        project.markSaved(file);
        return project;
    }

    @Override
    public void saveProjectToFile(IProject project, File file) throws Exception {
        var fxProject = (FXProject) project;
        FXFileActions.writeFx(fxProject.getFx(), file);
        fxProject.markSaved(file);
        var id = FXInstanceEditing.idOf(file);
        if (id == null) return;
        fxProject.addKnownAs(id);
        FXHelper.invalidate(List.of(id));
    }

    @Override
    public boolean isProjectDirty(IProject project, File file) {
        return !AssetFiles.isFile(file) || ((FXProject) project).isEdited();
    }

    @Override
    public void appendFileMenu(Editor editor, File file, TreeBuilder.Menu menu) {
        FXDocuments.appendOwnWindowEntry(editor, file, menu);
        menu.leaf(Icons.IMPORT, "photon.convert_fx", () -> FXFileActions.convertAndOpen(editor, file));
        if (!(editor instanceof FXEditor fxEditor) || fxEditor.runtime == null) return;
        var id = FXInstanceEditing.idOf(file);
        if (id == null) {
            menu.disabledLeaf(FXInstanceEditing.isUnderFxFolder(file) ? "photon.fx_instance.add_file.invalid" : "photon.fx_instance.add_file.outside");
            return;
        }
        menu.leaf(PhotonIcons.FX_FILE, "photon.fx_instance.add_file",
                () -> fxEditor.instances.create(id, fxEditor.runtime.root.transform()));
    }
}
