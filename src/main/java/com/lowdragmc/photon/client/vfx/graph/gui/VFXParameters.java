package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.HeaderConfigurator;
import com.lowdragmc.lowdraglib2.configurator.ui.StringConfigurator;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * What is selected as rows in the inspector: an emitter with all of its sections, a section with its modules, or one
 * module. An input shows its value or what feeds it, with the inputs of that below it, and a button to choose another
 * source.
 */
final class VFXParameters {
    private final VFXGraphView view;
    private final Map<Object, Boolean> folded = new HashMap<>();
    @Nullable
    private UUID shown;
    @Nullable
    private ConfiguratorGroup rows;
    private List<Object> shape = List.of();

    VFXParameters(VFXGraphView view) {
        this.view = view;
    }

    void show(AbstractNodeModel node) {
        shown = node.getUid();
        view.inspector.setHistoryStack(null);
        view.inspector.inspect(IConfigurable.create(group -> {
            rows = group;
            build(node);
        }), null, () -> {
            rows = null;
            shown = null;
        });
    }

    boolean shows(AbstractNodeModel node) {
        return rows != null && node.getUid().equals(shown);
    }

    /** Makes the rows anew when there are others now; values change in the rows themselves. */
    void refresh() {
        if (rows == null || shown == null || !(view.model(shown) instanceof AbstractNodeModel node)) return;
        if (shape.equals(shape(node))) return;
        rows.removeAllConfigurators();
        build(node);
    }

    private void build(AbstractNodeModel node) {
        shape = shape(node);
        var emitter = view.emitterOf(node);
        if (emitter != null && emitter.initialize() == node) {
            settings(rows, (NodeModel) node);
            for (var section : emitter.sections()) {
                rows.addConfigurator(fold(SectionRow.title(section), section, "section", true, group -> {
                    if (section != node) settings(group, section);
                    modules(group, section);
                }));
            }
        } else if (node instanceof ContextNodeModel section) {
            rows.addConfigurator(new HeaderConfigurator(SectionRow.title(section), 0));
            settings(rows, section);
            modules(rows, section);
        } else {
            rows.addConfigurator(new HeaderConfigurator(node instanceof BlockNodeModel block && block.getContextNodeModel() != null
                    ? Component.empty().append(SectionRow.title(block.getContextNodeModel())).append(" ▸ ").append(node.getTitle()) : node.getTitle(), 0));
            rows.addConfigurator(name(node));
            if (node instanceof NodeModel model) settings(rows, model);
        }
    }

    /** What decides which rows there are. */
    private List<Object> shape(AbstractNodeModel node) {
        var shape = new ArrayList<>();
        var emitter = view.emitterOf(node);
        var sections = emitter != null && emitter.initialize() == node ? emitter.sections()
                : node instanceof ContextNodeModel section ? List.of(section) : List.<ContextNodeModel>of();
        if (sections.isEmpty()) shape(node, shape, 0);
        for (var section : sections) {
            shape(section, shape, 0);
            for (var block : section.getBlocks()) shape(block, shape, 0);
        }
        return shape;
    }

    private void shape(AbstractNodeModel node, List<Object> shape, int depth) {
        shape.add(node.getUid());
        shape.add(EditorParts.isOn(node));
        if (!(node instanceof NodeModel model) || depth > DEEPEST) return;
        for (var option : model.getNodeOptions()) {
            shape.add(option.id);
            shape.add(option.portModel.getDataTypeHandle());
        }
        for (var input : model.getInputsByDisplayOrder()) {
            shape.add(input.getUniqueName());
            shape.add(input.getDataTypeHandle());
            var source = VFXOutline.sourceOf(input);
            if (source == null) continue;
            shape.add(source.getUniqueName());
            shape((AbstractNodeModel) source.getNodeModel(), shape, depth + 1);
        }
    }

    // ---- rows --------------------------------------------------------------------------------

    private static final int DEEPEST = 6;

    private FoldGroup fold(Component title, AbstractNodeModel node, String part, boolean open, java.util.function.Consumer<ConfiguratorGroup> rows) {
        return new FoldGroup(title, List.of(node.getUid(), part), open, folded, rows);
    }

