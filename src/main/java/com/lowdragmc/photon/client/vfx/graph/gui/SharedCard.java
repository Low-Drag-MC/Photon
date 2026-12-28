package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.SDFRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.ModelElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.NodeElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import dev.vfyjxf.taffy.style.TaffyPosition;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Computations that several emitters use, or nothing at all. It stands where the view puts it. */
final class SharedCard extends ModelElement {
    private final VFXGraphView view;
    private final List<AbstractNodeModel> shared;
    private final List<AbstractNodeModel> unused;

    SharedCard(VFXGraphView view, List<AbstractNodeModel> shared, List<AbstractNodeModel> unused) {
        this.view = view;
        this.shared = shared;
        this.unused = unused;
    }

    float height() {
        return VFXArrangement.CARD_ROW * (shared.size() + unused.size()) + VFXArrangement.CARD_SECTION * 2 + 3;
    }

    static UIElement heading(String text) {
        var row = EditorParts.row(VFXArrangement.CARD_SECTION);
        Style.defaultPipeline(row.getLayout(), layout -> layout.paddingHorizontal(3));
        Style.defaultPipeline(row.getStyle(), style -> style.backgroundTexture(new ColorRectTexture(EditorParts.COMPUTED & 0xFFFFFF | 0x2E000000)));
        var line = new UIElement();
        Style.defaultPipeline(line.getLayout(), layout -> layout.width(2).height(7).flexShrink(0));
        Style.defaultPipeline(line.getStyle(), style -> style.backgroundTexture(new ColorRectTexture(EditorParts.COMPUTED)));
        return row.addChildren(line, EditorParts.filling(Component.translatable(text), EditorParts.TEXT, Horizontal.LEFT));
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
        Style.importantPipeline(getLayout(), layout -> layout.positionType(TaffyPosition.ABSOLUTE));
        Style.defaultPipeline(getLayout(), layout -> layout.width(VFXArrangement.CARD_WIDTH).paddingBottom(3));
        Style.defaultPipeline(getStyle(), style -> style.background(new SDFRectTexture().setRadius(3).setStroke(0.75f)
                .setColor(0xF01F2126).setBorderColor(0xFF4A4E57)));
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
