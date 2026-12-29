package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.accessors.Vector4fAccessor;
import com.lowdragmc.lowdraglib2.configurator.ui.ArrayConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorSelectorConfigurator;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.IFieldValueConfigurable;
import com.lowdragmc.lowdraglib2.registry.ILDLRegisterClient;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshDataConfigurator;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.EventReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.Reactions;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.points.PointsValue;
import com.lowdragmc.photon.client.vfx.data.volume.IVolumeSource;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;
import org.joml.Vector4f;

/** Each edit makes a new value: a port's own can be the default that all of them share. */
public final class SourceValueConfigurators {
    public static final float MESH_PREVIEW = 64;

    private SourceValueConfigurators() {
    }

    /**
     * The object that rows edit. One value can have rows in more than one place, on its node and in the inspector: when
     * it is changed elsewhere this becomes another object.
     */
    private static final class Edited<T> {
        private final IFieldValueConfigurable value;
        private final Function<Object, T> read;
        private final Function<T, Object> write;
        private Object known;
        private T object;

        private Edited(IFieldValueConfigurable value, Function<Object, T> read, Function<T, Object> write) {
            this.value = value;
            this.read = read;
            this.write = write;
            known = value.getValue();
            object = read.apply(known);
        }

        T get() {
            var now = value.getValue();
            if (!Objects.equals(now, known)) {
                known = now;
                object = read.apply(now);
            }
            return object;
        }

        void set(T other) {
            object = other;
            save();
        }

        void save() {
            value.setValue(write.apply(object));
            known = value.getValue();
        }

        /** Rows of the object, and of the other one once there is one. */
        ConfiguratorGroup rows(String title, BiConsumer<T, ConfiguratorGroup> build) {
            var rows = new ConfiguratorGroup(title, false);
            var shown = new Object[]{object};
            build.accept(object, rows);
            rows.addEventListener(Configurator.CHANGE_EVENT, event -> save());
            rows.addEventListener(UIEvents.TICK, event -> {
                var now = get();
                if (now == shown[0]) return;
                shown[0] = now;
                rows.removeAllConfigurators();
                build.accept(now, rows);
            });
            return rows;
        }
    }

    public static IConfigurable mesh(IFieldValueConfigurable value) {
        return IConfigurable.create(group -> {
            var edited = new Edited<IModelSource>(value, now -> (now instanceof MeshValue mesh ? mesh : MeshValue.defaultValue()).copy(), MeshValue::new);
            group.addConfigurator(choice("photon.model_source", PhotonRegistries.MODEL_SOURCES.keys(), "json_model", edited,
                    name -> PhotonRegistries.MODEL_SOURCES.get(name).value().get()));
            group.addConfigurator(new MeshDataConfigurator("", () -> new MeshData(edited.get()), data -> edited.set(data.getSource()), new MeshData(), true)
                    .setPreviewSize(MESH_PREVIEW));
        });
    }

    /** A kind of source out of a registry, and what that kind asks for. */
    private static <S extends ILDLRegisterClient<?, ?> & IConfigurable> Configurator choice(
            String title, Collection<String> kinds, String usual, Edited<S> edited, Function<String, S> make) {
        var shown = new Object[1];
        var row = new ConfiguratorSelectorConfigurator<>(title, () -> edited.get().name(), name -> {
            if (!name.equals(edited.get().name())) edited.set(make.apply(name));
        }, usual, true, List.copyOf(kinds), name -> title + "." + name, (name, inner) -> {
            var source = edited.get();
            shown[0] = source;
            source.buildConfigurator(inner);
        });
        row.container.addEventListener(Configurator.CHANGE_EVENT, event -> edited.save());
        row.addEventListener(UIEvents.TICK, event -> {
            if (edited.get() == shown[0]) return;
            row.container.removeAllConfigurators();
            row.configuratorBuilder.accept(row.getValue(), row.container);
        });
        return row;
    }

    public static IConfigurable volume(IFieldValueConfigurable value) {
        return IConfigurable.create(group -> group.addConfigurator(choice("photon.volume_source", PhotonRegistries.VOLUME_SOURCES.keys(), "mesh_distance",
                new Edited<IVolumeSource>(value, now -> (now instanceof VolumeValue volume ? volume : VolumeValue.defaultValue()).copy(), VolumeValue::new),
                name -> PhotonRegistries.VOLUME_SOURCES.get(name).value().get())));
    }

    public static IConfigurable points(IFieldValueConfigurable value) {
        return IConfigurable.create(group -> group.addConfigurator(
                new Edited<>(value, now -> (now instanceof PointsValue points ? points : PointsValue.defaultValue()).copy(), PointsValue::new)
                        .rows("photon.points", IConfigurable::buildConfigurator)));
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

    public static IConfigurable reactions(IFieldValueConfigurable value) {
        var edited = new ArrayList<>((value.getValue() instanceof Reactions reactions ? reactions : Reactions.NONE).copy());
        return IConfigurable.create(group -> {
            var rows = new ArrayConfiguratorGroup<>("photon.vfx.reactions", false, () -> edited, (getter, setter) -> {
                var row = new ConfiguratorGroup("photon.vfx_reaction." + getter.get().getAction().name(), false);
                getter.get().buildUnnamed(row);
                return row;
            }, true);
            rows.setTips("photon.vfx.reactions.tips");
            rows.setAddDefault(EventReaction::new);
            rows.setOnUpdate(changed -> {
                var kept = List.copyOf(changed);
                edited.clear();
                edited.addAll(kept);
                value.setValue(Reactions.of(edited));
            });
            rows.addEventListener(Configurator.CHANGE_EVENT, event -> value.setValue(Reactions.of(edited)));
            group.addConfigurator(rows);
        });
    }

    /** @param given whether the graph says which mesh it is */
    public static IConfigurable look(IFieldValueConfigurable value, CompiledVFX.Shape shape, boolean given) {
        var edited = (value.getValue() instanceof OutputLook look ? look : OutputLook.defaultValue()).copy();
        // without a material what is left is in which order it is drawn
        var title = shape.hasMaterial() ? "photon.vfx.look" : "photon.vfx.look.order";
        return IConfigurable.create(group -> {
            var rows = new Edited<>(value, now -> (now instanceof OutputLook look ? look : OutputLook.defaultValue()).copy(), OutputLook::new)
                    .rows(title, (look, inner) -> look.buildConfigurator(inner, shape, given));
            rows.setTips(title + ".tips");
            rows.setCollapse(!shape.hasMaterial());
            group.addConfigurator(rows);
        });
    }
}
