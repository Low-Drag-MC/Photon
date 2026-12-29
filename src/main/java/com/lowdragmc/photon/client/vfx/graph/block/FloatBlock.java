package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Border;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Change;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.GridChoices;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/** Puts particles on the surface of a grid of water, which takes them along. What is not over it stays as it is. */
@UseWithContext({InitializeContext.class, UpdateContext.class})
@NodeAttribute(name = "vfx_float", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 6)
public class FloatBlock extends VFXBlock implements SystemReference {
    public static final String TURNS = "swirls";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(SYSTEM, TypeHandles.STRING).withDefaultValue("").build();
        flag(context, TURNS, true);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "lift", 0f);
        number(context, "drag", 3.5f);
    }

    @Override
    public String system() {
        return option(SYSTEM, String.class, "").strip();
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var grid = GridChoices.find(ctx, vfx, system());
        if (grid == null) return;
        boolean born = vfx.stage() == VFXStage.INITIALIZE;
        var position = vfx.read(VFXAttributes.POSITION);
        ctx.line("{");
        ctx.line("vec3 within = " + grid.within(vfx, position) + ", there = " + grid.place(vfx, position) + ";");
        var within = Water.vec3("within");
        var cell = new ShaderExpr("ivec3(floor(within.x), 0, floor(within.z))", GlslType.IVEC3);
        ctx.line("if (" + grid.has(cell) + ") {");
        var level = grid.smooth(Water.LEVEL, within, Border.CLAMP) + " + " + ctx.input("lift");
        // not all at once: from cell to cell the water has corners
        ctx.line("there.y = " + (born ? level : "mix(there.y, " + level + ", 1.0 - exp(-12.0 * " + vfx.deltaTime() + "))") + ";");
        ctx.line(vfx.write(VFXAttributes.POSITION) + " = " + grid.given(Water.vec3("there"), Meaning.POSITION) + ";");
        var flow = grid.smooth(VFXAttributes.VELOCITY, within, Border.CLAMP);
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = " + (born ? flow.code() : "mix(" + vfx.read(VFXAttributes.VELOCITY) + ", " + flow + ", 1.0 - exp(-max(" + ctx.input("drag") + ", 0.0) * "
                + vfx.deltaTime() + "))") + ";");
        if (!born) ctx.line(vfx.write(VFXAttributes.VELOCITY) + ".y = 0.0;");
        if (!born && option(TURNS, Boolean.class, true)) {
            var curl = grid.change(Change.CURL, VFXAttributes.VELOCITY, cell, Border.CLAMP);
            ctx.line("vec3 spin = " + curl + " * 0.5;");
            ctx.line("if (dot(spin, spin) > 1e-8) " + vfx.write(VFXAttributes.ORIENTATION) + " = normalize(pv_multiply(pv_axisAngle(normalize(spin), degrees(length(spin) * "
                    + vfx.deltaTime() + ")), " + vfx.read(VFXAttributes.ORIENTATION) + "));");
        }
        ctx.line("}");
        ctx.line("}");
    }
}
