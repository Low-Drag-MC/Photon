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
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import java.util.List;

/** Holds each piece on its spot of a mesh, whatever that does, and then lets it go. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_stay_on", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 8)
public class StayOnBlock extends VFXBlock {
    public static final String UNTIL = EnvelopeNode.UNTIL;
    public static final String CONDITION = "Condition";
    public static final String AGES_LATER = "agesLater";
    /** Faster than this in blocks a second a surface did not move there, it was put there. */
    private static final float JUMP = 80;

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, UNTIL, List.of(EnvelopeNode.MOMENT, CONDITION, EnvelopeNode.FOREVER));
        MeshSpot.options(this, context);
        flag(context, AGES_LATER, true);
        flag(context, PositionMeshBlock.COLOR, false);
        flag(context, PositionMeshBlock.LIE, true);
        spaceOption(context);
    }

    private String until() {
        return option(UNTIL, String.class, EnvelopeNode.MOMENT);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        MeshSpot.ports(this, context);
        switch (until()) {
            case EnvelopeNode.MOMENT -> number(context, "when", 1f);
            case CONDITION -> context.addInputPort("release", TypeHandles.BOOL).withDefaultValue(false);
            default -> { }
        }
        if (!until().equals(EnvelopeNode.FOREVER)) number(context, "inherit", 1f);
    }

    /** Nothing else that moves particles is to have a say while it holds them. */
    @Override
    public boolean isLast() {
        return true;
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.read(VFXAttributes.SINCE_RELEASE);
        var since = vfx.write(VFXAttributes.SINCE_RELEASE);
        onceForLiving(ctx, vfx, () -> {
            var newborn = vfx.isNewborn();
            ctx.line("if (" + newborn + " || " + since + " < 0.0) {");
            hold(ctx, vfx, since);
            ctx.line("} else {");
            ctx.line(since + " += " + vfx.deltaTime() + ";");
            ctx.line("}");
        });
    }

    private void hold(ShaderCompileContext ctx, VFXScope vfx, String since) {
        var newborn = vfx.isNewborn();
        var spot = MeshSpot.pick(this, ctx, vfx);
        ctx.line("if (" + newborn + " && !place.there) {");
        vfx.kill();
        ctx.line("}");
        var before = vfx.read(VFXAttributes.PREVIOUS_POSITION);
        var position = vfx.write(VFXAttributes.POSITION);
        ctx.line(position + " = place.there ? " + vfx.toSimulation(spot.position(), Meaning.POSITION, space()) + " : " + before + ";");
        // a surface is posed once a frame, a frame may have several steps: what it does in one of them says little
        var moved = ctx.temp(GlslType.VEC3, "(" + position + " - " + before + ") / max(" + vfx.deltaTime() + ", 1e-5)");
        var was = vfx.readStart(VFXAttributes.VELOCITY);
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = " + newborn + " ? vec3(0.0) : length(" + moved + ") * " + vfx.worldLength() + " > " + JUMP + " ? " + was
                + " : mix(" + was + ", " + moved + ", 1.0 - exp(-16.0 * " + vfx.deltaTime() + "));");
        ctx.line("if (place.there) {");
        spot.face(this, ctx, vfx);
        if (option(PositionMeshBlock.LIE, Boolean.class, true)) spot.lie(this, ctx, vfx);
        if (option(PositionMeshBlock.COLOR, Boolean.class, false)) ctx.line("if (" + newborn + ") " + vfx.write(VFXAttributes.COLOR) + " = place.color;");
        ctx.line("}");

        // before anything is asked for in braces of its own
        var inherit = until().equals(EnvelopeNode.FOREVER) ? null : ctx.temp(GlslType.FLOAT, ctx.input("inherit").code());
        switch (until()) {
            case EnvelopeNode.MOMENT -> {
                // asked once, now that it is where it belongs: later the answer may depend on where it went
                ctx.line("if (" + newborn + ") " + since + " = 0.0;");
                ctx.line(since + " += " + vfx.deltaTime() + ";");
                ctx.line("if (" + newborn + ") {");
                ctx.line(since + " -= max(" + ctx.input("when") + ", 0.0);");
                ctx.line("}");
            }
            case CONDITION -> {
                var release = ctx.temp(GlslType.BOOL, ctx.input("release").code());
                ctx.line(since + " = " + release + " ? 0.0 : -1.0;");
            }
            default -> ctx.line(since + " = -1.0;");
        }
        if (option(AGES_LATER, Boolean.class, true)) ctx.line(vfx.write(VFXAttributes.AGE) + " = max(" + since + ", 0.0);");
        if (inherit == null) return;
        ctx.line("if (" + since + " >= 0.0) {");
        var velocity = vfx.write(VFXAttributes.VELOCITY);
        ctx.line(velocity + " *= " + inherit + ";");
        ctx.line(position + " += " + velocity + " * " + since + ";");
        ctx.line("}");
    }
}
