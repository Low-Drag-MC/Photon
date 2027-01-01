package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.StripPlace;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** Keeps some points of a strip, or all particles, from going anywhere: they stay as the object sees them, or go where they are told. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_pin", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 4)
public class PinBlock extends VFXBlock {
    public static final String WHICH = "which";
    public static final String LAST = "Last";
    public static final String ALL = "All";
    public static final String TO = "to";
    public static final String BEGINNING = "Where They Began";
    public static final String PLACE = "A Place";

    private static final VFXAttribute BEGAN = VFXAttribute.of("pinnedAt", GlslType.VEC3, "vec3(0.0)");

    private boolean atBeginning() {
        return option(TO, String.class, BEGINNING).equals(BEGINNING);
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, WHICH, List.of(RopeBlock.FIRST, RopeBlock.FIRST_TWO, LAST, RopeBlock.BOTH_ENDS, ALL));
        choice(context, TO, List.of(BEGINNING, PLACE));
        if (!atBeginning()) spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (!atBeginning()) vector(context, "place", 0, 0, 0);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var which = option(WHICH, String.class, RopeBlock.FIRST);
        var strip = which.equals(ALL) ? null : StripPlace.of(ctx, vfx);
        var held = strip == null ? "true" : switch (which) {
            case RopeBlock.FIRST_TWO -> strip.place() + " < 2";
            case LAST -> strip.place() + " == " + strip.count() + " - 1";
            case RopeBlock.BOTH_ENDS -> strip.place() + " == 0 || " + strip.place() + " == " + strip.count() + " - 1";
            default -> strip.place() + " == 0";
        };
        ShaderExpr place;
        if (atBeginning()) {
            // kept as the object sees it, so that it comes along; seen from where that was at the moment of birth
            var position = vfx.read(VFXAttributes.POSITION);
            var born = "float share = " + vfx.deltaTime() + " / max(pv_stepTime, 1e-6);\n"
                    + "mat4 born = pv_previousLocalToWorld * share + pv_localToWorld * (1.0 - share);";
            ctx.line("if (" + vfx.isNewborn() + ") {" + (vfx.space() == VFXSpace.WORLD ? born : ""));
            ctx.line(vfx.write(BEGAN) + " = " + (vfx.space() == VFXSpace.LOCAL ? position.code()
                    : "((abs(determinant(born)) > 1e-30 ? inverse(born) : pv_worldToLocal) * vec4(" + position + ", 1.0)).xyz") + ";");
            ctx.line("}");
            place = vfx.objectToSimulation(vfx.read(BEGAN), Meaning.POSITION);
        } else {
            place = vfx.toSimulation(ctx.input("place"), Meaning.POSITION, space());
        }
        ctx.line("if (" + held + ") {");
        ctx.line(vfx.write(VFXAttributes.POSITION) + " = " + place + ";");
        if (vfx.isWritten(VFXAttributes.VELOCITY)) ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = vec3(0.0);");
        ctx.line("}");
    }
}
