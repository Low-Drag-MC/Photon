package com.lowdragmc.photon.gui.editor.resource;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphResource;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.IGraphReferenceResolver;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.SubgraphRegistry;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

/**
 * Path-routed access to the fullscreen-graph library for edit flows that run OUTSIDE its own
 * resource container — the pass-node dive-in ({@code RenderGraphView}) edits a fullscreen graph
 * from within a render-graph editor, so its saves must be written into the provider that actually
 * owns the path (builtins are read-only) and broadcast via {@link SubgraphRegistry} so every open
 * editor refreshes.
 */
@OnlyIn(Dist.CLIENT)
public final class FullscreenGraphLibrary {

    private FullscreenGraphLibrary() {}

    @Nullable
    public static CompoundTag load(IResourcePath path) {
        return FullscreenShaderGraphResource.INSTANCE.getResourceInstance().getResource(path);
    }

    /** Whether {@code path} can be written back (builtins and pack resources are read-only). */
    public static boolean isEditable(IResourcePath path) {
        return GraphLibrary.isEditable(FullscreenShaderGraphResource.INSTANCE, path);
    }

    /** Save {@code tag} back into whichever editable provider owns {@code path} + broadcast.
     *  Returns false (and logs) when the path is read-only or unowned. */
    public static boolean save(IResourcePath path, CompoundTag tag) {
        return GraphLibrary.save(FullscreenShaderGraphResource.INSTANCE, path, tag);
    }

    /**
     * Reference resolver for dive-in editing: resolves nested shader-function/fullscreen references
     * like the runtime does, and routes nested external saves into the owning library.
     */
    public static final IGraphReferenceResolver EDIT_RESOLVER = new IGraphReferenceResolver() {
        @Override
        public Graph resolve(IResourcePath refPath) {
            if (refPath == null) return null;
            var fnTag = PhotonShaderFunctionGraphResource.INSTANCE.getResourceInstance().getResource(refPath);
            if (fnTag != null) {
                var fn = PhotonShaderFunctionGraphResource.INSTANCE.createGraph();
                fn.graphModel.setReferenceResolver(this);
                fn.graphModel.deserializeNBT(Platform.getFrozenRegistry(), fnTag);
                fn.graphModel.setReferenceResolver(this);
                return fn;
            }
            var fsTag = load(refPath);
            if (fsTag != null) {
                return FullscreenShaderGraphResource.INSTANCE.deserializeGraph(fsTag, this);
            }
            return null;
        }

        @Override
        public void save(IResourcePath refPath, CompoundTag refTag) {
            if (refPath == null || refTag == null) return;
            var functions = PhotonShaderFunctionGraphResource.INSTANCE;
            if (functions.getResourceInstance().getResource(refPath) != null) GraphLibrary.save(functions, refPath, refTag);
            else FullscreenGraphLibrary.save(refPath, refTag);
        }

        @Override
        public GraphResource<?> getSourceResource() {
            return FullscreenShaderGraphResource.INSTANCE;
        }
    };
}
