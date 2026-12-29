package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.liquid.LiquidGlsl;
import java.util.List;
import net.minecraft.network.chat.Component;

/** How it goes for a particle that is a drop of a liquid. */
@NodeAttribute(name = "vfx_liquid_drop", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 4)
public class LiquidDropNode extends VFXOperator {
    private static final List<String> OUTPUTS = List.of("density", "speed", "stirring", "surface", "spray");

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "fast", 3f);
        for (var output : OUTPUTS) context.addOutputPort(output, TypeHandles.FLOAT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        if (vfx.liquid() == null) {
            ctx.error(Component.translatable("vfx.error.no_liquid"));
            for (var output : OUTPUTS) ctx.output(output, ctx.unavailable(GlslType.FLOAT));
            return;
        }
        var density = ctx.temp(GlslType.FLOAT, "max(" + vfx.read(VFXAttributes.DENSITY) + ", 0.0)");
        var speed = ctx.temp(GlslType.FLOAT, "length(" + vfx.simulationToWorld(vfx.read(VFXAttributes.VELOCITY), Meaning.DIRECTION) + ")");
        ctx.output("density", density);
        ctx.output("speed", speed);
        if (isRead(ctx, "stirring")) ctx.output("stirring", LiquidGlsl.stirring(ctx, vfx));
        if (isRead(ctx, "surface")) {
            var fuller = ctx.temp(GlslType.VEC3, "vec3(0.0)");
            ctx.line("pd_" + vfx.liquid("").name() + "At(" + vfx.simulationToWorld(vfx.read(VFXAttributes.POSITION), Meaning.POSITION) + ", " + fuller + ");");
            ctx.output("surface", new ShaderExpr("max(smoothstep(0.1, 0.4, length(" + fuller + ")), 1.0 - smoothstep(0.3, 0.7, " + density + "))", GlslType.FLOAT));
        }
        ctx.output("spray", new ShaderExpr("((1.0 - smoothstep(0.15, 0.6, " + density + ")) * smoothstep(0.5, 1.0, " + speed + " / max(" + ctx.input("fast")
                + ", 1e-3)))", GlslType.FLOAT));
    }
}
