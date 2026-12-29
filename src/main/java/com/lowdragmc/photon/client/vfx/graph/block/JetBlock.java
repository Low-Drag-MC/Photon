package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.world.BlockData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** Air blown in one direction, as under a rotor: where it hits the ground it spreads along it. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_jet", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 3)
public class JetBlock extends AbstractForceBlock {
    public static final String HITS = "hits";
    public static final String BLOCKS = CollideBlocksBlock.BLOCKS;
    public static final String DISTANCE = "Distance";
    public static final String NOTHING = "Nothing";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, HITS, List.of(BLOCKS, DISTANCE, NOTHING));
        spaceOption(context);
    }

    private String hits() {
        return option(HITS, String.class, BLOCKS);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        vector(context, "center", 0, 0, 0);
        vector(context, "direction", 0, -1, 0);
        number(context, "radius", 1f);
        number(context, "speed", 8f);
        number(context, "reach", 12f);
        if (hits().equals(DISTANCE)) number(context, "distance", 3f);
        number(context, "drag", 8f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/flows.glsl");
        vfx.include("photon:vfx/turn.glsl");
        var turn = ctx.temp(GlslType.VEC4, "pv_between(vec3(0.0, 1.0, 0.0), pv_direction(" + ctx.input("direction") + "))");
        var center = ctx.temp(GlslType.VEC3, ctx.input("center").code());
        var reach = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("reach") + ", 0.0)");
        var wall = ctx.temp(GlslType.FLOAT, hits().equals(DISTANCE) ? ctx.input("distance").code() : "1e6");
        if (hits().equals(BLOCKS)) {
            vfx.use(BlockData.INSTANCE);
            var from = ctx.temp(GlslType.VEC3, world(vfx, center.code()).code());
            var to = ctx.temp(GlslType.VEC3, world(vfx, center + " + pv_rotate(" + turn + ", vec3(0.0, " + reach + ", 0.0))").code());
            ctx.line("{");
            ctx.line("PD_Hit hit = pd_sweepBlocks(" + from + ", " + to + ", 0.0, PD_BLOCKS);");
            ctx.line("if (hit.time <= 1.0) " + wall + " = hit.time * " + reach + ";");
            ctx.line("pd_blocksRequest();");
            ctx.line("}");
        }
        var at = "pv_rotate(pv_conjugate(" + turn + "), " + vfx.fromSimulation(vfx.read(VFXAttributes.POSITION), Meaning.POSITION, space()) + " - " + center + ")";
        var wind = ctx.temp(GlslType.VEC4, "pv_jet(" + at + ", " + ctx.input("radius") + ", " + ctx.input("speed") + ", " + wall + ", " + reach + ")");
        blow(ctx, vfx, vfx.toSimulation(new ShaderExpr("pv_rotate(" + turn + ", " + wind + ".xyz)", GlslType.VEC3), Meaning.DIRECTION, space()).code(), wind + ".w");
    }

    private ShaderExpr world(VFXScope vfx, String point) {
        return vfx.simulationToWorld(vfx.toSimulation(new ShaderExpr("(" + point + ")", GlslType.VEC3), Meaning.POSITION, space()), Meaning.POSITION);
    }
}
