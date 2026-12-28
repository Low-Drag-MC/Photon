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
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;

/** The entity whose box is closest to a place. */
@NodeAttribute(name = "vfx_nearest_entity", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 3)
public class NearestEntityNode extends VFXOperator {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        EntityOptions.define(context, this::choice);
        spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, "position");
        context.addOutputPort("found", TypeHandles.BOOL);
        context.addOutputPort("center", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("size", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("velocity", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("distance", TypeHandles.FLOAT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var bodies = EntityOptions.read(getNodeModel());
        vfx.use(bodies);
        var space = space(SPACE);
        var at = world(ctx, vfx, "position", space);
        var distance = ctx.temp(GlslType.FLOAT, "0.0");
        var index = ctx.temp(GlslType.INT, "pd_" + bodies.name() + "Nearest(" + at + ", " + distance + ")");
        var found = ctx.temp(GlslType.BOOL, index + " >= 0");
        var body = "pd_" + bodies.name() + "[max(" + index + ", 0)]";
        var center = ctx.temp(GlslType.VEC3, found + " ? " + body + ".center : " + at);
        var velocity = ctx.temp(GlslType.VEC3, found + " ? " + body + ".velocity : vec3(0.0)");
        ctx.output("found", found);
        ctx.output("distance", distance);
        ctx.output("center", vfx.fromSimulation(vfx.worldToSimulation(center, Meaning.POSITION), Meaning.POSITION, space));
        ctx.output("velocity", vfx.fromSimulation(vfx.worldToSimulation(velocity, Meaning.DIRECTION), Meaning.DIRECTION, space));
        ctx.output("size", new ShaderExpr("(" + found + " ? " + body + ".extent * 2.0 : vec3(0.0))", GlslType.VEC3));
    }
}
