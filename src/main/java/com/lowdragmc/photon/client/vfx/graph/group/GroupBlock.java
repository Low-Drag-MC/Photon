package com.lowdragmc.photon.client.vfx.graph.group;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/** Runs the modules of a {@link GroupContext} in its place, with values of its own for their {@link GroupInputNode inputs}. */
@UseWithContext({SpawnContext.class, InitializeContext.class, UpdateContext.class, OutputContext.class, GroupContext.class})
@NodeAttribute(name = "vfx_group_use", group = "vfx_block/vfx_group", graphTypes = VFXGraph.class, priority = -10)
public class GroupBlock extends VFXBlock {
    public static final String GROUP = "group";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(GROUP, VFXTypes.GROUP).withDefaultValue(GroupRef.NONE).withoutConfigurator().build();
    }

    public GroupRef ref() {
        return option(GROUP, GroupRef.class, GroupRef.NONE);
    }

    @Override
    protected boolean canDepend() {
        return ref().inputs().stream().noneMatch(input -> input.name().equals(ONLY_WHEN));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        var ref = ref();
        for (var input : ref.inputs()) {
            context.addInputPort(input.name(), GroupInputNode.typeOf(input.type())).withDisplayName(ref.label(input));
        }
    }

    /** The compiler puts the modules of the group here, each on its own. */
    @Override
    public boolean mayEnd() {
        return true;
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
    }
}
