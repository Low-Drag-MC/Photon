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
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastWorldNode;
import java.util.List;

/** Sees what is in the way before it gets there and turns towards where the way is free, as fast as the distance left calls for. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_steer_clear", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 2)
public class SteerClearBlock extends VFXBlock {
    public static final String WAYS = "ways";
    public static final String ANY_WAY = "Any Way";
    public static final String ON_THE_LEVEL = "On the Level";

    private boolean level() {
        return option(WAYS, String.class, ANY_WAY).equals(ON_THE_LEVEL);
    }

    private boolean avoids(String kind) {
        return option(kind, Boolean.class, kind.equals(RaycastWorldNode.BLOCKS));
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, WAYS, List.of(ANY_WAY, ON_THE_LEVEL));
        for (var kind : RaycastWorldNode.kinds()) flag(context, kind, kind.equals(RaycastWorldNode.BLOCKS));
        if (avoids(RaycastWorldNode.ENTITIES)) EntityOptions.define(context, this::choice);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "ahead", 3f);
        number(context, "radius", 0.3f);
        number(context, "strength", 2f);
        number(context, "brake", 0f);
        if (level()) number(context, "steps", 0.5f);
        context.addInputPort("feelers", TypeHandles.INT).withDefaultValue(9);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var from = ctx.temp(GlslType.VEC3, vfx.simulationToWorld(vfx.read(VFXAttributes.POSITION), Meaning.POSITION).code());
        var velocity = ctx.temp(GlslType.VEC3, vfx.simulationToWorld(vfx.read(VFXAttributes.VELOCITY), Meaning.DIRECTION).code());
        var rest = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        if (level()) {
            ctx.line(rest + ".y = " + velocity + ".y;");
            ctx.line(velocity + ".y = 0.0;");
            ctx.line(from + ".y += max(" + ctx.input("steps") + ", 0.0) * " + vfx.worldLength() + ";");
        }
        var speed = ctx.temp(GlslType.FLOAT, "length(" + velocity + ")");
        var ahead = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("ahead") + ", 0.0) * " + vfx.worldLength());
        ctx.line("if (" + speed + " > 1e-4 && " + ahead + " > 1e-4) {");
        ctx.line("vec3 way = " + velocity + " / " + speed + ";");
        ctx.line("vec3 side = cross(vec3(0.0, 1.0, 0.0), way);");
        ctx.line("side = dot(side, side) > 1e-6 ? normalize(side) : pv_perpendicular(way);");
        ctx.line("vec3 over = cross(way, side);");
        ctx.line("float wide = max(" + ctx.input("radius") + ", 0.0) * " + vfx.worldLength() + ";");
        ctx.line("int feelers = clamp(" + ctx.input("feelers") + ", 2, 32);");
        ctx.line("float left = 1.0, most = -1e9;");
        ctx.line("vec3 best = way;");
        // the first looks straight ahead, and mostly it is the only one; the others are bent away from that more and more
        ctx.line("for (int i = -1; i < feelers; i++) {");
        ctx.line("vec3 feeler = way;");
        ctx.line("float bend = 0.0;");
        ctx.line("if (i >= 0) {");
        if (level()) {
            ctx.line("bend = mix(0.4, 2.6, float(i >> 1) / max(float((feelers - 1) >> 1), 1.0));");
            ctx.line("feeler = way * cos(bend) + side * ((i & 1) == 0 ? sin(bend) : -sin(bend));");
        } else {
            ctx.line("bend = mix(0.4, 2.6, float(i) / float(feelers - 1));");
            // not all of them the same side of a flat wall, but neighbours much the same
            ctx.line("float round_ = 2.3999632 * float(i) + (" + vfx.random(0) + " - 0.5);");
            ctx.line("feeler = way * cos(bend) + (side * cos(round_) + over * sin(round_)) * sin(bend);");
        }
        ctx.line("}");
        ctx.line("PD_Hit hit;");
        RaycastWorldNode.first(ctx, vfx, "hit", this::avoids, getNodeModel(), from, new ShaderExpr("(" + from + " + feeler * " + ahead + ")", GlslType.VEC3),
                new ShaderExpr("wide", GlslType.FLOAT), null);
        ctx.line("float open = min(hit.time, 1.0);");
        ctx.line("if (i < 0) {");
        ctx.line("left = open;");
        ctx.line("if (hit.time > 1.0) break;");
        ctx.line("}");
        ctx.line("float worth = open - 0.15 * bend;");
        ctx.line("if (worth > most) {");
        ctx.line("most = worth;");
        ctx.line("best = feeler;");
        ctx.line("}");
        ctx.line("if (hit.time > 1.0) break;");
        ctx.line("}");
        ctx.line("if (left < 1.0) {");
        // so near that it could not get round any more it turns no faster for that
        ctx.line("float near = max(left, 0.15) * " + ahead + ";");
        ctx.line("float turned = 1.0 - exp(-max(" + ctx.input("strength") + ", 0.0) * " + speed + " / near * " + vfx.deltaTime() + ");");
        ctx.line("way = pv_direction(mix(way, best, turned));");
        ctx.line(speed + " *= exp(-max(" + ctx.input("brake") + ", 0.0) * (1.0 - left) * " + speed + " / near * " + vfx.deltaTime() + ");");
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = " + vfx.worldToSimulation(new ShaderExpr("(way * " + speed + " + " + rest + ")", GlslType.VEC3),
                Meaning.DIRECTION) + ";");
        ctx.line("}");
        ctx.line("}");
    }
}
