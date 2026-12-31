package com.lowdragmc.photon.client.vfx.shape;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.List;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/**
 * A shape that is a pair of functions in a shader library; {@code photon:vfx/shapes.glsl} says what they promise.
 *
 * @param distance  {@code float (vec3 p, <parameters>)}
 * @param point     {@code vec3 (vec3 u, float thickness, <parameters>, out vec3 away)}
 * @param slope     {@code vec3 (vec3 p, <parameters>)}, null to find it by trying
 * @param lines     draws {@link #outline}
 */
public record GlslShape(String id, String library, String distance, String point, @Nullable String slope, boolean encloses,
                        List<Parameter> parameters, Consumer<ShapeLines> lines) implements VFXShape {

    @Override
    public void outline(ShapeLines into) {
        lines.accept(into);
    }

    @Override
    public Functions functions(ShaderCompileContext ctx, VFXScope vfx, VFXSpace space) {
        vfx.include(library);
        var arguments = new StringBuilder();
        for (var parameter : parameters) {
            var value = ctx.input(parameter.port());
            arguments.append(", ").append(ctx.temp(value.type(), value.code()));
        }
        return new Functions(distance, point, slope, arguments.toString());
    }
}
