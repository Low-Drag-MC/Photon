package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.GridChoices;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;

@NodeAttribute(name = "vfx_grid_value", group = "vfx_operator/vfx_grid", graphTypes = VFXGraph.class, priority = 3)
public class GridValueNode extends GridNode {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        super.onDefineOptions(context);
        if (!byCell()) choice(context, GridChoices.FILTER, GridChoices.FILTERS);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        super.onDefinePorts(context);
        context.addOutputPort("value", AttributeOption.portType(attribute().type()));
        context.addOutputPort("inside", TypeHandles.BOOL);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var attribute = attribute();
        var grid = GridChoices.find(ctx, vfx, system());
        if (grid == null) {
            ctx.output("value", ctx.unavailable(attribute.type()));
            ctx.output("inside", ctx.unavailable(GlslType.BOOL));
            return;
        }
        var at = within(ctx, vfx, grid);
        var filter = byCell() || attribute.type() == GlslType.INT || attribute.type() == GlslType.BOOL ? GridChoices.NEAREST
                : option(GridChoices.FILTER, String.class, GridChoices.SMOOTH);
        var value = switch (filter) {
            case GridChoices.NEAREST -> grid.in(attribute, cell(at), border());
            case GridChoices.SHARP -> grid.sharp(attribute, at, border());
            default -> grid.smooth(attribute, at, border());
        };
        ctx.output("value", vfx.fromSimulation(value, attribute.meaning(), space(SPACE)));
        ctx.output("inside", grid.has(cell(at)));
    }
}
