package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/**
 * Leaves the normal there in {@code direction}. While updating it carries particles along with a mesh that moves.
 * Without anything to be on, particles are not born, and stay where they are.
 */
@UseWithContext({InitializeContext.class, UpdateContext.class})
@NodeAttribute(name = "vfx_position_mesh", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 9)
public class PositionMeshBlock extends VFXBlock {
    public static final String PLACE = "place";
    public static final String COLOR = "takeColor";
    public static final String LIE = "lieOn";
    /** Not only in the middles of the texels: when there are several for each, they share it. */
    public static final String ANYWHERE = "anywhere";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        MeshSpot.options(this, context);
        choice(context, Composition.OPTION, Composition.ALL);
        flag(context, COLOR, false);
        flag(context, LIE, false);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        MeshSpot.ports(this, context);
        Composition.ports(context, composition());
    }

    private String composition() {
        return option(Composition.OPTION, String.class, Composition.OVERWRITE);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        // a statement of its own: GlslType knows no structs
        ctx.line("{");
        var spot = MeshSpot.pick(this, ctx, vfx);
        if (vfx.stage() == VFXStage.INITIALIZE) {
            ctx.line("if (!place.there) {");
            vfx.kill();
            ctx.line("}");
        }
        ctx.line("if (place.there) {");
        Composition.write(ctx, vfx, VFXAttributes.POSITION, composition(), "(" + vfx.toSimulation(spot.position(),
                Composition.meaning(Meaning.POSITION, composition()), space()) + ")");
        spot.face(this, ctx, vfx);
        if (option(LIE, Boolean.class, false)) spot.lie(this, ctx, vfx);
        if (option(COLOR, Boolean.class, false)) ctx.line(vfx.write(VFXAttributes.COLOR) + " = place.color;");
        ctx.line("}");
        ctx.line("}");
    }
}
