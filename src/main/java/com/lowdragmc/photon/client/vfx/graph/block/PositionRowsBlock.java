package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import org.joml.Vector3f;

/** One after the other in rows that fill a box: along x first, then y, then z. */
@UseWithContext(InitializeContext.class)
@NodeAttribute(name = "vfx_position_rows", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 3)
public class PositionRowsBlock extends VFXBlock {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, Composition.OPTION, Composition.ALL);
        perOption(context);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("rows", RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f(8, 8, 1));
        vector(context, "center", 0, 0, 0);
        vector(context, "extent", 2, 2, 2);
        number(context, "jitter", 0f);
        Composition.ports(context, option(Composition.OPTION, String.class, Composition.OVERWRITE));
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var composition = option(Composition.OPTION, String.class, Composition.OVERWRITE);
        var rows = ctx.temp(GlslType.IVEC3, "max(ivec3(" + ctx.input("rows") + " + 0.5), ivec3(1))");
        var number = ctx.temp(GlslType.INT, "int(uint(" + vfx.number() + ") % uint(" + rows + ".x * " + rows + ".y * " + rows + ".z))");
        var cell = ctx.temp(GlslType.VEC3, "vec3(" + number + " % " + rows + ".x, " + number + " / " + rows + ".x % " + rows + ".y, "
                + number + " / (" + rows + ".x * " + rows + ".y))");
        var loose = "(vec3(" + vfx.random(0) + ", " + vfx.random(1) + ", " + vfx.random(2) + ") - 0.5) * " + ctx.input("jitter");
        var place = new ShaderExpr("(" + ctx.input("center") + " + ((" + cell + " + 0.5 + " + loose + ") / vec3(" + rows + ") - 0.5) * "
                + ctx.input("extent") + ")", GlslType.VEC3);
        var meaning = Composition.meaning(VFXAttributes.POSITION.meaning(), composition);
        Composition.write(ctx, vfx, VFXAttributes.POSITION, composition, vfx.toSimulation(place, meaning, space()).code());
    }
}
