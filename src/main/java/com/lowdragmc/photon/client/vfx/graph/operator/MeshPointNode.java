package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.shape.Placement;

/** A place on a mesh for three numbers in 0..1: each particle's own when nothing is wired to them, so it stays its place. */
@NodeAttribute(name = "vfx_mesh_point", group = "vfx_operator/vfx_shapes", graphTypes = VFXGraph.class, priority = 8)
public class MeshPointNode extends VFXOperator {
    public static final String PLACE = "place";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, PLACE, MeshSurfaceData.PLACES);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("mesh", VFXTypes.MESH).withDefaultValue(MeshValue.defaultValue());
        context.addInputPort("numbers", RenderTypeGraphTypes.VEC3).withoutConfigurator();
        context.addInputPort("part", TypeHandles.INT).withDefaultValue(-1);
        Placement.ports(context);
        context.addOutputPort("position", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("normal", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("uv", RenderTypeGraphTypes.VEC2);
        context.addOutputPort("color", RenderTypeGraphTypes.VEC4);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var mesh = new MeshSurfaceData(vfx.object("mesh"));
        vfx.use(mesh);
        var placement = Placement.read(ctx);
        var numbers = ctx.isConnected("numbers") ? ctx.input("numbers").code()
                : "vec3(" + vfx.random(0) + ", " + vfx.random(1) + ", " + vfx.random(2) + ")";
        var position = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var normal = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var uv = ctx.temp(GlslType.VEC2, "vec2(0.0)");
        var color = ctx.temp(GlslType.VEC4, "vec4(0.0)");
        ctx.line("{");
        ctx.line("PD_Surface place = " + mesh.pick(option(PLACE, String.class, MeshSurfaceData.SURFACE), numbers, ctx.input("part").code()) + ";");
        ctx.line(position + " = " + placement.outside("place.position") + ";");
        ctx.line(normal + " = " + placement.outsideNormal("place.normal") + ";");
        ctx.line(uv + " = place.uv;");
        ctx.line(color + " = place.color;");
        ctx.line("}");
        ctx.output("position", position);
        ctx.output("normal", normal);
        ctx.output("uv", uv);
        ctx.output("color", color);
    }
}
