package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import java.util.List;
import org.jetbrains.annotations.Nullable;

public final class Sampling {
    public static final String OPTION = "sampling";
    public static final String RANDOM = "Random";
    public static final String EVEN = "Even";
    public static final String SEQUENCE = "Sequence";

    private Sampling() {
    }

    static void option(VFXBlock block, IOptionDefinitionContext context) {
        block.choice(context, OPTION, List.of(RANDOM, EVEN, SEQUENCE));
    }

    private static String of(VFXBlock block) {
        return block.option(OPTION, String.class, RANDOM);
    }

    /** @param whole whether a sequence goes over all there is to pick from, whatever its number */
    static void ports(VFXBlock block, IPortDefinitionContext context, boolean whole) {
        if (!whole && SEQUENCE.equals(of(block))) context.addInputPort("count", TypeHandles.INT).withDefaultValue(32);
    }

    static void ports(VFXBlock block, IPortDefinitionContext context) {
        ports(block, context, false);
    }

    /** The middle of the share of each, so that rounding does not make it that of another. */
    public static ShaderExpr inTurn(ShaderCompileContext ctx, VFXScope vfx, String whole) {
        var count = ctx.temp(GlslType.INT, "max(" + whole + ", 1)");
        return ctx.temp(GlslType.VEC3, "vec3((float(uint(" + vfx.read(VFXAttributes.PARTICLE_ID) + ") % uint(" + count + ")) + 0.5) / float("
                + count + "), 0.5, 1.0)");
    }

    /** Three numbers in 0..1 for the particle, the first of which decides most. */
    static ShaderExpr numbers(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx) {
        return numbers(block, ctx, vfx, null);
    }

    /** @param whole how many places there are, when a sequence goes over all of them */
    static ShaderExpr numbers(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx, @Nullable String whole) {
        if (whole != null && SEQUENCE.equals(of(block))) return inTurn(ctx, vfx, whole);
        return ctx.temp(GlslType.VEC3, switch (of(block)) {
            case EVEN -> "pv_even(uint(" + vfx.read(VFXAttributes.PARTICLE_ID) + "))";
            case SEQUENCE -> {
                var count = ctx.temp(GlslType.INT, "max(" + ctx.input("count") + ", 1)");
                yield "vec3(float(uint(" + vfx.read(VFXAttributes.PARTICLE_ID) + ") % uint(" + count + ")) / float(" + count + "), 0.5, 1.0)";
            }
            default -> "vec3(" + vfx.random(0) + ", " + vfx.random(1) + ", " + vfx.random(2) + ")";
        });
    }
}
