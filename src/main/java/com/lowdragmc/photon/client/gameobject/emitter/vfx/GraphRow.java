package com.lowdragmc.photon.client.gameobject.emitter.vfx;

import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.editor.ui.Editor;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphResourceProviderContainer;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaUI;
import com.lowdragmc.photon.gui.editor.resource.GraphLibrary;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

/** Names the graph of an object, and is where a graph of its own begins. */
@OnlyIn(Dist.CLIENT)
final class GraphRow extends Configurator {
    private static final VFXGraphResource LIBRARY = VFXGraphResource.INSTANCE;

    private final VFXConfig config;
    private final Button select = new Button();
    private final Button edit;

    GraphRow(VFXConfig config) {
        super("photon.vfx.config.graph");
        this.config = config;
        setTips("photon.vfx.config.graph.tips");
        select.setOnClick(this::choose);
        select.addClass("__vfx-graph-row_select__");
        Style.defaultPipeline(select.getLayout(), layout -> layout.flex(1).minWidth(0));
        edit = button(Icons.EDIT_FILE, "__vfx-graph-row_edit__", this::edit);
        var add = button(Icons.ADD, "__vfx-graph-row_new__", event -> KilaUI.openMenu(this, event.x, event.y, beginnings(event.currentElement)));
        Style.defaultPipeline(add.getStyle(), style -> style.tooltips("photon.vfx.config.graph.new.tips"));
        var row = new UIElement();
        Style.defaultPipeline(row.getLayout(), layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(2).widthPercent(100));
        addInlineChild(row.addChildren(select, edit, add));
        addEventListener(UIEvents.DRAG_PERFORM, event -> {
            if (!(event.dragHandler.getDraggingObject() instanceof GraphResourceProviderContainer.DraggingGraph graph) || graph.graphResource() != LIBRARY) return;
            set(graph.path());
            event.stopPropagation();
        });
        show();
    }

    private static Button button(IGuiTexture icon, String type, Consumer<UIEvent> click) {
        var button = new Button();
        button.noText().setOnClick(click::accept);
        button.addClass(type);
        var glyph = new UIElement().addClass("__white_icon__").setAllowHitTest(false);
        Style.defaultPipeline(glyph.getLayout(), layout -> layout.width(10).height(10));
        Style.defaultPipeline(glyph.getStyle(), style -> style.backgroundTexture(icon));
        button.addChild(glyph);
        Style.defaultPipeline(button.getLayout(), layout -> layout.width(14).height(14).flexShrink(0));
        return button;
    }

    void show() {
        select.setText(VFXGraphResource.nameOf(config.getGraph()));
        boolean own = GraphLibrary.isEditable(LIBRARY, config.getGraph());
        Style.defaultPipeline(edit.getStyle(), style -> style.tooltips(own ? "photon.vfx.config.graph.edit" : "photon.vfx.config.graph.edit_copy"));
    }

    private void set(IResourcePath path) {
        config.setGraph(path);
        show();
        notifyChanges();
    }

    private void choose(UIEvent event) {
        var ui = event.currentElement.getModularUI();
        if (ui == null) return;
        var previous = config.getGraph();
        LIBRARY.setPathSelectListener(this::set);
        var dialog = LIBRARY.getResourceInstance().createSelectorDialog(event.x, event.y, tag -> { }, () -> set(previous), previous);
        dialog.setOnClose(() -> LIBRARY.setPathSelectListener(null));
        dialog.show(ui);
    }

    private static List<IResourceProvider<CompoundTag>> places() {
        return LIBRARY.getResourceInstance().listWritableProviders();
    }

    private void edit(UIEvent event) {
        var path = config.getGraph();
        if (!GraphLibrary.isEditable(LIBRARY, path)) {
            var tag = LIBRARY.getResourceInstance().getResource(path);
            if (tag == null || places().isEmpty()) return;
            path = add(places().getFirst(), VFXGraphResource.nameOf(path).getString(), tag);
            if (path == null) return;
        }
        open(event.currentElement, path);
    }

    private TreeBuilder.Menu beginnings(UIElement from) {
        var menu = TreeBuilder.Menu.start();
        var places = places();
        var current = LIBRARY.getResourceInstance().getResource(config.getGraph());
        offer(menu, "photon.vfx.config.graph.empty", places, place -> name(from, place, "effect", LIBRARY.serializeGraphResource(LIBRARY.createGraph())));
        if (current != null) offer(menu, "photon.vfx.config.graph.copy", places,
                place -> name(from, place, VFXGraphResource.nameOf(config.getGraph()).getString(), current));
        return menu;
    }

    private static void offer(TreeBuilder.Menu menu, String text, List<IResourceProvider<CompoundTag>> places, Consumer<IResourceProvider<CompoundTag>> chosen) {
        if (places.size() == 1) menu.leaf(text, () -> chosen.accept(places.getFirst()));
        else if (!places.isEmpty()) menu.branch(text, branch -> places.forEach(place -> branch.leaf(place.getType().getIcon(), place.getDisplayName(), () -> chosen.accept(place))));
    }

    private void name(UIElement from, IResourceProvider<CompoundTag> place, String proposed, CompoundTag tag) {
        Dialog.stringEditorDialog("photon.vfx.config.graph.name", proposed, name -> !name.isBlank(), name -> {
            var path = add(place, name, tag);
            if (path != null) open(from, path);
        }).show(from.getModularUI());
    }

    @Nullable
    private IResourcePath add(IResourceProvider<CompoundTag> place, String name, CompoundTag tag) {
        var path = GraphLibrary.add(place, name.strip(), tag.copy());
        if (path != null) set(path);
        return path;
    }

    private static void open(UIElement from, IResourcePath path) {
        var editor = from.getFirstAncestorOfType(Editor.class);
        if (editor != null) GraphLibrary.open(LIBRARY, path, editor);
    }
}
