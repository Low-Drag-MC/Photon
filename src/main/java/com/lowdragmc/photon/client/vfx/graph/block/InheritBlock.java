package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;

/** Takes an attribute over from the source: the particle whose trigger, or the event that, caused this birth. */
@UseWithContext(InitializeContext.class)
@NodeAttribute(name = "vfx_inherit", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class, priority = 20)
public class InheritBlock extends VFXBlock {

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        AttributeOption.define(context);
        choice(context, Composition.OPTION, Composition.ALL);
    }

    private String composition() {
        return option(Composition.OPTION, String.class, Composition.OVERWRITE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        Composition.ports(context, composition());
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var attribute = AttributeOption.of(getNodeModel());
        Composition.write(ctx, vfx, attribute, composition(), vfx.readSource(attribute).code());
    }
}
