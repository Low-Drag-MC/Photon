package com.lowdragmc.photon.gui.editor;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.project.IProject;
import com.lowdragmc.lowdraglib2.editor.project.ProjectType;
import com.lowdragmc.lowdraglib2.editor.resource.ColorsResource;
import com.lowdragmc.lowdraglib2.editor.resource.FilePath;
import com.lowdragmc.lowdraglib2.editor.resource.Resources;
import com.lowdragmc.lowdraglib2.editor.ui.Editor;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.utils.AssetFiles;
import com.lowdragmc.photon.client.PhotonIcons;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.instance.InstanceIds;
import com.lowdragmc.photon.client.fx.instance.InstanceTags;
import com.lowdragmc.photon.client.gameobject.emitter.data.fixer.PhotonFXProjectDataFixer;
import com.lowdragmc.photon.gui.editor.resource.PhotonShaderFunctionGraphResource;
import com.lowdragmc.photon.gui.editor.resource.FullscreenShaderGraphResource;
import com.lowdragmc.photon.gui.editor.resource.RenderGraphResource;
import com.lowdragmc.photon.gui.editor.resource.CurveResource;
import com.lowdragmc.photon.gui.editor.resource.GradientResource;
import com.lowdragmc.photon.gui.editor.resource.MaterialResource;
import com.lowdragmc.photon.gui.editor.resource.MeshResource;
import com.lowdragmc.photon.gui.editor.resource.ShaderGraphResource;
import com.lowdragmc.photon.gui.editor.resource.TextureResource;
import com.lowdragmc.photon.gui.editor.resource.VFXFunctionGraphResource;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * What the FX editor has open: the {@link FX} being authored, in a project file or, as {@link FXFileType}, in the
 * {@code .fx} the game loads. Exporting it and turning {@code .fx} files back into projects live in
 * {@link FXFileActions} and {@link FXProjectConverter}.
 */
public class FXProject implements IProject {
    public static int VERSION = 10;
    public static final ProjectType TYPE = new ProjectType(PhotonIcons.PHOTON_PROJECT, "fx_project", ".fxproj", FXProject::new) {
        @Override
        public void openProject(Editor editor, File file) throws Exception {
            FXDocuments.openLoaded(editor, file);
        }

        @Override
        public void appendFileMenu(Editor editor, File file, TreeBuilder.Menu menu) {
            FXDocuments.appendOwnWindowEntry(editor, file, menu);
        }

        @Override
        public IProject loadProjectFromFile(File file) throws Exception {
            var project = (FXProject) super.loadProjectFromFile(file);
            project.markSaved(file);
            return project;
        }

        @Override
        public void saveProjectToFile(IProject project, File file) throws Exception {
            var fxProject = (FXProject) project;
            // a copy of the project is another effect: exporting it must not go over the first one's .fx
            if (fxProject.savedIn != null && !FXDocuments.isSame(fxProject.savedIn, file)) fxProject.exportFile = null;
            super.saveProjectToFile(project, file);
            fxProject.markSaved(file);
        }

        @Override
        public boolean isProjectDirty(IProject project, File file) {
            return !AssetFiles.isFile(file) || ((FXProject) project).isEdited();
        }
    };

    private final ProjectType type;
    @Getter
    private final Resources resources;
    @Getter
    private final FX fx = new FX();
    /** The fx ids this project was converted from or exported to: an FX instance leading back to one is a cycle. */
    @Getter
    private final Set<ResourceLocation> knownAs = new LinkedHashSet<>();
    /** The {@code .fx} this project was last exported to, or converted from: where exporting it again goes. */
    @Setter
    @Getter
    @Nullable
    private File exportFile;
    /**
     * The {@link #contents} as they were read or last saved, which is what edits are told by: the file itself may be
     * of an older version, or spell out less than saving it does.
     */
    @Nullable
    private CompoundTag saved;
    @Nullable
    private File savedIn;
    /** How many of the file's objects could not be read, their type not being installed: saving leaves them out. */
    @Getter
    private int unreadable;
    /** The editor showing this project, so an undo back to the moment it opened shows the objects it restores. */
    @Setter
    @Nullable
    private FXEditor editor;

    public FXProject() {
        this(TYPE);
    }

    FXProject(ProjectType type) {
        this.type = type;
        this.resources = Resources.of(
                MaterialResource.INSTANCE,
                VFXGraphResource.INSTANCE,
                VFXFunctionGraphResource.INSTANCE,
                TextureResource.INSTANCE,
                ShaderGraphResource.INSTANCE,
                PhotonShaderFunctionGraphResource.INSTANCE,
                FullscreenShaderGraphResource.INSTANCE,
                RenderGraphResource.INSTANCE,
                ColorsResource.INSTANCE,
                CurveResource.INSTANCE,
                GradientResource.INSTANCE,
                MeshResource.INSTANCE
        );
    }

    @Override
    public String getVersion() {
        return "%d.0".formatted(VERSION) ;
    }

    @Override
    public ProjectType getProjectType() {
        return type;
    }

    @Override
    public CompoundTag serializeProject(@NotNull HolderLookup.Provider provider) {
        var data = new CompoundTag();
        data.put("fx", fx.serializeNBT(provider));
        if (!knownAs.isEmpty()) {
            var ids = new ListTag();
            knownAs.forEach(id -> ids.add(StringTag.valueOf(id.toString())));
            data.put("knownAs", ids);
        }
        if (exportFile != null) {
            data.putString("exportFile", FilePath.toGameRelative(exportFile.getPath()));
        }
        return data;
    }

