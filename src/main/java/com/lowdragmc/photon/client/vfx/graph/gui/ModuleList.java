package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.BlockNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.BlockLibraryItem;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.ItemLibrary;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.ItemLibraryItem;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.network.chat.Component;

/** The modules a section takes, by what they are about. */
final class ModuleList {
    private static final List<String> KINDS = List.of("vfx_spawning", "vfx_position", "vfx_velocity", "vfx_attribute", "vfx_force",
            "vfx_collision", "vfx_orientation", "vfx_output", "vfx_event");

    private ModuleList() {
    }

    static void show(ItemLibrary library, ContextNodeModel section) {
        var kinds = new LinkedHashMap<String, List<BlockLibraryItem>>();
        KINDS.forEach(kind -> kinds.put(kind, new ArrayList<>()));
        for (var type : section.getSupportBlockClasses()) {
            var attribute = type.getAnnotation(NodeAttribute.class);
            if (attribute == null) continue;
            var group = attribute.group();
            kinds.computeIfAbsent(group.substring(group.lastIndexOf('/') + 1), key -> new ArrayList<>()).add(new BlockLibraryItem(attribute.name(), type));
        }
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
