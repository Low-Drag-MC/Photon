package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import net.minecraft.network.chat.Component;

/** Has particles drift in the liquid of another emitter, and float on it. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_carried_by_liquid", group = "vfx_block/vfx_liquids", graphTypes = VFXGraph.class, priority = 8)
public class CarriedByLiquidBlock extends AbstractForceBlock implements SystemReference {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(SYSTEM, TypeHandles.STRING).withDefaultValue("").build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "strength", 1f);
        number(context, "drag", 6f);
        number(context, "buoyancy", 0f);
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
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var liquid = vfx.liquid(system());
        if (liquid == null) {
            ctx.error(Component.translatable("vfx.error.no_liquid"));
            return;
        }
        var fuller = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var flow = ctx.temp(GlslType.VEC4, "pd_" + liquid.name() + "At(" + vfx.simulationToWorld(vfx.read(VFXAttributes.POSITION), Meaning.POSITION) + ", "
                + fuller + ")");
        // it does so for as much of it as is under the surface
        var under = ctx.temp(GlslType.FLOAT, "clamp(" + flow + ".w, 0.0, 1.0)");
        ctx.line("if (" + under + " > 0.02) {");
        var moves = vfx.worldToSimulation(new ShaderExpr(flow + ".xyz", GlslType.VEC3), Meaning.DIRECTION);
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " += (" + moves + " * " + ctx.input("strength") + " - " + velocity + ") * (1.0 - exp(-max("
                + ctx.input("drag") + ", 0.0) * " + under + " * " + vfx.deltaTime() + " / " + mass(vfx) + "));");
        // out of it, but above all up: in the middle it only seems to get fuller somewhere
        var up = vfx.worldToSimulation(new ShaderExpr("pv_direction(vec3(0.0, 0.35, 0.0) - " + fuller + ")", GlslType.VEC3), Meaning.DIRECTION);
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " += " + up + " * (" + ctx.input("buoyancy") + " * " + under + " * " + vfx.deltaTime() + " / "
                + mass(vfx) + ");");
        ctx.line("}");
    }
}
