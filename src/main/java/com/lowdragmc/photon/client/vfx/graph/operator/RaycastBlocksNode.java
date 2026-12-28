package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.world.BlockData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import java.util.List;

/** What a ray, or a ball on its way along it, hits first among the blocks of the world. */
@NodeAttribute(name = "vfx_raycast", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 5)
public class RaycastBlocksNode extends VFXOperator {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, CollideBlocksBlock.WITH, List.of(CollideBlocksBlock.BLOCKS, CollideBlocksBlock.FLUIDS, CollideBlocksBlock.BOTH));
        spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, "position");
        vector(context, "direction", 0, -1, 0);
        number(context, "distance", 16);
        number(context, "radius", 0);
        context.addOutputPort("hit", TypeHandles.BOOL);
        context.addOutputPort("point", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("normal", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("away", TypeHandles.FLOAT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.use(BlockData.INSTANCE);
        var space = space(SPACE);
        var from = world(ctx, vfx, "position", space);
        var distance = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("distance") + ", 0.0)");
        var direction = vfx.simulationToWorld(vfx.toSimulation(ctx.input("direction"), Meaning.DIRECTION, space), Meaning.DIRECTION);
        var to = ctx.temp(GlslType.VEC3, from + " + pv_direction(" + direction + ") * " + distance);
        var time = ctx.temp(GlslType.FLOAT, "0.0");
        var normal = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        ctx.line("{");
        ctx.line("PD_Hit hit = pd_sweepBlocks(" + from + ", " + to + ", " + ctx.input("radius") + ", "
                + CollideBlocksBlock.what(option(CollideBlocksBlock.WITH, String.class, CollideBlocksBlock.BLOCKS)) + ");");
        ctx.line("pd_blocksRequest();");
        ctx.line(time + " = hit.time;");
        ctx.line(normal + " = hit.normal;");
        ctx.line("}");
        ctx.output("hit", new ShaderExpr("(" + time + " <= 1.0)", GlslType.BOOL));
        ctx.output("point", vfx.fromSimulation(vfx.worldToSimulation(new ShaderExpr("mix(" + from + ", " + to + ", min(" + time + ", 1.0))",
                GlslType.VEC3), Meaning.POSITION), Meaning.POSITION, space));
        ctx.output("normal", new ShaderExpr("pv_direction(" + vfx.fromSimulation(vfx.worldToSimulation(normal, Meaning.DIRECTION),
                Meaning.DIRECTION, space) + ")", GlslType.VEC3));
        ctx.output("away", new ShaderExpr("(min(" + time + ", 1.0) * " + distance + ")", GlslType.FLOAT));
    }
}
