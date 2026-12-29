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
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.Map;
import net.minecraft.network.chat.Component;

@NodeAttribute(name = "vfx_liquid_at", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 4)
public class LiquidAtNode extends VFXOperator implements SystemReference {
    private static final Map<String, GlslType> OUTPUTS = Map.of("velocity", GlslType.VEC3, "density", GlslType.FLOAT,
            "outwards", GlslType.VEC3, "inside", GlslType.BOOL);

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(SYSTEM, TypeHandles.STRING).withDefaultValue("").build();
        spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, "position");
        context.addOutputPort("velocity", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("density", TypeHandles.FLOAT);
        context.addOutputPort("outwards", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("inside", TypeHandles.BOOL);
    }

    @Override
    public String system() {
        return option(SYSTEM, String.class, "").strip();
    }

    @Override
    public boolean isToLiquid() {
        return true;
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var liquid = vfx.liquid(system());
        if (liquid == null) {
            ctx.error(Component.translatable("vfx.error.no_liquid"));
            OUTPUTS.forEach((port, type) -> ctx.output(port, ctx.unavailable(type)));
            return;
        }
        var fuller = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var flow = ctx.temp(GlslType.VEC4, "pd_" + liquid.name() + "At(" + world(ctx, vfx, "position", space(SPACE)) + ", " + fuller + ")");
        ctx.output("velocity", along(vfx, flow + ".xyz"));
        ctx.output("density", new ShaderExpr(flow + ".w", GlslType.FLOAT));
        var outwards = ctx.temp(GlslType.VEC3, along(vfx, "(-" + fuller + ")").code());
        ctx.output("outwards", new ShaderExpr("pv_direction(" + outwards + ")", GlslType.VEC3));
        ctx.output("inside", new ShaderExpr("(" + flow + ".w > 0.5)", GlslType.BOOL));
    }

    private ShaderExpr along(VFXScope vfx, String world) {
        return vfx.fromSimulation(vfx.worldToSimulation(new ShaderExpr(world, GlslType.VEC3), Meaning.DIRECTION), Meaning.DIRECTION, space(SPACE));
    }
}
