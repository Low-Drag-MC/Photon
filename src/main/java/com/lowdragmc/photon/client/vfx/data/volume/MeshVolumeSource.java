package com.lowdragmc.photon.client.vfx.data.volume;

import com.google.common.collect.MapMaker;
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
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/** How far every place around a mesh is from it, below zero inside. */
@LDLRegisterClient(name = "mesh_distance", registry = "photon:volume_source")
public final class MeshVolumeSource implements IVolumeSource {
    private record Settings(int resolution, float shell) {
    }

    /** Of one mesh: a slider that is dragged asks for one after the other. */
    private static final int MOST = 6;
    // by identity: a mesh that was loaded again is another one
    private static final Map<PhotonMesh, VolumeCache> CACHES = new MapMaker().weakKeys().makeMap();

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
    public Volume get() {
        // in the pose it was built in: one that moves would never be done
        var shape = getMesh().getMesh().topology();
        if (shape.isEmpty()) return null;
        int resolution = Math.clamp(this.resolution, 8, 128);
        float shell = this.shell;
        return CACHES.computeIfAbsent(shape, mesh -> new VolumeCache(MOST))
                .get(new Settings(resolution, shell), () -> DistanceBaker.bake(shape, resolution, shell));
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        father.addConfigurator(new MeshDataConfigurator("mesh", () -> new MeshData(getMesh()), data -> mesh = data.getSource(),
                new MeshData(), true).setPreviewSize(SourceValueConfigurators.MESH_PREVIEW));
        IVolumeSource.super.buildConfigurator(father);
    }
}
