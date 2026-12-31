package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.BodyData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.RigidBodyOptions;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.jetbrains.annotations.Nullable;

/** Whatever comes first on the way: blocks, fluids, entities, the colliders of the effect or rigid bodies. */
@NodeAttribute(name = "vfx_raycast_world", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 7)
public class RaycastWorldNode extends RaycastNode {
    public static final String BLOCKS = "blocks";
    public static final String FLUIDS = "fluids";
    public static final String ENTITIES = "entities";
    public static final String COLLIDERS = "colliders";
    public static final String RIGID_BODIES = "rigidBodies";
    /** In the order {@code kind} counts them from 1 on, with what is hit unless told otherwise. */
    private static final Map<String, Boolean> KINDS = new LinkedHashMap<>();

    static {
        KINDS.put(BLOCKS, true);
        KINDS.put(FLUIDS, false);
        KINDS.put(ENTITIES, true);
        KINDS.put(COLLIDERS, false);
        KINDS.put(RIGID_BODIES, false);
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
        which(context, this::hits, this::choice);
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
        first(ctx, vfx, "hit", this::hits, getNodeModel(), from, to, radius, kind);
    }

    public static Set<String> kinds() {
        return KINDS.keySet();
    }

    /** Which entities, and how far around the effect it looks for what is not everywhere. */
    public static void which(IOptionDefinitionContext context, Predicate<String> hits, EntityOptions.Choice choice) {
        if (hits.test(ENTITIES)) EntityOptions.define(context, choice);
        else if (hits.test(RIGID_BODIES)) RigidBodyOptions.define(context);
    }

    /** @param node has the options which entities; {@code kind} is told what it was when it is asked for */
    public static void first(ShaderCompileContext ctx, VFXScope vfx, String hit, Predicate<String> hits, AbstractNodeModel node, ShaderExpr from, ShaderExpr to,
                             ShaderExpr radius, @Nullable ShaderExpr kind) {
        vfx.include("photon:vfx/sweep.glsl");
        boolean blocks = hits.test(BLOCKS), fluids = hits.test(FLUIDS);
        if (blocks || fluids) {
            var with = !fluids ? CollideBlocksBlock.BLOCKS : blocks ? CollideBlocksBlock.BOTH : CollideBlocksBlock.FLUIDS;
            if (kind == null) blocks(ctx, vfx, hit, from, to, radius, with);
            else blocks(ctx, vfx, hit, from, to, radius, with, kind.code());
        } else {
            ctx.line(hit + " = PD_MISS;");
        }
        if (hits.test(ENTITIES)) nearer(ctx, vfx, hit, kind, 3, EntityOptions.read(node), from, to, radius);
        if (hits.test(COLLIDERS)) nearer(ctx, vfx, hit, kind, 4, BodyData.COLLIDERS, from, to, radius);
        if (hits.test(RIGID_BODIES)) nearer(ctx, vfx, hit, kind, 5, RigidBodyOptions.read(node), from, to, radius);
    }

    private static void nearer(ShaderCompileContext ctx, VFXScope vfx, String hit, @Nullable ShaderExpr kind, int number, BodyData bodies, ShaderExpr from, ShaderExpr to,
                               ShaderExpr radius) {
        ctx.line("{");
        ctx.line("PD_Hit next;");
        bodies(ctx, vfx, "next", bodies, from, to, radius);
        ctx.line("if (next.time <= 1.0 && next.time < " + hit + ".time) {");
        ctx.line(hit + " = next;");
        if (kind != null) ctx.line(kind + " = " + number + ";");
        ctx.line("}");
        ctx.line("}");
    }
}
