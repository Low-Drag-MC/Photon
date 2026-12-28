package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.GridChoices;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** Each cell takes what was where its content comes from: what a grid holds is carried on by a velocity. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_flow_along", group = "vfx_block/vfx_grid", graphTypes = VFXGraph.class, priority = 9)
public class FlowAlongBlock extends GridBlock {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        AttributeOption.define(context, VFXAttributes.VELOCITY);
        choice(context, GridChoices.FILTER, List.of(GridChoices.SMOOTH, GridChoices.SHARP));
        choice(context, GridChoices.BORDER, GridChoices.BORDERS);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("velocity", RenderTypeGraphTypes.VEC3).withoutConfigurator();
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx, GridCells grid) {
        var attribute = AttributeOption.of(getNodeModel());
        if (!blends(ctx, attribute)) return;
        ctx.line("vec3 at = vec3(cell) + 0.5, way = " + vfx.deltaTime() + " / PV_CELL;");
        var at = new ShaderExpr("at", GlslType.VEC3);
        if (ctx.isConnected("velocity")) {
            ctx.line("at -= " + vfx.toSimulation(ctx.input("velocity"), Meaning.DIRECTION, space()) + " * way;");
        } else {
            // by the velocity half of the way back
            var half = new ShaderExpr("at - " + vfx.readStart(VFXAttributes.VELOCITY) + " * way * 0.5", GlslType.VEC3);
            ctx.line("at -= " + grid.smooth(VFXAttributes.VELOCITY, half, border()) + " * way;");
        }
        boolean sharp = GridChoices.SHARP.equals(option(GridChoices.FILTER, String.class, GridChoices.SMOOTH));
        var value = sharp ? grid.sharp(attribute, at, border()) : grid.smooth(attribute, at, border());
        var before = vfx.read(attribute);
        ctx.line(vfx.write(attribute) + " = " + before + " + " + value + " - " + start(vfx, attribute) + ";");
    }
}
