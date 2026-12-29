package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.StripPlace;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/**
 * Throws the points of a strip off their way, all of it in one go like a flash of lightning. Between the updates of a
 * strip that nothing lays out anew it takes back what it did last, so that it does not wander off.
 */
@UseWithContext({InitializeContext.class, UpdateContext.class, OutputContext.class})
@NodeAttribute(name = "vfx_jagged", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 6)
public class JaggedBlock extends VFXBlock {
    public static final String CHANGES = "changes";
    public static final String AT_A_RATE = "At a Rate";
    public static final String SMOOTHLY = "Smoothly";
    public static final String NEVER = "Never";
    public static final String HOLD = RopeBlock.HOLD;
    public static final String ROUNDED = "rounded";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, CHANGES, List.of(AT_A_RATE, SMOOTHLY, NEVER));
        choice(context, HOLD, List.of(RopeBlock.BOTH_ENDS, RopeBlock.FIRST, RopeBlock.NOTHING));
        flag(context, ROUNDED, false);
        choice(context, Sideways.OPTION, Sideways.ALL);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "amplitude", 0.4f);
        number(context, "bends", 3f);
        context.addInputPort("octaves", TypeHandles.INT).withDefaultValue(4);
        number(context, "roughness", 0.5f);
        if (!changes().equals(NEVER)) number(context, "rate", 12f);
        if (!hold().equals(RopeBlock.NOTHING)) number(context, "within", 0.2f);
        if (Sideways.isFlat(this)) vector(context, Sideways.NORMAL, 0, 1, 0);
        number(context, "shift", 0f);
        context.addInputPort("seed", TypeHandles.INT).withDefaultValue(0);
    }

    private String changes() {
        return option(CHANGES, String.class, AT_A_RATE);
    }

    private String hold() {
        return option(HOLD, String.class, RopeBlock.BOTH_ENDS);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/strips.glsl");
        var strip = StripPlace.of(ctx, vfx);
        var along = ctx.temp(GlslType.FLOAT, strip.along().code());
        if (vfx.isWritten(VFXAttributes.STRIP_SHARE)) {
            var share = vfx.read(VFXAttributes.STRIP_SHARE);
            ctx.line("if (" + share + " >= 0.0) " + along + " = " + share + ";");
        }
        var seed = ctx.temp(GlslType.INT, ctx.input("seed").code());
        // those that share a seed are the same in every emitter
        var key = ctx.temp(GlslType.INT, "int(" + seed + " == 0 ? " + vfx.stripKey() + " ^ " + vfx.salt(0) + " : pv_hash(uint(" + strip.strip()
                + ") ^ pv_hash(uint(pv_systemSeed) + uint(" + seed + ") * 0x9E3779B9u)))");
        var at = ctx.temp(GlslType.FLOAT, along + " * " + ctx.input("bends") + " - " + ctx.input("shift"));
        var off = ctx.temp(GlslType.VEC3, switch (changes()) {
            case NEVER -> jag(ctx, key, "0u", at);
            case SMOOTHLY -> {
                var now = ctx.temp(GlslType.FLOAT, vfx.system(SystemValue.TIME) + " * " + ctx.input("rate") + " + pv_randomOf(uint(" + key + "), 0x71C4u)");
                var tick = "uint(int(floor(" + now + ")))";
                yield "mix(" + jag(ctx, key, tick, at) + ", " + jag(ctx, key, tick + " + 1u", at) + ", smoothstep(0.0, 1.0, fract(" + now + ")))";
            }
            // at the same moments as all else that changes with the strip at this rate
            default -> jag(ctx, key, "pv_ticks(" + seed + " == 0 ? " + vfx.stripKey() + " : uint(" + key + "), " + ctx.input("rate") + ")", at);
        });
        if (Sideways.isFlat(this)) {
            var normal = Sideways.normal(this, ctx, vfx);
            ctx.line(off + " = pv_direction(cross(" + normal + ", " + (vfx.isWritten(VFXAttributes.DIRECTION) ? vfx.read(VFXAttributes.DIRECTION).code()
                    : "pv_perpendicular(pv_direction(" + normal + "))") + ")) * " + off + ".x;");
        } else if (vfx.isWritten(VFXAttributes.DIRECTION)) {
            var way = vfx.read(VFXAttributes.DIRECTION);
            ctx.line(off + " -= " + way + " * dot(" + off + ", " + way + ") / max(dot(" + way + ", " + way + "), 1e-6);");
        }
        ctx.line(off + " *= " + ctx.input("amplitude") + scale(vfx) + ";");
        if (!hold().equals(RopeBlock.NOTHING)) {
            var end = hold().equals(RopeBlock.FIRST) ? along.code() : "min(" + along + ", 1.0 - " + along + ")";
            ctx.line(off + " *= smoothstep(0.0, max(" + ctx.input("within") + ", 1e-4), " + end + ");");
        }
        ctx.line(vfx.write(VFXAttributes.POSITION) + " = " + vfx.read(VFXAttributes.POSITION) + " + " + off + ";");
        if (vfx.stage() == VFXStage.UPDATE && !vfx.isPlaced(true)) takeBack(ctx, vfx, off);
    }

    private String jag(ShaderCompileContext ctx, ShaderExpr key, String tick, ShaderExpr at) {
        return "pv_jag(uvec2(uint(" + key + "), " + tick + "), " + at + ", " + ctx.input("octaves") + ", " + ctx.input("roughness") + ", " + option(ROUNDED, Boolean.class, false) + ")";
    }

    private void takeBack(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr off) {
        boolean placed = vfx.isPlaced(false);
        if (placed && vfx.iterations() == 1) return;
        var last = new VFXAttribute("jag" + vfx.salt(1), GlslType.VEC3, "vec3(0.0)", Meaning.DIRECTION, null);
        var before = vfx.read(last);
        ctx.line(vfx.write(VFXAttributes.POSITION) + " -= " + (placed ? vfx.iteration() + " == 0 ? vec3(0.0) : " + before : before.code()) + ";");
        ctx.line(vfx.write(last) + " = " + off + ";");
    }
}