    @Override
    public void deserializeProject(@NotNull HolderLookup.Provider provider, @NotNull CompoundTag nbt) {
        knownAs.clear();
        var ids = nbt.getList("knownAs", Tag.TAG_STRING);
        for (int i = 0; i < ids.size(); i++) {
            var id = ResourceLocation.tryParse(ids.getString(i));
            if (id != null) knownAs.add(id);
        }
        exportFile = nbt.contains("exportFile", Tag.TAG_STRING) ? FilePath.resolveFile(nbt.getString("exportFile")) : null;
        readFx(provider, nbt.getCompound("fx"));
    }

    void readFx(HolderLookup.Provider provider, CompoundTag tag) {
        fx.deserializeNBT(provider, tag, knownAs);
        var objects = fx.getFxData().objects();
        var read = new HashSet<UUID>();
        objects.forEach(object -> read.add(object.id()));
        unreadable = (int) InstanceTags.objects(tag.getCompound("fxData")).stream()
                .map(InstanceTags::id).filter(id -> id != null && !read.contains(id)).count();
        // what opening it does anyway (FXRuntime parents every object whose parent it can't find to its root):
        // left for then, it would read as modified once it is opened
        read.add(FXRuntime.ROOT_UUID);
        for (var object : objects) {
            if (!read.contains(object.transform()._getInternalParentID())) {
                object.transform()._setInternalParentID(FXRuntime.ROOT_UUID);
            }
        }
    }

    public void addKnownAs(ResourceLocation id) {
        knownAs.add(id);
    }

    void markSaved(File file) {
        saved = contents();
        savedIn = file;
    }

    boolean isEdited() {
        return saved == null || !withoutPlayedPoses(contents()).equals(withoutPlayedPoses(saved));
    }

    /** What its file holds. */
    private CompoundTag contents() {
        var data = serializeProject(Platform.getFrozenRegistry());
        if (type == FXFileType.INSTANCE) {
            data.remove("knownAs");
            data.remove("exportFile");
        }
        return data;
    }

    /** {@code data} without the poses the timeline drives: they are where playing it left them, and no edit. */
    private CompoundTag withoutPlayedPoses(CompoundTag data) {
        var animated = fx.getFxData().animatedTransforms();
        if (animated.isEmpty()) return data;
        var copy = data.copy();
        for (var object : InstanceTags.objects(copy.getCompound("fx").getCompound("fxData"))) {
            for (var path : animated.getOrDefault(InstanceTags.id(object), Set.of())) {
                InstanceTags.transform(object).remove(path.getLast());
            }
        }
        return copy;
    }

    @Override
    public CompoundTag getMetadata() {
        var meta = IProject.super.getMetadata();
        meta.putInt("version_num", VERSION);
        return meta;
    }

    @Override
    public void deserializeNBT(@NotNull HolderLookup.Provider provider, @NotNull CompoundTag nbt) {
        // apply data fix for cross-version
        var version = Math.max(1, nbt.getCompound("meta").getInt("version_num"));
        var fixedData = PhotonFXProjectDataFixer.INSTANCE.applyFixes(version, VERSION, nbt.getCompound("data"));
        if (editor != null) {
            // an undo back to the moment the project opened restores the whole of it: when that is what it
            // already is, the objects the editor shows (and the history refers to) must stay the same ones.
            // What it was exported as since is no edit, so it is neither compared nor forgotten.
            var current = withoutPlayedPoses(withRootParents(serializeProject(provider)));
            var opened = withoutPlayedPoses(withRootParents(fixedData));
            if (opened.getCompound("fx").equals(current.getCompound("fx"))) return;
            var exportedAs = new LinkedHashSet<>(knownAs);
            var exportedTo = exportFile;
            deserializeProject(provider, fixedData);
            knownAs.addAll(exportedAs);
            exportFile = exportedTo;
            editor.showReloadedProject();
            return;
        }
        deserializeProject(provider, fixedData);
    }

    /**
     * {@code data} with every object whose parent it does not have hanging off the root, which is what opening it
     * does: a project made in code saves no parent for its top-level objects (the codec's "_NULL_"), and an object
     * anchored in an FX instance whose source is missing saves a parent nothing places.
     */
    private static CompoundTag withRootParents(CompoundTag data) {
        var copy = data.copy();
        var objects = copy.getCompound("fx").getCompound("fxData").getList("fxObjects", Tag.TAG_COMPOUND);
        var ids = new HashSet<UUID>();
        for (int i = 0; i < objects.size(); i++) {
            var id = InstanceIds.parse(objects.getCompound(i).getCompound("data").getCompound("transform").getString("id"));
            if (id != null) ids.add(id);
        }
        for (int i = 0; i < objects.size(); i++) {
            var transform = objects.getCompound(i).getCompound("data").getCompound("transform");
            var parent = InstanceIds.parse(transform.getString("_parentId"));
            if (parent == null || !ids.contains(parent)) {
                transform.putString("_parentId", FXRuntime.ROOT_UUID.toString());
            }
        }
        return copy;
    }
}
