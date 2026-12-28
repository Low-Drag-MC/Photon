package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.texture.SDFRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.elements.GraphViewLod;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphInspector;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.dependency.ModelUpdateVisitor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.NodeElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import dev.vfyjxf.taffy.style.TaffyPosition;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** An emitter, or a context that belongs to none. */
final class CardElement extends NodeElement {
    private final VFXGraphView view;
    @Nullable
    private final Emitter emitter;
    private final List<AbstractNodeModel> computed;
    @Nullable
    private FlowPort flowIn;
    private Label name;
    private Label facts;

    /** @param computed the shared computations only this emitter uses */
    CardElement(VFXGraphView view, Emitter emitter, List<AbstractNodeModel> computed) {
        super(emitter.initialize());
        this.view = view;
        this.emitter = emitter;
        this.computed = computed;
    }

    CardElement(VFXGraphView view, ContextNodeModel loose) {
        super(loose);
        this.view = view;
        this.emitter = null;
        this.computed = List.of();
    }

    @Override
    protected void buildPartList() {
        var port = ((ContextNodeModel) getModel()).getInputsById().get(VFXContext.FLOW_IN);
        boolean triggered = emitter != null || VFXContext.of(getModel()) instanceof OutputEventContext;
        flowIn = triggered && port != null ? new FlowPort(port) : null;
        if (flowIn != null) parts.add(flowIn);
        if (emitter == null) {
            section((ContextNodeModel) getModel(), null);
            return;
        }
        for (var borrowed : emitter.borrowed()) parts.add(new SectionRow(view, borrowed, view.ownerOf(borrowed)));
        for (var section : emitter.sections()) section(section, null);
        for (var node : computed) parts.add(new ModuleRow(view, node));
    }

    private void section(ContextNodeModel section, @Nullable Component owner) {
        if (section != getModel() || emitter != null) parts.add(new SectionRow(view, section, owner));
        for (var block : section.getBlocks()) parts.add(new ModuleRow(view, block));
    }

    @Override
    protected void buildUI() {
        boolean on = EditorParts.isOn(getModel());
        Style.importantPipeline(getLayout(), layout -> layout.positionType(TaffyPosition.ABSOLUTE));
        Style.defaultPipeline(getLayout(), layout -> layout.width(VFXArrangement.CARD_WIDTH).paddingBottom(3));
        Style.defaultPipeline(getStyle(), style -> style.background(new SDFRectTexture().setRadius(3).setStroke(0.75f)
                .setColor(0xF01F2126).setBorderColor(on ? 0xFF4A4E57 : 0xFF33363C)));
        var title = EditorParts.row(VFXArrangement.CARD_TITLE);
        Style.defaultPipeline(title.getLayout(), layout -> layout.paddingHorizontal(4));
        name = EditorParts.text(called(), on ? 0xFFFFFFFF : EditorParts.FAINT);
        facts = EditorParts.filling(facts(), EditorParts.FAINT, Horizontal.RIGHT);
        Style.defaultPipeline(facts.getTextStyle(), style -> style.fontSize(7));
        title.addChildren(flowIn, name, facts);
        if (!view.isReadOnly()) {
            if (emitter != null) {
                title.addChild(EditorParts.button(Icons.ADD, 9, "photon.vfx.editor.add_section", event -> EditorParts.open(this, view.sectionMenu(emitter), event.x, event.y)));
            } else if (VFXEdits.isSection((ContextNodeModel) getModel())) {
                title.addChild(EditorParts.button(Icons.LINK, 9, "photon.vfx.editor.attach", event -> EditorParts.open(this, view.attachMenu((ContextNodeModel) getModel()), event.x, event.y)));
            }
            title.addChild(EditorParts.eye(view, getModel()));
        }
        addChild(title);
        boolean first = true;
        for (var part : parts) {
            if (part == flowIn) continue;
            if (part instanceof ModuleRow row && first && computed.contains(row.getModel())) {
                first = false;
                addChild(SharedCard.heading("photon.vfx.editor.shared"));
            }
            addChild(part);
        }
    }

    private Component called() {
        if (emitter == null) return SectionRow.title((ContextNodeModel) getModel());
        return view.nameOf(emitter);
    }

    private Component facts() {
        if (!(VFXContext.of(getModel()) instanceof InitializeContext initialize)) return Component.empty();
        return Component.literal(initialize.capacity() + " · ").append(Component.translatable(VFXSpace.label(initialize.space().id())));
    }

    void refresh() {
        if (!called().equals(name.getText())) name.setText(called());
        if (!facts().equals(facts.getText())) facts.setText(facts());
        for (var part : parts) {
            if (part instanceof OverviewRow<?> row) row.refresh();
        }
    }

    @Override
    public void updateUIFromModel(ModelUpdateVisitor visitor) {
        super.updateUIFromModel(visitor);
        if (name != null) refresh();
    }

    @Override
    protected void onSelectionInspect(GraphInspector inspector) {
        view.parameters.show(getModel());
    }

    /** There are few of these, and nothing to tell them apart by without their text. */
    @Override
    protected GraphViewLod lod() {
        return GraphViewLod.FULL;
    }

    @Override
    protected boolean showHoverHighlight() {
        return isUnderRegionSelection();
    }
}
