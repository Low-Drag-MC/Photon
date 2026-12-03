package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigList;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.TransformRefConfigurator;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.TransformRef;
import com.lowdragmc.lowdraglib2.syncdata.annotation.ReadOnlyManaged;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.collider.ColliderObject;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.gui.editor.view.FXHierarchyView;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Standalone trigger-volume module testing particles against explicit scene {@link ColliderObject}s. */
@OnlyIn(Dist.CLIENT)
@Getter
@Setter
public class TriggersSetting extends ToggleGroup {

    public enum Action {
        Ignore,
        Callback,
        Kill
    }

    public enum ColliderQuery {
        Disabled,
        One,
        All
    }

    public enum EventType {
        Inside,
        Outside,
        Enter,
        Exit
    }

    /** Game-thread batch delivered per triggered {@link EventType}; {@code colliders} is empty when {@code colliderQuery == Disabled}. */
    public record TriggerEvent(EventType type, List<TileParticle> particles, List<List<ColliderObject>> colliders) {
    }

    @FunctionalInterface
    public interface TriggerListener {
        void onTrigger(ParticleEmitter emitter, TriggerEvent event);
    }

    @Configurable(name = "TriggersSetting.colliders", tips = "photon.emitter.config.triggers.colliders")
    @ConfigList(configuratorMethod = "buildColliderEntry", addDefaultMethod = "addDefaultRef")
    @ReadOnlyManaged(serializeMethod = "refsSerialize", deserializeMethod = "refsDeserialize")
    protected List<TransformRef> colliders = new ArrayList<>();

    @Configurable(name = "TriggersSetting.inside", tips = "photon.emitter.config.triggers.inside")
    protected Action inside = Action.Kill;

    @Configurable(name = "TriggersSetting.outside", tips = "photon.emitter.config.triggers.outside")
    protected Action outside = Action.Ignore;

    @Configurable(name = "TriggersSetting.enter", tips = "photon.emitter.config.triggers.enter")
    protected Action enter = Action.Ignore;

    @Configurable(name = "TriggersSetting.exit", tips = "photon.emitter.config.triggers.exit")
    protected Action exit = Action.Ignore;

    @Configurable(name = "TriggersSetting.colliderQuery", tips = "photon.emitter.config.triggers.colliderQuery")
    protected ColliderQuery colliderQuery = ColliderQuery.Disabled;

    @Configurable(name = "TriggersSetting.radiusScale", tips = "photon.emitter.config.triggers.radiusScale")
    @ConfigNumber(range = {0, 100}, wheel = 0.05)
    protected float radiusScale = 1.0f;

    public Action getInside() {
        return inside == null ? Action.Kill : inside;
    }

    public Action getOutside() {
        return outside == null ? Action.Ignore : outside;
    }

    public Action getEnter() {
        return enter == null ? Action.Ignore : enter;
    }

    public Action getExit() {
        return exit == null ? Action.Ignore : exit;
    }

    public ColliderQuery getColliderQuery() {
        return colliderQuery == null ? ColliderQuery.Disabled : colliderQuery;
    }

    private Configurator buildColliderEntry(Supplier<TransformRef> getter, Consumer<TransformRef> setter) {
        return new TransformRefConfigurator("collider", getter, setter, new TransformRef(), true) {
            @Override
            protected boolean canDropObject(@Nonnull Object object) {
                return (object instanceof FXHierarchyView.DraggingNode(var draggedNode)
                        && draggedNode.key instanceof ColliderObject)
                        || object instanceof ColliderObject
                        || super.canDropObject(object);
            }

            @Override
            protected void onDropObject(@Nonnull Object object) {
                if (object instanceof FXHierarchyView.DraggingNode(var draggedNode)
                        && draggedNode.key instanceof ColliderObject) {
                    onValueUpdatePassively(new TransformRef(draggedNode.key.transform()));
                    updateValue();
                } else if (object instanceof ColliderObject collider) {
                    onValueUpdatePassively(new TransformRef(collider.transform()));
                    updateValue();
                } else {
                    super.onDropObject(object);
                }
            }
        };
    }

    private TransformRef addDefaultRef() {
        return new TransformRef();
    }

    private ListTag refsSerialize(List<TransformRef> refs) {
        var list = new ListTag();
        for (var ref : refs) {
            list.add(StringTag.valueOf(ref.getTransformId() == null ? "" : ref.getTransformId().toString()));
        }
        return list;
    }

    private List<TransformRef> refsDeserialize(ListTag tag) {
        var refs = new ArrayList<TransformRef>();
        for (Tag element : tag) {
            var value = element.getAsString();
            try {
                refs.add(value.isEmpty() ? new TransformRef() : new TransformRef(UUID.fromString(value)));
            } catch (IllegalArgumentException e) {
                refs.add(new TransformRef());
            }
        }
        return refs;
    }

    public Runtime createRuntime() {
        return new Runtime(this);
    }

    public static class Runtime {
        private final TriggersSetting config;
        public final RuntimeValue<Boolean> enable;
        public final RuntimeValue<Action> inside;
        public final RuntimeValue<Action> outside;
        public final RuntimeValue<Action> enter;
        public final RuntimeValue<Action> exit;
        public final RuntimeValue<ColliderQuery> colliderQuery;
        public final RuntimeValue<Float> radiusScale;

        public Runtime(TriggersSetting config) {
            this.config = config;
            this.enable = new RuntimeValue<>(config::isEnable);
            this.inside = new RuntimeValue<>(config::getInside);
            this.outside = new RuntimeValue<>(config::getOutside);
            this.enter = new RuntimeValue<>(config::getEnter);
            this.exit = new RuntimeValue<>(config::getExit);
            this.colliderQuery = new RuntimeValue<>(config::getColliderQuery);
            this.radiusScale = new RuntimeValue<>(config::getRadiusScale);
        }

        public boolean isEnable() {
            return enable.get();
        }

        public Action getInside() {
            var a = inside.get();
            return a == null ? Action.Kill : a;
        }

        public Action getOutside() {
            var a = outside.get();
            return a == null ? Action.Ignore : a;
        }

        public Action getEnter() {
            var a = enter.get();
            return a == null ? Action.Ignore : a;
        }

        public Action getExit() {
            var a = exit.get();
            return a == null ? Action.Ignore : a;
        }

        public ColliderQuery getColliderQuery() {
            var q = colliderQuery.get();
            return q == null ? ColliderQuery.Disabled : q;
        }

        public float getRadiusScale() {
            float v = radiusScale.get();
            return Float.isFinite(v) && v > 0f ? v : 0f;
        }

        public List<TransformRef> getColliders() {
            return config.colliders;
        }

        public boolean hasActiveActions() {
            return getInside() != Action.Ignore
                    || getOutside() != Action.Ignore
                    || getEnter() != Action.Ignore
                    || getExit() != Action.Ignore;
        }

        public void clear() {
            enable.clear();
            inside.clear();
            outside.clear();
            enter.clear();
            exit.clear();
            colliderQuery.clear();
            radiusScale.clear();
        }
    }
}
