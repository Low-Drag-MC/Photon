package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import com.google.common.base.Suppliers;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/**
 * What {@link IModelSource#taken} leaves of something that goes on changing. Cannot be saved.
 *
 * @param shown what is to happen in every frame that shows it
 */
record TakenMeshSource(PhotonMesh mesh, boolean hasAtlasUV, Consumer<Moment> shown, @Nullable ModelTexture own, Supplier<@Nullable IModelSource> withTexture) implements IModelSource {
    TakenMeshSource(PhotonMesh mesh, boolean hasAtlasUV) {
        this(mesh, hasAtlasUV, moment -> { }, null, () -> null);
    }

    TakenMeshSource(ModelTexture.Textured textured) {
        this(textured.mesh(), false, moment -> { }, textured.texture(), () -> null);
    }

    /** @param textures of each submesh of it, the lowest first */
    static TakenMeshSource of(PhotonMesh mesh, List<List<TextureLayer>> textures, Consumer<Moment> shown) {
        return new TakenMeshSource(mesh, false, shown, null, Suppliers.memoize(() -> {
            var textured = ModelTexture.of(mesh, textures);
            return new TakenMeshSource(textured.mesh().withGeometry(mesh.geometry(), null, 0), false, shown, textured.texture(), () -> null);
        }));
    }

    @Override
    public PhotonMesh getMesh() {
        return mesh;
    }

    @Override
    public void shown(Moment moment) {
        shown.accept(moment);
    }

    @Override
    public int texture() {
        return own == null ? IModelSource.super.texture() : own.id();
    }

    @Override
    public IModelSource textured() {
        var textured = withTexture.get();
        return textured == null ? this : textured;
    }

    @Override
    public void invalidate() {
    }

    @Override
    public IModelSource copy() {
        return this;
    }
}
