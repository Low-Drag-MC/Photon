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
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.data.NeighborData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.List;
import net.minecraft.network.chat.Component;

/** What other particles of the system there are around a place: the particle itself when nothing is wired to it. */
@NodeAttribute(name = "vfx_neighbors", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 2)
public class NeighborsNode extends VFXOperator {
    public static final String RADIUS = "radius";
    public static final String MOST = "most";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, "position");
        number(context, RADIUS, 1f);
        context.addInputPort(MOST, TypeHandles.INT).withDefaultValue(32);
        context.addOutputPort("count", TypeHandles.INT);
        context.addOutputPort("center", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("velocity", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("away", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("nearest", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("distance", TypeHandles.FLOAT);
    }

    /** The grid for the radius the node has; made to measure when it is a fixed one. */
    public static NeighborData data(ShaderCompileContext ctx, String port) {
        var input = ctx.isConnected(port) ? null : ctx.node().getInputsById().get(port);
        return new NeighborData(input != null && input.getEmbeddedValue() != null
                && input.getEmbeddedValue().getValue() instanceof Number number ? Math.max(number.floatValue(), 0) : 0);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        if (vfx.stage() != VFXStage.UPDATE) {
            ctx.error(Component.translatable("vfx.error.update_only"));
            for (var port : List.of("center", "velocity", "away", "nearest")) ctx.output(port, ctx.unavailable(GlslType.VEC3));
            ctx.output("count", ctx.unavailable(GlslType.INT));
            ctx.output("distance", ctx.unavailable(GlslType.FLOAT));
            return;
        }
        // in the grid is only what is kept
        vfx.read(VFXAttributes.VELOCITY);
        var space = space(SPACE);
        var data = data(ctx, RADIUS);
        vfx.use(data);
        var own = !ctx.isConnected("position");
        var position = ctx.temp(GlslType.VEC3, (own ? vfx.readStart(VFXAttributes.POSITION)
                : vfx.toSimulation(ctx.input("position"), Meaning.POSITION, space)).code());
        var count = ctx.temp(GlslType.INT, "0");
        var center = ctx.temp(GlslType.VEC3, position.code());
        var velocity = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var away = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var nearest = ctx.temp(GlslType.VEC3, position.code());
        var distance = ctx.temp(GlslType.FLOAT, "0.0");
        ctx.line("{");
        ctx.line("PD_Crowd crowd = pd_" + data.name() + "Around(" + position + ", " + ctx.input(RADIUS) + scale(vfx, space) + ", "
                + (own ? "pv_n" : "PD_NOBODY") + ", max(" + ctx.input(MOST) + ", 1));");
        ctx.line(count + " = crowd.count;");
        ctx.line(distance + " = crowd.distance;");
        ctx.line(nearest + " = crowd.nearest;");
        ctx.line("if (crowd.count > 0) {");
        ctx.line(center + " = crowd.positions / float(crowd.count);");
        ctx.line(velocity + " = crowd.velocities / float(crowd.count);");
        ctx.line(away + " = crowd.away / float(crowd.count);");
        ctx.line("}");
        ctx.line("}");
        ctx.output("count", count);
        ctx.output("center", vfx.fromSimulation(center, Meaning.POSITION, space));
        ctx.output("velocity", vfx.fromSimulation(velocity, Meaning.DIRECTION, space));
        // how crowded it is there, not a way: turned, but as long as it was
        ctx.output("away", new ShaderExpr("(" + vfx.fromSimulation(away, Meaning.DIRECTION, space) + scale(vfx, space) + ")", GlslType.VEC3));
        ctx.output("nearest", vfx.fromSimulation(nearest, Meaning.POSITION, space));
        ctx.output("distance", new ShaderExpr("(" + distance + " / max(1.0e-9, 1.0" + scale(vfx, space) + "))", GlslType.FLOAT));
    }

    private static String scale(VFXScope vfx, VFXSpace space) {
        return space == vfx.space() ? "" : " * length(" + vfx.toSimulation(new ShaderExpr("vec3(0.0, 1.0, 0.0)", GlslType.VEC3), Meaning.DIRECTION, space) + ")";
    }
}
