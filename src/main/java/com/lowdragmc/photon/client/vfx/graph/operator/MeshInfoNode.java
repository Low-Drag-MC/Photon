package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.mesh.PieceData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import java.util.List;

@NodeAttribute(name = "vfx_mesh_info", group = "vfx_operator/vfx_shapes", graphTypes = VFXGraph.class, priority = 6)
public class MeshInfoNode extends VFXOperator {
    /** How many a mesh falls into: as many as "Position (Piece)" has room for. */
    public static final String PIECES = "pieces";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(MeshSurfaceData.ACROSS, TypeHandles.INT).withDefaultValue(1).build();
        spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("mesh", VFXTypes.MESH).withDefaultValue(MeshValue.defaultValue());
        context.addInputPort("part", TypeHandles.INT).withDefaultValue(-1);
        for (var output : List.of("texels", "faces", "vertices", PIECES)) context.addOutputPort(output, TypeHandles.INT);
        context.addOutputPort("area", TypeHandles.FLOAT);
        context.addOutputPort("center", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("size", RenderTypeGraphTypes.VEC3);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        // finding them takes a while
        if (ctx.node().getOutputsById().get(PIECES).isConnected()) {
            var pieces = new PieceData(vfx.object("mesh"));
            vfx.use(pieces);
            ctx.output(PIECES, new ShaderExpr(pieces.count(), GlslType.INT));
        }
        var mesh = new MeshSurfaceData(vfx.object("mesh"), space(SPACE), option(MeshSurfaceData.ACROSS, Integer.class, 1));
        vfx.use(mesh);
        var part = ctx.temp(GlslType.INT, ctx.input("part").code());
        ctx.output("texels", new ShaderExpr(mesh.count(MeshSurfaceData.TEXEL, part.code()), GlslType.INT));
        ctx.output("faces", new ShaderExpr(mesh.count(MeshSurfaceData.SURFACE, part.code()), GlslType.INT));
        ctx.output("vertices", new ShaderExpr(mesh.count(MeshSurfaceData.VERTEX, part.code()), GlslType.INT));
        ctx.output("area", new ShaderExpr(mesh.area(), GlslType.FLOAT));
        ctx.output("center", new ShaderExpr("((" + mesh.corner(false) + " + " + mesh.corner(true) + ") * 0.5 + " + mesh.from() + ")", GlslType.VEC3));
        ctx.output("size", new ShaderExpr("(" + mesh.corner(true) + " - " + mesh.corner(false) + ")", GlslType.VEC3));
    }
}
