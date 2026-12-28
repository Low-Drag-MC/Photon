package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.world.LightData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

/** The block and sky light at a place, 0 to 15, and the brighter of the two as 0 to 1. */
@NodeAttribute(name = "vfx_light_at", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 4)
public class LightAtNode extends VFXOperator {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, "position");
        context.addOutputPort("light", RenderTypeGraphTypes.VEC2);
        context.addOutputPort("block", TypeHandles.FLOAT);
        context.addOutputPort("sky", TypeHandles.FLOAT);
        context.addOutputPort("brightness", TypeHandles.FLOAT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var light = ctx.temp(GlslType.VEC2, LightData.at(vfx, world(ctx, vfx, "position", space(SPACE)), "vec2(15.0)").code());
        ctx.output("light", light);
        ctx.output("block", new ShaderExpr(light + ".x", GlslType.FLOAT));
        ctx.output("sky", new ShaderExpr(light + ".y", GlslType.FLOAT));
        ctx.output("brightness", new ShaderExpr("(max(" + light + ".x, " + light + ".y) / 15.0)", GlslType.FLOAT));
    }
}
