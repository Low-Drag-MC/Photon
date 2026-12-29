package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.elements.GraphViewLod;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphInspector;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.dependency.ModelUpdateVisitor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.NodeElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.PhotonIcons;
import com.lowdragmc.photon.client.vfx.graph.gui.EditorParts.Kind;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupContext;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** An emitter, a module group, or a context that belongs to neither. */
final class CardElement extends NodeElement {
    private final VFXGraphView view;
    @Nullable
    private final Emitter emitter;
    @Nullable
    private final GroupContext group;
    private final List<AbstractNodeModel> computed;
    /** What the group asks for. */
    private final List<NodeModel> inputs;
    @Nullable
    private FlowPort flowIn;
    private Label name;
    private Label facts;

    /** @param computed the shared computations only this one uses */
    CardElement(VFXGraphView view, Emitter emitter, List<AbstractNodeModel> computed) {
        super(emitter.initialize());
        this.view = view;
        this.emitter = emitter;
        this.computed = computed;
        group = null;
        inputs = List.of();
    }

    CardElement(VFXGraphView view, ContextNodeModel section, List<AbstractNodeModel> computed) {
        super(section);
        this.view = view;
        emitter = null;
        group = VFXContext.of(section) instanceof GroupContext context ? context : null;
        inputs = group == null ? List.of() : group.inputs(view.outline());
        this.computed = computed.stream().filter(node -> !inputs.contains(node)).toList();
    }

    @Override
    protected void buildPartList() {
        var port = ((ContextNodeModel) getModel()).getInputsById().get(VFXContext.FLOW_IN);
        boolean triggered = emitter != null || VFXContext.of(getModel()) instanceof OutputEventContext;
        flowIn = triggered && port != null ? new FlowPort(port) : null;
        if (flowIn != null) parts.add(flowIn);
        if (emitter == null) {
            section((ContextNodeModel) getModel());
        } else {
            for (var borrowed : emitter.borrowed()) parts.add(new SectionRow(view, borrowed, view.ownerOf(borrowed)));
            emitter.sections().forEach(this::section);
        }
        for (var node : inputs) parts.add(new ModuleRow(view, node));
        for (var node : computed) parts.add(new ModuleRow(view, node));
    }

    private void section(ContextNodeModel section) {
        if (emitter != null || group != null) parts.add(new SectionRow(view, section, null));
        for (var block : section.getBlocks()) parts.add(new ModuleRow(view, block));
    }

    @Override
    protected void buildUI() {
        EditorParts.card(this);
        var title = EditorParts.row(VFXArrangement.CARD_TITLE);
        title.addClasses("__node-title-element__", "__vfx-editor_title__");
        Style.defaultPipeline(title.getLayout(), layout -> layout.paddingHorizontal(4));
        Style.defaultPipeline(title.getStyle(), style -> style.opacity(EditorParts.isOn(getModel()) ? 1 : 0.4f));
        name = EditorParts.text(called(), 0xFFFFFFFF);
        name.addClass("__vfx-editor_name__");
        facts = EditorParts.shrinking(EditorParts.FAINT, 7, "__vfx-editor_faint__");
        facts.setText(facts());
        title.addChildren(flowIn, name, EditorParts.space(), facts);
        if (!view.isReadOnly()) {
            if (emitter != null) {
                title.addChild(EditorParts.button(PhotonIcons.VFX_ADD, EditorParts.BUTTON, "photon.vfx.editor.add_section", event -> EditorParts.open(this, view.sectionMenu(emitter), event.x, event.y)));
            } else if (VFXEdits.isSection((ContextNodeModel) getModel())) {
                title.addChild(EditorParts.button(Icons.LINK, EditorParts.BUTTON, "photon.vfx.editor.attach", event -> EditorParts.open(this, view.attachMenu((ContextNodeModel) getModel()), event.x, event.y)));
            }
            title.addChild(EditorParts.eye(view, getModel()));
        }
        addChild(title);
        if (emitter != null && EmitterParents.isFollowing(emitter)) {
            var parent = view.parents.tag(emitter);
            Style.defaultPipeline(parent.getLayout(), layout -> layout.paddingHorizontal(3));
            addChild(parent);
        }
        for (var part : parts) {
            if (part == flowIn) continue;
            if (!inputs.isEmpty() && part.getModel() == inputs.getFirst()) addChild(EditorParts.heading("photon.vfx.editor.inputs", Kind.GROUP));
            if (!computed.isEmpty() && part.getModel() == computed.getFirst()) addChild(EditorParts.heading("photon.vfx.editor.shared", Kind.COMPUTATION));
            addChild(part);
        }
    }

    /** What its settings take beyond its lines. */
    float unfolded() {
        float height = 0;
        for (var part : parts) {
            if (part instanceof OverviewRow<?> row) height += row.unfolded();
        }
        return height;
    }

    private Component called() {
        if (emitter != null) return view.nameOf(emitter);
        return group != null && !group.name().isEmpty() ? Component.literal(group.name()) : SectionRow.title((ContextNodeModel) getModel());
    }

    private Component facts() {
        if (group != null) return places();
        if (!(VFXContext.of(getModel()) instanceof InitializeContext initialize)) return Component.empty();
        var grid = initialize.grid();
        int points = initialize.perStrip();
        var most = grid != null ? grid.x() + "×" + grid.y() + "×" + grid.z() : points > 0 ? initialize.capacity() / points + "×" + points : "" + initialize.capacity();
        return Component.literal(most + " · ").append(Component.translatable(VFXSpace.label(initialize.space().id())));
    }

    /** Where the group can be used, unless that is anywhere. */
    private Component places() {
        var section = (ContextNodeModel) getModel();
        var places = Component.empty();
        if (section.getBlocks().stream().noneMatch(EditorParts::isOn) && ((GroupContext) VFXContext.of(section)).isForAll()) return places;
        var kinds = new LinkedHashSet<Component>();
        for (var kind : VFXGroups.sections(section)) kinds.add(kind instanceof OutputContext ? Component.translatable("photon.vfx.editor.output") : kind.getDisplayName());
        for (var kind : kinds) places.append(places.getSiblings().isEmpty() ? "" : ", ").append(kind);
        return places;
    }

    void refresh() {
        if (!called().equals(name.getText())) name.setText(called());
        if (!facts().equals(facts.getText())) facts.setText(facts());
        // over the card it reaches down to
        boolean open = parts.stream().anyMatch(part -> part instanceof OverviewRow<?> row && row.isOpen());
        Style.defaultPipeline(getStyle(), style -> style.zIndex(open ? 1 : 0));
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
