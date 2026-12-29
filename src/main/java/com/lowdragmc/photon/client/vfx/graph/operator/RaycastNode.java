package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.BodyData;
import com.lowdragmc.photon.client.vfx.data.world.BlockData;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;

public abstract class RaycastNode extends VFXOperator {

    /** Fills in the {@code PD_Hit hit}. The points are in world axes from the effect's origin. */
    protected abstract void cast(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr from, ShaderExpr to, ShaderExpr radius);

    protected static void blocks(ShaderCompileContext ctx, VFXScope vfx, String hit, ShaderExpr from, ShaderExpr to, ShaderExpr radius, String with, String... met) {
        vfx.use(BlockData.INSTANCE);
        ctx.line(hit + " = pd_sweepBlocks(" + from + ", " + to + ", " + radius + ", " + CollideBlocksBlock.what(with) + (met.length == 0 ? "" : ", " + met[0]) + ");");
        ctx.line("pd_blocksRequest();");
    }

    protected static void bodies(ShaderCompileContext ctx, VFXScope vfx, String hit, BodyData bodies, ShaderExpr from, ShaderExpr to, ShaderExpr radius) {
        vfx.use(bodies);
        ctx.line(hit + " = pd_" + bodies.name() + "Sweep(" + from + ", " + to + ", max(" + radius + ", 0.0), 0.0);");
    }

    /** Whether what it hits can move. */
    protected boolean moving() {
        return false;
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, "position");
        vector(context, "direction", 0, -1, 0);
        number(context, "distance", 16);
        number(context, "radius", 0);
        context.addOutputPort("hit", TypeHandles.BOOL);
        context.addOutputPort("point", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("normal", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("away", TypeHandles.FLOAT);
        if (moving()) context.addOutputPort("velocity", RenderTypeGraphTypes.VEC3);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var space = space(SPACE);
        var from = world(ctx, vfx, "position", space);
        var distance = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("distance") + ", 0.0)");
        var direction = vfx.simulationToWorld(vfx.toSimulation(ctx.input("direction"), Meaning.DIRECTION, space), Meaning.DIRECTION);
        var to = ctx.temp(GlslType.VEC3, from + " + pv_direction(" + direction + ") * " + distance);
        var time = ctx.temp(GlslType.FLOAT, "0.0");
        var normal = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var velocity = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        ctx.line("{");
        ctx.line("PD_Hit hit;");
        cast(ctx, vfx, from, to, ctx.input("radius"));
        ctx.line(time + " = hit.time;");
        ctx.line(normal + " = hit.normal;");
        ctx.line(velocity + " = hit.velocity;");
        ctx.line("}");
        ctx.output("hit", new ShaderExpr("(" + time + " <= 1.0)", GlslType.BOOL));
        ctx.output("point", vfx.fromSimulation(vfx.worldToSimulation(new ShaderExpr("mix(" + from + ", " + to + ", min(" + time + ", 1.0))",
                GlslType.VEC3), Meaning.POSITION), Meaning.POSITION, space));
        ctx.output("normal", new ShaderExpr("pv_direction(" + vfx.fromSimulation(vfx.worldToSimulation(normal, Meaning.DIRECTION),
                Meaning.DIRECTION, space) + ")", GlslType.VEC3));
        ctx.output("away", new ShaderExpr("(min(" + time + ", 1.0) * " + distance + ")", GlslType.FLOAT));
        if (moving()) ctx.output("velocity", vfx.fromSimulation(vfx.worldToSimulation(velocity, Meaning.DIRECTION), Meaning.DIRECTION, space));
    }
}
