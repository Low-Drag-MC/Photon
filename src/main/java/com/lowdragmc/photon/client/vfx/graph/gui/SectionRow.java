package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** What a section of an emitter is, above its modules. */
final class SectionRow extends OverviewRow<ContextNodeModel> {
    /** It only stands for its section, which is shown for itself elsewhere. */
    private final boolean standIn;
    @Nullable
    private final Component owner;

    /** @param owner the emitter it is really in, when that is another one */
    SectionRow(VFXGraphView view, ContextNodeModel section, @Nullable Component owner) {
        super(view, section);
        this.owner = owner;
        standIn = owner != null || VFXContext.of(section) instanceof InitializeContext;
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
    protected void buildUI() {
        boolean on = EditorParts.isOn(getModel());
        int color = EditorParts.color(getModel());
        Style.defaultPipeline(getLayout(), layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER)
                .height(VFXArrangement.CARD_SECTION).gapAll(3).paddingHorizontal(3));
        Style.defaultPipeline(getStyle(), style -> style.backgroundTexture(new ColorRectTexture(color & 0xFFFFFF | 0x2E000000)));
        var line = new UIElement();
        Style.defaultPipeline(line.getLayout(), layout -> layout.width(2).height(7).flexShrink(0));
        Style.defaultPipeline(line.getStyle(), style -> style.backgroundTexture(new ColorRectTexture(on ? color : EditorParts.FAINT)));
        var title = owner == null ? title(getModel()) : Component.translatable("photon.vfx.editor.borrowed", title(getModel()), owner);
        addChildren(line, EditorParts.filling(title, on && owner == null ? EditorParts.TEXT : EditorParts.FAINT, Horizontal.LEFT));
        if (owner != null || view.isReadOnly()) return;
        if (!getModel().getSupportBlockClasses().isEmpty()) {
            addChild(EditorParts.button(Icons.ADD, 9, "photon.vfx.editor.add_module", event -> view.addModule(getModel(), -1, event.x, event.y)));
        }
        if (!standIn) addChild(EditorParts.eye(view, getModel()));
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
