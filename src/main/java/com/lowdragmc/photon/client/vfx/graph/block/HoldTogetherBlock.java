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
import com.lowdragmc.photon.client.vfx.data.mesh.PieceData;
import com.lowdragmc.photon.client.vfx.data.mesh.SupportData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Keeps the pieces of a mesh where they were put until they are told to come loose, or nothing holds them up any more. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_hold_together", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 7)
public class HoldTogetherBlock extends VFXBlock {
    public static final String STANDS = "standsOn";
    public static final String BOTTOM = "Bottom";
    public static final String TOP = "Top";
    public static final String BOTH = "Both Ends";
    /** Every piece holds by itself. */
    public static final String NOTHING = "Nothing";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, STANDS, List.of(BOTTOM, TOP, BOTH, NOTHING));
        flag(context, StayOnBlock.AGES_LATER, true);
        spaceOption(context);
    }

    private String stands() {
        return option(STANDS, String.class, BOTTOM);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("loosen", TypeHandles.BOOL).withDefaultValue(false);
        vector(context, "velocity", 0, 0, 0);
    }

    /** Nothing else that moves particles is to have a say while it holds them. */
    @Override
    public boolean isLast() {
        return true;
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        if (!stands().equals(NOTHING) && vfx.pieces() == null) {
            ctx.error(Component.translatable("vfx.error.no_pieces"));
            return;
        }
        vfx.read(VFXAttributes.SINCE_RELEASE);
        var since = vfx.write(VFXAttributes.SINCE_RELEASE);
        onceForLiving(ctx, vfx, () -> {
            ctx.line("if (" + vfx.isNewborn() + " || " + since + " < 0.0) {");
            hold(ctx, vfx, since);
            ctx.line("} else {");
            ctx.line(since + " += " + vfx.deltaTime() + ";");
            ctx.line("}");
        });
        if (option(StayOnBlock.AGES_LATER, Boolean.class, true)) {
            ctx.line("if (p_alive) " + vfx.write(VFXAttributes.AGE) + " = max(" + since + ", 0.0);");
        }
    }

    private void hold(ShaderCompileContext ctx, VFXScope vfx, String since) {
        for (var kept : List.of(VFXAttributes.POSITION, VFXAttributes.ORIENTATION, VFXAttributes.ANGLE)) {
            if (vfx.isWritten(kept)) ctx.line(vfx.write(kept) + " = " + vfx.readStart(kept) + ";");
        }
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = vec3(0.0);");
        var loose = ctx.temp(GlslType.BOOL, ctx.input("loosen").code());
        if (!stands().equals(NOTHING)) {
            var pieces = new PieceData(vfx.pieces());
            var support = new SupportData(pieces);
            vfx.use(pieces);
            vfx.use(support);
            var ends = stands().equals(BOTTOM) ? "1u" : stands().equals(TOP) ? "2u" : "3u";
            ctx.line("if (!" + loose + ") " + loose + " = !" + support.holds(vfx.read(VFXAttributes.MESH_INDEX).code(), ends, vfx.isNewborn().code()) + ";");
        }
        ctx.line(since + " = " + loose + " ? 0.0 : -1.0;");
        ctx.line("if (" + loose + ") {");
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = " + vfx.toSimulation(ctx.input("velocity"), Meaning.DIRECTION, space()) + ";");
        ctx.line("}");
    }
}
