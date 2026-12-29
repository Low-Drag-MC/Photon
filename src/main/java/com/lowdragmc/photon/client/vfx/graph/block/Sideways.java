package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import java.util.List;

/** For what turns or is thrown off its way: to any side of it, or only within a plane, as on the ground or on a wall. */
public final class Sideways {
    public static final String OPTION = "sideways";
    public static final String ALL_AROUND = "All Around";
    public static final String IN_A_PLANE = "In a Plane";
    static final String NORMAL = "normal";
    static final List<String> ALL = List.of(ALL_AROUND, IN_A_PLANE);

    private Sideways() {
    }

    static boolean isFlat(VFXBlock block) {
        return IN_A_PLANE.equals(block.option(OPTION, String.class, ALL_AROUND));
    }

    /** Which way the plane faces, in the simulation's space. */
    static ShaderExpr normal(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx) {
        return ctx.temp(GlslType.VEC3, vfx.toSimulation(ctx.input(NORMAL), Meaning.DIRECTION, block.space()).code());
    }
}
