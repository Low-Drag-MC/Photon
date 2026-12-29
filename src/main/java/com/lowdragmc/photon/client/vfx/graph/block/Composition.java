package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.List;

public final class Composition {
    public static final String OPTION = "composition";
    public static final String OVERWRITE = "Overwrite";
    public static final String ADD = "Add";
    public static final String MULTIPLY = "Multiply";
    public static final String BLEND = "Blend";
    static final List<String> ALL = List.of(OVERWRITE, ADD, MULTIPLY, BLEND);
    private static final String BLEND_PORT = "blend";

    private Composition() {
    }

    static void ports(IPortDefinitionContext context, String composition) {
        if (BLEND.equals(composition)) context.addInputPort(BLEND_PORT, TypeHandles.FLOAT).withDefaultValue(0.5f);
    }

    /** As what a value is brought into the simulation's space: one added to a position is a way from there. */
    static Meaning meaning(Meaning meaning, String composition) {
        return ADD.equals(composition) && meaning == Meaning.POSITION ? Meaning.DIRECTION : meaning;
    }

    /** @param space the one {@code value} counts in, and in which the particle's is changed by it */
    static void write(ShaderCompileContext ctx, VFXScope vfx, VFXAttribute attribute, String composition, ShaderExpr value, VFXSpace space) {
        var meaning = attribute.meaning();
        if (meaning == Meaning.PLAIN || !MULTIPLY.equals(composition)) {
            write(ctx, vfx, attribute, composition, "(" + vfx.toSimulation(value, meaning(meaning, composition), space) + ")");
            return;
        }
        // a factor is neither a place nor a way: it is what it changes that is brought to where the factor counts
        var before = vfx.fromSimulation(vfx.read(attribute), meaning, space);
        var product = meaning == Meaning.ROTATION ? "pv_multiply(" + value + ", " + before + ")" : "(" + before + " * (" + value + "))";
        ctx.line(vfx.write(attribute) + " = " + vfx.toSimulation(new ShaderExpr(product, attribute.type()), meaning, space) + ";");
    }

    /** @param value in the simulation's space */
    static void write(ShaderCompileContext ctx, VFXScope vfx, VFXAttribute attribute, String composition, String value) {
        if (attribute == VFXAttributes.POSITION && composition.equals(OVERWRITE)) vfx.place();
        boolean number = attribute.type() != GlslType.BOOL;
        String result = switch (number ? composition : OVERWRITE) {
            case ADD -> vfx.read(attribute) + " + " + value;
            case MULTIPLY -> vfx.read(attribute) + " * " + value;
            case BLEND -> {
                var by = ctx.input(BLEND_PORT);
                yield attribute.type() == GlslType.INT
                        ? "int(mix(float(" + vfx.read(attribute) + "), float(" + value + "), " + by + "))"
                        : "mix(" + vfx.read(attribute) + ", " + value + ", " + by + ")";
            }
            default -> value;
        };
        ctx.line(vfx.write(attribute) + " = " + result + ";");
    }
}
