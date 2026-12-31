package com.lowdragmc.photon.client.vfx.shape;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * A shape blocks place particles on, keep them out of, or pull them towards. Everything that works with shapes works
 * with every one registered in {@link VFXShapes}. Most are a {@link GlslShape}.
 */
public interface VFXShape {

    /** What graphs save, and its translation key after {@code vfx.shape.} */
    String id();

    /** Whether it has an inside; a line or a circle has not. */
    boolean encloses();

    List<Parameter> parameters();

    /**
     * Reads its parameters and makes what it is to a kernel callable.
     *
     * @param space that its place is given in
     */
    Functions functions(ShaderCompileContext ctx, VFXScope vfx, VFXSpace space);

    record Parameter(String port, TypeHandle type, Object initial) {
    }

    /** What shows someone where it is; nothing leaves that to its place alone. */
    default void outline(ShapeLines lines) {
    }

    /**
     * Names of GLSL functions, all in the shape's own frame.
     *
     * @param distance  {@code float (vec3 p<arguments>)}: how far the surface is, below zero inside
     * @param point     {@code vec3 (vec3 u, float thickness<arguments>, out vec3 away)}: a place on it for three numbers
     *                  in 0..1, or as far in as thickness says, and the direction away from it there
     * @param slope     {@code vec3 (vec3 p<arguments>)}: the direction the distance grows in; null to find it by trying
     * @param arguments the parameters, each after a comma
     */
    record Functions(String distance, String point, @Nullable String slope, String arguments) {
    }
}
