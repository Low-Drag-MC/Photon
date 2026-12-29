package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

@UseWithContext({InitializeContext.class, UpdateContext.class})
@NodeAttribute(name = "vfx_kill", group = "vfx_block/vfx_collision", graphTypes = VFXGraph.class, priority = 4)
public class KillBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("condition", TypeHandles.BOOL).withDefaultValue(false);
    }

    /** It has a condition of its own: without any it does nothing rather than everything. */
    @Override
    protected boolean canDepend() {
        return false;
    }

    @Override
    public boolean mayEnd() {
        return true;
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        ctx.line("if (" + ctx.input("condition") + ") {");
        vfx.kill();
        ctx.line("}");
    }
}