    private void modules(ConfiguratorGroup group, ContextNodeModel section) {
        for (var module : section.getBlocks()) {
            var row = fold(ValueText.title(module), module, "module", false, inner -> settings(inner, module));
            if (!EditorParts.isOn(module)) row.label.textStyle(style -> style.textColor(EditorParts.FAINT));
            row.lineContainer.addChild(EditorParts.eye(view, module));
            group.addConfigurator(row);
        }
        if (section.getSupportBlockClasses().isEmpty() || view.isReadOnly()) return;
        var add = new Button();
        add.setText("photon.vfx.editor.add_module").setOnClick(event -> view.addModule(section, -1, event.x, event.y));
        group.addConfigurator(new Configurator().addInlineChild(add));
    }

    private Configurator name(AbstractNodeModel node) {
        var row = new StringConfigurator("photon.vfx.editor.name", node::getName, name -> {
            if (!name.equals(node.getName())) node.setName(name);
        }, "", true);
        row.setTips("photon.vfx.editor.name.tips");
        row.setActive(!view.isReadOnly());
        return row;
    }

    private void settings(ConfiguratorGroup group, NodeModel node) {
        settings(group, node, 0);
    }

    private void settings(ConfiguratorGroup group, NodeModel node, int depth) {
        for (var option : node.getNodeOptions()) constant(group, option.getPortModel(), null);
        for (var input : node.getInputsByDisplayOrder()) {
            if (TypeHandles.EXECUTION_FLOW.equals(input.getDataTypeHandle())) continue;
            var source = VFXOutline.sourceOf(input);
            if (source == null) constant(group, input, source(input));
            else fed(group, input, source, depth);
        }
    }

    /** A value that is set here. {@code extra} goes at the end of its line. */
    private void constant(ConfiguratorGroup group, PortModel port, @Nullable UIElement extra) {
        var made = new ConfiguratorGroup();
        port.buildConfigurator(made);
        if (made.getConfigurators().isEmpty() && extra != null) made.addConfigurator(new Configurator());
        boolean first = true;
        for (var row : List.copyOf(made.getConfigurators())) {
            row.setLabel(port.getDisplayName());
            row.setActive(!view.isReadOnly());
            if (first && extra != null) row.lineContainer.addChild(extra);
            first = false;
            group.addConfigurator(row);
        }
    }

    private void fed(ConfiguratorGroup group, PortModel input, PortModel source, int depth) {
        var node = (AbstractNodeModel) source.getNodeModel();
        boolean shared = view.isShared(node);
        var label = Component.empty().append(input.getDisplayName()).append("  ")
                .append(ValueText.source(source).copy().withColor(ValueText.COMPUTED));
        Configurator row;
        if (!shared && depth < DEEPEST && node instanceof NodeModel model && hasSettings(model)) {
            row = fold(label, node, "source of " + input.getUid(), depth == 0, inner -> settings(inner, model, depth + 1));
        } else {
            row = new Configurator();
            row.setLabel(input.getDisplayName());
            var text = EditorParts.filling(ValueText.source(source), ValueText.COMPUTED, Horizontal.LEFT);
            Style.defaultPipeline(text.getLayout(), layout -> layout.height(14));
            if (shared) {
                text.addEventListener(UIEvents.DOUBLE_CLICK, event -> view.open(node));
                Style.defaultPipeline(text.getStyle(), style -> style.tooltips("photon.vfx.editor.shared.tips"));
            }
            row.addInlineChild(text);
        }
        row.lineContainer.addChild(source(input));
        group.addConfigurator(row);
    }

    private static boolean hasSettings(NodeModel node) {
        return !node.getNodeOptions().isEmpty() || VFXOutline.computes(node);
    }

    /** Opens what an input can take its value from. */
    @Nullable
    private UIElement source(PortModel input) {
        if (view.isReadOnly()) return null;
        var button = EditorParts.button(input.getConnectorUI().getIcon(input.isConnected()).copy().setColor(input.getDataTypeHandle().getTypeColor()), 11,
                "photon.vfx.editor.source", event -> EditorParts.open(view, new ValueSources(view, input).menu(event.x, event.y), event.x, event.y));
        button.addClass("__vfx-editor_source__");
        return button;
    }
}
