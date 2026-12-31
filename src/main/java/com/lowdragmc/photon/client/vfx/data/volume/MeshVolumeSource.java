package com.lowdragmc.photon.client.vfx.data.volume;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshDataConfigurator;
import com.lowdragmc.photon.client.vfx.graph.gui.SourceValueConfigurators;
import lombok.Getter;
import lombok.Setter;
import org.jetbrains.annotations.Nullable;

/** How far every place around a mesh is from it, below zero inside. */
@LDLRegisterClient(name = "mesh_distance", registry = "photon:volume_source")
public final class MeshVolumeSource implements IVolumeSource {
    private record Settings(int resolution, float shell) {
    }

    /** Of one mesh: a slider that is dragged asks for one after the other. */
    private static final int MOST = 6;

    @Persisted
    private IModelSource mesh;
    @Getter
    @Setter
    @Configurable(name = "MeshVolumeSource.resolution", tips = "photon.volume_source.mesh_distance.resolution.tips")
    @ConfigNumber(range = {8, 128}, wheel = 8)
    private int resolution = 48;
    /** For a mesh that encloses nothing: how thick its surface is taken to be. */
    @Getter
    @Setter
    @Configurable(name = "MeshVolumeSource.shell", tips = "photon.volume_source.mesh_distance.shell.tips")
    @ConfigNumber(range = {0, 16}, wheel = 0.05)
    private float shell;

    public MeshVolumeSource() {
        this(new JsonModelSource());
    }

    public MeshVolumeSource(IModelSource mesh) {
        this.mesh = mesh;
    }

    public IModelSource getMesh() {
        if (mesh == null) mesh = new JsonModelSource();
        return mesh;
    }

    @Nullable
    @Override
    public MeshVolumeSource moving() {
        return getMesh().asEntityModel() != null || getMesh().asDynamic() != null ? this : null;
    }

    /** Of one that moves, in the pose it was built in. */
    @Nullable
    @Override
    public Volume get() {
        return of(getMesh().getMesh());
    }

    @Override
    public boolean isUnderWay() {
        return get() == null && volumes(getMesh().getMesh().topology()).isUnderWay(new Settings(resolution, shell));
    }

    @Nullable
    Volume of(PhotonMesh mesh) {
        var shape = mesh.topology();
        if (shape.isEmpty()) return null;
        var settings = new Settings(resolution, shell);
        return volumes(shape).get(settings, () -> DistanceBaker.bake(shape, Math.clamp(settings.resolution, 8, 128), settings.shell));
    }

    private static VolumeCache volumes(PhotonMesh topology) {
        return topology.keep(VolumeCache.class, () -> new VolumeCache(MOST));
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        father.addConfigurator(new MeshDataConfigurator("mesh", () -> new MeshData(getMesh()), data -> mesh = data.getSource(),
                new MeshData(), true).setPreviewSize(SourceValueConfigurators.MESH_PREVIEW));
        IVolumeSource.super.buildConfigurator(father);
    }
}
