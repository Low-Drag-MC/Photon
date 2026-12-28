package com.lowdragmc.photon.client.vfx.shape;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import java.util.List;

/**
 * A shape that is a pair of functions in a shader library; {@code photon:vfx/shapes.glsl} says what they promise.
 *
 * @param distance  {@code float (vec3 p, <parameters>)}
 * @param point     {@code vec3 (vec3 u, float thickness, <parameters>, out vec3 away)}
 */
public record GlslShape(String id, String library, String distance, String point, boolean encloses,
                        List<Parameter> parameters) implements VFXShape {

    @Override
    public Functions functions(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include(library);
        var arguments = new StringBuilder();
        for (var parameter : parameters) {
            var value = ctx.input(parameter.port());
            arguments.append(", ").append(ctx.temp(value.type(), value.code()));
        }
        return new Functions(distance, point, null, arguments.toString());
    }
}
