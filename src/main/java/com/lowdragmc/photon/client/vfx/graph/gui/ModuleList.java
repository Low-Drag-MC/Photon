package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.BlockLibraryItem;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.ItemLibrary;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.ItemLibraryItem;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.block.GridBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupBlock;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups.Group;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

final class ModuleList {
    private static final List<String> KINDS = List.of("vfx_spawning", "vfx_position", "vfx_velocity", "vfx_attribute", "vfx_force",
            "vfx_collision", "vfx_grid", "vfx_orientation", "vfx_output", "vfx_event");

    private ModuleList() {
    }

    /** A module group. */
    static final class GroupItem extends BlockLibraryItem {
        final Group group;

        GroupItem(Group group) {
            super(group.name(), GroupBlock.class);
            this.group = group;
            setIcon(Icons.FOLDER);
            setDisplayName(group.path() == null ? group.ref().label()
                    : Component.empty().append(group.ref().label()).append(Component.literal("  ").append(VFXGraphResource.nameOf(group.path())).withColor(EditorParts.FAINT)));
            setSearchableName(group.name());
        }
    }

    /** A trigger with an emitter of ribbons already joined to it. */
    static final class TrailItem extends BlockLibraryItem {
        TrailItem() {
            super("photon.vfx.editor.leave_trail", TriggerBlock.class);
        }
    }

    /** @param here where the graph itself is saved */
    static void show(ItemLibrary library, ContextNodeModel section, @Nullable IResourcePath here) {
        var kinds = new LinkedHashMap<String, List<BlockLibraryItem>>();
        KINDS.forEach(kind -> kinds.put(kind, new ArrayList<>()));
        boolean loose = VFXOutline.of(VFXGraph.of(section)).emitters().stream().anyMatch(emitter -> !emitter.isGrid() && emitter.sections().contains(section));
        for (var type : section.getSupportBlockClasses()) {
            var attribute = type.getAnnotation(NodeAttribute.class);
            if (attribute == null || type == GroupBlock.class || loose && GridBlock.class.isAssignableFrom(type)) continue;
            var group = attribute.group();
            kinds.computeIfAbsent(group.substring(group.lastIndexOf('/') + 1), key -> new ArrayList<>()).add(new BlockLibraryItem(attribute.name(), type));
        }
        if (loose && section.getSupportBlockClasses().contains(TriggerBlock.class)) kinds.get("vfx_event").add(new TrailItem());
        var groups = new ArrayList<>(VFXGroups.in(null, VFXGraph.of(section)));
        VFXGroups.library().forEach((path, saved) -> {
            if (!path.equals(here)) groups.addAll(saved);
        });
        groups.removeIf(group -> !VFXGroups.takes(VFXContext.of(section), group));
        kinds.put("vfx_group", groups.stream().<BlockLibraryItem>map(GroupItem::new).toList());
        var root = TreeBuilder.<ItemLibraryItem, Void>start(new ItemLibraryItem().setIcon(Icons.NODE)
                .setDisplayName(Component.translatable("photon.vfx.editor.modules")));
        kinds.forEach((kind, modules) -> {
            if (modules.isEmpty()) return;
            root.branch(new ItemLibraryItem().setPath(kind).setIcon(Icons.FOLDER).setDisplayName(Component.translatable(kind)).setSearchableName(kind),
                    branch -> modules.forEach(module -> branch.leaf(module, null)));
        });
        var tree = root.build();
        library.blockTree.setRoot(tree);
        library.blockTree.expandNode(tree);
        for (var kind : tree.getChildren()) library.blockTree.expandNode(kind);
    }
}
