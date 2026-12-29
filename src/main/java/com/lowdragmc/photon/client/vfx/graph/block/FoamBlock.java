package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Border;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Change;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/** Where water breaks or runs together there is foam, which goes along with it and fades. What was under water stays wet. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_foam", group = "vfx_block/vfx_grid", graphTypes = VFXGraph.class, priority = 1)
public class FoamBlock extends GridBlock {
    /** 0 to 1. */
    public static final VFXAttribute FOAM = VFXAttribute.custom("foam", GlslType.FLOAT);
    /** How much the water breaks right now: 0 for calm, 1 and more. */
    public static final VFXAttribute BREAKS = VFXAttribute.custom("breaks", GlslType.FLOAT);
    /** How far what floats here has come lately, for patterns to go along. */
    public static final VFXAttribute DRIFT = VFXAttribute.custom("drift", GlslType.VEC3);
    /** 1 under water and right after. */
    public static final VFXAttribute SOAKED = VFXAttribute.custom("soaked", GlslType.FLOAT);

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "strength", 1f);
        number(context, "lasts", 3.5f);
        number(context, "dries", 8f);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx, GridCells grid) {
        boolean shallow = Water.isShallow(vfx);
        if (shallow) vfx.include(Water.LIBRARY);
        var dt = vfx.deltaTime();
        var cell = new ShaderExpr("cell", GlslType.IVEC3);
        var at = Water.vec3("at");
        ctx.line("vec3 at = vec3(cell) + 0.5, way = " + dt + " / PV_CELL;");
        ctx.line("at -= " + grid.smooth(VFXAttributes.VELOCITY, Water.vec3("at - " + vfx.readStart(VFXAttributes.VELOCITY) + " * way * 0.5"), Border.CLAMP) + " * way;");
        ctx.line("float gathers = -" + grid.change(Change.DIVERGENCE, VFXAttributes.VELOCITY, cell, Border.CLAMP) + ";");
        ctx.line("float breaks = clamp(gathers * 0.3 - 0.35, 0.0, 1.0), fades = 1.0;");
        if (shallow) {
            var depth = vfx.read(ShallowWaterBlock.DEPTH);
            // faster than a wave can go in water this deep
            ctx.line("breaks += smoothstep(0.55, 1.1, length(" + vfx.read(VFXAttributes.VELOCITY) + ".xz) / sqrt(9.8 * " + depth + " + 0.15));");
            ctx.line("breaks *= smoothstep(0.015, 0.08, " + depth + ");");
            ctx.line("fades = 1.0 + 1.1 * smoothstep(0.2, 1.5, " + depth + ");");
            ctx.line("bool wet = " + depth + " > PV_DRY;");
            ctx.line(vfx.write(SOAKED) + " = wet ? 1.0 : " + vfx.read(SOAKED) + " * exp(-" + dt + " / max(" + ctx.input("dries") + ", 1e-3));");
        } else if (Water.hasWaves(vfx)) {
            ctx.line("breaks += smoothstep(0.35, 0.9, length(" + grid.change(Change.GRADIENT, WavesBlock.HEIGHT, cell, Border.CLAMP) + "));");
        }
        ctx.line(vfx.write(BREAKS) + " = breaks;");
        ctx.line("float foam = clamp(" + grid.smooth(FOAM, at, Border.CLAMP) + ", 0.0, 1.0);");
        ctx.line("foam += max(0.85 - foam, 0.0) * (1.0 - exp(-2.4 * breaks * max(" + ctx.input("strength") + ", 0.0) * " + dt + "));");
        ctx.line("foam *= exp(-" + dt + " * (fades / max(" + ctx.input("lasts") + ", 1e-3)" + (shallow ? " + (wet || " + vfx.isNewborn() + " ? 0.0 : 1.2)" : "") + "));");
        ctx.line(vfx.write(FOAM) + " = foam;");
        ctx.line(vfx.write(DRIFT) + " = (" + grid.smooth(DRIFT, at, Border.CLAMP) + " + " + vfx.read(VFXAttributes.VELOCITY) + " * " + dt + ") * exp(-0.25 * " + dt + ");");
    }
}
