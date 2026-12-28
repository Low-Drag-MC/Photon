package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import java.util.List;

/** How a block's value goes together with the one the particle already has. */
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

    /** Assigns {@code value}, an expression of the attribute's type. */
    static void write(ShaderCompileContext ctx, VFXScope vfx, VFXAttribute attribute, String composition, String value) {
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
