package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Border;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.GridChoices;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import java.util.List;

/** Looks at one place in a grid: that of the particle unless told otherwise. */
public abstract class GridNode extends VFXOperator implements SystemReference {
    public static final String AT = "at";
    public static final String PLACE = "Place";
    public static final String CELL = "Cell";

    protected final VFXAttribute attribute() {
        return AttributeOption.of(getNodeModel());
    }

    protected final boolean byCell() {
        return CELL.equals(option(AT, String.class, PLACE));
    }

    protected final Border border() {
        return GridChoices.border(option(GridChoices.BORDER, String.class, GridChoices.EDGE));
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(SYSTEM, TypeHandles.STRING).withDefaultValue("").build();
        AttributeOption.define(context, VFXAttributes.VELOCITY);
        choice(context, AT, List.of(PLACE, CELL));
        choice(context, GridChoices.BORDER, GridChoices.BORDERS);
        spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, byCell() ? "cell" : "position");
        context.addInputPort("offset", RenderTypeGraphTypes.VEC3);
    }

    @Override
    public final String system() {
        return option(SYSTEM, String.class, "").strip();
    }

    /** That place, counted in cells from the corner. In the grid itself it is its own cell. */
    protected final ShaderExpr within(ShaderCompileContext ctx, VFXScope vfx, GridCells grid) {
        var port = byCell() ? "cell" : "position";
        String at;
        if (byCell() && ctx.isConnected(port)) at = "(floor(" + ctx.input(port) + " + 0.5) + 0.5)";
        else if (!ctx.isConnected(port) && grid.isOwn()) at = "(vec3(" + vfx.cell() + ") + 0.5)";
        else at = grid.within(vfx, ctx.isConnected(port) ? vfx.toSimulation(ctx.input(port), Meaning.POSITION, space(SPACE)) : vfx.read(VFXAttributes.POSITION)).code();
        return ctx.temp(GlslType.VEC3, at + " + " + ctx.input("offset"));
    }

    protected static ShaderExpr cell(ShaderExpr within) {
        return new ShaderExpr("ivec3(floor(" + within + "))", GlslType.IVEC3);
    }
}
