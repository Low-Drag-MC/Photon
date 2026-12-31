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
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import net.minecraft.network.chat.Component;

/** A tornado or a whirl of fire. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_funnel", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 4)
public class FunnelBlock extends AbstractForceBlock {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        vector(context, "center", 0, 0, 0);
        vector(context, "axis", 0, 1, 0);
        number(context, "height", 5f);
        number(context, "radius", 0.5f);
        number(context, "topRadius", 1.5f);
        number(context, "around", 7f);
        context.addInputPort("rise", TypeHandles.FLOAT).withDisplayName(Component.translatable("vfx.port.riseSpeed")).withDefaultValue(4f);
        number(context, "pull", 3f);
        number(context, "sway", 0.3f);
        number(context, "drag", 6f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/flows.glsl");
        vfx.include("photon:vfx/turn.glsl");
        var turn = ctx.temp(GlslType.VEC4, "pv_between(vec3(0.0, 1.0, 0.0), pv_direction(" + ctx.input("axis") + "))");
        var height = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("height") + ", 1e-3)");
        var at = ctx.temp(GlslType.VEC3, "pv_rotate(pv_conjugate(" + turn + "), " + vfx.fromSimulation(vfx.read(VFXAttributes.POSITION), Meaning.POSITION, space())
                + " - " + ctx.input("center") + ")");
        var bend = ctx.temp(GlslType.FLOAT, "clamp(" + at + ".y / " + height + ", 0.0, 1.0)");
        // several of them do not sway as one
        var time = ctx.temp(GlslType.FLOAT, vfx.system(SystemValue.TIME) + " + dot(" + ctx.input("center") + ", vec3(1.7, 0.0, 2.3))");
        ctx.line(at + ".xz -= " + ctx.input("sway") + " * " + bend + " * vec2(sin(" + bend + " * 3.1 - " + time + " * 1.7), cos(" + bend + " * 2.6 - " + time + " * 1.3));");
        var wind = ctx.temp(GlslType.VEC4, "pv_funnel(" + at + ", " + height + ", " + ctx.input("radius") + ", " + ctx.input("topRadius") + ", " + ctx.input("around")
                + ", " + ctx.input("rise") + ", " + ctx.input("pull") + ")");
        blow(ctx, vfx, vfx.toSimulation(new ShaderExpr("pv_rotate(" + turn + ", " + wind + ".xyz)", GlslType.VEC3), Meaning.DIRECTION, space()).code(), wind + ".w");
        if (vfx.moves()) orbit(ctx, vfx, turn, at, wind + ".w");
    }

    /**
     * Has it go round on a circle. A step straight ahead would take it farther out, the longer the step the more, and
     * the turn alone would fling it off.
     */
    private void orbit(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr turn, ShaderExpr at, String holds) {
        var axis = ctx.temp(GlslType.VEC3, "pv_direction(" + vfx.toSimulation(new ShaderExpr("pv_rotate(" + turn + ", vec3(0.0, 1.0, 0.0))", GlslType.VEC3), Meaning.DIRECTION, space()) + ")");
        var arm = ctx.temp(GlslType.VEC3, vfx.toSimulation(new ShaderExpr("pv_rotate(" + turn + ", vec3(" + at + ".x, 0.0, " + at + ".z))", GlslType.VEC3), Meaning.DIRECTION, space()).code());
        var far = ctx.temp(GlslType.FLOAT, "length(" + arm + ")");
        ctx.line("if (" + far + " > 1e-4) {");
        var along = ctx.temp(GlslType.VEC3, "cross(" + axis + ", " + arm + ") / " + far);
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        var speed = ctx.temp(GlslType.FLOAT, "dot(" + velocity + ", " + along + ") * " + holds);
        var way = ctx.temp(GlslType.VEC4, "pv_axisAngle(" + axis + ", degrees(clamp(" + speed + " * " + vfx.deltaTime() + " / " + far + ", -2.0, 2.0)))");
        vfx.read(VFXAttributes.POSITION);
        ctx.line(vfx.write(VFXAttributes.POSITION) + " += pv_rotate(" + way + ", " + arm + ") - " + arm + " - " + along + " * (" + speed + " * " + vfx.deltaTime() + ");");
        // the rest of its way is still to come, with the velocity it had until here
        var before = ctx.temp(GlslType.VEC3, velocity.code());
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = pv_rotate(" + way + ", " + velocity + ");");
        ctx.line(vfx.write(VFXAttributes.POSITION) + " += (" + before + " - " + velocity + ") * " + vfx.deltaTime() + ";");
        ctx.line("}");
    }
}
