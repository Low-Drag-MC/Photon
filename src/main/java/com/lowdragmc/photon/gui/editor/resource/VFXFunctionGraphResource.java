package com.lowdragmc.photon.gui.editor.resource;

import com.google.common.collect.MapMaker;
import com.lowdragmc.kilagraph.rendertype.ShaderFunctionGraph;
import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceProviderContainer;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphResource;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphResourceProviderContainer;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphView;
import com.lowdragmc.photon.client.PhotonIcons;
import com.lowdragmc.photon.client.vfx.graph.CommonFunctions;
import com.lowdragmc.photon.client.vfx.graph.StableIds;
import com.lowdragmc.photon.client.vfx.graph.VFXFunctionGraph;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;

public class VFXFunctionGraphResource extends GraphResource<VFXFunctionGraph> {
    public static final VFXFunctionGraphResource INSTANCE = new VFXFunctionGraphResource();
    /** What VFX graphs find functions in. */
    private static final List<GraphResource<? extends Graph>> KINDS = List.of(INSTANCE, PhotonShaderFunctionGraphResource.INSTANCE);

    /** By what was saved, which is another object each time. */
    private static final Map<CompoundTag, List<Output>> OUTPUTS = new MapMaker().weakKeys().makeMap();

    /** @param port the output of a call that has it */
    public record Output(String port, String name, TypeHandle type) {
    }

    protected VFXFunctionGraphResource() {
    }

    public static List<GraphResource<? extends Graph>> kinds() {
        return KINDS;
    }

    /** The library a VFX graph has the function at {@code path} from. Null when there is none. */
    @Nullable
    public static GraphResource<? extends Graph> ownerOf(IResourcePath path) {
        for (var kind : KINDS) {
            if (kind.getResourceInstance().getResource(path) != null) return kind;
        }
        return null;
    }

    /** Every function there is, by where it is. */
    public static Map<IResourcePath, GraphResource<? extends Graph>> all() {
        var all = new LinkedHashMap<IResourcePath, GraphResource<? extends Graph>>();
        for (var kind : KINDS) {
            for (var entry : kind.getResourceInstance().listAllResourceEntries()) all.put(entry.path(), kind);
        }
        return all;
    }

    /** What comes out of the function at {@code path}. */
    public static List<Output> outputsOf(IResourcePath path, GraphResource<? extends Graph> kind) {
        var tag = kind.getResourceInstance().getResource(path);
        return tag == null ? List.of() : OUTPUTS.computeIfAbsent(tag, saved -> {
            var outputs = new ArrayList<Output>();
            for (var variable : kind.deserializeGraphResource(saved, null).graphModel.getGraphVariableModels()) {
                if (variable != null && variable.isOutput()) outputs.add(new Output(variable.getUid().toString(), variable.getName(), variable.getDataTypeHandle()));
            }
            return List.copyOf(outputs);
        });
    }

    /** The library for functions like {@code graph}. Null when it is none. */
    @Nullable
    public static GraphResource<? extends Graph> kindOf(Graph graph) {
        return graph instanceof VFXFunctionGraph ? INSTANCE : graph instanceof ShaderFunctionGraph ? PhotonShaderFunctionGraphResource.INSTANCE : null;
    }

    /** What a call of it is named: without where it is kept, and the key of its name where it comes with Photon. */
    public static String nameOf(IResourcePath path, GraphResource<?> kind) {
        var name = path.getResourceName();
        if (path.getType() == BuiltinResourceProvider.TYPE) {
            name = name.substring(name.indexOf(':') + 1);
            if (kind == INSTANCE) return "photon.vfx.function." + name;
        }
        return StringUtils.removeEnd(name, "." + kind.getName());
    }

    @Override
    public void buildBuiltin(BuiltinResourceProvider<CompoundTag> provider) {
        CommonFunctions.all().forEach((name, graph) -> provider.addLazyResource(name, () -> StableIds.of(serializeGraphResource(graph.get()), "function " + name)));
    }

    @Override
    public ResourceProviderContainer<CompoundTag> createResourceProviderContainer(IResourceProvider<CompoundTag> provider) {
        return new GraphResourceProviderContainer<>(this, provider) {
            {
                nameSupplier = path -> Component.translatable(nameOf(path, VFXFunctionGraphResource.this)).getString();
            }

            @Override
            public boolean matchesSearch(IResourcePath path) {
                return super.matchesSearch(path) || resourceProvider.getResourceName(path).toLowerCase(Locale.ROOT).contains(getSearchText().toLowerCase(Locale.ROOT));
            }
        };
    }

    @Override
    public VFXFunctionGraph createGraph() {
        return new VFXFunctionGraph();
    }

    @Override
    public Supplier<? extends GraphView> getGraphViewFactory() {
        return VFXGraphView::new;
    }

    @Override
    public IGuiTexture getIcon() {
        return PhotonIcons.SHADER_GRAPH_FUNCTION;
    }

    @Override
    public String getName() {
        return "vfx_function";
    }
}
