package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphInspector;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.dependency.ModelUpdateVisitor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.InOutPortContainerElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.NodeElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.NodeOptionsInspector;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.NodeTitleElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.PortContainerElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import org.joml.Vector2f;
import org.joml.Vector4f;

/**
 * What the nodes on the canvas are for, and the shared computations they start from. Both have their place elsewhere:
 * here they stand where the view puts them.
 */
final class PlacedElement extends NodeElement {
    private final VFXGraphView view;
    private final boolean source;
    private final Vector2f at;

    /** @param source it only gives values here: what goes into it is not shown */
    PlacedElement(VFXGraphView view, NodeModel node, boolean source, Vector2f at) {
        super(node);
        this.view = view;
        this.source = source;
        this.at = at;
        addEventListener(UIEvents.MOUSE_DOWN, event -> view.pick(this, event));
        if (source) {
            addEventListener(UIEvents.DOUBLE_CLICK, event -> {
                if (event.button == 0) view.open(getModel());
            });
        }
    }

    /** About how high one is that only gives values. */
    static float sourceHeight(NodeModel node) {
        return 24 + 15 * node.getOutputsById().size();
    }

    Vector4f rect() {
        return new Vector4f(at.x, at.y, getSizeWidth(), getSizeHeight());
    }

    @Override
    protected void buildPartList() {
        var node = (NodeModel) getModel();
        parts.add(nodeTittle = new NodeTitleElement(node));
        if (!source) parts.add(nodeOptionContainer = new NodeOptionsInspector(node));
        parts.add(portContainerElement = new InOutPortContainerElement(node, PortContainerElement.HORIZONTAL_PORT_FILTER
                .and(port -> !TypeHandles.EXECUTION_FLOW.equals(port.getDataTypeHandle()))
                .and(source ? PortContainerElement.OUTPUT_PORT_FILTER : port -> true)));
    }

    @Override
    public void updateUIFromModel(ModelUpdateVisitor visitor) {
        super.updateUIFromModel(visitor);
        Style.importantPipeline(getLayout(), layout -> layout.left(at.x).top(at.y));
    }

    @Override
    public boolean wantsDefaultMouseWiring() {
        return false;
    }

    @Override
    public boolean canBeRegionSelected(Vector4f region) {
        return false;
    }

    @Override
    protected void onSelectionInspect(GraphInspector inspector) {
        view.parameters.show(getModel());
    }
}
