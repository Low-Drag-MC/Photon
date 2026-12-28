package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.ModelElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.NodeElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.gui.EditorParts.Kind;
import java.util.List;

/** Computations that several emitters use, or nothing at all. */
final class SharedCard extends ModelElement {
    private final VFXGraphView view;
    private final List<AbstractNodeModel> shared;
    private final List<AbstractNodeModel> unused;
    private float bottom;

    SharedCard(VFXGraphView view, List<AbstractNodeModel> shared, List<AbstractNodeModel> unused) {
        this.view = view;
        this.shared = shared;
        this.unused = unused;
    }

    private float height() {
        return VFXArrangement.CARD_ROW * (shared.size() + unused.size()) + VFXArrangement.CARD_SECTION * 2 + 3;
    }

    /** It stands on {@code bottom}, however high it is. */
    void place(float left, float bottom) {
        this.bottom = bottom;
        Style.importantPipeline(getLayout(), layout -> layout.left(left).top(bottom - height()));
    }

    @Override
    protected void onLayoutChanged() {
        super.onLayoutChanged();
        Style.importantPipeline(getLayout(), layout -> layout.top(bottom - getSizeHeight()));
    }

    @Override
    public String getLayerName() {
        return NodeElement.NODE_LAYER;
    }

    @Override
    protected void buildPartList() {
        for (var node : shared) parts.add(new ModuleRow(view, node));
        for (var node : unused) parts.add(new ModuleRow(view, node));
    }

    @Override
    protected void buildUI() {
        addClass("__node-element__");
        EditorParts.card(this);
        for (int i = 0; i < parts.size(); i++) {
            if (i == 0 && !shared.isEmpty()) addChild(EditorParts.heading("photon.vfx.editor.shared", Kind.COMPUTATION));
            if (i == shared.size()) addChild(EditorParts.heading("photon.vfx.editor.unused", Kind.COMPUTATION));
            addChild(parts.get(i));
        }
    }

    void refresh() {
        for (var part : parts) ((ModuleRow) part).refresh();
    }

    @Override
    public boolean isSelectable() {
        return false;
    }
}
