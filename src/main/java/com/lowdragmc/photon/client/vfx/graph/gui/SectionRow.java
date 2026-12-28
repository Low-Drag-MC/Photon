package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.photon.client.PhotonIcons;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupContext;
import com.lowdragmc.photon.client.vfx.graph.gui.EditorParts.Kind;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

final class SectionRow extends OverviewRow<ContextNodeModel> {
    /** It only stands for its section, which is shown for itself elsewhere. */
    private final boolean standIn;
    @Nullable
    private final Component owner;

    /** @param owner the emitter it is really in, when that is another one */
    SectionRow(VFXGraphView view, ContextNodeModel section, @Nullable Component owner) {
        super(view, section);
        this.owner = owner;
        standIn = owner != null || VFXContext.of(section) instanceof InitializeContext || VFXContext.of(section) instanceof GroupContext;
    }

    boolean isStandIn() {
        return standIn;
    }

    static Component title(ContextNodeModel section) {
        var context = VFXContext.of(section);
        var kind = context == null ? section.getTitle() : context.getDisplayName();
        return context instanceof OutputContext output && !output.name().isEmpty()
                ? Component.empty().append(kind).append(" · " + output.name()) : kind;
    }

    @Override
    protected Component title() {
        return owner == null ? title(getModel()) : Component.translatable("photon.vfx.editor.borrowed", title(getModel()), owner);
    }

    @Override
    protected void dress(UIElement line) {
        EditorParts.head(line, Kind.of(getModel()));
    }

    @Override
    protected void addTools(UIElement line) {
        if (owner != null || view.isReadOnly()) return;
        if (!getModel().getSupportBlockClasses().isEmpty()) {
            line.addChild(EditorParts.button(PhotonIcons.VFX_ADD, EditorParts.BUTTON, "photon.vfx.editor.add_module", event -> view.addModule(getModel(), -1, event.x, event.y)));
        }
        if (!standIn) line.addChild(EditorParts.eye(view, getModel()));
    }

    @Override
    protected ValueText.Summary summary() {
        return EditorParts.isIdle(getModel()) ? new ValueText.Summary(Component.translatable("photon.vfx.editor.grid_spawn"), false) : ValueText.kind(getModel());
    }

    @Override
    protected boolean isInUse() {
        return owner == null && super.isInUse() && !EditorParts.isIdle(getModel());
    }

    @Override
    protected boolean canUnfold() {
        return owner == null && super.canUnfold();
    }

    @Override
    @Nullable
    protected ContextNodeModel section() {
        return owner == null ? getModel() : null;
    }

    @Override
    protected int index(UIEvent event) {
        return isUpper(event) ? getModel().getBlockCount() : 0;
    }
}
