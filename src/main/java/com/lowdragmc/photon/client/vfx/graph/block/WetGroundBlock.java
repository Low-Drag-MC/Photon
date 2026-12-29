package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import net.minecraft.network.chat.Component;

/** Lays the sheet on the ground and darkens it where {@link FoamBlock} says that water was. */
@UseWithContext(SurfaceOutputContext.class)
@NodeAttribute(name = "vfx_wet_ground", group = "vfx_block/vfx_output", graphTypes = VFXGraph.class, priority = 11)
public class WetGroundBlock extends GridBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        WaterLookBlock.color(context, "color", 0.12f, 0.08f, 0.04f, 0.42f);
        number(context, "lift", 0.012f);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx, GridCells grid) {
        if (!vfx.isWritten(FoamBlock.SOAKED)) {
            ctx.error(Component.translatable("vfx.error.no_foam"));
            return;
        }
        ctx.line(vfx.write(VFXAttributes.POSITION) + ".y = " + vfx.read(ShallowWaterBlock.GROUND) + " + " + ctx.input("lift") + ";");
        ctx.line(vfx.write(VFXAttributes.COLOR) + " = " + vfx.read(VFXAttributes.COLOR) + " * " + ctx.input("color") + " * vec4(1.0, 1.0, 1.0, clamp(" + vfx.read(FoamBlock.SOAKED) + ", 0.0, 1.0));");
    }
}
