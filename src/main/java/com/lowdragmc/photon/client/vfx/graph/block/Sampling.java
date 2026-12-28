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

/** How the particles of a block share out the places of something. */
public final class Sampling {
    public static final String OPTION = "sampling";
    public static final String RANDOM = "Random";
    /** Spread out as evenly as their number allows. */
    public static final String EVEN = "Even";
    /** One after the other along its first direction. */
    public static final String SEQUENCE = "Sequence";

    private Sampling() {
    }

    static void option(VFXBlock block, IOptionDefinitionContext context) {
        block.choice(context, OPTION, List.of(RANDOM, EVEN, SEQUENCE));
    }

    private static String of(VFXBlock block) {
        return block.option(OPTION, String.class, RANDOM);
    }

    static void ports(VFXBlock block, IPortDefinitionContext context) {
        if (SEQUENCE.equals(of(block))) context.addInputPort("count", TypeHandles.INT).withDefaultValue(32);
    }

    /** Three numbers in 0..1 for the particle, the first of which decides most. */
    static ShaderExpr numbers(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx) {
        return ctx.temp(GlslType.VEC3, switch (of(block)) {
            case EVEN -> "pv_even(uint(" + vfx.read(VFXAttributes.PARTICLE_ID) + "))";
            case SEQUENCE -> {
                var count = ctx.temp(GlslType.INT, "max(" + ctx.input("count") + ", 1)");
                yield "vec3(float(" + vfx.read(VFXAttributes.PARTICLE_ID) + " % " + count + ") / float(" + count + "), 0.5, 1.0)";
            }
            default -> "vec3(" + vfx.random(0) + ", " + vfx.random(1) + ", " + vfx.random(2) + ")";
        });
    }
}
