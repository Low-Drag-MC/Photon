package com.lowdragmc.photon.client.vfx.shape;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.Choices;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** How a node takes a shape: an option for which one, its parameters as inputs, and where it is and how it is turned. */
public final class ShapePorts {
    public static final String OPTION = "shape";
    public static final String CENTER = "center";
    public static final String ANGLES = "angles";

    private ShapePorts() {
    }

    /** @param among the ids to choose from */
    public static void option(IOptionDefinitionContext context, List<String> among) {
        Choices.option(context, OPTION, among, VFXShapes::label);
    }

    /** Those with an inside. */
    public static List<String> enclosing() {
        return VFXShapes.ids().stream().filter(id -> VFXShapes.byId(id).encloses()).toList();
    }

    public static VFXShape of(@Nullable AbstractNodeModel node) {
        return VFXShapes.byId(VFXContext.optionOf(node, OPTION, String.class, VFXShapes.SPHERE.id()));
    }

    public static void ports(IPortDefinitionContext context, VFXShape shape) {
        for (var parameter : shape.parameters()) {
            context.addInputPort(parameter.port(), parameter.type()).withDefaultValue(parameter.initial());
        }
        context.addInputPort(CENTER, RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f());
        context.addInputPort(ANGLES, RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f());
    }

    /** The shape's inputs, read once. */
    public static Placed read(ShaderCompileContext ctx, VFXScope vfx, VFXShape shape) {
        var functions = shape.functions(ctx, vfx);
        var center = ctx.temp(GlslType.VEC3, ctx.input(CENTER).code());
        var turn = ctx.temp(GlslType.VEC4, "pv_euler(" + ctx.input(ANGLES) + ")");
        return new Placed(functions, center.code(), turn.code());
    }

    /** A shape in place. Points and directions going in and out are in the space its inputs are in. */
    public record Placed(VFXShape.Functions shape, String center, String turn) {

        /** {@code point} in the shape's own frame. */
        public String inside(String point) {
            return "pv_rotate(pv_conjugate(" + turn + "), " + point + " - " + center + ")";
        }

        public String outside(String direction) {
            return "pv_rotate(" + turn + ", " + direction + ")";
        }

        /** The distance from a point given in the shape's own frame. */
        public String distance(String local) {
            return shape.distance() + "(" + local + shape.arguments() + ")";
        }

        /** The direction the distance grows in, from a point in the shape's own frame and to its frame. */
        public String slope(ShaderCompileContext ctx, String local) {
            if (shape.slope() != null) {
                return ctx.temp(GlslType.VEC3, shape.slope() + "(" + local + shape.arguments() + ")").code();
            }
            var e = ctx.temp(GlslType.VEC2, "vec2(1e-3, 0.0)");
            var parts = new StringBuilder();
            for (var axis : List.of("xyy", "yxy", "yyx")) {
                parts.append(parts.isEmpty() ? "" : ", ").append(distance(local + " + " + e + "." + axis)).append(" - ")
                        .append(distance(local + " - " + e + "." + axis));
            }
            return ctx.temp(GlslType.VEC3, "pv_direction(vec3(" + parts + "))").code();
        }

        /** A point for three numbers in 0..1, and the variable the direction away from the shape is left in. */
        public Sample point(ShaderCompileContext ctx, String numbers, String thickness) {
            var away = ctx.temp(GlslType.VEC3, "vec3(0.0)");
            var local = ctx.temp(GlslType.VEC3, shape.point() + "(" + numbers + ", " + thickness + shape.arguments() + ", " + away + ")");
            return new Sample("(" + outside(local.code()) + " + " + center + ")", outside(away.code()));
        }
    }

    public record Sample(String position, String away) {
    }
}
