package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.world.BlockData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** Lets particles bounce off the blocks of the world and slide along them, wherever they are, seen or not. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_collide_blocks", group = "vfx_block/vfx_collision", graphTypes = VFXGraph.class, priority = 20)
public class CollideBlocksBlock extends VFXBlock {
    public static final String WITH = "with";
    public static final String BLOCKS = "Blocks";
    public static final String FLUIDS = "Fluids";
    public static final String BOTH = "Both";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, WITH, List.of(BLOCKS, FLUIDS, BOTH));
        Contact.options(this, context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        Contact.ports(this, context);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.use(BlockData.INSTANCE);
        var what = what(option(WITH, String.class, BLOCKS));
        Contact.sweep(this, ctx, vfx, (from, to, radius, rest) -> ctx.line("hit = pd_sweepBlocks(" + from + ", " + to + ", " + radius + ", " + what + ");"));
        ctx.line("pd_blocksRequest();");
    }

    /** The mask {@code pd_sweepBlocks} takes. */
    public static String what(String with) {
        return switch (with) {
            case FLUIDS -> "PD_FLUIDS";
            case BOTH -> "PD_BLOCKS | PD_FLUIDS";
            default -> "PD_BLOCKS";
        };
    }
}
