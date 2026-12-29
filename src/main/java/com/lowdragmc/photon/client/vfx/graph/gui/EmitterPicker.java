package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.kilagraph.graph.util.NodeDescriptionUI;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemLibraryPanel;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.ItemLibraryItem;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.EmitterTemplates;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** What a new emitter starts as: an empty one, a template, or one of the library, as a copy or to follow it. */
final class EmitterPicker extends ItemLibraryPanel<EmitterPicker.Start> {

    static final class Start extends ItemLibraryItem {
        private Runnable chosen = () -> {
        };
        /** Null when there is nothing to show of it. */
        @Nullable
        private Supplier<Emitter> emitter;

        private Start(IGuiTexture icon, Component name, String key) {
            setIcon(icon);
            setDisplayName(name);
            setSearchableName(key);
            setKeywords(Component.translatableWithFallback(key + ".keywords", ""));
        }
    }

    private final VFXGraphView view;
    private final Supplier<Vector2f> at;

    EmitterPicker(VFXGraphView view, Supplier<Vector2f> at) {
        super(view, () -> folder("photon.vfx.editor.add_emitter"));
        this.view = view;
        this.at = at;
        addClass("__vfx-editor_emitters__");
        title.setText("photon.vfx.editor.add_emitter");
        tailLabel.setText("graph.double_click_add");
        var root = TreeBuilder.<Start, Void>start(folder("photon.vfx.editor.add_emitter"));
        root.leaf(built(Icons.ADD, "photon.vfx.editor.empty_emitter", "", system -> {
            system.spawner();
            system.output(QuadOutputContext.class);
        }), null);
        root.leaf(built(Icons.GRID, "photon.vfx.editor.grid_emitter", "grid",
                system -> system.grid(64, 1, 64, new Vector3f(4, 1, 4)).output(SurfaceOutputContext.class)), null);
        root.branch(folder("photon.vfx.template"), templates -> EmitterTemplates.all().forEach((id, build) ->
                templates.leaf(built(Icons.NODE, "photon.vfx.template." + id, id, build), null)));
        root.branch(folder("photon.vfx.editor.copied_emitter"), this::copies);
        root.branch(folder("photon.vfx.inherit.new"), this::followers);
        var tree = addContentTree();
        tree.setFlattenRoot(true);
        var built = root.build();
        tree.setRoot(built);
        tree.expandNode(built);
        for (var child : built.getChildren()) {
            if (child.getKey().getSearchableName().equals("photon.vfx.template")) tree.expandNode(child);
        }
    }

    private static Start folder(String key) {
        return new Start(Icons.FOLDER, Component.translatable(key), key);
    }

    private Start built(IGuiTexture icon, String key, String name, Consumer<VFXSystemBuilder> build) {
        var start = new Start(icon, Component.translatable(key), key);
        start.chosen = () -> view.addEmitter(at.get(), name, build);
        start.emitter = () -> {
            var graph = new VFXGraph(false);
            build.accept(graph.system());
            return VFXOutline.of(graph).emitters().getFirst();
        };
        return start;
    }

    private void copies(TreeBuilder<Start, Void> tree) {
        for (var entry : VFXGraphResource.INSTANCE.getResourceInstance().listAllResourceEntries()) {
            var saved = VFXLibrary.get(entry.path());
            if (saved == null || saved.problem() != null) continue;
            var emitters = VFXOutline.of(saved.graph()).emitters();
            var graph = VFXGraphResource.nameOf(entry.path());
            for (int i = 0; i < emitters.size(); i++) {
                var emitter = emitters.get(i);
                var start = ofLibrary(Icons.COPY, graph, emitter.name(), emitters.size() == 1 ? 0 : i + 1);
                start.chosen = () -> view.paste(new VFXEdits(saved.graph()).copy(List.of(emitter)), at.get(),
                        emitter.name().isEmpty() ? graph.getString() : emitter.name());
                start.emitter = () -> emitter;
                tree.leaf(start, null);
            }
        }
    }

    private void followers(TreeBuilder<Start, Void> tree) {
        Inheritance.library(view.savedAt()).forEach((path, parents) -> {
            for (int i = 0; i < parents.size(); i++) {
                var parent = parents.get(i);
                var start = ofLibrary(Icons.LINK, VFXGraphResource.nameOf(path), parent.name(), parents.size() == 1 ? 0 : i + 1);
                start.chosen = () -> view.follow(parent, at.get());
                start.emitter = () -> VFXOutline.of(VFXGraph.of(parent.initialize())).emitters().stream()
                        .filter(emitter -> emitter.initialize() == parent.initialize()).findFirst().orElseThrow();
                tree.leaf(start, null);
            }
        });
    }

    /** @param number which of the graph's it is, 0 for the only one */
    private static Start ofLibrary(IGuiTexture icon, Component graph, String name, int number) {
        Component label = number == 0 ? graph : Component.empty().append(graph).append(Component.literal(" ▸ ").withColor(EditorParts.FAINT))
                .append(name.isEmpty() ? Component.translatable("photon.vfx.editor.emitter", number) : Component.literal(name));
        return new Start(icon, label, name);
    }

    @Nullable
    @Override
    protected UIElement createDescriptionUI(Start start) {
        if (start.emitter == null) return null;
        var description = NodeDescriptionUI.create().section(start.getDisplayName().getString())
                .paragraphKey(start.getSearchableName() + ".tip");
        var emitter = start.emitter.get();
        for (var section : emitter.sections()) {
            var modules = Component.empty();
            for (var module : section.getBlocks()) modules.append(modules.getSiblings().isEmpty() ? "" : ", ").append(ValueText.title(module));
            description.paragraph(Component.empty().append(EditorParts.nameOf(VFXContext.of(section).getClass()).copy().withStyle(ChatFormatting.WHITE)).append("  ").append(modules));
        }
        return description.build();
    }

    void open(float x, float y) {
        show(x, y, start -> {
            if (start != null) start.chosen.run();
        });
    }
}
