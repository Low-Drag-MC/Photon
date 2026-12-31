package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.BodyData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** Whatever goes through the cells of a grid takes along what is in them. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_stir", group = "vfx_block/vfx_grid", graphTypes = VFXGraph.class, priority = 3)
public class StirBlock extends GridBlock {
    public static final String BY = "stirredBy";
    public static final String ENTITIES = "Entities";
    public static final String COLLIDERS = "Colliders";
    public static final String POINT = "Point";
    public static final String WHEN_STILL = "whenStill";

    private String by() {
        return option(BY, String.class, ENTITIES);
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, BY, List.of(ENTITIES, COLLIDERS, RigidBodyOptions.RIGID_BODIES, POINT));
        if (by().equals(ENTITIES)) EntityOptions.define(context, this::choice);
        if (by().equals(RigidBodyOptions.RIGID_BODIES)) RigidBodyOptions.define(context);
        flag(context, WHEN_STILL, true);
        if (by().equals(POINT)) spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (by().equals(POINT)) {
            context.addInputPort("position", RenderTypeGraphTypes.VEC3);
            number(context, "radius", 0.5f);
            context.addInputPort("velocity", RenderTypeGraphTypes.VEC3);
        }
        number(context, "strength", 14f);
        number(context, "carries", 1f);
        number(context, "softness", 0.2f);
        number(context, "waves", 1f);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx, GridCells grid) {
        vfx.include("photon:vfx/sweep.glsl");
        var shape = grid.shape();
        boolean shallow = Water.isShallow(vfx), waves = Water.hasWaves(vfx);
        var place = vfx.read(VFXAttributes.POSITION);
        // in water it is all of the column that counts
        var low = shallow ? vfx.read(ShallowWaterBlock.GROUND).code() : place + ".y" + (waves ? " + " + vfx.read(WavesBlock.HEIGHT) : "");
        ctx.line("vec3 low = " + world(vfx, "vec3(" + place + ".x, " + low + ", " + place + ".z)", Meaning.POSITION) + ";");
        ctx.line("vec3 column = " + (shallow ? world(vfx, "vec3(0.0, " + vfx.read(ShallowWaterBlock.DEPTH) + ", 0.0)", Meaning.DIRECTION) : "vec3(0.0)") + ";");
        float widest = 0;
        for (int axis = 0; axis < 3; axis++) if (shape.spans(axis)) widest = Math.max(widest, shape.cell(axis));
        // narrower than a cell, and it could slip through between their middles
        ctx.line("float soft = max(max(" + ctx.input("softness") + ", " + widest + ") * " + vfx.worldLength() + ", 1e-4);");
        var away = "pd_bodyDistance(body, at)";
        if (by().equals(POINT)) {
            var at = vfx.simulationToWorld(vfx.toSimulation(ctx.input("position"), Meaning.POSITION, space()), Meaning.POSITION);
            var way = vfx.simulationToWorld(vfx.toSimulation(ctx.input("velocity"), Meaning.DIRECTION, space()), Meaning.DIRECTION);
            ctx.line("{");
            ctx.line("PD_Body body = PD_Body(" + at + ", 1, vec4(0.0, 0.0, 0.0, 1.0), vec3(0.0), max(" + ctx.input("radius") + scale(vfx) + ", 0.0) * "
                    + vfx.worldLength() + ", " + way + ", 0, vec3(0.0), 0, vec3(0.0), 0);");
        } else {
            var bodies = switch (by()) {
                case COLLIDERS -> BodyData.COLLIDERS;
                case RigidBodyOptions.RIGID_BODIES -> RigidBodyOptions.read(getNodeModel());
                default -> EntityOptions.read(getNodeModel());
            };
            vfx.use(bodies);
            away = "pd_" + bodies.name() + "Distance(i, at)";
            ctx.line("for (int i = 0; i < pd_" + bodies.name() + "Count; i++) {");
            ctx.line("PD_Body body = pd_" + bodies.name() + "[i];");
        }
        ctx.line("vec3 at = low + column * clamp(dot(body.center - low, column) / max(dot(column, column), 1e-9), 0.0, 1.0);");
        ctx.line("vec3 moves = pd_bodyVelocity(body, at);");
        ctx.line("float speed = length(moves), inside = 1.0 - smoothstep(-0.5 * soft, 0.5 * soft, " + away + ");");
        if (!option(WHEN_STILL, Boolean.class, true)) ctx.line("inside *= smoothstep(0.3, 1.5, speed);");
        if (shallow) ctx.line("if (" + vfx.read(ShallowWaterBlock.DEPTH) + " <= 0.0) inside = 0.0;");
        ctx.line("if (inside > 0.0) {");
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        ctx.line("vec3 way = " + vfx.worldToSimulation(new ShaderExpr("moves", GlslType.VEC3), Meaning.DIRECTION) + " * " + ctx.input("carries") + ";");
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " += (way - " + velocity + ") * vec3(" + (shape.spans(0) ? 1 : 0) + ", " + (shape.spans(1) ? 1 : 0) + ", "
                + (shape.spans(2) ? 1 : 0) + ") * (1.0 - exp(-max(" + ctx.input("strength") + ", 0.0) * inside * " + vfx.deltaTime() + "));");
        if (waves) {
            // piled up in front of it and missing behind; a wave has its own speed and does not grow with that of what makes it
            ctx.line("if (speed > 0.05) {");
            ctx.line("float ahead = dot(at - body.center, moves) / (speed * pd_bodyReach(body, moves / speed));");
            ctx.line(vfx.write(WavesBlock.RISE) + " = " + vfx.read(WavesBlock.RISE) + " + inside * clamp(ahead, -1.0, 1.0) * min(speed, 6.0) * 9.0 * "
                    + ctx.input("waves") + " * " + vfx.deltaTime() + ";");
            ctx.line("}");
        }
        ctx.line("}");
        ctx.line("}");
    }

    private static ShaderExpr world(VFXScope vfx, String value, Meaning meaning) {
        return vfx.simulationToWorld(new ShaderExpr(value, GlslType.VEC3), meaning);
    }
}
