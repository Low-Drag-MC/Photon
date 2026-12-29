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
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.BodyData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import java.util.List;

/** One after the other of those around the effect, for what goes to each of them or from one to the next. */
@NodeAttribute(name = "vfx_entity_at", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 4)
public class EntityAtNode extends VFXOperator {
    public static final String ORDER = "order";
    public static final String NEAREST = "Nearest First";
    public static final String CHAIN = "Chain";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        EntityOptions.define(context, this::choice);
        choice(context, ORDER, List.of(NEAREST, CHAIN));
        spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("index", TypeHandles.INT);
        context.addOutputPort("found", TypeHandles.BOOL);
        context.addOutputPort("center", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("size", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("velocity", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("end", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("endVelocity", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("count", TypeHandles.INT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var bodies = EntityOptions.read(getNodeModel()).inOrder(CHAIN.equals(option(ORDER, String.class, NEAREST)) ? BodyData.Order.CHAIN : BodyData.Order.NEAREST);
        vfx.use(bodies);
        var space = space(SPACE);
        var index = ctx.temp(GlslType.INT, ctx.input("index").code());
        var count = "pd_" + bodies.name() + "Count";
        var found = ctx.temp(GlslType.BOOL, index + " >= 0 && " + index + " < " + count);
        var body = "pd_" + bodies.name() + "[" + index + "]";
        var center = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var velocity = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var size = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var end = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var endVelocity = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        ctx.line("if (" + found + ") {");
        ctx.line(center + " = " + vfx.fromSimulation(vfx.worldToSimulation(new ShaderExpr(body + ".center", GlslType.VEC3), Meaning.POSITION), Meaning.POSITION, space) + ";");
        ctx.line(velocity + " = " + vfx.fromSimulation(vfx.worldToSimulation(new ShaderExpr(body + ".velocity", GlslType.VEC3), Meaning.DIRECTION), Meaning.DIRECTION, space) + ";");
        ctx.line(size + " = " + body + ".extent * 2.0;");
        ctx.line(end + " = " + vfx.fromSimulation(vfx.worldToSimulation(new ShaderExpr(body + ".end", GlslType.VEC3), Meaning.POSITION), Meaning.POSITION, space) + ";");
        ctx.line(endVelocity + " = " + vfx.fromSimulation(vfx.worldToSimulation(new ShaderExpr("pd_bodyVelocity(" + body + ", " + body + ".end)", GlslType.VEC3), Meaning.DIRECTION), Meaning.DIRECTION, space) + ";");
        ctx.line("}");
        ctx.output("found", found);
        ctx.output("center", center);
        ctx.output("velocity", velocity);
        ctx.output("size", size);
        ctx.output("end", end);
        ctx.output("endVelocity", endVelocity);
        ctx.output("count", new ShaderExpr(count, GlslType.INT));
    }
}
