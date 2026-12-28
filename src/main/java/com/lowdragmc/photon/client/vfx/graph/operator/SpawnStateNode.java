package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Where the spawner is: which of its loops, and how far into it. Only for what a Spawn context or its blocks take. */
@NodeAttribute(name = "vfx_spawn_state", group = "vfx_operator/vfx_system", graphTypes = VFXGraph.class, priority = 8)
public class SpawnStateNode extends VFXOperator {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addOutputPort("share", TypeHandles.FLOAT);
        context.addOutputPort("time", TypeHandles.FLOAT);
        context.addOutputPort("loop", TypeHandles.INT);
        context.addOutputPort("active", TypeHandles.BOOL);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        if (vfx.stage() != VFXStage.SPAWN) {
            ctx.error(Component.translatable("vfx.error.spawn_only"));
            for (var port : List.of("share", "time")) ctx.output(port, ctx.unavailable(GlslType.FLOAT));
            ctx.output("loop", ctx.unavailable(GlslType.INT));
            ctx.output("active", ctx.unavailable(GlslType.BOOL));
            return;
        }
        ctx.output("share", new ShaderExpr("(pv_duration > 0.0 ? clamp(pv_loopTime() / pv_duration, 0.0, 1.0) : 0.0)", GlslType.FLOAT));
        ctx.output("time", new ShaderExpr("max(pv_loopTime(), 0.0)", GlslType.FLOAT));
        ctx.output("loop", new ShaderExpr("pv_loop()", GlslType.INT));
        ctx.output("active", new ShaderExpr("(pv_active() > 0.0)", GlslType.BOOL));
    }
}
