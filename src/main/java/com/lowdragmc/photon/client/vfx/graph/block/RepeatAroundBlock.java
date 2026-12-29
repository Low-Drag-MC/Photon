package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import java.util.List;

/** Makes an ornament of any shape: one particle after the other goes into the next of several copies about an axis. */
@UseWithContext(InitializeContext.class)
@NodeAttribute(name = "vfx_repeat_around", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 3)
public class RepeatAroundBlock extends VFXBlock {
    public static final String MIRROR = "mirror";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        flag(context, MIRROR, false);
        perOption(context);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("copies", TypeHandles.INT).withDefaultValue(6);
        vector(context, "center", 0, 0, 0);
        vector(context, "axis", 0, 1, 0);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var copies = ctx.temp(GlslType.INT, "max(" + ctx.input("copies") + ", 1)");
        var axis = ctx.temp(GlslType.VEC3, "pv_direction(" + vfx.toSimulation(ctx.input("axis"), Meaning.DIRECTION, space()) + ")");
        var center = ctx.temp(GlslType.VEC3, vfx.toSimulation(ctx.input("center"), Meaning.POSITION, space()).code());
        boolean mirror = option(MIRROR, Boolean.class, false);
        var number = ctx.temp(GlslType.INT, "int(uint(" + vfx.number() + ") % uint(" + copies + (mirror ? " * 2" : "") + "))");
        var turn = ctx.temp(GlslType.VEC4, "pv_axisAngle(" + axis + ", 360.0 * float(" + number + " % " + copies + ") / float(" + copies + "))");
        // every other half is seen in a mirror that stands on the axis
        var side = ctx.temp(GlslType.VEC3, mirror ? "(" + number + " >= " + copies + " ? pv_perpendicular(" + axis + ") : vec3(0.0))" : "vec3(0.0)");
        for (var attribute : List.of(VFXAttributes.POSITION, VFXAttributes.VELOCITY, VFXAttributes.DIRECTION)) {
            if (!vfx.isWritten(attribute)) continue;
            var from = attribute == VFXAttributes.POSITION ? " - " + center : "";
            var value = ctx.temp(GlslType.VEC3, vfx.read(attribute) + from);
            ctx.line(value + " -= 2.0 * " + side + " * dot(" + value + ", " + side + ");");
            ctx.line(vfx.write(attribute) + " = pv_rotate(" + turn + ", " + value + ")" + (from.isEmpty() ? "" : " + " + center) + ";");
        }
        if (vfx.isWritten(VFXAttributes.ORIENTATION)) {
            var before = vfx.read(VFXAttributes.ORIENTATION);
            ctx.line(vfx.write(VFXAttributes.ORIENTATION) + " = pv_multiply(" + turn + ", " + before + ");");
        }
    }
}
