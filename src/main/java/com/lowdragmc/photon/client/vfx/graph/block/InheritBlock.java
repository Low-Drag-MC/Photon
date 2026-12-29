package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;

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
        var given = vfx.readSource(attribute);
        // where the source is counts from the object, like where this one is: added up they are not to count its place twice
        if (Composition.OVERWRITE.equals(composition())) Composition.write(ctx, vfx, attribute, composition(), given.code());
        else Composition.write(ctx, vfx, attribute, composition(), vfx.fromSimulation(given, attribute.meaning(), VFXSpace.LOCAL), VFXSpace.LOCAL);
    }
}
