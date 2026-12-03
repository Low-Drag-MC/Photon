package com.lowdragmc.photon.client.gameobject.collider;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import lombok.Getter;
import lombok.Setter;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/** Pure-data collider config; timeline slots live on the co-located {@link Runtime}. */
@OnlyIn(Dist.CLIENT)
@Getter
@Setter
public class ColliderConfig implements IConfigurable, IPersistedSerializable {

    public enum Shape {
        /** an infinite plane through the object, facing its local +Y; solid from the front only */
        Plane,
        Box,
        Sphere,
        Capsule
    }

    public enum Axis {
        X,
        Y,
        Z
    }

    @Configurable(name = "ColliderConfig.shape", tips = "photon.collider.shape")
    protected Shape shape = Shape.Plane;
    @Configurable(name = "ColliderConfig.size", tips = "photon.collider.size")
    protected Vector3f size = new Vector3f(1, 1, 1);
    @Configurable(name = "ColliderConfig.radius", tips = "photon.collider.radius")
    @ConfigNumber(range = {0, 1000}, wheel = 0.1)
    protected float radius = 0.5f;
    @Configurable(name = "ColliderConfig.height", tips = "photon.collider.height")
    @ConfigNumber(range = {0, 1000}, wheel = 0.1)
    protected float height = 2.0f;
    @Configurable(name = "ColliderConfig.direction", tips = "photon.collider.direction")
    protected Axis direction = Axis.Y;
    @Configurable(name = "ColliderConfig.trigger", tips = "photon.collider.trigger")
    protected boolean trigger = false;

    public Shape getShape() {
        return shape == null ? Shape.Plane : shape;
    }

    public Axis getDirection() {
        return direction == null ? Axis.Y : direction;
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        int startIndex = father.getConfigurators().size();
        IConfigurable.super.buildConfigurator(father);

        Configurator sizeRow = null;
        Configurator radiusRow = null;
        Configurator heightRow = null;
        Configurator directionRow = null;
        var configurators = father.getConfigurators();
        for (int i = startIndex; i < configurators.size(); i++) {
            var row = configurators.get(i);
            var field = row.getSourceField();
            if (field == null) continue;
            switch (field.getName()) {
                case "size" -> sizeRow = row;
                case "radius" -> radiusRow = row;
                case "height" -> heightRow = row;
                case "direction" -> directionRow = row;
            }
        }

        var finalSize = sizeRow;
        var finalRadius = radiusRow;
        var finalHeight = heightRow;
        var finalDirection = directionRow;
        Runnable syncVisibility = () -> {
            var s = getShape();
            if (finalSize != null) finalSize.setDisplay(s == Shape.Box);
            if (finalRadius != null) finalRadius.setDisplay(s == Shape.Sphere || s == Shape.Capsule);
            if (finalHeight != null) finalHeight.setDisplay(s == Shape.Capsule);
            if (finalDirection != null) finalDirection.setDisplay(s == Shape.Capsule);
        };
        syncVisibility.run();
        Shape[] lastShape = {getShape()};
        father.addEventListener(UIEvents.TICK, e -> {
            var cur = getShape();
            if (lastShape[0] != cur) {
                lastShape[0] = cur;
                syncVisibility.run();
            }
        });
    }

    public Runtime createRuntime() {
        return new Runtime(this);
    }

    public static class Runtime {
        public final RuntimeValue<Float> radius;
        public final RuntimeValue<Float> height;
        public final RuntimeValue<Boolean> trigger;

        public Runtime(ColliderConfig config) {
            this.radius = new RuntimeValue<>(config::getRadius);
            this.height = new RuntimeValue<>(config::getHeight);
            this.trigger = new RuntimeValue<>(config::isTrigger);
        }

        public void clear() {
            radius.clear();
            height.clear();
            trigger.clear();
        }
    }
}
