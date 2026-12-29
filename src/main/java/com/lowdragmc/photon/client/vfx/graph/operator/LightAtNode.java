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
import com.lowdragmc.photon.client.vfx.data.world.LightData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

@NodeAttribute(name = "vfx_light_at", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 4)
public class LightAtNode extends VFXOperator {
    public static final String SLOPE = "whichWay";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        spaceOption(context, SPACE);
        context.addOption(SLOPE, TypeHandles.BOOL).withDefaultValue(false).build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, "position");
        context.addOutputPort("light", RenderTypeGraphTypes.VEC2);
        context.addOutputPort("block", TypeHandles.FLOAT);
        context.addOutputPort("sky", TypeHandles.FLOAT);
        context.addOutputPort("brightness", TypeHandles.FLOAT);
        if (option(SLOPE, Boolean.class, false)) {
            context.addOutputPort("towardLamps", RenderTypeGraphTypes.VEC3);
            context.addOutputPort("towardSky", RenderTypeGraphTypes.VEC3);
        }
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var at = ctx.temp(GlslType.VEC3, world(ctx, vfx, "position", space(SPACE)).code());
        var light = ctx.temp(GlslType.VEC2, LightData.at(vfx, at, "vec2(15.0)").code());
        ctx.output("light", light);
        ctx.output("block", new ShaderExpr(light + ".x", GlslType.FLOAT));
        ctx.output("sky", new ShaderExpr(light + ".y", GlslType.FLOAT));
        ctx.output("brightness", new ShaderExpr("(max(" + light + ".x, " + light + ".y) / 15.0)", GlslType.FLOAT));
        if (option(SLOPE, Boolean.class, false)) {
            var lamps = ctx.temp(GlslType.VEC3, "vec3(0.0)");
            var sky = ctx.temp(GlslType.VEC3, "vec3(0.0)");
            ctx.line("for (int a = 0; a < 6; a++) {");
            ctx.line("vec3 side = vec3(0.0);");
            ctx.line("side[a >> 1] = (a & 1) == 0 ? 1.0 : -1.0;");
            ctx.line("vec2 there = " + LightData.at(vfx, new ShaderExpr("(" + at + " + side)", GlslType.VEC3), light.code()) + ";");
            // from one block to the next it never loses more than a little: that is a wall, and says nothing
            ctx.line("vec2 more = there - " + light + ";");
            ctx.line("if (max(abs(more.x), abs(more.y)) < 2.5) {");
            ctx.line(lamps + " += side * more.x * 0.5;");
            ctx.line(sky + " += side * more.y * 0.5;");
            ctx.line("}");
            ctx.line("}");
            ctx.output("towardLamps", vfx.fromSimulation(vfx.worldToSimulation(lamps, Meaning.DIRECTION), Meaning.DIRECTION, space(SPACE)));
            ctx.output("towardSky", vfx.fromSimulation(vfx.worldToSimulation(sky, Meaning.DIRECTION), Meaning.DIRECTION, space(SPACE)));
        }
    }
}
