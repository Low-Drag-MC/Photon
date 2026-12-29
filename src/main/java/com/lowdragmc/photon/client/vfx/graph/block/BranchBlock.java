package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.OtherParticles;
import com.lowdragmc.photon.client.vfx.compiler.OwnParticles;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.StripPlace;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;
import java.util.function.IntFunction;
import net.minecraft.network.chat.Component;

/**
 * Lays a strip so that it leaves another one: a random point of a strip in another emitter, which it stays with from
 * then on, or whatever set it off. It has no more of its length than what it leaves has come past that point.
 */
@UseWithContext({InitializeContext.class, UpdateContext.class})
@NodeAttribute(name = "vfx_branch", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 5)
public class BranchBlock extends VFXBlock implements SystemReference {
    public static final String FROM = "from";
    public static final String RANDOM_POINT = "Random Point";
    public static final String SOURCE = "Source";
    public static final String CHANGES = JaggedBlock.CHANGES;
    /** What becomes of it when the particle it began at is no more. */
    public static final String GONE = "gone";
    public static final String ENDS = "Ends";
    public static final String STAYS = "Stays";
    public static final String ANOTHER = "Takes Another";
    /** Whether it has the size and the color of where it begins. */
    public static final String LOOK = "takesLook";

    /** Where it began, for two of these in one emitter to agree on. */
    private static final VFXAttribute PARTICLE = VFXAttribute.of("branchedFrom", GlslType.VEC2, "vec2(-1.0)");
    private static final VFXAttribute TICK = VFXAttribute.of("branchedAt", GlslType.INT, "0");
    private static final int TRIES = 96;

    private boolean fromSource() {
        return option(FROM, String.class, RANDOM_POINT).equals(SOURCE);
    }

    private boolean changes() {
        return !fromSource() && option(CHANGES, String.class, JaggedBlock.NEVER).equals(JaggedBlock.AT_A_RATE);
    }

