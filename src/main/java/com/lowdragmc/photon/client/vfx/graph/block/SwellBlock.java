package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import net.minecraft.network.chat.Component;

/** Waves that come in over the borders of a grid of water. Further in, they go on by themselves. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_swell", group = "vfx_block/vfx_grid", graphTypes = VFXGraph.class, priority = 2)
public class SwellBlock extends GridBlock {
    /** How fast the water at the border follows the waves, a second. */
    private static final String FOLLOWS = "12.0";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        vector(context, "direction", 1, 0, 0);
        number(context, "height", 0.5f);
        number(context, "length", 12f);
        number(context, "period", 4f);
        number(context, "irregularity", 0.5f);
        number(context, "zone", 2.5f);
        number(context, "level", 0f);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx, GridCells grid) {
        boolean shallow = Water.isShallow(vfx);
        if (!shallow && !Water.hasWaves(vfx)) {
            ctx.error(Component.translatable("vfx.error.no_water"));
            return;
        }
        vfx.include(Water.LIBRARY);
        var shape = grid.shape();
        ctx.line("vec3 way = " + vfx.toSimulation(ctx.input("direction"), Meaning.DIRECTION, space()) + ";");
        for (int axis = 0; axis < 3; axis++) if (!shape.spans(axis)) ctx.line("way[" + axis + "] = 0.0;");
        ctx.line("way = pv_direction(way);");
        // along each axis they come in over the border that lies against their way
        ctx.line("float drive = 0.0, zone = max(" + ctx.input("zone") + scale(vfx) + ", 1e-3);");
        for (int axis = 0; axis < 3; axis++) {
            if (!shape.spans(axis)) continue;
            ctx.line("{");
            ctx.line("float from = (way[" + axis + "] > 0.0 ? float(cell[" + axis + "]) : float(PV_CELLS[" + axis + "] - 1 - cell[" + axis + "])) * PV_CELL[" + axis + "];");
            ctx.line("drive = max(drive, (1.0 - smoothstep(0.3, 1.0, from / zone)) * smoothstep(0.1, 0.5, abs(way[" + axis + "])));");
            ctx.line("}");
        }
        ctx.line("if (drive > 0.0) {");
        // in blocks along the world's axes, and in the world they do not go with whatever plays the effect
        ctx.line("vec3 place = " + Water.pattern(vfx) + ", along = pv_direction(" + vfx.simulationToWorld(Water.vec3("way"), Meaning.DIRECTION) + ");");
        ctx.line("float turns = 6.2831853 / max(" + ctx.input("length") + ", 0.01);");
        ctx.line("vec2 at = vec2(dot(place, along), dot(place, cross(along, vec3(0.0, 1.0, 0.0)))) * turns;");
        ctx.line("float turn = 6.2831853 / max(" + ctx.input("period") + ", 0.01), irregular = clamp(" + ctx.input("irregularity") + ", 0.0, 1.0);");
        ctx.line("float high = 0.5 * " + ctx.input("height") + scale(vfx) + ";");
        ctx.line("float swell = high * pv_swell(at, turn * " + vfx.system(SystemValue.TIME) + ", irregular);");
        ctx.line("float follows = drive * (1.0 - exp(-" + FOLLOWS + " * " + vfx.deltaTime() + "));");
        if (shallow) {
            ctx.line("float wanted = max(" + ShallowWaterBlock.height(vfx, ctx.input("level"), space()) + " + swell - " + vfx.read(ShallowWaterBlock.GROUND) + ", 0.0);");
            ctx.line(vfx.write(ShallowWaterBlock.DEPTH) + " = mix(" + vfx.read(ShallowWaterBlock.DEPTH) + ", wanted, follows);");
            // the water in a wave moves on with its crest and back with its trough: without that it would fall apart to both sides
            var velocity = vfx.read(VFXAttributes.VELOCITY);
            ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = mix(" + velocity + ", way * swell * sqrt(9.8 / max(wanted, 0.1)), follows);");
        } else {
            ctx.line(vfx.write(WavesBlock.HEIGHT) + " = mix(" + vfx.read(WavesBlock.HEIGHT) + ", swell, follows);");
            ctx.line("float before = high * pv_swell(at, turn * " + vfx.system(SystemValue.TIME) + " - 0.15, irregular);");
            ctx.line(vfx.write(WavesBlock.RISE) + " = mix(" + vfx.read(WavesBlock.RISE) + ", (swell - before) * turn / 0.15, follows);");
        }
        ctx.line("}");
    }
}
