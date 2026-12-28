package com.lowdragmc.photon.client.vfx.graph.block;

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
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.shape.Placement;

/**
 * Places particles on a mesh, and leaves its normal there in {@code direction}. While updating it carries them along with
 * one that moves.
 */
@UseWithContext({InitializeContext.class, UpdateContext.class})
@NodeAttribute(name = "vfx_position_mesh", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 9)
public class PositionMeshBlock extends VFXBlock {
    public static final String PLACE = "place";
    /** Whether they also take the colour the mesh has there. */
    public static final String COLOR = "takeColor";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, PLACE, MeshSurfaceData.PLACES);
        Sampling.option(this, context);
        choice(context, Composition.OPTION, Composition.ALL);
        flag(context, COLOR, false);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("mesh", VFXTypes.MESH).withDefaultValue(MeshValue.defaultValue());
        context.addInputPort("part", TypeHandles.INT).withDefaultValue(-1);
        number(context, "lift", 0f);
        Placement.ports(context);
        Sampling.ports(this, context);
        Composition.ports(context, composition());
    }

    private String composition() {
        return option(Composition.OPTION, String.class, Composition.OVERWRITE);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var mesh = new MeshSurfaceData(vfx.object("mesh"));
        vfx.use(mesh);
        var placement = Placement.read(ctx);
        var numbers = Sampling.numbers(this, ctx, vfx);
        // a statement of its own: GlslType knows no structs
        ctx.line("{");
        ctx.line("PD_Surface place = " + mesh.pick(option(PLACE, String.class, MeshSurfaceData.SURFACE), numbers.code(),
                ctx.input("part").code()) + ";");
        var normal = ctx.temp(GlslType.VEC3, placement.outsideNormal("place.normal"));
        Composition.write(ctx, vfx, VFXAttributes.POSITION, composition(), "(" + vfx.toSimulation(new ShaderExpr(
                "(" + placement.outside("place.position") + " + " + normal + " * " + ctx.input("lift") + ")", GlslType.VEC3),
                Meaning.POSITION, space()) + ")");
        ctx.line(vfx.write(VFXAttributes.DIRECTION) + " = pv_direction(" + vfx.toSimulation(normal, Meaning.DIRECTION, space()) + ");");
        if (option(COLOR, Boolean.class, false)) ctx.line(vfx.write(VFXAttributes.COLOR) + " = place.color;");
        ctx.line("}");
    }
}
