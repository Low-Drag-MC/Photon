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
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.mesh.PieceData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.shape.Placement;
import java.util.List;

/**
 * Makes each particle one part of a mesh, where that belongs, turned and as large as it is there: all of them are the
 * whole mesh. {@code direction} leads away from the middle of it. Who has no part left is not born.
 */
@UseWithContext(InitializeContext.class)
@NodeAttribute(name = "vfx_position_piece", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 8)
public class PositionPieceBlock extends VFXBlock {
    public static final String WHICH = "which";
    /** One after the other. */
    public static final String IN_TURN = "In Turn";
    public static final String RANDOM = "Random";
    public static final String INPUT = "Input";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, WHICH, List.of(IN_TURN, RANDOM, INPUT));
        choice(context, Composition.OPTION, List.of(Composition.OVERWRITE, Composition.ADD));
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("mesh", VFXTypes.MESH).withDefaultValue(MeshValue.defaultValue());
        if (INPUT.equals(which())) context.addInputPort("part", TypeHandles.INT).withDefaultValue(0);
        Placement.ports(context);
    }

    /** Whether the first particle is the first piece, and so on. */
    public boolean isInTurn() {
        return which().equals(IN_TURN);
    }

    private String which() {
        return option(WHICH, String.class, IN_TURN);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var mesh = vfx.object("mesh");
        var pieces = new PieceData(mesh);
        vfx.places(mesh);
        vfx.use(pieces);
        var placement = Placement.read(ctx);
        var piece = ctx.temp(GlslType.INT, switch (which()) {
            case INPUT -> ctx.input("part").code();
            case RANDOM -> "int(" + vfx.random(0) + " * float(" + pieces.count() + "))";
            default -> "int(" + vfx.number() + ")";
        }).code();
        ctx.line("if (" + piece + " < 0 || " + piece + " >= " + pieces.count() + ") {");
        vfx.kill();
        ctx.line("} else {");
        var middle = ctx.temp(GlslType.VEC3, pieces.of("Middle", piece));
        var composition = option(Composition.OPTION, String.class, Composition.OVERWRITE);
        Composition.write(ctx, vfx, VFXAttributes.POSITION, composition, "(" + vfx.toSimulation(new ShaderExpr(placement.outside(middle.code()), GlslType.VEC3),
                Composition.meaning(Meaning.POSITION, composition), space()) + ")");
        ctx.line(vfx.write(VFXAttributes.DIRECTION) + " = pv_direction(" + vfx.toSimulation(new ShaderExpr(
                placement.outsideDirection("(" + middle + " - pd_" + pieces.name() + "Center.xyz)"), GlslType.VEC3), Meaning.DIRECTION, space()) + ");");
        var turn = ctx.temp(GlslType.VEC4, pieces.of("Turn", piece));
        var axes = new ShaderExpr[3];
        for (int i = 0; i < 3; i++) {
            var axis = i == 0 ? "vec3(1.0, 0.0, 0.0)" : i == 1 ? "vec3(0.0, 1.0, 0.0)" : "vec3(0.0, 0.0, 1.0)";
            axes[i] = ctx.temp(GlslType.VEC3, vfx.toSimulation(new ShaderExpr(placement.outsideDirection("(pv_rotate(" + turn + ", " + axis + ") * "
                    + placement.size() + ")"), GlslType.VEC3), Meaning.DIRECTION, space()).code());
        }
        ctx.line(vfx.write(VFXAttributes.ORIENTATION) + " = pv_look(" + axes[2] + ", " + axes[1] + ");");
        var box = ctx.temp(GlslType.VEC3, pieces.of("Box", piece) + " * vec3(length(" + axes[0] + "), length(" + axes[1] + "), length(" + axes[2] + "))");
        var size = vfx.write(VFXAttributes.SIZE);
        ctx.line(size + " = max(" + box + ".x, max(" + box + ".y, " + box + ".z));");
        ctx.line(vfx.write(VFXAttributes.SCALE) + " = " + box + " / max(" + size + ", 1e-6);");
        ctx.line(vfx.write(VFXAttributes.MASS) + " = max(" + pieces.of("Weight", piece) + ", 1e-3);");
        ctx.line(vfx.write(VFXAttributes.MESH_INDEX) + " = " + piece + ";");
        ctx.line("}");
    }
}
