package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

@NodeAttribute(name = "vfx_time", group = "vfx_operator/vfx_system", graphTypes = VFXGraph.class, priority = 10)
public class EffectTimeNode extends VFXOperator {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addOutputPort("time", TypeHandles.FLOAT);
        context.addOutputPort("delta", TypeHandles.FLOAT);
        context.addOutputPort("step", TypeHandles.INT);
        context.addOutputPort("stopped", TypeHandles.FLOAT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        ctx.output("time", vfx.system(SystemValue.TIME));
        ctx.output("delta", vfx.deltaTime());
        ctx.output("step", vfx.system(SystemValue.STEP_INDEX));
        ctx.output("stopped", vfx.system(SystemValue.STOPPED));
    }
}
