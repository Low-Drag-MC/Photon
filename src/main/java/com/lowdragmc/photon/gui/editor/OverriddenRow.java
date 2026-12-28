package com.lowdragmc.photon.gui.editor;

import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ColorPattern;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** A row for something a graph has a value for, and the object playing it may have another. */
public final class OverriddenRow {
    public static final String RESET_CLASS = "__overridden-row_reset__";

    private OverriddenRow() {
    }

    /** Marks {@code row} while {@code overridden}, with a button that takes the graph's value again. */
    public static void attach(ConfiguratorGroup row, BooleanSupplier overridden, Runnable reset) {
        var button = new Button().noText().setOnClick(event -> {
            if (overridden.getAsBoolean()) reset.run();
        });
        button.addClass(RESET_CLASS);
        button.layout(layout -> {
            layout.height(14);
            layout.width(14);
        }).addChild(new UIElement()
                .layout(layout -> {
                    layout.height(10);
                    layout.width(10);
                })
                .style(style -> style.backgroundTexture(Icons.REPLAY).tooltips("photon.shader_graph.variable_reset")));
        row.lineContainer.addChildAt(button, row.tip.getSiblingIndex());
        var shown = new AtomicBoolean(!overridden.getAsBoolean());
        Runnable sync = () -> {
            boolean now = overridden.getAsBoolean();
            if (now == shown.get()) return;
            shown.set(now);
            button.setDisplay(now);
            row.label.setText(row.label.getText().copy()
                    .withStyle(style -> style.withColor(now ? ColorPattern.ORANGE.color : -1)));
        };
        sync.run();
        row.addEventListener(UIEvents.TICK, event -> sync.run());
    }
}
