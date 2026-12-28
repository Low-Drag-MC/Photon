package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.dependency.ModelUpdateVisitor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** A module, or a computation several modules use: what it is and what it is set to. */
final class ModuleRow extends OverviewRow<AbstractNodeModel> {
    private static final float TITLE_SIZE = 8;
    private static final float SUMMARY_SIZE = 7;
    /** What the paddings, the gaps and the button take of a row. */
    private static final float AROUND = 28;

    @Nullable
    private FlowPort event;
    private Label title;
    private Label summary;

    ModuleRow(VFXGraphView view, AbstractNodeModel model) {
        super(view, model);
    }

    @Override
    protected void buildPartList() {
        event = TriggerBlock.is(getModel()) ? new FlowPort(((NodeModel) getModel()).getOutputsById().get(TriggerBlock.EVENT)) : null;
        if (event != null) parts.add(event);
    }

    @Override
    protected void buildUI() {
        Style.defaultPipeline(getLayout(), layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER)
                .height(VFXArrangement.CARD_ROW).gapAll(3).paddingLeft(8).paddingRight(3));
        title = EditorParts.text(Component.empty(), EditorParts.TEXT);
        Style.defaultPipeline(title.getTextStyle(), style -> style.fontSize(TITLE_SIZE));
        summary = EditorParts.filling(Component.empty(), ValueText.VALUE, Horizontal.RIGHT);
        Style.defaultPipeline(summary.getTextStyle(), style -> style.fontSize(SUMMARY_SIZE));
        addChildren(title, summary, event);
        if (getModel() instanceof BlockNodeModel && !view.isReadOnly()) addChild(EditorParts.eye(view, getModel()));
        refresh();
    }

    @Override
    public void updateUIFromModel(ModelUpdateVisitor visitor) {
        refresh();
    }

    @Override
    void refresh() {
        var set = getModel() instanceof NodeModel node ? ValueText.of(node) : ValueText.Summary.NONE;
        var name = ValueText.title(getModel());
        if (!name.equals(title.getText())) title.setText(name);
        var font = Minecraft.getInstance().font;
        float room = VFXArrangement.CARD_WIDTH - AROUND - font.width(name) * TITLE_SIZE / font.lineHeight;
        var text = shortened(set.text(), (int) (room * font.lineHeight / SUMMARY_SIZE));
        if (!text.equals(summary.getText())) summary.setText(text);
        boolean on = isInUse();
        int bright = on ? EditorParts.TEXT : EditorParts.FAINT, faint = on ? set.color() : EditorParts.FAINT;
        Style.importantPipeline(title.getTextStyle(), style -> style.textColor(bright));
        Style.importantPipeline(summary.getTextStyle(), style -> style.textColor(faint));
    }

    private static Component shortened(Component text, int width) {
        var font = Minecraft.getInstance().font;
        if (font.width(text) <= width) return text;
        return Component.literal(font.plainSubstrByWidth(text.getString(), Math.max(0, width - font.width("…"))) + "…");
    }

    private boolean isInUse() {
        if (!EditorParts.isOn(getModel())) return false;
        var section = section();
        return section == null || EditorParts.isOn(section);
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
