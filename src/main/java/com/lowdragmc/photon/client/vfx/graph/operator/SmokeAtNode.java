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

@NodeAttribute(name = "vfx_smoke_at", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 5)
public class SmokeAtNode extends VFXOperator implements SystemReference {
    private static final Map<String, GlslType> OUTPUTS = Map.of("velocity", GlslType.VEC3, "density", GlslType.FLOAT,
            "color", GlslType.VEC3, "heat", GlslType.FLOAT, "inside", GlslType.BOOL);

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
        context.addOutputPort("color", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("heat", TypeHandles.FLOAT);
        context.addOutputPort("inside", TypeHandles.BOOL);
    }

    @Override
    public String system() {
        return option(SYSTEM, String.class, "").strip();
    }

    @Override
    public boolean isToSmoke() {
        return true;
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var smoke = vfx.smoke(system());
        if (smoke == null) {
            ctx.error(Component.translatable("vfx.error.no_smoke"));
            OUTPUTS.forEach((port, type) -> ctx.output(port, ctx.unavailable(type)));
            return;
        }
        var at = world(ctx, vfx, "position", space(SPACE));
        var name = "pd_" + smoke.name();
        var moves = vfx.worldToSimulation(new ShaderExpr(name + "Velocity(" + at + ")", GlslType.VEC3), Meaning.DIRECTION);
        ctx.output("velocity", vfx.fromSimulation(moves, Meaning.DIRECTION, space(SPACE)));
        var gas = ctx.temp(GlslType.VEC4, name + "Smoke(" + at + ")");
        ctx.output("density", new ShaderExpr(gas + ".a", GlslType.FLOAT));
        ctx.output("color", new ShaderExpr("(" + gas + ".rgb / max(" + gas + ".a, 1e-5))", GlslType.VEC3));
        ctx.output("heat", new ShaderExpr(name + "Heat(" + at + ")", GlslType.FLOAT));
        ctx.output("inside", new ShaderExpr(name + "Has(" + at + ")", GlslType.BOOL));
    }
}
