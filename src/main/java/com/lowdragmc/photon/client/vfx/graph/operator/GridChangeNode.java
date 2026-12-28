package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Change;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.GridChoices;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import java.util.List;
import net.minecraft.network.chat.Component;

@NodeAttribute(name = "vfx_grid_change", group = "vfx_operator/vfx_grid", graphTypes = VFXGraph.class, priority = 2)
public class GridChangeNode extends GridNode {
    public static final String CHANGE = "change";
    public static final String DIVERGENCE = "Divergence";
    public static final String CURL = "Curl";
    public static final String SLOPE = "Slope";
    public static final String AVERAGE = "Neighbour Average";

    private Change change() {
        return switch (option(CHANGE, String.class, DIVERGENCE)) {
            case CURL -> Change.CURL;
            case SLOPE -> Change.GRADIENT;
            case AVERAGE -> Change.AVERAGE;
            default -> Change.DIVERGENCE;
        };
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, CHANGE, List.of(DIVERGENCE, CURL, SLOPE, AVERAGE));
        super.onDefineOptions(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        super.onDefinePorts(context);
        context.addOutputPort("value", AttributeOption.portType(GridCells.type(change(), attribute().type())));
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var attribute = attribute();
        var grid = GridChoices.find(ctx, vfx, system());
        boolean known = GridCells.takes(change(), attribute.type());
        if (!known) ctx.error(Component.translatable("vfx.error.grid_change", attribute.type().glsl()));
        if (grid == null || !known) {
            ctx.output("value", ctx.unavailable(GridCells.type(change(), attribute.type())));
            return;
        }
        var value = grid.change(change(), attribute, cell(within(ctx, vfx, grid)), border());
        var meaning = switch (change()) {
            case GRADIENT, CURL -> Meaning.DIRECTION;
            case DIVERGENCE -> Meaning.PLAIN;
            case AVERAGE -> attribute.meaning();
        };
        ctx.output("value", vfx.fromSimulation(value, meaning, space(SPACE)));
    }
}
