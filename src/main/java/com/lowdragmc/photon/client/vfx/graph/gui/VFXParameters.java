package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.HeaderConfigurator;
import com.lowdragmc.lowdraglib2.configurator.ui.StringConfigurator;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.group.GroupInputNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** What is selected as rows in the inspector. An input that is wired has the inputs of what feeds it below it. */
final class VFXParameters {
    private final VFXGraphView view;
    private final SettingRows settings;
    @Nullable
    private UUID shown;
    @Nullable
    private UUID last;
    @Nullable
    private ConfiguratorGroup rows;
    private List<Object> shape = List.of();
    /** Where someone was typing when the rows should have become others, as the name of an input: they do once that is over. */
    @Nullable
    private TextField typing;
    private final ProblemRows problems;

    VFXParameters(VFXGraphView view) {
        this.view = view;
        settings = new SettingRows(view, new HashMap<>());
        problems = new ProblemRows(view);
    }

    void show(AbstractNodeModel node) {
        if (!node.getUid().equals(last)) view.inspector.scrollerView.verticalScroller.setValue(0f);
        last = shown = node.getUid();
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
        typing = shape.equals(shape(node)) ? null : EditorParts.typedIn(rows);
        if (typing == null && !shape.equals(shape(node))) remake(node);
    }

    void catchUp() {
        // rows must not move away from under a hand
        if (rows != null && !view.isHandOn() && EditorParts.typedIn(rows) == null) tellProblems();
        if (typing == null || !view.hasEntered() && rows != null && EditorParts.typedIn(rows) == typing) return;
        typing = null;
        if (rows != null && shown != null && view.model(shown) instanceof AbstractNodeModel node) remake(node);
    }

    private void remake(AbstractNodeModel node) {
        rows.removeAllConfigurators();
        build(node);
    }

    private void tellProblems() {
        if (shown == null || !(view.model(shown) instanceof AbstractNodeModel node)) return;
        var emitter = view.emitterOf(node);
        var said = new ArrayList<ProblemRows.Problem>();
        for (var section : emitter != null && emitter.initialize() == node ? emitter.sections() : node instanceof ContextNodeModel own ? List.of(own) : List.<ContextNodeModel>of()) {
            for (var entry : view.problemsOf(section)) said.add(new ProblemRows.Problem(section == node ? null : SectionRow.title(section), entry));
            for (var module : section.getBlocks()) {
                for (var entry : view.problemsOf(module)) said.add(new ProblemRows.Problem(ValueText.title(module), entry));
            }
        }
        if (!(node instanceof ContextNodeModel)) {
            for (var entry : node instanceof BlockNodeModel ? view.problemsOf(node) : view.getLogged(node)) said.add(new ProblemRows.Problem(null, entry));
        }
        problems.show(said);
    }

    private void build(AbstractNodeModel node) {
        shape = shape(node);
        rows.addConfigurator(problems);
        tellProblems();
        var emitter = view.emitterOf(node);
        if (emitter != null && emitter.initialize() == node) {
            if (EmitterParents.isFollowing(emitter)) {
                var row = new Configurator("photon.vfx.inherit.parent");
                row.addInlineChild(view.parents.tag(emitter));
                rows.addConfigurator(row);
            }
            settings.add(rows, (NodeModel) node);
            for (var section : emitter.sections()) {
                rows.addConfigurator(settings.fold(SectionRow.title(section), section, "section", true, group -> {
                    if (section != node) settings.add(group, section);
                    modules(group, section);
                }));
            }
        } else if (node instanceof ContextNodeModel section) {
            rows.addConfigurator(new HeaderConfigurator(SectionRow.title(section), 0));
            settings.add(rows, section);
            modules(rows, section);
        } else {
            rows.addConfigurator(new HeaderConfigurator(node instanceof BlockNodeModel block && block.getContextNodeModel() != null
                    ? Component.empty().append(SectionRow.title(block.getContextNodeModel())).append(" ▸ ").append(node.getTitle()) : node.getTitle(), 0));
            if (!(VFXGraph.nodeOf(node) instanceof GroupInputNode)) rows.addConfigurator(name(node));
            if (node instanceof NodeModel model) settings.add(rows, model);
        }
    }

    /** What decides which rows there are. */
    private List<Object> shape(AbstractNodeModel node) {
        var shape = new ArrayList<>();
        var emitter = view.emitterOf(node);
        var sections = emitter != null && emitter.initialize() == node ? emitter.sections()
                : node instanceof ContextNodeModel section ? List.of(section) : List.<ContextNodeModel>of();
        if (sections.isEmpty()) SettingRows.shape(node, shape);
        if (emitter != null && emitter.initialize() == node) shape.add(EmitterParents.isFollowing(emitter));
        for (var section : sections) {
            SettingRows.shape(section, shape);
            for (var block : section.getBlocks()) SettingRows.shape(block, shape);
        }
        return shape;
    }

    private void modules(ConfiguratorGroup group, ContextNodeModel section) {
        for (var module : section.getBlocks()) {
            var row = settings.fold(ValueText.title(module), module, "module", false, inner -> settings.add(inner, module));
            if (!EditorParts.isOn(module)) row.label.textStyle(style -> style.textColor(EditorParts.FAINT));
            row.lineContainer.addChild(EditorParts.eye(view, module));
            view.parents.mark(row, module, null);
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
}
