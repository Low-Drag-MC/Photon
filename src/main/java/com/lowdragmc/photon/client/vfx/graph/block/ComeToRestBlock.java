package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** Has particles that lie on something and hardly move any more stay exactly where they are, until they are pushed or lose their hold. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_come_to_rest", group = "vfx_block/vfx_collision", graphTypes = VFXGraph.class, priority = 3)
public class ComeToRestBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "speed", 0.15f);
        number(context, "after", 0.4f);
        number(context, "wake", 1.5f);
    }

    /** How far everything else has moved it is only known after that. */
    @Override
    public boolean isLast() {
        return true;
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        onceForLiving(ctx, vfx, () -> {
            vfx.read(VFXAttributes.RESTING_FOR);
            var resting = vfx.write(VFXAttributes.RESTING_FOR);
            var before = vfx.readStart(VFXAttributes.POSITION);
            var after = ctx.temp(GlslType.FLOAT, ctx.input("after").code());
            var speed = ctx.temp(GlslType.FLOAT, "distance(" + vfx.read(VFXAttributes.POSITION) + ", " + before + ") * " + vfx.worldLength()
                    + " / max(" + vfx.deltaTime() + ", 1e-5)");
            ctx.line(resting + " = !" + vfx.isNewborn() + " && " + vfx.read(VFXAttributes.COLLIDED) + " && " + speed + " < (" + resting + " >= " + after + " ? "
                    + ctx.input("wake") + " : " + ctx.input("speed") + ") ? " + resting + " + " + vfx.deltaTime() + " : 0.0;");
            ctx.line("if (" + resting + " >= " + after + " && " + resting + " > 0.0) {");
            ctx.line(vfx.write(VFXAttributes.POSITION) + " = " + before + ";");
            ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = vec3(0.0);");
            for (var kept : List.of(VFXAttributes.ORIENTATION, VFXAttributes.ANGLE)) {
                if (vfx.isWritten(kept)) ctx.line(vfx.write(kept) + " = " + vfx.readStart(kept) + ";");
            }
            for (var turn : List.of(VFXAttributes.SPIN, VFXAttributes.ANGULAR_VELOCITY)) {
                if (vfx.isWritten(turn)) ctx.line(vfx.write(turn) + " = vec3(0.0);");
            }
            ctx.line("}");
        });
    }
}
