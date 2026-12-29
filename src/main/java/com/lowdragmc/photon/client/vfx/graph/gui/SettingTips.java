package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.kilagraph.graph.util.INodeDescription;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.gui.ui.event.HoverTooltips;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeOption;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.utils.LocalizationUtils;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.Nullable;

/** What the description of a node says about one of its settings, for whoever points at the name of that. */
final class SettingTips {
    private static final int WIDEST = 220;

    private SettingTips() {
    }

    static void input(Configurator row, PortModel input) {
        show(row, EditorParts.labelOf(input), key((AbstractNodeModel) input.getNodeModel(), ".in." + input.getName()), List.of());
    }

    static void option(Configurator row, NodeOption option) {
        var node = (AbstractNodeModel) option.getPortModel().getNodeModel();
        var key = key(node, ".option." + option.getId() + ".tooltip");
        if (key == null) return;
        var choices = new ArrayList<Component>();
        if (VFXGraph.nodeOf(node) instanceof INodeDescription described) {
            for (var choice : described.optionChoices(option.getId())) {
                if (LocalizationUtils.exist(key + "." + choice)) choices.add(Component.empty().append(described.optionChoiceLabel(option.getId(), choice).copy().withColor(ValueText.VALUE))
                        .append(": ").append(Component.translatable(key + "." + choice)));
            }
        }
        show(row, EditorParts.labelOf(option.getPortModel()), key, choices);
    }

    @Nullable
    private static String key(AbstractNodeModel model, String setting) {
        var node = VFXGraph.nodeOf(model);
        var attribute = node == null ? null : node.getClass().getAnnotation(NodeAttribute.class);
        var key = attribute == null ? null : "kg.node." + attribute.name() + setting;
        return key != null && LocalizationUtils.exist(key) ? key : null;
    }

    private static void show(Configurator row, Component name, @Nullable String key, List<Component> choices) {
        if (key == null) return;
        row.label.addEventListener(UIEvents.HOVER_TOOLTIPS, event -> {
            var tips = HoverTooltips.empty().append(name.copy().withColor(EditorParts.TEXT));
            for (var line : lines(Component.translatable(key).withColor(EditorParts.FAINT))) tips = tips.append(line);
            for (var choice : choices) {
                for (var line : lines(choice.copy().withColor(EditorParts.FAINT))) tips = tips.append(line);
            }
            event.hoverTooltips = tips;
        });
    }

    /** Tooltips are as wide as the screen by themselves. */
    private static List<Component> lines(Component text) {
        var lines = new ArrayList<Component>();
        for (var part : Minecraft.getInstance().font.getSplitter().splitLines(text, WIDEST, Style.EMPTY)) {
            var line = Component.empty();
            part.visit((style, words) -> {
                line.append(Component.literal(words).withStyle(style));
                return Optional.empty();
            }, Style.EMPTY);
            lines.add(line);
        }
        return lines;
    }
}
