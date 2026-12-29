package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.StripPlace;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

@NodeAttribute(name = "vfx_on_strip", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 3)
public class OnStripNode extends VFXOperator {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addOutputPort("along", TypeHandles.FLOAT);
        context.addOutputPort("index", TypeHandles.INT);
        context.addOutputPort("count", TypeHandles.INT);
        context.addOutputPort("strip", TypeHandles.INT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var at = StripPlace.of(ctx, vfx);
        ctx.output("along", at.along());
        ctx.output("index", at.place());
        ctx.output("count", at.count());
        ctx.output("strip", at.strip());
    }
}
