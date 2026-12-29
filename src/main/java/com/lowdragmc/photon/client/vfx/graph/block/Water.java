package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;

/** What the modules for water agree on. They find out by themselves which of the two kinds of water a grid has. */
final class Water {
    /** Where the surface is, for whoever does not care what kind of water it is. */
    static final VFXAttribute LEVEL = VFXAttribute.custom("level", GlslType.FLOAT);
    static final String LIBRARY = "photon:vfx/water.glsl";

    private Water() {
    }

    static ShaderExpr vec3(String code) {
        return new ShaderExpr(code, GlslType.VEC3);
    }

    /** Where a cell is as its patterns see it: in blocks along the world's axes, and in the world wherever the effect goes. */
    static String pattern(VFXScope vfx) {
        var place = vfx.simulationToWorld(vfx.read(VFXAttributes.POSITION), Meaning.POSITION);
        // whole coordinates would have no digits left for them far out
        return vfx.space() == VFXSpace.WORLD ? "(" + place + " + mod(pv_worldOrigin, 1024.0))" : "(" + place + " - pv_object[3].xyz)";
    }

    static boolean isShallow(VFXScope vfx) {
        return vfx.isWritten(ShallowWaterBlock.DEPTH);
    }

    static boolean hasWaves(VFXScope vfx) {
        return vfx.isWritten(WavesBlock.HEIGHT);
    }
}
