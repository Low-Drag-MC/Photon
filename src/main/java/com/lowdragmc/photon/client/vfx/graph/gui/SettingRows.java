package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeOption;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.wire.WireModel;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import org.jetbrains.annotations.Nullable;

/** The settings of a node as rows. An input that is wired has the inputs of what feeds it below it. */
final class SettingRows {
    private static final int DEEPEST = 6;

    private final VFXGraphView view;
    private final Map<Object, Boolean> folded;

    /** @param folded which of the rows are, to outlive them */
    SettingRows(VFXGraphView view, Map<Object, Boolean> folded) {
        this.view = view;
        this.folded = folded;
    }

    static boolean any(NodeModel node) {
        return node.getNodeOptions().stream().anyMatch(option -> option.getPortModel().isConfiguratorEnabled())
                || node.getInputsByDisplayOrder().stream().anyMatch(port -> VFXOutline.isValue(port) && !VFXBlock.isUnset(port));
    }

    /** What decides which rows there are; values change in the rows themselves. */
    void shape(AbstractNodeModel node, List<Object> shape) {
        shape(node, shape, 0);
        if (VFXContext.of(node) instanceof EventContext) shape.add(view.parametersOf(node));
    }

    private static void shape(AbstractNodeModel node, List<Object> shape, int depth) {
        shape.add(node.getUid());
        shape.add(EditorParts.isOn(node));
        if (!(node instanceof NodeModel model) || depth > DEEPEST) return;
        for (var option : model.getNodeOptions()) {
            shape.add(option.id);
            shape.add(option.portModel.getDataTypeHandle());
        }
        if (TriggerBlock.is(node)) targetsOf(model).forEach(target -> {
            shape.add(target.getUid());
            shape.add(VFXContext.of(target) instanceof InitializeContext initialize ? initialize.name() : "");
        });
        for (var input : model.getInputsByDisplayOrder()) {
            shape.add(input.getUniqueName());
            shape.add(input.getDataTypeHandle());
            shape.add(VFXBlock.isUnset(input));
            var source = VFXOutline.sourceOf(input);
            if (source == null) continue;
            shape.add(source.getUniqueName());
            shape((AbstractNodeModel) source.getNodeModel(), shape, depth + 1);
        }
    }

    FoldGroup fold(Component title, AbstractNodeModel node, String part, boolean open, Consumer<ConfiguratorGroup> rows) {
        return new FoldGroup(title, List.of(node.getUid(), part), open, folded, rows);
    }

    void add(ConfiguratorGroup group, NodeModel node) {
        add(group, node, 0);
    }

    private void add(ConfiguratorGroup group, NodeModel node, int depth) {
        var context = depth == 0 ? VFXContext.of(node) : null;
        if (TriggerBlock.is(node)) targets(group, node);
        var condition = VFXBlock.dependsOn(node);
        if (condition != null && !VFXBlock.isUnset(condition)) input(group, condition, depth);
        var sections = new LinkedHashMap<String, List<Consumer<ConfiguratorGroup>>>();
        if (context != null) context.sections().forEach(section -> sections.put(section, new ArrayList<>()));
        PortModel early = null;
        for (var option : node.getNodeOptions()) {
            if (context instanceof MeshOutputContext && option.id.equals(OutputContext.LOOK)) {
                // it takes the place of the first row there
                early = node.getInputsById().get(MeshOutputContext.MESH);
                input(group, early, depth);
                if (VFXOutline.sourceOf(early) == null) {
                    group.getConfigurators().getLast().addInlineChild(EditorParts.filling(Component.translatable("photon.vfx.editor.mesh_of_look"), EditorParts.FAINT, Horizontal.LEFT));
                }
            }
            var section = context == null ? null : context.section(option.id);
            if (section == null) option(group, option, depth);
            else sections.get(section).add(inner -> option(inner, option, depth));
        }
        for (var input : node.getInputsByDisplayOrder()) {
            if (!VFXOutline.isValue(input) || input == condition || input == early) continue;
            var section = context == null ? null : context.section(input.getUniqueName());
            if (section == null) input(group, input, depth);
            else sections.get(section).add(inner -> input(inner, input, depth));
        }
        if (context instanceof EventContext) parameters(group, node);
        sections.forEach((name, rows) -> group.addConfigurators(fold(Component.translatable("vfx.section." + name), node, name, false,
                inner -> rows.forEach(row -> row.accept(inner)))));
    }

    /** What can be sent along, called what it has to be called there. */
    private void parameters(ConfiguratorGroup group, NodeModel event) {
        var parameters = view.parametersOf(event);
        var rows = fold(Component.translatable("photon.vfx.editor.parameters"), event, "parameters", true, inner -> {
            for (var parameter : parameters) {
                var row = new Configurator();
                row.setLabel(Component.literal(parameter.key()));
                var type = Component.translatable("vfx.choice." + parameter.type().glsl());
                var text = parameter.key().equals(parameter.name()) ? Component.empty().append(AttributeOption.nameOf(parameter)).append(" · ").append(type) : type;
                row.addInlineChild(EditorParts.filling(text, ValueText.VALUE, Horizontal.LEFT));
                inner.addConfigurator(row);
            }
            if (!parameters.isEmpty()) return;
            var none = new Configurator();
            none.addInlineChild(EditorParts.filling(Component.translatable("photon.vfx.editor.parameters.none"), EditorParts.FAINT, Horizontal.LEFT));
            inner.addConfigurator(none);
        });
        rows.setTips("photon.vfx.editor.parameters.tips");
        group.addConfigurator(rows);
    }

