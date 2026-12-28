package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.CameraData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

/** Where on the screen a place is, 0..1 from the lower left, and how far in front of the camera. */
@NodeAttribute(name = "vfx_screen_position", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 9)
public class ScreenPositionNode extends VFXOperator {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, "position");
        context.addOutputPort("uv", RenderTypeGraphTypes.VEC2);
        context.addOutputPort("depth", TypeHandles.FLOAT);
        context.addOutputPort("visible", TypeHandles.BOOL);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var position = world(ctx, vfx, "position", space(SPACE));
        ctx.output("depth", ctx.temp(GlslType.FLOAT, CameraData.depth(vfx, position).code()));
        var clip = ctx.temp(GlslType.VEC4, "pd_cameraClip * vec4(" + position + ", 1.0)");
        ctx.output("uv", new ShaderExpr("(" + clip + ".xy / max(" + clip + ".w, 1e-6) * 0.5 + 0.5)", GlslType.VEC2));
        ctx.output("visible", new ShaderExpr("(" + clip + ".w > 0.0 && all(lessThanEqual(abs(" + clip + ".xy), " + clip + ".ww)))", GlslType.BOOL));
    }
}
