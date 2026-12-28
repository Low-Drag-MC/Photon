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
import com.lowdragmc.photon.client.vfx.data.SceneData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

/** What is seen on the screen where a place would be: how far behind it, which way it faces and its colour. */
@NodeAttribute(name = "vfx_scene", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 8)
public class SceneNode extends VFXOperator {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, "position");
        context.addOutputPort("visible", TypeHandles.BOOL);
        context.addOutputPort("behind", TypeHandles.FLOAT);
        context.addOutputPort("point", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("normal", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("color", RenderTypeGraphTypes.VEC3);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.use(SceneData.INSTANCE);
        var space = space(SPACE);
        var at = world(ctx, vfx, "position", space);
        var uv = ctx.temp(GlslType.VEC2, "vec2(0.0)");
        ctx.output("visible", ctx.temp(GlslType.BOOL, "pd_sceneUv(" + at + ", " + uv + ")"));
        var point = ctx.temp(GlslType.VEC3, "pd_scenePoint(" + uv + ", pd_sceneRaw(" + uv + "))");
        ctx.output("behind", new ShaderExpr("(pd_sceneAway(" + point + ") - pd_sceneAway(" + at + "))", GlslType.FLOAT));
        ctx.output("point", vfx.fromSimulation(vfx.worldToSimulation(point, Meaning.POSITION), Meaning.POSITION, space));
        ctx.output("normal", new ShaderExpr("pv_direction(" + vfx.fromSimulation(vfx.worldToSimulation(
                new ShaderExpr("pd_sceneNormal(" + uv + ", " + point + ")", GlslType.VEC3), Meaning.DIRECTION), Meaning.DIRECTION, space)
                + ")", GlslType.VEC3));
        ctx.output("color", new ShaderExpr("textureLod(pd_sceneColorTexture, " + uv + ", 0.0).rgb", GlslType.VEC3));
    }
}
