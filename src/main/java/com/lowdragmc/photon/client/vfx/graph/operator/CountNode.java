package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.Per;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.List;

/** Deals particles, strips or numbers out into groups of so many: the first few are group 0, the next few group 1. */
@NodeAttribute(name = "vfx_count", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 6)
public class CountNode extends VFXOperator {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, Per.OPTION, List.of(Per.PARTICLE, Per.STRIP, Per.NUMBER));
    }

    private boolean isNumbered() {
        return option(Per.OPTION, String.class, Per.PARTICLE).equals(Per.NUMBER);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (isNumbered()) context.addInputPort("number", TypeHandles.INT).withDefaultValue(0);
        context.addInputPort("inGroup", TypeHandles.INT).withDefaultValue(4);
        context.addOutputPort("number", TypeHandles.INT);
        context.addOutputPort("group", TypeHandles.INT);
        context.addOutputPort("place", TypeHandles.INT);
        context.addOutputPort("share", TypeHandles.FLOAT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var number = ctx.temp(GlslType.INT, isNumbered() ? ctx.input("number").code() : vfx.number().code());
        var each = ctx.temp(GlslType.INT, "max(" + ctx.input("inGroup") + ", 1)");
        // rounds down below zero, too
        var group = ctx.temp(GlslType.INT, number + " >= 0 ? " + number + " / " + each + " : -1 - (-1 - " + number + ") / " + each);
        var place = ctx.temp(GlslType.INT, number + " - " + group + " * " + each);
        ctx.output("number", number);
        ctx.output("group", group);
        ctx.output("place", place);
        ctx.output("share", new ShaderExpr("(float(" + place + ") / float(max(" + each + " - 1, 1)))", GlslType.FLOAT));
    }
}
