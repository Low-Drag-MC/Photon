package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Change;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.GridChoices;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/** Evens out what cells next to each other have. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_spread", group = "vfx_block/vfx_grid", graphTypes = VFXGraph.class, priority = 6)
public class SpreadBlock extends GridBlock {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        AttributeOption.define(context, VFXAttributes.VELOCITY);
        choice(context, GridChoices.BORDER, GridChoices.BORDERS);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "rate", 2f);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx, GridCells grid) {
        var attribute = AttributeOption.of(getNodeModel());
        if (!blends(ctx, attribute)) return;
        var before = vfx.read(attribute);
        ctx.line(vfx.write(attribute) + " = " + before + " + (" + grid.change(Change.AVERAGE, attribute, new ShaderExpr("cell", GlslType.IVEC3), border())
                + " - " + start(vfx, attribute) + ") * (1.0 - exp(-max(" + ctx.input("rate") + ", 0.0) * " + vfx.deltaTime() + "));");
    }
}
