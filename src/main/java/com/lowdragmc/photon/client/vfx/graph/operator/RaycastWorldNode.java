package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.BodyData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import java.util.LinkedHashMap;
import java.util.Map;

/** Whatever comes first on the way: blocks, fluids, entities or the colliders of the effect. */
@NodeAttribute(name = "vfx_raycast_world", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 7)
public class RaycastWorldNode extends RaycastNode {
    public static final String BLOCKS = "blocks";
    public static final String FLUIDS = "fluids";
    public static final String ENTITIES = "entities";
    public static final String COLLIDERS = "colliders";
    /** In the order {@code kind} counts them from 1 on, with what is hit unless told otherwise. */
    private static final Map<String, Boolean> KINDS = new LinkedHashMap<>();

    static {
        KINDS.put(BLOCKS, true);
        KINDS.put(FLUIDS, false);
        KINDS.put(ENTITIES, true);
        KINDS.put(COLLIDERS, false);
    }

    private ShaderExpr kind;

    private boolean hits(String kind) {
        return option(kind, Boolean.class, KINDS.get(kind));
    }

    @Override
    protected boolean moving() {
        return true;
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        KINDS.forEach((kind, initial) -> context.addOption(kind, TypeHandles.BOOL).withDefaultValue(initial).build());
        if (hits(ENTITIES)) EntityOptions.define(context, this::choice);
        super.onDefineOptions(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        super.onDefinePorts(context);
        context.addOutputPort("kind", TypeHandles.INT);
        if (hits(ENTITIES)) context.addOutputPort("onEntity", TypeHandles.BOOL);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        kind = ctx.temp(GlslType.INT, "0");
        super.emit(ctx, vfx);
        ctx.output("kind", kind);
        if (hits(ENTITIES)) ctx.output("onEntity", new ShaderExpr("(" + kind + " == 3)", GlslType.BOOL));
    }

    @Override
    protected void cast(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr from, ShaderExpr to, ShaderExpr radius) {
        boolean blocks = hits(BLOCKS), fluids = hits(FLUIDS);
        if (blocks || fluids) {
            blocks(ctx, vfx, "hit", from, to, radius, !fluids ? CollideBlocksBlock.BLOCKS : blocks ? CollideBlocksBlock.BOTH : CollideBlocksBlock.FLUIDS, kind.code());
        } else {
            ctx.line("hit = PD_MISS;");
        }
        if (hits(ENTITIES)) nearer(ctx, vfx, 3, EntityOptions.read(getNodeModel()), from, to, radius);
        if (hits(COLLIDERS)) nearer(ctx, vfx, 4, BodyData.COLLIDERS, from, to, radius);
    }

    private void nearer(ShaderCompileContext ctx, VFXScope vfx, int number, BodyData bodies, ShaderExpr from, ShaderExpr to, ShaderExpr radius) {
        ctx.line("{");
        ctx.line("PD_Hit next;");
        bodies(ctx, vfx, "next", bodies, from, to, radius);
        ctx.line("if (next.time <= 1.0 && next.time < hit.time) {");
        ctx.line("hit = next;");
        ctx.line(kind + " = " + number + ";");
        ctx.line("}");
        ctx.line("}");
    }
}
