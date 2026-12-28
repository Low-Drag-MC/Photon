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
import com.lowdragmc.photon.client.vfx.data.CameraData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.List;

/** What the effect is seen from. */
@NodeAttribute(name = "vfx_camera", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 10)
public class CameraNode extends VFXOperator {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        for (var port : List.of("position", "forward", "up", "right")) {
            context.addOutputPort(port, RenderTypeGraphTypes.VEC3);
        }
        context.addOutputPort("fov", TypeHandles.FLOAT);
        context.addOutputPort("aspect", TypeHandles.FLOAT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        ctx.output("position", vfx.fromSimulation(CameraData.position(vfx), Meaning.POSITION, space(SPACE)));
        direction(ctx, vfx, "forward", CameraData.forward(vfx));
        direction(ctx, vfx, "up", CameraData.up(vfx));
        direction(ctx, vfx, "right", CameraData.right(vfx));
        ctx.output("fov", new ShaderExpr("pd_cameraFov", GlslType.FLOAT));
        ctx.output("aspect", new ShaderExpr("pd_cameraAspect", GlslType.FLOAT));
    }

    private void direction(ShaderCompileContext ctx, VFXScope vfx, String port, ShaderExpr value) {
        ctx.output(port, new ShaderExpr("pv_direction(" + vfx.fromSimulation(value, Meaning.DIRECTION, space(SPACE)) + ")", GlslType.VEC3));
    }
}
