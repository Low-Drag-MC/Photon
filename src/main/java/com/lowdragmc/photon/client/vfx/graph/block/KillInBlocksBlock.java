package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.world.BlockData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** Ends particles that get into blocks or fluids, or out of the fluid they belong in. */
@UseWithContext({InitializeContext.class, UpdateContext.class})
@NodeAttribute(name = "vfx_kill_blocks", group = "vfx_block/vfx_collision", graphTypes = VFXGraph.class, priority = 4)
public class KillInBlocksBlock extends VFXBlock {
    public static final String WHEN = "when";
    public static final String IN_BLOCKS = "In Blocks";
    public static final String IN_FLUIDS = "In Fluids";
    public static final String IN_EITHER = "In Either";
    public static final String OUT_OF_FLUIDS = "Out of Fluids";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, WHEN, List.of(IN_BLOCKS, IN_FLUIDS, IN_EITHER, OUT_OF_FLUIDS));
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.use(BlockData.INSTANCE);
        var at = ctx.temp(GlslType.VEC3, vfx.simulationToWorld(vfx.read(VFXAttributes.POSITION), Meaning.POSITION).code());
        ctx.line("float depth;");
        ctx.line("if (" + switch (option(WHEN, String.class, IN_BLOCKS)) {
            case IN_FLUIDS -> "pd_insideFluid(" + at + ", depth) != 0";
            case IN_EITHER -> "pd_insideBlock(" + at + ") || pd_insideFluid(" + at + ", depth) != 0";
            // while the blocks there are still on their way nobody knows
            case OUT_OF_FLUIDS -> "pd_insideFluid(" + at + ", depth) == 0 && pd_blocksKnown";
            default -> "pd_insideBlock(" + at + ")";
        } + ") {");
        vfx.kill();
        ctx.line("}");
        ctx.line("pd_blocksRequest();");
    }
}
