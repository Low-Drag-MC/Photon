package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.liquid.LiquidGlsl;

/**
 * Makes foam of a liquid where it is fast and churned up and has air above it, which then goes along with it until it
 * is gone.
 */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_liquid_foam", group = "vfx_block/vfx_liquids", graphTypes = VFXGraph.class, priority = 9)
public class LiquidFoamBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "amount", 1f);
        number(context, "speed", 2f);
        number(context, "stirring", 6f);
        number(context, "patchSize", 0.6f);
        number(context, "foamLife", 1.5f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var world = ctx.temp(GlslType.VEC3, vfx.simulationToWorld(vfx.read(VFXAttributes.VELOCITY), Meaning.DIRECTION).code());
        var speed = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("speed") + ", 1e-3)");
        var much = ctx.temp(GlslType.FLOAT, "smoothstep(0.5, 1.5, length(" + world + ") / " + speed + ")");
        if (vfx.liquid() != null) {
            var density = vfx.read(VFXAttributes.DENSITY);
            ctx.line(much + " *= max(smoothstep(0.5, 1.5, " + LiquidGlsl.stirring(ctx, vfx) + " / max(" + ctx.input("stirring") + ", 1e-3)) * mix(1.0, 0.3, "
                    + "smoothstep(0.7, 1.1, " + density + ")), 1.0 - smoothstep(0.1, 0.3, " + density + "));");
        }
        vfx.include("photon:vfx/noise.glsl");
        var patches = ctx.temp(GlslType.FLOAT, ctx.input("patchSize") + "");
        var slope = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        ctx.line("if (" + patches + " > 0.0) " + much + " *= smoothstep(-0.3, 0.4, pv_noise(" + vfx.read(VFXAttributes.POSITION) + " * " + vfx.worldLength()
                + " / " + patches + " + vec3(0.0, " + vfx.system(SystemValue.TIME) + " * 0.7, 0.0), " + slope + "));");
        // some of it takes it on more readily
        ctx.line(much + " *= 0.4 + 1.2 * " + vfx.random(0) + ";");
        var before = vfx.read(VFXAttributes.FOAM);
        ctx.line(vfx.write(VFXAttributes.FOAM) + " = clamp(" + before + " * exp(-" + vfx.deltaTime() + " / max(" + ctx.input("foamLife") + ", 1e-3)) + "
                + much + " * " + ctx.input("amount") + " * 4.0 * " + vfx.deltaTime() + ", 0.0, 1.0);");
    }
}
