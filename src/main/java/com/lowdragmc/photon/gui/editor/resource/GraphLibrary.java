package com.lowdragmc.photon.gui.editor.resource;

import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.editor.ui.Editor;
import com.lowdragmc.lowdraglib2.editor.ui.browser.FileOps;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphResource;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.SubgraphRegistry;
import com.lowdragmc.photon.Photon;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

/** Writes graphs into whichever provider of the library has them, and tells the open editors. */
@OnlyIn(Dist.CLIENT)
public final class GraphLibrary {
    private GraphLibrary() {
    }

    @Nullable
    private static IResourceProvider<CompoundTag> ownerOf(GraphResource<?> kind, @Nullable IResourcePath path) {
        if (path == null) return null;
        var library = kind.getResourceInstance();
        for (var group : List.of(library.getBuiltinProviders(), library.getCustomProviders())) {
            for (var providers : group.values()) {
                for (var provider : providers) {
                    if (provider.hasResource(path)) return provider;
                }
            }
        }
        return null;
    }

    /** False for what is built in or in a pack. */
    public static boolean isEditable(GraphResource<?> kind, @Nullable IResourcePath path) {
        var owner = ownerOf(kind, path);
        return owner != null && owner.canEdit(path);
    }

    /** @return false when it cannot be written */
    public static boolean save(GraphResource<?> kind, @Nullable IResourcePath path, @Nullable CompoundTag tag) {
        if (path == null || tag == null) return false;
        if (!isEditable(kind, path)) {
            Photon.LOGGER.warn("{} {} is read-only or gone, it was not saved", kind.getName(), path.getResourceName());
            return false;
        }
        if (!ownerOf(kind, path).addResource(path, tag)) return false;
        SubgraphRegistry.INSTANCE.notifyExternalGraphSaved(path);
        return true;
    }

    /** Shows it in {@code editor}, for reading only where it cannot be changed. */
    public static void open(GraphResource<?> kind, IResourcePath path, Editor editor) {
        var owner = ownerOf(kind, path);
        if (owner == null) return;
        var container = kind.createResourceProviderContainer(owner);
        container.setHeadless(true).setEditor(editor);
        var opens = container.getOnEdit();
        if (opens != null) opens.accept(container, path);
    }

    /** Saves a new one under {@code name}, or one like it that is free. Null when it cannot be written. */
    @Nullable
    public static IResourcePath add(IResourceProvider<CompoundTag> provider, String name, CompoundTag tag) {
        var valid = FileOps.INVALID_NAME.matcher(name).replaceAll("_");
        var path = provider.createSubPath(valid);
        for (int i = 1; provider.hasResource(path); i++) path = provider.createSubPath(valid + "_" + i);
        if (!provider.addResource(path, tag)) return null;
        SubgraphRegistry.INSTANCE.notifyExternalGraphSaved(path);
        return path;
    }
}
