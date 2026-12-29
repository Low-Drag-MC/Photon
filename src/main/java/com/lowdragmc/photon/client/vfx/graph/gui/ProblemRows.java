package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.GraphLogger;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.FlexWrap;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** What is wrong with what is selected, and buttons for what can be done about it. */
final class ProblemRows extends Configurator {
    /** @param at the part of what is selected that it is about, null for all of it */
    record Problem(@Nullable Component at, GraphLogger.Entry entry) {
        Component text() {
            return at == null ? entry.message() : Component.empty().append(at).append(": ").append(entry.message());
        }

        /** What it does lasts only until the graph is read again. */
        Component told() {
            var told = Component.empty().append(entry.level().name()).append(text());
            entry.fixes().forEach(fix -> told.append(fix.name()));
            return told;
        }
    }

    private final VFXGraphView view;
    private final UIElement list = new UIElement();
    private List<Problem> problems = List.of();

    ProblemRows(VFXGraphView view) {
        this.view = view;
        addClass("__vfx-editor_problems__");
        lineContainer.setDisplay(false);
        Style.defaultPipeline(list.getLayout(), layout -> layout.widthPercent(100).gapAll(3).paddingVertical(2));
        addChild(list);
        setDisplay(false);
    }

    void show(List<Problem> now) {
        boolean same = now.stream().map(Problem::told).toList().equals(problems.stream().map(Problem::told).toList());
        problems = now;
        if (same) return;
        list.clearAllChildren();
        for (int i = 0; i < now.size(); i++) list.addChild(row(i));
        setDisplay(!now.isEmpty());
    }

    private UIElement row(int index) {
        var entry = problems.get(index).entry();
        var text = new Label();
        text.setText(problems.get(index).text());
        Style.defaultPipeline(text.getTextStyle(), style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true)
                .textColor(entry.level() == GraphLogger.Level.ERROR ? EditorParts.ERROR : EditorParts.WARNING));
        Style.defaultPipeline(text.getLayout(), layout -> layout.widthPercent(100));
        var row = new UIElement().addChild(text);
        Style.defaultPipeline(row.getLayout(), layout -> layout.widthPercent(100).gapAll(2));
        if (entry.fixes().isEmpty() || view.isReadOnly()) return row;
        var buttons = new UIElement();
        Style.defaultPipeline(buttons.getLayout(), layout -> layout.widthPercent(100).flexDirection(FlexDirection.ROW).flexWrap(FlexWrap.WRAP).gapAll(2));
        for (int i = 0; i < entry.fixes().size(); i++) {
            int which = i;
            buttons.addChild(new Button().setText(entry.fixes().get(i).name()).setOnClick(event -> view.apply(problems.get(index).entry().fixes().get(which))));
        }
        return row.addChild(buttons);
    }
}
