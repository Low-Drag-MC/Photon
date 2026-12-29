package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import java.util.function.Consumer;

/**
 * What {@link IModelSource#taken} leaves of something that goes on changing. Cannot be saved.
 *
 * @param shown what is to happen in every frame that shows it
 */
record TakenMeshSource(PhotonMesh mesh, boolean hasAtlasUV, Consumer<Moment> shown) implements IModelSource {
    TakenMeshSource(PhotonMesh mesh, boolean hasAtlasUV) {
        this(mesh, hasAtlasUV, moment -> { });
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
    public void invalidate() {
    }

    @Override
    public IModelSource copy() {
        return this;
    }
}
