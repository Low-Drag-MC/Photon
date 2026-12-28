package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.world.BlockData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import java.util.List;

@NodeAttribute(name = "vfx_raycast", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 5)
public class RaycastBlocksNode extends RaycastNode {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, CollideBlocksBlock.WITH, List.of(CollideBlocksBlock.BLOCKS, CollideBlocksBlock.FLUIDS, CollideBlocksBlock.BOTH));
        super.onDefineOptions(context);
    }

    @Override
    protected void cast(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr from, ShaderExpr to, ShaderExpr radius) {
        vfx.use(BlockData.INSTANCE);
        ctx.line("hit = pd_sweepBlocks(" + from + ", " + to + ", " + radius + ", "
                + CollideBlocksBlock.what(option(CollideBlocksBlock.WITH, String.class, CollideBlocksBlock.BLOCKS)) + ");");
        ctx.line("pd_blocksRequest();");
    }
}
