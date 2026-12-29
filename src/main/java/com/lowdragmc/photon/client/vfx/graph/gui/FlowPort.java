package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.port.PortDirection;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.dependency.ModelUpdateVisitor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.PortConnectorWithIconElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.PortElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import dev.vfyjxf.taffy.style.TaffyDisplay;

/** Where the wire from a trigger to what it sets off begins or ends: no more than the connector. */
final class FlowPort extends PortElement {
    FlowPort(PortModel port) {
        super(port);
    }

    @Override
    protected PortConnectorWithIconElement createConnector() {
        return new PortConnectorWithIconElement(getModel()) {
            @Override
            public void updateUIFromModel(ModelUpdateVisitor visitor) {
                super.updateUIFromModel(visitor);
                Style.importantPipeline(name.getLayout(), layout -> layout.display(TaffyDisplay.NONE));
                Style.importantPipeline(portIcon.getLayout(), layout -> layout.display(TaffyDisplay.NONE));
                // a trigger that leads nowhere yet is not to be overlooked
                boolean used = portModel.getDirection() == PortDirection.OUTPUT || portModel.getConnectedWires().stream().anyMatch(VFXEdits::isTrigger);
                Style.importantPipeline(getStyle(), style -> style.opacity(used ? 1 : 0.3f));
            }
        };
    }

    /** All of the line, or of the card. */
    @Override
    public UIElement getDropArea() {
        UIElement area = getModel().getDirection() == PortDirection.OUTPUT ? getFirstAncestorOfType(ModuleRow.class) : getFirstAncestorOfType(CardElement.class);
        return area == null ? super.getDropArea() : area;
    }

    @Override
    protected void buildUI() {
        super.buildUI();
        Style.importantPipeline(getLayout(), layout -> layout.minHeight(9).height(9).width(9).flexShrink(0));
        Style.importantPipeline(getConstant().getLayout(), layout -> layout.display(TaffyDisplay.NONE));
    }
}
