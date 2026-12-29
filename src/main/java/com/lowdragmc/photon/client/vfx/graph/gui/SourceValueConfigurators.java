package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.accessors.Vector4fAccessor;
import com.lowdragmc.lowdraglib2.configurator.ui.ArrayConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorSelectorConfigurator;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.IFieldValueConfigurable;
import com.lowdragmc.lowdraglib2.registry.ILDLRegisterClient;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshDataConfigurator;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.points.PointsValue;
import com.lowdragmc.photon.client.vfx.data.volume.IVolumeSource;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.joml.Vector4f;

/** Each edit makes a new value: a port's own can be the default that all of them share. */
public final class SourceValueConfigurators {
    public static final float MESH_PREVIEW = 64;

    private SourceValueConfigurators() {
    }

    public static IConfigurable mesh(IFieldValueConfigurable value) {
        var source = new IModelSource[]{(value.getValue() instanceof MeshValue mesh ? mesh : MeshValue.defaultValue()).copy()};
        return IConfigurable.create(group -> {
            group.addConfigurator(choice("photon.model_source", PhotonRegistries.MODEL_SOURCES.keys(), "json_model", () -> source[0],
                    name -> source[0] = PhotonRegistries.MODEL_SOURCES.get(name).value().get(), () -> value.setValue(new MeshValue(source[0]))));
            group.addConfigurator(new MeshDataConfigurator("", () -> new MeshData(source[0]), data -> {
                source[0] = data.getSource();
                value.setValue(new MeshValue(source[0]));
            }, new MeshData(), true).setPreviewSize(MESH_PREVIEW));
        });
    }

    /** A kind of source out of a registry, and what that kind asks for. */
    private static <S extends ILDLRegisterClient<?, ?> & IConfigurable> Configurator choice(
            String title, Collection<String> kinds, String usual, Supplier<S> source, Consumer<String> choose, Runnable changed) {
        var listening = new boolean[1];
        return new ConfiguratorSelectorConfigurator<>(title, () -> source.get().name(), name -> {
            if (name.equals(source.get().name())) return;
            choose.accept(name);
            changed.run();
        }, usual, true, List.copyOf(kinds), name -> title + "." + name, (name, inner) -> {
            source.get().buildConfigurator(inner);
            // the same group is filled again for another source
            if (listening[0]) return;
            listening[0] = true;
            inner.addEventListener(Configurator.CHANGE_EVENT, event -> changed.run());
        });
    }

    public static IConfigurable volume(IFieldValueConfigurable value) {
        var source = new IVolumeSource[]{(value.getValue() instanceof VolumeValue volume ? volume : VolumeValue.defaultValue()).copy()};
        return IConfigurable.create(group -> group.addConfigurator(choice("photon.volume_source", PhotonRegistries.VOLUME_SOURCES.keys(),
                "mesh_distance", () -> source[0], name -> source[0] = PhotonRegistries.VOLUME_SOURCES.get(name).value().get(),
                () -> value.setValue(new VolumeValue(source[0])))));
    }

    public static IConfigurable points(IFieldValueConfigurable value) {
        var file = (value.getValue() instanceof PointsValue points ? points : PointsValue.defaultValue()).copy();
        return IConfigurable.create(group -> {
            var rows = new ConfiguratorGroup("photon.points", false);
            file.buildConfigurator(rows);
            rows.addEventListener(Configurator.CHANGE_EVENT, event -> value.setValue(new PointsValue(file)));
            group.addConfigurator(rows);
        });
    }

    public static IConfigurable list(IFieldValueConfigurable value) {
        return IConfigurable.create(group -> {
            var rows = new ArrayConfiguratorGroup<>("photon.vfx.list", false,
                    // the same list can be open twice, on its node and in the inspector
                    () -> (value.getValue() instanceof ListValue list ? list : ListValue.EMPTY).items(),
                    (item, set) -> new Vector4fAccessor().create("", item, set, true, null, null), true);
            rows.setAddDefault(Vector4f::new);
            rows.setOnUpdate(edited -> value.setValue(new ListValue(edited)));
            group.addConfigurator(rows);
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
