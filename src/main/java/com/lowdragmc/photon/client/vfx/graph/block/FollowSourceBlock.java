package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Takes particles along with the one whose trigger brought them, wherever that goes. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_follow_source", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 9)
public class FollowSourceBlock extends VFXBlock implements SystemReference {
    public static final String TURNS = "turnsAlong";
    public static final String GONE = "gone";
    public static final String LET_GO = "Let Go", ENDS = "Ends", STAYS = "Stays";
    private static final VFXAttribute TURN = VFXAttributes.internal("sourceTurn", GlslType.VEC4, "vec4(0.0, 0.0, 0.0, 1.0)", Meaning.ROTATION);
    private static final VFXAttribute SPEED = VFXAttributes.internal("sourceSpeed", GlslType.VEC3, "vec3(0.0)", Meaning.DIRECTION);

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(SYSTEM, TypeHandles.STRING).withDefaultValue("").build();
        flag(context, TURNS, false);
        choice(context, GONE, List.of(LET_GO, ENDS, STAYS));
    }

    private String gone() {
        return option(GONE, String.class, LET_GO);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "share", 1f);
        if (gone().equals(LET_GO)) number(context, "inherit", 1f);
    }

    @Override
    public String system() {
        return option(SYSTEM, String.class, "").strip();
    }

    @Override
    public boolean mayEnd() {
        return gone().equals(ENDS);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var from = vfx.source(system());
        if (from == null) {
            ctx.error(Component.translatable("vfx.error.no_source_system"));
            return;
        }
        boolean lets = gone().equals(LET_GO);
        var slot = ctx.temp(GlslType.INT, from.source().code());
        var known = vfx.read(VFXAttributes.SOURCE);
        var before = vfx.read(VFXAttributes.SOURCE_PLACE);
        var position = vfx.read(VFXAttributes.POSITION);
        var share = ctx.temp(GlslType.FLOAT, ctx.input("share").code());
        ctx.line("if (" + slot + " >= 0) {");
        var now = ctx.temp(GlslType.VEC3, from.read(VFXAttributes.POSITION, slot).code());
        var offset = position + " - " + before;
        if (option(TURNS, Boolean.class, false)) {
            var turn = vfx.read(TURN);
            var turned = ctx.temp(GlslType.VEC4, from.read(VFXAttributes.ORIENTATION, slot).code());
            offset = "pv_rotate(pv_multiply(" + turned + ", pv_conjugate(" + vfx.isNewborn() + " ? " + turned + " : " + turn + ")), " + offset + ")";
            offset = ctx.temp(GlslType.VEC3, offset).code();
            ctx.line(vfx.write(TURN) + " = " + turned + ";");
        }
        var way = ctx.temp(GlslType.VEC3, "(" + now + " + " + offset + " - " + position + ") * " + share);
        ctx.line(vfx.write(VFXAttributes.POSITION) + " += " + way + ";");
        ctx.line(vfx.write(VFXAttributes.SOURCE_PLACE) + " = " + now + ";");
        if (lets) {
            vfx.read(SPEED);
            ctx.line(vfx.write(SPEED) + " = " + way + " / max(" + vfx.deltaTime() + ", 1e-5);");
        }
        ctx.line("} else if (" + known + ".x >= 0.0) {");
        if (lets) ctx.line(vfx.write(VFXAttributes.VELOCITY) + " += " + vfx.read(SPEED) + " * " + ctx.input("inherit") + ";");
        if (gone().equals(ENDS)) vfx.kill();
        else ctx.line(vfx.write(VFXAttributes.SOURCE) + ".x = -1.0;");
        ctx.line("}");
    }
}
