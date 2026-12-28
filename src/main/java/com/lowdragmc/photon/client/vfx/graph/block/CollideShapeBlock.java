package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;

/** Keeps particles out of a shape, or inside it. They bounce, slide and wear off as told. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_collide_shape", group = "vfx_block/vfx_collision", graphTypes = VFXGraph.class, priority = 10)
public class CollideShapeBlock extends VFXBlock {
    private static final String INSIDE = "inside";
    /** Looks taken along the way of one step, so nothing thicker than that share of it is missed. */
    private static final int STEPS = 16;

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        ShapePorts.option(context, ShapePorts.enclosing());
        flag(context, INSIDE, false);
        Contact.options(this, context);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        ShapePorts.ports(context, ShapePorts.of(getNodeModel()));
        Contact.ports(this, context);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/sweep.glsl");
        var shape = ShapePorts.read(ctx, vfx, ShapePorts.of(getNodeModel()));
        var side = option(INSIDE, Boolean.class, false) ? "-" : "";
        var scale = ctx.temp(GlslType.FLOAT, "length(" + world(vfx, "vec3(0.0, 1.0, 0.0)") + ")");
        Contact.sweep(this, ctx, vfx, (from, to, radius, rest) -> {
            var a = ctx.temp(GlslType.VEC3, shape.inside(own(vfx, from)));
            var way = ctx.temp(GlslType.VEC3, shape.inside(own(vfx, to)) + " - " + a);
            var room = ctx.temp(GlslType.FLOAT, radius + " / max(" + scale + ", 1e-6)");
            var at = ctx.temp(GlslType.VEC3, a.code());
            var gap = ctx.temp(GlslType.FLOAT, side + shape.distance(a.code()) + " - " + room);
            var normal = ctx.temp(GlslType.VEC3, "vec3(0.0)");
            ctx.line("if (" + gap + " < -PD_SKIN) {");
            ctx.line(normal + " = " + side + shape.slope(ctx, at.code()) + ";");
            ctx.line("if (dot(" + way + ", " + normal + ") < -" + gap + ") hit = PD_Hit(0.0, " + normal + ", -" + gap + " * " + scale + ", vec3(0.0));");
            ctx.line("} else {");
            // as far as nothing can be in the way, but never less than a share of it
            var before = ctx.temp(GlslType.FLOAT, "0.0");
            var length = ctx.temp(GlslType.FLOAT, "max(length(" + way + "), 1e-9)");
            ctx.line("for (int i = 0; i < " + STEPS + " && " + before + " < 1.0; i++) {");
            var after = ctx.temp(GlslType.FLOAT, "min(1.0, " + before + " + max(" + gap + " / " + length + ", 1.0 / " + STEPS + ".0))");
            var next = ctx.temp(GlslType.FLOAT, side + shape.distance("(" + a + " + " + way + " * " + after + ")") + " - " + room);
            ctx.line("if (" + next + " < -PD_SLIDE) {");
            ctx.line("for (int k = 0; k < 6; k++) {");
            var middle = ctx.temp(GlslType.FLOAT, "mix(" + before + ", " + after + ", 0.5)");
            var there = ctx.temp(GlslType.FLOAT, side + shape.distance("(" + a + " + " + way + " * " + middle + ")") + " - " + room);
            ctx.line("if (" + there + " < 0.0) { " + after + " = " + middle + "; " + next + " = " + there + "; } else { " + before + " = " + middle
                    + "; " + gap + " = " + there + "; }");
            ctx.line("}");
            ctx.line(before + " = mix(" + before + ", " + after + ", clamp(" + gap + " / max(" + gap + " - " + next + ", 1e-9), 0.0, 1.0));");
            ctx.line(at + " = " + a + " + " + way + " * " + before + ";");
            ctx.line(normal + " = " + side + shape.slope(ctx, at.code()) + ";");
            ctx.line("hit = PD_Hit(" + before + ", " + normal + ", 0.0, vec3(0.0));");
            ctx.line("break;");
            ctx.line("}");
            ctx.line(before + " = " + after + ";");
            ctx.line(gap + " = " + next + ";");
            ctx.line("}");
            ctx.line("}");
            ctx.line("hit.normal = pv_direction(" + world(vfx, shape.outside("hit.normal")) + ");");
        });
    }

    /** Into the space of the block. */
    private String own(VFXScope vfx, String world) {
        return vfx.fromSimulation(vfx.worldToSimulation(new ShaderExpr(world, GlslType.VEC3), Meaning.POSITION), Meaning.POSITION, space()).code();
    }

    private String world(VFXScope vfx, String direction) {
        return vfx.simulationToWorld(vfx.toSimulation(new ShaderExpr(direction, GlslType.VEC3), Meaning.DIRECTION, space()), Meaning.DIRECTION).code();
    }
}
