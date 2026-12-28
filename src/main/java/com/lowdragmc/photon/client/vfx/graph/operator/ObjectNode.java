package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.List;

/** The object playing the effect. */
@NodeAttribute(name = "vfx_object", group = "vfx_operator/vfx_system", graphTypes = VFXGraph.class, priority = 9)
public class ObjectNode extends VFXOperator {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, SPACE, List.of(VFXSpace.WORLD.id(), VFXSpace.LOCAL.id()));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        for (var port : List.of("position", "velocity", "right", "up", "forward")) {
            context.addOutputPort(port, RenderTypeGraphTypes.VEC3);
        }
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var space = VFXSpace.of(option(SPACE, String.class, VFXSpace.WORLD.id()));
        ctx.output("position", vfx.fromSimulation(vfx.toSimulation(new ShaderExpr("vec3(0.0)", GlslType.VEC3), Meaning.POSITION,
                VFXSpace.LOCAL), Meaning.POSITION, space));
        ctx.output("velocity", vfx.fromSimulation(vfx.worldToSimulation(vfx.system(SystemValue.OBJECT_VELOCITY),
                Meaning.DIRECTION), Meaning.DIRECTION, space));
        axis(ctx, vfx, space, "right", "vec3(1.0, 0.0, 0.0)");
        axis(ctx, vfx, space, "up", "vec3(0.0, 1.0, 0.0)");
        axis(ctx, vfx, space, "forward", "vec3(0.0, 0.0, 1.0)");
    }

    private static void axis(ShaderCompileContext ctx, VFXScope vfx, VFXSpace space, String port, String axis) {
        ctx.output(port, new ShaderExpr("pv_direction(" + vfx.fromSimulation(vfx.toSimulation(new ShaderExpr(axis, GlslType.VEC3),
                Meaning.DIRECTION, VFXSpace.LOCAL), Meaning.DIRECTION, space) + ")", GlslType.VEC3));
    }
}
