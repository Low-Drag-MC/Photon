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
import com.lowdragmc.photon.client.vfx.data.points.PointsData;
import com.lowdragmc.photon.client.vfx.data.points.PointsValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.shape.Placement;
import java.util.List;

/** One of the points of a scan, by its number. */
@NodeAttribute(name = "vfx_point_of_cloud", group = "vfx_operator/vfx_shapes", graphTypes = VFXGraph.class, priority = 7)
public class PointOfCloudNode extends VFXOperator {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, ListItemNode.BEYOND, List.of(ListItemNode.REPEAT, ListItemNode.NOTHING));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("cloud", VFXTypes.POINTS).withDefaultValue(PointsValue.defaultValue());
        context.addInputPort("index", TypeHandles.INT).withoutConfigurator();
        Placement.ports(context);
        context.addOutputPort("position", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("color", RenderTypeGraphTypes.VEC4);
        context.addOutputPort("found", TypeHandles.BOOL);
        context.addOutputPort("count", TypeHandles.INT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var points = new PointsData(vfx.object("cloud"));
        vfx.use(points);
        var all = "pd_" + points.name();
        var placement = Placement.read(ctx);
        var index = ctx.temp(GlslType.INT, ctx.isConnected("index") ? ctx.input("index").code() : "int(" + vfx.number() + ")");
        boolean repeats = option(ListItemNode.BEYOND, String.class, ListItemNode.REPEAT).equals(ListItemNode.REPEAT);
        var found = ctx.temp(GlslType.BOOL, repeats ? all + "Count > 0" : index + " >= 0 && " + index + " < " + all + "Count");
        var position = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var color = ctx.temp(GlslType.VEC4, "vec4(0.0)");
        ctx.line("if (" + found + ") {");
        if (repeats) ctx.line(index + " = " + index + " >= 0 ? " + index + " % " + all + "Count : " + all + "Count - 1 - (-1 - " + index + ") % " + all + "Count;");
        ctx.line(position + " = " + placement.outside("uintBitsToFloat(" + all + "[" + index + "].xyz)") + ";");
        ctx.line(color + " = unpackUnorm4x8(" + all + "[" + index + "].w);");
        ctx.line("}");
        ctx.output("position", position);
        ctx.output("color", color);
        ctx.output("found", found);
        ctx.output("count", new ShaderExpr(all + "Count", GlslType.INT));
    }
}
