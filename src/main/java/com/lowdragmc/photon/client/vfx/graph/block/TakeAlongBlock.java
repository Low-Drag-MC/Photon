package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** Leaves, dust or smoke in the way of something that moves: it pushes them aside and drags them behind it. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_take_along", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 2)
public class TakeAlongBlock extends AbstractForceBlock {
    public static final String BY = "by";
    public static final String ENTITIES = "Entities";
    public static final String POINT = "A Point";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, BY, List.of(ENTITIES, RigidBodyOptions.RIGID_BODIES, POINT));
        if (isPoint()) spaceOption(context);
        else if (isRigid()) RigidBodyOptions.define(context);
        else EntityOptions.define(context, this::choice);
    }

    private boolean isPoint() {
        return option(BY, String.class, ENTITIES).equals(POINT);
    }

    private boolean isRigid() {
        return option(BY, String.class, ENTITIES).equals(RigidBodyOptions.RIGID_BODIES);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (isPoint()) {
            vector(context, "center", 0, 0, 0);
            vector(context, "velocity", 0, 0, 0);
            number(context, "radius", 0.5f);
        }
        number(context, "reach", 1f);
        number(context, "along", 1f);
        number(context, "aside", 0.7f);
        number(context, "push", 0f);
        number(context, "drag", 8f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/sweep.glsl");
        var at = ctx.temp(GlslType.VEC3, vfx.simulationToWorld(vfx.read(VFXAttributes.POSITION), Meaning.POSITION).code());
        var length = isPoint() ? scale(vfx) + " * " + vfx.worldLength() : "";
        var reach = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("reach") + length + ", 1e-4)");
        var along = ctx.temp(GlslType.FLOAT, ctx.input("along").code());
        var aside = ctx.temp(GlslType.FLOAT, ctx.input("aside").code());
        var push = ctx.temp(GlslType.FLOAT, ctx.input("push").code());
        var drag = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("drag") + ", 0.0) / " + mass(vfx));
        var wind = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var holds = ctx.temp(GlslType.FLOAT, "0.0");
        ctx.line("{");
        if (isPoint()) {
            ctx.line("vec3 center = " + world(vfx, "center", Meaning.POSITION, ctx) + ";");
            ctx.line("vec3 moves = " + world(vfx, "velocity", Meaning.DIRECTION, ctx) + ";");
            ctx.line("float away = distance(" + at + ", center) - " + ctx.input("radius") + length + ";");
        } else {
            var bodies = isRigid() ? RigidBodyOptions.read(getNodeModel()) : EntityOptions.read(getNodeModel());
            vfx.use(bodies);
            ctx.line("for (int i = 0; i < pd_" + bodies.name() + "Count; i++) {");
            ctx.line("vec3 center = pd_" + bodies.name() + "[i].center;");
            ctx.line("vec3 moves = pd_bodyVelocity(pd_" + bodies.name() + "[i], " + at + ");");
            ctx.line("float away = pd_" + bodies.name() + "Distance(i, " + at + ");");
        }
        ctx.line("float near = clamp(1.0 - max(away, 0.0) / " + reach + ", 0.0, 1.0);");
        ctx.line("near *= near;");
        // aside of the way it goes, not back along it
        ctx.line("float fast = length(moves);");
        ctx.line("vec3 off = " + at + " - center;");
        ctx.line("vec3 side = fast > 1e-3 ? off - moves * (dot(off, moves) / (fast * fast)) : off;");
        // one that stands still leaves the air alone
        ctx.line("near *= min(1.0, fast + abs(" + push + "));");
        ctx.line(wind + " += near * (moves * " + along + " + pv_direction(side) * (fast * " + aside + ") + pv_direction(off) * " + push + ");");
        ctx.line(holds + " += near;");
        if (!isPoint()) ctx.line("}");
        ctx.line("}");
        ctx.line("if (" + holds + " > 0.0) {");
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " += (" + vfx.worldToSimulation(new ShaderExpr("(" + wind + " / max(" + holds + ", 1e-4))", GlslType.VEC3), Meaning.DIRECTION)
                + " - " + velocity + ") * (1.0 - exp(-" + drag + " * " + holds + " * " + vfx.deltaTime() + "));");
        ctx.line("}");
    }

    private String world(VFXScope vfx, String port, Meaning meaning, ShaderCompileContext ctx) {
        return vfx.simulationToWorld(vfx.toSimulation(ctx.input(port), meaning, space()), meaning).code();
    }
}
