package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.ListData;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/** A current that runs from point to point, as water through a pipe: along it, around it, and back in from the sides. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_follow_path", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 3)
public class FollowPathBlock extends AbstractForceBlock {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        flag(context, PathBlock.ROUNDED, true);
        flag(context, PathBlock.CLOSED, false);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("list", VFXTypes.LIST).withDefaultValue(ListValue.EMPTY);
        number(context, "speed", 4f);
        number(context, "around", 0f);
        number(context, "radius", 1f);
        number(context, "pull", 3f);
        number(context, "drag", 2f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/strips.glsl");
        var list = new ListData(vfx.object("list"));
        vfx.use(list);
        var items = "pd_" + list.name();
        boolean closed = option(PathBlock.CLOSED, Boolean.class, false), rounded = option(PathBlock.ROUNDED, Boolean.class, true);
        var at = ctx.temp(GlslType.VEC3, vfx.fromSimulation(vfx.read(VFXAttributes.POSITION), Meaning.POSITION, space()).code());
        var wind = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var speed = ctx.input("speed");
        var around = ctx.input("around");
        var radius = ctx.input("radius");
        var pull = ctx.input("pull");
        ctx.line("if (" + items + "Count > 1) {");
        ctx.line("int count = " + items + "Count, pieces = count - " + (closed ? 0 : 1) + ", piece = 0;");
        ctx.line("float part = 0.0, near = 1e30;");
        ctx.line("for (int i = 0; i < pieces; i++) {");
        ctx.line("vec3 a = " + items + "[i].xyz, way = " + items + "[(i + 1) % count].xyz - a;");
        ctx.line("float t = clamp(dot(" + at + " - a, way) / max(dot(way, way), 1e-8), 0.0, 1.0);");
        ctx.line("vec3 off = " + at + " - a - way * t;");
        ctx.line("if (dot(way, way) > 1e-10 && dot(off, off) < near) { near = dot(off, off); piece = i; part = t; }");
        ctx.line("}");
        // outside a corner both are as near: whoever got there goes by the one that follows, or it would go straight on
        ctx.line("for (int i = 0; i < pieces && part > 0.9999" + (closed ? "" : " && piece < pieces - 1") + "; i++) {");
        ctx.line("piece = (piece + 1) % count;");
        ctx.line("part = distance(" + items + "[piece].xyz, " + items + "[(piece + 1) % count].xyz) > 1e-5 ? 0.0 : 1.0;");
        ctx.line("}");
        ctx.line("vec3 p[4], way;");
        ctx.line("for (int i = 0; i < 4; i++) p[i] = " + items + "[" + (closed ? "(piece + i - 1 + count) % count" : "clamp(piece + i - 1, 0, count - 1)") + "].xyz;");
        if (rounded) {
            ctx.line("vec3 on = pv_through(p[0], p[1], p[2], p[3], part, way);");
            // the bend is not where the straight line was
            ctx.line("part = clamp(part + dot(" + at + " - on, way) / (3.0 * max(dot(way, way), 1e-10)), 0.0, 1.0);");
            ctx.line("on = pv_through(p[0], p[1], p[2], p[3], part, way);");
        } else {
            ctx.line("vec3 on = pv_straight(p[1], p[2], part, way);");
        }
        ctx.line("way = pv_direction(way);");
        ctx.line("vec3 arm = " + at + " - on;");
        ctx.line("arm -= way * dot(arm, way);");
        ctx.line("vec2 wide = vec2(" + items + "[piece].w, " + items + "[(piece + 1) % count].w);");
        ctx.line("float far = length(arm), room = max(" + radius + " * mix(wide.x > 0.0 ? wide.x : 1.0, wide.y > 0.0 ? wide.y : 1.0, part), 1e-3);");
        ctx.line("arm /= max(far, 1e-5);");
        ctx.line(wind + " = way * " + speed + " + cross(way, arm) * " + around + " * min(far / room, 1.0) - arm * " + pull + " * clamp(far - room, 0.0, 1.0);");
        drift(ctx, vfx, vfx.toSimulation(wind, Meaning.DIRECTION, space()).code());
        ctx.line("}");
    }
}