    private void targets(ConfiguratorGroup group, NodeModel trigger) {
        var row = new Configurator("photon.vfx.editor.sets_off");
        row.setTips("photon.vfx.editor.sets_off.tips");
        var names = targetsOf(trigger).map(view::nameOfTarget).toList();
        var choose = new Button();
        choose.setText(names.isEmpty() ? Component.translatable("photon.vfx.editor.sets_off.none") : ComponentUtils.formatList(names, Component.literal(", ")));
        choose.setOnClick(event -> EditorParts.open(view, view.targetMenu(trigger, event.x, event.y), event.x, event.y));
        choose.setActive(!view.isReadOnly());
        choose.addClass("__vfx-editor_targets__");
        Style.defaultPipeline(choose.getLayout(), layout -> layout.flex(1).minWidth(0));
        row.addInlineChild(choose);
        group.addConfigurator(row);
    }

    private static Stream<ContextNodeModel> targetsOf(NodeModel trigger) {
        return trigger.getOutputsById().get(TriggerBlock.EVENT).getConnectedWires().stream().map(WireModel::getToPort).filter(Objects::nonNull)
                .map(PortModel::getNodeModel).filter(ContextNodeModel.class::isInstance).map(ContextNodeModel.class::cast);
    }

    private void input(ConfiguratorGroup group, PortModel input, int depth) {
        var source = VFXOutline.sourceOf(input);
        var setting = depth == 0 ? Inheritance.input(input.getUniqueName()) : null;
        if (source == null) constant(group, input, source(input), setting, row -> SettingTips.input(row, input));
        else fed(group, input, source, depth, setting);
    }

    private void option(ConfiguratorGroup group, NodeOption option, int depth) {
        constant(group, option.getPortModel(), null, depth == 0 ? Inheritance.option(option.id) : null, row -> SettingTips.option(row, option));
    }

    /**
     * @param extra   goes at the end of the line
     * @param setting what an emitter that inherits knows it by; null inside of what is computed for one
     */
    private void constant(ConfiguratorGroup group, PortModel port, @Nullable UIElement extra, @Nullable String setting, Consumer<Configurator> explain) {
        var made = new ConfiguratorGroup();
        port.buildConfigurator(made);
        if (made.getConfigurators().isEmpty() && extra != null) made.addConfigurator(new Configurator());
        boolean first = true;
        for (var row : List.copyOf(made.getConfigurators())) {
            // rows of their own names belong to an option without one
            if (!port.getDisplayName().getString().isEmpty()) {
                row.setLabel(EditorParts.labelOf(port));
                explain.accept(row);
            }
            row.setActive(!view.isReadOnly());
            if (first && extra != null) row.lineContainer.addChild(extra);
            first = false;
            if (setting != null) view.parents.mark(row, (NodeModel) port.getNodeModel(), setting);
            group.addConfigurator(row);
        }
    }

    private void fed(ConfiguratorGroup group, PortModel input, PortModel source, int depth, @Nullable String setting) {
        var node = (AbstractNodeModel) source.getNodeModel();
        boolean shared = view.isShared(node);
        var label = Component.empty().append(EditorParts.labelOf(input)).append("  ")
                .append(ValueText.source(source).copy().withColor(ValueText.COMPUTED));
        Configurator row;
        if (!shared && depth < DEEPEST && node instanceof NodeModel model && any(model)) {
            row = fold(label, node, "source of " + input.getUid(), depth == 0, inner -> add(inner, model, depth + 1));
        } else {
            row = new Configurator();
            row.setLabel(EditorParts.labelOf(input));
            var text = EditorParts.filling(ValueText.source(source), ValueText.COMPUTED, Horizontal.LEFT);
            text.addClasses("__vfx-editor_value__", "__vfx-editor_computed__");
            Style.defaultPipeline(text.getLayout(), layout -> layout.height(14));
            if (shared) {
                text.addEventListener(UIEvents.DOUBLE_CLICK, event -> view.open(node));
                Style.defaultPipeline(text.getStyle(), style -> style.tooltips("photon.vfx.editor.shared.tips"));
            }
            row.addInlineChild(text);
        }
        SettingTips.input(row, input);
        row.lineContainer.addChild(source(input));
        if (setting != null) view.parents.mark(row, (NodeModel) input.getNodeModel(), setting);
        group.addConfigurator(row);
    }

    @Nullable
    private UIElement source(PortModel input) {
        if (view.isReadOnly()) return null;
        var button = EditorParts.button(input.getConnectorUI().getIcon(input.isConnected()).copy().setColor(input.getDataTypeHandle().getTypeColor()), 11,
                "photon.vfx.editor.source", event -> EditorParts.open(view, new ValueSources(view, input).menu(event.x, event.y), event.x, event.y));
        button.addClass("__vfx-editor_source__");
        return button;
    }
}
