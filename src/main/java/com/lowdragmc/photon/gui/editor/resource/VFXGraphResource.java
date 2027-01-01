package com.lowdragmc.photon.gui.editor.resource;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.ResourceInstance;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceProviderContainer;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphResource;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphResourceProviderContainer;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.IGraphReferenceResolver;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphView;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.PhotonIcons;
import com.lowdragmc.photon.client.vfx.graph.StableIds;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.group.CommonGroups;
import com.lowdragmc.photon.client.vfx.graph.gui.GraphPicture;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;

public class VFXGraphResource extends GraphResource<VFXGraph> {
    public static final VFXGraphResource INSTANCE = new VFXGraphResource();
    @Nullable
    private Consumer<IResourcePath> pathSelectListener;

    protected VFXGraphResource() {
    }

    /** Told the path of every graph clicked until the next call: a selector dialog only reports the graph itself. */
    public void setPathSelectListener(@Nullable Consumer<IResourcePath> listener) {
        pathSelectListener = listener;
    }

    /** For a list: without where it is kept, and in words where it comes with Photon. */
    public static Component nameOf(IResourcePath path) {
        var name = path.getResourceName();
        if (path.getType() == BuiltinResourceProvider.TYPE) {
            name = name.substring(name.indexOf(':') + 1);
            if (VFXPresets.isOne(name) || name.equals(CommonGroups.NAME)) return Component.translatable("photon.vfx.preset." + name);
        }
        return Component.literal(StringUtils.removeEnd(name, "." + INSTANCE.getName()));
    }

    @Override
    public void buildBuiltin(BuiltinResourceProvider<CompoundTag> provider) {
        VFXPresets.groups().get(VFXPresets.BASICS).forEach((name, graph) -> addBuiltin(provider, name, graph));
        addBuiltin(provider, CommonGroups.NAME, CommonGroups::build);
    }

    @Override
    public void buildBuiltin(ResourceInstance<CompoundTag> instance) {
        super.buildBuiltin(instance);
        VFXPresets.groups().forEach((group, graphs) -> {
            if (group.equals(VFXPresets.BASICS)) return;
            var provider = new BuiltinResourceProvider<>(group, instance);
            graphs.forEach((name, graph) -> addBuiltin(provider, name, graph));
            instance.addBuiltinProvider(provider);
        });
    }

    private void addBuiltin(BuiltinResourceProvider<CompoundTag> provider, String name, Supplier<VFXGraph> graph) {
        provider.addLazyResource(name, () -> StableIds.of(serializeGraphResource(graph.get()), name));
    }

    @Override
    public VFXGraph createGraph() {
        return new VFXGraph();
    }

    @Override
    public VFXGraph deserializeGraphResource(CompoundTag tag, @Nullable IGraphReferenceResolver resolver) {
        var graph = new VFXGraph(false);
        graph.graphModel.setReferenceResolver(resolver);
        graph.graphModel.deserializeNBT(Platform.getFrozenRegistry(), tag);
        graph.graphModel.setReferenceResolver(resolver);
        return graph;
    }

    @Override
    public Supplier<? extends GraphView> getGraphViewFactory() {
        return VFXGraphView::new;
    }

    @Override
    public ResourceProviderContainer<CompoundTag> createResourceProviderContainer(IResourceProvider<CompoundTag> provider) {
        return new GraphResourceProviderContainer<>(this, provider) {
            private final Set<IResourcePath> beingRead = new HashSet<>();
            /** What the library is to open now. */
            @Nullable
            private VFXLibrary.Editable read;

            {
                nameSupplier = path -> nameOf(path).getString();
                setUiSupplier(path -> GraphPicture.of(path, () -> provider.getResource(path)));
            }

            /** One that comes with Photon is only made now, which takes as long as reading it. */
            @Override
            protected void openGraphForEdit(ResourceProviderContainer<CompoundTag> container, IResourcePath path) {
                if (VFXProgram.waits()) {
                    super.openGraphForEdit(container, path);
                    return;
                }
                if (!beingRead.add(path)) return;
                var resolver = createReferenceResolver(container);
                CompletableFuture.supplyAsync(() -> VFXLibrary.edit(resourceProvider.getResource(path), resolver), Util.backgroundExecutor()).whenCompleteAsync((graph, problem) -> {
                    beingRead.remove(path);
                    if (problem != null) Photon.LOGGER.error("VFX graph {} does not load", path, problem);
                    // someone may have left the editor by now
                    if (graph == null || container.getEditor() == null || container.getEditor().getModularUI() == null) return;
                    VFXLibrary.adopt(graph.others());
                    read = graph;
                    try {
                        super.openGraphForEdit(container, path);
                    } finally {
                        read = null;
                    }
                }, Minecraft.getInstance());
            }

            @Override
            protected VFXGraph loadGraphForEdit(CompoundTag tag, IGraphReferenceResolver resolver) {
                return read != null && read.source() == tag ? read.graph() : super.loadGraphForEdit(tag, resolver);
            }

            @Override
            public void screenTick() {
                super.screenTick();
                if (!VFXProgram.waits()) VFXLibrary.readAhead();
            }

            @Override
            public boolean matchesSearch(IResourcePath path) {
                return super.matchesSearch(path) || resourceProvider.getResourceName(path).toLowerCase(Locale.ROOT).contains(getSearchText().toLowerCase(Locale.ROOT));
            }

            @Override
            public void selectResource(IResourcePath resourcePath) {
                super.selectResource(resourcePath);
                if (pathSelectListener != null && resourcePath != null && provider.hasResource(resourcePath)) {
                    pathSelectListener.accept(resourcePath);
                }
            }
        };
    }

    @Override
    public IGuiTexture getIcon() {
        return PhotonIcons.VFX_GRAPH;
    }

    @Override
    public String getName() {
        return "vfx_graph";
    }
}