    @Override
    public String system() {
        return fromSource() ? "" : option(SYSTEM, String.class, "").strip();
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, FROM, List.of(RANDOM_POINT, SOURCE));
        if (!fromSource()) {
            context.addOption(SYSTEM, TypeHandles.STRING).withDefaultValue("").build();
            choice(context, CHANGES, List.of(JaggedBlock.NEVER, JaggedBlock.AT_A_RATE));
            choice(context, GONE, List.of(ENDS, STAYS, ANOTHER));
        }
        choice(context, Sideways.OPTION, Sideways.ALL);
        flag(context, LOOK, true);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (!fromSource()) {
            number(context, "first", 0.1f);
            number(context, "last", 0.85f);
        }
        number(context, "minAngle", 20f);
        number(context, "maxAngle", 50f);
        number(context, "minLength", 0.5f);
        number(context, "maxLength", 1.2f);
        if (option(LOOK, Boolean.class, true)) number(context, "thinner", 0.6f);
        if (changes()) number(context, "rate", 12f);
        if (Sideways.isFlat(this)) vector(context, Sideways.NORMAL, 0, 1, 0);
    }

    /** What the strip leaves, in the simulation's space. */
    private record Root(ShaderExpr place, ShaderExpr way, ShaderExpr size, ShaderExpr color, ShaderExpr grown) {
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/strips.glsl");
        var along = ctx.temp(GlslType.FLOAT, StripPlace.of(ctx, vfx).along().code());
        var key = ctx.temp(GlslType.INT, "int(pv_hash(" + vfx.stripKey() + " ^ 0xB4A9C4u))");
        if (fromSource()) {
            boolean look = option(LOOK, Boolean.class, true);
            var one = new ShaderExpr("1.0", GlslType.FLOAT);
            lay(ctx, vfx, new Root(vfx.readSource(VFXAttributes.POSITION), vfx.readSource(VFXAttributes.DIRECTION),
                    look ? vfx.readSource(VFXAttributes.SIZE) : one, look ? vfx.readSource(VFXAttributes.COLOR) : one, one), key, along);
            return;
        }
        var other = vfx.other(system());
        if (other == null || other.grid() != null) {
            ctx.error(Component.translatable("vfx.error.no_system"));
            return;
        }
        boolean own = other instanceof OwnParticles;
        var from = vfx.read(PARTICLE);
        var fresh = ctx.temp(GlslType.BOOL, from + ".x < 0.0");
        if (changes()) {
            var tick = ctx.temp(GlslType.INT, "int(pv_ticks(" + vfx.stripKey() + ", " + ctx.input("rate") + "))");
            ctx.line("if (" + tick + " != " + vfx.read(TICK) + ") " + fresh + " = true;");
            ctx.line(vfx.write(TICK) + " = " + tick + ";");
            ctx.line(key + " = int(pv_hash(uint(" + key + ") ^ pv_hash(uint(" + tick + "))));");
        }
        var slot = ctx.temp(GlslType.INT, fresh + " ? -1 : " + other.find(from));
        var gone = option(GONE, String.class, ENDS);
        ctx.line("if (" + slot + " < 0" + (gone.equals(ANOTHER) ? "" : " && " + fresh) + ") {");
        pick(ctx, vfx, other, own, key, slot);
        ctx.line(vfx.write(PARTICLE) + " = " + other.handle(slot) + ";");
        ctx.line("}");
        ctx.line("if (" + slot + " >= 0) {");
        var length = Math.max(other.perStrip() - 1, 1);
        var begins = ctx.temp(GlslType.FLOAT, place(other, slot));
        var grown = "clamp((" + other.read(VFXAttributes.STRIP_GROWN, slot) + " - " + begins + ") / max(1.0 - " + begins + ", " + 1f / length + "), 0.0, 1.0)";
        lay(ctx, vfx, new Root(other.read(VFXAttributes.POSITION, slot), other.read(VFXAttributes.DIRECTION, slot), other.read(VFXAttributes.SIZE, slot),
                other.read(VFXAttributes.COLOR, slot), ctx.temp(GlslType.FLOAT, grown)), key, along);
        ctx.line("}" + (gone.equals(ENDS) && !own ? " else {" : ""));
        if (gone.equals(ENDS) && !own) {
            vfx.kill();
            ctx.line("}");
        }
    }

    /** Where on its strip a particle was put. */
    private static String place(OtherParticles other, ShaderExpr slot) {
        if (other.perStrip() > 0) return "(" + other.read(VFXAttributes.STRIP_POSITION, slot) + " / " + (float) Math.max(other.perStrip() - 1, 1) + ")";
        var share = other.read(VFXAttributes.STRIP_SHARE, slot);
        return "(" + share + " < 0.0 ? 0.5 : " + share + ")";
    }

    /**
     * Tries some until one is in the right part of the right strip: the branches are dealt out evenly. All points of a
     * strip try the same ones. In its own emitter only strips older than itself will do, or two could hang on each other.
     */
    private void pick(ShaderCompileContext ctx, VFXScope vfx, OtherParticles other, boolean own, ShaderExpr key, ShaderExpr slot) {
        var strip = vfx.read(VFXAttributes.STRIP_INDEX);
        var count = ctx.temp(GlslType.INT, other.count().code());
        var strips = other.perStrip() > 0 ? ctx.temp(GlslType.INT, "max(" + count + " / " + other.perStrip() + ", 1)") : null;
        ctx.line("for (uint i = 0u; i < " + TRIES + "u && " + count + " > 0; i++) {");
        ctx.line("int there = " + other.at(new ShaderExpr("int(pv_hash(uint(" + key + ") + i * 0x9E3779B9u) % uint(" + count + "))", GlslType.INT)) + ";");
        ctx.line("if (there < 0) continue;");
        var there = new ShaderExpr("there", GlslType.INT);
        var of = other.read(VFXAttributes.STRIP_INDEX, there);
        ctx.line("float place = " + place(other, there) + ";");
        ctx.line("if (place < " + ctx.input("first") + " || place > " + ctx.input("last") + (own ? " || " + of + " >= " + strip : "") + ") continue;");
        ctx.line(slot + " = there;");
        ctx.line(strips == null || own ? "break;" : "if (uint(" + of + ") % uint(" + strips + ") == uint(" + strip + ") % uint(" + strips + ")) break;");
        ctx.line("}");
    }

    private void lay(ShaderCompileContext ctx, VFXScope vfx, Root root, ShaderExpr key, ShaderExpr along) {
        IntFunction<String> luck = i -> "pv_randomOf(uint(" + key + "), " + Integer.toUnsignedString(0x5EED + i * 0x9E3779B9) + "u)";
        var angle = "mix(" + ctx.input("minAngle") + ", " + ctx.input("maxAngle") + ", " + luck.apply(0) + ")";
        var from = ctx.temp(GlslType.VEC3, "pv_direction(" + root.way + ")");
        var way = ctx.temp(GlslType.VEC3, Sideways.isFlat(this) ? "pv_leaveFlat(" + from + ", " + Sideways.normal(this, ctx, vfx) + ", " + angle + ", " + luck.apply(1) + ")"
                : "pv_leave(" + from + ", " + angle + ", " + luck.apply(1) + ")");
        var share = ctx.temp(GlslType.FLOAT, "min(" + along + ", " + root.grown + ")");
        ctx.line(vfx.write(VFXAttributes.POSITION) + " = " + root.place + " + " + way + " * (mix(" + ctx.input("minLength") + ", " + ctx.input("maxLength") + ", "
                + luck.apply(2) + ")" + scale(vfx) + " * " + share + ");");
        vfx.place();
        ctx.line(vfx.write(VFXAttributes.DIRECTION) + " = " + way + ";");
        ctx.line(vfx.write(VFXAttributes.STRIP_SHARE) + " = " + share + ";");
        ctx.line(vfx.write(VFXAttributes.STRIP_COORDINATE) + " = " + share + ";");
        ctx.line(vfx.write(VFXAttributes.STRIP_GROWN) + " = " + root.grown + ";");
        if (option(LOOK, Boolean.class, true)) {
            ctx.line(vfx.write(VFXAttributes.SIZE) + " = " + root.size + " * " + ctx.input("thinner") + ";");
            ctx.line(vfx.write(VFXAttributes.COLOR) + " = " + root.color + ";");
        }
    }
}
