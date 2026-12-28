package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.ui.elements.TreeList;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.TextTexture;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.gui.util.DrawerHelper;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.GraphLogger;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphInspector;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import org.joml.Vector4f;

/** A line of a card: the title of a section, a module or a computation. */
abstract class OverviewRow<T extends AbstractNodeModel> extends GraphElement<T> {
    /** A module on its way to another place. */
    record Dragged(BlockNodeModel module) {
    }

    protected final VFXGraphView view;
    private boolean pressed;

    protected OverviewRow(VFXGraphView view, T model) {
        super(model);
        this.view = view;
        // the card would take a press for itself, and these do not move the way it does
        addEventListener(UIEvents.MOUSE_DOWN, event -> {
            pressed = event.button == 0 && event.bubbleListeners.size() == 1;
            view.pick(this, event);
        });
        addEventListener(UIEvents.DOUBLE_CLICK, event -> {
            if (event.button != 0 || event.bubbleListeners.size() != 1) return;
            view.open(getModel());
            event.stopPropagation();
        });
        addEventListener(UIEvents.MOUSE_UP, event -> pressed = false);
        addEventListener(UIEvents.MOUSE_LEAVE, event -> {
            if (pressed && isMouseDown(0) && getModel() instanceof BlockNodeModel module && !view.isReadOnly()) {
                startDrag(new Dragged(module), new TextTexture(ValueText.title(module).getString()));
            }
            pressed = false;
        }, true);
        addEventListener(UIEvents.DRAG_ENTER, this::mark, true);
        addEventListener(UIEvents.DRAG_UPDATE, this::mark);
        addEventListener(UIEvents.DRAG_LEAVE, event -> overlay(IGuiTexture.EMPTY), true);
        addEventListener(UIEvents.DRAG_END, event -> overlay(IGuiTexture.EMPTY));
        addEventListener(UIEvents.DRAG_PERFORM, event -> {
            overlay(IGuiTexture.EMPTY);
            if (!(event.dragHandler.getDraggingObject() instanceof Dragged(var module)) || section() == null) return;
            view.drop(module, section(), index(event), event.isCtrlDown());
        });
    }

    /** Where a module dropped here goes. */
    protected abstract ContextNodeModel section();

    protected abstract int index(UIEvent event);

    private void mark(UIEvent event) {
        if (!(event.dragHandler.getDraggingObject() instanceof Dragged(var module)) || section() == null) return;
        overlay(TreeList.createDraggingOverlay(isUpper(event) ? TreeList.DropMode.BEFORE : TreeList.DropMode.AFTER, view.takes(section(), module)));
    }

    protected boolean isUpper(UIEvent event) {
        return isMouseOver(getPositionX(), getPositionY(), getSizeWidth(), getSizeHeight() / 2, event.x, event.y);
    }

    private void overlay(IGuiTexture texture) {
        Style.importantPipeline(getStyle(), style -> style.overlayTexture(texture));
    }

    @Override
    public boolean wantsDefaultMouseWiring() {
        return false;
    }

    /** A box drawn over the canvas is for what stands on it. */
    @Override
    public boolean canBeRegionSelected(Vector4f region) {
        return false;
    }

    @Override
    protected void onSelectionInspect(GraphInspector inspector) {
        view.parameters.show(getModel());
    }

    /** Puts up what changed. */
    void refresh() {
    }

    @Override
    public void drawBackgroundAdditional(GUIContext context) {
        super.drawBackgroundAdditional(context);
        var level = view.problemOf(getModel());
        int fill = isSelected() ? 0xAA2F6FB8 : isSelfOrChildHover() ? 0x18FFFFFF : 0;
        if (fill != 0) DrawerHelper.drawSolidRect(context.graphics, getPositionX(), getPositionY(), getSizeWidth(), getSizeHeight(), fill);
        if (level == null) return;
        int color = level == GraphLogger.Level.ERROR ? 0xFFFF4040 : 0xFFE0B020;
        DrawerHelper.drawSolidRect(context.graphics, getPositionX(), getPositionY(), 1.5f, getSizeHeight(), color);
    }
}
