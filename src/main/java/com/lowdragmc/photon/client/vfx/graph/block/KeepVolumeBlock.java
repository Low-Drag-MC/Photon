package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Border;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * Takes out of the velocities what would press a cell together or pull it apart. Every iteration but the last brings
 * the pressure that does it closer, starting from that of the step before; the last one has it act.
 */
@UseWithContext(SimulationStageContext.class)
@NodeAttribute(name = "vfx_keep_volume", group = "vfx_block/vfx_grid", graphTypes = VFXGraph.class, priority = 8)
public class KeepVolumeBlock extends GridBlock {
    public static final String BORDERS = "borders";
    public static final String CLOSED = "Closed";
    public static final String OPEN = "Open";
    public static final String REPEAT = "Repeat";
    public static final String OBSTACLES = "obstacles";
    public static final String SOLID = "solid";
    public static final VFXAttribute PRESSURE = VFXAttribute.custom("pressure", GlslType.FLOAT);

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, BORDERS, List.of(CLOSED, OPEN, REPEAT));
        flag(context, OBSTACLES, false);
        if (option(OBSTACLES, Boolean.class, false)) context.addOption(SOLID, TypeHandles.STRING).withDefaultValue(SOLID).build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "expansion", 0f);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx, GridCells grid) {
        if (vfx.iterations() < 2) {
            ctx.error(Component.translatable("vfx.error.iterations", 2));
            return;
        }
        var solid = option(OBSTACLES, Boolean.class, false) ? VFXAttribute.custom(option(SOLID, String.class, SOLID), GlslType.BOOL) : null;
        var borders = option(BORDERS, String.class, CLOSED);
        var border = borders.equals(REPEAT) ? Border.REPEAT : Border.CLAMP;
        var next = new ShaderExpr("next", GlslType.IVEC3);
        var velocity = vfx.readStart(VFXAttributes.VELOCITY);

        ctx.line("float here = " + vfx.readStart(PRESSURE) + ", sum = 0.0, weights = 0.0, spreads = -(" + ctx.input("expansion") + ");");
        ctx.line("vec3 slope = vec3(0.0), least = vec3(-1e30), most = vec3(1e30);");
        for (int axis = 0; axis < 3; axis++) {
            if (!grid.shape().spans(axis)) continue;
            ctx.line("for (int side = -1; side < 2; side += 2) {");
            ctx.line("ivec3 next = cell;");
            ctx.line("next[" + axis + "] += side;");
            ctx.line("float pressure = here, flow = 0.0;");
            var wall = new StringBuilder(borders.equals(CLOSED) ? "!" + grid.has(next) : "false");
            if (solid != null) {
                ctx.line("bool blocked = " + grid.in(solid, next, border) + ";");
                wall.append(" || blocked");
            }
            ctx.line("if (" + wall + ") {");
            // the flow between the two is that of the wall
            if (solid != null) ctx.line("flow = blocked ? " + grid.in(VFXAttributes.VELOCITY, next, border) + "[" + axis + "] : 0.0;");
            ctx.line("if (side < 0) least[" + axis + "] = flow;");
            ctx.line("else most[" + axis + "] = flow;");
            ctx.line("flow = 2.0 * flow - " + velocity + "[" + axis + "];");
            ctx.line("} else {");
            ctx.line("float weight = 1.0 / (PV_CELL[" + axis + "] * PV_CELL[" + axis + "]);");
            ctx.line("pressure = " + (borders.equals(OPEN) ? "!" + grid.has(next) + " ? 0.0 : " : "") + grid.in(PRESSURE, next, border) + ";");
            ctx.line("flow = " + grid.in(VFXAttributes.VELOCITY, next, border) + "[" + axis + "];");
            ctx.line("sum += pressure * weight;");
            ctx.line("weights += weight;");
            ctx.line("}");
            ctx.line("slope[" + axis + "] += float(side) * pressure / (2.0 * PV_CELL[" + axis + "]);");
            ctx.line("spreads += float(side) * flow / (2.0 * PV_CELL[" + axis + "]);");
            ctx.line("}");
        }
        ctx.line("if (" + vfx.iteration() + " < " + (vfx.iterations() - 1) + ") {");
        // where nothing gets out it would go up for good, as long as something comes in
        ctx.line(vfx.write(PRESSURE) + " = weights > 0.0 ? (sum - spreads) / weights * 0.9999 : 0.0;");
        ctx.line("} else" + (solid == null ? "" : " if (!" + vfx.readStart(solid) + ")") + " {");
        var before = vfx.read(VFXAttributes.VELOCITY);
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = max(min(" + before + " - slope, most), least);");
        ctx.line("}");
    }
}
