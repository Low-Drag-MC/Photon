package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorSelectorConfigurator;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.IFieldValueConfigurable;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshDataConfigurator;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.volume.IVolumeSource;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import java.util.List;

/** Each edit makes a new value: a port's own can be the default that all of them share. */
public final class SourceValueConfigurators {
    public static final float MESH_PREVIEW = 64;

    private SourceValueConfigurators() {
    }

    public static IConfigurable mesh(IFieldValueConfigurable value) {
        return IConfigurable.create(group -> group.addConfigurator(new MeshDataConfigurator("",
                () -> new MeshData((value.getValue() instanceof MeshValue mesh ? mesh : MeshValue.defaultValue()).source()),
                data -> value.setValue(new MeshValue(data.getSource())), new MeshData(), true).setPreviewSize(MESH_PREVIEW)));
    }

    public static IConfigurable volume(IFieldValueConfigurable value) {
        var source = new IVolumeSource[]{(value.getValue() instanceof VolumeValue volume ? volume : VolumeValue.defaultValue()).copy()};
        return IConfigurable.create(group -> {
            var listening = new boolean[1];
            group.addConfigurator(new ConfiguratorSelectorConfigurator<>("photon.volume_source", () -> source[0].name(), name -> {
                if (name.equals(source[0].name())) return;
                source[0] = PhotonRegistries.VOLUME_SOURCES.get(name).value().get();
                value.setValue(new VolumeValue(source[0]));
            }, "mesh_distance", true, List.copyOf(PhotonRegistries.VOLUME_SOURCES.keys()), name -> "photon.volume_source." + name,
                    (name, inner) -> {
                        source[0].buildConfigurator(inner);
                        // the same group is filled again for another source
                        if (listening[0]) return;
                        listening[0] = true;
                        inner.addEventListener(Configurator.CHANGE_EVENT, event -> value.setValue(new VolumeValue(source[0])));
                    }));
        });
    }

    public static IConfigurable look(IFieldValueConfigurable value, CompiledVFX.Shape shape) {
        var edited = (value.getValue() instanceof OutputLook look ? look : OutputLook.defaultValue()).copy();
        return IConfigurable.create(group -> {
            var rows = new ConfiguratorGroup("photon.vfx.look", false);
            rows.setTips("photon.vfx.look.tips");
            edited.buildConfigurator(rows, shape);
            rows.addEventListener(Configurator.CHANGE_EVENT, event -> value.setValue(new OutputLook(edited)));
            group.addConfigurator(rows);
        });
    }
}
