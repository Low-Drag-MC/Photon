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

@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_carried_by_smoke", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 1)
public class CarriedBySmokeBlock extends AbstractForceBlock implements SystemReference {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(SYSTEM, TypeHandles.STRING).withDefaultValue("").build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "strength", 1f);
        number(context, "drag", 4f);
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
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var smoke = vfx.smoke(system());
        if (smoke == null) {
            ctx.error(Component.translatable("vfx.error.no_smoke"));
            return;
        }
        var at = ctx.temp(GlslType.VEC3, vfx.simulationToWorld(vfx.read(VFXAttributes.POSITION), Meaning.POSITION).code());
        var moves = vfx.worldToSimulation(new ShaderExpr("pd_" + smoke.name() + "Velocity(" + at + ")", GlslType.VEC3), Meaning.DIRECTION);
        ctx.line("if (pd_" + smoke.name() + "Has(" + at + ")) {");
        drift(ctx, vfx, "(" + moves + " * " + ctx.input("strength") + ")");
        ctx.line("}");
    }
}
