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
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.shape.Placement;

@NodeAttribute(name = "vfx_mesh_point", group = "vfx_operator/vfx_shapes", graphTypes = VFXGraph.class, priority = 8)
public class MeshPointNode extends VFXOperator {
    public static final String PLACE = "place";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, PLACE, MeshSurfaceData.PLACES);
        if (isTexel()) context.addOption(MeshSurfaceData.ACROSS, TypeHandles.INT).withDefaultValue(1).build();
        perOption(context);
        spaceOption(context, SPACE);
    }

    private boolean isTexel() {
        return MeshSurfaceData.TEXEL.equals(option(PLACE, String.class, MeshSurfaceData.SURFACE));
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
        context.addOutputPort("rotation", RenderTypeGraphTypes.VEC4);
        context.addOutputPort("texelSize", RenderTypeGraphTypes.VEC2);
        context.addOutputPort("found", TypeHandles.BOOL);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var mesh = new MeshSurfaceData(vfx.object("mesh"), space(SPACE),
                isTexel() ? option(MeshSurfaceData.ACROSS, Integer.class, 1) : 1);
        vfx.use(mesh);
        var placement = Placement.read(ctx);
        var place = option(PLACE, String.class, MeshSurfaceData.SURFACE);
        var part = ctx.temp(GlslType.INT, ctx.input("part").code());
        var numbers = ctx.isConnected("numbers") ? ctx.input("numbers").code()
                : MeshSurfaceData.TEXEL.equals(place) ? Sampling.inTurn(ctx, vfx, mesh.count(place, part.code())).code()
                : "vec3(" + vfx.random(0) + ", " + vfx.random(1) + ", " + vfx.random(2) + ")";
        var position = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var normal = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var uv = ctx.temp(GlslType.VEC2, "vec2(0.0)");
        var color = ctx.temp(GlslType.VEC4, "vec4(0.0)");
        var rotation = ctx.temp(GlslType.VEC4, "vec4(0.0, 0.0, 0.0, 1.0)");
        var texel = ctx.temp(GlslType.VEC2, "vec2(0.0)");
        var found = ctx.temp(GlslType.BOOL, "false");
        ctx.line("{");
        ctx.line("PD_Surface place = " + mesh.pick(place, numbers, part.code()) + ";");
        ctx.line(position + " = " + placement.outside("place.position") + " + " + mesh.from() + ";");
        ctx.line(normal + " = " + placement.outsideNormal("place.normal") + ";");
        ctx.line(uv + " = place.uv;");
        ctx.line(color + " = place.color;");
        ctx.line(rotation + " = pv_look(" + normal + ", " + placement.outsideDirection("place.up") + ");");
        ctx.line(texel + " = place.texel * " + placement.size() + ".y;");
        ctx.line(found + " = place.there;");
        ctx.line("}");
        ctx.output("position", position);
        ctx.output("normal", normal);
        ctx.output("uv", uv);
        ctx.output("color", color);
        ctx.output("rotation", rotation);
        ctx.output("texelSize", texel);
        ctx.output("found", found);
    }
}
