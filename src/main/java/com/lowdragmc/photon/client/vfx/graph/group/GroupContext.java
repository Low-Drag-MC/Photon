package com.lowdragmc.photon.client.vfx.graph.group;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.BlockNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups.Group;
import java.util.ArrayList;
import java.util.List;

/**
 * Modules that are used as one, by a {@link GroupBlock} in this graph or, from the library, in any other. What goes in
 * it all has to fit into one kind of section; {@link VFXGroups#takes} knows.
 */
@NodeAttribute(name = "vfx_group", group = "vfx_context", graphTypes = VFXGraph.class, priority = 50)
public class GroupContext extends VFXContext {
    public static final String NAME = "name";
    /** What multiplies a value while it is drawn would pile up in an update: only who made a group knows where it belongs. */
    public static final String USED_IN = "usedIn", ANYWHERE = "Anywhere", SPAWN = "Spawn", INITIALIZE = "Initialize", UPDATE = "Update", OUTPUT = "Output";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(NAME, TypeHandles.STRING).withDefaultValue("group").build();
        choices.add(context, USED_IN, List.of(ANYWHERE, SPAWN, INITIALIZE, UPDATE, OUTPUT));
    }

    public String name() {
        return option(NAME, String.class, "").strip();
    }

    public boolean isFor(VFXContext section) {
        var wanted = option(USED_IN, String.class, ANYWHERE);
        return wanted.equals(ANYWHERE) || wanted.equalsIgnoreCase(section.stage().name());
    }

    public boolean isForAll() {
        return option(USED_IN, String.class, ANYWHERE).equals(ANYWHERE);
    }

    @Override
    public boolean acceptsBlock(Class<? extends BlockNode> type) {
        return VFXBlock.class.isAssignableFrom(type);
    }

    /** Those that go with what is in it already. */
    @Override
    public List<Class<? extends BlockNode>> getSupportBlocks() {
        var group = getContextNodeModel();
        if (group == null || group.getGraphModel() == null) return List.of();
        var sections = VFXGroups.sections(group);
        var blocks = new ArrayList<Class<? extends BlockNode>>();
        for (var node : group.getGraphModel().getSupportNodes()) {
            if (!VFXBlock.class.isAssignableFrom(node)) continue;
            var type = node.asSubclass(VFXBlock.class);
            if (sections.stream().anyMatch(section -> section.acceptsBlock(type))) blocks.add(type);
        }
        return blocks;
    }

    /** Those shown with it: one another card uses as well is not. */
    public List<NodeModel> inputs(VFXOutline outline) {
        var group = getContextNodeModel();
        return new Group(null, VFXGraph.of(group), group).inputNodes().stream().filter(node -> outline.cardOf(node) == group).toList();
    }

    /** That of whoever uses it. */
    @Override
    public VFXStage stage() {
        return VFXStage.UPDATE;
    }

    @Override
    public boolean acceptsFlow(PortModel source) {
        return false;
    }
}
