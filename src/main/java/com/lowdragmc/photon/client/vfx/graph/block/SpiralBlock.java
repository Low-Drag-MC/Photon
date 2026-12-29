package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/**
 * Winds the way a particle makes about the way it would have made. Its velocity stays that of the straight one, so
 * forces are none the wiser; {@code direction} is where it really goes.
 */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_spiral", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 4)
public class SpiralBlock extends VFXBlock {
    public static final String ABOUT = "about";
    public static final String FLIGHT = SpinBlock.FLIGHT;
    public static final String AXIS = SpinBlock.AXIS;
    public static final String ANY_START = "anyStart";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, ABOUT, List.of(FLIGHT, AXIS));
        flag(context, ANY_START, true);
        perOption(context);
        spaceOption(context);
    }

    private boolean isAxis() {
        return option(ABOUT, String.class, FLIGHT).equals(AXIS);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (isAxis()) vector(context, "axis", 0, 1, 0);
        number(context, "radius", 0.3f);
        number(context, "turns", 1.5f);
        number(context, "start", 0f);
        number(context, "growsIn", 0.4f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        // which way off it is, and how far
        var kept = VFXAttribute.of("spiral" + vfx.salt(0), GlslType.VEC4, "vec4(0.0)");
        var before = ctx.temp(GlslType.VEC4, vfx.read(kept).code());
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        var axis = ctx.temp(GlslType.VEC3, "pv_direction(" + (isAxis() ? vfx.toSimulation(ctx.input("axis"), Meaning.DIRECTION, space()) : velocity) + ")");
        var off = ctx.temp(GlslType.VEC3, before + ".xyz - " + axis + " * dot(" + before + ".xyz, " + axis + ")");
        ctx.line(off + " = dot(" + off + ", " + off + ") > 1e-6 ? normalize(" + off + ") : pv_perpendicular(" + axis + ");");
        var start = ctx.input("start") + (option(ANY_START, Boolean.class, true) ? " + 360.0 * " + vfx.random(0) : "");
        ctx.line(off + " = pv_rotate(pv_axisAngle(" + axis + ", (" + vfx.isNewborn() + " ? " + start + " : 0.0) + 360.0 * " + ctx.input("turns") + " * " + vfx.deltaTime() + "), " + off + ");");
        var grows = ctx.temp(GlslType.FLOAT, ctx.input("growsIn").code());
        var far = ctx.temp(GlslType.FLOAT, ctx.input("radius") + scale(vfx) + " * (" + grows + " > 0.0 ? smoothstep(0.0, " + grows + ", " + vfx.read(VFXAttributes.AGE) + " + "
                + vfx.deltaTime() + ") : 1.0)");
        var moved = ctx.temp(GlslType.VEC3, off + " * " + far + " - " + before + ".xyz * " + before + ".w");
        vfx.read(VFXAttributes.POSITION);
        ctx.line(vfx.write(VFXAttributes.POSITION) + " += " + moved + ";");
        ctx.line(vfx.write(VFXAttributes.DIRECTION) + " = pv_direction(" + velocity + " + " + moved + " / max(" + vfx.deltaTime() + ", 1e-5));");
        ctx.line(vfx.write(kept) + " = vec4(" + off + ", " + far + ");");
    }
}
