package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.inherit.EmitterLink.Part;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance.Differences;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance.Parent;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance;
import com.lowdragmc.photon.gui.editor.resource.GraphLibrary;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;

/** What the editor has for emitters that follow one of the library. */
final class EmitterParents {
    static final String TAG = "__vfx-editor_parent__";
    private static final int CHANGED = Configurator.OVERRIDDEN_COLOR, ADDED = 0xFF5FBF6A, MISSING = 0xFFE06060;

    private record Known(@Nullable Parent parent, Differences differences) {
        static final Known NONE = new Known(null, Differences.NONE);
    }

    private final VFXGraphView view;
    private final Map<ContextNodeModel, Known> known = new HashMap<>();
    @Nullable
    private VFXOutline outline;

    EmitterParents(VFXGraphView view) {
        this.view = view;
    }

    private Inheritance inheritance() {
        return new Inheritance(view.vfx());
    }

    static boolean isFollowing(Emitter emitter) {
        return Inheritance.linkOf(emitter.initialize()).exists();
    }

    private Known of(@Nullable Emitter emitter) {
        if (emitter == null || view.vfx() == null || !isFollowing(emitter)) return Known.NONE;
        if (outline != view.outline()) {
            outline = view.outline();
            known.clear();
        }
        return known.computeIfAbsent(emitter.initialize(),
                initialize -> new Known(Inheritance.parentOf(Inheritance.linkOf(initialize)), inheritance().differences(emitter)));
    }

    private Differences around(AbstractNodeModel part) {
        return view.vfx() == null ? Differences.NONE : of(view.emitterOf(part)).differences;
    }

    // ---- what differs ------------------------------------------------------------------------

    /** The colour of a part that is not as it is in the parent, 0 for all others. */
    int markOf(AbstractNodeModel part) {
        var differences = around(part);
        return differences.added().contains(part) ? ADDED : differences.changed().containsKey(part) ? CHANGED : 0;
    }

    Component[] explain(AbstractNodeModel part) {
        var differences = around(part);
        if (differences.added().contains(part)) return new Component[]{Component.translatable("photon.vfx.inherit.added")};
        if (!differences.changed().containsKey(part)) return new Component[0];
        var settings = Component.empty();
        for (var setting : differences.changed().get(part)) settings.append(settings.getSiblings().isEmpty() ? "" : ", ").append(called(part, setting));
        return new Component[]{Component.translatable("photon.vfx.inherit.changed", settings)};
    }

    private static Component called(AbstractNodeModel part, String setting) {
        if (part instanceof NodeModel model) {
            for (var option : model.getNodeOptions()) {
                if (Inheritance.option(option.id).equals(setting)) return option.getPortModel().getDisplayName();
            }
            for (var input : model.getInputsById().values()) {
                if (Inheritance.input(input.getUniqueName()).equals(setting)) return input.getDisplayName();
            }
        }
        return Component.translatable("photon.vfx.inherit." + setting);
    }

    /** @param setting null for all of the part */
    void mark(Configurator row, NodeModel part, @Nullable String setting) {
        row.addEventListener(UIEvents.TICK, event -> row.setOverridden(isChanged(part, setting)));
        row.setOverridden(isChanged(part, setting));
        row.addMenuContributor((clicked, menu) -> {
            if (setting == null && clicked != row || view.isReadOnly() || !isChanged(part, setting)) return;
            menu.crossLine();
            menu.leaf(Icons.REPLAY, "photon.vfx.inherit.revert", () -> revert(part, setting));
        });
    }

    boolean isChanged(NodeModel part, @Nullable String setting) {
        var differences = around(part);
        return setting == null ? differences.changed().containsKey(part) : differences.isChanged(part, setting);
    }

    void revert(NodeModel part, @Nullable String setting) {
        var emitter = view.emitterOf(part);
        if (emitter != null) view.edit("photon.vfx.inherit.revert", () -> inheritance().revert(emitter, part, setting));
    }

    // ---- the parent --------------------------------------------------------------------------

    /** Names the parent, says how much differs and leads to {@link #menu}. */
    UIElement tag(Emitter emitter) {
        var tag = EditorParts.row(VFXArrangement.CARD_ROW).addClass(TAG);
        var name = EditorParts.shrinking(EditorParts.FAINT, 7, "__vfx-editor_faint__");
        var count = EditorParts.text(Component.empty(), CHANGED);
        Style.defaultPipeline(count.getTextStyle(), style -> style.fontSize(7));
        tag.addChildren(EditorParts.button(Icons.LINK, EditorParts.BUTTON, "photon.vfx.inherit",
                event -> EditorParts.open(tag, menu(emitter), event.x, event.y)), name, EditorParts.space(), count);
        tag.addEventListener(UIEvents.DOUBLE_CLICK, event -> {
            if (event.button != 0) return;
            open(emitter);
            event.stopPropagation();
        });
        tag.addEventListener(UIEvents.TICK, event -> describe(emitter, tag, name, count));
        describe(emitter, tag, name, count);
        return tag;
    }

    private void describe(Emitter emitter, UIElement tag, Label name, Label count) {
        var link = Inheritance.linkOf(emitter.initialize());
        if (!link.exists()) return;
        var about = of(emitter);
        boolean missing = about.parent == null;
        var called = Component.empty().append(VFXGraphResource.nameOf(link.vfxGraph())).append(link.name().isEmpty() ? "" : " ▸ " + link.name());
        var text = missing ? Component.translatable("photon.vfx.inherit.missing", called) : called;
        if (!text.equals(name.getText())) {
            name.setText(text);
            Style.defaultPipeline(name.getTextStyle(), style -> style.textColor(missing ? MISSING : EditorParts.FAINT));
            Style.defaultPipeline(tag.getStyle(), style -> style.tooltips(missing ? "photon.vfx.inherit.missing.tips" : "photon.vfx.inherit.tips"));
        }
        int differences = about.differences.count();
        var number = differences == 0 ? Component.empty() : Component.translatable("photon.vfx.inherit.count", differences);
        if (!number.equals(count.getText())) count.setText(number);
    }

