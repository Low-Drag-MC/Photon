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
import com.lowdragmc.photon.client.vfx.data.ListData;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import java.util.List;

@NodeAttribute(name = "vfx_list_item", group = "vfx_operator/vfx_system", graphTypes = VFXGraph.class, priority = 6)
public class ListItemNode extends VFXOperator {
    public static final String BEYOND = "beyond";
    public static final String REPEAT = "Repeat";
    public static final String CLAMP = "Clamp";
    public static final String NOTHING = "Nothing";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, BEYOND, List.of(REPEAT, CLAMP, NOTHING));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("list", VFXTypes.LIST).withDefaultValue(ListValue.EMPTY);
        context.addInputPort("index", TypeHandles.INT);
        context.addOutputPort("vector", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("number", TypeHandles.FLOAT);
        context.addOutputPort("value", RenderTypeGraphTypes.VEC4);
        context.addOutputPort("found", TypeHandles.BOOL);
        context.addOutputPort("count", TypeHandles.INT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var list = new ListData(vfx.object("list"));
        vfx.use(list);
        var items = "pd_" + list.name();
        var count = items + "Count";
        var index = ctx.temp(GlslType.INT, ctx.input("index").code());
        var inside = index + " >= 0 && " + index + " < " + count;
        var beyond = option(BEYOND, String.class, REPEAT);
        var at = switch (beyond) {
            case NOTHING -> index.code();
            case CLAMP -> "clamp(" + index + ", 0, " + count + " - 1)";
            // the one before the first is the last; the rest of dividing a negative number is up to the driver
            default -> "(" + index + " >= 0 ? " + index + " % " + count + " : " + count + " - 1 - (-1 - " + index + ") % " + count + ")";
        };
        var found = ctx.temp(GlslType.BOOL, beyond.equals(NOTHING) ? inside : count + " > 0");
        var value = ctx.temp(GlslType.VEC4, "vec4(0.0)");
        ctx.line("if (" + found + ") " + value + " = " + items + "[" + at + "];");
        ctx.output("value", value);
        ctx.output("vector", new ShaderExpr(value + ".xyz", GlslType.VEC3));
        ctx.output("number", new ShaderExpr(value + ".w", GlslType.FLOAT));
        ctx.output("found", found);
        ctx.output("count", new ShaderExpr(count, GlslType.INT));
    }
}
