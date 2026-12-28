package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;

/** So many particles at once, some time into each loop. */
@UseWithContext(SpawnContext.class)
@NodeAttribute(name = "vfx_spawn_burst", group = "vfx_block/vfx_spawning", graphTypes = VFXGraph.class, priority = 9)
public class SpawnBurstBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("count", TypeHandles.FLOAT).withDefaultValue(30f);
        context.addInputPort("time", TypeHandles.FLOAT).withDefaultValue(0f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.spawnBurst(ctx.input("count").code(), ctx.input("time").code());
    }
}
