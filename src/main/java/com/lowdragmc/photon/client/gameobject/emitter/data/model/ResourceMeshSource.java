package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinPath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.gui.editor.resource.MeshResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * A <b>live reference</b> to a mesh in the resource library — the mesh analog of
 * {@code UIResourceMaterial}. Resolution happens on every access (a cache-map lookup) instead of
 * latching an instance: the library's backing {@link com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData}
 * can be replaced under us (resource edits, the file watcher re-reading a changed file, pack
 * reloads), and a latched instance would silently freeze this slot on a stale object. Following the
 * canonical {@code ResourceInstance.getResource} lookup each time keeps every user of a dragged /
 * dialog-picked mesh in sync with what the resource panel shows and edits.
 */
@OnlyIn(Dist.CLIENT)
@LDLRegisterClient(name = "resource_mesh", registry = "photon:model_source")
public final class ResourceMeshSource implements IModelSource {
    @Persisted
    private IResourcePath resourcePath = new BuiltinPath("");

    public ResourceMeshSource() {
    }

    public ResourceMeshSource(IResourcePath resourcePath) {
        this.resourcePath = resourcePath;
    }

    /** Never null — an empty {@code BuiltinPath("")} round-trips to null through the path codec. */
    public IResourcePath getResourcePath() {
        if (resourcePath == null) resourcePath = new BuiltinPath("");
        return resourcePath;
    }

    /**
     * The referenced mesh's real geometry source, re-resolved from the library every call. Unwraps a
     * chain of references defensively (the UI never lets a resource reference another, so this only
     * guards against hand-edited data / cycles).
     */
    @Nullable
    private IModelSource resolveRaw() {
        var meshData = MeshResource.INSTANCE.getResourceInstance().getResource(getResourcePath());
        if (meshData == null) return null;
        var source = meshData.getSource();
        int guard = 0;
        while (source instanceof ResourceMeshSource ref && guard++ < 8) {
            var next = MeshResource.INSTANCE.getResourceInstance().getResource(ref.getResourcePath());
            if (next == null) return null;
            source = next.getSource();
        }
        return source instanceof ResourceMeshSource ? null : source;
    }

    /** How deep references may nest through multi-meshes on this thread; past it a cycle is assumed. */
    private static final ThreadLocal<int[]> DEPTH = ThreadLocal.withInitial(() -> new int[1]);
    private static final int MAX_DEPTH = 8;

    /**
     * {@code op} applied to the referenced source, or {@code fallback}. ⚠️ Every capability must forward through
     * here: a library multi-mesh can list a reference back to itself, and the depth guard cuts that loop.
     */
    @Nullable
    private <T> T forward(java.util.function.Function<IModelSource, T> op, @Nullable T fallback) {
        var depth = DEPTH.get();
        if (depth[0] >= MAX_DEPTH) return fallback;
        var source = resolveRaw();
        if (source == null) return fallback;
        depth[0]++;
        try {
            return op.apply(source);
        } finally {
            depth[0]--;
        }
    }

    @Override
    public PhotonMesh getMesh() {
        return forward(IModelSource::getMesh, PhotonMesh.EMPTY);
    }

    @Override
    public Supplier<PhotonMesh> loading() {
        return forward(IModelSource::loading, () -> PhotonMesh.EMPTY);
    }

    @Override
    public IModelSource taken(Moment moment) {
        // one that stays the same goes on being looked up
        var taken = forward(source -> {
            var now = source.taken(moment);
            return now == source ? null : now;
        }, null);
        return taken == null ? this : taken;
    }

    @Override
    public IModelSource still() {
        var still = forward(source -> {
            var now = source.still();
            return now == source ? null : now;
        }, null);
        return still == null ? this : still;
    }

    @Override
    public void shown(Moment moment) {
        forward(source -> {
            source.shown(moment);
            return null;
        }, null);
    }

    @Override
    public int texture() {
        return forward(IModelSource::texture, 0);
    }

    @Override
    public IModelSource textured() {
        var textured = forward(source -> {
            var now = source.textured();
            return now == source ? null : now;
        }, null);
        return textured == null ? this : textured;
    }

    @Override
    public void preload(PreloadContext context) {
        forward(source -> {
            source.preload(context);
            return null;
        }, null);
    }

    @Override
    public void invalidate() {
        forward(source -> {
            source.invalidate();
            return null;
        }, null);
    }

    @Override
    public boolean hasAtlasUV() {
        return Boolean.TRUE.equals(forward(IModelSource::hasAtlasUV, false));
    }

    /** A reference to an animated mesh is animated; the reference itself adds nothing either way. */
    @Override
    @Nullable
    public IDynamicMesh asDynamic() {
        return forward(IModelSource::asDynamic, null);
    }

    @Override
    @Nullable
    public MultiMeshModelSource asMultiMesh() {
        return forward(IModelSource::asMultiMesh, null);
    }

    @Override
    @Nullable
    public EntityModelSource asEntityModel() {
        return forward(IModelSource::asEntityModel, null);
    }

    /**
     * ⚠️ Every capability of the referenced source has to be forwarded, not just the geometry. Dropping
     * this one left the draw on the non-VAT shader variant with no per-particle frames uploaded, so an
     * <b>imported</b> glb — which is always wrapped in one of these — played one pose for every particle
     * while an inline source spread them correctly.
     */
    @Override
    @Nullable
    public VertexAnimation vertexAnimation() {
        return forward(IModelSource::vertexAnimation, null);
    }

    @Override
    public IModelSource copy() {
        return new ResourceMeshSource(getResourcePath());
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) return false;
        return Objects.equals(getResourcePath(), ((ResourceMeshSource) o).getResourcePath());
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getResourcePath());
    }
}
