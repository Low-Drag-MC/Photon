package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.SceneData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import java.util.List;

/** Puts new particles onto what is seen on the screen. Those that would be on the sky are never born. */
@UseWithContext(InitializeContext.class)
@NodeAttribute(name = "vfx_position_scene", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 8)
public class PositionSceneBlock extends VFXBlock {
    public static final String WHERE = "where";
    public static final String RANDOM = "Random";
    /** One after the other, line by line from the lower left. */
    public static final String GRID = "Grid";
    public static final String CUSTOM = "Custom";
    /** Whether they also take the colour that is there. */
    public static final String COLOR = "takeColor";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, WHERE, List.of(RANDOM, GRID, CUSTOM));
        flag(context, COLOR, false);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        switch (option(WHERE, String.class, RANDOM)) {
            case GRID -> {
                context.addInputPort("columns", TypeHandles.INT).withDefaultValue(64);
                context.addInputPort("rows", TypeHandles.INT).withDefaultValue(36);
            }
            case CUSTOM -> context.addInputPort("uv", RenderTypeGraphTypes.VEC2).withDefaultValue(new org.joml.Vector2f(0.5f));
            default -> {
            }
        }
        number(context, "lift", 0f);
        number(context, "farthest", 256f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.use(SceneData.INSTANCE);
        var uv = ctx.temp(GlslType.VEC2, switch (option(WHERE, String.class, RANDOM)) {
            case GRID -> {
                var cells = ctx.temp(GlslType.VEC2, "vec2(max(" + ctx.input("columns") + ", 1), max(" + ctx.input("rows") + ", 1))");
                var id = ctx.temp(GlslType.FLOAT, "float(" + vfx.read(VFXAttributes.PARTICLE_ID) + " % int(" + cells + ".x * " + cells + ".y))");
                yield "(vec2(mod(" + id + ", " + cells + ".x), floor(" + id + " / " + cells + ".x)) + 0.5) / " + cells;
            }
            case CUSTOM -> ctx.input("uv").code();
            default -> "vec2(" + vfx.random(0) + ", " + vfx.random(1) + ")";
        });
        var raw = ctx.temp(GlslType.FLOAT, "pd_sceneRaw(" + uv + ")");
        var point = ctx.temp(GlslType.VEC3, "pd_scenePoint(" + uv + ", " + raw + ")");
        ctx.line("if (" + raw + " >= 1.0 || pd_sceneAway(" + point + ") > " + ctx.input("farthest") + ") {");
        vfx.kill();
        ctx.line("}");
        var normal = ctx.temp(GlslType.VEC3, "pd_sceneNormal(" + uv + ", " + point + ")");
        ctx.line(vfx.write(VFXAttributes.POSITION) + " = " + vfx.worldToSimulation(
                new ShaderExpr("(" + point + " + " + normal + " * " + ctx.input("lift") + ")", GlslType.VEC3), Meaning.POSITION) + ";");
        ctx.line(vfx.write(VFXAttributes.DIRECTION) + " = pv_direction(" + vfx.worldToSimulation(normal, Meaning.DIRECTION) + ");");
        if (option(COLOR, Boolean.class, false)) {
            ctx.line(vfx.write(VFXAttributes.COLOR) + ".rgb = textureLod(pd_sceneColorTexture, " + uv + ", 0.0).rgb;");
        }
    }
}
