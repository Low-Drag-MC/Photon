package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

@NodeAttribute(name = "vfx_detail", group = "vfx_operator/vfx_system", graphTypes = VFXGraph.class, priority = 7)
public class DetailNode extends VFXOperator {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addOutputPort("detail", TypeHandles.FLOAT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        ctx.output("detail", vfx.system(SystemValue.DETAIL));
    }
}
