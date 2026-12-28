package com.lowdragmc.photon.client.vfx.shape;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import org.joml.Vector3f;

/** Where the thing a node works with is, how it is turned and how large it is. Its members are GLSL variables. */
public record Placement(String center, String turn, String size) {
    private static final String SIZE = "size";

    public static void ports(IPortDefinitionContext context) {
        context.addInputPort(ShapePorts.CENTER, RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f());
        context.addInputPort(ShapePorts.ANGLES, RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f());
        context.addInputPort(SIZE, RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f(1));
    }

    public static Placement read(ShaderCompileContext ctx) {
        return new Placement(ctx.temp(GlslType.VEC3, ctx.input(ShapePorts.CENTER).code()).code(),
                ctx.temp(GlslType.VEC4, "pv_euler(" + ctx.input(ShapePorts.ANGLES) + ")").code(),
                ctx.temp(GlslType.VEC3, "pv_nonzero(" + ctx.input(SIZE) + ")").code());
    }

    /** From around it into its own frame. */
    public String inside(String point) {
        return "(pv_rotate(pv_conjugate(" + turn + "), " + point + " - " + center + ") / " + size + ")";
    }

    public String outside(String point) {
        return "(pv_rotate(" + turn + ", " + point + " * " + size + ") + " + center + ")";
    }

    /** Keeps the length: what flows in a larger box flows no faster. */
    public String outsideDirection(String direction) {
        return "pv_rotate(" + turn + ", " + direction + ")";
    }

    public String outsideNormal(String normal) {
        return "pv_direction(pv_rotate(" + turn + ", " + normal + " / " + size + "))";
    }
}
