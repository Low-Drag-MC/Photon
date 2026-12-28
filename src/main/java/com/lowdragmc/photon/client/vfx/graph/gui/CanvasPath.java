package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.FlexDirection;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** Goes on where the breadcrumb of the editor ends, down to the module whose canvas is open. */
final class CanvasPath extends UIElement {
    /** @param target what it leads back to; null for where one is */
    record Stop(Component name, @Nullable AbstractNodeModel target) {
    }

    private final VFXGraphView view;
    private List<Stop> stops = List.of();
    /** The breadcrumb is made anew after the view has been put back below it. */
    private boolean renewing;

    CanvasPath(VFXGraphView view) {
        this.view = view;
        addClasses("__graph-breadcrumb__", "__vfx-editor_path__");
        Style.defaultPipeline(getLayout(), layout -> layout.flexDirection(FlexDirection.ROW).heightPercent(100).flexShrink(1).minWidth(0));
        Style.defaultPipeline(getStyle(), style -> style.overflowVisible(false));
    }

    void renew() {
        renewing = true;
    }

    void tick() {
        if (!renewing) return;
        renewing = false;
        linkBreadcrumb();
    }

    void show(List<Stop> stops) {
        if (stops.equals(this.stops)) return;
        this.stops = stops;
        clearAllChildren();
        for (var stop : stops) {
            var arrow = new UIElement().addClass("__graph-breadcrumb_separator__");
            Style.defaultPipeline(arrow.getLayout(), layout -> layout.width(9).heightPercent(100).flexShrink(0).justifyContent(AlignContent.CENTER));
            var icon = new UIElement().addClass("__graph-breadcrumb_separator-icon__");
            Style.defaultPipeline(icon.getLayout(), layout -> layout.width(9).aspectRatio(1));
            Style.defaultPipeline(icon.getStyle(), style -> style.backgroundTexture(Icons.RIGHT_ARROW_NO_BAR_S_LIGHT));
            var button = new Button();
            button.setText(stop.name());
            button.addClass(stop.target == null ? "__graph-breadcrumb_current__" : "__graph-breadcrumb_segment__");
            button.setActive(stop.target != null);
            button.setOnClick(event -> view.reveal(stop.target));
            Style.defaultPipeline(button.getLayout(), layout -> layout.heightPercent(100).flexShrink(stop.target == null ? 1 : 4).minWidth(10));
            button.layout(layout -> layout.justifyContent(AlignContent.FLEX_START));
            button.textStyle(style -> style.textWrap(TextWrap.HOVER_ROLL).textAlignHorizontal(Horizontal.LEFT));
            button.text.layout(layout -> layout.flexShrink(1).minWidth(0));
            button.text.style(style -> style.overflowVisible(false));
            addChildren(arrow.addChild(icon), button);
        }
        linkBreadcrumb();
    }

    /** Its last entry is the graph itself: that leads back too, as long as there is more behind it. */
    private void linkBreadcrumb() {
        view.header.select(".__node-graph-view_header-center__ .__graph-breadcrumb_current__").forEach(element -> {
            if (!(element instanceof Button graph)) return;
            graph.setActive(!stops.isEmpty());
            graph.setOnClick(event -> view.close());
        });
    }
}
