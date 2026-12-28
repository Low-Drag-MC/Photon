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
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.shape.Placement;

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

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, PLACE, MeshSurfaceData.PLACES);
        Sampling.option(this, context);
        choice(context, Composition.OPTION, Composition.ALL);
        flag(context, COLOR, false);
        flag(context, LIE, false);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("mesh", VFXTypes.MESH).withDefaultValue(MeshValue.defaultValue());
        context.addInputPort("part", TypeHandles.INT).withDefaultValue(-1);
        number(context, "lift", 0f);
        Placement.ports(context);
        Sampling.ports(this, context, isTexel());
        Composition.ports(context, composition());
    }

    private boolean isTexel() {
        return MeshSurfaceData.TEXEL.equals(option(PLACE, String.class, MeshSurfaceData.SURFACE));
    }

    private String composition() {
        return option(Composition.OPTION, String.class, Composition.OVERWRITE);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var mesh = new MeshSurfaceData(vfx.object("mesh"), space());
        vfx.use(mesh);
        var placement = Placement.read(ctx);
        var part = ctx.temp(GlslType.INT, ctx.input("part").code());
        var numbers = Sampling.numbers(this, ctx, vfx, isTexel() ? mesh.count(MeshSurfaceData.TEXEL, part.code()) : null);
        // a statement of its own: GlslType knows no structs
        ctx.line("{");
        ctx.line("PD_Surface place = " + mesh.pick(option(PLACE, String.class, MeshSurfaceData.SURFACE), numbers.code(), part.code()) + ";");
        if (vfx.stage() == VFXStage.INITIALIZE) {
            ctx.line("if (!place.there) {");
            vfx.kill();
            ctx.line("}");
        }
        ctx.line("if (place.there) {");
        var normal = ctx.temp(GlslType.VEC3, placement.outsideNormal("place.normal"));
        Composition.write(ctx, vfx, VFXAttributes.POSITION, composition(), "(" + vfx.toSimulation(new ShaderExpr(
                "(" + placement.outside("place.position") + " + " + normal + " * " + ctx.input("lift") + ")", GlslType.VEC3),
                Composition.meaning(Meaning.POSITION, composition()), space()) + ")");
        ctx.line(vfx.write(VFXAttributes.DIRECTION) + " = pv_direction(" + vfx.toSimulation(normal, Meaning.DIRECTION, space()) + ");");
        if (option(LIE, Boolean.class, false)) {
            ctx.line(vfx.write(VFXAttributes.ORIENTATION) + " = pv_look(" + vfx.toSimulation(normal, Meaning.DIRECTION, space()) + ", "
                    + vfx.toSimulation(new ShaderExpr(placement.outsideDirection("place.up"), GlslType.VEC3), Meaning.DIRECTION, space()) + ");");
            ctx.line("if (place.texel.x > 0.0) {");
            ctx.line(vfx.write(VFXAttributes.SIZE) + " = place.texel.x * " + placement.size() + ".y;");
            ctx.line(vfx.write(VFXAttributes.SCALE) + " = vec3(1.0, place.texel.y / place.texel.x, 1.0);");
            ctx.line("}");
        }
        if (option(COLOR, Boolean.class, false)) ctx.line(vfx.write(VFXAttributes.COLOR) + " = place.color;");
        ctx.line("}");
        ctx.line("}");
    }
}
