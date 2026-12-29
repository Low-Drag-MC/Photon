package com.lowdragmc.photon.gui.editor.resource;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceProviderContainer;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import java.util.Locale;
import net.minecraft.network.chat.Component;

/** Shows what is in the {@link MaterialLibrary} under a name in the reader's language, and finds it by its own name as well. */
class LibraryContainer<T> extends ResourceProviderContainer<T> {
    LibraryContainer(IResourceProvider<T> provider, String names) {
        super(provider);
        if (provider.getType() != BuiltinResourceProvider.TYPE || !MaterialLibrary.materials().containsKey(provider.getName())) return;
        nameSupplier = path -> {
            var name = provider.getResourceName(path);
            return Component.translatableWithFallback(names + name, name).getString();
        };
    }

    @Override
    public boolean matchesSearch(IResourcePath path) {
        return super.matchesSearch(path) || resourceProvider.getResourceName(path).toLowerCase(Locale.ROOT).contains(getSearchText().toLowerCase(Locale.ROOT));
    }
}
