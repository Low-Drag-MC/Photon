package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;

/** A field of swirls: following it, particles neither bunch up nor thin out. */
@NodeAttribute(name = "vfx_curl_noise", group = "vfx_operator/vfx_noise", graphTypes = VFXGraph.class, priority = 9)
public class CurlNoiseNode extends VFXOperator {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, "position");
        number(context, "frequency", 1f);
        context.addInputPort("octaves", TypeHandles.INT).withDefaultValue(1);
        number(context, "roughness", 0.5f);
        number(context, "lacunarity", 2f);
        number(context, "time", 0f);
        context.addOutputPort("value", RenderTypeGraphTypes.VEC3);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/noise.glsl");
        ctx.output("value", new ShaderExpr("pv_curlNoise(" + own(ctx, vfx, "position", VFXSpace.LOCAL) + " * " + ctx.input("frequency") + ", "
                + ctx.input("octaves") + ", " + ctx.input("lacunarity") + ", " + ctx.input("roughness") + ", " + ctx.input("time")
                + ")", GlslType.VEC3));
    }
}