    TreeBuilder.Menu menu(Emitter emitter) {
        var menu = TreeBuilder.Menu.start();
        addTo(menu, emitter);
        return menu;
    }

    void addTo(TreeBuilder.Menu menu, Emitter emitter) {
        var about = of(emitter);
        if (about.parent != null) menu.leaf("photon.vfx.inherit.open", () -> open(emitter));
        if (view.isReadOnly()) return;
        if (about.parent != null && about.differences.count() > 0) {
            menu.leaf(Icons.REPLAY, "photon.vfx.inherit.revert_all",
                    () -> view.edit("photon.vfx.inherit.revert_all", () -> inheritance().revertAll(emitter)));
        }
        if (about.parent != null && !about.differences.removed().isEmpty()) {
            menu.branch("photon.vfx.inherit.restore", branch -> {
                var names = new HashSet<String>();
                for (var part : about.differences.removed()) {
                    branch.leaf(distinct(names, nameOf(about.parent, part)),
                            () -> view.edit("photon.vfx.inherit.restore", () -> inheritance().restore(emitter, part)));
                }
            });
        }
        menu.crossLine();
        menu.branch("photon.vfx.inherit.change", branch -> pick(branch,
                parent -> view.edit("photon.vfx.inherit.change", () -> inheritance().follow(emitter.initialize(), parent))));
        menu.leaf("photon.vfx.inherit.release", () -> view.edit("photon.vfx.inherit.release", () -> inheritance().release(emitter.initialize())));
    }

    private void open(Emitter emitter) {
        var parent = of(emitter).parent;
        if (parent != null) view.enter(parent.path(), parent.initialize().getUid());
    }

    private static Component nameOf(Parent parent, Part part) {
        var saved = VFXLibrary.get(parent.path());
        var model = saved == null ? null : saved.graph().graphModel.getModel(part.id());
        return switch (model) {
            case BlockNodeModel module when module.getContextNodeModel() != null ->
                    Component.empty().append(SectionRow.title(module.getContextNodeModel())).append(" ▸ ").append(ValueText.title(module));
            case ContextNodeModel section -> SectionRow.title(section);
            case null, default -> Component.literal(part.kind());
        };
    }

    /** Entries of a menu with the same name would be one. */
    private static Component distinct(Set<String> names, Component name) {
        if (names.add(name.getString())) return name;
        int number = 2;
        while (!names.add(name.getString() + " (" + number + ")")) number++;
        return Component.empty().append(name).append(" (" + number + ")");
    }

    // ---- following one -----------------------------------------------------------------------

    void addInherited(TreeBuilder.Menu menu, Consumer<Parent> chosen) {
        menu.branch(Icons.LINK, "photon.vfx.inherit.new", branch -> pick(branch, chosen));
    }

    private void pick(TreeBuilder.Menu menu, Consumer<Parent> chosen) {
        var library = Inheritance.library(view.savedAt());
        if (library.isEmpty()) menu.disabledLeaf("photon.vfx.inherit.none");
        var graphs = new HashSet<String>();
        library.forEach((path, parents) -> {
            var graph = distinct(graphs, VFXGraphResource.nameOf(path));
            if (parents.size() == 1) {
                menu.leaf(graph, () -> chosen.accept(parents.getFirst()));
                return;
            }
            menu.branch(graph, branch -> {
                var names = new HashSet<String>();
                for (int i = 0; i < parents.size(); i++) {
                    var parent = parents.get(i);
                    var name = parent.name().isEmpty() ? Component.translatable("photon.vfx.editor.emitter", i + 1) : Component.literal(parent.name());
                    branch.leaf(distinct(names, name), () -> chosen.accept(parent));
                }
            });
        });
    }

    void inherit(Parent parent, Vector2f at) {
        var added = new ContextNodeModel[1];
        view.edit("photon.vfx.editor.add_emitter", () -> added[0] = inheritance().inherit(parent, at));
        view.choose(added[0]);
    }

    void addPublish(TreeBuilder.Menu menu, Emitter emitter) {
        menu.branch("photon.vfx.inherit.publish", branch -> {
            for (var provider : VFXGraphResource.INSTANCE.getResourceInstance().listWritableProviders()) {
                branch.leaf(provider.getType().getIcon(), provider.getDisplayName(), () -> publish(emitter, provider));
            }
        });
    }

    /** Saves a copy of {@code emitter} as a graph of its own, and has it follow that. */
    void publish(Emitter emitter, IResourceProvider<CompoundTag> provider) {
        var alone = new VFXGraph(false);
        alone.graphModel.setReferenceResolver(view.vfx().graphModel.getReferenceResolver());
        new VFXEdits(alone).pasteEmitters(new VFXEdits(view.vfx()).copy(List.of(emitter)), new Vector2f(), null);
        IResourcePath path = GraphLibrary.add(provider, emitter.name().isEmpty() ? "emitter" : emitter.name(), VFXGraphResource.INSTANCE.serializeGraphResource(alone));
        var copy = path == null ? List.<Parent>of() : Inheritance.parentsIn(path);
        if (copy.isEmpty()) return;
        view.edit("photon.vfx.inherit.publish", () -> inheritance().followCopy(emitter, copy.getFirst()));
        view.choose(emitter.initialize());
    }
}
