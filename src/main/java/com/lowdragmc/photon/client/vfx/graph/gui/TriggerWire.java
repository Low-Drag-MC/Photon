package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.WireElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.wire.WireRouteStyle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.wire.WireModel;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;

/** From a trigger to the card of what it sets off, which it reaches from the side. */
final class TriggerWire extends WireElement {
    TriggerWire(WireModel wire) {
        super(wire);
    }

    @Override
    protected List<Vector2f> buildRoutePoints(WireRouteStyle style, @Nullable PortModel from, @Nullable PortModel to, List<Vector2f> anchors) {
        return super.buildRoutePoints(style, null, null, anchors);
    }
}
