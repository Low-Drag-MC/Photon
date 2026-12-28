package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

/** Outside of a custom stage it is the first of one. */
@NodeAttribute(name = "vfx_iteration", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 0)
public class IterationNode extends VFXOperator {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addOutputPort("index", TypeHandles.INT);
        context.addOutputPort("count", TypeHandles.INT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        ctx.output("index", vfx.stage() == VFXStage.UPDATE ? vfx.iteration() : new ShaderExpr("0", GlslType.INT));
        ctx.output("count", new ShaderExpr("" + vfx.iterations(), GlslType.INT));
    }
}
