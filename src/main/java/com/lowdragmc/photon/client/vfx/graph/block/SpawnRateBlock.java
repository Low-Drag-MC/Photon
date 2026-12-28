package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;

/** So many particles a second, evenly. */
@UseWithContext(SpawnContext.class)
@NodeAttribute(name = "vfx_spawn_rate", group = "vfx_block/vfx_spawning", graphTypes = VFXGraph.class, priority = 10)
public class SpawnRateBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("rate", TypeHandles.FLOAT).withDefaultValue(10f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.spawnRate(ctx.input("rate").code());
    }
}
