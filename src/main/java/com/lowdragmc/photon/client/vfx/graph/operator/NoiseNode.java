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
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.List;

@NodeAttribute(name = "vfx_noise", group = "vfx_operator/vfx_noise", graphTypes = VFXGraph.class, priority = 10)
public class NoiseNode extends VFXOperator {
    public static final String KIND = "kind";
    public static final String CRACKS = "Cracks";
    private static final List<String> KINDS = List.of("Gradient", "Value", "Cells", CRACKS);

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, KIND, KINDS);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, "position");
        number(context, "frequency", 1f);
        context.addInputPort("octaves", TypeHandles.INT).withDefaultValue(1);
        number(context, "roughness", 0.5f);
        number(context, "lacunarity", 2f);
        context.addOutputPort("value", TypeHandles.FLOAT);
        context.addOutputPort("slope", RenderTypeGraphTypes.VEC3);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/noise.glsl");
        var frequency = ctx.temp(GlslType.FLOAT, ctx.input("frequency").code());
        var slope = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var kind = option(KIND, String.class, "");
        boolean cracks = kind.equals(CRACKS);
        if (cracks) vfx.include("photon:vfx/cracks.glsl");
        ctx.output("value", ctx.temp(GlslType.FLOAT, (cracks ? "pv_crackOctaves(" : "pv_octaves(" + Math.max(0, KINDS.indexOf(kind)) + ", ")
                + own(ctx, vfx, "position", VFXSpace.LOCAL) + " * " + frequency + ", " + ctx.input("octaves") + ", " + ctx.input("lacunarity") + ", "
                + ctx.input("roughness") + ", " + slope + ")"));
        ctx.output("slope", new ShaderExpr("(" + slope + " * " + frequency + ")", GlslType.VEC3));
    }
}
