package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.registry.ILDLRegisterClient;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.utils.PersistedParser;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3d;

import java.io.File;
import java.util.function.Supplier;

/**
 * Where a particle model's geometry comes from. The registry is the format extension point. Both the
 * mesh emission shape and the Model render mode consume sources through {@link #getMesh()}.
 *
 * <p>⚠️ Implementations must implement {@code equals}/{@code hashCode} over all mesh-affecting fields —
 * render-pass batching depends on it.</p>
 *
 * <p>Geometry that changes while it is drawn arrives through {@link DynamicMeshSource} wrapping an
 * {@link IDynamicMesh}, or from a source that is one ({@link AnimatedGltfModelSource}).</p>
 */
public interface IModelSource extends IConfigurable, IPersistedSerializable, ILDLRegisterClient<IModelSource, Supplier<IModelSource>> {
    Codec<IModelSource> CODEC = PhotonRegistries.MODEL_SOURCES.optionalCodec().dispatch(ILDLRegisterClient::getRegistryHolderOptional,
            optional -> optional.map(holder -> PersistedParser.createCodec(holder.value()).fieldOf("data"))
                    .orElseGet(() -> MapCodec.unit(JsonModelSource::new)));

    default CompoundTag serializeWrapper() {
        return (CompoundTag) CODEC.encodeStart(NbtOps.INSTANCE, this).result().orElse(new CompoundTag());
    }

    static IModelSource deserializeWrapper(Tag tag) {
        // legacy (pre-v5) renderer payload: a bare IModelRenderer compound {modelLocation: "..."}.
        // exported .fx files carry no version and bypass the project datafixer, so keep this inline.
        if (tag instanceof CompoundTag compound && !compound.contains("type")
                && compound.contains("modelLocation", Tag.TAG_STRING)) {
            return new JsonModelSource(ResourceLocation.parse(compound.getString("modelLocation")));
        }
        return CODEC.parse(NbtOps.INSTANCE, tag).result().orElseGet(JsonModelSource::new);
    }

    /**
     * Map a file under {@code .../assets/<namespace>/<path>} to a ResourceLocation keeping the
     * extension, or null when the file is outside an assets tree. Shared by every file-backed source's
     * "pick a model" dialog — the mapping is about the assets tree, not about any one format.
     */
    @Nullable
    static ResourceLocation getAssetLocationFromFile(File file) {
        String fullPath = file.getPath().replace('\\', '/');
        int assetsIndex = fullPath.indexOf("assets/");
        if (assetsIndex == -1) return null;
        String relativePath = fullPath.substring(assetsIndex + "assets/".length());
        int slashIndex = relativePath.indexOf('/');
        if (slashIndex == -1) return null;
        String location = relativePath.substring(0, slashIndex) + ":" + relativePath.substring(slashIndex + 1);
        return LDLib2.isValidResourceLocation(location) ? ResourceLocation.parse(location) : null;
    }

    /** The source's geometry via the shared cache; {@link PhotonMesh#EMPTY} when unavailable. */
    PhotonMesh getMesh();

    /** Gives {@link #getMesh()} on any thread. Asked for on the render thread, on which whatever can only be loaded there is loaded at once. */
    default Supplier<PhotonMesh> loading() {
        var mesh = getMesh();
        return () -> mesh;
    }

    /**
     * The live-geometry provider behind this source, or null when its geometry is static. How the render
     * backend learns a mesh can change under it.
     *
     * <p>⚠️ May go from non-null to null and back: an animated model whose file has not loaded yet has
     * nothing to pose.</p>
     */
    @Nullable
    default IDynamicMesh asDynamic() {
        return null;
    }

    /**
     * The baked pose table this source draws with, or null when it poses on the CPU (or not at all).
     * Non-null puts the draw on the {@code PHOTON_VAT} shader variant, where the position comes from
     * the table and every particle can be at its own frame.
     */
    @Nullable
    default VertexAnimation vertexAnimation() {
        return null;
    }

    /**
     * The weighted sub-meshes this source picks between per particle, or null for one mesh. Asked for
     * rather than tested with {@code instanceof}: a library multi-mesh reaches a renderer through a
     * {@link ResourceMeshSource}, which has to forward this like every other capability.
     */
    @Nullable
    default MultiMeshModelSource asMultiMesh() {
        return null;
    }

    /** The source this one is, or stands for, when what it looks like depends on who asks. */
    @Nullable
    default EntityModelSource asEntityModel() {
        return null;
    }

    /**
     * When and by whom a model is asked for.
     *
     * @param origin       the world position that {@code localToWorld} counts from
     * @param localToWorld from the object that is to show it
     * @param seconds      since that began
     */
    record Moment(@Nullable Level level, @Nullable Entity owner, Vector3d origin, Matrix4f localToWorld, double seconds) {
        public Vector3d place() {
            return new Vector3d(origin).add(localToWorld.m30(), localToWorld.m31(), localToWorld.m32());
        }

        /** From the world, counted from {@code from}, into the object. */
        public Matrix4f toLocal(Vector3d from) {
            var fromOrigin = new Matrix4f().translation((float) (from.x - origin.x), (float) (from.y - origin.y), (float) (from.z - origin.z));
            // an object scaled down to nothing has no inside to be put in
            return localToWorld.determinant() == 0 ? fromOrigin : localToWorld.invert(new Matrix4f()).mul(fromOrigin);
        }
    }

    /** This as it looks right then, for whoever has to keep it; itself when it looks the same to all at any time. */
    default IModelSource taken(Moment moment) {
        return this;
    }

    /** This as it stands right now, if it moves by itself: for whoever makes something of its mesh. */
    default IModelSource still() {
        return asDynamic() == null ? this : new TakenMeshSource(getMesh().still(), hasAtlasUV());
    }

    /** Of what was {@link #taken}: called in every frame that shows it. */
    default void shown(Moment moment) {
    }

    /** Report the work the first draw would otherwise wait for. Called on the render thread. */
    default void preload(PreloadContext context) {
        context.onRenderThread(() -> {
            getMesh();
            vertexAnimation();
        });
    }

    /** Drop this source's cache entry so the next {@link #getMesh()} reloads. */
    void invalidate();

    /**
     * True when vertex UVs are atlas coordinates (baked JSON models). Drives the
     * {@code shade}/{@code useBlockUV} options — meaningless for raw-UV sources.
     */
    default boolean hasAtlasUV() {
        return false;
    }

    /** The GL name of the texture the UVs are for, 0 when that is up to the material. May draw it first. */
    default int texture() {
        return hasAtlasUV() ? Minecraft.getInstance().getTextureManager().getTexture(InventoryMenu.BLOCK_ATLAS).getId() : 0;
    }

    /** The same with UVs for all that is drawn on it, for {@link #texture()}; this when it has no such thing, or has them already. */
    default IModelSource textured() {
        return this;
    }

    IModelSource copy();
}
