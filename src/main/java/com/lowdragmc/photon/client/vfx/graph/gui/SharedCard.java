package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.SDFRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.ModelElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.NodeElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.photon.client.vfx.graph.gui.EditorParts.Kind;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import dev.vfyjxf.taffy.style.TaffyPosition;
import java.util.List;
import net.minecraft.network.chat.Component;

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

    static UIElement heading(String text) {
        var line = EditorParts.row(VFXArrangement.CARD_SECTION);
        EditorParts.head(line, Kind.COMPUTATION);
        var title = EditorParts.filling(Component.translatable(text), EditorParts.TEXT, Horizontal.LEFT);
        title.addClass("__vfx-editor_name__");
        return line.addChild(title);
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
            if (i == 0 && !shared.isEmpty()) addChild(heading("photon.vfx.editor.shared"));
            if (i == shared.size()) addChild(heading("photon.vfx.editor.unused"));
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
