package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.GridChoices;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import net.minecraft.network.chat.Component;

/**
 * Steers by what a grid holds ahead, to the left and to the right, as slime mould and ants do. When they also leave
 * something there themselves, paths and nets come of it.
 */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_follow_trail", group = "vfx_block/vfx_velocity", graphTypes = VFXGraph.class, priority = 5)
public class FollowTrailBlock extends VFXBlock implements SystemReference {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(SYSTEM, TypeHandles.STRING).withDefaultValue("").build();
        AttributeOption.define(context, VFXAttributes.SIZE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "ahead", 0.1f);
        number(context, "sensorAngle", 30f);
        number(context, "turnSpeed", 700f);
        number(context, "wander", 40f);
    }

    @Override
    public String system() {
        return option(SYSTEM, String.class, "").strip();
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var attribute = AttributeOption.of(getNodeModel());
        var grid = GridChoices.find(ctx, vfx, system());
        if (grid == null) return;
        if (attribute.type() != GlslType.FLOAT) {
            ctx.error(Component.translatable("vfx.error.grid_takes", attribute.name().replaceFirst("^custom_", "")));
            return;
        }
        var angle = ctx.temp(GlslType.FLOAT, ctx.input("sensorAngle").code());
        var far = ctx.temp(GlslType.FLOAT, ctx.input("ahead").code());
        var quick = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("turnSpeed") + ", 0.0)");
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        var speed = ctx.temp(GlslType.FLOAT, "length(" + velocity + ")");
        ctx.line("if (" + speed + " > 1e-6) {");
        var up = ctx.temp(GlslType.VEC3, upright(vfx, grid, velocity));
        // on a sheet there is no way but along it
        var way = ctx.temp(GlslType.VEC3, velocity + " - " + up + " * dot(" + velocity + ", " + up + ")");
        ctx.line(way + " = length(" + way + ") > 1e-6 * " + speed + " ? normalize(" + way + ") : pv_perpendicular(" + up + ");");
        var at = ctx.temp(GlslType.VEC3, vfx.read(VFXAttributes.POSITION).code());
        // ahead, to the left, to the right
        var felt = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        ctx.line("for (int i = 0; i < 3; i++) {");
        var there = ctx.temp(GlslType.VEC3, grid.within(vfx, new ShaderExpr("(" + at + " + pv_rotate(pv_axisAngle(" + up + ", i == 0 ? 0.0 : i == 1 ? " + angle + " : -" + angle + "), "
                + way + ") * " + far + ")", GlslType.VEC3)).code());
        var cell = ctx.temp(GlslType.IVEC3, "ivec3(floor(" + there + "))");
        ctx.line(felt + "[i] = " + grid.has(cell) + " ? " + grid.in(attribute, cell, GridCells.Border.NOTHING) + " : -1e9;");
        ctx.line("}");
        var luck = ctx.temp(GlslType.VEC2, "vec2(" + vfx.randomEachStep(0) + ", " + vfx.randomEachStep(1) + ")");
        var turn = ctx.temp(GlslType.FLOAT, "0.0");
        var step = quick + " * " + vfx.deltaTime();
        ctx.line("if (max(" + felt + ".x, max(" + felt + ".y, " + felt + ".z)) < -1e8) {");
        // over the border: back to the middle
        var home = ctx.temp(GlslType.VEC3, grid.toMiddle(vfx, new ShaderExpr(at.code(), GlslType.VEC3)).code());
        ctx.line(turn + " = " + step + " * (dot(cross(" + way + ", " + home + "), " + up + ") < 0.0 ? -1.0 : 1.0);");
        ctx.line("} else if (" + felt + ".x < " + felt + ".y && " + felt + ".x < " + felt + ".z) {");
        // either way is better: a random walk, so its steps grow with the root of the time
        ctx.line(turn + " = " + quick + " * sqrt(" + vfx.deltaTime() + " / 60.0) * (" + luck + ".x < 0.5 ? -1.0 : 1.0);");
        ctx.line("} else if (" + felt + ".y != " + felt + ".z && " + felt + ".x < max(" + felt + ".y, " + felt + ".z)) {");
        ctx.line(turn + " = " + step + " * (" + felt + ".y > " + felt + ".z ? 1.0 : -1.0);");
        ctx.line("}");
        ctx.line(turn + " += " + ctx.input("wander") + " * sqrt(3.0 * " + vfx.deltaTime() + ") * (2.0 * " + luck + ".y - 1.0);");
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = pv_rotate(pv_axisAngle(" + up + ", clamp(" + turn + ", -170.0, 170.0)), " + way + ") * " + speed + ";");
        ctx.line("}");
    }

    /** What it turns about: across the sheet, or in a room any axis across its way. */
    private static String upright(VFXScope vfx, GridCells grid, ShaderExpr velocity) {
        if (grid.shape().isSheet()) {
            int flat = grid.shape().spans(0) ? grid.shape().spans(1) ? 2 : 1 : 0;
            return "pv_direction(" + grid.along(new ShaderExpr(new String[]{"vec3(1.0, 0.0, 0.0)", "vec3(0.0, 1.0, 0.0)", "vec3(0.0, 0.0, 1.0)"}[flat], GlslType.VEC3)) + ")";
        }
        return "pv_rotate(pv_axisAngle(" + velocity + ", 360.0 * " + vfx.randomEachStep(2) + "), pv_perpendicular(pv_direction(" + velocity + ")))";
    }
}
