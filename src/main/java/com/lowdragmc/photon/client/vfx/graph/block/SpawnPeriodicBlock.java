package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;

/** A burst every so many seconds, for as long as the spawner is on. */
@UseWithContext(SpawnContext.class)
@NodeAttribute(name = "vfx_spawn_periodic", group = "vfx_block/vfx_spawning", graphTypes = VFXGraph.class, priority = 7)
public class SpawnPeriodicBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "count", 10f);
        number(context, "period", 1f);
        number(context, "first", 0f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.spawnBursts(ctx.input("count").code(), ctx.input("first").code(), ctx.input("period").code());
    }
}
