package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;

/** So many particles for each block the playing object moves. */
@UseWithContext(SpawnContext.class)
@NodeAttribute(name = "vfx_spawn_distance", group = "vfx_block/vfx_spawning", graphTypes = VFXGraph.class, priority = 8)
public class SpawnDistanceBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "perBlock", 5f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.spawnAmount("length(" + vfx.system(SystemValue.OBJECT_VELOCITY) + ") * " + vfx.deltaTime() + " * " + ctx.input("perBlock"));
    }
}
