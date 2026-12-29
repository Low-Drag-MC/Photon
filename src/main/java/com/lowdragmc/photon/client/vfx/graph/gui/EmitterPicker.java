package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.kilagraph.graph.util.NodeDescriptionUI;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemLibraryPanel;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.ItemLibraryItem;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.vfx.graph.EmitterTemplates;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance.Parent;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import dev.vfyjxf.taffy.style.AlignItems;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** Emitters with what they look like: what a new one starts as, or those of the library that another is to follow. */
final class EmitterPicker extends ItemLibraryPanel<EmitterPicker.Start> {

    static final class Start extends ItemLibraryItem {
        private Runnable chosen = () -> {
        };
        /** Null when there is nothing to show of it. */
        @Nullable
        private Supplier<Emitter> emitter;
        private Supplier<GraphPicture> picture = () -> null;
        private String tip;

        private Start(IGuiTexture icon, Component name, String key) {
            setIcon(icon);
            setDisplayName(name);
            setSearchableName(key);
            tip = key + ".tip";
            setKeywords(Component.translatableWithFallback(key + ".keywords", ""));
        }
    }

    private final VFXGraphView view;

    private EmitterPicker(VFXGraphView view, String name, String tip, Consumer<TreeBuilder<Start, Void>> fill) {
        super(view, () -> folder(name));
        this.view = view;
        addClass("__vfx-editor_emitters__");
        title.setText(name);
        tailLabel.setText(tip);
        var root = TreeBuilder.<Start, Void>start(folder(name));
        fill.accept(root);
        var tree = addContentTree();
        tree.setFlattenRoot(true);
        var built = root.build();
        tree.setRoot(built);
        tree.expandNode(built);
        for (var child : built.getChildren()) {
            if (child.getKey().getSearchableName().equals("photon.vfx.template")) tree.expandNode(child);
        }
    }

    /** @param trigger what is to bring its particles; null for a spawner of its own */
    static EmitterPicker adding(VFXGraphView view, Supplier<Vector2f> at, @Nullable NodeModel trigger) {
        return new EmitterPicker(view, "photon.vfx.editor.add_emitter", "graph.double_click_add", root -> {
            root.leaf(built(view, at, trigger, Icons.ADD, "photon.vfx.editor.empty_emitter", false, system -> {
                system.spawner();
                system.output(QuadOutputContext.class);
            }), null);
            if (trigger == null) root.leaf(built(view, at, null, Icons.GRID, "photon.vfx.editor.grid_emitter", true,
                    system -> OutputContext.dress((ContextNodeModel) system.grid(64, 1, 64, new Vector3f(4, 1, 4)).output(SurfaceOutputContext.class).model())), null);
            root.branch(folder("photon.vfx.template"), templates -> EmitterTemplates.all().forEach((id, build) -> {
                var template = built(view, at, trigger, Icons.NODE, "photon.vfx.template." + id, true, build);
                template.picture = () -> GraphPicture.ofTemplate(id);
                templates.leaf(template, null);
            }));
            root.branch(folder("photon.vfx.editor.copied_emitter"), copies -> copies(copies, view, at, trigger));
            root.branch(folder("photon.vfx.inherit.new"), followers -> parents(followers, view, true, parent -> view.follow(parent, at.get(), trigger)));
        });
    }

    static EmitterPicker ofParents(VFXGraphView view, Consumer<Parent> chosen) {
        return new EmitterPicker(view, "photon.vfx.inherit.change", "photon.vfx.editor.double_click_choose", root -> parents(root, view, false, chosen));
    }

    private static Start folder(String key) {
        return new Start(Icons.FOLDER, Component.translatable(key), key);
    }

    /** @param named whether the emitter is called what is picked */
    private static Start built(VFXGraphView view, Supplier<Vector2f> at, @Nullable NodeModel trigger, IGuiTexture icon, String key, boolean named, Consumer<VFXSystemBuilder> build) {
        var name = Component.translatable(key);
        var start = new Start(icon, name, key);
        start.chosen = () -> view.addEmitter(at.get(), named ? name.getString() : "", build, trigger);
        start.emitter = () -> {
            var graph = new VFXGraph(false);
            build.accept(graph.system());
            return VFXOutline.of(graph).emitters().getFirst();
        };
        return start;
    }

    private static void copies(TreeBuilder<Start, Void> tree, VFXGraphView view, Supplier<Vector2f> at, @Nullable NodeModel trigger) {
        for (var entry : VFXGraphResource.INSTANCE.getResourceInstance().listAllResourceEntries()) {
            var saved = VFXLibrary.get(entry.path());
            if (saved == null || saved.problem() != null) continue;
            var emitters = VFXOutline.of(saved.graph()).emitters();
            for (int i = 0; i < emitters.size(); i++) {
                var emitter = emitters.get(i);
                var start = ofLibrary(Icons.COPY, entry.path(), emitter.name(), emitters.size() == 1 ? 0 : i + 1);
                start.tip = "photon.vfx.editor.copied_emitter.tip";
                start.chosen = () -> view.paste(new VFXEdits(saved.graph()).copy(List.of(emitter)), at.get(),
                        emitter.name().isEmpty() ? VFXGraphResource.nameOf(entry.path()).getString() : emitter.name(), trigger);
                start.emitter = () -> emitter;
                tree.leaf(start, null);
            }
        }
    }

    /** @param marked whether to tell them from copies of the same emitters */
    private static void parents(TreeBuilder<Start, Void> tree, VFXGraphView view, boolean marked, Consumer<Parent> chosen) {
        Inheritance.library(view.savedAt()).forEach((path, parents) -> {
            for (int i = 0; i < parents.size(); i++) {
                var parent = parents.get(i);
                var start = ofLibrary(Icons.LINK, path, parent.name(), parents.size() == 1 ? 0 : i + 1);
                if (marked) start.setDisplayName(start.getDisplayName().copy()
                        .append(Component.literal("  · ").append(Component.translatable("photon.vfx.inherit.follows")).withColor(EditorParts.FAINT)));
                start.tip = "photon.vfx.inherit.new.tip";
                start.chosen = () -> chosen.accept(parent);
                start.emitter = () -> VFXOutline.of(VFXGraph.of(parent.initialize())).emitters().stream()
                        .filter(emitter -> emitter.initialize() == parent.initialize()).findFirst().orElseThrow();
                tree.leaf(start, null);
            }
        });
    }

    /** @param number which of the graph's it is, 0 for the only one */
    private static Start ofLibrary(IGuiTexture icon, IResourcePath path, String name, int number) {
        var graph = VFXGraphResource.nameOf(path);
        Component label = number == 0 ? graph : Component.empty().append(graph).append(Component.literal(" ▸ ").withColor(EditorParts.FAINT))
                .append(name.isEmpty() ? Component.translatable("photon.vfx.editor.emitter", number) : Component.literal(name));
        var start = new Start(icon, label, name);
        start.picture = () -> GraphPicture.ifThereIs(path);
        return start;
    }

    @Nullable
    @Override
    protected UIElement createDescriptionUI(Start start) {
        if (start.emitter == null) return null;
        var description = NodeDescriptionUI.create().section(start.getDisplayName().getString())
                .paragraphKey(start.tip);
        var picture = start.picture.get();
        if (picture != null) {
            Style.defaultPipeline(picture.getLayout(), layout -> layout.width(PreviewPicture.SIZE).height(PreviewPicture.SIZE).alignSelf(AlignItems.CENTER));
            description.addChild(picture);
        }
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
