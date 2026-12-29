package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.PhotonIcons;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.group.GroupBlock;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** A module, or a computation several modules use. */
final class ModuleRow extends OverviewRow<AbstractNodeModel> {
    static final String NODES = "__vfx-editor_nodes__";

    @Nullable
    private FlowPort event;
    private UIElement nodes;
    @Nullable
    private UIElement eye;

    ModuleRow(VFXGraphView view, AbstractNodeModel model) {
        super(view, model);
    }

    @Override
    protected void buildPartList() {
        event = TriggerBlock.is(getModel()) ? new FlowPort(((NodeModel) getModel()).getOutputsById().get(TriggerBlock.EVENT)) : null;
        if (event != null) parts.add(event);
    }

    @Override
    protected Component title() {
        return ValueText.title(getModel());
    }

    @Override
    protected void dress(UIElement line) {
        line.addClass("__vfx-editor_module__");
        Style.defaultPipeline(line.getLayout(), layout -> layout.height(VFXArrangement.CARD_ROW).paddingLeft(5).paddingRight(3));
        if (VFXGraph.nodeOf(getModel()) instanceof GroupBlock) line.addChild(EditorParts.stripe(EditorParts.Kind.GROUP));
    }

    @Override
    protected void addTools(UIElement line) {
        nodes = EditorParts.button(PhotonIcons.VFX_NODES, EditorParts.BUTTON, "photon.vfx.editor.nodes", event -> view.open(getModel()));
        nodes.addClass(NODES);
        line.addChild(nodes);
        eye = getModel() instanceof BlockNodeModel && !view.isReadOnly() ? EditorParts.eye(view, getModel()) : null;
        line.addChild(eye);
        line.addChild(event);
    }

    @Override
    void refresh() {
        super.refresh();
        if (eye != null) EditorParts.refreshEye(eye, getModel());
        boolean used = !view.outline().nodesOf(getModel()).isEmpty();
        EditorParts.setStyle(nodes, "__vfx-editor_used__", used);
        Style.defaultPipeline(nodes.getChildren().getFirst().getStyle(), style -> style.color(used ? ValueText.COMPUTED : -1));
    }

    @Override
    protected boolean isInUse() {
        var section = section() == null ? view.outline().cardOf(getModel()) : section();
        return super.isInUse() && (section == null || EditorParts.isAtWork(section));
    }

    @Override
    @Nullable
    protected ContextNodeModel section() {
        return getModel() instanceof BlockNodeModel module ? module.getContextNodeModel() : null;
    }

    @Override
    protected int index(UIEvent event) {
        int at = section().indexOf((BlockNodeModel) getModel());
        return isUpper(event) ? at : at + 1;
    }
}
